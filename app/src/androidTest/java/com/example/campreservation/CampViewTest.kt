package com.example.campreservation

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UI tests for the CampView screen. They draw the real screen,
 * so they run on an emulator or phone.
 */
@RunWith(AndroidJUnit4::class)
class CampViewTest {

    // Gives each test an empty screen to draw on
    @get:Rule
    val composeRule = createComposeRule()

    private val campsite = Campsite(
        campsiteId = "camp-1",
        campName = "Pine Lake",
        location = "Jasper, AB",
        pricePerNight = 35.0
    )

    // Remembers which button was pressed last
    private var clicked = ""

    // Shows CampView for one role. Each button just writes its name into "clicked".
    private fun show(role: UserRole, lotteryActive: Boolean = false) {
        composeRule.setContent {
            CampView(
                campsite = campsite,
                role = role,
                lotteryActive = lotteryActive,
                isOnWaitlist = false,
                onJoinWaitlist = { clicked = "join" },
                onLeaveWaitlist = { clicked = "leave" },
                onEditCampsite = { clicked = "edit" },
                onManageLottery = { clicked = "lottery" },
                onRemoveCampsite = { clicked = "remove" },
                onBack = { clicked = "back" }
            )
        }
    }

    // Scrolls to a button (it may be below the bottom of the screen) and taps it
    private fun tap(buttonText: String) {
        composeRule.onNodeWithText(buttonText).performScrollTo().performClick()
    }

    @Test
    fun showsCampsiteDetails() {
        show(UserRole.ENTRANT)

        composeRule.onNodeWithText("Pine Lake").assertExists()
        composeRule.onNodeWithText("Price: \$35.0 per night").assertExists()
        composeRule.onNodeWithText("Location: Jasper, AB").assertExists()
    }

    @Test
    fun backButtonWorks() {
        show(UserRole.ENTRANT)

        tap("Back")

        assertEquals("back", clicked)
    }

    @Test
    fun entrantCanJoinWaitlist() {
        show(UserRole.ENTRANT, lotteryActive = true)

        tap("Join waitlist")

        assertEquals("join", clicked)
    }

    @Test
    fun entrantDoesNotSeeQrCode() {
        show(UserRole.ENTRANT)

        composeRule.onNodeWithContentDescription("Campsite QR code").assertDoesNotExist()
    }

    @Test
    fun ownerSeesQrCodeAndCanEdit() {
        show(UserRole.OWNER)

        composeRule.onNodeWithContentDescription("Campsite QR code").assertExists()
        tap("Edit campsite")

        assertEquals("edit", clicked)
    }

    @Test
    fun adminCanRemoveCampsite() {
        show(UserRole.ADMIN)

        tap("Remove campsite")

        assertEquals("remove", clicked)
    }
}