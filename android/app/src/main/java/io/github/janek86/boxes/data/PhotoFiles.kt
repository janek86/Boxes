package io.github.janek86.boxes.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PhotoReadException(cause: Throwable? = null) : Exception(cause)

/** Photos on the phone: camera output, and the offline copy of uploaded photos. */
class PhotoFiles(private val context: Context) {
    private val saved = File(context.filesDir, "photos")
    private val camera = File(context.cacheDir, "camera")

    fun saved(photoId: String) = File(saved.apply { mkdirs() }, "$photoId.jpg")

    fun newCameraUri(): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.files",
        File(camera.apply { mkdirs() }, "${UUID.randomUUID()}.jpg"),
    )

    suspend fun store(photoId: String, bytes: ByteArray): File = withContext(Dispatchers.IO) {
        // Written aside and renamed, so an interrupted write never looks like a finished photo.
        val temp = File.createTempFile("photo", null, saved.apply { mkdirs() })
        temp.writeBytes(bytes)
        saved(photoId).also { if (!temp.renameTo(it)) throw IOException("rename failed") }
    }

    /** Upright JPEG with the longer side of at most [MAX_SIDE] pixels and no location data. */
    suspend fun shrink(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val longer = maxOf(bounds.outWidth, bounds.outHeight)
            if (longer <= 0) throw PhotoReadException()

            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (longer / (inSampleSize * 2) >= MAX_SIDE) inSampleSize *= 2
            }
            val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw PhotoReadException()
            val rotation = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height))
            val matrix = Matrix().apply {
                postScale(scale, scale)
                postRotate(rotation.toFloat())
            }
            val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            ByteArrayOutputStream().also { upright.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        } catch (e: IOException) {
            throw PhotoReadException(e)
        } catch (e: SecurityException) {
            throw PhotoReadException(e)
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        saved.deleteRecursively()
        camera.deleteRecursively()
        Unit
    }

    private companion object {
        const val MAX_SIDE = 1600
    }
}
