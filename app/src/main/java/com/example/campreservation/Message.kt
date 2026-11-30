/*
 * Defines the message record shared by the entrant and owner inboxes and the administrator log.
 */
package com.example.campreservation

import java.util.UUID

/**
 * Stores message content, sender identity and role, recipient, and read status.
 *
 * @constructor Creates a message with a generated ID and unread status by default.
 * @param messageId Firestore document ID.
 * @param senderId Device ID of the sender.
 * @param senderRole The sender's role name as shown in log filters.
 * @param recipientId Device ID of the recipient.
 * @param text Message body.
 * @param timestamp Creation time in epoch milliseconds.
 * @param read Whether the recipient has marked the message as read.
 */
data class Message(
    val messageId: String = UUID.randomUUID().toString(),
    val senderId: String = "",
    val senderRole: String = "",    // ENTRANT / OWNER / ADMIN, so the admin log can show who wrote it
    val recipientId: String = "",
    val text: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val read: Boolean = false
)