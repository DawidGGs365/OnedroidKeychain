package com.dawidggs.onedroidkeychain.util.authenticator

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TotpDao {

    @Query("SELECT * FROM totp_entries ORDER BY issuer ASC, account_name ASC")
    fun observeAll(): Flow<List<TotpEntry>>

    @Query("SELECT * FROM totp_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TotpEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: TotpEntry): Long

    @Update
    suspend fun update(entry: TotpEntry)

    @Delete
    suspend fun delete(entry: TotpEntry)

    @Query("DELETE FROM totp_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM totp_entries")
    suspend fun getAll(): List<TotpEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<TotpEntry>)

    @Query("DELETE FROM totp_entries")
    suspend fun deleteAll()
}

// NOTE: appended by fix script - deleteAll support for TOTP CSV import (non-merge mode)
