/*
 * Exercises date ranges displayed on the owner booked-dates screen.
 */
package com.example.campreservation

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

/** Covers campsite, reservation status, and date boundaries for booked nights. */
class AvailabilityScheduleTest {
    private val campsite = Campsite(campsiteId = "site-a")

    @Test
    fun includesOnlyRemainingConfirmedNightsForTheSelectedCampsite() {
        val schedule = AvailabilitySchedule(
            campsite,
            listOf(
                reservation(20, 21),
                reservation(2, 5),
                reservation(5, 10),
                reservation(11, 15, status = Reservation.STATUS_CANCELLED),
                reservation(16, 18, campsiteId = "site-b")
            )
        )

        assertEquals(
            listOf("20270107".."20270109", "20270120".."20270120"),
            schedule.currentBookedDateRanges(january(7, hour = 15))
        )
    }

    @Test
    fun doesNotCountCheckoutDayAfterTheSpringClockChange() {
        val originalZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Edmonton"))
            val stay = Reservation(campsiteId = campsite.campsiteId, startDate = march(13), endDate = march(15))
            val schedule = AvailabilitySchedule(campsite, listOf(stay))

            assertEquals(listOf("20270314".."20270314"), schedule.currentBookedDateRanges(march(14)))
            assertEquals(emptyList<ClosedRange<String>>(), schedule.currentBookedDateRanges(march(15)))
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }

    private fun reservation(
        from: Int,
        to: Int,
        status: String = Reservation.STATUS_CONFIRMED,
        campsiteId: String = campsite.campsiteId
    ) = Reservation(campsiteId = campsiteId, startDate = january(from), endDate = january(to), status = status)

    private fun january(day: Int, hour: Int = 0): Long = time(Calendar.JANUARY, day, hour)

    private fun march(day: Int): Long = time(Calendar.MARCH, day, 0)

    private fun time(month: Int, day: Int, hour: Int): Long = Calendar.getInstance().apply {
        clear()
        set(2027, month, day, hour, 0)
    }.timeInMillis
}
