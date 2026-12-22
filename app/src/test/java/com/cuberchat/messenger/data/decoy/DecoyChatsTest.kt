package com.cuberchat.messenger.data.decoy

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.ContactEntity
import com.cuberchat.messenger.data.local.ConversationEntity
import com.cuberchat.messenger.data.local.MessageEntity
import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.vault.DecoySeeder
import com.cuberchat.messenger.vault.FakeClock
import com.cuberchat.messenger.vault.SettingKeys
import com.cuberchat.messenger.vault.VaultManager
import com.cuberchat.messenger.vault.VaultSession
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The decoy must hold exactly the chosen conversations, and nothing about the others. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DecoyChatsTest {
    private val clock = FakeClock(time = 10_000_000L)
    private lateinit var real: AppDatabase
    private lateinit var decoy: AppDatabase
    private lateinit var chats: DecoyChats
    private val session = MutableStateFlow<VaultSession?>(null)
    private val photo = byteArrayOf(1, 2, 3)

    private fun database() =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    @Before
    fun setUp() {
        real = database()
        decoy = database()
        session.value = VaultSession(real, isDecoy = false, fileIndex = 0, payload = ByteArray(1))
        val vault = mockk<VaultManager> {
            every { session } returns this@DecoyChatsTest.session
            coEvery { withDecoyDatabase(any()) } coAnswers {
                firstArg<suspend (AppDatabase) -> Unit>().invoke(decoy)
                true
            }
        }
        chats = DecoyChats(vault, clock, TestScope())
    }

    @After
    fun tearDown() {
        real.close()
        decoy.close()
    }

    private suspend fun AppDatabase.addChat(peer: String, email: String = "$peer@example.org") {
        contactDao().insertIfAbsent(ContactEntity(peer, email, peer, publicKey = null, verified = false))
        conversationDao().insertIfAbsent(ConversationEntity("c_$peer", peer, timerSeconds = 0))
    }

    private suspend fun AppDatabase.addMessage(
        id: String,
        peer: String,
        expiresAt: Long? = null,
        status: MessageStatus = MessageStatus.READ,
        data: ByteArray? = null,
    ) = messageDao().insertWithAttachment(
        MessageEntity(id, "c_$peer", peer, outgoing = false, if (data == null) MessageKind.TEXT else MessageKind.PHOTO,
            "text $id", sentAt = clock.now(), status = status, expiresAt = expiresAt, expiresInSeconds = 0),
        data,
    )

    private suspend fun AppDatabase.messageIds(vararg peers: String) = copyDao().messageIds(peers.toList()).toSet()

    private suspend fun seed() {
        decoy.addChat("sample", DecoySeeder.SAMPLE_EMAILS.first())
        decoy.addMessage("s1", "sample")
        real.addChat("mum")
        real.addMessage("m1", "mum")
        real.addMessage("m2", "mum", data = photo)
        real.addMessage("expired", "mum", expiresAt = clock.now())
        real.addMessage("unsent", "mum", status = MessageStatus.PENDING)
        real.addChat("source")
        real.addMessage("secret", "source")
        real.settingsDao().put(SettingEntity(SettingKeys.PROFILE_NAME, "Me"))
    }

    @Test
    fun `only the chosen chat is copied and the samples disappear`() = runTest {
        seed()
        chats.setShown("mum", true)

        assertEquals(setOf("mum"), chats.observeShown().first())
        assertEquals(setOf("m1", "m2", "unsent"), decoy.messageIds("mum", "source", "sample"))
        assertArrayEquals(photo, decoy.messageDao().attachment("m2", clock.now()))
        assertEquals(MessageStatus.FAILED, decoy.messageDao().get("unsent", clock.now())?.status)
        assertNull(decoy.contactDao().get("source"))
        assertNull(decoy.contactDao().get("sample"))
        assertEquals("Me", decoy.settingsDao().get(SettingKeys.PROFILE_NAME))
        // Nothing in the decoy says that anything was chosen.
        listOf(SettingKeys.DECOY_LINK, SettingKeys.DECOY_SHOWN, SettingKeys.DECOY_COPIED).forEach {
            assertNull(decoy.settingsDao().get(it))
        }
    }

    @Test
    fun `hiding a chat again removes it at once with its photos`() = runTest {
        seed()
        chats.setShown("mum", true)
        chats.setShown("mum", false)

        assertTrue(decoy.messageIds("mum", "source", "sample").isEmpty())
        assertTrue(decoy.copyDao().attachmentIds().isEmpty())
        assertNull(decoy.contactDao().get("mum"))
        // The real chat is untouched.
        assertEquals(setOf("m1", "m2", "expired", "unsent"), real.messageIds("mum"))
    }

    @Test
    fun `messages gone from the real chat are removed from the copy`() = runTest {
        seed()
        real.addMessage("brief", "mum", expiresAt = clock.now() + 1_000)
        chats.setShown("mum", true)
        assertTrue("brief" in decoy.messageIds("mum"))

        clock.time += 1_000
        real.messageDao().deleteExpired(clock.now())
        chats.setShown("source", true)
        assertEquals(setOf("m1", "m2", "unsent"), decoy.messageIds("mum"))
    }

    @Test
    fun `the choice cannot be made from the decoy`() = runTest {
        session.value = VaultSession(decoy, isDecoy = true, fileIndex = 1, payload = ByteArray(1))
        val failure = runCatching { chats.setShown("mum", true) }.exceptionOrNull()
        assertTrue(failure is DomainError.VaultLocked)
        assertNull(decoy.settingsDao().get(SettingKeys.DECOY_SHOWN))
    }
}
