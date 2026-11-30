package com.example.campreservation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Turns a picture into a small piece of text that fits inside a Firestore document, and back.
 * (Firebase Storage needs a paid plan, so pictures are stored in Firestore instead.)
 *
 * The text is a "data URI": data:image/jpeg;base64,.... It is stored in AppImage.url, and copied into
 * Campsite.imageUrl and Profile.profileImageUrl, so PictureView below can show it.
 * A Firestore document can hold about 1 MB, so pictures are shrunk to a few tens of KB.
 */
object ImageCodec {
    private const val PREFIX = "data:image/jpeg;base64,"

    // Keeps recently shown pictures decoded, so scrolling a list does not decode them again (about 16 MB)
    private val cache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    fun isDataUri(value: String?) = value != null && value.startsWith("data:image")

    /**
     * Reads the picture at [uri], shrinks it so its longest side is at most [maxSide] pixels, fixes its
     * rotation, and compresses it to a JPEG of at most [maxBytes]. Throws a readable message if it can't.
     * Call from a background thread.
     */
    fun encode(context: Context, uri: Uri, maxSide: Int, maxBytes: Int): String {
        val resolver = context.contentResolver

        // 1. Find the picture's size without loading its pixels
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "That file is not a picture" }

        // 2. Load a smaller version (a big photo would use too much memory)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2 //keeps multiplying sample divisor by 2 to reduce size of image
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalArgumentException("Could not read the picture")

        // 3. Phone photos are often stored sideways with a rotation note (EXIF); apply it
        val rotation = resolver.openInputStream(uri)?.use { runCatching { rotationOf(it) }.getOrDefault(0) } ?: 0

        // 4. Rotate and scale down to the final size
        val scale = minOf(1f, maxSide.toFloat() / maxOf(decoded.width, decoded.height))
        val matrix = Matrix().apply { postRotate(rotation.toFloat()); postScale(scale, scale) }
        val finished = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)

        // 5. Compress, lowering the quality until it is small enough
        var quality = 80
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            finished.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 10
        } while (bytes.size > maxBytes && quality >= 30)
        require(bytes.size <= maxBytes) { "This picture is too detailed to store. Choose a simpler or smaller one." }

        return PREFIX + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    /** The picture inside a data URI, or null if [value] is not one (for example a normal web link). */
    fun decode(value: String?): Bitmap? {
        if (value == null || !isDataUri(value)) return null
        cache.get(value)?.let { return it }
        return runCatching {
            val bytes = Base64.decode(value.substringAfter(','), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()?.also { cache.put(value, it) }
    }

    private fun rotationOf(stream: InputStream): Int =
        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
}

/**
 * Shows a picture from a stored data URI, a web link, or a phone file (content://), whichever [url] is.
 * Use this anywhere a campsite or profile picture is displayed.
 */
@Composable
fun PictureView(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val bitmap = remember(url) { ImageCodec.decode(url) }
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        AsyncImage(model = url, contentDescription = null, modifier = modifier, contentScale = contentScale)
    }
}
