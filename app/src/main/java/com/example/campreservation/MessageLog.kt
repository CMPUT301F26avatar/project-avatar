/*
 * Persists messages and supports recipient, conversation, and administrator log queries.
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
     * Loads messages sent or received by a user, newest first.
     *
     * @param userId Device ID of the user whose sent and received messages are requested.
     * @param callback Receives messages or a load failure.
     */
    fun forUser(userId: String, callback: (Result<List<Message>>) -> Unit)         // sent or received
    /**
     * Loads the application-wide message log, newest first.
     *
     * @param callback Receives messages or a load failure.
     */
    fun all(callback: (Result<List<Message>>) -> Unit)                              // US 03.12.01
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
     * Loads messages sent or received by a user, newest first.
     *
     * @param userId Device ID of the user whose sent and received messages are requested.
     * @param callback Receives messages or a load failure.
     */
    override fun forUser(userId: String, callback: (Result<List<Message>>) -> Unit) {
        val found = mutableMapOf<String, Message>()
        var remaining = 2
        var failure: Exception? = null
        fun done() {
            remaining--
            if (remaining > 0) return
            val error = failure
            if (error != null) callback(Result.failure(error))
            else callback(Result.success(found.values.sortedByDescending { it.timestamp }))
        }
        listOf("senderId", "recipientId").forEach { field ->
            ref.whereEqualTo(field, userId).get()
                .addOnSuccessListener { snap ->
                    snap.toObjects(Message::class.java).forEach { found[it.messageId] = it }
                    done()
                }
                .addOnFailureListener { failure = it; done() }
        }
    }

    /**
     * Loads the application-wide message log, newest first.
     *
     * @param callback Receives messages or a load failure.
     */
    override fun all(callback: (Result<List<Message>>) -> Unit) {
        ref.get()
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