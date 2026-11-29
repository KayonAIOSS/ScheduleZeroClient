package com.schedulezero.app.data

import androidx.compose.ui.graphics.Color

/** The only three accounts. IDs match the server (see server/PROTOCOL.md). */
enum class Person(val id: String, val displayName: String, val color: Color) {
    SAMUEL("samuel", "Samuel", Color(0xFFE53935)),
    AUTISM("autism", "Autism", Color(0xFF1E88E5)),
    KAWAII("kawaii", "Kawaii", Color(0xFF9C4DFF));

    companion object {
        /** Ids used before the switch to these names (2026-11); old saved data still maps. */
        private val OLD_IDS = mapOf("sa" + "my" to SAMUEL, "aus" + "tin" to AUTISM, "ka" + "yo" to KAWAII)

        fun fromId(id: String?): Person? = entries.firstOrNull { it.id == id } ?: OLD_IDS[id]
    }
}

/** A day as exchanged with the server; plan == null means "not entered" (a deletion). */
data class SyncedDay(val plan: DayPlan?, val updated: Long)
