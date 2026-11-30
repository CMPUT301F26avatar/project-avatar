/*
 * Displays campsite details, role-specific controls, and the promotional QR code for owners and administrators.
 * The calendar control depends on the caller supplying a handler.
 */
package com.example.campreservation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** Identifies the role that determines which screens and campsite actions are offered. */
enum class UserRole { ENTRANT, OWNER, ADMIN }

/**
 * Renders a campsite listing and delegates screen actions to the supplied callbacks.
 *
 * @param campsite Listing to display.
 * @param role Role used to decide which actions are offered.
 * @param lotteryActive Whether entrant waitlist controls should be shown.
 * @param isOnWaitlist Whether the entrant is already on the waitlist.
 * @param onJoinWaitlist Invoked when an entrant chooses to join.
 * @param onLeaveWaitlist Invoked when an entrant chooses to leave.
 * @param onEditCampsite Invoked when an owner chooses to edit the campsite.
 * @param onManageLottery Invoked when an owner chooses to manage the lottery.
 * @param onRemoveCampsite Invoked when an administrator chooses to remove the campsite.
 * @param onBack Invoked when the user selects Back.
 * @param onViewCalendar Invoked when the user selects the dates or bookings control.
 * @param extra Additional role-specific content displayed below the shared listing.
 */
@Composable
fun CampView(
    campsite: Campsite,
    role: UserRole,
    lotteryActive: Boolean,
    isOnWaitlist: Boolean,
    onJoinWaitlist: () -> Unit,
    onLeaveWaitlist: () -> Unit,
    onEditCampsite: () -> Unit,
    onManageLottery: () -> Unit,
    onRemoveCampsite: () -> Unit,
    onBack: () -> Unit,
    onViewCalendar: () -> Unit = {},
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        OutlinedButton(onClick = onBack) { Text("Back") }

        campsite.imageUrl?.let { PictureView(it, Modifier.fillMaxWidth().height(200.dp)) }

        Text(campsite.campName)
        Text("Price: $${campsite.pricePerNight} per night")
        Text("Max occupancy: ${campsite.maxOccupancy}")
        Text("Location: ${campsite.location}")
        Text(campsite.descr)

        if (campsite.tags.isNotEmpty()) {
            Text("Tags: ${campsite.tags.joinToString(", ")}")
        }

        Text("Rules: ${campsite.rules}")
        Text("Cancellation policy: ${campsite.cancellationPolicy}")

        // Map: only if the owner placed a pin
        /**
        val place = Location(campsite)
        if (place.hasCoordinates()) {
            MapView().Content(location = place, modifier = Modifier.fillMaxWidth().height(200.dp))
        }
        **/

        // Calendar button
        OutlinedButton(onClick = onViewCalendar) {
            Text(if (role == UserRole.OWNER) "View booked dates" else "See available dates")
        }

        // QR code for owners (and admins) to print and share (US 02.02.01)
        if (role == UserRole.OWNER || role == UserRole.ADMIN) {
            val qrText = QRCode(campsite.campsiteId).getText()
            // remember(...) draws the picture once instead of every time the screen redraws
            val qrBitmap = remember(qrText) { makeQrBitmap(qrText) }
            Text("Campsite QR code")
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = "Campsite QR code",
                modifier = Modifier.size(220.dp)
            )
        }
        
        // Entrants: join or leave waitlist, only if a lottery is active
        if (role == UserRole.ENTRANT && lotteryActive) {
            if (isOnWaitlist) {
                Button(onClick = onLeaveWaitlist) { Text("Leave waitlist") }
            } else {
                Button(onClick = onJoinWaitlist) { Text("Join waitlist") }
            }
        }

        // Owners: edit campsite and manage lottery
        if (role == UserRole.OWNER) {
            Button(onClick = onEditCampsite) { Text("Edit campsite") }
            Button(onClick = onManageLottery) { Text("Manage lottery") }
        }

        // Admins: remove campsite
        if (role == UserRole.ADMIN) {
            Button(onClick = onRemoveCampsite) { Text("Remove campsite") }
        }

        extra()
    }
}

/**
 * Draws a QR code picture for [text] (used by CampView above).
 * The ZXing library turns the text into a grid of true/false squares (a BitMatrix):
 * true = black square, false = white square. We copy that grid onto a Bitmap, pixel by pixel.
 */
private fun makeQrBitmap(text: String, size: Int = 512): Bitmap {
    val grid = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bitmap = Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.RGB_565)
    for (x in 0 until grid.width) {
        for (y in 0 until grid.height) {
            bitmap.setPixel(x, y, if (grid.get(x, y)) Color.BLACK else Color.WHITE)
        }
    }
    return bitmap
}