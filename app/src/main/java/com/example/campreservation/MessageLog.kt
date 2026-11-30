package com.example.campreservation

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

interface MessageStore {
    fun add(message: Message, onDone: (Result<Unit>) -> Unit = {})
    fun forRecipient(recipientId: String, callback: (Result<List<Message>>) -> Unit)
    fun forUser(userId: String, callback: (Result<List<Message>>) -> Unit)         // sent or received
    fun all(callback: (Result<List<Message>>) -> Unit)                              // US 03.12.01
    fun markRead(messageId: String, onDone: (Result<Unit>) -> Unit = {})
}

class MessageLog : MessageStore {

    private val ref by lazy { Firebase.firestore.collection("messages") }

    override fun add(message: Message, onDone: (Result<Unit>) -> Unit) {
        ref.document(message.messageId).set(message)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener {
                Log.e(TAG, "add failed", it)
                onDone(Result.failure(it))
            }
    }

    override fun forRecipient(recipientId: String, callback: (Result<List<Message>>) -> Unit) {
        ref.whereEqualTo("recipientId", recipientId).get()
            .addOnSuccessListener { snap ->
                callback(Result.success(snap.toObjects(Message::class.java).sortedByDescending { it.timestamp }))
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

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

    override fun all(callback: (Result<List<Message>>) -> Unit) {
        ref.get()
            .addOnSuccessListener { snap ->
                callback(Result.success(snap.toObjects(Message::class.java).sortedByDescending { it.timestamp }))
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    override fun markRead(messageId: String, onDone: (Result<Unit>) -> Unit) {
        ref.document(messageId).update("read", true)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener { onDone(Result.failure(it)) }
    }

    companion object {
        private const val TAG = "MessageLog"
    }
}