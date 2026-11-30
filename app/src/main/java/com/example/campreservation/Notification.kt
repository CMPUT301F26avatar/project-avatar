package com.example.campreservation

import java.util.UUID

// Defaults on every field so Firestore can build it with toObjects()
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

