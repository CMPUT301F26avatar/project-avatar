/*
 * Defines the text format for QR codes that identify campsite listings.
 * The current screens have no controls for rendering or scanning these codes.
 */
package com.example.campreservation

/**
 * Represents the app-specific QR payload for a campsite.
 *
 * @constructor Creates a payload for the supplied campsite.
 * @param campsiteId ID to embed in the QR payload.
 */
class QRCode(val campsiteId: String) {

    /**
     * Builds the text to encode in the QR image.
     *
     * @return The app's campsite URI prefix followed by the campsite ID.
     */
    fun getText() = PREFIX + campsiteId
    /** Parser and URI prefix used by campsite QR codes. */
    companion object {
        private const val PREFIX = "campreservation://campsite/"
        /**
         * Extracts a campsite ID from a scanned QR payload that uses the app's prefix.
         *
         * @param text Decoded text from the QR code.
         * @return The campsite ID, or null when the prefix is missing or the ID is blank.
         */
        fun parse(text: String): String? = 
            text.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf { it.isNotBlank() }
    }
}
