package com.example.campreservation

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.google.firebase.firestore.ListenerRegistration
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import androidx.compose.material3.RadioButton
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.text.style.TextDecoration
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 
All Entrant user stories (US 01.01.01 = 01.14.01)
**/

class EntrantView(
    private val entrant: Entrant,
    private val profiles: ProfileRepository,
    private val campsites: CampsiteRepository,
    private val images: ImageRepository = ImageRepository(),
    private val reservationRepo: ReservationRepository = ReservationRepository(),
    private val lotteryRepo: LotteryRepository = LotteryRepository(),
    private val ratingSystem: RatingSystem = RatingSystem(),
    notificationStore: NotificationStore = NotificationLog(),
    messageStore: MessageStore = MessageLog()
) : Screen() {

    private enum class Page { PROFILE, HOME, RESERVATIONS, INBOX, POLICY }

    override val role = UserRole.ENTRANT

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val notifier = NotificationService(notificationStore, profiles::findProfile)
    private val messageService = MessageService(messageStore, notifier)
    private val inboxView = InboxView(entrant.entrantId, notificationStore, messageStore, notifier)

    private var page by mutableStateOf(Page.PROFILE)
    private var profileExists by mutableStateOf(false)
    private var loading by mutableStateOf(true)
    private var message by mutableStateOf<String?>(null)
    private var confirmingDelete by mutableStateOf(false)

    private var name by mutableStateOf("")
    private var email by mutableStateOf("")
    private var phone by mutableStateOf("")
    private var notificationsOn by mutableStateOf(true)
    private var photo by mutableStateOf<String?>(null)   // the profile picture (a stored data URI)

    // Search: every campsite is loaded once, then filtered on the device as the entrant types
    private var query by mutableStateOf("")
    private var locationFilter by mutableStateOf("")
    private var guests by mutableStateOf("")
    private var dateFrom by mutableStateOf("")
    private var dateTo by mutableStateOf("")
    private var datesApplied by mutableStateOf(false)
    private var appliedStart by mutableLongStateOf(0L)
    private var appliedEnd by mutableLongStateOf(0L)
    private var busyIds by mutableStateOf<Set<String>>(emptySet())
    private var codeText by mutableStateOf("")
    private var allCampsites by mutableStateOf<List<Campsite>>(emptyList())
    private var loadingCampsites by mutableStateOf(false)


    private var selected by mutableStateOf<Campsite?>(null)
    private var lotteries by mutableStateOf<List<Lottery>>(emptyList())
    private var onWaitlist by mutableStateOf(false)
    private var outcome by mutableStateOf<LotteryOutcome?>(null)
    private var stayOptions by mutableStateOf<List<LotteryAvailability>>(emptyList())
    private var campNames by mutableStateOf<Map<String, String>>(emptyMap())
    private var confirmed by mutableStateOf<Reservation?>(null)
    private var ratings by mutableStateOf<List<Rating>>(emptyList())
    private var campReservations by mutableStateOf<List<Reservation>>(emptyList())
    private var outcomeListener: ListenerRegistration? = null


    private var reservationList by mutableStateOf<List<Reservation>>(emptyList())
    override fun refresh() {
        load()
    }


    // -------- profile ------------
    private fun showProfile() {
        val p = entrant.profile
        name = p.name
        email = p.email
        phone = p.phoneNumber
        notificationsOn = p.notificationsEnabled
        photo = p.profileImageUrl
    }

    private fun load() {
        loading = true
        profiles.findProfile(entrant.entrantId) { result ->
            result
                .onSuccess { found ->
                    if (found != null) {
                        entrant.profile = found
                        profileExists = true
                        page = Page.HOME
                        loadCampsites()
                    } else {
                        entrant.profile = Profile(deviceId = entrant.entrantId)
                        profileExists = false
                        page = Page.PROFILE
                    }
                    showProfile()
                }
                .onFailure { message = "Could not load profile: ${it.message}" }
            loading = false
        }
    }


    /** Shrinks and stores the chosen picture, then saves its link in the profile. */
    private fun uploadPhoto(context: Context, uri: Uri) {
        message = "Uploading photo..."
        images.upload(context, uri, ImageType.PROFILE, entrant.entrantId, entrant.entrantId) { result ->
            result
                .onSuccess { image ->
                    entrant.uploadProfileImage(image, profiles) { saved ->
                        saved
                            .onSuccess { photo = image.url; message = "Photo updated" }
                            .onFailure { message = "Could not save photo: ${it.message}" }
                    }
                }
                .onFailure { message = "Could not upload photo: ${it.message}" }
        }
    }


    private fun removePhoto() {
        images.deleteFor(ImageType.PROFILE, entrant.entrantId) { deleted ->
            deleted
                .onSuccess { 
                    entrant.profile.removeImage()
                    profiles.setProfileImageUrl(entrant.entrantId, null) { saved ->
                        saved
                            .onSuccess { photo = null; message = "Photo removed" }
                            .onFailure { message = "Could not remove photo: ${it.message}" }
                    }
                }
                .onFailure { message = "Could not remove photo: ${it.message}" }
        }
    }

    
    private fun validate(): String? {
        if (name.isBlank()) return "Name can not be left empty"
        if (email.isBlank()) return "Email can not be left empty"
        if (!email.trim().matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) return "Enter a valid email address"
        return null
    }
    

    private fun save() {
        validate()?.let {message = it; return }
        runCatching { entrant.profile.updateInfo(name.trim(), email.trim(), phone.trim()) }
            .onSuccess {
                entrant.profile.notificationPreference(notificationsOn)
                // an admin using the entrant screens keeps the ADMIN role
                if (entrant.profile.role != UserRole.ADMIN.name) entrant.profile.role = UserRole.ENTRANT.name
                entrant.saveProfile(profiles) { result ->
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
        profiles.removeProfile(entrant.profile) { result ->
            result
                .onSuccess {
                    closeCampsite()
                    entrant.profile = Profile(deviceId = entrant.entrantId)
                    showProfile()
                    profileExists = false
                    allCampsites = emptyList()
                    reservationList = emptyList()
                    query = ""
                    locationFilter = ""
                    guests = ""
                    selected = null
                    message = "Profile deleted"
                    page = Page.PROFILE
                    onChangeRole()   // back to the role choice screen
                }
                .onFailure { message = "Could not delete profile: ${it.message}" }
        }
    }

    /** Loads every campsite (a blank search matches everything). Called when the home page opens and on Refresh. */
    private fun loadCampsites() {
        loadingCampsites = true
        entrant.searchCampsites("", campsites) { result ->
            result
                .onSuccess { found -> allCampsites = found.sortedBy { it.campName.lowercase() } }
                .onFailure { message = "Could not load campsites: ${it.message}" }
            loadingCampsites = false
        }
    }

    private fun applyDates() {
        val start = parseDay(dateFrom)
        val end = parseDay(dateTo)
        if (start == null || end == null || end <= start) {
            message = " Enter dates as YYYY-MM-DD, with check - out after check-in"
            return
        }
        if (start < entrant.startOfToday()) { message = "Check-in can't be in the past"; return }
        reservationRepo.getAll { result ->
            result
                .onSuccess { all ->
                    busyIds = all.filter {it.isActive() && it.overlaps(start, end)}.map {it.campsiteId}.toSet()
                    appliedStart = start
                    appliedEnd = end
                    datesApplied = true
                    message = null
                }
                .onFailure { message = "Could not check dates: ${it.message}" }
        }
    }

    private fun clearDates() {
        dateFrom = ""
        dateTo = ""
        datesApplied = false
        busyIds = emptySet()
        appliedStart = 0L
        appliedEnd = 0L
    }

    private fun openByCode(text: String = codeText) {
    val id = entrant.scanQRCode(text.trim())
    if (id == null) { message = "That is not a campsite QR code"; return }
    entrant.viewCampsite(id, campsites) { result ->
        result
            .onSuccess { camp ->
                if (camp == null) message = "No campsite matches that code"
                else { codeText = ""; message = null; openCampsite(camp) }
            }
            .onFailure { message = "Could not open campsite: ${it.message}" }
       }
    }

    // ------- QR scanner --------

    private fun scanQr(context: Context) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { openByCode(it.rawValue ?: "") }
            .addOnFailureListener { message = "Scan failed: ${it.message}"}
    }


    // -------------Lottery, waitlist, ratings ------------------

    private fun openCampsite(camp: Campsite) {
        closeCampsite()
        selected = camp
        message = null
        ratingSystem.load(camp.campsiteId) { result ->
            result.onSuccess { if(selected?.campsiteId == camp.campsiteId) ratings = it}
        }
        reservationRepo.getByCampsite(camp.campsiteId) { result ->
            result.onSuccess { if(selected?.campsiteId == camp.campsiteId) campReservations = it}
        }
        scope.launch {
            try{
                val loaded = lotteryRepo.listings(camp.campsiteId)
                if(selected?.campsiteId != camp.campsiteId) return@launch

                lotteries = loaded
                val active = lotteries.firstOrNull {it.acceptsEntries(System.currentTimeMillis())}
                val joined =
                    active != null && lotteryRepo.waitlist(active.hostCampsiteId, active.lotteryId).contains(entrant.entrantId)
                if(selected?.campsiteId != camp.campsiteId) return@launch


                onWaitlist = joined
                lotteries.lastOrNull()?.let { latest ->
                    outcomeListener = entrant.listenToOutcome(latest.hostCampsiteId, latest.lotteryId, lotteryRepo) { r ->
                        r.onSuccess {
                            outcome = it
                            if (it == LotteryOutcome.WON) loadStayOptions(latest)
                        }

                    }
                }
            } catch (e: Exception) {
                if(selected?.campsiteId == camp.campsiteId){
                    message = "Could not load the lottery: ${e.message}"
                }
            }
        }
    }

    private fun closeCampsite(){
        outcomeListener?.remove()
        outcomeListener = null
        selected = null
        lotteries = emptyList()
        onWaitlist = false
        outcome = null
        ratings = emptyList()
        campReservations = emptyList()
        stayOptions = emptyList()
        campNames = emptyMap()
        confirmed = null
    }

    private fun join(camp: Campsite, lottery:Lottery?)  {
        if (lottery == null) return
        scope.launch {
            try{
                entrant.joinWaitlist(lottery.hostCampsiteId, lottery.lotteryId, lotteryRepo)
                onWaitlist = true
                message = "You joined the waitlist"
                notifier.send(entrant.entrantId, "WaitList joined", "You entered the lottery for ${camp.campName}.", "WAITLIST")
            } catch(e: Exception) {
                message = "Could not join the waitlist: ${e.message}"
            }
        }
    }

    private fun leave(camp: Campsite, lottery:Lottery?)  {
        if (lottery == null) return
        scope.launch {
            try{
                entrant.leaveWaitlist(lottery.hostCampsiteId, lottery.lotteryId, lotteryRepo)
                onWaitlist = false
                message = "You left the waitlist"
                notifier.send(entrant.entrantId, "You left Waitlist", "You have left the lottery for ${camp.campName}.", "WAITLIST")
            } catch(e: Exception) {
                message = "Could not leave the waitlist: ${e.message}"
            }
        }
    }

    // US 01.04.03: winner gives up their spot
    private fun decline(camp: Campsite, lottery: Lottery?) {
        if (lottery == null) return
        scope.launch {
            try{
                entrant.declineWin(lottery.hostCampsiteId, lottery.lotteryId, lotteryRepo)
                onWaitlist = false
                outcome = null
                stayOptions = emptyList()
                message = "You declined your spot"
                notifier.send(entrant.entrantId, "Lottery win declined", "You declined your spot at ${camp.campName}.", "LOTTERY")
            } catch (e:Exception) {
                message = "Could not decline: ${e.message}"
            }
        }
    }

    private fun rate(camp: Campsite, stars: Int, comment: String) {
        entrant.rateCampsite(camp.campsiteId, stars, comment, ratingSystem) { result ->
            result
                .onSuccess{
                    message = "Thanks for rating"
                    ratingSystem.load(camp.campsiteId) { r ->
                        r.onSuccess { list ->
                            ratings = list
                            ratingSystem.saveAverage(camp.campsiteId, list) {loadCampsites() }
                        }
                    }
                }
                .onFailure { message = it.message}
        }
    }


    //------- reservations ---------


    private fun parseDay(text: String): Long? = runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false}.parse(text.trim())!!.time
    }.getOrNull()

    private fun iso(date: Date): String =  SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)


    private fun day(time: Long): String =
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(time))

    private fun nextDay(time: Long): Long=
        Calendar.getInstance().apply{ timeInMillis = time; add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis

    /**
    private fun availableNights(window: Lottery): List<String> {
        val start = parseDay(window.bookingStart) ?: return emptyList ()
        val end = parseDay(window.bookingEnd) ?: return emptyList()
        val taken = campReservations.filter {it.isActive() }.flatMap { it.nightKeys() }.toSet()
        val keyFormat = SimpleDateFormat("yyyyMMdd", Locale.US)
        val free = mutableListOf<String>()
        val d = Calendar. getInstance().apply { timeInMillis = start }
        val last = Calendar. getInstance().apply { timeInMillis = end }
        while (!d.after(last)) {
            if (keyFormat.format(d.time) !in taken) free.add(iso(d.time))
            d.add(Calendar.DAY_OF_MONTH, 1)

        }
        return free
    }
    **/

    private fun isoRange(first: String, last: String): List<String> {
        val start = parseDay(first) ?: return emptyList()
        val end = parseDay(last) ?: return emptyList()
        val days = mutableListOf<String>()
        val d = Calendar.getInstance().apply { timeInMillis = start }
        val stop = Calendar.getInstance().apply { timeInMillis = end }
        while (!d.after(stop)) {
            days.add(iso(d.time))
            d.add(Calendar.DAY_OF_MONTH, 1)
        }
        return days
    }

    private fun dayAfter(isoDay: String): String = iso(Date(nextDay(parseDay(isoDay) ?: 0L)))

    private fun book(camp: Campsite, from: String, to: String, guestText: String, rulesAccepted: Boolean) {
        val start = parseDay(from)
        val end = parseDay(to)
        val count = guestText.trim(). toIntOrNull()
        if (start == null || end == null) { message = " Enter dates as YYYY-MM-DD"; return}
        if (count == null) { message = "Enter proper guest number"; return}

        val window = lotteries.lastOrNull()
        if (window != null) {
            if (outcome != LotteryOutcome.WON) {message = "Only lottery winners can reserve this campsite"; return }
            val windowStart = parseDay(window.bookingStart)
            val windowEnd = parseDay(window.bookingEnd)
            if (windowStart != null && windowEnd != null && (start < windowStart || end > nextDay(windowEnd))) {
                message = " Choose dates between ${window.bookingStart} and ${window.bookingEnd}"
                return
            }
        }

        entrant.makeReservation(camp, start, end, count, reservationRepo, rulesAccepted) { result ->
            result
                .onSuccess { reservation ->
                    confirmed = reservation
                    message = null
                    val summary = "${reservation.campName}, ${day(reservation.startDate)} to ${day(reservation.endDate)}, " +
                        "${reservation.guests} guest(s), total $${"%.2f".format(reservation.totalPrice)}."
                    notifier.send(entrant.entrantId, "Reservation confirmed", summary, "RESERVATION")
                    notifier.send(camp.ownerId, "New reservation", "A guest booked $summary", "RESERVATION")
                    reservationRepo.getByCampsite(camp.campsiteId) { list -> list.onSuccess { campReservations = it } }
                }
                .onFailure { message = it.message }
        }
    }

    private fun loadReservations(){
        entrant.getMyReservations(reservationRepo){ result ->
            result
                .onSuccess { reservationList = it}
                .onFailure { message = "Could not load reservations: ${it.message}"}
        }
    }

    private fun cancel(r: Reservation){
        entrant.cancelReservation(r, reservationRepo) {result ->
            result
                .onSuccess {
                    message = "Reservation cancelled"
                    notifier.send(entrant.entrantId, "Cancellation confirmed", " You cancelled your reservation at ${r.campName}, ${day(r.startDate)} to ${day(r.endDate)}.", "RESERVATION")
                    notifier.send(r.ownerId, "Reservation cancelled", " A guest cancelled ${day(r.startDate)} to ${day(r.endDate)}.", "RESERVATION")
                    loadReservations()
                }
                .onFailure { message = "Could not cancel: ${it.message}" }
        }
    }

    // US 01.14.01 - Message owner about reservation
    private fun sendMessage(r: Reservation, text: String, onSent: () -> Unit) {
        if (text.isBlank()) { message = "Write a message first"; return }
        if (r.ownerId.isBlank()) { message = "This reservation has no owner to message"; return }
        val body = "Re: ${r.campName}, ${day(r.startDate)} to ${day(r.endDate)}\n${text.trim()}"
        messageService.send(entrant.entrantId, r.ownerId, body, UserRole.ENTRANT.name) { result ->
            result
                .onSuccess { onSent() }
                .onFailure { message = it.message }
        }
    }

    private fun loadStayOptions(window: Lottery) {
        scope.launch {
            try {
                stayOptions = entrant.winnerOptions(window.hostCampsiteId, window.lotteryId, lotteryRepo)
                stayOptions.forEach { opt ->
                    campsites.getById(opt.campsiteId) { r ->
                        r.getOrNull()?.let { campNames = campNames + (opt.campsiteId to it.campName) }
                    }
                }
            } catch (e: Exception) { message = "Could not load dates: ${e.message}" }
        }
    }

    private fun bookLottery(window: Lottery, campsiteId: String, from: String, to: String, guestText: String) {
        val count = guestText.trim().toIntOrNull()
        if (count == null) { message = "Enter proper guest number"; return }
        scope.launch {
            try {
                val draft = entrant.chooseStay(window.hostCampsiteId, window.lotteryId, campsiteId,
                    from.trim(), to.trim(), count, lotteryRepo)
                reservationRepo.saveIfAvailable(draft) { result ->
                    result
                        .onSuccess {
                            confirmed = draft
                            message = null
                            val summary = "${draft.campName}, ${day(draft.startDate)} to ${day(draft.endDate)}, " +
                                "${draft.guests} guest(s), total $${"%.2f".format(draft.totalPrice)}."
                            notifier.send(entrant.entrantId, "Reservation confirmed", summary, "RESERVATION")
                            notifier.send(draft.ownerId, "New reservation", "A guest booked $summary", "RESERVATION")
                            loadStayOptions(window)
                        }
                        .onFailure { message = it.message }
                }
            } catch (e: Exception) { message = e.message }
        }
    }

    private fun saveReservationsCsv(context: Context, uri: Uri) {
        val csv = ReservationCsv.build(reservationList)
        message = try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            "Saved ${reservationList.size} reservation(s) to CSV"
        } catch (e: Exception) {
            "Could not save CSV: ${e.message}"
        }
    }

    @Composable
    private fun LotteryStayPicker(window: Lottery, opened: Campsite) {
        var chosen by remember(stayOptions) { mutableStateOf(opened.campsiteId) }
        var from by remember { mutableStateOf("") }
        var to by remember { mutableStateOf("") }
        var guestText by remember { mutableStateOf("1") }
        var pickFirst by remember { mutableStateOf<String?>(null) }
        var pickLast by remember { mutableStateOf<String?>(null) }

        Text("Choose a campsite", style = MaterialTheme.typography.titleMedium)
        stayOptions.forEach { opt ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = chosen == opt.campsiteId,
                    onClick = { chosen = opt.campsiteId; pickFirst = null; pickLast = null; from = ""; to = "" }
                )
                Text(campNames[opt.campsiteId] ?: opt.campsiteId)
            }
        }

        val free = stayOptions.firstOrNull { it.campsiteId == chosen }?.nights.orEmpty().toSet()
        Text("Pick your dates (${window.bookingStart} to ${window.bookingEnd})", style = MaterialTheme.typography.titleSmall)
        AvailabilityCalendar(window, free, pickFirst, pickLast) { cell ->
            val first = pickFirst
            if (first == null || pickLast != null || cell < first) {
                pickFirst = cell; pickLast = null
                from = cell; to = dayAfter(cell)
            } else if (isoRange(first, cell).all { it in free }) {
                pickLast = cell
                to = dayAfter(cell)
            } else {
                message = "Some of those nights are already taken"
                pickFirst = cell; pickLast = null
                from = cell; to = dayAfter(cell)
            }
        }

        OutlinedTextField(value = from, onValueChange = { from = it }, singleLine = true,
            label = { Text("Check-in (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = to, onValueChange = { to = it }, singleLine = true,
            label = { Text("Check-out (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = guestText, onValueChange = { guestText = it }, singleLine = true,
            label = { Text("Guests") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth())
        Button(onClick = { bookLottery(window, chosen, from, to, guestText) },
            modifier = Modifier.fillMaxWidth()) { Text("Reserve") }
    }

    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { load() }
        DisposableEffect(Unit) {onDispose { outcomeListener?.remove()} }

        BackHandler(enabled = selected != null || (profileExists && page != Page.HOME)){
            if (selected != null) closeCampsite()
            else { message = null; showProfile(); page = Page.HOME}

        }




        // A tapped campsite opens its details (US 01.01.05)
        val open = selected
        if (open != null) {
            CampsiteDetail(open)
            return
        }


        when {
            loading -> Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {CircularProgressIndicator()}
            page == Page.HOME -> HomeList()
            page == Page.RESERVATIONS -> ReservationsPage()
            page == Page.INBOX -> InboxPage()
            page == Page.POLICY -> PolicyPage()
            else->  Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (loading) CircularProgressIndicator() else ProfileSection()

                message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }
        }

        if (confirmingDelete) {
            AlertDialog(
                onDismissRequest = { confirmingDelete = false },
                title = { Text("Delete your profile?") },
                text = { Text("This permanently deletes your profile and photo. This can't be undone.") },
                confirmButton = {
                    TextButton(onClick = { deleteProfile() }) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") }
                }
            )
        }
    }

    @Composable
    private fun CampsiteDetail(camp: Campsite) {
        val active = lotteries. firstOrNull { it.acceptsEntries(System.currentTimeMillis())}
        CampView(
                campsite = camp, role = UserRole.ENTRANT,
                lotteryActive = active != null, isOnWaitlist = onWaitlist,
                onJoinWaitlist = {join(camp, active)},
                onLeaveWaitlist = {leave(camp, active)},
                onEditCampsite = {}, onManageLottery = {}, onRemoveCampsite = {},
                onBack = { closeCampsite()}
        ){ DetailExtras(camp) }
    }


    @Composable
    private fun DetailExtras(camp: Campsite) {
        val window = lotteries.lastOrNull ()

        confirmed?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmed = null },
            title = { Text("Reservation confirmed") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(r.campName)
                    Text("${day(r.startDate)} to ${day(r.endDate)}")
                    Text("${r.guests} guest(s)")
                    Text("Total: $${"%.2f".format(r.totalPrice)}")
                    Text("Reservation ID: ${r.reservationId}", style = MaterialTheme.typography.bodySmall)
                    if (camp.cancellationPolicy.isNotBlank()) Text("Cancellation: ${camp.cancellationPolicy}")
                }
            },
            confirmButton = { TextButton(onClick = { confirmed = null }) { Text("OK") } }
        )
    }

    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        when (outcome) {
            LotteryOutcome.WON -> {
                Text("You won the lottery for this campsite!", style = MaterialTheme.typography.titleMedium)
                if (window != null) LotteryStayPicker(window, camp)
                OutlinedButton(onClick = { decline(camp, window) }) { Text("Decline my spot") }
            }
            LotteryOutcome.LOST -> Text("You were not selected in the lottery.", style = MaterialTheme.typography.titleMedium)
            LotteryOutcome.DECLINED -> Text("You declined your spot in this lottery.", style = MaterialTheme.typography.titleMedium)
            null -> {}
        }

        // ratings

        val average = RatingSystem.average(ratings)
        Text(
            if(average == null) " No ratings yet" else " Rating: %.1f / 5 (%d)".format(average, ratings.size),
            style = MaterialTheme.typography.titleMedium
        )
        ratings.filter { it.comment.isNotBlank() }.take(5). forEach { r->
            Text("${r.stars}/5 - ${r.comment}",style = MaterialTheme.typography.bodySmall)
        }

        var stars by remember { mutableStateOf("") }
        var comment by remember {mutableStateOf("")}


        OutlinedTextField(
            value = stars, onValueChange = { stars = it },
            label = { Text("Your rating (1-5)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = comment, onValueChange = { comment = it },
            label = { Text("Comment (optional)") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedButton(onClick = { rate(camp, stars.toIntOrNull() ?: 0, comment) }) {Text("Submit rating")}



        //booking
        var from by remember { mutableStateOf("") }
        var to by remember {mutableStateOf("")}
        var bookGuests by remember {mutableStateOf("1")}
        var agreed by remember { mutableStateOf(false) }   // US 02.11.01: ticked "I have read the rules"?

        Text("Book a stay", style = MaterialTheme.typography.titleMedium )
        if (window != null && outcome != LotteryOutcome.WON){
            Text(" Only lottery winners can reserve dates for campsite.")
        } else{
            OutlinedTextField(
                value = from, onValueChange = { from = it },
                label = { Text("Check-in (YYYY-MM-DD)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = to, onValueChange = { to = it },
                label = { Text("Check-out (YYYY-MM-DD)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = bookGuests, onValueChange = { bookGuests = it },
                label = { Text("Guests") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            // US 02.11.01: show the rules and policy, and make the entrant confirm before reserving
            Text("Campsite rules: ${camp.rules.ifBlank { "None listed" }}", style = MaterialTheme.typography.bodySmall)
            Text("Cancellation policy: ${camp.cancellationPolicy.ifBlank { "None listed" }}", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = agreed, onCheckedChange = { agreed = it })
                Text("I have read and agree to the campsite rules and cancellation policy", modifier = Modifier.weight(1f))
            }
            Button(
                onClick = { book(camp, from, to, bookGuests, agreed) },
                enabled = agreed,   // greyed out until the box is ticked
                modifier = Modifier.fillMaxWidth()
            ) { Text("Reserve") }
        }
    }

    @Composable
    private fun ProfileSection() {
        Text(
            if (profileExists) "My Profile" else "Set up your profile",
            style = MaterialTheme.typography.headlineMedium
        )
        Text("Device ID: ${entrant.entrantId}", style = MaterialTheme.typography.bodySmall)

        if (profileExists) {
            val context = LocalContext.current
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) uploadPhoto(context, uri)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShowImage(photo, Modifier.size(72.dp))
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.padding(start = 12.dp)
                ) { Text(if (photo == null) "Add photo" else "Change photo") }
                if (photo != null) {
                    TextButton(onClick = {removePhoto() }) { Text("Remove")}
                }
            }
        }


        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("Name") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = email, onValueChange = { email = it },
            label = { Text("Email") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = phone, onValueChange = { phone = it },
            label = { Text("Phone number (optional)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Receive notifications", modifier = Modifier.weight(1f))
            Switch(checked = notificationsOn, onCheckedChange = { notificationsOn = it })
        }
        Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }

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

    /** The home page: welcome, search bar, filters, then the campsites. A LazyColumn scrolls the whole page. */
    @Composable
    private fun HomeList() {
        val context = LocalContext.current
        // Campsite.matches() applies the three filters: search words, location, guest count and date
        val shown = allCampsites
        .filter { it.matches(query, guests.toIntOrNull(), locationFilter) }
        .filter { !datesApplied || (it.campsiteId !in busyIds && it.isOpenDuring(appliedStart, appliedEnd)) }

        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Welcome, ${entrant.profile.name}", style = MaterialTheme.typography.headlineMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { message = null; showProfile(); page = Page.PROFILE },
                            modifier = Modifier.weight(1f)
                        ) { Text("My Profile") }


                         OutlinedButton(
                            onClick = { message = null; loadReservations(); page = Page.RESERVATIONS },
                            modifier = Modifier.weight(1f)
                        ) { Text("Bookings") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                         OutlinedButton(
                            onClick = { message = null; page = Page.INBOX },
                            modifier = Modifier.weight(1f)
                        ) { Text("Inbox") }

                        OutlinedButton(
                            onClick = { message = null; page = Page.POLICY},
                            modifier = Modifier.weight(1f)
                        ) { Text("Policy") }
                    }



                    Text("Find a campsite", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        label = { Text("Search campsites") },
                        placeholder = { Text("Name or description, e.g. lake tennis") },
                        singleLine = true,
                        trailingIcon = {
                            if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("Clear") }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = locationFilter, onValueChange = { locationFilter = it },
                        label = { Text("Location (optional)") },
                        placeholder = { Text("Town or area, e.g. Banff") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = guests, onValueChange = { guests = it },
                        label = { Text("Guests (optional)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dateFrom, onValueChange = { dateFrom = it; datesApplied = false },
                            label = { Text("From (YYYY-MM-DD)") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                      )
                        OutlinedTextField(
                            value = dateTo, onValueChange = { dateTo = it; datesApplied = false },
                            label = { Text("To (YYYY-MM-DD)") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton( onClick = { applyDates() }) { Text("Filter by dates") }
                        if (datesApplied) TextButton(onClick = { clearDates() }) {Text("Clear dates") }
                    }

                    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

                    OutlinedButton( onClick = { scanQr(context) }, modifier = Modifier.fillMaxWidth()){
                        Text("Scan campsite QR code") 
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = codeText, onValueChange = { codeText = it },
                            label = { Text("Campsite QR code text") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { openByCode() }) { Text("Open") }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${shown.size} campsite(s) found", modifier = Modifier.weight(1f))
                        TextButton(onClick = { loadCampsites() }) { Text("Refresh") }
                    }
                }
            }

            if (loadingCampsites) {
                item { CircularProgressIndicator() }
            } else if (shown.isEmpty()) {
                item { Text("No campsites match your search") }
            }

            items(shown, key = { it.campsiteId }) { camp ->
                CampsiteCard(camp.toRow()) {openCampsite(camp)}
            }


        }
    }


    @Composable
    private fun ReservationsPage() {
        val now = System.currentTimeMillis()
        val upcoming = reservationList.filter { it.isActive() && it.endDate >= now }
        val past = reservationList.filter { !(it.isActive() && it.endDate >= now) }


        val context = LocalContext.current
        val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) saveReservationsCsv(context, uri)
        }


        Column(
            modifier = Modifier.fillMaxSize().imePadding().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = { message = null; page = Page.HOME }) {Text("Back") }
            Text("My Reservations", style = MaterialTheme.typography.headlineMedium)
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary)}

            OutlinedButton(
            onClick = { exporter.launch("reservations.csv") },
            enabled = reservationList.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Download as CSV") }


            Text("Active", style = MaterialTheme.typography.titleLarge)
            if(upcoming.isEmpty()) Text("No active reservations")
            upcoming.forEach { r -> ReservationCard(r, showCancel = r.canCancel(), canMessage = true) }


            Text("Past and cancelled", style = MaterialTheme.typography.titleLarge)
            if(past.isEmpty()) Text("Nothing here")
            past.forEach { r -> ReservationCard(r, showCancel = false, canMessage = false) }
        }
    }


    @Composable
    private fun ReservationCard(r: Reservation, showCancel: Boolean, canMessage: Boolean) {
        var text by remember { mutableStateOf("") }
        var sentNote by remember { mutableStateOf<String?>(null) }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(r.campName.ifBlank { r.campsiteId }, style = MaterialTheme.typography.titleMedium)
                Text("${day(r.startDate)} to ${day(r.endDate)} - ${r.guests} guest(s)")
                Text("Total: $${"%.2f".format(r.totalPrice)} - ${r.status}", style = MaterialTheme.typography.bodySmall)
                if (showCancel) OutlinedButton(onClick = { cancel(r) }) { Text("Cancel reservation") }
                if (canMessage) {
                    OutlinedTextField(
                        value = text, onValueChange = { text = it; sentNote = null },
                        label = { Text("Message the owner") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { sendMessage(r, text) { text = ""; sentNote = "Message sent to the owner" } }) {
                        Text("Send message")
                    }
                    sentNote?.let {
                        Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    @Composable
    private fun InboxPage() {

        Column(
            modifier = Modifier.fillMaxSize()){
            OutlinedButton(
                onClick = {page = Page.HOME },
                modifier = Modifier.padding(start = 16.dp, top = 8.dp)
            ){ Text("Back") }
            Box(modifier = Modifier.weight(1f)){ inboxView.Content() }
        }
    }

    @Composable
    private fun PolicyPage() {
        Column(
            modifier = Modifier.fillMaxSize(). padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ){
            OutlinedButton(onClick = { page = Page.HOME }) { Text("Back") }
            Text("App policy and guidelines", style = MaterialTheme.typography.headlineMedium)
            Text("All guests are identified by their respective devices.")
            Text("Some campsites use a lottery. Join the waitlist before registration closes. Winners can reserve dates inside the lottery's booking window, or decline their spot so that others are not blocked.")
            Text("You can cancel a reservation until its check-in date.")
            Text("Keep ratings and reviews honest and respectful. Offensive content may be removed by an administrator.")
            Text("Guests who have reserved a campsite can message the respective campsite owners")
            Text("Administrators may remove profiles, photos or listings that break app guidelines.")
        }
    }



    @Composable
    private fun AvailabilityCalendar(
        window: Lottery,
        free: Set<String>,
        pickFirst: String?,
        pickLast: String?,
        onPick: (String) -> Unit
    ) {
        val windowStart = parseDay(window.bookingStart) ?: return
        val windowEnd = parseDay(window.bookingEnd) ?: return
        val startIso = iso(Date(windowStart))
        val endIso = iso(Date(windowEnd))
        val today = iso(Date())

        val firstCal = Calendar.getInstance().apply { timeInMillis = windowStart }
        val lastCal = Calendar.getInstance().apply { timeInMillis = windowEnd }
        val lastOffset = (lastCal.get(Calendar.YEAR) - firstCal.get(Calendar.YEAR)) * 12 +
            (lastCal.get(Calendar.MONTH) - firstCal.get(Calendar.MONTH))
        var offset by remember { androidx.compose.runtime.mutableIntStateOf(0) }

        val month = Calendar.getInstance().apply {
            timeInMillis = windowStart
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, offset)
        }
        val year = month.get(Calendar.YEAR)
        val monthNumber = month.get(Calendar.MONTH) + 1
        val leadingBlanks = month.get(Calendar.DAY_OF_WEEK) - 1      // Sunday = 0
        val daysInMonth = month.getActualMaximum(Calendar.DAY_OF_MONTH)
        val rows = (leadingBlanks + daysInMonth + 6) / 7

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { offset -= 1 }, enabled = offset > 0) { Text("<") }
            Text(
                SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(month.time),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall
            )
            TextButton(onClick = { offset += 1 }, enabled = offset < lastOffset) { Text(">") }
        }
        Row {
            listOf("S", "M", "T", "W", "T", "F", "S").forEach { d ->
                Text(d, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
            }
        }
        for (r in 0 until rows) {
            Row {
                for (c in 0 until 7) {
                    val n = r * 7 + c - leadingBlanks + 1
                    if (n !in 1..daysInMonth) {
                        Box(modifier = Modifier.weight(1f).aspectRatio(1f))
                    } else {
                        val cell = String.format(Locale.US, "%04d-%02d-%02d", year, monthNumber, n)
                        val inWindow = cell in startIso..endIso
                        val isFree = cell in free && cell >= today
                        val picked = pickFirst != null && cell >= pickFirst && cell <= (pickLast ?: pickFirst)
                        val fill = when {
                            picked -> MaterialTheme.colorScheme.primary
                            isFree -> MaterialTheme.colorScheme.primaryContainer
                            inWindow -> MaterialTheme.colorScheme.surfaceVariant
                            else -> MaterialTheme.colorScheme.surface
                        }
                        val textColor = when {
                            picked -> MaterialTheme.colorScheme.onPrimary
                            isFree -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.outline
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .padding(2.dp)
                                .background(fill, RoundedCornerShape(6.dp))
                                .clickable(enabled = isFree) { onPick(cell) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "$n",
                                color = textColor,
                                textDecoration = if (inWindow && !isFree) TextDecoration.LineThrough else null
                            )
                        }
                    }
                }
            }
        }
        Text(
            "Tap a free date for your first night, then tap your last night. Crossed-out dates are taken.",
            style = MaterialTheme.typography.labelSmall
        )
    }

    @Composable
    private fun CampsiteCard(row: CampsiteRow, onOpen: () -> Unit) {
        Card(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(12.dp)) {
                ShowImage(row.imageUrl, Modifier.size(80.dp))
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                    Text(row.locationSummary)
                    Text("Max ${row.maxOccupancy} guests")
                    Text(if (row.averageRating > 0) "%.1f".format(row.averageRating) else "No ratings")
                }
            }
        }
    }
}


data class CampsiteRow(
    val id: String,
    val name: String,
    val locationSummary: String,
    val maxOccupancy: Int,
    val averageRating: Double,
    val imageUrl: String? = null
)

fun Campsite.toRow() = CampsiteRow(
    id = campsiteId,
    name = campName,
    locationSummary = location,
    maxOccupancy = maxOccupancy,
    averageRating = averageRating,
    imageUrl = imageUrl
)