/*
 * Defines registration and booking terms for single- and multi-campsite lotteries.
 */
package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Lottery terms and the state of the draw. */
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
    /** Registration includes the opening instant and excludes the closing instant. */
    fun acceptsEntries(now: Long) = !drawn && now in registrationOpensAt until registrationClosesAt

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

    internal fun parseBookingDate(date: String): Long = parseDate(date, bookingZone())

    internal fun nextBookingDay(time: Long): Long = Calendar.getInstance(bookingZone()).apply {
        timeInMillis = time
        add(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    internal fun bookingDate(time: Long): String = dateFormat(bookingZone()).format(time)

    private fun bookingZone(): TimeZone = if (bookingTimeZoneId.isEmpty()) {
        TimeZone.getDefault()
    } else {
        TimeZone.getTimeZone(bookingTimeZoneId)
    }

    companion object {
        /** Creates a lottery. By default, registration closes at booking start for older callers. */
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
