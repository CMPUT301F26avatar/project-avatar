package com.example.campreservation

import java.util.UUID

data class BroadcastSummary(val sent: Int, val skipped: Int, val failed: Int)

/**
 * Sends notifications and respects the recipient's profile setting (notificationsEnabled, US 01.10.01).
 *
 * Usage:  NotificationService(NotificationLog(), profileRepository::findProfile)
 *
 * send() succeeds with true  -> stored in the recipient's inbox
 *                       false -> recipient has notifications turned off, nothing stored
 */
class NotificationService(
    private val log: NotificationStore,
    private val findProfile: (String, (Result<Profile?>) -> Unit) -> Unit
) {

    fun send(
        recipientId: String,
        title: String,
        body: String,
        type: String = NotificationType.GENERAL,
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        deliver(Notification(recipientId = recipientId, title = title, body = body, type = type), onResult)
    }

    fun sendTest(recipientId: String, onResult: (Result<Boolean>) -> Unit = {}) {
        send(recipientId, "Test notification", "This is a test notification.", NotificationType.TEST, onResult)
    }

    /** A "new message" notification that remembers which chat it belongs to. */
    fun notifyMessage(recipientId: String, fromUserId: String, onResult: (Result<Boolean>) -> Unit = {}) {
        deliver(
            Notification(
                recipientId = recipientId, relatedUserId = fromUserId,
                title = "New message", body = "You have a new message.", type = NotificationType.MESSAGE
            ),
            onResult
        )
    }

    /** Removes the message notifications [userId] has from the chat with [otherId] (called when they reply). */
    fun clearChat(userId: String, otherId: String, onDone: (Result<Unit>) -> Unit = {}) {
        log.deleteForChat(userId, otherId, onDone)
    }

    /** Looks up a user's profile (used to show names in the inbox and chats). */
    fun profileOf(userId: String, onResult: (Result<Profile?>) -> Unit) {
        findProfile(userId, onResult)
    }

    // ---- Calls for the lottery and reservation code (system notifications) ----

    /** US 01.03.01 */
    fun notifyWin(recipientId: String, campName: String, onResult: (Result<Boolean>) -> Unit = {}) {
        send(
            recipientId, "You won the lottery!",
            "You were selected for $campName. Open the app to choose your dates and reserve.",
            NotificationType.WIN, onResult
        )
    }

    /** US 01.03.02 */
    fun notifyLoss(recipientId: String, campName: String, onResult: (Result<Boolean>) -> Unit = {}) {
        send(
            recipientId, "Lottery result",
            "You were not selected for $campName this time.",
            NotificationType.LOSE, onResult
        )
    }

    /** US 01.05.01 / 01.05.02. details = dates, price, etc. */
    fun notifyReservationConfirmed(
        recipientId: String, campName: String, details: String = "",
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        send(
            recipientId, "Reservation confirmed",
            "Your reservation at $campName is confirmed. $details".trim(),
            NotificationType.RESERVATION, onResult
        )
    }

    /** US 01.07.02 */
    fun notifyCancellationConfirmed(
        recipientId: String, campName: String, details: String = "",
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        send(
            recipientId, "Reservation cancelled",
            "Your reservation at $campName was cancelled. $details".trim(),
            NotificationType.CANCELLATION, onResult
        )
    }

    // ---- Owner broadcast (US 02.10.01) ----

    /**
     * Sends one notification per recipient (the owner's waitlist). Entrants who turned notifications
     * off are skipped. All copies share a batchId so the owner's sent list can group them.
     */
    fun broadcast(
        senderId: String,
        recipientIds: List<String>,
        title: String,
        body: String,
        onResult: (Result<BroadcastSummary>) -> Unit = {}
    ) {
        if (senderId.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Sender is required")))
            return
        }
        if (title.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Title can not be empty")))
            return
        }
        if (body.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Message can not be empty")))
            return
        }
        val targets = recipientIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (targets.isEmpty()) {
            onResult(Result.success(BroadcastSummary(0, 0, 0)))
            return
        }

        val batchId = UUID.randomUUID().toString()
        var sent = 0
        var skipped = 0
        var failed = 0
        var done = 0
        for (id in targets) {
            val notification = Notification(
                recipientId = id, senderId = senderId, batchId = batchId,
                title = title.trim(), body = body.trim(), type = NotificationType.OWNER
            )
            deliver(notification) { result ->
                if (result.isFailure) failed++
                else if (result.getOrNull() == true) sent++
                else skipped++
                done++
                if (done == targets.size) onResult(Result.success(BroadcastSummary(sent, skipped, failed)))
            }
        }
    }

    // ---- Shared delivery: checks the recipient's preference, then stores ----

    private fun deliver(notification: Notification, onResult: (Result<Boolean>) -> Unit) {
        if (notification.recipientId.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Recipient is required")))
            return
        }

        findProfile(notification.recipientId) { profileResult ->
            val error = profileResult.exceptionOrNull()
            if (error != null) {
                onResult(Result.failure(error))
            } else {
                val profile = profileResult.getOrNull()
                if (profile != null && profile.disableNotifications()) {
                    // Recipient turned notifications off: skip, store nothing
                    onResult(Result.success(false))
                } else {
                    store(notification, onResult)
                }
            }
        }
    }

    private fun store(notification: Notification, onResult: (Result<Boolean>) -> Unit) {
        val callback: (Result<Unit>) -> Unit = { saved ->
            val saveError = saved.exceptionOrNull()
            if (saveError == null) {
                onResult(Result.success(true))
            } else {
                onResult(Result.failure(saveError))
            }
        }
        log.add(notification, callback)
    }
}