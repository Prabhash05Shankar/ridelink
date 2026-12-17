package com.ridelink.app.nav.osm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Non-2xx response. [body] is kept so callers can read service-specific error JSON. */
internal class HttpException(val code: Int, val body: String) : IOException("Server error $code")

/** Minimal JSON-over-HTTP helper for the public OSM services (no extra dependencies). */
internal object Http {
    /** Public OSM services (Photon, Valhalla FOSSGIS) ask clients to identify themselves. */
    const val USER_AGENT = "RideLink/0.2 (Android; https://github.com/Prabhash05Shankar/ridelink)"

    suspend fun get(url: String): String = request(url, null)

    suspend fun postJson(url: String, json: String): String = request(url, json)

    private suspend fun request(url: String, body: String?): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", USER_AGENT)
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val ok = code in 200..299
            val text = (if (ok) c.inputStream else c.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (!ok) throw HttpException(code, text)
            text
        } finally {
            c.disconnect()
        }
    }
}
