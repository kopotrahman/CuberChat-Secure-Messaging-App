package com.cuberchat.messenger.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** Reads a picked picture upright and shrunk. Re-encoding the bitmap drops metadata such as where it was taken. */
object PictureDecoder {

    /**
     * @param scale factor for a picture of the given width and height; values above 1 are ignored.
     * On Android 8 the result can be up to twice as large, because decoding only halves sizes there.
     */
    fun decode(context: Context, uri: Uri, scale: (width: Int, height: Int) -> Float): Bitmap =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeModern(context, uri, scale) else decodeLegacy(context, uri, scale)

    /** The best-looking JPEG of at most [maxBytes], or null if none of [qualities] fits. */
    fun jpeg(bitmap: Bitmap, qualities: List<Int>, maxBytes: Int): ByteArray? = qualities.firstNotNullOfOrNull { quality ->
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            .toByteArray()
            .takeIf { it.size <= maxBytes }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeModern(context: Context, uri: Uri, scale: (Int, Int) -> Float): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val factor = scale(info.size.width, info.size.height).coerceAtMost(1f)
            decoder.setTargetSize(
                (info.size.width * factor).roundToInt().coerceAtLeast(1),
                (info.size.height * factor).roundToInt().coerceAtLeast(1),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** Android 8: no ImageDecoder, so downsample and apply the EXIF rotation by hand. */
    private fun decodeLegacy(context: Context, uri: Uri, scale: (Int, Int) -> Float): Bitmap {
        val resolver = context.contentResolver
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
        options.inJustDecodeBounds = false
        val factor = scale(options.outWidth, options.outHeight).coerceAtMost(1f)
        options.inSampleSize = Integer.highestOneBit((1 / factor).toInt().coerceAtLeast(1))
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
}
