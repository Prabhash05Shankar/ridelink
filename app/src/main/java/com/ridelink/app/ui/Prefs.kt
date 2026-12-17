package com.ridelink.app.ui

import android.content.Context
import android.content.SharedPreferences
import com.ridelink.app.core.Role
import org.json.JSONArray
import org.json.JSONObject

data class Favourite(val name: String, val number: String)

/** Tiny SharedPreferences wrapper for the UI ("ridelink" file). */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("ridelink", Context.MODE_PRIVATE)

    var lastRole: Role?
        get() = sp.getString(KEY_LAST_ROLE, null)?.let { runCatching { Role.valueOf(it) }.getOrNull() }
        set(v) = sp.edit().putString(KEY_LAST_ROLE, v?.name).apply()

    var home: String
        get() = sp.getString(KEY_HOME, "") ?: ""
        set(v) = sp.edit().putString(KEY_HOME, v.trim()).apply()

    var work: String
        get() = sp.getString(KEY_WORK, "") ?: ""
        set(v) = sp.edit().putString(KEY_WORK, v.trim()).apply()

    var favourites: List<Favourite>
        get() = runCatching {
            val arr = JSONArray(sp.getString(KEY_FAVS, "[]"))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Favourite(o.optString("name"), o.optString("number"))
            }.filter { it.number.isNotBlank() }
        }.getOrDefault(emptyList())
        set(v) {
            val arr = JSONArray()
            v.filter { it.number.isNotBlank() }.take(MAX_FAVOURITES).forEach {
                arr.put(JSONObject().put("name", it.name.trim()).put("number", it.number.trim()))
            }
            sp.edit().putString(KEY_FAVS, arr.toString()).apply()
        }

    companion object {
        const val MAX_FAVOURITES = 4
        private const val KEY_LAST_ROLE = "last_role"
        private const val KEY_HOME = "home"
        private const val KEY_WORK = "work"
        private const val KEY_FAVS = "favourites"
    }
}
