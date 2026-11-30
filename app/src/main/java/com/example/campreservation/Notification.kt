/*
 * Defines the in-app notification record stored for an inbox recipient.
 */
package com.example.campreservation

import java.util.UUID

// Defaults on every field so Firestore can build it with toObjects()
/**
 * Stores display content and read status for an in-app notification.
 *
 * @constructor Creates a notification record with defaults for Firestore deserialization.
 * @param notificationId Firestore document ID.
 * @param recipientId Device ID of the recipient.
 * @param title Heading shown in the inbox.
 * @param body Text shown to the recipient.
 * @param type Stored category such as GENERAL or TEST.
 * @param timestamp Creation time in epoch milliseconds.
 * @param read Whether the recipient has marked the notification as read.
 */
data class Notification(
    val notificationId: String = UUID.randomUUID().toString(),
    val recipientId: String = "",
    val title: String = "",
    val body: String = "",
    val type: String = "GENERAL",
    val timestamp: Long = System.currentTimeMillis(),
    val read: Boolean = false
)