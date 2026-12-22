package com.cuberchat.messenger.data.decoy

import androidx.room.withTransaction
import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.AttachmentEntity
import com.cuberchat.messenger.data.local.ContactEntity
import com.cuberchat.messenger.data.local.ConversationEntity
import com.cuberchat.messenger.data.local.MessageEntity
import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.vault.SettingKeys

/** Everything the decoy should show of the chosen conversations, apart from attachment bytes. */
data class DecoySnapshot(
    val contacts: List<ContactEntity>,
    val conversations: List<ConversationEntity>,
    val messages: List<MessageEntity>,
    val profile: List<SettingEntity>,
)

/**
 * Makes the decoy database hold exactly the chosen conversations. It writes
 * nothing that says they were copied, or that others exist.
 */
object DecoyCopier {
    private const val BATCH = 500
    private val PROFILE_KEYS = listOf(SettingKeys.PROFILE_NAME, SettingKeys.PROFILE_ABOUT, SettingKeys.PROFILE_PHOTO)

    suspend fun read(real: AppDatabase, shown: Set<String>, now: Long): DecoySnapshot {
        val dao = real.copyDao()
        return DecoySnapshot(
            contacts = dao.contacts(shown),
            conversations = dao.conversations(shown),
            // The decoy never finishes a send, so an unfinished one is shown as failed.
            messages = dao.messages(shown, now).map {
                if (it.status == MessageStatus.PENDING) it.copy(status = MessageStatus.FAILED) else it
            },
            profile = PROFILE_KEYS.mapNotNull { key -> real.settingsDao().get(key)?.let { SettingEntity(key, it) } },
        )
    }

    /** @param remove peers whose conversation and contact must disappear from the decoy. */
    suspend fun write(real: AppDatabase, decoy: AppDatabase, snapshot: DecoySnapshot, remove: Set<String>, now: Long) {
        val to = decoy.copyDao()
        val shown = snapshot.conversations.map { it.peerId }.toSet()
        decoy.withTransaction {
            val keep = snapshot.messages.mapTo(HashSet()) { it.id }
            to.messageIds(shown + remove).filterNot { it in keep }.chunked(BATCH).forEach { to.deleteMessages(it) }
            to.deleteConversations(remove)
            to.deleteContacts(remove)

            to.putContacts(snapshot.contacts)
            to.putConversations(snapshot.conversations)
            to.putMessages(snapshot.messages)
            snapshot.profile.forEach { decoy.settingsDao().put(it) }

            // One at a time: together they could be larger than the app's memory.
            val present = to.attachmentIds().toSet()
            snapshot.messages
                .filter { (it.kind == MessageKind.PHOTO || it.kind == MessageKind.VOICE) && it.id !in present }
                .forEach { message ->
                    real.messageDao().attachment(message.id, now)
                        ?.let { decoy.messageDao().insertAttachment(AttachmentEntity(message.id, it)) }
                }
        }
    }
}
