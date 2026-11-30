/*
 * Validates rating submissions, loads rating history, and computes campsite averages.
 * The owner screen displays averages. The entrant UI has no submission control.
 */
package com.example.campreservation

/**
 * Coordinates rating validation and persistence through a repository.
 *
 * @constructor Creates a rating service backed by a repository.
 * @param repository Repository that reads and writes campsite ratings.
 */
class RatingSystem(
    private val repository: RatingRepository = RatingRepository(),
) {
    /**
     * Loads ratings for a campsite, newest first.
     *
     * @param campsiteId ID of the campsite to query.
     * @param onDone Receives the ratings or a load failure.
     */
    fun load(campsiteId: String, onDone: (Result<List<Rating>>) -> Unit) {
        repository.getForCampsite(campsiteId) { result ->
            onDone(result.map { list -> list.sortedByDescending { it.createdAt } })
        }
    }

    /**
     * Trims the comment, validates the submission, and saves it under the entrant's ID.
     *
     * @param entrantId Device ID of the entrant submitting the rating.
     * @param campsiteId ID of the campsite being rated.
     * @param stars Whole-number score from one to five.
     * @param comment Optional written feedback.
     * @param onDone Receives the saved rating, a validation error, or a write failure.
     */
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

    /** Rating limits and helpers for validation and averaging. */
    companion object {
        /** Lowest accepted star rating. */
        const val MIN_STARS = 1
        /** Highest accepted star rating. */
        const val MAX_STARS = 5
        /** Maximum accepted comment length. */
        const val MAX_COMMENT = 500

        /**
         * Computes the arithmetic mean of the supplied star ratings.
         *
         * @param list Ratings to include in the calculation.
         * @return Average star rating, or null when the list is empty.
         */
        fun average(list: List<Rating>): Double? =
            if (list.isEmpty()) null else list.sumOf { it.stars }.toDouble() / list.size

        /**
         * Checks the campsite ID, entrant ID, score, and comment length.
         *
         * @param r Rating to check.
         * @return Validation messages keyed by field, or an empty map when valid.
         */
        fun validate(r: Rating): Map<String, String> = buildMap {
            if (r.campsiteId.isBlank()) put("campsite", "Choose a campsite to rate")
            if (r.entrantId.isBlank()) put("entrant", "Missing entrant")
            if (r.stars !in MIN_STARS..MAX_STARS) put("stars", "Choose $MIN_STARS to $MAX_STARS stars")
            if (r.comment.length > MAX_COMMENT) put("comment", "Comment must be $MAX_COMMENT characters or fewer")
        }
    }
}