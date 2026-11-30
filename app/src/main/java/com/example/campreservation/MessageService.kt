package com.example.campreservation

/**
 * Sends messages between users (entrant <-> owner, US 01.14.01 and 02.12.01). After a message is
 * saved, the recipient is also sent a notification (skipped if they turned notifications off).
 *
 * Usage:  MessageService(MessageLog(), notificationService)
 */
class MessageService(
    private val log: MessageStore,
    private val notifier: NotificationService? = null
) {

    /** Returns an error message to show the user, or null if the message is fine to send. */
    fun validate(senderId: String, recipientId: String, text: String): String? {
        if (senderId.isBlank()) return "Sender is required"
        if (recipientId.isBlank()) return "Enter who the message is for"
        if (text.isBlank()) return "Message can not be empty"
        if (text.trim().length > MAX_LENGTH) return "Message is too long (max $MAX_LENGTH characters)"
        return null
    }

    fun send(
        senderId: String,
        recipientId: String,
        text: String,
        senderRole: String = "",
        onResult: (Result<Message>) -> Unit = {}
    ) {
        val problem = validate(senderId, recipientId, text)
        if (problem != null) {
            onResult(Result.failure(IllegalArgumentException(problem)))
            return
        }

        val message = Message(
            senderId = senderId.trim(),
            senderRole = senderRole,
            recipientId = recipientId.trim(),
            text = text.trim()
        )
        val callback: (Result<Unit>) -> Unit = { saved ->
            val error = saved.exceptionOrNull()
            if (error != null) {
                onResult(Result.failure(error))
            } else {
                // A failed or skipped notification never fails the message itself
                if (notifier != null && message.senderId != message.recipientId) {
                    notifier.clearChat(message.senderId, message.recipientId)   // replying clears that chat's notifications
                    notifier.notifyMessage(message.recipientId, message.senderId)
                }
                onResult(Result.success(message))
            }
        }
        log.add(message, callback)
    }

    companion object {
        const val MAX_LENGTH = 500
    }
}