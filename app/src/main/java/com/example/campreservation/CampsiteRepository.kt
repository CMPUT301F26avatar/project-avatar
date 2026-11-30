/*
 * Persists campsite listings in Firestore and supports owner queries and entrant search.
 * Search filters the full listing set on the device. Deletion does not propagate reservation or image cleanup failures.
 */
package com.example.campreservation


import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration


/**
 * Saves, retrieves, and observes documents in the Firestore campsites collection.
 *
 * @constructor Creates a campsite repository and its cleanup dependencies.
 * @param db Firestore instance used for listings.
 * @param imageRepo Repository used to remove campsite images.
 * @param reservationRepo Repository used to remove reservations and night locks.
 */
class CampsiteRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val imageRepo: ImageRepository = ImageRepository(),
    private val reservationRepo: ReservationRepository = ReservationRepository()
) {
    private val campsites = db.collection("campsites")

    /**
     * Allocates a campsite document ID without writing a listing.
     *
     * @return A generated document ID.
     */
    fun newId(): String = campsites.document().id

    /**
     * Validates a listing and creates or replaces its document by ID.
     *
     * @param campsite Listing to write.
     * @param onResult Receives the validation or write result.
     */
    fun save(campsite: Campsite, onResult: (Result<Unit>) -> Unit) {
        val error = campsite.validationError()
        if (error != null) {
            onResult(Result.failure(IllegalArgumentException(error)))
            return
        }
        campsites.document(campsite.campsiteId)
            .set(campsite)
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads one campsite listing.
     *
     * @param campsiteId Document ID to look up.
     * @param onResult Receives the listing, null when missing, or a failure.
     */
    fun getById(campsiteId: String, onResult: (Result<Campsite?>) -> Unit) {
        campsites.document(campsiteId).get()
            .addOnSuccessListener { doc ->
                onResult(Result.success(doc.toObject(Campsite::class.java)))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads the current set of campsite listings.
     *
     * @param onResult Receives the listings or a load failure.
     */
    fun getAll(onResult: (Result<List<Campsite>>) -> Unit) {
        campsites.get()
            .addOnSuccessListener { snap ->
                onResult(Result.success(snap.toObjects(Campsite::class.java)))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads the listings with the specified owner ID.
     *
     * @param ownerId Device ID of the owner.
     * @param onResult Receives the matching listings or a load failure.
     */
    fun getByOwner(ownerId: String, onResult: (Result<List<Campsite>>) -> Unit) {
        campsites.whereEqualTo("ownerId", ownerId).get()
            .addOnSuccessListener { snap ->
                onResult(Result.success(snap.toObjects(Campsite::class.java)))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Loads listings and filters them on the device with [Campsite.matches].
     *
     * @param query Search words.
     * @param guests Requested number of guests, or null to skip capacity filtering.
     * @param onResult Receives the matches or a load failure.
     */
    fun search(
        query: String,
        guests: Int? = null,
        onResult: (Result<List<Campsite>>) -> Unit
    ) {
        getAll { result ->
            onResult(result.map { list -> list.filter { it.matches(query, guests) } })
        }
    }

    /**
     * Deletes a campsite document and then requests reservation and photo cleanup.
     *
     * @param campsiteId ID of the listing to remove.
     * @param onResult Receives a listing deletion failure or success after the image cleanup callback.
     */
    fun delete(campsiteId: String, onResult: (Result<Unit>) -> Unit) {
        campsites.document(campsiteId).delete()
            .addOnSuccessListener {
                reservationRepo.deleteByCampsite(campsiteId)
                imageRepo.deleteFor(ImageType.CAMPSITE, campsiteId) { onResult(Result.success(Unit)) }}
            .addOnFailureListener { onResult(Result.failure(it)) }

    }

    /**
     * Subscribes to successful Firestore snapshots for an owner's campsite listings.
     *
     * @param ownerId Device ID of the owner to observe.
     * @param onChange Receives the listings in each successful snapshot.
     * @return Registration to remove when observation ends.
     */
    fun listenToOwnerCampsites(
        ownerId: String,
        onChange: (List<Campsite>) -> Unit
    ): ListenerRegistration =
        campsites.whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) return@addSnapshotListener
                onChange(snap.toObjects(Campsite::class.java))
            }

    /**
     * Updates the campsite photo reference.
     *
     * @param campsiteId ID of the listing to update.
     * @param url Image source, or null to clear the reference.
     * @param onResult Receives the update result.
     */
    fun setImageUrl(campsiteId: String, url: String?, onResult: (Result<Unit>) -> Unit = {}) {
        campsites.document(campsiteId).update("imageUrl", url)
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }
}
