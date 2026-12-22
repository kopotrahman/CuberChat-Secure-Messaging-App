package com.cuberchat.messenger.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query(
        """
        SELECT c.id, c.peerId, c.timerSeconds,
               p.displayName AS peerName, p.verified AS peerVerified, p.photo AS peerPhoto,
               (SELECT MAX(m.sentAt) FROM messages m
                 WHERE m.conversationId = c.id AND (m.expiresAt IS NULL OR m.expiresAt > :now)) AS lastActivityAt,
               (SELECT COUNT(*) FROM messages m
                 WHERE m.conversationId = c.id AND m.outgoing = 0 AND m.kind != 'SYSTEM' AND m.status = 'DELIVERED'
                   AND (m.expiresAt IS NULL OR m.expiresAt > :now)) AS unreadCount
        FROM conversations c LEFT JOIN contacts p ON p.uid = c.peerId
        ORDER BY lastActivityAt IS NULL, lastActivityAt DESC
        """,
    )
    fun observeSummaries(now: Long): Flow<List<ConversationSummaryRow>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: String): ConversationEntity?

    @Query("SELECT timerSeconds FROM conversations WHERE id = :id")
    fun observeTimer(id: String): Flow<Long?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(conversation: ConversationEntity)

    @Query("UPDATE conversations SET timerSeconds = :seconds WHERE id = :id")
    suspend fun setTimer(id: String, seconds: Long)
}
