/*
 * Persists in-app notifications in Firestore behind an interface used by the service and inbox.
 * The administrator's notification log view is still unwired.
 */
package com.example.campreservation

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

// Interface so the service and screens can be tested with a fake (no Firebase needed)
/** Defines the persistence operations for in-app notifications. */
interface NotificationStore {
    /**
     * Stores a notification by ID, replacing a record with the same ID.
     *
     * @param notification Record to store.
     * @param onDone Receives the write result.
     */
    fun add(notification: Notification, onDone: (Result<Unit>) -> Unit = {})
    /**
     * Loads the recipient's notifications, newest first.
     *
     * @param recipientId ID of the recipient whose inbox is being loaded.
     * @param callback Receives the records or a load failure.
     */
    fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit)
    /**
     * Sets the stored read flag on a notification.
     *
     * @param notificationId ID of the notification to mark as read.
     * @param onDone Receives the update result.
     */
    fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit = {})
}

/** Implements [NotificationStore] using the Firestore notifications collection. */
class NotificationLog : NotificationStore {

    private val ref by lazy { Firebase.firestore.collection("notifications") }

    /**
     * Stores a notification by ID, replacing a record with the same ID.
     *
     * @param notification Record to store.
     * @param onDone Receives the write result.
     */
    override fun add(notification: Notification, onDone: (Result<Unit>) -> Unit) {
        ref.document(notification.notificationId).set(notification)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener {
                Log.e(TAG, "add failed", it)
                onDone(Result.failure(it))
            }
    }

    // Sorted in memory so no composite Firestore index is required
    /**
     * Loads the recipient's notifications, newest first.
     *
     * @param recipientId ID of the recipient whose inbox is being loaded.
     * @param callback Receives the records or a load failure.
     */
    override fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit) {
        ref.whereEqualTo("recipientId", recipientId).get()
            .addOnSuccessListener { snap ->
                callback(Result.success(snap.toObjects(Notification::class.java).sortedByDescending { it.timestamp }))
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    /**
     * Sets the stored read flag on a notification.
     *
     * @param notificationId ID of the notification to mark as read.
     * @param onDone Receives the update result.
     */
    override fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit) {
        ref.document(notificationId).update("read", true)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener { onDone(Result.failure(it)) }
    }

    /** Logging tag for notification storage failures. */
    companion object {
        private const val TAG = "NotificationLog"
    }
}