package com.example.campreservation

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds the downloadable CSV of notifications (US 01.05.02 and 01.07.02). */
object NotificationCsv {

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