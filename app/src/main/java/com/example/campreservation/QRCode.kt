package com.example.campreservation

class QRCode(val campsiteId: String) {

    // Returns the text that goes inside the QR picture
    fun getText() = PREFIX + campsiteId
    companion object {
        private const val PREFIX = "campreservation://campsite/"
        fun parse(text: String): String? = 
            text.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf { it.isNotBlank() }
    }
}
