package com.example.campreservation

import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

class RatingSystem(
    private val repository: RatingRepository = RatingRepository(),
) {
    /** Loads all ratings of one campsite, newest first. */
    fun load(campsiteId: String, onDone: (Result<List<Rating>>) -> Unit) {
        repository.getForCampsite(campsiteId) { result ->
            onDone(result.map { list -> list.sortedByDescending { it.createdAt } })
        }
    }

    /** Validates and saves the entrant's rating. Failure carries a field-to-message map in the message text. */
    fun submit(
        entrantId: String, campsiteId: String, stars: Int, comment: String,
        onDone: (Result<Rating>) -> Unit
    ) {
        val rating = Rating(entrantId, campsiteId, entrantId, stars, comment.trim(), System.currentTimeMillis())
        val problems = validate(rating)
        if (problems.isNotEmpty()) {
            onDone(Result.failure(IllegalArgumentException(problems.values.joinToString("; "))))
            return
        }
        repository.save(rating) { saved -> onDone(saved.map { rating }) }
    }

    fun saveAverage(campsiteId: String, ratings: List<Rating>, onDone: (Result<Unit>) -> Unit = {}){
        val avg = RatingSystem.average(ratings) ?: 0.0
        Firebase.firestore.collection("campsites").document(campsiteId)
            .update(mapOf("averageRating" to avg, "ratingCount" to ratings.size))
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener { onDone(Result.failure(it)) }
    }

    companion object {
        // ---- admin moderation (US 03.09.01, 03.10.01) ----

        /**
         * Removes a whole rating, stars and comment (US 03.09.01).
         * Then recalculates the campsite's average, so the removed stars no longer count.
         */
        fun remove(rating: Rating, onDone: (Result<Unit>) -> Unit) {
            ratingDocument(rating).delete()
                .addOnSuccessListener { updateAverage(rating.campsiteId, onDone) }
                .addOnFailureListener { onDone(Result.failure(it)) }
        }

        /**
         * Removes only the written review, the comment (US 03.10.01).
         * The stars stay, so the campsite's average doesn't change.
         */
        fun removeReview(rating: Rating, onDone: (Result<Unit>) -> Unit) {
            ratingDocument(rating).update("comment", "")
                .addOnSuccessListener { onDone(Result.success(Unit)) }
                .addOnFailureListener { onDone(Result.failure(it)) }
        }

        /** Reloads the campsite's remaining ratings and saves the new average and count. */
        private fun updateAverage(campsiteId: String, onDone: (Result<Unit>) -> Unit) {
            load(campsiteId) { result ->
                result
                    .onSuccess { remaining -> saveAverage(campsiteId, remaining, onDone) }
                    .onFailure { onDone(Result.failure(it)) }
            }
        }

        /** Where a rating is stored: campsites/{campsiteId}/ratings/{ratingId} (see Rating.kt). */
        private fun ratingDocument(rating: Rating) =
            Firebase.firestore.collection("campsites").document(rating.campsiteId)
                .collection("ratings").document(rating.ratingId)
        const val MIN_STARS = 1
        const val MAX_STARS = 5
        const val MAX_COMMENT = 500

        fun average(list: List<Rating>): Double? =
            if (list.isEmpty()) null else list.sumOf { it.stars }.toDouble() / list.size

        fun validate(r: Rating): Map<String, String> = buildMap {
            if (r.campsiteId.isBlank()) put("campsite", "Choose a campsite to rate")
            if (r.entrantId.isBlank()) put("entrant", "Missing entrant")
            if (r.stars !in MIN_STARS..MAX_STARS) put("stars", "Choose $MIN_STARS to $MAX_STARS stars")
            if (r.comment.length > MAX_COMMENT) put("comment", "Comment must be $MAX_COMMENT characters or fewer")
        }
    }
}
