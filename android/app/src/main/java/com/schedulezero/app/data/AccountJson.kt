package com.schedulezero.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Accounts and preferences in the server's JSON shape (server/PROTOCOL.md). */
object AccountJson {
    fun parseUsers(a: JSONArray): List<User> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optString("id").ifEmpty { return@mapNotNull null }
        val color = o.optString("color", "#9E9E9E")
        User(id, o.optString("name", id), color, o.optString("accent", "").ifEmpty { color }, o.optBoolean("hasPassword", true), o.optBoolean("owner", false))
    }

    fun usersToJson(list: List<User>): JSONArray = JSONArray().apply {
        list.forEach { u ->
            put(JSONObject().put("id", u.id).put("name", u.name).put("color", u.color).put("accent", u.accent).put("hasPassword", u.hasPassword).put("owner", u.owner))
        }
    }

    fun parseDebts(a: JSONArray): List<Debt> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        if (o.optLong("deleted", 0) != 0L) return@mapNotNull null
        Debt(
            id = o.optString("id").ifEmpty { return@mapNotNull null }, by = o.optString("by"), with = o.optString("with"),
            name = o.optString("name"), dir = o.optString("dir", "owed"), amount = o.optDouble("amount", 0.0),
            note = o.optString("note"), created = o.optLong("created", 0), paid = o.optLong("paid", 0),
        )
    }

    fun debtsToJson(list: List<Debt>): JSONArray = JSONArray().apply {
        list.forEach { d ->
            put(JSONObject().put("id", d.id).put("by", d.by).put("with", d.with).put("name", d.name).put("dir", d.dir)
                .put("amount", d.amount).put("note", d.note).put("created", d.created).put("paid", d.paid))
        }
    }

    fun parsePrefs(o: JSONObject): Prefs {
        val nick = mutableMapOf<String, String>()
        o.optJSONObject("nicknames")?.let { n -> n.keys().forEach { k -> n.optString(k).takeIf { it.isNotBlank() }?.let { nick[k] = it } } }
        val rate = if (o.isNull("hourlyRate")) null else o.optDouble("hourlyRate").takeIf { !it.isNaN() && it > 0 }
        val tax = if (o.isNull("taxRate")) null else o.optDouble("taxRate").takeIf { !it.isNaN() && it in 0.0..70.0 }
        return Prefs(
            updated = o.optLong("updated", 0),
            theme = o.optString("theme", ""),
            nicknames = nick,
            hourlyRate = rate,
            taxRate = tax,
            clockStyle = o.optString("clockStyle", "android").ifEmpty { "android" },
            scheduleName = o.optString("scheduleName", ""),
        )
    }

    fun prefsToJson(p: Prefs): JSONObject = JSONObject()
        .put("updated", p.updated)
        .put("theme", p.theme)
        .put("nicknames", JSONObject(p.nicknames as Map<*, *>))
        .put("hourlyRate", p.hourlyRate ?: JSONObject.NULL)
        .put("taxRate", p.taxRate ?: JSONObject.NULL)
        .put("clockStyle", p.clockStyle)
        .put("scheduleName", p.scheduleName)
}
