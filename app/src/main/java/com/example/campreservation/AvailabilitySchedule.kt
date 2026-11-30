/*
 * Computes campsite availability from the configured open dates and a list of reservations.
 * The current campsite search has no date filter that uses this schedule.
 */
package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Tracks confirmed bookings for one campsite in memory and checks which nights are free.
 *
 * @constructor Creates a schedule from the supplied reservation snapshot.
 * @param campsite Listing that supplies the campsite ID and its opening dates.
 * @param reservations Initial bookings. Only confirmed bookings for this campsite are kept.
 */
class AvailabilitySchedule(
    val campsite: Campsite,
    reservations: List<Reservation>
) {
    // Only confirmed reservations for this campsite take up dates. Cancelled ones don't.
    private val booked: MutableList<Reservation> = reservations
        .filter { it.campsiteId == campsite.campsiteId && it.isActive() }
        .toMutableList()

    /**
     * Lists the bookings currently blocking nights in the schedule.
     *
     * @return Confirmed reservations sorted by check-in time, earliest first.
     */
    fun bookedReservations(): List<Reservation> = booked.sortedBy { it.startDate }

    /**
     * Checks the campsite's configured opening dates. A zero bound leaves that end of the range open.
     *
     * @param day Start of the day to check in epoch milliseconds.
     * @return True when the day falls within the inclusive opening dates.
     */
    fun isOpen(day: Long): Boolean {
        val afterStart = campsite.availableFrom == 0L || day >= campsite.availableFrom
        val beforeEnd = campsite.availableUntil == 0L || day <= campsite.availableUntil
        return afterStart && beforeEnd
    }

    /**
     * Checks whether a confirmed reservation overlaps the 24-hour period beginning at [day].
     *
     * @param day Start of the night to check in epoch milliseconds.
     * @return True when any tracked booking overlaps the night.
     */
    fun isBooked(day: Long): Boolean {
        val nightStart = day
        val nightEnd = day + DAY_MS

        for (reservation in booked){
            // Returns true if the reservation use any part of the night
            if (reservation.overlaps(nightStart, nightEnd)){
                return true
            }
        }
        return false
    }

    /**
     * Checks whether the campsite is open and has no booking for the given night.
     *
     * @param day Start of the night to check in epoch milliseconds.
     * @return True when the night is available.
     */
    fun isFreeOn(day: Long): Boolean = isOpen(day) && !isBooked(day)

    /**
     * Checks availability for every night from check-in up to the check-out date.
     *
     * @param checkIn Start of the stay in epoch milliseconds.
     * @param checkOut End of the stay in epoch milliseconds. The check-out day is excluded.
     * @return True when the stay includes at least one night and all its nights are free.
     */
    fun isFree(checkIn: Long, checkOut: Long): Boolean {
        val nights = nightsBetween(checkIn, checkOut)
        if (nights.isEmpty()) return false
        return nights.all { isFreeOn(it) }
    }

    /**
     * Adds a confirmed reservation for this campsite to the in-memory schedule.
     *
     * @param reservation Booking to add. Other campsites' bookings and inactive bookings are ignored.
     */
    fun block(reservation: Reservation) {
        if (reservation.campsiteId == campsite.campsiteId && reservation.isActive()) {
            booked.add(reservation)
        }
    }

    /**
     * Removes the tracked booking after it is cancelled or rejected.
     *
     * @param reservationId ID of the booking whose nights should be released in this schedule.
     */
    fun unblock(reservationId: String) {
        booked.removeAll { it.reservationId == reservationId }
    }

    /** Date conversion and listing filters shared by availability schedules. */
    companion object {
        /** Number of milliseconds in a 24-hour day. */
        const val DAY_MS = 24 * 60 * 60 * 1000L

        /**
         * Aligns the supplied times to UTC day boundaries and lists the nights in the stay.
         *
         * @param checkIn Start of the stay in epoch milliseconds.
         * @param checkOut End of the stay in epoch milliseconds.
         * @return Starts of the nights in the requested stay in epoch milliseconds, excluding the check-out day.
         */
        fun nightsBetween(checkIn: Long, checkOut: Long): List<Long> {
            val nights = mutableListOf<Long>()
            var night = checkIn - (checkIn % DAY_MS)
            val end = checkOut - (checkOut % DAY_MS)
            while (night < end) {
                nights.add(night)
                night += DAY_MS
            }
            return nights
        }

        /**
         * Filters listings by whether their schedules are free for a proposed stay.
         *
         * @param campsites Listings to check.
         * @param allReservations Booking snapshot used to construct the schedules.
         * @param checkIn Start of the stay in epoch milliseconds.
         * @param checkOut End of the stay in epoch milliseconds. The check-out day is excluded.
         * @return Listings that can accommodate every night of the stay.
         */
        fun freeCampsites(
            campsites: List<Campsite>,
            allReservations: List<Reservation>,
            checkIn: Long,
            checkOut: Long
        ): List<Campsite> =
            campsites.filter { AvailabilitySchedule(it, allReservations).isFree(checkIn, checkOut) }

        /**
         * Determines today's calendar date in the device's time zone.
         *
         * @return The start of that calendar date encoded as midnight UTC in epoch milliseconds.
         */
        fun today(): Long {
            val now = System.currentTimeMillis()
            val local = now + TimeZone.getDefault().getOffset(now)
            return local - (local % DAY_MS)
        }

        /**
         * Formats a schedule day in the device's locale, interpreting the timestamp in UTC.
         *
         * @param day Day to format in epoch milliseconds.
         * @return A date label with an abbreviated month, day, and year.
         */
        fun formatDate(day: Long): String {
            val format = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date(day))
        }
    }
}
