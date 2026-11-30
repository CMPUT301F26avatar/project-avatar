/*
 * Persists membership in Firestore and coordinates lottery entry changes with draws.
 * The entrant screen does not yet call the join or leave operations.
 */
package com.example.campreservation

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Stores one entry per entrant ID. Lottery-backed waitlists update a membership version so a concurrent draw can detect changes.
 *
 * @constructor Creates a waitlist backed by a lottery or a standalone Firestore collection.
 * @param db Firestore instance used for collections and transactions.
 * @param collectionName Collection used without a lottery document.
 * @param lotteryDocument Lottery whose entrants subcollection stores entries, when supplied.
 */
class Waitlist(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val collectionName: String = "entrants",
    private val lotteryDocument: DocumentReference? = null
) {
    private val collection get() = lotteryDocument?.collection("entrants") ?: db.collection(collectionName)

    /**
     * Checks whether the waitlist contains an entry for the specified entrant.
     *
     * @param id Entrant ID to look up.
     * @return True when the entry document exists.
     */
    suspend fun contains(id: String): Boolean = collection.document(id).get().await().exists()

    /**
     * Creates or replaces an entry. A lottery-backed list requires open registration.
     *
     * @param id Entrant ID used as the document ID.
     * @param name Display name stored with the entry.
     */
    suspend fun addEntrant(id: String, name: String) {
        val entry = collection.document(id)
        val listing = lotteryDocument
        if (listing == null) {
            entry.set(mapOf("name" to name)).await()
            return
        }
        db.runTransaction { transaction ->
            val lottery = transaction.get(listing).toObject(Lottery::class.java)
            check(lottery?.acceptsEntries(System.currentTimeMillis()) == true) { "Registration is closed" }
            transaction.update(listing, "waitlistVersion", FieldValue.increment(1))
            transaction.set(entry, mapOf("name" to name))
        }.await()
    }

    /**
     * Removes an existing entry. For a lottery-backed list, removal of an existing entry requires an undrawn lottery.
     *
     * @param id Entrant ID to remove.
     */
    suspend fun removeEntrant(id: String) {
        val entry = collection.document(id)
        val listing = lotteryDocument
        if (listing == null) {
            entry.delete().await()
            return
        }
        db.runTransaction { transaction ->
            if (transaction.get(entry).exists()) {
                check(transaction.get(listing).getBoolean("drawn") != true) { "Lottery has already been drawn" }
                transaction.update(listing, "waitlistVersion", FieldValue.increment(1))
                transaction.delete(entry)
            }
        }.await()
    }
}

// Example usage from a coroutine (e.g. viewModelScope.launch { ... })
/** Demonstrates adding and removing a sample entrant in the standalone Firestore waitlist. */
suspend fun runWaitlist() {
    val waitlist = Waitlist()
    waitlist.addEntrant("user123", "Alex")
    waitlist.removeEntrant("user123")
}
