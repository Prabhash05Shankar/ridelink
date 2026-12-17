package com.ridelink.app.nav

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.ridelink.app.core.Fix
import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.Message
import com.ridelink.app.core.NavPort
import com.ridelink.app.core.NavState
import com.ridelink.app.core.Place
import com.ridelink.app.core.PlaceSearch
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Route
import com.ridelink.app.nav.osm.PhotonSearch
import com.ridelink.app.nav.osm.ValhallaRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Turn-by-turn on the OSM stack: Photon to find the destination, Valhalla (motorcycle) to route,
 * [Guidance] on every GPS fix, [VoiceGuide] for prompts. Publishes everything via
 * [RideHub.onLocalNavState]. All state lives on [scope]'s (main) thread; network runs on IO.
 */
class InAppNavigator(
    context: Context,
    private val scope: CoroutineScope,
    private val router: ValhallaRouter = ValhallaRouter(),
    private val searchOverride: PlaceSearch? = null,
) : NavPort {
    private val appContext = context.applicationContext
    private val voiceLazy = lazy { VoiceGuide(appContext) }
    private val voice by voiceLazy
    private val policy = VoicePolicy()
    private val fallbackSearch by lazy { PhotonSearch() }

    private var locationJob: Job? = null
    private var tripJob: Job? = null
    private var trip: Trip? = null

    private class Trip(var route: Route, val destination: Place, val label: String) {
        var segment = 0
        var offRouteCount = 0
        var lastRerouteAt = 0L
        var lastReportAt = 0L
        var rerouting = false
    }

    fun start() {
        if (locationJob != null) return
        locationJob = scope.launch { RideHub.location.filterNotNull().collect { onFix(it) } }
    }

    fun close() {
        cancelTrip()
        locationJob?.cancel(); locationJob = null
        if (voiceLazy.isInitialized()) voice.shutdown()
        RideHub.onLocalNavState(NavState.Idle)
    }

    override fun navigate(cmd: Message.Navigate) {
        scope.launch { runTrip(cmd) }
    }

    override fun stop() {
        scope.launch {
            cancelTrip()
            RideHub.onLocalNavState(NavState.Idle)
        }
    }

    private suspend fun runTrip(cmd: Message.Navigate) {
        cancelTrip()
        tripJob = currentCoroutineContext().job
        val title = cmd.label ?: cmd.query
        RideHub.onLocalNavState(NavState.Routing(null, title))
        try {
            val fix = RideHub.location.value
                ?: withTimeoutOrNull(GPS_WAIT_MS) { RideHub.location.filterNotNull().first() }
                ?: return RideHub.onLocalNavState(NavState.Error("Waiting for GPS…"))
            val destination = resolve(cmd, fix.point)
                ?: return RideHub.onLocalNavState(NavState.Error("Couldn't find \"$title\""))
            RideHub.onLocalNavState(NavState.Routing(destination, title))
            val route = router.route(fix.point, destination, fix.bearing)
            val t = Trip(route, destination, cmd.label ?: destination.label)
            trip = t
            policy.reset()
            route.maneuvers.firstOrNull()?.let { voice.announce(it.verbal ?: it.instruction) }
            publish(t, RideHub.location.value ?: fix, force = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "navigate failed", e)
            RideHub.onLocalNavState(NavState.Error(humanMessage(e)))
        }
    }

    private suspend fun resolve(cmd: Message.Navigate, near: GeoPoint): Place? {
        GeoPoint.parse(cmd.query)?.let { return Place(cmd.label ?: "Dropped pin", null, it) }
        val search = searchOverride ?: RideHub.placeSearch ?: fallbackSearch
        return search.search(cmd.query, near, cmd.category).firstOrNull()
    }

    private fun onFix(fix: Fix) {
        val t = trip ?: return
        if (!t.rerouting) publish(t, fix, force = false)
    }

    /** Recomputes progress for [fix]; drives voice, rerouting and arrival. */
    private fun publish(t: Trip, fix: Fix, force: Boolean) {
        val p = Guidance.progress(t.route, fix, t.segment)
        t.segment = p.segmentIndex
        if (Guidance.isArrived(t.route, p)) {
            trip = null
            voice.announce(VoicePolicy.arrived(t.label))
            RideHub.onLocalNavState(NavState.Arrived(t.destination))
            return
        }
        val now = SystemClock.elapsedRealtime()
        t.offRouteCount = if (p.offRoute) t.offRouteCount + 1 else 0
        if (t.offRouteCount >= OFF_ROUTE_FIXES && now - t.lastRerouteAt >= REROUTE_INTERVAL_MS) {
            reroute(t, fix, now)
        } else {
            policy.onProgress(t.route, p)?.let(voice::announce)
        }
        if (force || now - t.lastReportAt >= REPORT_INTERVAL_MS) {
            t.lastReportAt = now
            RideHub.onLocalNavState(NavState.Active(t.route, p))
        }
    }

    /** Keeps showing the old route (flagged off-route) while the new one is fetched. */
    private fun reroute(t: Trip, fix: Fix, now: Long) {
        t.rerouting = true
        t.lastRerouteAt = now
        t.offRouteCount = 0
        voice.announce(VoicePolicy.REROUTING)
        tripJob = scope.launch {
            try {
                val route = router.route(fix.point, t.destination, fix.bearing)
                if (trip !== t) return@launch
                t.route = route
                t.segment = 0
                policy.reset()
                t.rerouting = false
                publish(t, RideHub.location.value ?: fix, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep guiding on the old route; another reroute is tried after REROUTE_INTERVAL_MS.
                Log.w(TAG, "reroute failed", e)
                t.rerouting = false
            }
        }
    }

    private fun cancelTrip() {
        val job = tripJob
        tripJob = null
        trip = null
        job?.cancel()
    }

    private fun humanMessage(e: Exception): String = when (e) {
        is UnknownHostException, is ConnectException -> "No internet connection"
        is SocketTimeoutException -> "Map server timed out, try again"
        is JSONException -> "Unexpected answer from map server"
        is IOException -> e.message?.takeIf { it.length < 80 } ?: "Network error"
        else -> "Navigation failed"
    }

    private companion object {
        const val TAG = "InAppNavigator"
        const val GPS_WAIT_MS = 15_000L
        const val OFF_ROUTE_FIXES = 3
        const val REROUTE_INTERVAL_MS = 10_000L
        const val REPORT_INTERVAL_MS = 500L
    }
}
