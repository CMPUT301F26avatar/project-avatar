/*
 * Renders a standalone administrator view for notification and message logs.
 */
package com.example.campreservation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shows both logs and can filter messages to those sent by owners.
 *
 * @constructor Creates the log view with its data sources.
 * @param notifications Store used to load the notification log.
 * @param messages Store used to load the message log.
 */
class AdminLogsView(
    private val notifications: NotificationStore,
    private val messages: MessageStore
) : Screen() {

    /** Administrator role represented by the screen. */
    override val role = UserRole.ADMIN

    /** Callback invoked when the user leaves the log screen. */
    var onBack: () -> Unit = {}

    private var notificationLog by mutableStateOf<List<Notification>>(emptyList())
    private var messageLog by mutableStateOf<List<Message>>(emptyList())
    private var loading by mutableStateOf(true)
    private var status by mutableStateOf<String?>(null)
    private var showingMessages by mutableStateOf(false)
    private var ownerOnly by mutableStateOf(true)

    /** Reloads both logs from their stores. */
    override fun refresh() {
        load()
    }

    private fun load() {
        loading = true
        notifications.all { result ->
            result
                .onSuccess { found -> notificationLog = found }
                .onFailure { e -> status = "Could not load notification log: ${e.message}" }
            loading = false
        }
        messages.all { result ->
            result
                .onSuccess { found -> messageLog = found }
                .onFailure { e -> status = "Could not load message log: ${e.message}" }
        }
    }

    private fun format(time: Long) =
        SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(time))

    /** Renders the selected log, owner filter, and loading or error state. */
    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { load() }

        val shownMessages = if (ownerOnly) messageLog.filter { it.senderRole == UserRole.OWNER.name } else messageLog

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = { onBack() }) { Text("Back") }
            Text("Logs", style = MaterialTheme.typography.headlineMedium)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showingMessages) {
                    OutlinedButton(onClick = { showingMessages = false }, modifier = Modifier.testTag("notificationsTab")) { Text("Notifications") }
                    Button(onClick = { showingMessages = true }, modifier = Modifier.testTag("messagesTab")) { Text("Messages") }
                } else {
                    Button(onClick = { showingMessages = false }, modifier = Modifier.testTag("notificationsTab")) { Text("Notifications") }
                    OutlinedButton(onClick = { showingMessages = true }, modifier = Modifier.testTag("messagesTab")) { Text("Messages") }
                }
            }

            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            if (loading) CircularProgressIndicator()

            if (!showingMessages) {
                Text("${notificationLog.size} notification(s)")
                if (!loading && notificationLog.isEmpty()) Text("No notifications logged")
                notificationLog.forEach { n ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(n.title, style = MaterialTheme.typography.titleMedium)
                            Text(n.body)
                            Text(
                                "To ${n.recipientId} · From ${n.senderId.ifBlank { "System" }} · ${n.type} · ${format(n.timestamp)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Owner messages only", modifier = Modifier.weight(1f))
                    Switch(checked = ownerOnly, onCheckedChange = { ownerOnly = it })
                }
                Text("${shownMessages.size} message(s)")
                if (!loading && shownMessages.isEmpty()) Text("No messages logged")
                shownMessages.forEach { m ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "${m.senderId}${if (m.senderRole.isNotBlank()) " (${m.senderRole})" else ""} → ${m.recipientId}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(m.text)
                            Text(format(m.timestamp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}