/*
 * Validates and sends messages. Successful sends can notify the recipient and clear the sender's older notifications for that chat.
 */
package com.example.campreservation

/**
 * Stores validated messages and optionally sends an in-app notification.
 *
 * @constructor Creates a service with a message store and an optional notifier.
 * @param log Store used to persist messages.
 * @param notifier Service used to clear chat notifications and alert the recipient.
 */
class MessageService(
    private val log: MessageStore,
    private val notifier: NotificationService? = null
) {

    /**
     * Checks the sender, recipient, and message text.
     *
     * @param senderId Device ID of the sender.
     * @param recipientId Device ID of the recipient.
     * @param text Message body to validate.
     * @return A validation message, or null when it is valid.
     */
    fun validate(senderId: String, recipientId: String, text: String): String? {
        if (senderId.isBlank()) return "Sender is required"
        if (recipientId.isBlank()) return "Enter who the message is for"
        if (text.isBlank()) return "Message can not be empty"
        if (text.trim().length > MAX_LENGTH) return "Message is too long (max $MAX_LENGTH characters)"
        return null
    }

    /**
     * Validates, trims, and stores a message. Self-messages skip notification delivery.
     *
     * @param senderId Device ID of the sender.
     * @param recipientId Device ID of the recipient.
     * @param text Message body.
     * @param senderRole Stored role name of the sender.
     * @param onResult Receives the stored message or a validation or write failure.
     */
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

    /** Validation limits shared by the message service. */
    companion object {
        const val MAX_LENGTH = 500
    }
}