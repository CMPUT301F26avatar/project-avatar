/*
 * Defines a campsite lottery and its registration cutoff.
 * Lottery publishing and entry are still disconnected from the main owner and entrant screens.
 */
package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Describes a campsite booking period, the number of available winner slots, and draw status.
 *
 * @constructor Creates a lottery record. Use [Lottery.Companion.create] to validate a new listing.
 * @param lotteryId Unique ID within the campsite.
 * @param bookingStart First booking date in YYYY-MM-DD format.
 * @param bookingEnd Last booking date in YYYY-MM-DD format.
 * @param winnerCount Number of available winner slots.
 * @param registrationClosesAt Registration cutoff in epoch milliseconds.
 * @param drawn Whether the lottery draw has been completed.
 */
data class Lottery(
    val lotteryId: String = "",
    val bookingStart: String = "",
    val bookingEnd: String = "",
    val winnerCount: Int = 0,
    val registrationClosesAt: Long = 0,
    val drawn: Boolean = false
) {
    /**
     * Checks whether registration is open at the given instant.
     *
     * @param now Time to check, in epoch milliseconds.
     * @return True before the registration cutoff if the lottery is still undrawn.
     */
    fun acceptsEntries(now: Long) = !drawn && now < registrationClosesAt

    /** Factory for validating new lottery listings. */
    companion object {
        /**
         * Validates a new lottery and sets its entry cutoff to midnight at the start of the first booking date.
         * Invalid dates, a start that is already due, and nonpositive winner counts cause an
         * [IllegalArgumentException].
         *
         * @param id Unique ID to assign within the campsite.
         * @param start First booking date in YYYY-MM-DD format, strictly in the future.
         * @param end Last booking date in YYYY-MM-DD format, on or after the start date.
         * @param winners Number of winner slots to offer.
         * @param zone Time zone used to interpret the booking dates.
         * @param now Reference time in epoch milliseconds.
         * @return A validated, undrawn lottery.
         */
        fun create(
            id: String, start: String, end: String, winners: Int,
            zone: TimeZone = TimeZone.getDefault(), now: Long = System.currentTimeMillis()
        ): Lottery {
            val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
                timeZone = zone
            }
            fun parseDate(value: String): Long {
                require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) {
                    "Enter dates as YYYY-MM-DD"
                }
                return requireNotNull(format.parse(value, java.text.ParsePosition(0))) {
                    "Enter a valid calendar date"
                }.time
            }
            val startTime = parseDate(start)
            require(parseDate(end) >= startTime) { "Booking end must be on or after booking start" }
            require(startTime > now) { "Choose a future booking start so entrants have time to join" }
            require(winners > 0) { "Enter at least one winner" }
            return Lottery(id, start, end, winners, startTime)
        }
    }
}
