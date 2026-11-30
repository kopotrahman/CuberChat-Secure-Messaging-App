package com.cuberchat.messenger.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.cuberchat.messenger.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow

/**
 * Every read query filters `expiresAt IS NULL OR expiresAt > :now`, so an
 * expired message is invisible even before the purge job deletes it.
 */
@Dao
interface MessageDao {
    @Query(
        """
        SELECT * FROM messages
        WHERE conversationId = :conversationId AND (expiresAt IS NULL OR expiresAt > :now)
        ORDER BY sentAt ASC
        """,
    )
    fun observeConversation(conversationId: String, now: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id AND (expiresAt IS NULL OR expiresAt > :now)")
    suspend fun get(id: String, now: Long): MessageEntity?

    /** @return -1 if a message with this ID already exists (duplicate delivery). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: MessageEntity): Long

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun setStatus(id: String, status: MessageStatus)

    @Query(
        """
        SELECT id FROM messages
        WHERE conversationId = :conversationId AND outgoing = 0 AND kind = 'TEXT'
          AND status = 'DELIVERED' AND (expiresAt IS NULL OR expiresAt > :now)
        """,
    )
    suspend fun unreadIncomingIds(conversationId: String, now: Long): List<String>

    @Query("UPDATE messages SET status = 'READ' WHERE id IN (:ids)")
    suspend fun markRead(ids: List<String>)

    /** Writes that never got a server ack before the app stopped. */
    @Query("UPDATE messages SET status = 'FAILED' WHERE status = 'PENDING'")
    suspend fun failInterruptedSends(): Int

    @Query("DELETE FROM messages WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun deleteExpired(now: Long): Int
}
