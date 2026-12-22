package com.cuberchat.messenger.data.user

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.ui.common.decodeProfilePhoto
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfilePhotoTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val encoder = ProfilePhotoEncoder(context)

    private fun picture(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }

    private fun file(bytes: ByteArray): Uri = Uri.fromFile(File(context.cacheDir, "picked").apply { writeBytes(bytes) })

    private fun Bitmap.png() = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    @Test
    fun `a large picture becomes a small square that fits the rules`() = runTest {
        val photo = encoder.encode(file(picture(1600, 900).png()))
        assertTrue(photo.length <= 60_000)
        val decoded = checkNotNull(decodeProfilePhoto(photo))
        assertEquals(ProfilePhotoEncoder.SIZE_PX, decoded.width)
        assertEquals(ProfilePhotoEncoder.SIZE_PX, decoded.height)
    }

    @Test
    fun `an unreadable file is reported`() = runTest {
        val failure = runCatching { encoder.encode(file("not a picture".toByteArray())) }.exceptionOrNull()
        assertTrue(failure is DomainError.InvalidImage)
    }

    @Test
    fun `oversized or broken photos from contacts are ignored`() {
        assertNull(decodeProfilePhoto(Base64.getEncoder().encodeToString(picture(2000, 10).png())))
        assertNull(decodeProfilePhoto("%%%"))
    }
}
