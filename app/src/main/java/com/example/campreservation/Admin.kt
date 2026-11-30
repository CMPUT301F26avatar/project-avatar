/*
 * Defines the administrator model and its moderation data interfaces.
 * Log review is still unwired. Owner removal does not wait for individual campsite deletions.
 */
package com.example.campreservation
//so that I can push for pull request
import com.example.campreservation.model.Owner

/** Provides the image operations needed by the moderation model. */
interface ImageSource {
    /**
     * Loads all entries from this source.
     *
     * @param onResult Receives the entries or a load failure.
     */
    fun getAll(onResult: (Result<List<AppImage>>) -> Unit)

    /**
     * Deletes the image record. The caller clears the listing or profile reference.
     *
     * @param image Image whose record should be deleted.
     * @param onResult Receives the deletion result.
     */
    fun delete(image: AppImage, onResult: (Result<Unit>) -> Unit)
}

/**
 * Defines a read-only source for moderation logs.
 *
 * @param T Type of entry returned by the log.
 */
interface LogSource<T> {
    /**
     * Loads all entries from this source.
     *
     * @param onResult Receives the entries or a load failure.
     */
    fun getAll(onResult: (Result<List<T>>) -> Unit)
}

/**
 * Coordinates moderation and delegates entrant and owner operations to models with the same device ID. Backend authorization depends on Firestore security rules.
 *
 * @constructor Creates an administrator with entrant and owner delegates for the same device.
 * @param adminId Device ID of the administrator.
 * @param entrant Delegate for entrant operations.
 * @param owner Delegate for owner operations.
 * @param campsites Repository for listing moderation.
 * @param profileRepo Repository for profile moderation.
 * @param images Source for image moderation.
 */
class Admin(
    val adminId: String,
    private val entrant: Entrant,
    private val owner: CampsiteOwner,
    private val campsites: CampsiteRepository,
    private val profileRepo: ProfileRepository,
    private val images: ImageSource,
    //private val notificationLog: LogSource<Notification>,   // needs the Notification class
    //private val messageLog: LogSource<Message>               // needs the Message class
) : EntrantInterface by entrant, Owner by owner {

    init {
        // One admin profile: the entrant side and the owner side must be the same device
        require(entrant.entrantId == adminId && owner.ownerId == adminId) {
            "Admin's entrant and owner must use the admin's id"
        }
    }

    /** Role used by the app to identify an administrator. */
    val role = UserRole.ADMIN

    /** Entrant model for the administrator's device. */
    val entrantSide: Entrant get() = entrant
    /** Owner model for the administrator's device. */
    val ownerSide: CampsiteOwner get() = owner

    // ---- campsites (US 03.04.01, 03.01.01) --------------------------------------------------------------

    /**
     * Loads all campsite listings for moderation.
     *
     * @param onResult Receives the listings or a load failure.
     */
    fun browseCampsites(onResult: (Result<List<Campsite>>) -> Unit) = campsites.getAll(onResult)

    /**
     * Requests deletion of a campsite listing.
     *
     * @param campsiteId ID of the listing to remove.
     * @param onDone Receives the repository's deletion result.
     */
    fun removeCampsite(campsiteId: String, onDone: (Result<Unit>) -> Unit = {}) =
        campsites.delete(campsiteId, onDone)


    // ---- profiles and owners (US 03.05.01, 03.02.01, 03.07.01) ------------------------------------------

    /**
     * Copies the profiles most recently received by the profile repository.
     *
     * @return A snapshot of the current profile list.
     */
    fun browseProfiles(): List<Profile> = profileRepo.getProfiles().toList()

    /**
     * Removes a profile and also requests listing removal when the profile belongs to an owner.
     *
     * @param profile Profile to remove.
     * @param onDone Receives the profile removal result or a lookup failure.
     */
    fun removeProfile(profile: Profile, onDone: (Result<Unit>) -> Unit = {}) {
        if (profile.role == UserRole.OWNER.name) removeOwner(profile.deviceId, onDone)
        else profileRepo.removeProfile(profile, onDone)
    }

    /**
     * Starts deleting the owner's listings and looks up the profile to remove.
     *
     * @param ownerId Device ID of the owner to remove.
     * @param onDone Receives the result of the lookup and profile deletion path.
     */
    fun removeOwner(ownerId: String, onDone: (Result<Unit>) -> Unit = {}) {
        campsites.getByOwner(ownerId) { found ->
            found.onFailure { onDone(Result.failure(it)); return@getByOwner }
            found.getOrNull()?.forEach { campsites.delete(it.campsiteId) {} }

            profileRepo.findProfile(ownerId) { lookup ->
                lookup
                    .onSuccess { profile ->
                        if (profile == null) {
                            onDone(Result.failure(IllegalArgumentException("No profile found for owner $ownerId")))
                        } else {
                            profileRepo.removeProfile(profile, onDone)
                        }
                    }
                    .onFailure { onDone(Result.failure(it)) }
            }
        }
    }

    // ---- images (US 03.06.01, 03.03.01) -----------------------------------------------------------------

    /**
     * Loads image records for moderation.
     *
     * @param onResult Receives the images or a load failure.
     */
    fun browseImages(onResult: (Result<List<AppImage>>) -> Unit) = images.getAll(onResult)

    /**
     * Deletes the image record and requests that its campsite or profile reference be cleared.
     *
     * @param image Image to remove.
     * @param onDone Receives the result forwarded by the removal flow.
     */
    fun removeImage(image: AppImage, onDone: (Result<Unit>) -> Unit = {}) {
        images.delete(image) { deleted ->
            if (deleted.isFailure) {
                onDone(deleted)
                return@delete
            }
            clearReference(image, onDone)
        }
    }

    private fun clearReference(image: AppImage, onDone: (Result<Unit>) -> Unit) {
        when {
            image.isProfileImage() -> {
                profileRepo.removeProfileImage(image.ownerRefId)
                onDone(Result.success(Unit))
            }
            image.isCampsiteImage() -> campsites.setImageUrl(image.ownerRefId, null, onDone)

        }
    }

    // ---- logs (US 03.08.01, 03.12.01) -------------------------------------------------------------------

    //fun reviewNotifications(onResult: (Result<List<Notification>>) -> Unit) = notificationLog.getAll(onResult)

    //fun reviewMessages(onResult: (Result<List<Message>>) -> Unit) = messageLog.getAll(onResult)
}