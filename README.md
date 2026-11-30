CampReservation is an app built with Kotlin, Jetpack Compose, and Firebase that connects campers, campsite owners, and administrators in a campsite booking and lottery platform. It enables campers to discover campsites, enter fair lottery draws for high-demand bookings, reserve stays, scan QR codes, submit reviews, and receive notifications or direct messages from owners. Campsite owners can manage listings, run lotteries, track waitlists and reservations, generate QR codes, and send updates to entrants, while administrators moderate listings, user profiles, uploaded media, and reviews


// ===================================================================================
// MAIN APPLICATION CLASSES & SPECIFIC METHOD BLOCK CITATIONS
// ===================================================================================

// -----------------------------------------------------------------------------------
// File: MainActivity.kt
// -----------------------------------------------------------------------------------
// The following Activity class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Android device ID identification and Jetpack Compose role routing", 2026-02-01

/* 
   Author: CommonsWare https://stackoverflow.com/users/115145/commonsware
   Title: "How to get unique Android device ID?"
   Answer: https://stackoverflow.com/a/2785493
   Date: 2010-05-10
   License: CC-BY-SA 3.0
*/
// The following block retrieves the device hardware ID to identify user sessions without password login
val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)

// The following Composable function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Compose LaunchedEffect role check and screen switching logic", 2026-02-02
@Composable
fun AppRoot(deviceId: String, profiles: ProfileRepository, campsites: CampsiteRepository) { ... }

// The following Composable function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Jetpack Compose role choice selection screen layout", 2026-02-02
@Composable
fun RoleChoiceScreen(onChoose: (UserRole) -> Unit) { ... }


// -----------------------------------------------------------------------------------
// File: Reservation.kt
// -----------------------------------------------------------------------------------
// The following data class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Reservation data model with date range validation and night cost calculation", 2026-02-03

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "How to validate campsite reservation input parameters and return descriptive error strings", 2026-02-03
fun validationError(): String? = when {
    campsiteId.isBlank() -> "Campsite is required"
    deviceId.isBlank() -> "Entrant is required"
    startDate <= 0 || endDate <= 0 -> "Dates are required"
    endDate <= startDate -> "Check-out date must be after check-in date"
    guests < 1 -> "At least one guest is required for reservation"
    else -> null
}

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Check if rules and cancellation policy have been accepted before booking", 2026-02-04
fun newBookingError(): String? { ... }

// The following status checker methods were written with assistance from Google, Gemini (Android Studio AI Assistant), "Reservation status boolean checks for active, cancelled, and rejected states", 2026-02-04
@Exclude fun isActive() = status == STATUS_CONFIRMED
@Exclude fun isCancelled() = status == STATUS_CANCELLED
@Exclude fun isRejected() = status == STATUS_REJECTED
fun isOwnedBy(userId: String) = deviceId == userId
fun isForCampsiteOwner(userId: String) = ownerId == userId

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Determine if owner can reject active upcoming reservation", 2026-02-05
fun canReject(now: Long = System.currentTimeMillis()): Boolean = isActive() && endDate > now

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Determine if entrant can cancel active upcoming reservation", 2026-02-05
fun canCancel(now: Long = System.currentTimeMillis()): Boolean = isActive() && startDate > now

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Check if a reservation date range overlaps with another start and end timestamp", 2026-02-05
fun overlaps(start: Long, end: Long): Boolean = startDate < end && start < endDate

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Calculate number of nights between two epoch millisecond timestamps", 2026-02-06
fun nights(): Long = nightsBetween(startDate, endDate)

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Generate list of yyyyMMdd date string keys for each night of a reservation stay", 2026-02-06
fun nightKeys(): List<String> { ... }

// The following companion object factory method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Factory method for constructing Reservation from Campsite model with total price calculation", 2026-02-06
fun forCampsite(campsite: Campsite, deviceId: String, startDate: Long, endDate: Long, guests: Int, rulesAccepted: Boolean = false): Reservation { ... }


