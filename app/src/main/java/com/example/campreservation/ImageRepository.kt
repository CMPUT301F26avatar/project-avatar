package com.example.campreservation

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Uploads, browses and deletes images (CRC card: Image; US 03.03.01, 03.06.01, and the image uploads
 * for campsite owners and entrants).
 *
 * Firebase Storage needs a paid plan, so the picture itself is stored inside Firestore:
 *   images (collection)
 *     {TYPE}_{ownerRefId} (document, e.g. PROFILE_abc123) -> an AppImage whose `url` holds the picture
 *                                                            as a small Base64 JPEG (see ImageCodec)
 *
 * A campsite or profile has at most one picture, so the record id is built from what it belongs to:
 * uploading again replaces the old picture instead of leaving an orphan behind.
 *
 * It implements [ImageSource], which is what Admin uses to browse and remove images.
 * All calls are asynchronous: onResult runs on the main thread when the work is finished.
 */
class ImageRepository(
    db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : ImageSource {

    private val images = db.collection("images")
    private val mainThread = Handler(Looper.getMainLooper())

    private fun idFor(type: ImageType, ownerRefId: String) = "${type.name}_$ownerRefId"

    // ---- upload -----------------------------------------------------------------------------------------

    /**
     * Shrinks the picture at [uri], saves it, and gives back the finished [AppImage].
     * This does NOT change the campsite or profile: the caller then stores `image.url` in
     * Campsite.imageUrl (CampsiteRepository.setImageUrl) or Profile.profileImageUrl (profile.setImage(image)).
     *
     * Profile pictures are kept very small (they travel with every profile read); campsite pictures are
     * a bit larger.
     *
     * @param ownerRefId the campsiteId (CAMPSITE) or the device id (PROFILE) the picture belongs to
     * @param uploaderId the device id of whoever is uploading
     */
    fun upload(
        context: Context,
        uri: Uri,
        type: ImageType,
        ownerRefId: String,
        uploaderId: String,
        onResult: (Result<AppImage>) -> Unit
    ) {
        if (ownerRefId.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Missing campsite or profile id")))
            return
        }
        val appContext = context.applicationContext

        // Decoding and compressing a photo takes a moment, so it runs off the main thread
        Thread {
            val encoded = runCatching {
                when (type) {
                    ImageType.PROFILE -> ImageCodec.encode(appContext, uri, maxSide = 256, maxBytes = 40 * 1024)
                    ImageType.CAMPSITE -> ImageCodec.encode(appContext, uri, maxSide = 640, maxBytes = 120 * 1024)
                }
            }
            mainThread.post {
                encoded
                    .onSuccess { dataUri ->
                        val image = AppImage(
                            imageId = idFor(type, ownerRefId),
                            url = dataUri,
                            storagePath = "",            // no file in Storage
                            uploaderId = uploaderId,
                            type = type,
                            ownerRefId = ownerRefId,
                            uploadedAt = System.currentTimeMillis()
                        )
                        images.document(image.imageId).set(image)
                            .addOnSuccessListener { onResult(Result.success(image)) }
                            .addOnFailureListener { onResult(Result.failure(it)) }
                    }
                    .onFailure { onResult(Result.failure(it)) }
            }
        }.start()
    }

    // ---- browse (Admin, US 03.06.01) --------------------------------------------------------------------

    /** Every uploaded image, newest first. */
    override fun getAll(onResult: (Result<List<AppImage>>) -> Unit) {
        images.get()
            .addOnSuccessListener { snap ->
                val list = snap.toObjects(AppImage::class.java).sortedByDescending { it.uploadedAt }
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /** The picture belonging to one campsite or profile, or null inside Result if it has none. */
    fun getFor(type: ImageType, ownerRefId: String, onResult: (Result<AppImage?>) -> Unit) {
        images.document(idFor(type, ownerRefId)).get()
            .addOnSuccessListener { doc -> onResult(Result.success(doc.toObject(AppImage::class.java))) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    // ---- delete (Admin, US 03.03.01; also entrants and owners removing their own picture) ---------------

    /**
     * Deletes the picture record. Clearing the link on the campsite or profile is the caller's job
     * (Admin.removeImage does it).
     */
    override fun delete(image: AppImage, onResult: (Result<Unit>) -> Unit) {
        images.document(image.imageId).delete()
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /** Deletes the picture of a campsite or profile that is being removed, so no orphan stays in the admin list. */
    fun deleteFor(type: ImageType, ownerRefId: String, onResult: (Result<Unit>) -> Unit = {}) {
        getFor(type, ownerRefId) { found ->
            found
                .onSuccess { image -> if (image == null) onResult(Result.success(Unit)) else delete(image, onResult) }
                .onFailure { onResult(Result.failure(it)) }
        }
    }
}
