/*
 * Defines the registration window, booking window, waitlist limit, and campsite membership for single and shared lotteries.
 */
package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Describes a booking window, its registration terms, participant sites, and draw state.
 *
 * @constructor Creates a persisted lottery record. Use [Lottery.Companion.create] to validate a new listing.
 * @param lotteryId ID of the lottery under its host campsite.
 * @param bookingStart First booking night in YYYY-MM-DD format.
 * @param bookingEnd Last booking night in YYYY-MM-DD format.
 * @param winnerCount Number of winner slots.
 * @param registrationClosesAt Exclusive registration cutoff in epoch milliseconds.
 * @param drawn Whether a draw has been committed.
 * @param registrationOpensAt Inclusive registration opening in epoch milliseconds.
 * @param waitlistCapacity Maximum number of entrants, or null for no limit.
 * @param campsiteIds Campsites included in the lottery.
 * @param hostCampsiteId Campsite under which the canonical lottery is stored.
 * @param bookingTimeZoneId Time zone used to interpret the booking dates. Empty records use the device zone.
 */
data class Lottery(
    val lotteryId: String = "",
    val bookingStart: String = "",
    val bookingEnd: String = "",
    val winnerCount: Int = 0,
    val registrationClosesAt: Long = 0,
    val drawn: Boolean = false,
    val registrationOpensAt: Long = 0,
    val waitlistCapacity: Int? = null,
    val campsiteIds: List<String> = emptyList(),
    val hostCampsiteId: String = "",
    val bookingTimeZoneId: String = ""
) {
    /**
     * Checks whether registration is open at the given instant.
     *
     * @param now Time to check, in epoch milliseconds.
     * @return True between the inclusive opening and exclusive closing times while the lottery is undrawn.
     */
    fun acceptsEntries(now: Long) = !drawn && now in registrationOpensAt until registrationClosesAt

    /**
     * Checks the lottery ID, registration window, booking dates, winner count, and optional capacity.
     *
     * @param now Reference time in epoch milliseconds against which the closing time is validated.
     */
    internal fun validateTerms(now: Long) {
        require(lotteryId.isNotBlank() && '/' !in lotteryId) { "A valid lottery ID is required" }
        require(winnerCount > 0) { "Enter at least one winner" }
        require(waitlistCapacity == null || waitlistCapacity > 0) { "Waitlist capacity must be positive" }
        require(registrationOpensAt >= 0 && registrationOpensAt < registrationClosesAt) {
            "Registration must close after it opens"
        }
        require(registrationClosesAt > now) { "Registration must close in the future" }
        val start = parseBookingDate(bookingStart)
        require(parseBookingDate(bookingEnd) >= start) { "Booking end must be on or after booking start" }
        require(registrationClosesAt <= start) { "Registration must close before or at the start of booking" }
    }

    /**
     * Interprets a booking date in the lottery's time zone.
     *
     * @param date Booking date in YYYY-MM-DD format.
     * @return The start of that date in epoch milliseconds.
     */
    internal fun parseBookingDate(date: String): Long = parseDate(date, bookingZone())

    /**
     * Advances by one calendar day in the lottery's time zone.
     *
     * @param time Reference instant in epoch milliseconds.
     * @return The corresponding instant on the next calendar day.
     */
    internal fun nextBookingDay(time: Long): Long = Calendar.getInstance(bookingZone()).apply {
        timeInMillis = time
        add(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    /**
     * Formats a time as a booking date in the lottery's time zone.
     *
     * @param time Instant in epoch milliseconds.
     * @return Date in YYYY-MM-DD format.
     */
    internal fun bookingDate(time: Long): String = dateFormat(bookingZone()).format(time)

    private fun bookingZone(): TimeZone = if (bookingTimeZoneId.isEmpty()) {
        TimeZone.getDefault()
    } else {
        TimeZone.getTimeZone(bookingTimeZoneId)
    }

    /** Factory for validating new lottery listings. */
    companion object {
        /**
         * Validates a new lottery. When no cutoff is supplied, registration closes at the start of the first booking date.
         *
         * @param id ID to assign under the host campsite.
         * @param start First booking date in YYYY-MM-DD format.
         * @param end Last booking date in YYYY-MM-DD format.
         * @param winners Number of winner slots offered.
         * @param zone Time zone used to interpret the booking dates.
         * @param now Reference time in epoch milliseconds.
         * @param registrationOpensAt Inclusive registration opening in epoch milliseconds.
         * @param registrationClosesAt Optional exclusive registration cutoff in epoch milliseconds.
         * @param waitlistCapacity Maximum waitlist size, or null for no limit.
         * @param campsiteIds Campsites proposed for the lottery. Repeated IDs are collapsed.
         * @return Validated, undrawn lottery.
         */
        fun create(
            id: String,
            start: String,
            end: String,
            winners: Int,
            zone: TimeZone = TimeZone.getDefault(),
            now: Long = System.currentTimeMillis(),
            registrationOpensAt: Long = 0,
            registrationClosesAt: Long? = null,
            waitlistCapacity: Int? = null,
            campsiteIds: List<String> = emptyList()
        ): Lottery = Lottery(
            lotteryId = id,
            bookingStart = start,
            bookingEnd = end,
            winnerCount = winners,
            registrationClosesAt = registrationClosesAt ?: parseDate(start, zone),
            registrationOpensAt = registrationOpensAt,
            waitlistCapacity = waitlistCapacity,
            campsiteIds = campsiteIds.distinct(),
            bookingTimeZoneId = zone.id
        ).also { it.validateTerms(now) }

        private fun dateFormat(zone: TimeZone) = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            isLenient = false
            timeZone = zone
        }

        private fun parseDate(value: String, zone: TimeZone): Long {
            require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) {
                "Enter dates as YYYY-MM-DD"
            }
            return requireNotNull(dateFormat(zone).parse(value, java.text.ParsePosition(0))) {
                "Enter a valid calendar date"
            }.time
        }
    }
}
