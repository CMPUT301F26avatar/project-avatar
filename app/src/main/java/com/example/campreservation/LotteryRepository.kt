/*
 * Stores lottery listings and outcomes in Firestore and coordinates draws with waitlist changes.
 * The primary owner UI has no action that runs a draw.
 */
package com.example.campreservation

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/**
 * Persists lotteries under their campsite and stores outcomes on individual entrant entries.
 *
 * @constructor Creates a lottery repository for the given Firestore instance.
 * @param db Firestore instance used for listings, waitlists, and draws.
 */
class LotteryRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private fun campsite(id: String) = db.collection("campsites").document(id)

    /**
     * Allocates a lottery document ID without publishing a listing.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @return A generated lottery document ID.
     */
    fun newId(campsiteId: String) = campsite(campsiteId).collection("lotteries").document().id

    /**
     * Publishes a new lottery in a transaction after checking ownership and that registration is open.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param ownerId ID to compare with the stored owner ID.
     * @param lottery New lottery listing to publish.
     */
    suspend fun publish(campsiteId: String, ownerId: String, lottery: Lottery) {
        val camp = campsite(campsiteId)
        val listing = camp.collection("lotteries").document(lottery.lotteryId)
        db.runTransaction { transaction ->
            check(transaction.get(camp).getString("ownerId") == ownerId) { "Only the campsite owner can publish a lottery" }
            check(lottery.acceptsEntries(System.currentTimeMillis())) { "Booking has already started" }
            check(!transaction.get(listing).exists()) { "Lottery already exists" }
            transaction.set(listing, lottery)
        }.await()
    }

    /**
     * Loads the lotteries for a campsite.
     *
     * @param campsiteId ID of the campsite whose lotteries should be loaded.
     * @return Listings sorted by booking start date.
     */
    suspend fun listings(campsiteId: String): List<Lottery> =
        campsite(campsiteId).collection("lotteries").get().await()
            .toObjects(Lottery::class.java).sortedBy { it.bookingStart }

    /**
     * Draws winners and commits all outcomes together. A concurrent waitlist change causes the draw to fail and requires a retry.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery to draw.
     * @param ownerId ID to compare with the stored owner ID.
     * @return IDs of the winning entrants.
     */
    suspend fun draw(campsiteId: String, lotteryId: String, ownerId: String): List<String> {
        val camp = campsite(campsiteId)
        val listing = camp.collection("lotteries").document(lotteryId)
        val entries = listing.collection("entrants")
        // Android transactions read documents individually. Check the membership version
        // to detect joins or withdrawals between the collection query and the commit.
        val version = listing.get(Source.SERVER).await().getLong("waitlistVersion")
        val ids = entries.get(Source.SERVER).await().documents.map { it.id }
        return db.runTransaction { transaction ->
            check(transaction.get(camp).getString("ownerId") == ownerId) { "Only the campsite owner can draw" }
            val snapshot = transaction.get(listing)
            val lottery = checkNotNull(snapshot.toObject(Lottery::class.java)) { "Lottery does not exist" }
            check(snapshot.getLong("waitlistVersion") == version) { "Waitlist changed. Please retry the draw" }
            val outcomes = LotterySystem().draw(lottery, ids, System.currentTimeMillis())
            for ((id, outcome) in outcomes) {
                transaction.update(entries.document(id), "outcome", outcome.name)
            }
            transaction.update(listing, "drawn", true)
            outcomes.filterValues { it == LotteryOutcome.WON }.keys.toList()
        }.await()
    }

    /**
     * Queries entries with a stored winning outcome.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery whose results should be loaded.
     * @return IDs of the entrants recorded as winners.
     */
    suspend fun winners(campsiteId: String, lotteryId: String): List<String> =
        campsite(campsiteId).collection("lotteries").document(lotteryId).collection("entrants")
            .whereEqualTo("outcome", LotteryOutcome.WON.name).get().await().documents.map { it.id }

    /**
     * Subscribes to one entrant's lottery entry.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery to observe.
     * @param entrantId ID of the entrant whose result should be observed.
     * @param onChange Receives the outcome, null when missing or pending, or a listener failure.
     * @return Registration to remove when observation ends.
     */
    fun listenToOutcome(
        campsiteId: String, lotteryId: String, entrantId: String,
        onChange: (Result<LotteryOutcome?>) -> Unit
    ): ListenerRegistration =
        campsite(campsiteId).collection("lotteries").document(lotteryId)
            .collection("entrants").document(entrantId).addSnapshotListener { snapshot, error ->
                if (error != null) onChange(Result.failure(error))
                else onChange(runCatching { snapshot?.getString("outcome")?.let(LotteryOutcome::valueOf) })
            }

    /**
     * Creates the waitlist wrapper for a lottery.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery whose entries should be managed.
     * @return A waitlist backed by the lottery's entrants subcollection.
     */
    fun waitlist(campsiteId: String, lotteryId: String): Waitlist {
        val listing = campsite(campsiteId).collection("lotteries").document(lotteryId)
        return Waitlist(db, lotteryDocument = listing)
    }
}
