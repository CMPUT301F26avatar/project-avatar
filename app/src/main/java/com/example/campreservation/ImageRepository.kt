/*
 * Stores, retrieves, and removes campsite and profile photos in Firestore.
 */
package com.example.campreservation

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Stores one compressed photo per campsite or profile. The Firestore document ID is derived from the image type and the associated record ID.
 *
 * @constructor Creates a repository for campsite and profile images.
 * @param db Firestore instance used for image records.
 */
class ImageRepository(
    db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : ImageSource {

    private val images = db.collection("images")
    private val mainThread = Handler(Looper.getMainLooper())

    private fun idFor(type: ImageType, ownerRefId: String) = "${type.name}_$ownerRefId"

    // ---- upload -----------------------------------------------------------------------------------------

    /**
     * Encodes and stores a photo. The caller saves the returned image source on the campsite or profile.
     *
     * @param context Android context used to open the photo.
     * @param uri URI of the selected image.
     * @param type Whether this is a campsite or profile image.
     * @param ownerRefId ID of the campsite or profile that owns the photo.
     * @param uploaderId Device ID of the uploader.
     * @param onResult Receives the stored image or an encoding or write failure.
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

    /**
     * Loads stored image records, newest first.
     *
     * @param onResult Receives the images or a load failure.
     */
    override fun getAll(onResult: (Result<List<AppImage>>) -> Unit) {
        images.get()
            .addOnSuccessListener { snap ->
                val list = snap.toObjects(AppImage::class.java).sortedByDescending { it.uploadedAt }
                onResult(Result.success(list))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Looks up the image belonging to a listing or profile.
     *
     * @param type Kind of record the image belongs to.
     * @param ownerRefId ID of the campsite or profile.
     * @param onResult Receives the image, null when missing, or a failure.
     */
    fun getFor(type: ImageType, ownerRefId: String, onResult: (Result<AppImage?>) -> Unit) {
        images.document(idFor(type, ownerRefId)).get()
            .addOnSuccessListener { doc -> onResult(Result.success(doc.toObject(AppImage::class.java))) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    // ---- delete (Admin, US 03.03.01; also entrants and owners removing their own picture) ---------------

    /**
     * Deletes an image record. The caller is responsible for clearing any reference to it.
     *
     * @param image Image whose record should be deleted.
     * @param onResult Receives the deletion result.
     */
    override fun delete(image: AppImage, onResult: (Result<Unit>) -> Unit) {
        images.document(image.imageId).delete()
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /**
     * Deletes the image associated with a campsite or profile when one exists.
     *
     * @param type Kind of record the image belongs to.
     * @param ownerRefId ID of the campsite or profile.
     * @param onResult Receives the lookup or deletion result. An absent image counts as success.
     */
    fun deleteFor(type: ImageType, ownerRefId: String, onResult: (Result<Unit>) -> Unit = {}) {
        getFor(type, ownerRefId) { found ->
            found
                .onSuccess { image -> if (image == null) onResult(Result.success(Unit)) else delete(image, onResult) }
                .onFailure { onResult(Result.failure(it)) }
        }
    }
}
