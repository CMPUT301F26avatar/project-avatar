/*
 * Reads and writes the rating subcollection for each campsite in Firestore.
 */
package com.example.campreservation

import com.google.firebase.firestore.FirebaseFirestore

/**
 * Provides storage for campsite ratings used by [RatingSystem].
 *
 * @constructor Creates a rating repository for the given Firestore instance.
 * @param db Firestore instance used for rating documents.
 */
class RatingRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private fun collection(campsiteId: String) =
        db.collection("campsites").document(campsiteId).collection("ratings")

    /**
     * Loads the ratings stored under one campsite.
     *
     * @param campsiteId ID of the campsite whose ratings should be loaded.
     * @param onResult Receives the ratings or a load failure.
     */
    fun getForCampsite(campsiteId: String, onResult: (Result<List<Rating>>) -> Unit) {
        collection(campsiteId).get()
            .addOnSuccessListener { onResult(Result.success(it.toObjects(Rating::class.java))) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Creates or replaces a rating document using the IDs in the record.
     *
     * @param rating Rating to persist.
     * @param onResult Receives the write result.
     */
    fun save(rating: Rating, onResult: (Result<Unit>) -> Unit) {
        collection(rating.campsiteId).document(rating.ratingId).set(rating)
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }
}