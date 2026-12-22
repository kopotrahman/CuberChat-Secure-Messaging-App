package com.cuberchat.messenger.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

/** Bulk reads and writes for copying whole conversations between two databases. */
@Dao
interface CopyDao {
    @Query("SELECT * FROM contacts WHERE uid IN (:peers) ORDER BY uid")
    suspend fun contacts(peers: Collection<String>): List<ContactEntity>

    @Query("SELECT * FROM conversations WHERE peerId IN (:peers) ORDER BY id")
    suspend fun conversations(peers: Collection<String>): List<ConversationEntity>

    @Query(
        """
        SELECT * FROM messages
        WHERE conversationId IN (SELECT id FROM conversations WHERE peerId IN (:peers))
          AND (expiresAt IS NULL OR expiresAt > :now)
        ORDER BY id
        """,
    )
    suspend fun messages(peers: Collection<String>, now: Long): List<MessageEntity>

    @Query("SELECT id FROM messages WHERE conversationId IN (SELECT id FROM conversations WHERE peerId IN (:peers))")
    suspend fun messageIds(peers: Collection<String>): List<String>

    @Query("SELECT messageId FROM attachments")
    suspend fun attachmentIds(): List<String>

    @Query("SELECT uid FROM contacts WHERE email IN (:emails)")
    suspend fun peersWithEmails(emails: Collection<String>): List<String>

    @Upsert suspend fun putContacts(contacts: List<ContactEntity>)

    @Upsert suspend fun putConversations(conversations: List<ConversationEntity>)

    /** Updates in place: replacing a row would cascade to its attachment. */
    @Upsert suspend fun putMessages(messages: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteMessages(ids: Collection<String>)

    @Query("DELETE FROM conversations WHERE peerId IN (:peers)")
    suspend fun deleteConversations(peers: Collection<String>)

    @Query("DELETE FROM contacts WHERE uid IN (:peers)")
    suspend fun deleteContacts(peers: Collection<String>)
}
