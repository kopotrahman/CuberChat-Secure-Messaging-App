package com.cuberchat.messenger.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.vault.FakeClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Expired messages must be invisible to every query, before and after the purge. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MessageExpiryTest {

    private lateinit var db: AppDatabase
    private val clock = FakeClock(time = 10_000_000L)
    private val conversation = "a_b"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun insert(id: String, expiresAt: Long?, outgoing: Boolean = false, status: MessageStatus = MessageStatus.DELIVERED) {
        db.messageDao().insert(
            MessageEntity(id, conversation, if (outgoing) "a" else "b", outgoing, MessageKind.TEXT, "text $id",
                sentAt = clock.now(), status = status, expiresAt = expiresAt, expiresInSeconds = 30),
        )
    }

    @Test
    fun `queries hide expired messages as the clock advances`() = runTest {
        insert("keep", expiresAt = null)
        insert("soon", expiresAt = clock.now() + 30_000)
        insert("later", expiresAt = clock.now() + 300_000)

        suspend fun visible() = db.messageDao().observeConversation(conversation, clock.now()).first().map { it.id }.toSet()

        assertEquals(setOf("keep", "soon", "later"), visible())
        clock.time += 30_000 // exactly at expiry: hidden
        assertEquals(setOf("keep", "later"), visible())
        clock.time += 300_000
        assertEquals(setOf("keep"), visible())
    }

    @Test
    fun `single lookups and unread ids also hide expired messages`() = runTest {
        insert("gone", expiresAt = clock.now() - 1)
        insert("live", expiresAt = clock.now() + 1_000)

        assertNull(db.messageDao().get("gone", clock.now()))
        assertEquals(listOf("live"), db.messageDao().unreadIncomingIds(conversation, clock.now()))
    }

    @Test
    fun `attachments expire and are deleted with their message`() = runTest {
        val expiresAt = clock.now() + 30_000
        db.messageDao().insertWithAttachment(
            MessageEntity("photo", conversation, "b", false, MessageKind.PHOTO, "", clock.now(), MessageStatus.DELIVERED, expiresAt, 30),
            byteArrayOf(7),
        )
        assertEquals(1, db.messageDao().attachment("photo", clock.now())?.size)
        assertEquals(listOf("photo"), db.messageDao().unreadIncomingIds(conversation, clock.now()))

        clock.time = expiresAt // hidden before any purge ran
        assertNull(db.messageDao().attachment("photo", clock.now()))
        db.messageDao().deleteExpired(clock.now())
        assertEquals(emptyList<String>(), db.copyDao().attachmentIds())
    }

    @Test
    fun `conversation summary ignores expired messages`() = runTest {
        db.conversationDao().insertIfAbsent(ConversationEntity(conversation, "b", timerSeconds = 30))
        insert("old", expiresAt = clock.now() - 1)
        insert("new", expiresAt = clock.now() + 60_000)

        val row = db.conversationDao().observeSummaries(clock.now()).first().single()
        assertEquals(1, row.unreadCount)
        clock.time += 60_000
        val later = db.conversationDao().observeSummaries(clock.now()).first().single()
        assertEquals(0, later.unreadCount)
        assertNull(later.lastActivityAt)
    }

    @Test
    fun `purge deletes only expired rows`() = runTest {
        insert("keep", expiresAt = null)
        insert("expired", expiresAt = clock.now() - 1)
        insert("future", expiresAt = clock.now() + 1)

        assertEquals(1, db.messageDao().deleteExpired(clock.now()))
        assertEquals(
            setOf("keep", "future"),
            db.messageDao().observeConversation(conversation, Long.MIN_VALUE).first().map { it.id }.toSet(),
        )
    }

    @Test
    fun `interrupted sends become failed`() = runTest {
        insert("p", expiresAt = null, outgoing = true, status = MessageStatus.PENDING)
        assertEquals(1, db.messageDao().failInterruptedSends())
        assertEquals(MessageStatus.FAILED, db.messageDao().get("p", clock.now())!!.status)
    }
}
