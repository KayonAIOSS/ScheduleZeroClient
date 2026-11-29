package com.schedulezero.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.schedulezero.app.ui.theme.AppTonalButton as FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.InboxMessage
import com.schedulezero.app.sync.SyncManager
import com.schedulezero.app.ui.components.PersonDot

private fun ago(ms: Long): String {
    val mins = ((System.currentTimeMillis() - ms) / 60_000).coerceAtLeast(0)
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "${mins}m ago"
        mins < 24 * 60 -> "${mins / 60}h ago"
        else -> "${mins / (24 * 60)}d ago"
    }
}

/** Carpool requests, offers and answers, like a messaging app. Yes/No happens on the carpool itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(data: AppData, onBack: () -> Unit, onOpen: (InboxMessage) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text("Inbox") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    TextButton(onClick = { SyncManager.markRead(null) }, enabled = data.unreadCount > 0) { Text("Mark all read") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (data.inbox.isEmpty()) {
                item {
                    Text(
                        "No messages yet. Carpool requests, offers and answers show up here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                }
            }
            items(data.inbox, key = { it.id }) { m ->
                val unread = m.read == 0L
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
                    border = BorderStroke(1.dp, if (unread) cs.primary else cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (unread) {
                                Spacer(Modifier.size(9.dp).background(cs.primary, CircleShape))
                                Spacer(Modifier.width(8.dp))
                            }
                            m.from?.let { PersonDot(it, 12.dp); Spacer(Modifier.width(8.dp)) }
                            Text(m.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(ago(m.created), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        Text(m.body, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            if (unread) TextButton(onClick = { SyncManager.markRead(listOf(m.id)) }) { Text("Mark as read") }
                            else TextButton(onClick = { SyncManager.dismissMessages(listOf(m.id)) }) { Text("Dismiss") }
                            FilledTonalButton(onClick = { onOpen(m) }) { Text("Open") }
                        }
                    }
                }
            }
        }
    }
}
