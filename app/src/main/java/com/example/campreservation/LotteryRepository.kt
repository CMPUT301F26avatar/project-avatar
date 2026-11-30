/*
 * Stores single and shared campsite lotteries, coordinates draws, and delivers results to the in-app inbox.
 * Due draws run when an owner screen loads. Scheduled draws while the app is closed need a separate caller.
 */
package com.example.campreservation

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Represents available booking nights for one campsite in a lottery.
 *
 * @constructor Creates the availability summary for a site.
 * @param campsiteId ID of the participating campsite.
 * @param nights Available dates in YYYY-MM-DD format.
 */
data class LotteryAvailability(val campsiteId: String, val nights: List<String>)

/**
 * Records a waitlist notification sent by an owner through this repository.
 *
 * @constructor Creates a stored notification record.
 * @param senderId Device ID of the owner who sent the notification.
 * @param notification Notification delivered to the entrant.
 */
data class LotterySentNotification(
    val senderId: String = "",
    val notification: Notification = Notification()
)

/**
 * Persists lottery terms, shared ownership approvals, waitlist entries, and draw outcomes.
 *
 * @constructor Creates a repository for the supplied Firestore instance.
 * @param db Firestore instance used to read and write lottery data.
 */
class LotteryRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private fun campsite(id: String) = db.collection("campsites").document(id)
    private fun listing(hostId: String, lotteryId: String) =
        campsite(hostId).collection("lotteries").document(lotteryId)

    private fun linkId(listing: DocumentReference): String = stableId(listing.path)
    private fun link(campsiteId: String, listing: DocumentReference) =
        campsite(campsiteId).collection("lotteryLinks").document(linkId(listing))

    /**
     * Allocates a lottery document ID without publishing a listing.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @return A generated lottery document ID.
     */
    fun newId(campsiteId: String) = campsite(campsiteId).collection("lotteries").document().id

    /**
     * Records a participating owner's approval of the exact proposed lottery terms.
     *
     * @param hostCampsiteId ID of the campsite that hosts the lottery.
     * @param campsiteId ID of the participating campsite whose owner is approving.
     * @param ownerId Device ID checked against the participating campsite owner.
     * @param lottery Proposed lottery terms to approve.
     */
    suspend fun approveCampsite(hostCampsiteId: String, campsiteId: String, ownerId: String, lottery: Lottery) {
        val terms = canonicalTerms(hostCampsiteId, lottery)
        require(campsiteId in terms.campsiteIds && campsiteId != hostCampsiteId) { "Choose a participating campsite" }
        val ref = listing(hostCampsiteId, terms.lotteryId)
        val camp = campsite(campsiteId)
        db.runTransaction { transaction ->
            requireOwner(transaction.get(camp), ownerId)
            transaction.set(camp.collection("lotteryApprovals").document(linkId(ref)), mapOf("ownerId" to ownerId, "terms" to terms))
        }.await()
    }

    /**
     * Validates the terms and participating owners, then publishes the canonical lottery under its host campsite.
     *
     * @param campsiteId ID of the host campsite.
     * @param ownerId Device ID checked against the host campsite owner.
     * @param lottery Lottery terms to publish.
     */
    suspend fun publish(campsiteId: String, ownerId: String, lottery: Lottery) {
        val terms = canonicalTerms(campsiteId, lottery)
        val ref = listing(campsiteId, terms.lotteryId)
        db.runTransaction { transaction ->
            check(!transaction.get(ref).exists()) { "Lottery already exists" }
            terms.validateTerms(System.currentTimeMillis())
            checkParticipants(transaction, ref, terms, ownerId)
            transaction.set(ref, terms)
            transaction.update(ref, mapOf("waitlistCount" to 0L, "waitlistVersion" to 0L))
            updateLinks(transaction, ref, terms, emptyList())
        }.await()
    }

    /**
     * Edits an undrawn lottery before its registration cutoff and retains existing entrants.
     *
     * @param campsiteId ID of the host campsite.
     * @param ownerId Device ID checked against the host campsite owner.
     * @param lottery Updated terms. Capacity must be at least the current enrollment.
     */
    suspend fun update(campsiteId: String, ownerId: String, lottery: Lottery) {
        val terms = canonicalTerms(campsiteId, lottery)
        val ref = listing(campsiteId, terms.lotteryId)
        val legacy = Waitlist.legacyCount(ref)
        db.runTransaction { transaction ->
            val snapshot = transaction.get(ref)
            val current = readLottery(snapshot)
            val now = System.currentTimeMillis()
            check(!current.drawn && now < current.registrationClosesAt) { "Registration has already closed" }
            terms.validateTerms(now)
            val count = snapshot.getLong("waitlistCount") ?: checkNotNull(legacy).countAt(snapshot)
            require(terms.waitlistCapacity == null || count <= terms.waitlistCapacity) {
                "Waitlist capacity cannot be less than current enrollment"
            }
            checkParticipants(transaction, ref, terms, ownerId)
            transaction.update(ref, mapOf(
                "bookingStart" to terms.bookingStart,
                "bookingEnd" to terms.bookingEnd,
                "bookingTimeZoneId" to terms.bookingTimeZoneId,
                "registrationOpensAt" to terms.registrationOpensAt,
                "registrationClosesAt" to terms.registrationClosesAt,
                "winnerCount" to terms.winnerCount,
                "waitlistCapacity" to terms.waitlistCapacity,
                "hostCampsiteId" to terms.hostCampsiteId,
                "campsiteIds" to terms.campsiteIds,
                "waitlistCount" to count
            ))
            updateLinks(transaction, ref, terms, current.campsiteIds)
        }.await()
    }

    /**
     * Loads hosted lotteries and lotteries shared with the selected campsite. Use each result's host campsite ID for subsequent calls.
     *
     * @param campsiteId ID of the campsite whose lotteries should be loaded.
     * @return Listings sorted by booking start and lottery ID.
     */
    suspend fun listings(campsiteId: String): List<Lottery> {
        val camp = campsite(campsiteId)
        val hosted = camp.collection("lotteries").get().await().documents
        val shared = camp.collection("lotteryLinks").get().await().documents.mapNotNull { link ->
            link.getDocumentReference("lottery")?.get()?.await()?.takeIf { it.exists() }
        }
        return (hosted + shared).map(::readLottery)
            .filter { campsiteId in it.campsiteIds }
            .sortedWith(compareBy(Lottery::bookingStart, Lottery::lotteryId))
    }

    /**
     * Commits winner selection once and delivers inbox results. Repeating the call can retry unfinished delivery.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery to draw.
     * @param ownerId Device ID checked against the host campsite owner.
     * @return Device IDs of the selected winners.
     */
    suspend fun draw(campsiteId: String, lotteryId: String, ownerId: String): List<String> {
        val ref = listing(campsiteId, lotteryId)
        val initial = ref.get(Source.SERVER).await()
        if (!readLottery(initial).drawn) {
            val version = initial.getLong("waitlistVersion")
            val ids = ref.collection("entrants").get(Source.SERVER).await().documents.map { it.id }
            db.runTransaction { transaction ->
                requireOwner(transaction.get(campsite(campsiteId)), ownerId)
                val snapshot = transaction.get(ref)
                val lottery = readLottery(snapshot)
                if (lottery.drawn) return@runTransaction
                check(snapshot.getLong("waitlistVersion") == version) { "Waitlist changed. Please retry the draw" }
                val outcomes = LotterySystem().draw(lottery, ids, System.currentTimeMillis())
                // Freeze membership and save the selection before delivering any individual outcome.
                transaction.set(drawResult(ref), mapOf(
                    "winningEntrantIds" to outcomes.filterValues { it == LotteryOutcome.WON }.keys.toList()
                ))
                transaction.update(ref, "drawn", true)
            }.await()
        }
        return deliverResults(ref, ownerId)
    }

    /**
     * Draws eligible lotteries for an owner and retries unfinished result delivery.
     *
     * @param ownerId Device ID of the owner whose hosted lotteries are processed.
     * @return Lotteries processed by the call.
     */
    suspend fun drawDueLotteries(ownerId: String): List<Lottery> {
        val camps = db.collection("campsites").whereEqualTo("ownerId", ownerId).get(Source.SERVER).await()
        val processed = mutableListOf<Lottery>()
        for (camp in camps.documents) {
            val lotteries = camp.reference.collection("lotteries").get(Source.SERVER).await().documents
            for (snapshot in lotteries) {
                val lottery = readLottery(snapshot)
                if (snapshot.getBoolean("resultsDelivered") == true) continue
                if (!lottery.drawn && System.currentTimeMillis() < lottery.registrationClosesAt) continue
                draw(camp.id, lottery.lotteryId, ownerId)
                processed.add(lottery.copy(drawn = true))
            }
        }
        return processed
    }

    /**
     * Reads saved winner IDs for a completed draw.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery to look up.
     * @return IDs of the selected winners, or an empty list before the draw.
     */
    suspend fun winners(campsiteId: String, lotteryId: String): List<String> =
        winnerIds(listing(campsiteId, lotteryId).get().await())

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
        listing(campsiteId, lotteryId).collection("entrants").document(entrantId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) onChange(Result.failure(error))
                else onChange(runCatching { snapshot?.let(::outcome) })
            }

    /**
     * Creates the waitlist wrapper for a lottery.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery whose entries should be managed.
     * @return A waitlist backed by the lottery's entrants subcollection.
     */
    fun waitlist(campsiteId: String, lotteryId: String): Waitlist =
        Waitlist(db, lotteryDocument = listing(campsiteId, lotteryId))

    /**
     * Loads a lottery's waitlist for a participating owner.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery whose entries should be loaded.
     * @param ownerId Device ID checked against the participating campsite owners.
     * @return Waitlist entries ordered by name and entrant ID.
     */
    suspend fun waitlistEntries(campsiteId: String, lotteryId: String, ownerId: String): List<WaitlistEntry> {
        val ref = listing(campsiteId, lotteryId)
        requireParticipantOwner(ref, ownerId)
        return waitlist(campsiteId, lotteryId).entrants()
    }

    /**
     * Delivers a notification to current entrants who accept notifications.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery whose members should be notified.
     * @param ownerId Device ID of a participating owner sending the notification.
     * @param title Notification heading.
     * @param body Notification text.
     * @param messageId Broadcast identifier. Reuse it to retry without sending duplicates.
     * @return Number of entrants for whom delivery succeeded, including prior deliveries of this message.
     */
    suspend fun notifyWaitlist(
        campsiteId: String, lotteryId: String, ownerId: String, title: String, body: String,
        messageId: String = UUID.randomUUID().toString()
    ): Int {
        require(title.isNotBlank() && body.isNotBlank() && messageId.isNotBlank()) { "A title, message and ID are required" }
        val ref = listing(campsiteId, lotteryId)
        requireParticipantOwner(ref, ownerId)
        return waitlist(campsiteId, lotteryId).entrants().count { entrant ->
            deliver(ref, entrant.entrantId, stableId(ref.path, ownerId, messageId, entrant.entrantId),
                title, body, "LOTTERY_WAITLIST", ownerId)
        }
    }

    /**
     * Loads sent waitlist notifications recorded by this repository for one owner and lottery.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery whose history should be loaded.
     * @param ownerId Device ID of the participating owner who sent the notifications.
     * @return Delivered notifications, newest first.
     */
    suspend fun sentNotifications(campsiteId: String, lotteryId: String, ownerId: String): List<LotterySentNotification> {
        val ref = listing(campsiteId, lotteryId)
        requireParticipantOwner(ref, ownerId)
        return ref.collection("sentNotifications").whereEqualTo("senderId", ownerId).get().await()
            .toObjects(LotterySentNotification::class.java).sortedByDescending { it.notification.timestamp }
    }

    /**
     * Lists free nights at existing participating campsites for an eligible winner.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery whose dates should be checked.
     * @param entrantId Device ID of the winner.
     * @return Available booking dates grouped by participating campsite.
     */
    suspend fun availableDates(campsiteId: String, lotteryId: String, entrantId: String): List<LotteryAvailability> {
        val lottery = winnerLottery(listing(campsiteId, lotteryId), entrantId)
        val now = System.currentTimeMillis()
        return lottery.campsiteIds.mapNotNull { id ->
            if (!campsite(id).get(Source.SERVER).await().exists()) return@mapNotNull null
            LotteryAvailability(id, freeNights(lottery, reservations(id), now))
        }
    }

    /**
     * Validates an eligible winner's selected campsite, dates, capacity, and availability.
     *
     * @param hostCampsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery that awarded the booking opportunity.
     * @param entrantId Device ID of the winner.
     * @param campsiteId ID of the participating campsite to book.
     * @param checkIn First date of the stay in YYYY-MM-DD format.
     * @param checkOut Checkout date in YYYY-MM-DD format.
     * @param guests Number of guests.
     * @return Reservation draft for the caller to confirm and save.
     */
    suspend fun selectStay(
        hostCampsiteId: String, lotteryId: String, entrantId: String, campsiteId: String,
        checkIn: String, checkOut: String, guests: Int
    ): Reservation {
        val lottery = winnerLottery(listing(hostCampsiteId, lotteryId), entrantId)
        require(campsiteId in lottery.campsiteIds) { "Choose a campsite in this lottery" }
        val camp = checkNotNull(campsite(campsiteId).get(Source.SERVER).await().toObject(Campsite::class.java)) {
            "Campsite is no longer available"
        }
        require(guests in 1..camp.maxOccupancy) { "Guest count exceeds campsite capacity or is zero" }
        val start = lottery.parseBookingDate(checkIn)
        val end = lottery.parseBookingDate(checkOut)
        val now = System.currentTimeMillis()
        require(start >= lottery.parseBookingDate(lottery.bookingDate(now)) &&
            start >= lottery.parseBookingDate(lottery.bookingStart) && start < end &&
            end <= lottery.nextBookingDay(lottery.parseBookingDate(lottery.bookingEnd))) {
            "Choose dates within the remaining booking period"
        }
        check(reservations(campsiteId).none { it.overlaps(start, end) }) { "Those dates are already booked" }
        var night = start
        var nights = 0
        while (night < end) {
            night = lottery.nextBookingDay(night)
            nights++
        }
        return Reservation.forCampsite(camp.copy(campsiteId = campsiteId), entrantId, start, end, guests)
            .copy(totalPrice = nights * camp.pricePerNight)
    }

    /**
     * Records a winner's decision to decline. Repeating the operation is harmless.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery whose win is being declined.
     * @param entrantId Device ID of the winner.
     */
    suspend fun decline(campsiteId: String, lotteryId: String, entrantId: String) {
        val ref = listing(campsiteId, lotteryId)
        val entry = ref.collection("entrants").document(entrantId)
        db.runTransaction { transaction ->
            val snapshot = transaction.get(ref)
            val member = transaction.get(entry)
            check(snapshot.getBoolean("drawn") == true && outcome(member) == LotteryOutcome.WON) {
                "Only a winner can decline"
            }
            if (member.getBoolean("declined") != true) transaction.update(entry, "declined", true)
        }.await()
    }

    private fun canonicalTerms(hostId: String, lottery: Lottery): Lottery {
        require(!lottery.drawn) { "A drawn lottery cannot be published or edited" }
        require(lottery.hostCampsiteId.isEmpty() || lottery.hostCampsiteId == hostId) { "Lottery host cannot change" }
        val ids = (lottery.campsiteIds + hostId).distinct().sorted()
        require(ids.all { it.isNotBlank() && '/' !in it }) { "Campsite IDs must be valid" }
        lottery.validateTerms(System.currentTimeMillis())
        return lottery.copy(hostCampsiteId = hostId, campsiteIds = ids)
    }

    private fun checkParticipants(transaction: Transaction, ref: DocumentReference, lottery: Lottery, ownerId: String) {
        requireOwner(transaction.get(campsite(lottery.hostCampsiteId)), ownerId)
        for (id in lottery.campsiteIds) {
            if (id == lottery.hostCampsiteId) continue
            val camp = campsite(id)
            val owner = transaction.get(camp).getString("ownerId")
            check(!owner.isNullOrBlank()) { "Participating campsite has no owner: $id" }
            if (owner == ownerId) continue
            val approval = transaction.get(camp.collection("lotteryApprovals").document(linkId(ref)))
            check(approval.getString("ownerId") == owner &&
                approval.get("terms", Lottery::class.java) == lottery) { "Campsite owner has not approved: $id" }
        }
    }

    private fun updateLinks(transaction: Transaction, ref: DocumentReference, terms: Lottery, previous: List<String>) {
        for (id in previous - terms.campsiteIds.toSet()) transaction.delete(link(id, ref))
        for (id in terms.campsiteIds) {
            if (id != terms.hostCampsiteId) transaction.set(link(id, ref), mapOf("lottery" to ref))
        }
    }

    private fun readLottery(snapshot: DocumentSnapshot): Lottery {
        val lottery = checkNotNull(snapshot.toObject(Lottery::class.java)) { "Lottery does not exist" }
        val host = snapshot.reference.parent.parent!!.id
        return lottery.copy(lotteryId = snapshot.id, hostCampsiteId = host,
            campsiteIds = lottery.campsiteIds.ifEmpty { listOf(host) })
    }

    private fun requireOwner(camp: DocumentSnapshot, ownerId: String) {
        check(ownerId.isNotBlank() && camp.getString("ownerId") == ownerId) { "Only the campsite owner may do this" }
    }

    private suspend fun requireParticipantOwner(ref: DocumentReference, ownerId: String) {
        val lottery = readLottery(ref.get(Source.SERVER).await())
        check(ownerId.isNotBlank() && lottery.campsiteIds.any { id ->
            campsite(id).get(Source.SERVER).await().getString("ownerId") == ownerId
        }) { "Only a participating campsite owner may do this" }
    }

    private fun drawResult(ref: DocumentReference) = ref.collection("draw").document("result")

    private suspend fun winnerIds(snapshot: DocumentSnapshot): List<String> {
        if (snapshot.getBoolean("drawn") != true) return emptyList()
        val result = drawResult(snapshot.reference).get(Source.SERVER).await()
        if (result.exists()) {
            return (result.get("winningEntrantIds") as? List<*>)?.filterIsInstance<String>().orEmpty()
        }
        // Previously drawn lotteries already store an outcome on each entry.
        return snapshot.reference.collection("entrants").whereEqualTo("outcome", LotteryOutcome.WON.name)
            .get(Source.SERVER).await().documents.map { it.id }
    }

    private fun outcome(entry: DocumentSnapshot): LotteryOutcome? =
        entry.getString("outcome")?.let(LotteryOutcome::valueOf)

    private suspend fun deliverResults(ref: DocumentReference, ownerId: String): List<String> {
        val snapshot = ref.get(Source.SERVER).await()
        val lottery = readLottery(snapshot)
        requireOwner(campsite(lottery.hostCampsiteId).get(Source.SERVER).await(), ownerId)
        val winners = winnerIds(snapshot)
        if (snapshot.getBoolean("resultsDelivered") == true) return winners
        val winnerSet = winners.toSet()
        for (entry in ref.collection("entrants").get(Source.SERVER).await().documents) {
            val won = entry.id in winnerSet
            deliver(
                ref, entry.id, stableId(ref.path, "result", entry.id),
                if (won) "You won the campsite lottery" else "Campsite lottery result",
                if (won) "You can now choose available dates for your campsite stay."
                else "You were not selected in the campsite lottery.",
                if (won) "LOTTERY_WON" else "LOTTERY_LOST",
                result = if (won) LotteryOutcome.WON else LotteryOutcome.LOST
            )
        }
        ref.update("resultsDelivered", true).await()
        return winners
    }

    private suspend fun deliver(
        lottery: DocumentReference, recipient: String, id: String, title: String, body: String, type: String,
        senderId: String? = null, result: LotteryOutcome? = null
    ): Boolean {
        val notification = db.collection("notifications").document(id)
        val entry = lottery.collection("entrants").document(recipient)
        return db.runTransaction { transaction ->
            val member = transaction.get(entry)
            if (!member.exists()) return@runTransaction false
            val alreadyDelivered = transaction.get(notification).exists()
            val enabled = alreadyDelivered ||
                transaction.get(db.collection("profiles").document(recipient)).getBoolean("notificationsEnabled") != false
            if (result != null && outcome(member) != result) {
                transaction.update(entry, "outcome", result.name)
            }
            if (alreadyDelivered || !enabled) return@runTransaction alreadyDelivered
            val item = Notification(
                notificationId = id, recipientId = recipient,
                title = title, body = body, type = type
            )
            transaction.set(notification, item)
            if (senderId != null) transaction.set(lottery.collection("sentNotifications").document(id),
                LotterySentNotification(senderId, item))
            true
        }.await()
    }

    private suspend fun winnerLottery(ref: DocumentReference, entrantId: String): Lottery {
        val snapshot = ref.get(Source.SERVER).await()
        val entry = ref.collection("entrants").document(entrantId).get(Source.SERVER).await()
        check(snapshot.getBoolean("drawn") == true && outcome(entry) == LotteryOutcome.WON &&
            entry.getBoolean("declined") != true) {
            "An eligible lottery winner is required"
        }
        return readLottery(snapshot)
    }

    private suspend fun reservations(campsiteId: String): List<Reservation> =
        db.collection("reservations").whereEqualTo("campsiteId", campsiteId).get(Source.SERVER).await()
            .toObjects(Reservation::class.java).filter(Reservation::isActive)

    private fun freeNights(lottery: Lottery, booked: List<Reservation>, now: Long): List<String> {
        var day = maxOf(lottery.parseBookingDate(lottery.bookingStart), lottery.parseBookingDate(lottery.bookingDate(now)))
        val last = lottery.parseBookingDate(lottery.bookingEnd)
        return buildList {
            while (day <= last) {
                val next = lottery.nextBookingDay(day)
                if (booked.none { it.overlaps(day, next) }) add(lottery.bookingDate(day))
                day = next
            }
        }
    }

    private fun stableId(vararg parts: String): String =
        UUID.nameUUIDFromBytes(parts.joinToString("\u0000").toByteArray(Charsets.UTF_8)).toString()

    /**
     * Allows the host owner to move the registration cutoff to the current time before drawing.
     *
     * @param campsiteId ID of the host campsite.
     * @param lotteryId ID of the lottery whose registration is closing.
     * @param ownerId Device ID checked against the host campsite owner.
     */
    suspend fun closeRegistration(campsiteId: String, lotteryId: String, ownerId: String) {
        val camp = campsite(campsiteId)
        val ref = listing(campsiteId, lotteryId)
        db.runTransaction { transaction ->
            requireOwner(transaction.get(camp), ownerId)
            val snapshot = transaction.get(ref)
            val lottery = readLottery(snapshot)
            check(!lottery.drawn) { "This lottery has already been drawn" }
            transaction.update(ref, "registrationClosesAt", minOf(lottery.registrationClosesAt, System.currentTimeMillis()))
        }.await()
    }
}
