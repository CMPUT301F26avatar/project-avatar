/*
 * Defines a message shown in the entrant inbox.
 * The current UI reads messages from storage and has no compose action.
 */
package com.example.campreservation

import java.util.UUID

/**
 * Stores sender, recipient, text, and read status for an inbox message.
 *
 * @constructor Creates a message with a generated ID and unread status by default.
 * @param messageId Firestore document ID.
 * @param senderId ID of the sender.
 * @param recipientId ID of the recipient.
 * @param text Message body.
 * @param timestamp Creation time in epoch milliseconds.
 * @param read Whether the recipient has marked the message as read.
 */
data class Message(
    val messageId: String = UUID.randomUUID().toString(),
    val senderId: String = "",
    val recipientId: String = "",
    val text: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val read: Boolean = false
)