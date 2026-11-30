package com.cuberchat.messenger.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY displayName COLLATE NOCASE")
    fun observeAll(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE uid = :uid")
    fun observe(uid: String): Flow<ContactEntity?>

    @Query("SELECT * FROM contacts WHERE uid = :uid")
    suspend fun get(uid: String): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(contact: ContactEntity)

    @Query("UPDATE contacts SET email = :email, displayName = :displayName WHERE uid = :uid")
    suspend fun updateProfile(uid: String, email: String, displayName: String)

    /** Any key change invalidates a previous verification. */
    @Query("UPDATE contacts SET publicKey = :publicKey, verified = 0 WHERE uid = :uid")
    suspend fun replaceKey(uid: String, publicKey: String)

    @Query("UPDATE contacts SET verified = :verified WHERE uid = :uid")
    suspend fun setVerified(uid: String, verified: Boolean)
}
