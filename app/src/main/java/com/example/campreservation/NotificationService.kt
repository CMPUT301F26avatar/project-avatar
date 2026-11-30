/*
 * Delivers in-app notifications and owner broadcasts while honoring the recipient's notification preference.
 */
package com.example.campreservation

import java.util.UUID

/**
 * Record of the results of an owner broadcast.
 *
 * @constructor Creates the delivery summary for the processed recipients.
 * @param sent Number of notifications stored.
 * @param skipped Number of recipients whose preferences prevented delivery.
 * @param failed Number of recipient deliveries that failed.
 */
data class BroadcastSummary(val sent: Int, val skipped: Int, val failed: Int)

/**
 * Delivers notifications to the in-app inbox and skips delivery for recipients who opted out.
 *
 * @constructor Creates a service with a notification store and a profile lookup.
 * @param log Store that persists delivered notifications.
 * @param findProfile Function that looks up the recipient's profile by device ID.
 */
class NotificationService(
    private val log: NotificationStore,
    private val findProfile: (String, (Result<Profile?>) -> Unit) -> Unit
) {

    /**
     * Checks the recipient's preference and stores a notification when enabled or when no profile exists.
     *
     * @param recipientId Device ID that receives the notification.
     * @param title Notification heading.
     * @param body Notification text.
     * @param type Stored notification category.
     * @param onResult Receives true when stored, false when the recipient opted out, or a failure.
     */
    fun send(
        recipientId: String,
        title: String,
        body: String,
        type: String = NotificationType.GENERAL,
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        deliver(Notification(recipientId = recipientId, title = title, body = body, type = type), onResult)
    }

    /**
     * Sends a test notification through the same preference check as other notifications.
     *
     * @param recipientId Device ID that receives the test notification.
     * @param onResult Receives true when stored, false when skipped, or a failure.
     */
    fun sendTest(recipientId: String, onResult: (Result<Boolean>) -> Unit = {}) {
        send(recipientId, "Test notification", "This is a test notification.", NotificationType.TEST, onResult)
    }

    /**
     * Sends a new-message notification associated with the sender's chat.
     *
     * @param recipientId Device ID receiving the notification.
     * @param fromUserId Device ID of the other chat participant.
     * @param onResult Receives the delivery result.
     */
    fun notifyMessage(recipientId: String, fromUserId: String, onResult: (Result<Boolean>) -> Unit = {}) {
        deliver(
            Notification(
                recipientId = recipientId, relatedUserId = fromUserId,
                title = "New message", body = "You have a new message.", type = NotificationType.MESSAGE
            ),
            onResult
        )
    }

    /**
     * Clears a user's message notifications from one chat.
     *
     * @param userId Device ID whose notifications should be cleared.
     * @param otherId Device ID of the other chat participant.
     * @param onDone Receives the operation result.
     */
    fun clearChat(userId: String, otherId: String, onDone: (Result<Unit>) -> Unit = {}) {
        log.deleteForChat(userId, otherId, onDone)
    }

    /**
     * Looks up a profile for use in inbox and chat views.
     *
     * @param userId Device ID to look up.
     * @param onResult Receives the profile, null when missing, or a failure.
     */
    fun profileOf(userId: String, onResult: (Result<Profile?>) -> Unit) {
        findProfile(userId, onResult)
    }

    // ---- Calls for the lottery and reservation code (system notifications) ----

    /**
     * Sends a lottery win notification.
     *
     * @param recipientId Device ID of the winner.
     * @param campName Campsite name shown in the notification.
     * @param onResult Receives the delivery result.
     */
    fun notifyWin(recipientId: String, campName: String, onResult: (Result<Boolean>) -> Unit = {}) {
        send(
            recipientId, "You won the lottery!",
            "You were selected for $campName. Open the app to choose your dates and reserve.",
            NotificationType.WIN, onResult
        )
    }

    /**
     * Sends a lottery loss notification.
     *
     * @param recipientId Device ID of the entrant.
     * @param campName Campsite name shown in the notification.
     * @param onResult Receives the delivery result.
     */
    fun notifyLoss(recipientId: String, campName: String, onResult: (Result<Boolean>) -> Unit = {}) {
        send(
            recipientId, "Lottery result",
            "You were not selected for $campName this time.",
            NotificationType.LOSE, onResult
        )
    }

    /**
     * Sends a confirmation for a completed reservation.
     *
     * @param recipientId Device ID receiving the confirmation.
     * @param campName Campsite name shown in the notification.
     * @param details Optional booking details included in the message.
     * @param onResult Receives the delivery result.
     */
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

    /**
     * Sends a confirmation that a reservation was cancelled.
     *
     * @param recipientId Device ID receiving the confirmation.
     * @param campName Campsite name shown in the notification.
     * @param details Optional cancellation details included in the message.
     * @param onResult Receives the delivery result.
     */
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
     * Sends a single owner's announcement to the supplied recipient IDs and groups delivered copies by batch.
     *
     * @param senderId Device ID of the owner.
     * @param recipientIds List of intended recipients.
     * @param title Announcement title.
     * @param body Announcement text.
     * @param onResult Receives aggregate delivery counts or a validation failure.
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