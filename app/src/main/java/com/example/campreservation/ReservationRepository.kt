/*
 * Persists bookings and the per-night documents used to prevent overlapping bookings.
 * The plain save operation bypasses night locks.
 */
package com.example.campreservation

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Reads and writes reservations and manages Firestore night locks for transactional bookings.
 *
 * @constructor Creates a reservation repository for the given Firestore instance.
 * @param db Firestore instance used for booking records and transactions.
 */
class ReservationRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val reservations = db.collection("reservations")

    private fun nightDoc(campsiteId: String, key: String) = 
        db.collection("campsites").document(campsiteId).collection("bookedNights").document(key)

    /**
     * Validates and writes a reservation document directly. Use [saveIfAvailable] when the booking must acquire night locks.
     *
     * @param reservation Reservation to write.
     * @param onResult Receives the validation or write result.
     */
    fun save(reservation: Reservation, onResult: (Result<Unit>) -> Unit) {
        val error = reservation.validationError()
        if (error != null) {
            onResult(Result.failure(IllegalArgumentException(error)))
            return
        }
        reservations.document(reservation.reservationId)
            .set(reservation)
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Validates a booking and atomically writes it with night locks if all requested nights are free.
     *
     * @param reservation Reservation to save and lock.
     * @param onResult Receives the validation or transaction result.
     */
    fun saveIfAvailable(reservation: Reservation, onResult: (Result<Unit>) -> Unit) {
        reservation.validationError()?.let{ onResult(Result.failure(IllegalArgumentException(it))); return }
        val keys = reservation.nightKeys()
        val ref = reservations.document(reservation.reservationId)
        db.runTransaction { tx ->
            keys.forEach { check(!tx.get(nightDoc(reservation.campsiteId, it)).exists()){"Those dates are already booked"}}
            keys.forEach { tx.set(nightDoc(reservation.campsiteId, it), mapOf("reservationId" to reservation.reservationId)) }
            tx.set(ref, reservation)
            null
        }.addOnSuccessListener { onResult(Result.success(Unit)) }
         .addOnFailureListener { onResult(Result.failure(it)) }
    }


    /**
     * Checks whether a campsite has an active reservation overlapping the requested interval.
     *
     * @param campsiteId ID of the campsite to check.
     * @param start Inclusive check-in time in epoch milliseconds.
     * @param end Exclusive check-out time in epoch milliseconds.
     * @param onResult Receives true when no active reservation overlaps, false otherwise, or a load failure.
     */
    fun isAvailable(
        campsiteId: String,
        start: Long,
        end: Long,
        onResult: (Result<Boolean>) -> Unit
    ) {
        getByCampsite(campsiteId) { result ->
        onResult(result.map { list -> list.none { it.isActive() && it.overlaps(start, end) } })
        }
    }

    /**
     * Loads one reservation by document ID.
     *
     * @param reservationId ID of the booking to load.
     * @param onResult Receives the booking, null when missing, or a failure.
     */
    fun getById(reservationId: String, onResult: (Result<Reservation?>) -> Unit){
        reservations.document(reservationId).get()
            .addOnSuccessListener { doc ->
                onResult(Result.success(doc.toObject(Reservation:: class.java)))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads the reservation collection.
     *
     * @param onResult Receives all reservations or a load failure.
     */
    fun getAll(onResult: (Result<List<Reservation>>) -> Unit){
        reservations.get()
            .addOnSuccessListener { snap ->
                onResult(Result.success(snap.toObjects(Reservation:: class.java)))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads an entrant's reservations, latest check-in first.
     *
     * @param deviceId Device ID of the entrant.
     * @param onResult Receives the bookings or a load failure.
     */
    fun getByEntrant(deviceId: String, onResult: (Result<List<Reservation>>) -> Unit){
        reservations.whereEqualTo("deviceId", deviceId).get()
            .addOnSuccessListener { snap ->
                val list =  snap.toObjects(Reservation:: class.java).sortedByDescending {it.startDate}
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads a campsite's reservations, earliest check-in first.
     *
     * @param campsiteId ID of the campsite.
     * @param onResult Receives the bookings or a load failure.
     */
    fun getByCampsite(campsiteId: String, onResult: (Result<List<Reservation>>) -> Unit){
        reservations.whereEqualTo("campsiteId", campsiteId).get()
            .addOnSuccessListener { snap ->
                val list =  snap.toObjects(Reservation:: class.java).sortedBy {it.startDate}
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads an owner's reservations, latest check-in first.
     *
     * @param ownerId Device ID of the owner.
     * @param onResult Receives the bookings or a load failure.
     */
    fun getByOwner(ownerId: String, onResult: (Result<List<Reservation>>) -> Unit){
        reservations.whereEqualTo("ownerId", ownerId).get()
            .addOnSuccessListener { snap ->
                val list =  snap.toObjects(Reservation:: class.java).sortedByDescending {it.startDate}
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Marks a confirmed reservation cancelled and releases its night locks in one transaction.
     *
     * @param reservationId ID of the booking to cancel.
     * @param onResult Receives the transaction result.
     */
    fun cancel(reservationId: String, onResult: (Result<Unit>) -> Unit){
        val ref = reservations.document(reservationId)
        db.runTransaction { tx ->
            val r = checkNotNull(tx.get(ref).toObject(Reservation::class.java)){ "Reservation not found"}
            check(r.isActive()) { "Already cancelled"}
            tx. update(ref, "status", Reservation.STATUS_CANCELLED)
            r.nightKeys().forEach { tx.delete(nightDoc(r.campsiteId, it)) }
            null
        }.addOnSuccessListener { onResult(Result.success(Unit)) }
         .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Rejects a confirmed reservation owned by the supplied owner and releases its night locks in a transaction.
     *
     * @param reservationId ID of the booking to reject.
     * @param ownerId Device ID checked against the booking's stored owner ID.
     * @param onResult Receives the transaction result.
     */
    fun reject(reservationId: String, ownerId: String, onResult: (Result<Unit>) -> Unit) {
        val ref = reservations.document(reservationId)
        db.runTransaction { tx ->
            val r = checkNotNull(tx.get(ref).toObject(Reservation::class.java)) { "Reservation not found" }
            check(r.ownerId == ownerId) { "That reservation is not for one of your campsites" }
            check(r.isActive()) { "Only active reservations can be rejected" }
            tx.update(ref, "status", Reservation.STATUS_REJECTED)
            r.nightKeys().forEach { tx.delete(nightDoc(r.campsiteId, it)) }
            null
        }.addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Deletes a reservation and, if it is active, its night locks in one transaction.
     *
     * @param reservationId ID of the booking to delete.
     * @param onResult Receives the transaction result.
     */
    fun delete(reservationId: String, onResult: (Result<Unit>) -> Unit){
        val ref = reservations.document(reservationId)
        db.runTransaction { tx ->
            val r = tx.get(ref).toObject(Reservation::class.java)
            if (r != null && r.isActive ()){
            r.nightKeys().forEach { tx.delete(nightDoc(r.campsiteId, it)) }

            }
            tx.delete(ref)
            null

        }.addOnSuccessListener { onResult(Result.success(Unit)) }
         .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Batches deletion of the queried reservations and night locks for a campsite.
     *
     * @param campsiteId ID of the campsite whose booking records should be removed.
     * @param onResult Receives a query failure or the batch commit result.
     */
    fun deleteByCampsite(campsiteId: String, onResult: (Result<Unit>) -> Unit = {}) {
        val nights = db.collection("campsites").document(campsiteId).collection("bookedNights")
        reservations.whereEqualTo("campsiteId", campsiteId).get()
        .addOnSuccessListener { resSnap ->
            nights.get()
            .addOnSuccessListener { nightSnap ->
                    val batch = db.batch()
                    resSnap.documents.forEach { batch.delete(it.reference) }
                    nightSnap.documents.forEach { batch.delete(it.reference) }
                    batch.commit()
                        .addOnSuccessListener { onResult(Result.success(Unit)) }
                        .addOnFailureListener { onResult(Result.failure(it)) }

                    }
                    .addOnFailureListener { onResult(Result.failure(it)) }
            }
            .addOnFailureListener { onResult(Result.failure(it)) }

    }


    /**
     * Observes reservations for one campsite, including changes to their status.
     *
     * @param campsiteId ID of the campsite to observe.
     * @param onChange Receives the current reservations or a listener failure.
     * @return Registration to remove when observation ends.
     */
    fun listenToCampsiteReservations(
        campsiteId: String,
        onChange: (Result<List<Reservation>>) -> Unit
    ): ListenerRegistration =
        reservations.whereEqualTo("campsiteId", campsiteId).addSnapshotListener { snapshot, error ->
            val result = if (error != null) Result.failure(error)
            else runCatching { checkNotNull(snapshot).toObjects(Reservation::class.java) }
            onChange(result)
        }

    /**
     * Observes an entrant's reservations, latest check-in first.
     *
     * @param deviceId Device ID of the entrant to observe.
     * @param onChange Receives the bookings in each successful snapshot.
     * @return Registration to remove when observation ends.
     */
    fun listenToEntrantReservations(
        deviceId: String,
        onChange: (List<Reservation>) -> Unit
    ): ListenerRegistration =
        reservations.whereEqualTo("deviceId", deviceId)
            .addSnapshotListener { snap, error ->
                if(error != null || snap == null) return@addSnapshotListener
                onChange(snap.toObjects(Reservation::class.java).sortedByDescending { it.startDate })
            }

    /**
     * Observes an owner's reservations, latest check-in first.
     *
     * @param ownerId Device ID of the owner to observe.
     * @param onChange Receives the bookings in each successful snapshot.
     * @return Registration to remove when observation ends.
     */
    fun listenToOwnerReservations(
        ownerId: String,
        onChange: (List<Reservation>) -> Unit
    ): ListenerRegistration =
        reservations.whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snap, error ->
                if(error != null || snap == null) return@addSnapshotListener
                onChange(snap.toObjects(Reservation::class.java).sortedByDescending { it.startDate })
            }
}
