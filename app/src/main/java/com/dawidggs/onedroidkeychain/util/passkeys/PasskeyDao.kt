package com.dawidggs.onedroidkeychain.util.passkeys

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PasskeyDao {

    @Query("SELECT * FROM passkey_entries ORDER BY rp_name ASC, username ASC")
    fun observeAll(): Flow<List<PasskeyEntry>>

    @Query("SELECT * FROM passkey_entries WHERE rp_id = :rpId ORDER BY last_used_at DESC")
    suspend fun getByRpId(rpId: String): List<PasskeyEntry>

    @Query("SELECT * FROM passkey_entries WHERE credential_id = :credentialId LIMIT 1")
    suspend fun getByCredentialId(credentialId: String): PasskeyEntry?

    @Query("SELECT * FROM passkey_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PasskeyEntry?

    @Query("SELECT * FROM passkey_entries")
    suspend fun getAll(): List<PasskeyEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: PasskeyEntry): Long

    @Update
    suspend fun update(entry: PasskeyEntry)

    @Delete
    suspend fun delete(entry: PasskeyEntry)

    @Query("DELETE FROM passkey_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE passkey_entries SET sign_count = :signCount, last_used_at = :lastUsedAt WHERE credential_id = :credentialId")
    suspend fun updateSignCount(credentialId: String, signCount: Long, lastUsedAt: Long)
}
