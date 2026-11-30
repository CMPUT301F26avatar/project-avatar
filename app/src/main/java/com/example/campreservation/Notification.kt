/*
 * Defines the notification record and category values used by inboxes, owner broadcasts, and administrative logs.
 */
package com.example.campreservation

import java.util.UUID

// Defaults on every field so Firestore can build it with toObjects()
/**
 * Stores inbox content, delivery metadata, and read status.
 *
 * @constructor Creates a notification record with defaults for Firestore deserialization.
 * @param notificationId Firestore document ID.
 * @param recipientId Device ID of the intended recipient.
 * @param senderId Device ID of the sender, or blank for a system notification.
 * @param batchId Shared identifier for copies of one broadcast, when present.
 * @param title Heading shown in the inbox.
 * @param body Notification text.
 * @param type Stored notification category.
 * @param timestamp Creation time in epoch milliseconds.
 * @param read Whether the recipient has marked the notification as read.
 * @param relatedUserId Other chat participant for message notifications.
 */
data class Notification(
    val notificationId: String = UUID.randomUUID().toString(),
    val recipientId: String = "",
    val senderId: String = "",      // blank = sent by the system (lottery results, confirmations)
    val batchId: String = "",       // groups the copies of one owner broadcast (US 02.10.02)
    val title: String = "",
    val body: String = "",
    val type: String = NotificationType.GENERAL,
    val timestamp: Long = System.currentTimeMillis(),
    val read: Boolean = false,
    val relatedUserId: String = ""  // for MESSAGE notifications: the other person in the chat
)

/** Defines category strings used when storing and displaying notifications. */
object NotificationType {
    const val GENERAL = "GENERAL"
    const val WIN = "WIN"                       // US 01.03.01
    const val LOSE = "LOSE"                     // US 01.03.02
    const val RESERVATION = "RESERVATION"       // US 01.05.02
    const val CANCELLATION = "CANCELLATION"     // US 01.07.02
    const val OWNER = "OWNER"                   // US 02.10.01
    const val MESSAGE = "MESSAGE"
    const val TEST = "TEST"
}

