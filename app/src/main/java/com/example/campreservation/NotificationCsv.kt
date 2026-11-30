/*
 * Serializes inbox notifications as CSV for the app's export action.
 */
package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds a CSV containing the date, type, title, and message of each notification. */
object NotificationCsv {

    /**
     * Formats notifications as CSV and escapes cells that contain commas, quotes, or line breaks.
     *
     * @param items Notifications to export, in output order.
     * @param formatDate Function that converts each timestamp to a date label.
     * @return CSV text with a header row.
     */
    fun build(
        items: List<Notification>,
        formatDate: (Long) -> String = { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it)) }
    ): String {
        val out = StringBuilder("Date,Type,Title,Message\n")
        for (n in items) {
            out.append(cell(formatDate(n.timestamp))).append(',')
                .append(cell(n.type)).append(',')
                .append(cell(n.title)).append(',')
                .append(cell(n.body)).append('\n')
        }
        return out.toString()
    }

    private fun cell(raw: String): String {
        var text = raw.replace("\r", " ").replace("\n", " ")
        // stop spreadsheet apps from running owner-written text as a formula
        if (text.isNotEmpty() && text[0] in "=+-@") text = "'" + text
        return if (text.contains(',') || text.contains('"')) {
            "\"" + text.replace("\"", "\"\"") + "\""
        } else {
            text
        }
    }
}