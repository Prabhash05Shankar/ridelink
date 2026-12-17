package com.ridelink.app.link

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.ridelink.app.core.LinkState
import com.ridelink.app.core.Message
import com.ridelink.app.core.ProtocolCodec
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.core.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Phone-to-phone link over Google Nearby Connections (BLE + Wi-Fi, no internet needed).
 *
 * DISPLAY advertises, CONTROLLER discovers and connects to the first DISPLAY it finds.
 * The link self-heals: on disconnect or failure it goes back to advertising/discovering
 * with a small backoff, because rides go through tunnels and phones doze.
 *
 * All Nearby callbacks arrive on the main thread; internal state is only mutated there.
 * [send] may be called from any thread.
 */
class NearbyLink(context: Context, private val scope: CoroutineScope) : Transport {

    private val client: ConnectionsClient = Nearby.getConnectionsClient(context.applicationContext)
    private val main = Handler(Looper.getMainLooper())

    private var role: Role? = null
    private var deviceName: String = Build.MODEL ?: "Android"
    private var running = false
    private var failures = 0

    /** Endpoint we are currently negotiating with (CONTROLLER: requested; both: initiated). */
    private var pendingEndpoint: String? = null
    @Volatile private var connectedEndpoint: String? = null
    private var peerName: String = ""

    private var retryJob: Job? = null
    private var heartbeatJob: Job? = null

    /** Starts advertising (DISPLAY) or discovering (CONTROLLER). SOLO is a no-op. */
    fun start(role: Role) = onMain {
        if (role == Role.SOLO) return@onMain
        if (running) stopInternal()
        this.role = role
        deviceName = "${Build.MODEL ?: "Android"} · ${role.name}"
        running = true
        failures = 0
        startSearching()
    }

    /** Stops everything, disconnects the peer and reports [LinkState.Idle]. */
    fun stop() = onMain {
        stopInternal()
        RideHub.setLinkState(LinkState.Idle)
    }

    /** Encodes and sends [m] to the connected peer; silently dropped if not connected. */
    override fun send(m: Message) {
        val id = connectedEndpoint ?: return
        try {
            client.sendPayload(id, Payload.fromBytes(ProtocolCodec.encode(m)))
                .addOnFailureListener { Log.w(TAG, "sendPayload failed: ${it.message}") }
        } catch (e: SecurityException) {
            Log.w(TAG, "sendPayload: missing permission", e)
        }
    }

    // ---------------- lifecycle ----------------

    private fun stopInternal() {
        running = false
        retryJob?.cancel(); retryJob = null
        heartbeatJob?.cancel(); heartbeatJob = null
        runCatching {
            client.stopAdvertising()
            client.stopDiscovery()
            client.stopAllEndpoints()
        }.onFailure { Log.w(TAG, "stop failed", it) }
        pendingEndpoint = null
        connectedEndpoint = null
    }

    /** (Re)starts advertising or discovery from a clean slate. */
    private fun startSearching() {
        if (!running) return
        retryJob?.cancel(); retryJob = null
        pendingEndpoint = null
        try {
            when (role) {
                Role.DISPLAY -> {
                    client.stopAdvertising()
                    RideHub.setLinkState(LinkState.Advertising)
                    client.startAdvertising(
                        deviceName, SERVICE_ID, lifecycle,
                        AdvertisingOptions.Builder().setStrategy(STRATEGY).build(),
                    )
                        .addOnSuccessListener { failures = 0 }
                        .addOnFailureListener { onStartFailure("advertising", it, ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING) }
                }
                Role.CONTROLLER -> {
                    client.stopDiscovery()
                    RideHub.setLinkState(LinkState.Discovering)
                    client.startDiscovery(
                        SERVICE_ID, discovery,
                        DiscoveryOptions.Builder().setStrategy(STRATEGY).build(),
                    )
                        .addOnSuccessListener { failures = 0 }
                        .addOnFailureListener { onStartFailure("discovery", it, ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING) }
                }
                else -> Unit
            }
        } catch (e: SecurityException) {
            fail("start", e)
        }
    }

    private fun onStartFailure(what: String, e: Exception, alreadyCode: Int) {
        if ((e as? ApiException)?.statusCode == alreadyCode) { failures = 0; return }
        fail(what, e)
    }

