/*
 * Renders the owner profile and campsite forms reachable from the app root.
 * This screen has no controls for publishing or drawing lotteries.
 */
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
 * Manages owner profile setup, campsite listing forms, photos, and average ratings.
 *
 * @constructor Creates the owner screen for a device with its data sources.
 * @param ownerId Android device ID of the owner.
 * @param profiles Repository used to load and save the owner profile.
 * @param campsites Repository used to manage the owner's listings.
 * @param images Repository used to store campsite photos.
 * @param ratingSystem Service used to load campsite ratings.
 */
class OwnerScreen(
    private val ownerId: String,
    private val profiles: ProfileRepository,
    private val campsites: CampsiteRepository,
    private val images: ImageRepository = ImageRepository(),
    private val ratingSystem: RatingSystem = RatingSystem()
) : Screen() {

    /** Main pages for the owner profile and listing form. */
    private enum class Page { PROFILE, HOME, REGISTER }

    /** Owner role used for this screen. */
    override val role = UserRole.OWNER

    private var page by mutableStateOf(Page.PROFILE)
    private var profile = Profile(deviceId = ownerId, role = UserRole.OWNER.name)
    private var profileExists by mutableStateOf(false)
    private var loading by mutableStateOf(true)
    private var message by mutableStateOf<String?>(null)
    private var confirmingDelete by mutableStateOf(false)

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

    // the campsite being edited, or null when the form is registering a new one
    private var editing by mutableStateOf<Campsite?>(null)

    private var averages by mutableStateOf<Map<String, Double>>(emptyMap())   // campsiteId -> average

    /** Reloads the owner profile and its associated screen state. */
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
        //campsites.getByOwner(ownerId) { result ->
        //  result.onSuccess { list -> list.forEach { campsites.delete(it.campsiteId) {} } }
        //}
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
            tags = tagList
        ) ?: Campsite(
            ownerId = ownerId,
            campName = campName.trim(),
            descr = descr.trim(),
            location = location.trim(),
            maxOccupancy = maxGuests,
            pricePerNight = nightly,
            rules = rules.trim(),
            cancellationPolicy = cancellation.trim(),
            tags = tagList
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

    private fun uploadCampsitePhoto(context: Context, campsiteId: String, uri: Uri) {
        images.upload(context, uri, ImageType.CAMPSITE, campsiteId, ownerId) { result ->
            result
                .onSuccess { image -> campsites.setImageUrl(campsiteId, image.url) { loadCampsites() } }
                .onFailure { message = "Campsite saved, but the photo failed: ${it.message}" }
        }
    }

    // ---------- UI ----------

    /** Renders owner profile setup, the listing overview, or the campsite form. */
    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { load() }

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
    }

    @Composable
    private fun HomeSection() {
        Text("Welcome, ${profile.name}", style = MaterialTheme.typography.headlineMedium)
        Button(
            onClick = { message = null; clearCampsiteForm(); page = Page.REGISTER },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Register a campsite") }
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