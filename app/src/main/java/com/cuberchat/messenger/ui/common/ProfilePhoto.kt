package com.cuberchat.messenger.ui.common

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.Base64

private const val MAX_SIDE_PX = 1024

/** Decodes a base64 profile photo; null if there is none or it is unusable. */
@Composable
fun rememberProfilePhoto(photo: String?): ImageBitmap? = remember(photo) { photo?.let(::decodeProfilePhoto) }

/** Contacts choose their own photo, so the size is checked before any pixels are allocated. */
internal fun decodeProfilePhoto(photo: String): ImageBitmap? = runCatching {
    val bytes = Base64.getDecoder().decode(photo)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..MAX_SIDE_PX || bounds.outHeight !in 1..MAX_SIDE_PX) return null
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()
