/*
 * Defines reservations, owner rejection and entrant cancellation states, and the date keys used for booking locks.
 */
package com.example.campreservation

import com.google.firebase.firestore.Exclude
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

/**
 * Records a campsite stay, its price and status, and whether the entrant accepted the rules. Check-in is inclusive and checkout is exclusive.
 *
 * @constructor Creates a booking record with confirmed status by default.
 * @param reservationId Unique booking ID.
 * @param campsiteId ID of the campsite being booked.
 * @param campName Campsite name captured at the time of booking.
 * @param ownerId Device ID of the campsite owner.
 * @param deviceId Device ID of the entrant who made the booking.
 * @param startDate Check-in time in epoch milliseconds.
 * @param endDate Checkout time in epoch milliseconds.
 * @param guests Number of guests.
 * @param totalPrice Total price of the stay.
 * @param status Stored booking status.
 * @param createdAt Creation time in epoch milliseconds.
 * @param rulesAccepted Whether the entrant accepted the campsite rules and cancellation policy.
 */
data class Reservation(
    val reservationId: String = UUID.randomUUID().toString(),
    val campsiteId: String = "",
    val campName: String = "",
    val ownerId: String = "",
    val deviceId: String = "",
    val startDate: Long = 0,
    val endDate: Long = 0,
    val guests: Int = 1,
    val totalPrice: Double = 0.0,
    val status: String = STATUS_CONFIRMED,
    val createdAt: Long = System.currentTimeMillis(),
    val rulesAccepted: Boolean = false
){

    /**
     * Checks the campsite and entrant identifiers, date range, and guest count.
     *
     * @return The first validation error, or null if those fields pass.
     */
    fun validationError(): String? = when{
        campsiteId.isBlank() -> "Campsite is required"
        deviceId.isBlank() -> "Entrant is required"
        startDate <= 0 || endDate <= 0 -> "Dates are required"
        endDate <= startDate -> "Check-out date must be after check-in date"
        guests < 1 -> "At least one guest is required for reservation"
        else -> null
    }
    /**
     * Validates a new booking, including the entrant's acknowledgement of the rules and cancellation policy.
     *
     * @return The first validation error, or null when the new booking passes.
     */
    fun newBookingError(): String? {
        if (!rulesAccepted) {
            return "Please confirm you have read the campsite rules and cancellation policy"
        }
        return validationError()
    }

    /**
     * Checks the stored booking status.
     *
     * @return True when the reservation is confirmed.
     */
    @Exclude fun isActive() = status == STATUS_CONFIRMED
    /**
     * Checks whether the reservation was cancelled.
     *
     * @return True when the stored status is cancelled.
     */
    @Exclude fun isCancelled() = status == STATUS_CANCELLED
    /**
     * Checks whether the owner rejected the booking.
     *
     * @return True when the stored status is rejected.
     */
    @Exclude fun isRejected() = status == STATUS_REJECTED
    /**
     * Checks whether the supplied device ID belongs to the entrant who made the booking.
     *
     * @param userId Device ID to compare with the booking's entrant ID.
     * @return True when the IDs match.
     */
    fun isOwnedBy(userId: String) = deviceId == userId

    // owner can only reject active reservations that haven't finished yet
    /**
     * Checks whether an active booking still has time remaining.
     *
     * @param now Reference time in epoch milliseconds.
     * @return True for a confirmed booking ending after the reference time.
     */
    fun canReject(now: Long = System.currentTimeMillis()): Boolean = isActive() && endDate > now

    // does this reservation belong to one of this owner's campsites?
    /**
     * Compares a device ID with the stored owner ID.
     *
     * @param userId Device ID to check.
     * @return True when the IDs match.
     */
    fun isForCampsiteOwner(userId: String) = ownerId == userId

    /**
     * Provides the display label for the stored booking status.
     *
     * @return User-facing status text.
     */
    fun statusLabel(): String = when (status) {
        STATUS_CONFIRMED -> "Confirmed"
        STATUS_CANCELLED -> "Cancelled"
        STATUS_REJECTED -> "Rejected by owner"
        else -> status
    }

    /**
     * Tests whether a time range intersects the reservation. Ranges that touch only at an endpoint are disjoint.
     *
     * @param start Inclusive start of the range in epoch milliseconds.
     * @param end Exclusive end of the range in epoch milliseconds.
     * @return True when each range starts before the other ends.
     */
    fun overlaps(start: Long, end: Long): Boolean = startDate< end && start< endDate

    /**
     * Counts the nights used to price this booking.
     *
     * @return The duration rounded to the nearest 24-hour day, with a minimum of zero.
     */
    fun nights(): Long = nightsBetween(startDate, endDate)

    /**
     * Checks whether the reservation is confirmed and check-in is still in the future.
     *
     * @param now Time to check, in epoch milliseconds.
     * @return True when the reservation meets both conditions.
     */
    fun canCancel(now: Long = System.currentTimeMillis()): Boolean = isActive() && startDate > now

    /**
     * Generates Firestore document keys for the nights occupied by this stay in the device's time zone.
     *
     * @return YYYYMMDD keys from check-in up to, but excluding, check-out.
     */
    fun nightKeys(): List<String> {
        val format = SimpleDateFormat("yyyyMMdd", Locale.US)
        val day = Calendar.getInstance().apply { timeInMillis = startDate }
        val keys = mutableListOf<String>()
        while (day.timeInMillis < endDate) {
            keys.add(format.format(day.time))
            day.add(Calendar.DAY_OF_MONTH, 1)
        }
        return keys
    }

    /** Booking statuses, duration calculation, and the campsite booking factory. */
    companion object {
        /** Stored status for a confirmed booking. */
        const val STATUS_CONFIRMED = "CONFIRMED"
        /** Stored status for a cancelled booking. */
        const val STATUS_CANCELLED = "CANCELLED"
        /** Stored status for bookings rejected by the owner. */
        const val STATUS_REJECTED = "REJECTED"

        private const val DAY_MS = 86_400_000.0

        /**
         * Converts a booking duration to a whole number of nights.
         *
         * @param start Check-in time in epoch milliseconds.
         * @param end Check-out time in epoch milliseconds.
         * @return The duration rounded to the nearest 24-hour day, with a minimum of zero.
         */
        fun nightsBetween(start: Long, end: Long): Long =
            maxOf(((end - start) / DAY_MS).roundToLong(), 0L)

        /**
         * Creates a booking draft using campsite details and the nightly rate.
         *
         * @param campsite Listing that supplies the site details and nightly price.
         * @param deviceId Device ID of the entrant making the booking.
         * @param startDate Check-in time in epoch milliseconds.
         * @param endDate Checkout time in epoch milliseconds.
         * @param guests Number of guests.
         * @param rulesAccepted Whether the entrant acknowledged the campsite's rules and cancellation policy.
         * @return New reservation before validation or persistence.
         */
        fun forCampsite(
            campsite: Campsite,
            deviceId: String,
            startDate: Long,
            endDate: Long,
            guests: Int,
            rulesAccepted: Boolean = false
        ):  Reservation {
            return Reservation(
                campsiteId = campsite.campsiteId,
                campName = campsite.campName,
                ownerId = campsite.ownerId,
                deviceId = deviceId,
                startDate = startDate,
                endDate = endDate,
                guests = guests,
                totalPrice = nightsBetween(startDate, endDate) * campsite.pricePerNight,
                rulesAccepted = rulesAccepted
            )
        }
    }
}