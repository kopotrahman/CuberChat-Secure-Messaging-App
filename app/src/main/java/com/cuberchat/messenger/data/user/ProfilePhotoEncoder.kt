package com.cuberchat.messenger.data.user

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.cuberchat.messenger.data.media.PictureDecoder
import com.cuberchat.messenger.domain.model.DomainError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Base64
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Turns a picked picture into a small square JPEG that fits in the profile document. */
class ProfilePhotoEncoder @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** @throws DomainError.InvalidImage if [uri] is not a readable picture. */
    suspend fun encode(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            val decoded = PictureDecoder.decode(context, uri) { width, height -> SIZE_PX.toFloat() / min(width, height) }
            val jpeg = checkNotNull(PictureDecoder.jpeg(square(decoded), QUALITIES, MAX_BYTES)) { "Picture does not fit" }
            Base64.getEncoder().encodeToString(jpeg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw DomainError.InvalidImage(e)
        }
    }

    /** Centre crop, at most [SIZE_PX] wide. */
    private fun square(source: Bitmap): Bitmap {
        val side = min(source.width, source.height)
        val cropped = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val target = min(side, SIZE_PX)
        return if (target == side) cropped else Bitmap.createScaledBitmap(cropped, target, target, true)
    }

    companion object {
        const val SIZE_PX = 320

        /** Base64 of this stays below the 60,000 characters allowed by firestore.rules. */
        const val MAX_BYTES = 44_000
        private val QUALITIES = listOf(85, 70, 55, 40, 25)
    }
}
