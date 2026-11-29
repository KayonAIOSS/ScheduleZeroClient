package com.schedulezero.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** An account as the server lists it (`GET /api/users`, `users` in state). */
data class User(
    val id: String,
    val name: String,
    /** "#RRGGBB", at least one channel at 255. */
    val color: String,
    /** "#RRGGBB" (any colour, black allowed): the smaller inner circle of the dot. */
    val accent: String,
    val hasPassword: Boolean,
    /** The server's main account: the only one that may reset all data (not shown anywhere). */
    val owner: Boolean = false,
)

/**
 * Money owed, as the server keeps it. [dir] is from the side of whoever added it ([by]): "owe" =
 * they owe, "owed" = they are owed. [with] is the other account, or empty with [name] for someone
 * without one.
 */
data class Debt(
    val id: String,
    val by: String,
    val with: String,
    val name: String,
    val dir: String,
    val amount: Double,
    val note: String,
    val created: Long,
    val paid: Long,
) {
    fun iOwe(me: String) = (by == me) == (dir == "owe")

    /** The other side's name, from [me]'s side. */
    fun otherName(me: String): String = when {
        by != me -> Person(by).displayName
        with.isNotEmpty() -> Person(with).displayName
        else -> name
    }
}

/**
 * Someone with an account. Accounts live on the server (name, colour, accent), so a Person is just
 * the account id; its name and colours come from [People], which the last sync filled in.
 */
@JvmInline
value class Person(val id: String) {
    val user: User? get() = People.users.firstOrNull { it.id == id }

    /** The account's own name. */
    val realName: String get() = user?.name ?: id.replaceFirstChar { it.uppercase() }

    /** What *I* call them: my nickname for them, else their name. */
    val displayName: String get() = People.nicknames[id]?.takeIf { it.isNotBlank() } ?: realName

    val color: Color get() = parseHex(user?.color) ?: Color(0xFF9E9E9E)
    val accent: Color get() = parseHex(user?.accent) ?: color
    val hasPassword: Boolean get() = user?.hasPassword ?: true

    companion object {
        /** A known account, or null. Ids are lowercase. */
        fun fromId(id: String?): Person? {
            val i = id?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            return Person(i)
        }

        /** Everyone with an account, oldest account first. */
        fun all(): List<Person> = People.users.map { Person(it.id) }

        fun parseHex(hex: String?): Color? {
            val h = hex?.removePrefix("#") ?: return null
            if (h.length != 6) return null
            return h.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
        }
    }
}

/** The account list and my nicknames, observable so screens redraw when a sync changes them. */
object People {
    var users: List<User> by mutableStateOf(emptyList())
        private set
    var nicknames: Map<String, String> by mutableStateOf(emptyMap())
        private set

    fun set(users: List<User>?, nicknames: Map<String, String>?) {
        if (users != null && users != this.users) this.users = users
        if (nicknames != null && nicknames != this.nicknames) this.nicknames = nicknames
    }
}

/** A day as exchanged with the server; plan == null means "not entered" (a deletion). */
data class SyncedDay(val plan: DayPlan?, val updated: Long)
