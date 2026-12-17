package com.ridelink.app.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * What this phone is doing on the ride.
 *
 *  SOLO       – one phone on the mount does everything (map, music, calls).
 *  DISPLAY    – mounted phone (can be an old spare without a SIM). Owns NAVIGATION + GPS speed.
 *  CONTROLLER – pocket/pillion phone (main phone with SIM). Owns AUDIO (music, calls, headset,
 *               bike's own Bluetooth app) and sends navigation commands to the display.
 *
 * Why audio lives on the controller: Android normally routes call/music audio to a single
 * Bluetooth device, and the SIM + headset + bike cluster app are already on the main phone.
 */
enum class Role { SOLO, DISPLAY, CONTROLLER }

sealed interface LinkState {
    data object Idle : LinkState
    data object Advertising : LinkState
    data object Discovering : LinkState
    data class Connecting(val peerName: String) : LinkState
    data class Connected(val peerName: String, val peerRole: Role?) : LinkState
    data class Error(val message: String) : LinkState
}

/** Ports implemented by platform code and registered by RideService. Kept tiny so routing is testable. */
fun interface Transport { fun send(m: Message) }
interface NavPort { fun navigate(cmd: Message.Navigate); fun stop() }
fun interface MediaPort { fun perform(action: MediaAction) }
interface CallPort { fun perform(action: CallAction); fun dial(number: String) }

/**
 * Single source of truth for the ride, shared by UI and RideService (process-wide singleton).
 *
 * UI calls [dispatch] with a command and never cares which phone executes it. Platform code
 * reports local state via the `onLocal*` functions; the link layer feeds [onPeerMessage].
 */
object RideHub {
    private val _role = MutableStateFlow<Role?>(null)
    val role: StateFlow<Role?> = _role.asStateFlow()

    private val _link = MutableStateFlow<LinkState>(LinkState.Idle)
    val link: StateFlow<LinkState> = _link.asStateFlow()

    private val _media = MutableStateFlow<Message.MediaState?>(null)
    val media: StateFlow<Message.MediaState?> = _media.asStateFlow()

    private val _call = MutableStateFlow(Message.CallState(CallStatus.IDLE, null))
    val call: StateFlow<Message.CallState> = _call.asStateFlow()

    private val _notifications = MutableStateFlow<List<Message.RideNotification>>(emptyList())
    val notifications: StateFlow<List<Message.RideNotification>> = _notifications.asStateFlow()

    private val _localTelemetry = MutableStateFlow(Message.Telemetry(null, null, false))
    val localTelemetry: StateFlow<Message.Telemetry> = _localTelemetry.asStateFlow()

    private val _peerTelemetry = MutableStateFlow<Message.Telemetry?>(null)
    val peerTelemetry: StateFlow<Message.Telemetry?> = _peerTelemetry.asStateFlow()

    /** Last destination requested, for "resume" and for display UI. */
    private val _destination = MutableStateFlow<String?>(null)
    val destination: StateFlow<String?> = _destination.asStateFlow()

    /** Latest GPS fix on THIS phone (not sent over the link; too chatty). */
    private val _location = MutableStateFlow<Fix?>(null)
    val location: StateFlow<Fix?> = _location.asStateFlow()

    /** Full in-app navigation state on the navigating phone (SOLO / DISPLAY). */
    private val _nav = MutableStateFlow<NavState>(NavState.Idle)
    val nav: StateFlow<NavState> = _nav.asStateFlow()

    /** Guidance summary received from the peer (what the CONTROLLER shows). */
    private val _peerNav = MutableStateFlow<Message.NavStatus?>(null)
    val peerNav: StateFlow<Message.NavStatus?> = _peerNav.asStateFlow()

    /** Search port (Photon). Set by RideService; usable from any role. */
    @Volatile var placeSearch: PlaceSearch? = null

    @Volatile var transport: Transport? = null
    @Volatile var navPort: NavPort? = null
    @Volatile var mediaPort: MediaPort? = null
    @Volatile var callPort: CallPort? = null

    const val MAX_NOTIFICATIONS = 20

    fun setRole(r: Role?) { _role.value = r }
    fun setLinkState(s: LinkState) { _link.value = s }

    private val isConnected get() = _link.value is LinkState.Connected

    // ---------------- routing ----------------

    /** Does this phone execute [cmd] itself, given its role? */
    fun handlesLocally(role: Role?, cmd: Message): Boolean = when (role) {
        null, Role.SOLO -> true
        Role.DISPLAY -> cmd is Message.Navigate || cmd is Message.StopNavigation
        Role.CONTROLLER -> cmd is Message.Media || cmd is Message.Call || cmd is Message.Dial
    }

    /** Entry point for every user command (touch, voice, handlebar remote). */
    fun dispatch(cmd: Message) {
        if (cmd is Message.Navigate) _destination.value = cmd.query
        if (cmd is Message.StopNavigation) _destination.value = null
        if (handlesLocally(_role.value, cmd)) execute(cmd)
        else if (isConnected) transport?.send(cmd)
        else execute(cmd) // peer gone: best effort on this phone rather than dropping the command
    }

    private fun execute(cmd: Message) {
        when (cmd) {
            is Message.Navigate -> navPort?.navigate(cmd)
            Message.StopNavigation -> navPort?.stop()
            is Message.Media -> mediaPort?.perform(cmd.action)
            is Message.Call -> callPort?.perform(cmd.action)
            is Message.Dial -> callPort?.dial(cmd.number)
            else -> Unit
        }
    }

    fun onPeerMessage(m: Message) {
        when (m) {
            is Message.Hello -> {
                val s = _link.value
                if (s is LinkState.Connected) _link.value = s.copy(peerRole = m.role)
                // Bring the new peer up to date with everything we own.
                pushSnapshot()
            }
            is Message.Navigate, Message.StopNavigation, is Message.Media, is Message.Call, is Message.Dial -> {
                if (m is Message.Navigate) _destination.value = m.query
                if (m is Message.StopNavigation) _destination.value = null
                execute(m)
            }
            is Message.MediaState -> _media.value = m
            is Message.CallState -> _call.value = m
            is Message.RideNotification -> addNotification(m)
            is Message.Telemetry -> _peerTelemetry.value = m
            is Message.NavStatus -> _peerNav.value = m
            Message.Ping -> Unit
        }
    }

    // ---------------- local state from platform code ----------------

    fun onLocalMediaState(s: Message.MediaState?) {
        _media.value = s
        s?.let { sendIfConnected(it) }
    }

    fun onLocalCallState(s: Message.CallState) {
        _call.value = s
        sendIfConnected(s)
    }

    fun onLocalNotification(n: Message.RideNotification) {
        addNotification(n)
        sendIfConnected(n)
    }

    fun onLocalTelemetry(t: Message.Telemetry) {
        _localTelemetry.value = t
        sendIfConnected(t)
    }

    fun onLocalFix(f: Fix) { _location.value = f }

    /** Called by the navigator on every state/progress change; mirrors a summary to the peer. */
    fun onLocalNavState(s: NavState) {
        _nav.value = s
        sendIfConnected(s.toStatus())
    }

    fun dismissNotification(n: Message.RideNotification) {
        _notifications.update { list -> list - n }
    }

    private fun addNotification(n: Message.RideNotification) {
        _notifications.update { list -> (listOf(n) + list.filterNot { it == n }).take(MAX_NOTIFICATIONS) }
    }

    private fun sendIfConnected(m: Message) { if (isConnected) transport?.send(m) }

    private fun pushSnapshot() {
        // Only send state this phone owns; DISPLAY's media/call values came from the peer.
        if (_role.value != Role.DISPLAY) {
            _media.value?.let { sendIfConnected(it) }
            sendIfConnected(_call.value)
        }
        sendIfConnected(_localTelemetry.value)
        if (_role.value != Role.CONTROLLER) sendIfConnected(_nav.value.toStatus())
    }

    /** For tests. */
    internal fun reset() {
        _role.value = null; _link.value = LinkState.Idle; _media.value = null
        _call.value = Message.CallState(CallStatus.IDLE, null); _notifications.value = emptyList()
        _localTelemetry.value = Message.Telemetry(null, null, false); _peerTelemetry.value = null
        _destination.value = null
        _location.value = null; _nav.value = NavState.Idle; _peerNav.value = null; placeSearch = null
        transport = null; navPort = null; mediaPort = null; callPort = null
    }
}

/** Wire summary of a [NavState]. */
fun NavState.toStatus(): Message.NavStatus = when (this) {
    NavState.Idle -> Message.NavStatus("idle", null, null, null, null, null, null)
    is NavState.Routing -> Message.NavStatus("routing", destination?.label ?: query, null, null, null, null, null)
    is NavState.Active -> {
        val next = route.maneuvers.getOrNull(progress.nextManeuverIndex)
        Message.NavStatus(
            "active", route.destination.label, next?.instruction, next?.kind?.name,
            progress.distanceToNextM, progress.remainingM, progress.remainingS,
        )
    }
    is NavState.Arrived -> Message.NavStatus("arrived", destination.label, null, ManeuverKind.ARRIVE.name, null, null, null)
    is NavState.Error -> Message.NavStatus("error", null, message, null, null, null, null)
}
