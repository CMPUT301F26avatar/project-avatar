/*
 * Defines the campsite listing shared by owner registration and entrant search.
 * The owner form has no fields for coordinates or availability dates.
 */
package com.example.campreservation
import java.util.UUID

/**
 * Stores listing details used to display, search, and book a campsite.
 *
 * @constructor Creates a listing with optional photo, coordinates, and availability bounds.
 * @param campsiteId Unique listing ID, generated when omitted.
 * @param ownerId Device ID of the campsite owner.
 * @param campName Display name of the campsite.
 * @param descr Description and amenities shown on the listing.
 * @param location Searchable town or area label.
 * @param maxOccupancy Maximum number of guests.
 * @param pricePerNight Base charge per night.
 * @param rules Rules guests are expected to follow.
 * @param cancellationPolicy Cancellation terms displayed to guests.
 * @param tags Searchable labels that describe the campsite.
 * @param imageUrl Image reference used to display the listing photo, if present.
 * @param latitude Optional latitude in degrees.
 * @param longitude Optional longitude in degrees.
 * @param availableFrom First open day in epoch milliseconds, or zero for no lower bound.
 * @param availableUntil Last open day in epoch milliseconds, or zero for no upper bound.
 */
data class Campsite ( val campsiteId: String = UUID.randomUUID().toString(), //easy for firebase
    val ownerId: String = "", //campsiteOwner has id, easy for firebase
    val campName: String = "",
    val descr: String = "",
    val location: String = "",
    val maxOccupancy: Int = 1,
    val pricePerNight: Double = 0.0,
    val rules: String = "",
    val cancellationPolicy: String = "",
    val tags: List<String> = emptyList(),
    val imageUrl: String? = null,        //url instead of image class/may change
    val latitude: Double? = null,       // Location attributes
    val longitude: Double? = null,
    val availableFrom: Long = 0,
    val availableUntil: Long = 0
    ) {
        /**
         * Checks the listing fields required for registration.
         *
         * @return The first validation error, or null if the listing passes.
         */
        fun validationError(): String? = when {
            campName.isBlank() -> "Name is required"
            location.isBlank() -> "Location is required"
            maxOccupancy <= 0 -> "Max occupancy must be at least 1"
            pricePerNight < 0 -> "Price can't be negative"
            availableUntil != 0L && availableUntil < availableFrom -> "Last open day must be after the first"
            else -> null
        }

    /**
     * Checks whether all search terms and the guest limit match this listing.
     *
     * @param query Words to match against the name, description, and tags, ignoring case.
     * @param guests Requested party size, or null to skip the capacity filter.
     * @param locationQuery Words to match against the location label, ignoring case.
     * @return True when the listing satisfies every supplied filter.
     */
    fun matches(query: String, guests: Int? = null, locationQuery: String = ""): Boolean {
        fun containsAllWords(text: String, typed: String): Boolean =
            typed.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
                .all { it in text.lowercase() }

        val textMatch = containsAllWords("$campName $descr ${tags.joinToString(" ")}", query)
        val locationMatch = containsAllWords(location, locationQuery)
        val guestMatch = guests == null || guests <= maxOccupancy
        return textMatch && locationMatch && guestMatch
    }
    }