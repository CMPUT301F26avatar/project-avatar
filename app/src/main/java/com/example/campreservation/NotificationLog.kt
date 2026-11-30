/*
 * Persists notifications for recipient inboxes, owner sent history, and administrative logs.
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
     * Loads notifications recorded as sent by a given user, newest first.
     *
     * @param senderId Device ID of the sender.
     * @param callback Receives notifications or a load failure.
     */
    fun sentBy(senderId: String, callback: (Result<List<Notification>>) -> Unit)   // US 02.10.02
    /**
     * Loads all notifications, newest first.
     *
     * @param callback Receives notifications or a load failure.
     */
    fun all(callback: (Result<List<Notification>>) -> Unit)                        // US 03.08.01
    /**
     * Sets the stored read flag on a notification.
     *
     * @param notificationId ID of the notification to mark as read.
     * @param onDone Receives the update result.
     */
    fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit = {})

    /**
     * Deletes message notifications for a recipient's chat with one other user.
     *
     * @param recipientId Device ID of the recipient.
     * @param relatedUserId Device ID of the other person in the chat.
     * @param onDone Receives the query or deletion result.
     */
    fun deleteForChat(recipientId: String, relatedUserId: String, onDone: (Result<Unit>) -> Unit = {})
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
    override fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit) =
        query(ref.whereEqualTo("recipientId", recipientId), callback)

    /**
     * Loads notifications recorded as sent by a given user, newest first.
     *
     * @param senderId Device ID of the sender.
     * @param callback Receives notifications or a load failure.
     */
    override fun sentBy(senderId: String, callback: (Result<List<Notification>>) -> Unit) =
        query(ref.whereEqualTo("senderId", senderId), callback)

    /**
     * Loads all notifications, newest first.
     *
     * @param callback Receives notifications or a load failure.
     */
    override fun all(callback: (Result<List<Notification>>) -> Unit) = query(ref, callback)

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

    /**
     * Deletes message notifications for a recipient's chat with one other user.
     *
     * @param recipientId Device ID of the recipient.
     * @param relatedUserId Device ID of the other person in the chat.
     * @param onDone Receives the query or deletion result.
     */
    override fun deleteForChat(recipientId: String, relatedUserId: String, onDone: (Result<Unit>) -> Unit) {
        ref.whereEqualTo("recipientId", recipientId)
            .whereEqualTo("relatedUserId", relatedUserId)
            .get()
            .addOnSuccessListener { snap ->
                val batch = Firebase.firestore.batch()
                snap.documents.forEach { doc ->
                    if (doc.getString("type") == NotificationType.MESSAGE) batch.delete(doc.reference)
                }
                batch.commit()
                    .addOnSuccessListener { onDone(Result.success(Unit)) }
                    .addOnFailureListener { onDone(Result.failure(it)) }
            }
            .addOnFailureListener { onDone(Result.failure(it)) }
    }

    private fun query(q: com.google.firebase.firestore.Query, callback: (Result<List<Notification>>) -> Unit) {
        q.get()
            .addOnSuccessListener { snap ->
                callback(Result.success(snap.toObjects(Notification::class.java).sortedByDescending { it.timestamp }))
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    /** Logging tag for notification storage failures. */
    companion object {
        private const val TAG = "NotificationLog"
    }
}