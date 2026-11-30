/*
 * Tests the encoding of notification history into CSV for export.
 */
package com.example.campreservation

import org.junit.Assert.assertEquals
import org.junit.Test

/** Covers date formatting, output fields, and CSV escaping. */
class NotificationCsvTest {

    private fun csv(vararg n: Notification) = NotificationCsv.build(n.toList()) { "D" }

    @Test fun emptyList_hasOnlyHeader() {
        assertEquals("Date,Type,Title,Message\n", csv())
    }

    @Test fun oneRow() {
        assertEquals(
            "Date,Type,Title,Message\nD,WIN,T,B\n",
            csv(Notification(title = "T", body = "B", type = "WIN"))
        )
    }

    @Test fun commasAreQuoted() {
        assertEquals(
            "Date,Type,Title,Message\nD,GENERAL,T,\"a,b\"\n",
            csv(Notification(title = "T", body = "a,b"))
        )
    }

    @Test fun quotesAreDoubled() {
        assertEquals(
            "Date,Type,Title,Message\nD,GENERAL,T,\"say \"\"hi\"\"\"\n",
            csv(Notification(title = "T", body = "say \"hi\""))
        )
    }

    @Test fun newlinesBecomeSpaces() {
        assertEquals(
            "Date,Type,Title,Message\nD,GENERAL,T,a b\n",
            csv(Notification(title = "T", body = "a\nb"))
        )
    }

    @Test fun formulaTextIsDefused() {
        assertEquals(
            "Date,Type,Title,Message\nD,GENERAL,T,'=SUM(A1)\n",
            csv(Notification(title = "T", body = "=SUM(A1)"))
        )
    }

    @Test fun multipleRowsKeepOrder() {
        val out = csv(Notification(title = "One"), Notification(title = "Two"))
        assertEquals(3, out.trim().split("\n").size)
        assertEquals(true, out.indexOf("One") < out.indexOf("Two"))
    }
}