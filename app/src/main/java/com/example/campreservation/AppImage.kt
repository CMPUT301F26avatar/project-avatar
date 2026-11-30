/*
 * Defines the image records used for campsite photos and profile photos.
 * Current uploads store image data in Firestore and leave the Storage path empty.
 */
package com.example.campreservation

import com.google.firebase.firestore.Exclude
import java.util.UUID

/** Identifies the kind of record an image belongs to. Firestore stores the enum name. */
enum class ImageType { CAMPSITE, PROFILE }

/**
 * Stores an image reference and the identifiers needed to associate it with a listing or profile.
 *
 * @constructor Creates an image record with a generated ID unless one is supplied.
 * @param imageId Firestore document ID for the image.
 * @param url Image source used for display. Current uploads use a Base64 JPEG data URI.
 * @param storagePath Optional path to a file in Firebase Storage.
 * @param uploaderId Device ID of the user who uploaded the image.
 * @param type Kind of record the image belongs to.
 * @param ownerRefId Campsite ID or profile device ID the image belongs to.
 * @param uploadedAt Upload time in epoch milliseconds.
 */
data class AppImage(
    val imageId: String = UUID.randomUUID().toString(),
    val url: String = "",
    val storagePath: String = "",      // needed to delete the file from Firebase Storage
    val uploaderId: String = "",
    val type: ImageType = ImageType.CAMPSITE,
    val ownerRefId: String = "",       // the campsiteId or profile deviceId this image belongs to
    val uploadedAt: Long = 0
) {
    /**
     * Checks whether the supplied device ID matches the uploader.
     *
     * @param userId Device ID to compare with the uploader ID.
     * @return True when the IDs match.
     */
    fun isOwnedBy(userId: String) = uploaderId == userId

    // @Exclude: Firestore treats no-argument is...() methods as properties and would save them as extra fields
    /**
     * Checks whether the image belongs to a campsite listing.
     *
     * @return True when the stored type is [ImageType.CAMPSITE].
     */
    @Exclude fun isCampsiteImage() = type == ImageType.CAMPSITE
    /**
     * Checks whether the image belongs to a user profile.
     *
     * @return True when the stored type is [ImageType.PROFILE].
     */
    @Exclude fun isProfileImage() = type == ImageType.PROFILE
}
