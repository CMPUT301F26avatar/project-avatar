package com.example.campreservation
import java.util.UUID

data class Campsite ( val campsiteId: String = UUID.randomUUID().toString(), //easy for firebase
    val ownerId: String = "", //campsiteOwner has id, easy for firebase
    val campName: String = "",
    val descr: String = "",
    val location: String = "",          // placeholder until Location class exists
    val maxOccupancy: Int = 1,
    val pricePerNight: Double = 0.0,
    val rules: String = "",
    val cancellationPolicy: String = "",
    val tags: List<String> = emptyList(),
    val imageUrl: String? = null,       //url instead of image class/may change
    val averageRating: Double = 0.0,
    val ratingCount: Int = 0,
    val latitude: Double? = null,       // Location attributes
    val longitude: Double? = null,
    val availableFrom: Long = 0,
    val availableUntil: Long = 0
    ) {
        // Used by the registration form before saving (US 02.01.01). Should be written into
        fun validationError(): String? = when {
            campName.isBlank() -> "Name is required"
            location.isBlank() -> "Location is required"
            maxOccupancy <= 0 -> "Max occupancy must be at least 1"
            pricePerNight < 0 -> "Price can't be negative"
            availableUntil != 0L && availableUntil < availableFrom -> "Last open day must be after the first"
            else -> null
        }

        // Used by search/filter (US 01.01.01, 01.01.02)
        fun matches(query: String, guests: Int? = null, locationQuery: String = ""): Boolean {
            fun containsAllWords(text: String, typed: String): Boolean =
                typed.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    .all { it in text.lowercase() }

            val textMatch = containsAllWords("$campName $descr ${tags.joinToString(" ")}", query)
            val locationMatch = containsAllWords(location, locationQuery)
            val guestMatch = guests == null || guests <= maxOccupancy
            return textMatch && locationMatch && guestMatch
        }

        fun isOpenDuring(start: Long, end: Long): Boolean {
            val dayMs = 24 * 60 * 60 * 1000L
            return (availableFrom == 0L || start >= availableFrom) &&
                (availableUntil == 0L || end <= availableUntil + dayMs)
        }
    }
