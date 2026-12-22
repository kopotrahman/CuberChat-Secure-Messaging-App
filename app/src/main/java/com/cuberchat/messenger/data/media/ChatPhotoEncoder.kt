package com.cuberchat.messenger.data.media

import android.content.Context
import android.net.Uri
import com.cuberchat.messenger.domain.model.AttachmentLimits
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.Draft
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shrinks a picked picture until it fits in one encrypted message. */
class ChatPhotoEncoder @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** @throws DomainError.InvalidImage if [uri] is not a readable picture. */
    suspend fun encode(uri: Uri): Draft.Photo = withContext(Dispatchers.IO) {
        try {
            val jpeg = LONG_SIDES_PX.firstNotNullOfOrNull { side ->
                val bitmap = PictureDecoder.decode(context, uri) { width, height -> side.toFloat() / max(width, height) }
                PictureDecoder.jpeg(bitmap, QUALITIES, AttachmentLimits.MAX_BYTES)
            }
            Draft.Photo(checkNotNull(jpeg) { "Picture does not fit" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw DomainError.InvalidImage(e)
        }
    }

    private companion object {
        val LONG_SIDES_PX = listOf(1600, 1200, 800)
        val QUALITIES = listOf(85, 75, 60)
    }
}
