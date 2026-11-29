package com.schedulezero.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.schedulezero.app.sync.SyncManager

/** "Mark as read" on a carpool notification. Marks it read here and on the server (or later, if offline). */
class InboxReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_MARK_READ) return
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        SyncManager.init(context)
        SyncManager.markRead(listOf(id))
    }

    companion object {
        const val ACTION_MARK_READ = "com.schedulezero.app.MARK_READ"
        const val EXTRA_ID = "messageId"
    }
}
