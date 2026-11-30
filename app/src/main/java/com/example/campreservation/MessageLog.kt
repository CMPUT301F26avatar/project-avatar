/*
 * Persists messages in Firestore behind an interface used by the entrant inbox.
 * The administrator's message log view is still unwired.
 */
package com.example.campreservation

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/** Defines the persistence operations for inbox messages. */
interface MessageStore {
    /**
     * Stores a message by ID, replacing a record with the same ID.
     *
     * @param message Record to store.
     * @param onDone Receives the write result.
     */
    fun add(message: Message, onDone: (Result<Unit>) -> Unit = {})
    /**
     * Loads the recipient's messages, newest first.
     *
     * @param recipientId ID of the recipient whose inbox is being loaded.
     * @param callback Receives the records or a load failure.
     */
    fun forRecipient(recipientId: String, callback: (Result<List<Message>>) -> Unit)
    /**
     * Sets the stored read flag on a message.
     *
     * @param messageId ID of the message to mark as read.
     * @param onDone Receives the update result.
     */
    fun markRead(messageId: String, onDone: (Result<Unit>) -> Unit = {})
}

/** Implements [MessageStore] using the Firestore messages collection. */
class MessageLog : MessageStore {

    private val ref by lazy { Firebase.firestore.collection("messages") }

    /**
     * Stores a message by ID, replacing a record with the same ID.
     *
     * @param message Record to store.
     * @param onDone Receives the write result.
     */
    override fun add(message: Message, onDone: (Result<Unit>) -> Unit) {
        ref.document(message.messageId).set(message)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener {
                Log.e(TAG, "add failed", it)
                onDone(Result.failure(it))
            }
    }

    /**
     * Loads the recipient's messages, newest first.
     *
     * @param recipientId ID of the recipient whose inbox is being loaded.
     * @param callback Receives the records or a load failure.
     */
    override fun forRecipient(recipientId: String, callback: (Result<List<Message>>) -> Unit) {
        ref.whereEqualTo("recipientId", recipientId).get()
            .addOnSuccessListener { snap ->
                callback(Result.success(snap.toObjects(Message::class.java).sortedByDescending { it.timestamp }))
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    /**
     * Sets the stored read flag on a message.
     *
     * @param messageId ID of the message to mark as read.
     * @param onDone Receives the update result.
     */
    override fun markRead(messageId: String, onDone: (Result<Unit>) -> Unit) {
        ref.document(messageId).update("read", true)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener { onDone(Result.failure(it)) }
    }

    /** Logging tag for message storage failures. */
    companion object {
        private const val TAG = "MessageLog"
    }
}