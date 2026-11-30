/*
 * Renders campsite, profile, image, and rating moderation, and lets administrators review notification and message logs.
 */
package com.example.campreservation.view

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.campreservation.Admin
import com.example.campreservation.Campsite
import com.example.campreservation.AppImage
import com.example.campreservation.Message
import com.example.campreservation.Notification
import com.example.campreservation.Profile
import com.example.campreservation.Rating
import com.example.campreservation.Screen
import com.example.campreservation.UserRole
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays moderation lists, confirms removals, and delegates moderation actions to [Admin].
 *
 * @constructor Creates the administrator view and connects callbacks from its embedded screens.
 * @param admin Model used for moderation actions.
 * @param entrantScreen Screen opened in entrant mode.
 * @param ownerScreen Screen opened in owner mode.
 */
class AdminView(
    private val admin: Admin,
    private val entrantScreen: Screen,
    private val ownerScreen: Screen
) : Screen() {

    /** Sections available within the administrator view. */
    private enum class Page { HOME, CAMPSITES, PROFILES, IMAGES, NOTIFICATIONS, MESSAGES, AS_ENTRANT, AS_OWNER, RATINGS }

    /** A removal waiting for the admin to confirm. */
    private class Pending(val title: String, val text: String, val action: () -> Unit)

    /** Administrator role used for this screen. */
    override val role = UserRole.ADMIN

    private var page by mutableStateOf(Page.HOME)
    private var loading by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var pending by mutableStateOf<Pending?>(null)

    private var campsites by mutableStateOf<List<Campsite>>(emptyList())
    private var images by mutableStateOf<List<AppImage>>(emptyList())
    private var notificationLog by mutableStateOf<List<Notification>>(emptyList())   // US 03.08.01
    private var messageLog by mutableStateOf<List<Message>>(emptyList())             // US 03.12.01

    // ratings and reviews of one campsite (US 03.09.01, 03.10.01)
    private var ratingsCampsite by mutableStateOf<Campsite?>(null)
    private var ratings by mutableStateOf<List<Rating>>(emptyList())

    init {
        // If the admin deletes their own profile from inside an embedded screen, go back to the role screen
        entrantScreen.onChangeRole = { this@AdminView.onChangeRole() }
        ownerScreen.onChangeRole = { this@AdminView.onChangeRole() }
    }

    /** Reloads data for the currently selected moderation page when that page has a loader. */
    override fun refresh() {
        open(page)
    }

    // ---------- navigation and loading ----------

    private fun open(next: Page) {
        message = null
        page = next
        when (next) {
            Page.CAMPSITES -> loadCampsites()
            Page.IMAGES -> loadImages()
            Page.NOTIFICATIONS -> loadNotifications()
            Page.MESSAGES -> loadMessages()
            Page.RATINGS -> loadRatings()
            else -> {}   // profiles are a live list; HOME and the embedded screens load nothing here
        }
    }

    private fun loadCampsites() {
        loading = true
        admin.browseCampsites { result ->
            result
                .onSuccess { campsites = it }
                .onFailure { message = "Could not load campsites: ${it.message}" }
            loading = false
        }
    }

    private fun loadImages() {
        loading = true
        admin.browseImages { result ->
            result
                .onSuccess { images = it }
                .onFailure { message = "Could not load images: ${it.message}" }
            loading = false
        }
    }

    /** Opens the ratings and reviews of one campsite. */
    private fun openRatings(camp: Campsite) {
        ratingsCampsite = camp
        ratings = emptyList()
        open(Page.RATINGS)
    }

    private fun loadRatings() {
        val camp = ratingsCampsite ?: return
        loading = true
        admin.browseRatings(camp.campsiteId) { result ->
            result
                .onSuccess { ratings = it }
                .onFailure { message = "Could not load ratings: ${it.message}" }
            loading = false
        }
    }

    /** US 03.08.01 */
    private fun loadNotifications() {
        loading = true
        notificationLog = emptyList()
        admin.reviewNotifications { result ->
            result
                .onSuccess { notificationLog = it }
                .onFailure { message = "Could not load notifications: ${it.message}" }
            loading = false
        }
    }

    /** US 03.12.01 */
    private fun loadMessages() {
        loading = true
        messageLog = emptyList()
        admin.reviewMessages { result ->
            result
                .onSuccess { messageLog = it }
                .onFailure { message = "Could not load messages: ${it.message}" }
            loading = false
        }
    }

    // ---------- removals (each runs only after the admin confirms) ----------

    private fun ask(title: String, text: String, action: () -> Unit) {
        pending = Pending(title, text, action)
    }

    private fun removeCampsite(camp: Campsite) {
        admin.removeCampsite(camp.campsiteId) { result ->
            result
                .onSuccess { message = "Removed \"${camp.campName}\""; loadCampsites() }
                .onFailure { message = "Could not remove campsite: ${it.message}" }
        }
    }

    private fun removeProfile(profile: Profile) {
        admin.removeProfile(profile) { result ->
            result
                .onSuccess { message = "Removed ${profile.name.ifBlank { "profile" }}" }
                .onFailure { message = "Could not remove profile: ${it.message}" }
        }
    }

    // US 03.09.01: remove a whole rating (stars and comment)
    private fun removeRating(rating: Rating) {
        admin.removeRating(rating) { result ->
            result
                .onSuccess { message = "Rating removed"; loadRatings() }
                .onFailure { message = "Could not remove rating: ${it.message}" }
        }
    }

    // US 03.10.01: remove only the written review (the comment)
    private fun removeReview(rating: Rating) {
        admin.removeReview(rating) { result ->
            result
                .onSuccess { message = "Review removed"; loadRatings() }
                .onFailure { message = "Could not remove review: ${it.message}" }
        }
    }
    private fun removeImage(image: AppImage) {
        admin.removeImage(image) { result ->
            result
                .onSuccess { message = "Image removed"; loadImages() }
                .onFailure { message = "Could not remove image: ${it.message}" }
        }
    }

    // ---------- helpers for the logs ----------

    private fun format(time: Long) =
        SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(time))

    /** A name (or email, or the raw id) for a device id, using the live profile list. */
    private fun who(people: Map<String, Profile>, id: String): String {
        val p = people[id]
        return when {
            id.isBlank() -> "-"
            p == null -> id
            p.name.isNotBlank() -> p.name
            p.email.isNotBlank() -> p.email
            else -> id
        }
    }

    // ---------- UI ----------

    /** Renders the active moderation page or embedded screen and any pending confirmation. */
    @Composable
    override fun Content() {
        BackHandler(enabled = page != Page.HOME) { open(Page.HOME) }

        when (page) {
            // The embedded screens scroll by themselves, so they must not sit inside another scrolling column
            Page.AS_ENTRANT -> Embedded(entrantScreen)
            Page.AS_OWNER -> Embedded(ownerScreen)
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (page) {
                    Page.HOME -> HomeSection()
                    Page.CAMPSITES -> CampsitesSection()
                    Page.PROFILES -> ProfilesSection()
                    Page.IMAGES -> ImagesSection()
                    Page.NOTIFICATIONS -> NotificationLogSection()
                    Page.MESSAGES -> MessageLogSection()
                    Page.RATINGS -> RatingsSection()
                    else -> {}
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }
        }

        pending?.let { p ->
            AlertDialog(
                onDismissRequest = { pending = null },
                title = { Text(p.title) },
                text = { Text(p.text) },
                confirmButton = { TextButton(onClick = { pending = null; p.action() }) { Text("Remove") } },
                dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }
            )
        }
    }

    @Composable
    private fun HomeSection() {
        Text("Administrator", style = MaterialTheme.typography.headlineMedium)
        Text("Moderate the app", style = MaterialTheme.typography.titleMedium)
        MenuButton("Browse campsites") { open(Page.CAMPSITES) }
        MenuButton("Browse profiles") { open(Page.PROFILES) }
        MenuButton("Browse images") { open(Page.IMAGES) }
        MenuButton("Notification log") { open(Page.NOTIFICATIONS) }
        MenuButton("Message log") { open(Page.MESSAGES) }

        Text("Use the app myself", style = MaterialTheme.typography.titleMedium)
        MenuButton("Act as an entrant") { open(Page.AS_ENTRANT) }
        MenuButton("Act as a campsite owner") { open(Page.AS_OWNER) }
    }

    @Composable
    private fun CampsitesSection() {
        Header("Campsites")
        if (loading) CircularProgressIndicator()
        else if (campsites.isEmpty()) Text("No campsites")

        campsites.forEach { camp ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    camp.imageUrl?.let { ShowImage(it, Modifier.size(80.dp)) }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(camp.campName, style = MaterialTheme.typography.titleMedium)
                        Text("${camp.location} - up to ${camp.maxOccupancy} guests")
                        Text("Owner: ${camp.ownerId}", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = {
                            ask(
                                "Remove \"${camp.campName}\"?",
                                "The listing disappears for everyone. This can't be undone."
                            ) { removeCampsite(camp) }
                        }) { Text("Remove campsite") }
                        OutlinedButton(onClick = { openRatings(camp) }) { Text("Ratings & reviews") }
                    }
                }
            }
        }
    }

    @Composable
    private fun ProfilesSection() {
        Header("Profiles")
        // Live list: it updates by itself when a profile is added or removed
        val all = admin.browseProfiles()
        if (all.isEmpty()) Text("No profiles")

        all.forEach { p ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // only shown when the person has added a profile picture
                    p.profileImageUrl?.let { ShowImage(it, Modifier.size(64.dp)) }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(p.name.ifBlank { "(no name)" }, style = MaterialTheme.typography.titleMedium)
                        Text("${p.email} - ${p.role}")
                        Text("Device ID: ${p.deviceId}", style = MaterialTheme.typography.bodySmall)

                        if (p.deviceId == admin.adminId) {
                            Text("This is you")
                        } else {
                            val isOwner = p.role == UserRole.OWNER.name
                            OutlinedButton(onClick = {
                                ask(
                                    if (isOwner) "Remove owner ${p.name}?" else "Remove profile ${p.name}?",
                                    if (isOwner) "Their profile and all of their campsites will be deleted. This can't be undone."
                                    else "Their profile and photo will be deleted. This can't be undone."
                                ) { removeProfile(p) }
                            }) { Text(if (isOwner) "Remove owner" else "Remove profile") }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ImagesSection() {
        Header("Images")
        // Look up each uploader's profile by device id, so the name can be shown beside the id
        val people = admin.browseProfiles().associateBy { it.deviceId }

        if (loading) CircularProgressIndicator()
        else if (images.isEmpty()) Text("No uploaded images")

        images.forEach { img ->
            val uploader = people[img.uploaderId]
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShowImage(img.url, Modifier.size(80.dp))
                    Column(
                        modifier = Modifier.padding(start = 12.dp).weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            if (img.isProfileImage()) "Profile image" else "Campsite image",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("Name: " + (uploader?.name?.ifBlank { "(no name)" } ?: "(profile no longer exists)"))
                        Text("Email: " + (uploader?.email?.ifBlank { "(no email)" } ?: "-"))

                        OutlinedButton(onClick = {
                            ask("Remove this image?", "The picture is deleted and no longer shown anywhere.") {
                                removeImage(img)
                            }
                        }) { Text("Remove image") }
                    }
                }
            }
        }
    }

    /** The ratings and reviews of one campsite, each with Remove buttons (US 03.09.01, 03.10.01). */
    @Composable
    private fun RatingsSection() {
        val camp = ratingsCampsite
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = { open(Page.CAMPSITES) }) { Text("Back") }
            Text("Ratings: ${camp?.campName ?: ""}", style = MaterialTheme.typography.headlineSmall)
        }

        // Look up each rater's profile by device id, so their name can be shown
        val people = admin.browseProfiles().associateBy { it.deviceId }

        if (loading) CircularProgressIndicator()
        else if (ratings.isEmpty()) Text("No ratings for this campsite")

        ratings.forEach { r ->
            val rater = people[r.entrantId]
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("${r.stars} / 5 stars", style = MaterialTheme.typography.titleMedium)
                    Text("By: " + (rater?.name?.ifBlank { "(no name)" } ?: "(profile no longer exists)"))
                    Text(
                        if (r.comment.isBlank()) "(no written review)" else "Review: \"${r.comment}\"",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    // US 03.09.01: remove the whole rating
                    OutlinedButton(onClick = {
                        ask(
                            "Remove this rating?",
                            "The ${r.stars}-star rating and its review are deleted, and the campsite's average is recalculated. This can't be undone."
                        ) { removeRating(r) }
                    }) { Text("Remove rating") }

                    // US 03.10.01: remove only the written review (only shown if there is one)
                    if (r.comment.isNotBlank()) {
                        OutlinedButton(onClick = {
                            ask(
                                "Remove this review?",
                                "The written review is deleted. The ${r.stars}-star rating stays. This can't be undone."
                            ) { removeReview(r) }
                        }) { Text("Remove review only") }
                    }
                }
            }
        }
    }

    /** US 03.08.01: every notification sent in the app (system, owner broadcasts, messages), newest first. */
    @Composable
    private fun NotificationLogSection() {
        Header("Notification log")
        val people = admin.browseProfiles().associateBy { it.deviceId }

        if (loading) CircularProgressIndicator()
        else if (notificationLog.isEmpty()) Text("Nothing logged yet")
        else Text("${notificationLog.size} notification(s)", style = MaterialTheme.typography.bodySmall)

        notificationLog.forEach { n ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(n.title.ifBlank { "(no title)" }, style = MaterialTheme.typography.titleMedium)
                    Text(n.body)
                    Text(
                        "From: " + (if (n.senderId.isBlank()) "System" else who(people, n.senderId)),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("To: ${who(people, n.recipientId)}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${n.type} - ${format(n.timestamp)} - " + (if (n.read) "read" else "unread"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }

    /** US 03.12.01: every message between users, including owner-to-entrant messages, newest first. */
    @Composable
    private fun MessageLogSection() {
        Header("Message log")
        val people = admin.browseProfiles().associateBy { it.deviceId }

        if (loading) CircularProgressIndicator()
        else if (messageLog.isEmpty()) Text("Nothing logged yet")
        else Text("${messageLog.size} message(s)", style = MaterialTheme.typography.bodySmall)

        messageLog.forEach { m ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "From: ${who(people, m.senderId)}" + (if (m.senderRole.isNotBlank()) " (${m.senderRole})" else ""),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text("To: ${who(people, m.recipientId)}", style = MaterialTheme.typography.bodySmall)
                    Text(m.text)
                    Text(
                        format(m.timestamp) + " - " + (if (m.read) "read" else "unread"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }

    @Composable
    private fun Embedded(screen: Screen) {
        Column(modifier = Modifier.fillMaxSize()) {
            OutlinedButton(
                onClick = { open(Page.HOME) },
                modifier = Modifier.padding(start = 16.dp, top = 8.dp)
            ) { Text("Back to admin menu") }
            Box(modifier = Modifier.weight(1f)) { screen.Content() }
        }
    }

    @Composable
    private fun Header(title: String) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = { open(Page.HOME) }) { Text("Back") }
            Text(title, style = MaterialTheme.typography.headlineSmall)
        }
    }

    @Composable
    private fun MenuButton(label: String, onClick: () -> Unit) {
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
    }
}