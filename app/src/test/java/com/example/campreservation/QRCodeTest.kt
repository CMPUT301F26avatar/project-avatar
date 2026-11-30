/*
 * Tests construction and parsing of campsite QR payloads.
 */
package com.example.campreservation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Covers valid campsite QR codes and rejection of unrelated or incomplete payloads. */
class QRCodeTest {

    @Test
    fun getText_putsPrefixInFrontOfCampsiteId() {
        val qr = QRCode("camp-123")
        assertEquals("campreservation://campsite/camp-123", qr.getText())
    }

    @Test
    fun campsiteId_isKept() {
        val qr = QRCode("camp-123")
        assertEquals("camp-123", qr.campsiteId)
    }

    @Test
    fun parse_readsBackTheCampsiteId() {
        // What the owner prints is exactly what the entrant's scan gives back
        val text = QRCode("camp-123").getText()
        assertEquals("camp-123", QRCode.parse(text))
    }

    @Test
    fun parse_worksForARealLookingId() {
        val id = "3f1c9a52-8d4e-4b0a-9a1f-2c7e5d6b8a90"   // campsite ids are UUIDs
        assertEquals(id, QRCode.parse(QRCode(id).getText()))
    }

    @Test
    fun parse_rejectsAQrCodeFromSomewhereElse() {
        assertNull(QRCode.parse("https://www.google.com"))
    }

    @Test
    fun parse_rejectsPlainText() {
        assertNull(QRCode.parse("camp-123"))
    }

    @Test
    fun parse_rejectsEmptyText() {
        assertNull(QRCode.parse(""))
    }

    @Test
    fun parse_rejectsPrefixWithNoId() {
        assertNull(QRCode.parse("campreservation://campsite/"))
    }

    @Test
    fun parse_rejectsPrefixFollowedOnlyBySpaces() {
        assertNull(QRCode.parse("campreservation://campsite/   "))
    }

    @Test
    fun parse_isCaseSensitive() {
        assertNull(QRCode.parse("CAMPRESERVATION://CAMPSITE/camp-123"))
    }

    @Test
    fun parse_rejectsPrefixInTheMiddle() {
        assertNull(QRCode.parse("hello campreservation://campsite/camp-123"))
    }
}
