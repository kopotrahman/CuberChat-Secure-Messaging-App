package com.cuberchat.messenger.data.user

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.cuberchat.messenger.domain.model.DomainError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.inject.Inject
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns a picked picture into a small square JPEG that fits in the profile
 * document. Re-encoding also drops the original's metadata, such as where it was taken.
 */
class ProfilePhotoEncoder @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** @throws DomainError.InvalidImage if [uri] is not a readable picture. */
    suspend fun encode(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decode(uri) else decodeLegacy(uri)
            Base64.getEncoder().encodeToString(compress(square(decoded)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw DomainError.InvalidImage(e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decode(uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = min(1f, SIZE_PX.toFloat() / min(info.size.width, info.size.height))
            decoder.setTargetSize(
                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** Android 8: no ImageDecoder, so downsample and apply the EXIF rotation by hand. */
    private fun decodeLegacy(uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit((min(options.outWidth, options.outHeight) / SIZE_PX).coerceAtLeast(1))
        val bitmap = checkNotNull(resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) })
        val degrees = checkNotNull(resolver.openInputStream(uri)).use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
        if (degrees == 0f) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    }

    /** Centre crop, at most [SIZE_PX] wide. */
    private fun square(source: Bitmap): Bitmap {
        val side = min(source.width, source.height)
        val cropped = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val target = min(side, SIZE_PX)
        return if (target == side) cropped else Bitmap.createScaledBitmap(cropped, target, target, true)
    }

    private fun compress(bitmap: Bitmap): ByteArray {
        for (quality in QUALITIES) {
            val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            if (bytes.size <= MAX_BYTES) return bytes
        }
        error("Picture does not fit")
    }

    companion object {
        const val SIZE_PX = 320

        /** Base64 of this stays below the 60,000 characters allowed by firestore.rules. */
        const val MAX_BYTES = 44_000
        private val QUALITIES = listOf(85, 70, 55, 40, 25)
    }
}
