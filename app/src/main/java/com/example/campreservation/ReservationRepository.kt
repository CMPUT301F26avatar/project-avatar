package com.example.campreservation

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class ReservationRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val reservations = db.collection("reservations")

    private fun nightDoc(campsiteId: String, key: String) = 
        db.collection("campsites").document(campsiteId).collection("bookedNights").document(key)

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

    fun getById(reservationId: String, onResult: (Result<Reservation?>) -> Unit){
        reservations.document(reservationId).get()
            .addOnSuccessListener { doc ->
                onResult(Result.success(doc.toObject(Reservation:: class.java)))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun getAll(onResult: (Result<List<Reservation>>) -> Unit){
        reservations.get()
            .addOnSuccessListener { snap ->
                onResult(Result.success(snap.toObjects(Reservation:: class.java)))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun getByEntrant(deviceId: String, onResult: (Result<List<Reservation>>) -> Unit){
        reservations.whereEqualTo("deviceId", deviceId).get()
            .addOnSuccessListener { snap ->
                val list =  snap.toObjects(Reservation:: class.java).sortedByDescending {it.startDate}
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun getByCampsite(campsiteId: String, onResult: (Result<List<Reservation>>) -> Unit){
        reservations.whereEqualTo("campsiteId", campsiteId).get()
            .addOnSuccessListener { snap ->
                val list =  snap.toObjects(Reservation:: class.java).sortedBy {it.startDate}
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun getByOwner(ownerId: String, onResult: (Result<List<Reservation>>) -> Unit){
        reservations.whereEqualTo("ownerId", ownerId).get()
            .addOnSuccessListener { snap ->
                val list =  snap.toObjects(Reservation:: class.java).sortedByDescending {it.startDate}
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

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

    fun listenToEntrantReservations(
        deviceId: String,
        onChange: (List<Reservation>) -> Unit
    ): ListenerRegistration =
        reservations.whereEqualTo("deviceId", deviceId)
            .addSnapshotListener { snap, error ->
                if(error != null || snap == null) return@addSnapshotListener
                onChange(snap.toObjects(Reservation::class.java).sortedByDescending { it.startDate })
            }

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
