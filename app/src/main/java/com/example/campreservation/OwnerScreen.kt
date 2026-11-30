package com.example.campreservation

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
//import androidx.compose.foundation.layout.height

/**
 * Everything a campsite owner sees:
 *  PROFILE      - sign-up / edit profile / delete profile (same profile data as entrants, role = OWNER)
 *  HOME         - welcome, "Register a campsite", and the owner's own campsites (US 02.03.01).
 *                 Tapping a campsite opens it for editing; its "Lotteries" button opens its lotteries,
 *                 and "View details & QR code" opens the campsite detail view.
 *  REGISTER     - the campsite form. It registers a new campsite (US 02.01.01, 02.01.02) or,
 *                 when [editing] is set, changes an existing one (US 02.01.03).
 *  LOTTERIES    - the lotteries of one campsite, with a manual "end registration and draw" button.
 *  LOTTERY_FORM - publishes a lottery (winners, waitlist capacity, extra campsites).
 *  RESERVATIONS - active, past and cancelled/rejected reservations for the owner's campsites,
 *                 grouped by campsite, with a "Reject reservation" button on active ones.
 *  From campsite details, the owner can view currently booked nights (US 02.06.01).
 *  Notify waitlist (US 02.10.01, 02.10.02), Inbox, and message a guest (US 02.12.01) are opened from
 *  the lotteries page, the home page and each reservation row.
 * The owner is "logged in" by device id, the same way entrants are.
 */

