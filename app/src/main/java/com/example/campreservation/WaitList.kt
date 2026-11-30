/*
 * Persists membership and enforces registration limits while coordinating lottery entry changes with draws.
 */
package com.example.campreservation

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/**
 * Represents one current waitlist member.
 *
 * @constructor Creates a row for an entrant on the waitlist.
 * @param entrantId ID used as the entry document ID.
 * @param name Display name stored on the entry.
 */
data class WaitlistEntry(val entrantId: String, val name: String)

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
     * Lists current waitlist members.
     *
     * @return Entries sorted by name and then entrant ID.
     */
    suspend fun entrants(): List<WaitlistEntry> = collection.get().await().documents
        .map { WaitlistEntry(it.id, it.getString("name").orEmpty()) }
        .sortedWith(compareBy(WaitlistEntry::name, WaitlistEntry::entrantId))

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

        val legacy = legacyCount(listing)
        db.runTransaction { transaction ->
            val snapshot = transaction.get(listing)
            val lottery = checkNotNull(snapshot.toObject(Lottery::class.java)) { "Lottery does not exist" }
            if (transaction.get(entry).exists()) return@runTransaction
            check(lottery.acceptsEntries(System.currentTimeMillis())) { "Registration is closed" }
            val count = snapshot.getLong("waitlistCount") ?: checkNotNull(legacy).countAt(snapshot)
            check(lottery.waitlistCapacity == null || count < lottery.waitlistCapacity) { "Waitlist is full" }
            transaction.update(listing, mapOf(
                "waitlistCount" to count + 1,
                "waitlistVersion" to FieldValue.increment(1)
            ))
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

        val legacy = legacyCount(listing)
        db.runTransaction { transaction ->
            val snapshot = transaction.get(listing)
            if (!transaction.get(entry).exists()) return@runTransaction
            check(snapshot.exists()) { "Lottery does not exist" }
            check(snapshot.getBoolean("drawn") != true) { "Lottery has already been drawn" }
            val count = snapshot.getLong("waitlistCount") ?: checkNotNull(legacy).countAt(snapshot)
            transaction.update(listing, mapOf(
                "waitlistCount" to count - 1,
                "waitlistVersion" to FieldValue.increment(1)
            ))
            transaction.delete(entry)
        }.await()
    }

    /** Helpers that read membership counts from legacy lottery records. */
    companion object {
        /**
         * Reads a fallback count and membership version for older lottery records.
         *
         * @param listing Canonical lottery document.
         * @return Fallback count for an uninitialized record, or null when the stored count is already available.
         */
        internal suspend fun legacyCount(listing: DocumentReference): WaitlistCount? {
            val snapshot = listing.get(Source.SERVER).await()
            if (snapshot.getLong("waitlistCount") != null) return null
            val count = listing.collection("entrants").get(Source.SERVER).await().size().toLong()
            return WaitlistCount(snapshot.getLong("waitlistVersion"), count)
        }
    }
}

/**
 * Carries a legacy membership count and the revision at which it was read.
 *
 * @constructor Creates a snapshot of the observed membership state.
 * @param version Membership version from the lottery document.
 * @param count Number of entry documents observed.
 */
internal data class WaitlistCount(val version: Long?, val count: Long) {
    /**
     * Checks that the membership revision still matches before returning the count.
     *
     * @param snapshot Lottery snapshot read by the transaction.
     * @return The previously observed count.
     */
    fun countAt(snapshot: com.google.firebase.firestore.DocumentSnapshot): Long {
        check(snapshot.getLong("waitlistVersion") == version) { "Waitlist changed. Please retry" }
        return count
    }
}

/** Demonstrates adding and removing a sample entrant in the standalone Firestore waitlist. */
suspend fun runWaitlist() {
    val waitlist = Waitlist()
    waitlist.addEntrant("user123", "Alex")
    waitlist.removeEntrant("user123")
}
