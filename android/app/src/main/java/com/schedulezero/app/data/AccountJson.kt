package com.schedulezero.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Accounts and preferences in the server's JSON shape (server/PROTOCOL.md). */
object AccountJson {
    fun parseUsers(a: JSONArray): List<User> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optString("id").ifEmpty { return@mapNotNull null }
        val color = o.optString("color", "#9E9E9E")
        User(id, o.optString("name", id), color, o.optString("accent", "").ifEmpty { color }, o.optBoolean("hasPassword", true))
    }

    fun usersToJson(list: List<User>): JSONArray = JSONArray().apply {
        list.forEach { u ->
            put(JSONObject().put("id", u.id).put("name", u.name).put("color", u.color).put("accent", u.accent).put("hasPassword", u.hasPassword))
        }
    }

    fun parsePrefs(o: JSONObject): Prefs {
        val nick = mutableMapOf<String, String>()
        o.optJSONObject("nicknames")?.let { n -> n.keys().forEach { k -> n.optString(k).takeIf { it.isNotBlank() }?.let { nick[k] = it } } }
        val rate = if (o.isNull("hourlyRate")) null else o.optDouble("hourlyRate").takeIf { !it.isNaN() && it > 0 }
        return Prefs(
            updated = o.optLong("updated", 0),
            theme = o.optString("theme", ""),
            nicknames = nick,
            hourlyRate = rate,
            clockStyle = o.optString("clockStyle", "android").ifEmpty { "android" },
            scheduleName = o.optString("scheduleName", ""),
        )
    }

    fun prefsToJson(p: Prefs): JSONObject = JSONObject()
        .put("updated", p.updated)
        .put("theme", p.theme)
        .put("nicknames", JSONObject(p.nicknames as Map<*, *>))
        .put("hourlyRate", p.hourlyRate ?: JSONObject.NULL)
        .put("clockStyle", p.clockStyle)
        .put("scheduleName", p.scheduleName)
}
