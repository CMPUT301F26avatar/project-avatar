package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class AvailabilitySchedule(
    val campsite: Campsite,
    reservations: List<Reservation>
) {
    // Only confirmed reservations for this campsite take up dates. Cancelled ones don't.
    private val booked: MutableList<Reservation> = reservations
        .filter { it.campsiteId == campsite.campsiteId && it.isActive() }
        .toMutableList()

    // The confirmed reservations, earliest dates first
    fun bookedReservations(): List<Reservation> = booked.sortedBy { it.startDate }

    /**
     * Lists each confirmed stay's remaining booked nights, starting with the earliest.
     *
     * @param now Time used to determine today's date in the same local calendar as booking night keys.
     * @return Inclusive yyyyMMdd ranges. Checkout is excluded.
     */
    fun currentBookedDateRanges(now: Long = System.currentTimeMillis()): List<ClosedRange<String>> {
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        return bookedReservations().mapNotNull { reservation ->
            val remaining = reservation.nightKeys().dropWhile { it < today }
            remaining.firstOrNull()?.let { it..remaining.last() }
        }
    }

    // Returns true if the day selected is open by the campsite owner
    /*fun isOpen(day: Long): Boolean {
        val afterStart = campsite.availableFrom == 0L || day >= campsite.availableFrom
        val beforeEnd = campsite.availableUntil == 0L || day <= campsite.availableUntil
        return afterStart && beforeEnd
    }*/

    // True if a confirmed reservation covers the night of [day]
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

    // True if the night of [day] can still be booked
    /*fun isFreeOn(day: Long): Boolean = isOpen(day) && !isBooked(day)*/

    // True if every night from [checkIn] up to (not including) [checkOut] is free
    // The check-out day itself doesn't need to be free: someone else can check in that day
    /*fun isFree(checkIn: Long, checkOut: Long): Boolean {
        val nights = nightsBetween(checkIn, checkOut)
        if (nights.isEmpty()) return false
        return nights.all { isFreeOn(it) }
    }*/

    // Blocks the reservation's dates (call after a reservation is confirmed)
    fun block(reservation: Reservation) {
        if (reservation.campsiteId == campsite.campsiteId && reservation.isActive()) {
            booked.add(reservation)
        }
    }

    // Unblocks a reservation's dates (call after it is cancelled or rejected)
    fun unblock(reservationId: String) {
        booked.removeAll { it.reservationId == reservationId }
    }

    companion object {
        // Milliseconds in one day. 
        const val DAY_MS = 24 * 60 * 60 * 1000L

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

       /* fun freeCampsites(
            campsites: List<Campsite>,
            allReservations: List<Reservation>,
            checkIn: Long,
            checkOut: Long
        ): List<Campsite> =
            campsites.filter { AvailabilitySchedule(it, allReservations).isFree(checkIn, checkOut) }
*/
        fun today(): Long {
            val now = System.currentTimeMillis()
            val local = now + TimeZone.getDefault().getOffset(now)
            return local - (local % DAY_MS)
        }

        fun formatDate(day: Long): String {
            val format = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date(day))
        }
    }
}
