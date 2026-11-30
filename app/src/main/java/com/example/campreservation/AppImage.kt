package com.example.campreservation

import com.google.firebase.firestore.Exclude
import java.util.UUID

/** What an image belongs to. Firestore stores it as the name, e.g. "CAMPSITE". */
enum class ImageType { CAMPSITE, PROFILE }

data class AppImage(
    val imageId: String = UUID.randomUUID().toString(),
    val url: String = "",
    val storagePath: String = "",      // needed to delete the file from Firebase Storage
    val uploaderId: String = "",
    val type: ImageType = ImageType.CAMPSITE,
    val ownerRefId: String = "",       // the campsiteId or profile deviceId this image belongs to
    val uploadedAt: Long = 0
) {
    fun isOwnedBy(userId: String) = uploaderId == userId

    // @Exclude: Firestore treats no-argument is...() methods as properties and would save them as extra fields
    @Exclude fun isCampsiteImage() = type == ImageType.CAMPSITE
    @Exclude fun isProfileImage() = type == ImageType.PROFILE
}
