/*
 * Displays notifications and messages. Users can compose by email, reply using the sender ID, and export notifications as CSV.
 */
package com.example.campreservation

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Loads messages and notifications for one device and supports reading, replying, composing, and exporting.
 *
 * @constructor Creates the inbox with its data sources and recipient lookup.
 * @param userId Device ID of the signed-in user.
 * @param notifications Store used to load and update notifications.
 * @param messages Store used to load and update messages.
 * @param service Service used for profile lookup and test notifications.
 * @param messageService Service used to send messages and alert recipients.
 * @param suggestedRecipients Legacy constructor argument retained for existing callers.
 * @param role User role recorded when sending messages.
 * @param findByEmail Function used to resolve a typed recipient email address.
 */
class InboxView(
    private val userId: String,
    private val notifications: NotificationStore,
    private val messages: MessageStore,
    private val service: NotificationService,
    private val messageService: MessageService = MessageService(messages, service),
    private val suggestedRecipients: List<String> = emptyList(),   // not used any more, kept so callers still compile
    /** User role recorded on messages sent from this inbox. */
    override val role: UserRole = UserRole.ENTRANT,
    private val findByEmail: (String, (Result<Profile?>) -> Unit) -> Unit =
        { _, callback -> callback(Result.success(null)) }
) : Screen() {

    /** Callback invoked when the user leaves the inbox using Back. */
    var onBack: () -> Unit = {}

    private var items by mutableStateOf<List<Notification>>(emptyList())
    private var inbox by mutableStateOf<List<Message>>(emptyList())
    private var loading by mutableStateOf(true)
    private var status by mutableStateOf<String?>(null)

    // New message form
    private var composing by mutableStateOf(false)
    private var toField by mutableStateOf("")                 // the email typed, or the name when replying
    private var toId by mutableStateOf<String?>(null)         // set when replying, so no email lookup is needed
    private var names by mutableStateOf<Map<String, String>>(emptyMap())
    private var bodyField by mutableStateOf("")
    private var sending by mutableStateOf(false)

    /** Reloads messages and notifications for the recipient. */
    override fun refresh() {
        load()
    }

    private fun load() {
        loading = true
        notifications.forRecipient(userId) { result ->
            result
                .onSuccess { found -> items = found }
                .onFailure { e -> status = "Could not load notifications: ${e.message}" }
            loading = false
        }
        messages.forRecipient(userId) { result ->
            result
                .onSuccess { found ->
                    inbox = found
                    loadNames(found)
                }
                .onFailure { e -> status = "Could not load messages: ${e.message}" }
        }
    }

    private fun loadNames(list: List<Message>) {
        list.map { it.senderId }.distinct()
            .filter { it.isNotBlank() && !names.containsKey(it) }
            .forEach { id ->
                service.profileOf(id) { result ->
                    val p = result.getOrNull()
                    val display = when {
                        p == null -> id
                        p.name.isNotBlank() -> p.name
                        p.email.isNotBlank() -> p.email
                        else -> id
                    }
                    names = names + (id to display)
                }
            }
    }

    private fun sendTest() {
        service.sendTest(userId) { result ->
            result
                .onSuccess { delivered ->
                    status = if (delivered) "Test notification sent"
                    else "Notifications are turned off in your profile"
                    load()
                }
                .onFailure { e -> status = "Could not send test notification: ${e.message}" }
        }
    }

    private fun sendMessage() {
        val replyId = toId
        if (replyId != null) {
            sendTo(replyId)
            return
        }
        val typed = toField.trim().lowercase()
        if (typed.isBlank()) {
            status = "Enter the email of who the message is for"
            return
        }
        sending = true
        findByEmail(typed) { result ->
            val profile = result.getOrNull()
            when {
                result.isFailure -> { status = "Could not search: ${result.exceptionOrNull()?.message}"; sending = false }
                profile == null -> { status = "No user found with that email"; sending = false }
                else -> sendTo(profile.deviceId)
            }
        }
    }

    private fun sendTo(recipientId: String) {
        sending = true
        messageService.send(userId, recipientId, bodyField, role.name) { result ->
            result
                .onSuccess {
                    status = "Message sent"
                    bodyField = ""
                    toField = ""
                    toId = null
                    composing = false
                    load()   // replying clears that chat's notification
                }
                .onFailure { e -> status = e.message }
            sending = false
        }
    }

    private fun reply(m: Message) {
        toId = m.senderId
        toField = names[m.senderId] ?: m.senderId
        bodyField = ""
        composing = true
        status = null
    }

    /** Writes the notifications as a CSV file the user chose in the system file picker. */
    private fun saveCsv(context: Context, uri: Uri) {
        val csv = NotificationCsv.build(items)
        status = try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            "Saved ${items.size} notification(s) to CSV"
        } catch (e: Exception) {
            "Could not save CSV: ${e.message}"
        }
    }

    private fun open(n: Notification) {
        if (n.read) return
        notifications.markRead(n.notificationId) { result ->
            result.onSuccess {
                items = items.map { if (it.notificationId == n.notificationId) it.copy(read = true) else it }
            }
        }
    }

    private fun open(m: Message) {
        if (m.read) return
        messages.markRead(m.messageId) { result ->
            result.onSuccess {
                inbox = inbox.map { if (it.messageId == m.messageId) it.copy(read = true) else it }
            }
        }
    }

    private fun format(time: Long) =
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(time))

    /** Renders inbox items and controls for messaging, CSV export, and test notifications. */
    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { load() }

        val context = LocalContext.current
        val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) saveCsv(context, uri)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = { onBack() }) { Text("Back") }

            Text("Inbox", style = MaterialTheme.typography.headlineMedium)

            Button(
                onClick = { sendTest() },
                modifier = Modifier.fillMaxWidth().testTag("sendTestButton")
            ) { Text("Send test notification") }

            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            if (loading) CircularProgressIndicator()

            Text("Notifications", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(
                onClick = { exporter.launch("notifications.csv") },
                enabled = items.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().testTag("downloadCsvButton")
            ) { Text("Download as CSV") }
            if (!loading && items.isEmpty()) Text("No notifications")
            items.forEach { n ->
                Card(onClick = { open(n) }, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            n.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (n.read) FontWeight.Normal else FontWeight.Bold
                        )
                        Text(n.body)
                        Text(format(n.timestamp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Text("Messages", style = MaterialTheme.typography.titleLarge)

            if (composing) {
                OutlinedTextField(
                    value = toField, onValueChange = { toField = it; toId = null },
                    label = { Text("To (email)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("toField")
                )
                OutlinedTextField(
                    value = bodyField, onValueChange = { bodyField = it },
                    label = { Text("Message") },
                    supportingText = { Text("${bodyField.length}/${MessageService.MAX_LENGTH}") },
                    modifier = Modifier.fillMaxWidth().testTag("bodyField")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { sendMessage() },
                        enabled = !sending,
                        modifier = Modifier.testTag("sendMessageButton")
                    ) { Text("Send") }
                    OutlinedButton(onClick = { composing = false }) { Text("Cancel") }
                }
            } else {
                OutlinedButton(
                    onClick = { composing = true; toId = null; toField = ""; status = null },
                    modifier = Modifier.fillMaxWidth().testTag("newMessageButton")
                ) { Text("New message") }
            }

            if (!loading && inbox.isEmpty()) Text("No messages")
            inbox.forEach { m ->
                Card(onClick = { open(m) }, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "From ${names[m.senderId] ?: m.senderId}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (m.read) FontWeight.Normal else FontWeight.Bold
                        )
                        Text(m.text)
                        Text(format(m.timestamp), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { reply(m) }) { Text("Reply") }
                    }
                }
            }
        }
    }
}