package com.example.campreservation

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

class LotteryRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private fun campsite(id: String) = db.collection("campsites").document(id)

    fun newId(campsiteId: String) = campsite(campsiteId).collection("lotteries").document().id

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

    suspend fun listings(campsiteId: String): List<Lottery> =
        campsite(campsiteId).collection("lotteries").get().await()
            .toObjects(Lottery::class.java).sortedBy { it.bookingStart }

    /** Commits all entrant outcomes together and returns the winning entrant IDs. */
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

    suspend fun winners(campsiteId: String, lotteryId: String): List<String> =
        campsite(campsiteId).collection("lotteries").document(lotteryId).collection("entrants")
            .whereEqualTo("outcome", LotteryOutcome.WON.name).get().await().documents.map { it.id }

    /** Observes the stored result. A missing entry or a pending draw yields null. */
    fun listenToOutcome(
        campsiteId: String, lotteryId: String, entrantId: String,
        onChange: (Result<LotteryOutcome?>) -> Unit
    ): ListenerRegistration =
        campsite(campsiteId).collection("lotteries").document(lotteryId)
            .collection("entrants").document(entrantId).addSnapshotListener { snapshot, error ->
                if (error != null) onChange(Result.failure(error))
                else onChange(runCatching { snapshot?.getString("outcome")?.let(LotteryOutcome::valueOf) })
            }

    fun waitlist(campsiteId: String, lotteryId: String): Waitlist {
        val listing = campsite(campsiteId).collection("lotteries").document(lotteryId)
        return Waitlist(db, lotteryDocument = listing)
    }
<<<<<<< Updated upstream
=======

    /** Sends a message to current members who accept notifications. Reuse messageId to retry a send. */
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

    /** Lists delivered waitlist notifications sent by the specified owner for this lottery. */
    suspend fun sentNotifications(campsiteId: String, lotteryId: String, ownerId: String): List<LotterySentNotification> {
        val ref = listing(campsiteId, lotteryId)
        requireParticipantOwner(ref, ownerId)
        return ref.collection("sentNotifications").whereEqualTo("senderId", ownerId).get().await()
            .toObjects(LotterySentNotification::class.java).sortedByDescending { it.notification.timestamp }
    }

    /** Returns currently free nights at each existing participating campsite for an eligible winner. */
    suspend fun availableDates(campsiteId: String, lotteryId: String, entrantId: String): List<LotteryAvailability> {
        val lottery = winnerLottery(listing(campsiteId, lotteryId), entrantId)
        val now = System.currentTimeMillis()
        return lottery.campsiteIds.mapNotNull { id ->
            if (!campsite(id).get(Source.SERVER).await().exists()) return@mapNotNull null
            LotteryAvailability(id, freeNights(lottery, reservations(id), now))
        }
    }

    /** Validates a winner's chosen campsite and dates and returns a draft for reservation confirmation. */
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

    /** Records that a winner declined. A repeated decline is harmless. */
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
            val item = Notification(id, recipient, title, body, type)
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

    /** Ends registration now, so the draw is allowed. Only the host campsite's owner, and only before the draw. */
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
>>>>>>> Stashed changes
}
