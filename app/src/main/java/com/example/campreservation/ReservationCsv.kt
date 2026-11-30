package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds a CSV of reservations (US 01.05.02, 01.07.02). */
object ReservationCsv {
    private fun cell(value: String): String {
        val safe = if (value.firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun build(list: List<Reservation>): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val rows = list.map { r ->
            listOf(
                r.reservationId, r.campName, day.format(Date(r.startDate)), day.format(Date(r.endDate)),
                r.guests.toString(), "%.2f".format(Locale.US, r.totalPrice), r.status
            ).joinToString(",") { cell(it) }
        }
        return (listOf("reservationId,campsite,checkIn,checkOut,guests,total,status") + rows).joinToString("\n")
    }
}