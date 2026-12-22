package com.cuberchat.messenger.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.model.SystemEvents
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Decides who may see this user's active status, so strangers must never qualify by writing or calling first. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RepliedPeersTest {
    @Test
    fun `only people this user wrote to, called or answered count`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        suspend fun add(peer: String, outgoing: Boolean, kind: MessageKind, text: String) {
            db.conversationDao().insertIfAbsent(ConversationEntity(peer, peer, timerSeconds = 0))
            db.messageDao().insert(MessageEntity("$peer-m", peer, "x", outgoing, kind, text, 1, MessageStatus.READ, null, 0))
        }
        add("wrote", true, MessageKind.PHOTO, "")
        add("called", false, MessageKind.SYSTEM, SystemEvents.call(video = false, outgoing = true, durationSeconds = null))
        add("answered", false, MessageKind.SYSTEM, SystemEvents.call(video = true, outgoing = false, durationSeconds = 9))
        add("missed", false, MessageKind.SYSTEM, SystemEvents.call(video = false, outgoing = false, durationSeconds = null))
        add("stranger", false, MessageKind.TEXT, "call:a:o:5")
        add("timer", false, MessageKind.SYSTEM, SystemEvents.timerSetByPeer(30))

        assertEquals(setOf("wrote", "called", "answered"), db.messageDao().observeRepliedPeers().first().toSet())
        db.close()
    }
}
