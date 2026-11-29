package com.schedulezero.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Carpools and inbox messages in the server's JSON shape (server/PROTOCOL.md), for sync and storage. */
object CarpoolJson {
    fun parseCarpool(o: JSONObject): Carpool? {
        val from = Person.fromId(o.optString("from")) ?: return null
        val day = runCatching { LocalDate.parse(o.optString("day")) }.getOrNull() ?: return null
        val dir = Dir.parse(o.optString("dir")) ?: return null
        val to = o.optJSONArray("to")?.let { a -> (0 until a.length()).mapNotNull { Person.fromId(a.optString(it)) } }.orEmpty()
        val answers = mutableMapOf<Person, String>()
        o.optJSONObject("responses")?.let { r ->
            r.keys().forEach { k ->
                val p = Person.fromId(k) ?: return@forEach
                val a = r.optJSONObject(k)?.optString("answer")
                if (a == "yes" || a == "no") answers[p] = a
            }
        }
        return Carpool(
            id = o.optString("id"), from = from, kind = o.optString("kind", "request"), day = day, dir = dir, to = to,
            note = o.optString("note", ""), created = o.optLong("created", 0), cancelled = o.optLong("cancelled", 0),
            answers = answers,
        )
    }

    fun parseCarpools(a: JSONArray): List<Carpool> = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::parseCarpool) }

    fun parseInbox(a: JSONArray): List<InboxMessage> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        InboxMessage(
            id = o.optString("id").ifEmpty { return@mapNotNull null },
            from = Person.fromId(o.optString("from")),
            kind = o.optString("kind"),
            carpool = o.optString("carpool"),
            title = o.optString("title"),
            body = o.optString("body"),
            created = o.optLong("created", 0),
            read = o.optLong("read", 0),
        )
    }

    fun carpoolsToJson(list: List<Carpool>): JSONArray = JSONArray().apply {
        list.forEach { c ->
            put(JSONObject().apply {
                put("id", c.id); put("from", c.from.id); put("kind", c.kind); put("day", c.day.toString())
                put("dir", c.dir.id); put("to", JSONArray(c.to.map { it.id })); put("note", c.note)
                put("created", c.created); put("cancelled", c.cancelled)
                put("responses", JSONObject().apply { c.answers.forEach { (p, a) -> put(p.id, JSONObject().put("answer", a)) } })
            })
        }
    }

    fun inboxToJson(list: List<InboxMessage>): JSONArray = JSONArray().apply {
        list.forEach { m ->
            put(JSONObject().apply {
                put("id", m.id); put("from", m.from?.id ?: ""); put("kind", m.kind); put("carpool", m.carpool)
                put("title", m.title); put("body", m.body); put("created", m.created); put("read", m.read)
            })
        }
    }
}