    /** Logs, shows [LinkState.Error] briefly, then retries with a capped linear backoff. */
    private fun fail(what: String, e: Exception) {
        Log.w(TAG, "$what failed", e)
        if (!running) return
        val msg = if (isPermissionError(e)) "Missing nearby permissions" else "Link $what failed: ${e.message}"
        RideHub.setLinkState(LinkState.Error(msg))
        scheduleRestart()
    }

    private fun scheduleRestart() {
        if (!running) return
        retryJob?.cancel()
        failures++
        val wait = (RETRY_BASE_MS * failures).coerceAtMost(RETRY_MAX_MS)
        retryJob = scope.launch(Dispatchers.Main) {
            delay(wait)
            if (running && connectedEndpoint == null) startSearching()
        }
    }

    private fun isPermissionError(e: Exception): Boolean =
        e is SecurityException || e.cause is SecurityException ||
            (e is ApiException && e.message.orEmpty().contains("MISSING_PERMISSION"))

    // ---------------- Nearby callbacks ----------------

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (!running || connectedEndpoint != null || pendingEndpoint != null) return
            if (info.serviceId != SERVICE_ID) return
            pendingEndpoint = endpointId
            RideHub.setLinkState(LinkState.Connecting(info.endpointName))
            try {
                client.requestConnection(deviceName, endpointId, lifecycle)
                    .addOnFailureListener { e ->
                        if ((e as? ApiException)?.statusCode == ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT) return@addOnFailureListener
                        if (pendingEndpoint == endpointId) pendingEndpoint = null
                        fail("connect", e)
                    }
            } catch (e: SecurityException) {
                pendingEndpoint = null
                fail("connect", e)
            }
        }

        override fun onEndpointLost(endpointId: String) {
            if (pendingEndpoint == endpointId && connectedEndpoint == null) {
                pendingEndpoint = null
                if (running) RideHub.setLinkState(LinkState.Discovering)
            }
        }
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            if (!running || connectedEndpoint != null) {
                client.rejectConnection(endpointId)
                return
            }
            // TODO: show info.authenticationDigits on both screens for pairing confirmation
            //  instead of auto-accepting, and keep a "remember this peer" list to skip it next time.
            pendingEndpoint = endpointId
            peerName = info.endpointName
            RideHub.setLinkState(LinkState.Connecting(info.endpointName))
            client.acceptConnection(endpointId, payloads)
                .addOnFailureListener { e ->
                    if (pendingEndpoint == endpointId) pendingEndpoint = null
                    fail("accept", e)
                }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (!running) {
                client.disconnectFromEndpoint(endpointId)
                return
            }
            if (!result.status.isSuccess) {
                Log.w(TAG, "connection to $endpointId failed: ${result.status}")
                if (pendingEndpoint == endpointId) pendingEndpoint = null
                RideHub.setLinkState(LinkState.Error("Connection failed"))
                scheduleRestart()
                return
            }
            pendingEndpoint = null
            connectedEndpoint = endpointId
            failures = 0
            retryJob?.cancel(); retryJob = null
            // One peer only: stop looking while connected (saves battery, avoids extra peers).
            runCatching { client.stopAdvertising(); client.stopDiscovery() }
            RideHub.setLinkState(LinkState.Connected(peerName, null))
            role?.let { send(Message.Hello(it, deviceName)) }
            startHeartbeat()
        }

        override fun onDisconnected(endpointId: String) {
            if (endpointId != connectedEndpoint) return
            Log.i(TAG, "disconnected from $endpointId")
            connectedEndpoint = null
            heartbeatJob?.cancel(); heartbeatJob = null
            startSearching()
        }
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val msg = payload.asBytes()?.let(ProtocolCodec::decode) ?: return
            onMain { RideHub.onPeerMessage(msg) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.Main) {
            while (isActive && connectedEndpoint != null) {
                delay(HEARTBEAT_MS)
                send(Message.Ping)
            }
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    companion object {
        private const val TAG = "NearbyLink"
        const val SERVICE_ID = "com.ridelink.app.ride"
        private val STRATEGY = Strategy.P2P_POINT_TO_POINT
        private const val HEARTBEAT_MS = 5_000L
        private const val RETRY_BASE_MS = 3_000L
        private const val RETRY_MAX_MS = 30_000L
    }
}