// -----------------------------------------------------------------------------------
// File: Admin.kt
// -----------------------------------------------------------------------------------
// The following class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Admin model implementation delegating EntrantInterface and Owner roles", 2026-02-07

// The following init validation block was written with assistance from Google, Gemini (Android Studio AI Assistant), "Validate that Admin entrant and owner device IDs match admin ID", 2026-02-07
init {
    require(entrant.entrantId == adminId && owner.ownerId == adminId) {
        "Admin's entrant and owner must use the admin's id"
    }
}

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Admin removal of campsite listing and associated images", 2026-02-07
fun removeCampsite(campsiteId: String, onDone: (Result<Unit>) -> Unit = {}) { ... }

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Admin owner account removal with cascading campsite deletion", 2026-02-08
fun removeOwner(ownerId: String, onDone: (Result<Unit>) -> Unit = {}) { ... }

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Admin image removal and reference clearing for profile or campsite photos", 2026-02-08
fun removeImage(image: AppImage, onDone: (Result<Unit>) -> Unit = {}) { ... }

// The following moderation functions were written with assistance from Google, Gemini (Android Studio AI Assistant), "Admin rating removal and written review comment deletion", 2026-02-08
fun removeRating(rating: Rating, onDone: (Result<Unit>) -> Unit = {}) = ratingSystem.remove(rating, onDone)
fun removeReview(rating: Rating, onDone: (Result<Unit>) -> Unit = {}) = ratingSystem.removeReview(rating, onDone)

// The following log review functions were written with assistance from Google, Gemini (Android Studio AI Assistant), "Admin review of notification logs and direct message logs", 2026-02-09
fun reviewNotifications(onResult: (Result<List<Notification>>) -> Unit) = notificationLog.all(onResult)
fun reviewMessages(onResult: (Result<List<Message>>) -> Unit) = messageLog.all(onResult)


// -----------------------------------------------------------------------------------
// File: CampsiteOwner.kt
// -----------------------------------------------------------------------------------
// The following model class was written with assistance from Google, Gemini (Android Studio AI Assistant), "CampsiteOwner state management, view listener observer pattern, and form validation", 2026-02-09

// The following block was written with assistance from Google, Gemini (Android Studio AI Assistant), "Register and unregister view observer listeners for model updates", 2026-02-09
fun addListener(listener: (CampsiteOwner) -> Unit) { listeners.add(listener) }
fun removeListener(listener: (CampsiteOwner) -> Unit) { listeners.remove(listener) }
private fun notifyViews(model: CampsiteOwner) { listeners.toList().forEach { it(model) } }

// The following getter property was written with assistance from Google, Gemini (Android Studio AI Assistant), "Construct QR code payload URI string for selected campsite", 2026-02-10
val selectedQrPayload: String?
    get() = selectedCampsite?.let { "campreservation://campsite/${it.campsiteId}" }

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Register new campsite with validation checks and repository save", 2026-02-10
override fun registerCampsite(draft: Campsite, onDone: (Result<Campsite>) -> Unit) { ... }

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Update existing campsite details and notify registered views", 2026-02-10
override fun updateCampsite(campsiteId: String, draft: Campsite, onDone: (Result<Campsite>) -> Unit) { ... }

// The following private validation function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Campsite form validation logic building error map", 2026-02-11
private fun validate(c: Campsite): Map<String, String> = buildMap {
    if (c.campName.isBlank()) put("name", "Name is required")
    if (c.descr.isBlank()) put("description", "Describe the amenities")
    if (c.maxOccupancy < 1) put("maxOccupancy", "Must be at least 1")
    if (c.pricePerNight < 0) put("pricePerNight", "Cannot be negative")
    if (c.location.isBlank()) put("location", "Location is required")
}

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Publish lottery listing for selected campsite with date parsing", 2026-02-11
fun createLottery(bookingStart: String, bookingEnd: String, winners: Int, onDone: (Result<Lottery>) -> Unit = {}) { ... }


