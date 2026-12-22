package com.cuberchat.messenger.ui.common

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.Base64

private const val MAX_PROFILE_SIDE_PX = 1024
private const val MAX_CHAT_PHOTO_SIDE_PX = 4096

/** Decodes a base64 profile photo; null if there is none or it is unusable. */
@Composable
fun rememberProfilePhoto(photo: String?): ImageBitmap? = remember(photo) { photo?.let(::decodeProfilePhoto) }

internal fun decodeProfilePhoto(photo: String): ImageBitmap? =
    runCatching { Base64.getDecoder().decode(photo) }.getOrNull()?.let { decodePicture(it, MAX_PROFILE_SIDE_PX) }

internal fun decodeChatPhoto(jpeg: ByteArray): ImageBitmap? = decodePicture(jpeg, MAX_CHAT_PHOTO_SIDE_PX)

/** Pictures come from other people, so the size is checked before any pixels are allocated. */
private fun decodePicture(bytes: ByteArray, maxSidePx: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..maxSidePx || bounds.outHeight !in 1..maxSidePx) return null
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()