//git push
class OwnerScreen(
    private val ownerId: String,
    private val profiles: ProfileRepository,
    private val campsites: CampsiteRepository,
    private val reservations: ReservationRepository = ReservationRepository(),
    private val images: ImageRepository = ImageRepository(),
    private val ratingSystem: RatingSystem = RatingSystem(),
    private val lotteryRepo: LotteryRepository = LotteryRepository(),
    private val notificationStore: NotificationStore = NotificationLog(),
    private val messageStore: MessageStore = MessageLog()
) : Screen() {

    private enum class Page { PROFILE, HOME, REGISTER, LOTTERIES, LOTTERY_FORM, RESERVATIONS }

    override val role = UserRole.OWNER

    // sends an inbox notification to the entrant when their reservation is rejected
    private val notifier = NotificationService(notificationStore, profiles::findProfile)

    // US 02.12.01: owner messages a guest (the guest is also notified)
    private val messageService = MessageService(messageStore, notifier)

    // Owner inbox (notifications + messages), opened from the home page
    private val inboxView by lazy {
        InboxView(ownerId, notificationStore, messageStore, notifier, role = UserRole.OWNER)
            .also { it.onBack = { showInbox = false } }
    }
    private var showInbox by mutableStateOf(false)

    // US 02.10.01 / 02.10.02: the "Notify waitlist" screen, set when the owner opens it for a lottery
    private var notifyView by mutableStateOf<OwnerNotificationsView?>(null)

    private var page by mutableStateOf(Page.PROFILE)
    private var profile = Profile(deviceId = ownerId, role = UserRole.OWNER.name)
    private var profileExists by mutableStateOf(false)
    private var loading by mutableStateOf(true)
    private var message by mutableStateOf<String?>(null)
    private var confirmingDelete by mutableStateOf(false)
    private var confirmingDeleteCampsite by mutableStateOf<Campsite?>(null)   // campsite waiting for delete confirmation

    private var pickedPhoto by mutableStateOf<Uri?>(null)

    // profile form
    private var name by mutableStateOf("")
    private var email by mutableStateOf("")
    private var phone by mutableStateOf("")
    private var notificationsOn by mutableStateOf(true)

    // campsite form
    private var campName by mutableStateOf("")
    private var location by mutableStateOf("")
    private var descr by mutableStateOf("")
    private var occupancy by mutableStateOf("")
    private var price by mutableStateOf("")
    private var rules by mutableStateOf("")
    private var cancellation by mutableStateOf("")
    private var tags by mutableStateOf("")

    private var myCampsites by mutableStateOf<List<Campsite>>(emptyList())
    private var pinLat by mutableStateOf<Double?>(null)         // map pin on the register form
    private var pinLng by mutableStateOf<Double?>(null)
    private var selected by mutableStateOf<Campsite?>(null)     // campsite opened from "My campsites"
    private var bookingsFor by mutableStateOf<Campsite?>(null)

    // the campsite being edited, or null when the form is registering a new one
    private var editing by mutableStateOf<Campsite?>(null)

    private var averages by mutableStateOf<Map<String, Double>>(emptyMap())   // campsiteId -> average

    // reservations for this owner's campsites
    private var ownerReservations by mutableStateOf<List<Reservation>>(emptyList())
    private var confirmingReject by mutableStateOf<Reservation?>(null)        // reservation waiting for reject confirmation

    // lotteries of one campsite (LotteryRepository uses suspend functions, so they run in this scope)
    private val scope = CoroutineScope(Dispatchers.Main)
    private var lotteryCampsite by mutableStateOf<Campsite?>(null)
    private var lotteries by mutableStateOf<List<Lottery>>(emptyList())
    private var winners by mutableStateOf<Map<String, List<String>>>(emptyMap())   // lotteryId -> winning entrant ids
    private var confirmingDraw by mutableStateOf<Lottery?>(null)
    private var winnerInfo by mutableStateOf<Map<String, Profile>>(emptyMap())          // entrantId -> profile (winners and entrants)
    private var entrants by mutableStateOf<Map<String, List<WaitlistEntry>>>(emptyMap())   // lotteryId -> who joined (shown on request)

    // lottery form
    private var lotteryStart by mutableStateOf("")
    private var lotteryEnd by mutableStateOf("")
    private var lotteryWinners by mutableStateOf("1")
    private var lotteryCapacity by mutableStateOf("")                       // blank = no limit
    private var lotteryExtraCampsites by mutableStateOf<Set<String>>(emptySet())

    override fun refresh() {
        load()
    }

    // ---------- loading ----------

    private fun showProfile() {
        name = profile.name
        email = profile.email
        phone = profile.phoneNumber
        notificationsOn = profile.notificationsEnabled
    }

    private fun load() {
        loading = true
        profiles.findProfile(ownerId) { result ->
            result
                .onSuccess { found ->
                    if (found != null) {
                        profile = found
                        profileExists = true
                        page = Page.HOME
                        loadCampsites()
                        drawDueLotteries()
                    } else {
                        profile = Profile(deviceId = ownerId, role = UserRole.OWNER.name)
                        profileExists = false
                        page = Page.PROFILE
                    }
                    showProfile()
                }
                .onFailure { message = "Could not load profile: ${it.message}" }
            loading = false
        }
    }

    private fun loadCampsites() {
        campsites.getByOwner(ownerId) { result ->
            result
                .onSuccess {
                    myCampsites = it
                    loadAverages(it)
                }
                .onFailure { message = "Could not load your campsites: ${it.message}" }
        }
    }

    private fun loadAverages(list: List<Campsite>) {
        list.forEach { camp ->
            ratingSystem.load(camp.campsiteId) { result ->
                result.onSuccess { ratings ->
                    RatingSystem.average(ratings)?.let { averages = averages + (camp.campsiteId to it) }
                }
            }
        }
    }

    // ---------- profile ----------

    private fun validateProfile(): String? {
        if (name.isBlank()) return "Name can not be left empty"
        if (email.isBlank()) return "Email can not be left empty"
        if (!email.trim().matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) return "Enter a valid email address"
        return null
    }

    private fun saveProfile() {
        val problem = validateProfile()
        if (problem != null) {
            message = problem
            return
        }
        runCatching { profile.updateInfo(name.trim(), email.trim(), phone.trim()) }
            .onSuccess {
                profile.notificationPreference(notificationsOn)
                if (profile.role != UserRole.ADMIN.name) profile.role = UserRole.OWNER.name   // this is what makes the app open the owner screens next time
                profiles.updateProfile(profile) { result ->
                    result
                        .onSuccess {
                            profileExists = true
                            message = null
                            page = Page.HOME
                            loadCampsites()
                        }
                        .onFailure { message = "Could not save profile: ${it.message}" }
                }
            }
            .onFailure { message = it.message }
    }

    private fun deleteProfile() {
        confirmingDelete = false
        // Take the owner's listings down too, so entrants can't find campsites nobody manages
        campsites.getByOwner(ownerId) { result ->
            result.onSuccess { list -> list.forEach { campsites.delete(it.campsiteId) {} } }
        }
        profiles.removeProfile(profile) { result ->
            result
                .onSuccess { onChangeRole() }   // back to the role choice screen
                .onFailure { message = "Could not delete profile: ${it.message}" }
        }
    }

    // ---------- campsites ----------

    /** Empties the form and leaves edit mode, so the next form opens as a new registration. */
    private fun clearCampsiteForm() {
        editing = null
        pickedPhoto = null
        pinLat = null
        pinLng = null
        campName = ""; location = ""; descr = ""; occupancy = ""
        price = ""; rules = ""; cancellation = ""; tags = ""
    }

    /** Fills the form with [camp] and opens it in edit mode (US 02.01.03). */
    private fun startEditing(camp: Campsite) {
        clearCampsiteForm()
        editing = camp
        campName = camp.campName
        location = camp.location
        descr = camp.descr
        occupancy = camp.maxOccupancy.toString()
        price = camp.pricePerNight.toString()
        rules = camp.rules
        cancellation = camp.cancellationPolicy
        tags = camp.tags.joinToString(", ")
        pinLat = camp.latitude
        pinLng = camp.longitude
        message = null
        page = Page.REGISTER
    }

    /** Registers a new campsite, or saves changes to the one being edited. */
    private fun saveCampsite(context: Context) {
        // The form gives text, so check the numbers before building a Campsite
        val maxGuests = occupancy.trim().toIntOrNull() ?: run {
            message = "Max occupancy must be a whole number"; return
        }
        val nightly = price.trim().toDoubleOrNull() ?: run {
            message = "Price must be a number like 65 or 65.50"; return
        }
        val tagList = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val existing = editing
        val photo = pickedPhoto   // remember the chosen photo before the form is cleared

        // Editing copies the original, so the id, image and any fields this form doesn't show are kept
        val campsite = existing?.copy(
            campName = campName.trim(),
            descr = descr.trim(),
            location = location.trim(),
            maxOccupancy = maxGuests,
            pricePerNight = nightly,
            rules = rules.trim(),
            cancellationPolicy = cancellation.trim(),
            tags = tagList,
            latitude = pinLat,
            longitude = pinLng
        ) ?: Campsite(
            ownerId = ownerId,
            campName = campName.trim(),
            descr = descr.trim(),
            location = location.trim(),
            maxOccupancy = maxGuests,
            pricePerNight = nightly,
            rules = rules.trim(),
            cancellationPolicy = cancellation.trim(),
            tags = tagList,
            latitude = pinLat,
            longitude = pinLng
        )

        // save() runs campsite.validationError() first (blank name, blank location, ...)
        campsites.save(campsite) { result ->
            result
                .onSuccess {
                    val verb = if (existing != null) "Saved" else "Registered"
                    message = if (photo != null) "$verb \"${campsite.campName}\". Uploading photo..."
                    else "$verb \"${campsite.campName}\""
                    // the photo is uploaded after the save because the campsite's id has to exist first
                    if (photo != null) uploadCampsitePhoto(context, campsite.campsiteId, photo)
                    clearCampsiteForm()
                    loadCampsites()
                    page = Page.HOME
                }
                .onFailure { message = it.message }
        }
    }

    /** Deletes one of the owner's campsites, then returns to the home list. */
    private fun deleteCampsite(camp: Campsite) {
        campsites.delete(camp.campsiteId) { result ->
            result
                .onSuccess {
                    message = "Deleted \"${camp.campName}\""
                    clearCampsiteForm()
                    loadCampsites()
                    page = Page.HOME
                }
                .onFailure { message = "Could not delete campsite: ${it.message}" }
        }
    }

    private fun uploadCampsitePhoto(context: Context, campsiteId: String, uri: Uri) {
        images.upload(context, uri, ImageType.CAMPSITE, campsiteId, ownerId) { result ->
            result
                .onSuccess { image -> campsites.setImageUrl(campsiteId, image.url) { loadCampsites() } }
                .onFailure { message = "Campsite saved, but the photo failed: ${it.message}" }
        }
    }

    // ---------- reservations ----------

    private fun day(time: Long): String =
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(time))

    /** Only reservations for this owner's campsites (the query and the filter both check ownerId). */
    private fun loadReservations() {
        reservations.getByOwner(ownerId) { result ->
            result
                .onSuccess { list ->
                    ownerReservations = list.filter { it.isForCampsiteOwner(ownerId) }
                    loadWinnerProfiles(ownerReservations.map { it.deviceId }.distinct())   // so we can show guest names
                }
                .onFailure { message = "Could not load reservations: ${it.message}" }
        }
    }

    /** Rejects an active reservation: it is marked REJECTED, the dates are freed, and the guest is notified. */
    private fun rejectReservation(r: Reservation) {
        reservations.reject(r.reservationId, ownerId) { result ->
            result
                .onSuccess {
                    message = "Reservation rejected"
                    notifier.send(
                        r.deviceId, "Reservation rejected",
                        "The owner of ${r.campName} rejected your reservation for ${day(r.startDate)} to ${day(r.endDate)}.",
                        "RESERVATION"
                    )
                    loadReservations()
                }
                .onFailure { message = "Could not reject: ${it.message}" }
        }
    }

    // ---------- lotteries ----------

    private fun openLotteries(camp: Campsite) {
        lotteryCampsite = camp
        lotteries = emptyList()
        message = null
        page = Page.LOTTERIES
        loadLotteries()
    }

    /** Lists this campsite's lotteries, including shared ones hosted by another campsite. */
    private fun loadLotteries() {
        val camp = lotteryCampsite ?: return
        scope.launch {
            try {
                val list = lotteryRepo.listings(camp.campsiteId)
                lotteries = list
                for (l in list.filter { it.drawn }) {
                    // winners are stored under the HOST campsite, which may not be the one opened
                    val ids = lotteryRepo.winners(l.hostCampsiteId, l.lotteryId)
                    winners = winners + (l.lotteryId to ids)
                    loadWinnerProfiles(ids)
                }
            } catch (e: Exception) {
                message = "Could not load lotteries: ${e.message}"
            }
        }
    }

    /** Validates through Lottery.create, then publishes. The repository checks that you own the campsites. */
    private fun createLottery() {
        val camp = lotteryCampsite ?: return
        val winnerCount = lotteryWinners.trim().toIntOrNull() ?: run {
            message = "Winners must be a whole number"; return
        }
        val capacityText = lotteryCapacity.trim()
        val capacity: Int? = if (capacityText.isEmpty()) null
        else capacityText.toIntOrNull() ?: run {
            message = "Waitlist capacity must be a whole number, or blank for no limit"; return
        }
        val lottery = try {
            Lottery.create(
                id = lotteryRepo.newId(camp.campsiteId),
                start = lotteryStart.trim(),
                end = lotteryEnd.trim(),
                winners = winnerCount,
                waitlistCapacity = capacity,
                campsiteIds = lotteryExtraCampsites.toList()   // publish() adds this (host) campsite itself
            )
        } catch (e: IllegalArgumentException) {
            message = e.message
            return
        }
        scope.launch {
            try {
                lotteryRepo.publish(camp.campsiteId, ownerId, lottery)
                message = "Lottery published"
                lotteryStart = ""; lotteryEnd = ""; lotteryWinners = "1"
                lotteryCapacity = ""; lotteryExtraCampsites = emptySet()
                page = Page.LOTTERIES
                loadLotteries()
            } catch (e: Exception) {
                message = e.message
            }
        }
    }

    /**
     * Ends registration now and picks the winners. Always uses the lottery's HOST campsite, because only the
     * host owner can draw. Safe to retry: a draw that already happened only redelivers results.
     */
    private fun endAndDraw(l: Lottery) {
        scope.launch {
            try {
                lotteryRepo.closeRegistration(l.hostCampsiteId, l.lotteryId, ownerId)
                val won = lotteryRepo.draw(l.hostCampsiteId, l.lotteryId, ownerId)
                winners = winners + (l.lotteryId to won)
                loadWinnerProfiles(won)
                message = if (won.isEmpty()) "Drawn, but nobody had entered" else "Drawn: ${won.size} winner(s) selected"
                loadLotteries()
            } catch (e: Exception) {
                message = e.message
            }
        }
    }

    /** Draws lotteries whose registration has closed (US 02.05.01) and retries unfinished result delivery. */
    private fun drawDueLotteries() {
        scope.launch {
            try {
                val done = lotteryRepo.drawDueLotteries(ownerId)
                if (done.isNotEmpty()) message = "${done.size} lottery(ies) drawn automatically"
            } catch (e: Exception) {
                message = "Could not run due draws: ${e.message}"
            }
        }
    }

    /** Looks up each person's profile so the owner sees a name and email instead of an id. */
    private fun loadWinnerProfiles(ids: List<String>) {
        ids.filter { it !in winnerInfo }.forEach { id ->
            profiles.findProfile(id) { result ->
                result.onSuccess { p -> if (p != null) winnerInfo = winnerInfo + (id to p) }
            }
        }
    }

    /** Loads everyone who joined one lottery's waitlist (only participating owners may read it). */
    private fun loadEntrants(l: Lottery) {
        scope.launch {
            try {
                val list = lotteryRepo.waitlistEntries(l.hostCampsiteId, l.lotteryId, ownerId)
                entrants = entrants + (l.lotteryId to list)
                loadWinnerProfiles(list.map { it.entrantId })
            } catch (e: Exception) {
                message = "Could not load entrants: ${e.message}"
            }
        }
    }

    /**
     * US 02.10.01 / 02.10.02: opens the "Notify waitlist" screen for one lottery.
     * The entrant list is loaded first; the screen reads it fresh each time it needs it.
     */
    private fun openNotify(l: Lottery) {
        loadEntrants(l)
        notifyView = OwnerNotificationsView(
            ownerId,
            { entrants[l.lotteryId].orEmpty().map { it.entrantId } },
            notifier,
            notificationStore
        ).also { it.onBack = { notifyView = null } }
    }

    // ---------- UI ----------

    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { load() }
        val bookings = bookingsFor
        if (bookings != null) {
            BookedDatesView(bookings, reservations, onBack = { bookingsFor = null })
            return
        }

        // US 02.10.01 / 02.10.02: notify waitlist screen
        val notify = notifyView
        if (notify != null) {
            notify.Content()
            return
        }

        // Owner inbox: notifications and messages (US 02.12.01)
        if (showInbox) {
            inboxView.Content()
            return
        }

        val open = selected
        if (open != null) {
            CampView(
                campsite = open, role = UserRole.OWNER,
                lotteryActive = false, isOnWaitlist = false,
                onJoinWaitlist = {}, onLeaveWaitlist = {},
                onEditCampsite = { selected = null; startEditing(open) },
                onManageLottery = { selected = null; openLotteries(open) },
                onRemoveCampsite = { selected = null; confirmingDeleteCampsite = open },
                onBack = { selected = null },
                onViewCalendar = { bookingsFor = open }
            )
            return
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                loading -> CircularProgressIndicator()
                page == Page.PROFILE -> ProfileSection()
                page == Page.HOME -> HomeSection()
                page == Page.LOTTERIES -> LotteriesSection()
                page == Page.LOTTERY_FORM -> LotteryFormSection()
                page == Page.RESERVATIONS -> ReservationsSection()
                else -> RegisterSection()
            }

            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }

        if (confirmingDelete) {
            AlertDialog(
                onDismissRequest = { confirmingDelete = false },
                title = { Text("Delete your profile?") },
                text = { Text("This permanently deletes your profile and all of your campsite listings. This can't be undone.") },
                confirmButton = { TextButton(onClick = { deleteProfile() }) { Text("Delete") } },
                dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") } }
            )
        }

        // confirm before deleting a campsite
        confirmingDeleteCampsite?.let { camp ->
            AlertDialog(
                onDismissRequest = { confirmingDeleteCampsite = null },
                title = { Text("Delete this campsite?") },
                text = { Text("\"${camp.campName}\" will be permanently removed. This can't be undone.") },
                confirmButton = { TextButton(onClick = { confirmingDeleteCampsite = null; deleteCampsite(camp) }) { Text("Delete") } },
                dismissButton = { TextButton(onClick = { confirmingDeleteCampsite = null }) { Text("Cancel") } }
            )
        }

        // confirm before ending a lottery and drawing
        confirmingDraw?.let { l ->
            AlertDialog(
                onDismissRequest = { confirmingDraw = null },
                title = { Text("End this lottery?") },
                text = { Text("Registration closes now and ${l.winnerCount} winner(s) are picked at random. Entrants are sent their results. This can't be undone.") },
                confirmButton = { TextButton(onClick = { confirmingDraw = null; endAndDraw(l) }) { Text("Draw") } },
                dismissButton = { TextButton(onClick = { confirmingDraw = null }) { Text("Cancel") } }
            )
        }

        // confirm before rejecting a reservation
        confirmingReject?.let { r ->
            AlertDialog(
                onDismissRequest = { confirmingReject = null },
                title = { Text("Reject this reservation?") },
                text = { Text("${day(r.startDate)} to ${day(r.endDate)} at \"${r.campName}\" will be cancelled and the dates freed up. The guest will be notified.") },
                confirmButton = { TextButton(onClick = { confirmingReject = null; rejectReservation(r) }) { Text("Reject") } },
                dismissButton = { TextButton(onClick = { confirmingReject = null }) { Text("Keep") } }
            )
        }
    }

    @Composable
    private fun HomeSection() {
        Text("Welcome, ${profile.name}", style = MaterialTheme.typography.headlineMedium)
        Button(
            onClick = { message = null; clearCampsiteForm(); page = Page.REGISTER },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Register a campsite") }
        OutlinedButton(
            onClick = { message = null; loadReservations(); page = Page.RESERVATIONS },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Reservations") }
        OutlinedButton(
            onClick = { message = null; showInbox = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Inbox") }
        OutlinedButton(
            onClick = { message = null; showProfile(); page = Page.PROFILE },
            modifier = Modifier.fillMaxWidth()
        ) { Text("My profile") }

        Text("My campsites", style = MaterialTheme.typography.titleLarge)
        if (myCampsites.isEmpty()) {
            Text("You haven't registered any campsites yet")
        } else {
            Text("Tap a campsite to edit it", style = MaterialTheme.typography.bodySmall)
        }
        myCampsites.forEach { camp ->
            Card(
                onClick = { startEditing(camp) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(camp.campName, style = MaterialTheme.typography.titleMedium)
                    Text(camp.location)
                    Text("Up to ${camp.maxOccupancy} guests - $${camp.pricePerNight} per night")
                    Text(averages[camp.campsiteId]?.let { "Rating: %.1f / 5".format(it) } ?: "No ratings yet")
                    OutlinedButton(onClick = { openLotteries(camp) }) { Text("Lotteries") }
                    OutlinedButton(onClick = { selected = camp }) { Text("View details & QR code") }
                    OutlinedButton(onClick = { confirmingDeleteCampsite = camp }) { Text("Delete campsite") }
                }
            }
        }
    }

    @Composable
    private fun ProfileSection() {
        Text(
            if (profileExists) "My Profile" else "Set up your owner profile",
            style = MaterialTheme.typography.headlineMedium
        )
        Text("Device ID: $ownerId", style = MaterialTheme.typography.bodySmall)
        Field("Name", name) { name = it }
        Field("Email", email) { email = it }
        Field("Phone number (optional)", phone) { phone = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Receive notifications", modifier = Modifier.weight(1f))
            Switch(checked = notificationsOn, onCheckedChange = { notificationsOn = it })
        }
        Button(onClick = { saveProfile() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }

        if (profileExists) {
            OutlinedButton(
                onClick = { message = null; showProfile(); page = Page.HOME },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Cancel") }
            OutlinedButton(
                onClick = { confirmingDelete = true },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Delete profile") }
        } else {
            OutlinedButton(
                onClick = { onChangeRole() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Change role") }
        }
    }

    @Composable
    private fun RegisterSection() {
        Text(
            if (editing != null) "Edit campsite" else "Register a campsite",
            style = MaterialTheme.typography.headlineMedium
        )
        Field("Campsite name", campName) { campName = it }
        Field("Location (town or area)", location) { location = it }
        /*
        Text(
            if (pinLat == null) "Optional: tap the map to place your campsite"
            else "Pin placed. Tap again to move it.",
            style = MaterialTheme.typography.bodySmall
        )
        MapView().Content(
            location = Location(location, pinLat, pinLng),
            modifier = Modifier.fillMaxWidth().height(240.dp),
            onPick = { spot ->
                pinLat = spot.latitude
                pinLng = spot.longitude
            }
        )
         */
        Field("Description / amenities", descr, singleLine = false) { descr = it }
        Field("Max occupancy", occupancy, KeyboardType.Number) { occupancy = it }
        Field("Price per night ($)", price, KeyboardType.Decimal) { price = it }
        Field("Rules", rules, singleLine = false) { rules = it }
        Field("Cancellation policy", cancellation, singleLine = false) { cancellation = it }
        Field("Tags (comma separated)", tags) { tags = it }

        val context = LocalContext.current
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) pickedPhoto = uri
        }
        // Show the newly picked photo, or the campsite's current one while editing
        val shownPhoto = pickedPhoto?.toString() ?: editing?.imageUrl
        Row(verticalAlignment = Alignment.CenterVertically) {
            shownPhoto?.let { ShowImage(it, Modifier.size(72.dp)) }
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.padding(start = 12.dp)
            ) { Text(if (shownPhoto == null) "Add photo (optional)" else "Change photo") }
        }

        Button(onClick = { saveCampsite(context) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (editing != null) "Save changes" else "Publish")
        }
        OutlinedButton(
            onClick = { message = null; clearCampsiteForm(); page = Page.HOME },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Cancel") }
        editing?.let { camp ->
            OutlinedButton(
                onClick = { confirmingDeleteCampsite = camp },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Delete campsite") }
        }
    }

    @Composable
    private fun LotteriesSection() {
        val camp = lotteryCampsite
        Text("Lotteries: ${camp?.campName ?: ""}", style = MaterialTheme.typography.headlineMedium)
        Button(
            onClick = { message = null; page = Page.LOTTERY_FORM },
            modifier = Modifier.fillMaxWidth()
        ) { Text("New lottery") }
        if (lotteries.isEmpty()) Text("No lotteries for this campsite yet")
        lotteries.forEach { l ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${l.bookingStart} to ${l.bookingEnd}", style = MaterialTheme.typography.titleMedium)
                    Text("${l.winnerCount} winner(s) - waitlist " + (l.waitlistCapacity?.let { "limit $it" } ?: "no limit"))
                    if (l.campsiteIds.size > 1) {
                        val names = l.campsiteIds.map { id ->
                            myCampsites.firstOrNull { it.campsiteId == id }?.campName ?: "another owner's campsite"
                        }
                        Text("Campsites: ${names.joinToString(", ")}")
                    }
                    if (l.drawn) {
                        Text("Drawn")
                        val won = winners[l.lotteryId].orEmpty()
                        if (won.isEmpty()) {
                            Text("No winners")
                        } else {
                            Text("Winners:", style = MaterialTheme.typography.titleSmall)
                            won.forEach { id ->
                                val p = winnerInfo[id]
                                Text(if (p != null) "${p.name.ifBlank { "(no name)" }} - ${p.email}" else id)
                            }
                        }
                    } else if (l.hostCampsiteId == camp?.campsiteId) {
                        OutlinedButton(onClick = { confirmingDraw = l }) { Text("End registration and draw") }
                    } else {
                        Text("Shared lottery: the host campsite's owner runs the draw")
                    }

                    // who has joined this lottery
                    val joined = entrants[l.lotteryId]
                    if (joined == null) {
                        OutlinedButton(onClick = { loadEntrants(l) }) { Text("Show entrants") }
                    } else {
                        Text("Entrants (${joined.size}):", style = MaterialTheme.typography.titleSmall)
                        if (joined.isEmpty()) Text("Nobody has joined yet")
                        joined.forEach { e ->
                            val p = winnerInfo[e.entrantId]
                            Text(
                                if (p != null) "${p.name.ifBlank { e.name.ifBlank { "(no name)" } }} - ${p.email}"
                                else e.name.ifBlank { e.entrantId }
                            )
                        }
                        Row {
                            TextButton(onClick = { loadEntrants(l) }) { Text("Refresh") }
                            TextButton(onClick = { entrants = entrants - l.lotteryId }) { Text("Hide") }
                        }
                    }

                    // US 02.10.01 / 02.10.02: send a notification to this lottery's waitlist and see what was sent
                    OutlinedButton(onClick = { openNotify(l) }) { Text("Notify waitlist") }
                }
            }
        }
        OutlinedButton(
            onClick = { message = null; page = Page.HOME },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Back") }
    }

    @Composable
    private fun LotteryFormSection() {
        Text("New lottery", style = MaterialTheme.typography.headlineMedium)
        Field("Booking start (YYYY-MM-DD)", lotteryStart) { lotteryStart = it }
        Field("Booking end (YYYY-MM-DD)", lotteryEnd) { lotteryEnd = it }
        Field("Number of winners", lotteryWinners, KeyboardType.Number) { lotteryWinners = it }
        Field("Waitlist capacity (blank = no limit)", lotteryCapacity, KeyboardType.Number) { lotteryCapacity = it }

        // Other campsites of this owner that the same lottery can cover
        val others = myCampsites.filter { it.campsiteId != lotteryCampsite?.campsiteId }
        if (others.isNotEmpty()) {
            Text("Also include these campsites (optional)", style = MaterialTheme.typography.titleSmall)
            others.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = c.campsiteId in lotteryExtraCampsites,
                        onCheckedChange = { on ->
                            lotteryExtraCampsites =
                                if (on) lotteryExtraCampsites + c.campsiteId else lotteryExtraCampsites - c.campsiteId
                        }
                    )
                    Text(c.campName)
                }
            }
        }

        Button(onClick = { createLottery() }, modifier = Modifier.fillMaxWidth()) { Text("Publish lottery") }
        OutlinedButton(
            onClick = { message = null; page = Page.LOTTERIES },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Cancel") }
    }

    /** Active, past and cancelled/rejected reservations, one card per campsite the owner owns. */
    @Composable
    private fun ReservationsSection() {
        val now = System.currentTimeMillis()
        Text("Reservations", style = MaterialTheme.typography.headlineMedium)
        OutlinedButton(
            onClick = { message = null; page = Page.HOME },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Back") }

        if (ownerReservations.isEmpty()) Text("No reservations for your campsites yet")

        // one card per campsite
        ownerReservations.groupBy { it.campsiteId }.forEach { (campId, list) ->
            val campName = myCampsites.firstOrNull { it.campsiteId == campId }?.campName
                ?: list.first().campName.ifBlank { campId }
            val active = list.filter { it.isActive() && it.endDate >= now }.sortedBy { it.startDate }
            val past = list.filter { it.isActive() && it.endDate < now }
            val cancelled = list.filter { !it.isActive() }   // cancelled by guest or rejected by owner

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(campName, style = MaterialTheme.typography.titleLarge)

                    Text("Active (${active.size})", style = MaterialTheme.typography.titleMedium)
                    if (active.isEmpty()) Text("None")
                    active.forEach { OwnerReservationRow(it, canReject = it.canReject(now)) }

                    Text("Past (${past.size})", style = MaterialTheme.typography.titleMedium)
                    if (past.isEmpty()) Text("None")
                    past.forEach { OwnerReservationRow(it, canReject = false) }

                    Text("Cancelled / rejected (${cancelled.size})", style = MaterialTheme.typography.titleMedium)
                    if (cancelled.isEmpty()) Text("None")
                    cancelled.forEach { OwnerReservationRow(it, canReject = false) }
                }
            }
        }
    }

    @Composable
    private fun OwnerReservationRow(r: Reservation, canReject: Boolean) {
        val guest = winnerInfo[r.deviceId]
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Text(guest?.name?.ifBlank { null } ?: "Guest", style = MaterialTheme.typography.titleSmall)
            if (guest != null && guest.email.isNotBlank()) Text(guest.email, style = MaterialTheme.typography.bodySmall)
            Text("${day(r.startDate)} to ${day(r.endDate)} - ${r.guests} guest(s)")
            Text("Total: $${"%.2f".format(r.totalPrice)} - ${r.statusLabel()}", style = MaterialTheme.typography.bodySmall)

            // US 02.12.01: message the guest who reserved this campsite (not for cancelled/rejected bookings)
            if (r.isActive()) {
                var text by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Message guest") },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    messageService.send(ownerId, r.deviceId, text, UserRole.OWNER.name) { res ->
                        message = res.fold({ text = ""; "Message sent" }, { it.message })
                    }
                }) { Text("Send message") }
            }

            if (canReject) OutlinedButton(onClick = { confirmingReject = r }) { Text("Reject reservation") }
        }
    }

    @Composable
    private fun Field(
        label: String,
        value: String,
        keyboardType: KeyboardType = KeyboardType.Text,
        singleLine: Boolean = true,
        onChange: (String) -> Unit
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth()
        )
    }
}