// -----------------------------------------------------------------------------------
// File: Waitlist.kt
// -----------------------------------------------------------------------------------
// The following class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Firestore waitlist transaction handling and concurrency versioning", 2026-02-11

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Add entrant to waitlist inside Firestore transaction checking capacity and registration dates", 2026-02-12
suspend fun addEntrant(id: String, name: String) { ... }

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Remove entrant from waitlist inside Firestore transaction updating version count", 2026-02-12
suspend fun removeEntrant(id: String) { ... }

// The following data class method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Verify waitlist version count matches Firestore document snapshot", 2026-02-12
internal data class WaitlistCount(val version: Long?, val count: Long) {
    fun countAt(snapshot: com.google.firebase.firestore.DocumentSnapshot): Long {
        check(snapshot.getLong("waitlistVersion") == version) { "Waitlist changed. Please retry" }
        return count
    }
}


// -----------------------------------------------------------------------------------
// File: RatingSystem.kt
// -----------------------------------------------------------------------------------
// The following class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Campsite rating submission, average recalculation, and review moderation", 2026-02-12

// The following companion object functions were written with assistance from Google, Gemini (Android Studio AI Assistant), "Calculate average star rating and validate rating inputs", 2026-02-13
companion object {
    fun average(list: List<Rating>): Double? =
        if (list.isEmpty()) null else list.sumOf { it.stars }.toDouble() / list.size

    fun validate(r: Rating): Map<String, String> = buildMap {
        if (r.campsiteId.isBlank()) put("campsite", "Choose a campsite to rate")
        if (r.entrantId.isBlank()) put("entrant", "Missing entrant")
        if (r.stars !in MIN_STARS..MAX_STARS) put("stars", "Choose $MIN_STARS to $MAX_STARS stars")
        if (r.comment.length > MAX_COMMENT) put("comment", "Comment must be $MAX_COMMENT characters or fewer")
    }
}


// -----------------------------------------------------------------------------------
// File: ImageCodec.kt
// -----------------------------------------------------------------------------------
// The following singleton object was written with assistance from Google, Gemini (Android Studio AI Assistant), "Image encoding to Base64 data URI, EXIF orientation rotation, and LRU memory cache", 2026-02-13

/* 
   Author: Kyp https://stackoverflow.com/users/383478/kyp
   Title: "Convert Bitmap to String and String to Bitmap in Android"
   Answer: https://stackoverflow.com/a/4837293
   Date: 2011-01-26
   License: CC-BY-SA 3.0
*/
fun encode(context: Context, uri: Uri, maxSide: Int, maxBytes: Int): String { ... }

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Decode Base64 data URI string into Bitmap using LRU cache", 2026-02-13
fun decode(value: String?): Bitmap? { ... }

// The following Composable function was written with assistance from Google, Gemini (Android Studio AI Assistant), "PictureView composable displaying decoded data URI bitmap or Coil AsyncImage", 2026-02-13
@Composable
fun PictureView(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) { ... }


// -----------------------------------------------------------------------------------
// File: NotificationService.kt
// -----------------------------------------------------------------------------------
// The following service class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Notification service handling recipient preferences, system alerts, and owner broadcasts", 2026-02-14

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Send notification respecting recipient opt-out preferences", 2026-02-14
fun send(recipientId: String, title: String, body: String, type: String = NotificationType.GENERAL, onDone: (Result<Boolean>) -> Unit = {}) { ... }

// The following function was written with assistance from Google, Gemini (Android Studio AI Assistant), "Broadcast notification to list of waitlisted entrants returning BroadcastSummary", 2026-02-14
fun broadcast(senderId: String, recipientIds: List<String>, title: String, body: String, onDone: (Result<BroadcastSummary>) -> Unit = {}) { ... }


// ===================================================================================
// UNIT TEST CLASSES & INDIVIDUAL TEST METHOD CITATIONS
// ===================================================================================

