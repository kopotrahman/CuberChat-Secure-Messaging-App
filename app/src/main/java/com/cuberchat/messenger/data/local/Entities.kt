package com.cuberchat.messenger.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey val uid: String,
    val email: String,
    val displayName: String,
    /** Cached identity public key (base64 Tink public keyset); null until fetched. */
    val publicKey: String?,
    /** Set when the user confirmed the safety number. Cleared whenever the key changes. */
    val verified: Boolean,
    @ColumnInfo(defaultValue = "") val about: String = "",
    /** Small base64 JPEG chosen by the contact. */
    val photo: String? = null,
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    /** Disappearing-message timer in seconds; 0 = off. */
    val timerSeconds: Long,
)

@Entity(
    tableName = "messages",
    indices = [Index("conversationId"), Index("expiresAt")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val senderId: String,
    val outgoing: Boolean,
    val kind: MessageKind,
    val text: String,
    val sentAt: Long,
    val status: MessageStatus,
    /** Epoch millis after which the message is hidden and purged; null = never. */
    val expiresAt: Long?,
    /** Timer that applied when sent; resent unchanged on retry. */
    val expiresInSeconds: Long,
)

/** The bytes of a photo or voice message. Kept apart so message lists stay light; deleted with its message. */
@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
class AttachmentEntity(
    @PrimaryKey val messageId: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val data: ByteArray,
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

/** Row for the chat list. Computed in SQL so expired messages never count. */
data class ConversationSummaryRow(
    val id: String,
    val peerId: String,
    val timerSeconds: Long,
    val peerName: String?,
    val peerVerified: Boolean?,
    val peerPhoto: String?,
    val lastActivityAt: Long?,
    val unreadCount: Int,
)
