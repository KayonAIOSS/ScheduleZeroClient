package com.schedulezero.app.sync

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.math.abs

/**
 * When an edit happened, on the server's clock. Every device (Android and web) stamps edits this
 * way, so "the most recent edit wins" holds even when a phone's own clock is wrong. The offset is
 * learned from `serverTime` in every server response and remembered for offline edits.
 */
object SyncClock {
    @Volatile
    private var offsetMs: Long = 0
    private var prefs: SharedPreferences? = null

    fun init(p: SharedPreferences) {
        prefs = p
        offsetMs = p.getLong("clockOffset", 0)
    }

    fun now(): Long = System.currentTimeMillis() + offsetMs

    fun learn(serverTime: Long) {
        if (serverTime <= 0) return
        val offset = serverTime - System.currentTimeMillis()
        val changed = abs(offset - offsetMs) > 1000
        offsetMs = offset
        if (changed) prefs?.edit { putLong("clockOffset", offset) }
    }
}