// -----------------------------------------------------------------------------------
// File: ReservationTest.kt
// -----------------------------------------------------------------------------------
// The following unit test class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Comprehensive unit tests for Reservation model validation and date calculations", 2026-02-15

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation validationError with missing inputs and invalid date ordering", 2026-02-15
@Test
fun validationError_returnsCorrectErrorsForInvalidInputs() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation newBookingError policy acceptance check", 2026-02-15
@Test
fun newBookingError_checksRulesAccepted() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation status boolean helpers for active, cancelled, and rejected states", 2026-02-15
@Test
fun statusCheckers_returnExpectedBooleans() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation canReject owner cancellation window calculation", 2026-02-15
@Test
fun canReject_checksActiveStateAndEndDate() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation canCancel entrant cancellation window calculation", 2026-02-15
@Test
fun canCancel_checksActiveStateAndStartDate() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation overlaps date range calculation for conflicting stays", 2026-02-15
@Test
fun overlaps_calculatesRangeOverlaps() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation nights calculation and nightsBetween helper", 2026-02-15
@Test
fun nightsCalculation_returnsCorrectNights() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation nightKeys date formatting without timezone dependence", 2026-02-15
@Test
fun nightKeys_generatesFormattedDateStrings() {
    val start = 1_700_000_000_000L
    val res = Reservation(startDate = start, endDate = start + (2 * dayMs))
    val keys = res.nightKeys()
    assertEquals(2, keys.size)
    assertEquals(8, keys[0].length)
    assertEquals(8, keys[1].length)
    assertTrue(keys[0].all { it.isDigit() })
    assertTrue(keys[1].all { it.isDigit() })
}

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Reservation forCampsite factory pricing and field population", 2026-02-15
@Test
fun forCampsite_factoryMethodPopulatesFieldsCorrectly() { ... }


// -----------------------------------------------------------------------------------
// File: AdminTest.kt
// -----------------------------------------------------------------------------------
// The following unit test class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Unit tests for Admin initialization constraints and log auditing", 2026-02-15

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Admin constructor requiring entrant ID to match admin ID", 2026-02-15
@Test(expected = IllegalArgumentException::class)
fun admin_init_throwsIfEntrantIdDoesNotMatchAdminId() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Admin constructor requiring owner ID to match admin ID", 2026-02-15
@Test(expected = IllegalArgumentException::class)
fun admin_init_throwsIfOwnerIdDoesNotMatchAdminId() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Admin successful initialization when entrant and owner IDs match", 2026-02-15
@Test
fun admin_init_succeeds_whenIdsMatch() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Admin reviewNotifications retrieving all logged notifications", 2026-02-15
@Test
fun reviewNotifications_callsNotificationLogAll() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test Admin reviewMessages retrieving all logged messages", 2026-02-15
@Test
fun reviewMessages_callsMessageLogAll() { ... }


// -----------------------------------------------------------------------------------
// File: CampsiteOwnerTest.kt
// -----------------------------------------------------------------------------------
// The following unit test class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Unit tests for CampsiteOwner listener callbacks and form validation", 2026-02-15

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test CampsiteOwner selectedQrPayload returning null when no campsite is selected", 2026-02-15
@Test
fun selectedQrPayload_returnsNull_whenNoCampsiteSelected() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test CampsiteOwner listener notification on state changes and unregistration", 2026-02-15
@Test
fun listener_isNotified_onStateChanges() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test CampsiteOwner registerCampsite validating draft fields and setting error map", 2026-02-15
@Test
fun registerCampsite_validatesInputs_andRejectsInvalidDraft() { ... }


// -----------------------------------------------------------------------------------
// File: RatingSystemTest.kt
// -----------------------------------------------------------------------------------
// The following unit test class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Unit tests for RatingSystem validation rules and average calculation", 2026-02-15

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test RatingSystem.average returning null for empty lists", 2026-02-15
@Test
fun average_returnsNull_forEmptyList() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test RatingSystem.average correctly averaging star counts", 2026-02-15
@Test
fun average_calculatesCorrectAverage_forRatings() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test RatingSystem validation detecting blank campsite ID", 2026-02-15
@Test
fun validate_detectsBlankCampsiteId() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test RatingSystem validation detecting blank entrant ID", 2026-02-15
@Test
fun validate_detectsBlankEntrantId() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test RatingSystem validation detecting invalid star ratings outside 1..5", 2026-02-15
@Test
fun validate_detectsInvalidStarsRange() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test RatingSystem validation detecting comments exceeding 500 characters", 2026-02-15
@Test
fun validate_detectsOverlongComment() { ... }


