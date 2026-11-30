/*
 * Renders profile setup, campsite search and details, and the entrant inbox.
 * Waitlist actions, booking controls, and live rating averages are still unwired.
 */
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

/**
 * Maintains entrant screens and delegates profile, listing, photo, and inbox operations to their data sources.
 *
 * @constructor Creates the entrant screen with repositories and inbox stores.
 * @param entrant Model of the current entrant.
 * @param profiles Repository used to load and save profiles.
 * @param campsites Repository used to load listings.
 * @param images Repository used to store profile photos.
 * @param notifications Store used for inbox notifications.
 * @param messages Store used for inbox messages.
 */
class EntrantView(
    private val entrant: Entrant,
    private val profiles: ProfileRepository,
    private val campsites: CampsiteRepository,
    private val images: ImageRepository = ImageRepository(),
    private val notifications: NotificationStore = NotificationLog(),
    private val messages: MessageStore = MessageLog()
) : Screen() {

    /** Main pages for the entrant profile and campsite search. */
    private enum class Page { PROFILE, HOME }

    /** Entrant role used for this screen. */
    override val role = UserRole.ENTRANT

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
    private var allCampsites by mutableStateOf<List<Campsite>>(emptyList())
    private var loadingCampsites by mutableStateOf(false)
    private var selected by mutableStateOf<Campsite?>(null)
    private var showingInbox by mutableStateOf(false)

    private val inboxView by lazy {
        InboxView(
            entrant.entrantId, notifications, messages,
            NotificationService(notifications, profiles::findProfile)
        ).also { it.onBack = { showingInbox = false } }
    }

    /** Reloads profile state and, for a saved profile, the campsite list. */
    override fun refresh() {
        load()
    }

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

    /** Shrinks and stores the chosen picture, then saves its link in the profile. */
    private fun uploadPhoto(context: Context, uri: Uri) {
        message = "Uploading photo..."
        images.upload(context, uri, ImageType.PROFILE, entrant.entrantId, entrant.entrantId) { result ->
            result
                .onSuccess { image ->
                    entrant.profile.setImage(image)
                    profiles.updateProfile(entrant.profile) { saved ->
                        saved
                            .onSuccess { photo = image.url; message = "Photo updated" }
                            .onFailure { message = "Could not save photo: ${it.message}" }
                    }
                }
                .onFailure { message = "Could not upload photo: ${it.message}" }
        }
    }

    private fun validate(): String? {
        if (name.isBlank()) return "Name can not be left empty"
        if (email.isBlank()) return "Email can not be left empty"
        if (!email.trim().matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) return "Enter a valid email address"
        return null
    }

    private fun save() {
        val problem = validate()
        if (problem != null) {
            message = problem
            return
        }
        runCatching { entrant.profile.updateInfo(name.trim(), email.trim(), phone.trim()) }
            .onSuccess {
                entrant.profile.notificationPreference(notificationsOn)
                // an admin using the entrant screens keeps the ADMIN role
                if (entrant.profile.role != UserRole.ADMIN.name) entrant.profile.role = UserRole.ENTRANT.name
                profiles.updateProfile(entrant.profile) { result ->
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
                    entrant.profile = Profile(deviceId = entrant.entrantId)
                    showProfile()
                    profileExists = false
                    allCampsites = emptyList()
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

    /** Renders the profile form, campsite search, selected campsite, or inbox according to the active state. */
    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { load() }

        // A tapped campsite opens its details (US 01.01.05)
        val open = selected
        if (open != null) {
            CampView(
                campsite = open, role = UserRole.ENTRANT,
                lotteryActive = false, isOnWaitlist = false,
                onJoinWaitlist = {}, onLeaveWaitlist = {},
                onEditCampsite = {}, onManageLottery = {}, onRemoveCampsite = {},
                onBack = { selected = null }
            )
            return
        }

        if (!loading && page == Page.HOME) {
            if (showingInbox) {
                inboxView.Content()
                return
            }
            HomeList()
        } else {
            Column(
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
        // Campsite.matches() applies the three filters: search words, location and guest count
        val shown = allCampsites.filter { it.matches(query, guests.toIntOrNull(), locationFilter) }

        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Welcome, ${entrant.profile.name}", style = MaterialTheme.typography.headlineMedium)
                    OutlinedButton(
                        onClick = { message = null; showProfile(); page = Page.PROFILE },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("My profile") }

                    OutlinedButton(
                        onClick = { showingInbox = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Inbox") }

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
                CampsiteCard(camp.toRow()) { selected = camp }
            }

            message?.let { text ->
                item { Text(text, color = MaterialTheme.colorScheme.primary) }
            }
        }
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

/**
 * Holds the listing fields displayed by an entrant search result.
 *
 * @constructor Creates a row for the campsite list.
 * @param id ID of the campsite represented by the row.
 * @param name Display name of the campsite.
 * @param locationSummary Location label shown to entrants.
 * @param maxOccupancy Maximum number of guests.
 * @param averageRating Average rating or zero when unavailable.
 * @param imageUrl Optional display source for the campsite photo.
 */
data class CampsiteRow(
    val id: String,
    val name: String,
    val locationSummary: String,
    val maxOccupancy: Int,
    val averageRating: Double,
    val imageUrl: String? = null
)

/**
 * Projects the listing into a search result row. The current mapping uses zero for the rating.
 *
 * @return Row containing the campsite fields shown in search.
 */
fun Campsite.toRow() = CampsiteRow(
    id = campsiteId,
    name = campName,
    locationSummary = location.toString(),
    maxOccupancy = maxOccupancy,
    averageRating = 0.0,
    imageUrl = imageUrl
)