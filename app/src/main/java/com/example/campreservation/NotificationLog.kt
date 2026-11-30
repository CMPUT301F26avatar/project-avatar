package com.example.campreservation

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

// Interface so the service and screens can be tested with a fake (no Firebase needed)
interface NotificationStore {
    fun add(notification: Notification, onDone: (Result<Unit>) -> Unit = {})
    fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit)
    fun sentBy(senderId: String, callback: (Result<List<Notification>>) -> Unit)   // US 02.10.02
    fun all(callback: (Result<List<Notification>>) -> Unit)                        // US 03.08.01
    fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit = {})

    /** Deletes the MESSAGE notifications that [recipientId] has from the chat with [relatedUserId]. */
    fun deleteForChat(recipientId: String, relatedUserId: String, onDone: (Result<Unit>) -> Unit = {})
}

class NotificationLog : NotificationStore {

    private val ref by lazy { Firebase.firestore.collection("notifications") }

    override fun add(notification: Notification, onDone: (Result<Unit>) -> Unit) {
        ref.document(notification.notificationId).set(notification)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener {
                Log.e(TAG, "add failed", it)
                onDone(Result.failure(it))
            }
    }

    // Sorted in memory so no composite Firestore index is required
    override fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit) =
        query(ref.whereEqualTo("recipientId", recipientId), callback)

    override fun sentBy(senderId: String, callback: (Result<List<Notification>>) -> Unit) =
        query(ref.whereEqualTo("senderId", senderId), callback)

    override fun all(callback: (Result<List<Notification>>) -> Unit) = query(ref, callback)

    override fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit) {
        ref.document(notificationId).update("read", true)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener { onDone(Result.failure(it)) }
    }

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

    companion object {
        private const val TAG = "NotificationLog"
    }
}