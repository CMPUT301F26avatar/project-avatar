/*
 * Stores waitlist membership and enforces lottery registration and capacity in Firestore transactions.
 */
package com.example.campreservation

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/** An entrant on a lottery waitlist. */
data class WaitlistEntry(val entrantId: String, val name: String)

/** Firestore waitlist. Lottery-backed lists maintain a count and a membership version. */
class Waitlist(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val collectionName: String = "entrants",
    private val lotteryDocument: DocumentReference? = null
) {
    private val collection get() = lotteryDocument?.collection("entrants") ?: db.collection(collectionName)

    suspend fun contains(id: String): Boolean = collection.document(id).get().await().exists()

    /** Lists current members, ordered by display name then ID. */
    suspend fun entrants(): List<WaitlistEntry> = collection.get().await().documents
        .map { WaitlistEntry(it.id, it.getString("name").orEmpty()) }
        .sortedWith(compareBy(WaitlistEntry::name, WaitlistEntry::entrantId))

    /** Joins the waitlist once per entrant ID. A repeated join leaves the original entry intact. */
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

    /** Removes an entrant before the draw. A missing entry is already removed. */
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

    companion object {
        /** Reads membership for legacy lotteries that predate the stored count. */
        internal suspend fun legacyCount(listing: DocumentReference): WaitlistCount? {
            val snapshot = listing.get(Source.SERVER).await()
            if (snapshot.getLong("waitlistCount") != null) return null
            val count = listing.collection("entrants").get(Source.SERVER).await().size().toLong()
            return WaitlistCount(snapshot.getLong("waitlistVersion"), count)
        }
    }
}

internal data class WaitlistCount(val version: Long?, val count: Long) {
    fun countAt(snapshot: com.google.firebase.firestore.DocumentSnapshot): Long {
        check(snapshot.getLong("waitlistVersion") == version) { "Waitlist changed. Please retry" }
        return count
    }
}

/** Demonstrates adding and removing an entry in a standalone list. */
suspend fun runWaitlist() {
    val waitlist = Waitlist()
    waitlist.addEntrant("user123", "Alex")
    waitlist.removeEntrant("user123")
}
