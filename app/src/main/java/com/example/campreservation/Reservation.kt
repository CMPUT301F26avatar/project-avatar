package com.example.campreservation

import com.google.firebase.firestore.Exclude
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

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

    fun validationError(): String? = when{
        campsiteId.isBlank() -> "Campsite is required"
        deviceId.isBlank() -> "Entrant is required"
        startDate <= 0 || endDate <= 0 -> "Dates are required"
        endDate <= startDate -> "Check-out date must be after check-in date"
        guests < 1 -> "At least one guest is required for reservation"
        else -> null
    }
    /**
     * Checks a NEW booking made by an entrant (US 02.11.01): the entrant must have confirmed
     * they read the campsite rules and cancellation policy, and the usual checks must pass.
     * Returns a message saying what's wrong, or null if the booking can go ahead.
     */
    fun newBookingError(): String? {
        if (!rulesAccepted) {
            return "Please confirm you have read the campsite rules and cancellation policy"
        }
        return validationError()
    }

    @Exclude fun isActive() = status == STATUS_CONFIRMED
    @Exclude fun isCancelled() = status == STATUS_CANCELLED
    @Exclude fun isRejected() = status == STATUS_REJECTED
    fun isOwnedBy(userId: String) = deviceId == userId

    // owner can only reject active reservations that haven't finished yet
    fun canReject(now: Long = System.currentTimeMillis()): Boolean = isActive() && endDate > now

    // does this reservation belong to one of this owner's campsites?
    fun isForCampsiteOwner(userId: String) = ownerId == userId

    fun statusLabel(): String = when (status) {
        STATUS_CONFIRMED -> "Confirmed"
        STATUS_CANCELLED -> "Cancelled"
        STATUS_REJECTED -> "Rejected by owner"
        else -> status
    }

    fun overlaps(start: Long, end: Long): Boolean = startDate< end && start< endDate

    fun nights(): Long = nightsBetween(startDate, endDate)

    fun canCancel(now: Long = System.currentTimeMillis()): Boolean = isActive() && startDate > now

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

    companion object {
        const val STATUS_CONFIRMED = "CONFIRMED"
        const val STATUS_CANCELLED = "CANCELLED"
        const val STATUS_REJECTED = "REJECTED"

        private const val DAY_MS = 86_400_000.0

        fun nightsBetween(start: Long, end: Long): Long =
            maxOf(((end - start) / DAY_MS).roundToLong(), 0L)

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