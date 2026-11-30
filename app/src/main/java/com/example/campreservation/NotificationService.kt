/*
 * Creates in-app notifications after checking the recipient's profile preference.
 * The inbox can send a test notification. Lottery events do not yet call this service.
 */
package com.example.campreservation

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
        type: String = "GENERAL",
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        if (recipientId.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Recipient is required")))
            return
        }

        findProfile(recipientId) { profileResult ->
            val error = profileResult.exceptionOrNull()
            if (error != null) {
                onResult(Result.failure(error))
            } else {
                val profile = profileResult.getOrNull()
                if (profile != null && profile.disableNotifications()) {
                    // Recipient turned notifications off: skip, store nothing
                    onResult(Result.success(false))
                } else {
                    store(recipientId, title, body, type, onResult)
                }
            }
        }
    }

    private fun store(
        recipientId: String,
        title: String,
        body: String,
        type: String,
        onResult: (Result<Boolean>) -> Unit
    ) {
        val notification = Notification(
            recipientId = recipientId,
            title = title,
            body = body,
            type = type
        )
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

    /**
     * Sends a test notification through the same preference check as other notifications.
     *
     * @param recipientId Device ID that receives the test notification.
     * @param onResult Receives true when stored, false when skipped, or a failure.
     */
    fun sendTest(recipientId: String, onResult: (Result<Boolean>) -> Unit = {}) {
        send(recipientId, "Test notification", "This is a test notification.", "TEST", onResult)
    }
}