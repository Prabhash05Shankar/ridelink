package com.ridelink.app.core

import org.json.JSONObject

/**
 * Wire protocol between the two phones. Every message is one JSON object sent as a
 * Nearby Connections BYTES payload (UTF-8). Field "t" is the message type.
 *
 * Direction convention:
 *  - Commands flow CONTROLLER -> DISPLAY ... except media/call commands, which go to whichever
 *    phone owns the audio (see [com.ridelink.app.core.Role] docs). In practice the router in
 *    RideHub decides: a command is executed locally if this phone can handle it, else sent.
 *  - State flows both ways so each screen can render the full ride picture.
 *
 * Bump [PROTOCOL_VERSION] on any breaking change; Hello carries it so mismatches are visible.
 */
const val PROTOCOL_VERSION = 2

enum class MediaAction { PLAY, PAUSE, TOGGLE, NEXT, PREVIOUS }
enum class CallAction { ANSWER, REJECT, END }
enum class CallStatus { IDLE, RINGING, ACTIVE }

sealed interface Message {
    /** First message after connecting, both directions. */
    data class Hello(val role: Role, val deviceName: String, val version: Int = PROTOCOL_VERSION) : Message

    // ---- commands ----
    /**
     * Start turn-by-turn. [query] is free text or "lat,lng". [label] is the display name when the UI
     * already picked a place. [category] is an OSM tag filter (see PlaceCategory): "nearest of this
     * kind around me", with [query] then only a human label like "Fuel".
     */
    data class Navigate(
        val query: String,
        val twoWheeler: Boolean = true,
        val label: String? = null,
        val category: String? = null,
    ) : Message
    data object StopNavigation : Message
    data class Media(val action: MediaAction) : Message
    data class Call(val action: CallAction) : Message
    data class Dial(val number: String) : Message

    // ---- state ----
    data class MediaState(
        val title: String?,
        val artist: String?,
        val playing: Boolean,
        val sourceApp: String?,
    ) : Message
    data class CallState(val status: CallStatus, val caller: String?) : Message
    data class RideNotification(val app: String, val title: String, val text: String, val postedAt: Long) : Message
    data class Telemetry(val speedKmh: Float?, val batteryPct: Int?, val charging: Boolean) : Message

    /** Compact guidance summary from the navigating phone, so the remote can show turn-by-turn too. */
    data class NavStatus(
        val state: String, // idle | routing | active | arrived | error
        val destination: String?,
        val instruction: String?,
        val maneuver: String?, // ManeuverKind name
        val distanceToNextM: Double?,
        val remainingM: Double?,
        val remainingS: Double?,
    ) : Message

    data object Ping : Message
}

object ProtocolCodec {
    fun encode(m: Message): ByteArray = toJson(m).toString().toByteArray(Charsets.UTF_8)

    /** Returns null for unknown/malformed messages so a newer peer never crashes an older one. */
    fun decode(bytes: ByteArray): Message? = runCatching {
        fromJson(JSONObject(String(bytes, Charsets.UTF_8)))
    }.getOrNull()

    fun toJson(m: Message): JSONObject = JSONObject().apply {
        when (m) {
            is Message.Hello -> { put("t", "hello"); put("role", m.role.name); put("name", m.deviceName); put("v", m.version) }
            is Message.Navigate -> {
                put("t", "nav"); put("q", m.query); put("tw", m.twoWheeler)
                putOpt("l", m.label); putOpt("cat", m.category)
            }
            Message.StopNavigation -> put("t", "nav_stop")
            is Message.Media -> { put("t", "media"); put("a", m.action.name) }
            is Message.Call -> { put("t", "call"); put("a", m.action.name) }
            is Message.Dial -> { put("t", "dial"); put("n", m.number) }
            is Message.MediaState -> {
                put("t", "media_state"); putOpt("title", m.title); putOpt("artist", m.artist)
                put("playing", m.playing); putOpt("src", m.sourceApp)
            }
            is Message.CallState -> { put("t", "call_state"); put("s", m.status.name); putOpt("c", m.caller) }
            is Message.RideNotification -> {
                put("t", "notif"); put("app", m.app); put("title", m.title); put("text", m.text); put("at", m.postedAt)
            }
            is Message.Telemetry -> {
                put("t", "telemetry"); m.speedKmh?.let { put("spd", it.toDouble()) }
                m.batteryPct?.let { put("bat", it) }; put("chg", m.charging)
            }
            is Message.NavStatus -> {
                put("t", "nav_status"); put("s", m.state); putOpt("dest", m.destination)
                putOpt("i", m.instruction); putOpt("k", m.maneuver)
                m.distanceToNextM?.let { put("dn", it) }; m.remainingM?.let { put("rm", it) }
                m.remainingS?.let { put("rs", it) }
            }
            Message.Ping -> put("t", "ping")
        }
    }

    fun fromJson(o: JSONObject): Message? = when (o.getString("t")) {
        "hello" -> Message.Hello(Role.valueOf(o.getString("role")), o.getString("name"), o.optInt("v", 0))
        "nav" -> Message.Navigate(
            o.getString("q"), o.optBoolean("tw", true), o.optStringOrNull("l"), o.optStringOrNull("cat"),
        )
        "nav_stop" -> Message.StopNavigation
        "media" -> Message.Media(MediaAction.valueOf(o.getString("a")))
        "call" -> Message.Call(CallAction.valueOf(o.getString("a")))
        "dial" -> Message.Dial(o.getString("n"))
        "media_state" -> Message.MediaState(
            o.optStringOrNull("title"), o.optStringOrNull("artist"), o.optBoolean("playing"), o.optStringOrNull("src"),
        )
        "call_state" -> Message.CallState(CallStatus.valueOf(o.getString("s")), o.optStringOrNull("c"))
        "notif" -> Message.RideNotification(o.getString("app"), o.getString("title"), o.getString("text"), o.getLong("at"))
        "telemetry" -> Message.Telemetry(
            if (o.has("spd")) o.getDouble("spd").toFloat() else null,
            if (o.has("bat")) o.getInt("bat") else null,
            o.optBoolean("chg"),
        )
        "nav_status" -> Message.NavStatus(
            o.getString("s"), o.optStringOrNull("dest"), o.optStringOrNull("i"), o.optStringOrNull("k"),
            o.optDoubleOrNull("dn"), o.optDoubleOrNull("rm"), o.optDoubleOrNull("rs"),
        )
        "ping" -> Message.Ping
        else -> null
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) getDouble(key) else null

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) getString(key) else null
}
