package com.schedulezero.app.sync

import com.schedulezero.app.data.AccountJson
import com.schedulezero.app.data.Carpool
import com.schedulezero.app.data.Prefs
import com.schedulezero.app.data.User
import com.schedulezero.app.data.CarpoolJson
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.InboxMessage
import com.schedulezero.app.data.Person
import com.schedulezero.app.data.SyncedDay
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

/** Non-network HTTP failure (server answered with an error status). */
class HttpError(val code: Int, message: String) : Exception("HTTP $code: $message")

/** Tiny HTTP/JSON client for server/PROTOCOL.md. Blocking; call from Dispatchers.IO. */
class SyncApi(
    private val baseUrl: String,
    private val deviceId: String,
    private val deviceName: String,
) {
    data class State(
        val rev: Long,
        val people: Map<Person, Map<LocalDate, SyncedDay>>?,
        val serverTime: Long = 0,
        val carpools: List<Carpool>? = null,
        val inbox: List<InboxMessage>? = null,
        val users: List<User>? = null,
        /** This account's preferences. */
        val prefs: Prefs? = null,
        val debts: List<com.schedulezero.app.data.Debt>? = null,
    )

    /** [applied] < number of days sent means another device edited some of them later. */
    data class UploadResult(val rev: Long, val applied: Int, val serverTime: Long)

    fun authStatus(person: Person): Boolean =
        request("GET", "/api/auth/status?person=${URLEncoder.encode(person.id, "UTF-8")}")
            .getBoolean("hasPassword")

    /** Returns a token. Throws [HttpError] 401 (wrong), 404 (no password), 409 (exists), 400 (too short). */
    fun authenticate(person: Person, password: String, setup: Boolean): String {
        val body = JSONObject()
            .put("person", person.id)
            .put("password", password)
            .put("deviceId", deviceId)
            .put("deviceName", deviceName)
            .put("platform", "android")
        return request("POST", if (setup) "/api/auth/setup" else "/api/auth/login", body = body).getString("token")
    }

    fun state(token: String, since: Long, waitSeconds: Int): State {
        val json = request(
            "GET", "/api/state?since=$since&wait=$waitSeconds", token = token,
            readTimeoutMs = (waitSeconds + 15) * 1000,
        )
        val rev = json.getLong("rev")
        val serverTime = json.optLong("serverTime", 0)
        if (json.optBoolean("unchanged")) return State(rev, null, serverTime)
        val people = json.getJSONObject("people")
        val map = people.keys().asSequence().mapNotNull { Person.fromId(it) }.associateWith { p ->
            val days = people.optJSONObject(p.id) ?: JSONObject()
            days.keys().asSequence().mapNotNull { key ->
                val d = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@mapNotNull null
                parseDay(days.getJSONObject(key))?.let { d to it }
            }.toMap()
        }
        val carpools = json.optJSONArray("carpools")?.let { CarpoolJson.parseCarpools(it) }
        val inbox = json.optJSONArray("inbox")?.let { CarpoolJson.parseInbox(it) }
        val users = json.optJSONArray("users")?.let { AccountJson.parseUsers(it) }
        val prefs = json.optJSONObject("prefs")?.let { AccountJson.parsePrefs(it) }
        val debts = json.optJSONArray("debts")?.let { AccountJson.parseDebts(it) }
        return State(rev, map, serverTime, carpools, inbox, users, prefs, debts)
    }

    fun upload(token: String, days: Map<LocalDate, SyncedDay>): UploadResult {
        val payload = JSONObject()
        days.forEach { (d, day) -> payload.put(d.toString(), dayJson(day)) }
        val json = request("POST", "/api/schedule", token = token, body = JSONObject().put("days", payload))
        return UploadResult(json.getLong("rev"), json.optInt("applied", days.size), json.optLong("serverTime", 0))
    }

    /** Carpool action ("create" / "respond" / "cancel"). Returns the carpool as the server has it now. */
    fun carpool(token: String, body: JSONObject): Carpool? =
        request("POST", "/api/carpool", token = token, body = body).optJSONObject("carpool")?.let { CarpoolJson.parseCarpool(it) }

    /** Saves this account's preferences on the server (the most recent change wins). */
    fun setPrefs(token: String, prefs: Prefs) {
        request("POST", "/api/prefs", token = token, body = AccountJson.prefsToJson(prefs))
    }

    /** Everyone's accounts (no sign-in needed), and whether the server still needs setting up. */
    fun users(): Pair<List<User>, Boolean> {
        val r = request("GET", "/api/users")
        return AccountJson.parseUsers(r.optJSONArray("users") ?: org.json.JSONArray()) to r.optBoolean("setup", false)
    }

    /** The owner's reset password (a confirmation phrase, shown in plain text). */
    fun resetPhrase(token: String): String = request("GET", "/api/admin/reset-phrase", token = token).optString("phrase")

    /** Deletes all data on every server (owner only). */
    fun resetAll(token: String, phrase: String) {
        request("POST", "/api/admin/reset", token = token, body = JSONObject().put("phrase", phrase))
    }

    fun dismiss(token: String, ids: List<String>) {
        request("POST", "/api/inbox/dismiss", token = token, body = JSONObject().put("ids", org.json.JSONArray(ids)))
    }

    /** Adds or changes a debt; returns the server's copy (null if deleted). */
    fun saveDebt(token: String, debt: JSONObject): com.schedulezero.app.data.Debt? {
        val r = request("POST", "/api/debts", token = token, body = JSONObject().put("debt", debt))
        return r.optJSONObject("debt")?.let { AccountJson.parseDebts(org.json.JSONArray().put(it)).firstOrNull() }
    }

    /** A new account with its password. Returns (id, token). Throws [HttpError] 400 with a readable reason. */
    fun createUser(name: String, color: String, accent: String, password: String, resetPhrase: String? = null): Pair<String, String> {
        val body = JSONObject().put("name", name).put("color", color).put("accent", accent).put("password", password)
            .apply { if (resetPhrase != null) put("resetPhrase", resetPhrase) }
            .put("deviceId", deviceId).put("deviceName", deviceName).put("platform", "android")
        val r = request("POST", "/api/users/create", body = body)
        return r.getString("id") to r.getString("token")
    }

    /** Changes my name / colour / accent. Returns the new account list. */
    fun updateUser(token: String, fields: JSONObject): List<User> =
        AccountJson.parseUsers(request("POST", "/api/users/update", token = token, body = fields).optJSONArray("users") ?: org.json.JSONArray())

    /** Reads a photo of the paper schedule. Returns the server's answer ({"days": ...} or {"error": ...}). */
    fun ocr(token: String, imageBase64: String, name: String, week: LocalDate): JSONObject =
        request("POST", "/api/ocr", token = token, body = JSONObject().put("image", imageBase64).put("name", name).put("week", week.toString()),
            readTimeoutMs = 90_000)

    /** Marks inbox messages read; null = all of them. */
    fun markRead(token: String, ids: List<String>?) {
        val body = if (ids == null) JSONObject().put("all", true) else JSONObject().put("ids", org.json.JSONArray(ids))
        request("POST", "/api/inbox/read", token = token, body = body)
    }

    private fun parseDay(o: JSONObject): SyncedDay? {
        val updated = o.optLong("updated", 0)
        return when (o.optString("type")) {
            "work" -> SyncedDay(DayPlan.Work(o.getInt("start"), o.getInt("end")), updated)
            "off" -> SyncedDay(DayPlan.Off, updated)
            "none" -> SyncedDay(null, updated)
            else -> null
        }
    }

    private fun dayJson(day: SyncedDay): JSONObject = JSONObject().put("updated", day.updated).apply {
        when (val p = day.plan) {
            is DayPlan.Work -> put("type", "work").put("start", p.start).put("end", p.end)
            DayPlan.Off -> put("type", "off")
            null -> put("type", "none")
        }
    }

    private fun request(
        method: String,
        path: String,
        token: String? = null,
        body: JSONObject? = null,
        readTimeoutMs: Int = 15_000,
    ): JSONObject {
        val conn = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 6_000
            conn.readTimeout = readTimeoutMs
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("X-Device-Id", deviceId)
            conn.setRequestProperty("X-Device-Name", deviceName)
            conn.setRequestProperty("X-Platform", "android")
            if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw HttpError(code, text)
            return runCatching { JSONObject(text) }.getOrElse { throw IOException("Bad response") }
        } finally {
            conn.disconnect()
        }
    }
}
