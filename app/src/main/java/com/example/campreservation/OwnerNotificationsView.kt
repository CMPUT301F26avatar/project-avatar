package com.example.campreservation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * US 02.10.01: an owner sends a notification to everyone on a lottery waitlist.
 * US 02.10.02: an owner views every notification they have sent.
 *
 * waitlistIds is a function so the list is read fresh each time (pass the lottery's entrant IDs).
 */
class OwnerNotificationsView(
    private val ownerId: String,
    private val waitlistIds: () -> List<String>,
    private val service: NotificationService,
    private val notifications: NotificationStore
) : Screen() {

    override val role = UserRole.OWNER

    var onBack: () -> Unit = {}

    private var title by mutableStateOf("")
    private var body by mutableStateOf("")
    private var sent by mutableStateOf<List<Notification>>(emptyList())
    private var loading by mutableStateOf(true)
    private var sending by mutableStateOf(false)
    private var status by mutableStateOf<String?>(null)

    override fun refresh() {
        load()
    }

    private fun load() {
        loading = true
        notifications.sentBy(ownerId) { result ->
            result
                .onSuccess { found -> sent = found }
                .onFailure { e -> status = "Could not load sent notifications: ${e.message}" }
            loading = false
        }
    }

    private fun sendToWaitlist() {
        sending = true
        service.broadcast(ownerId, waitlistIds(), title, body) { result ->
            result
                .onSuccess { summary ->
                    status = when {
                        summary.sent == 0 && summary.skipped == 0 && summary.failed == 0 -> "The waitlist is empty"
                        else -> "Sent to ${summary.sent}" +
                                (if (summary.skipped > 0) ", ${summary.skipped} opted out" else "") +
                                (if (summary.failed > 0) ", ${summary.failed} failed" else "")
                    }
                    if (summary.failed == 0) {
                        title = ""
                        body = ""
                    }
                    load()
                }
                .onFailure { e -> status = e.message }
            sending = false
        }
    }

    private fun format(time: Long) =
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(time))

    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { load() }

        // One row per broadcast (copies share a batchId), newest first
        val batches = sent
            .groupBy { it.batchId.ifBlank { it.notificationId } }
            .values
            .map { group -> group.first() to group.size }
            .sortedByDescending { it.first.timestamp }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = { onBack() }) { Text("Back") }
            Text("Notify waitlist", style = MaterialTheme.typography.headlineMedium)

            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("Title") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("notifyTitleField")
            )
            OutlinedTextField(
                value = body, onValueChange = { body = it },
                label = { Text("Message") },
                modifier = Modifier.fillMaxWidth().testTag("notifyBodyField")
            )
            Button(
                onClick = { sendToWaitlist() },
                enabled = !sending,
                modifier = Modifier.fillMaxWidth().testTag("sendToWaitlistButton")
            ) { Text("Send to waitlist (${waitlistIds().size})") }

            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            Text("Sent notifications", style = MaterialTheme.typography.titleLarge)
            if (loading) CircularProgressIndicator()
            if (!loading && batches.isEmpty()) Text("You haven't sent any notifications")
            batches.forEach { (first, count) ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(first.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(first.body)
                        Text(
                            "Sent to $count entrant(s) · ${format(first.timestamp)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}