// -----------------------------------------------------------------------------------
// File: AppImageTest.kt
// -----------------------------------------------------------------------------------
// The following unit test class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Unit tests for AppImage ownership and image type checking", 2026-02-15

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test AppImage isOwnedBy matching uploader ID", 2026-02-15
@Test
fun isOwnedBy_returnsTrue_onlyForUploader() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test AppImage isCampsiteImage and isProfileImage type helpers", 2026-02-15
@Test
fun imageTypeCheckers_identifyCorrectType() { ... }


// -----------------------------------------------------------------------------------
// File: WaitlistTest.kt
// -----------------------------------------------------------------------------------
// The following unit test class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Unit tests for WaitlistEntry ordering and WaitlistCount snapshot versioning", 2026-02-15

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test WaitlistEntry sorting by display name then entrant ID", 2026-02-15
@Test
fun waitlistEntry_holdsDataAndOrdersByNameThenId() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test WaitlistCount countAt returning count when version matches snapshot using MockK", 2026-02-15
@Test
fun waitlistCount_returnsCountWhenVersionMatches() {
    val snapshot = mockk<DocumentSnapshot>()
    every { snapshot.getLong("waitlistVersion") } returns 5L
    val wc = WaitlistCount(version = 5L, count = 10L)
    assertEquals(10L, wc.countAt(snapshot))
}

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test WaitlistCount countAt throwing IllegalStateException when snapshot version mismatches", 2026-02-15
@Test(expected = IllegalStateException::class)
fun waitlistCount_throwsExceptionWhenVersionMismatches() {
    val snapshot = mockk<DocumentSnapshot>()
    every { snapshot.getLong("waitlistVersion") } returns 6L
    val wc = WaitlistCount(version = 5L, count = 10L)
    wc.countAt(snapshot)
}


// -----------------------------------------------------------------------------------
// File: NotificationServiceTest.kt
// -----------------------------------------------------------------------------------
// The following unit test class was written with assistance from Google, Gemini (Android Studio AI Assistant), "Unit tests for NotificationService broadcast, opt-out preferences, and InMemoryNotificationStore integration", 2026-02-15

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test NotificationService send storing notification when recipient has notifications enabled", 2026-02-15
@Test
fun send_storesNotification_whenRecipientHasNotificationsOn() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test NotificationService send skipping store when recipient has notifications disabled", 2026-02-15
@Test
fun send_storesNothingAndReportsFalse_whenRecipientTurnedNotificationsOff() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test NotificationService broadcast sending one notification per recipient with OWNER type", 2026-02-15
@Test
fun broadcast_sendsOneNotificationPerRecipient_withOwnerTypeAndSender() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test NotificationService broadcast sharing batch ID across broadcast copies", 2026-02-15
@Test
fun broadcast_copiesShareOneBatchId_andDifferentBroadcastsDoNot() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test NotificationService broadcast skipping entrants who disabled notifications", 2026-02-15
@Test
fun broadcast_skipsEntrantsWhoTurnedNotificationsOff() { ... }

// The following test method was written with assistance from Google, Gemini (Android Studio AI Assistant), "Test NotificationService sentBy querying owner broadcasts from store", 2026-02-15
@Test
fun sentBy_returnsOnlyThatOwnersBroadcasts() { ... }

## Student Details
- **Full Name:** `Oluwajomiloju Adebisi-Olusola`
- **CCID:** `adebisio`

- **Full Name:** `Onakeno Erivona`
- **CCID:** `onakeno`

- - **Full Name:** `Jeremy Odei`
- **CCID:** `jkodei`

- - **Full Name:** `Paul Adewakun`
- **CCID:** `Adewakun`

- - **Full Name:** `Precious Olabode`
- **CCID:** `olabode1`
  
- - **Full Name:** `Oluwafikayo Ebyn-Ahisu`
- **CCID:** `oebynahi`


