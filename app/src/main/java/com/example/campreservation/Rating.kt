/*
 * Defines the rating record stored for an entrant and campsite.
 * Owners can see average ratings, but the entrant UI has no rating submission form.
 */
package com.example.campreservation

/**
 * Stores one entrant's rating of a campsite. [RatingSystem] uses the entrant ID as the
 * Firestore document ID within that campsite, so a later submission replaces the earlier rating.
 *
 * @constructor Creates a rating record with defaults for Firestore deserialization.
 * @param ratingId Document ID, set to the entrant ID when submitted through [RatingSystem].
 * @param campsiteId ID of the campsite being rated.
 * @param entrantId Device ID of the entrant submitting the rating.
 * @param stars Whole-number score from 1 to 5 for a valid rating.
 * @param comment Optional text, limited to 500 characters by [RatingSystem].
 * @param createdAt Submission time in epoch milliseconds.
 */
data class Rating(
    val ratingId: String = "",
    val campsiteId: String = "",
    val entrantId: String = "",
    val stars: Int = 0,
    val comment: String = "",
    val createdAt: Long = 0
)