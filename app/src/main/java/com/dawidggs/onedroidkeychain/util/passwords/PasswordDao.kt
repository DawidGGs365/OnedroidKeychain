package com.dawidggs.onedroidkeychain.util.passwords

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PasswordDao {

    @Query("SELECT * FROM passwords ORDER BY is_favorite DESC, title ASC")
    fun observeAll(): Flow<List<PasswordEntry>>

    @Query("""
        SELECT * FROM passwords
        WHERE title LIKE '%' || :query || '%'
           OR username LIKE '%' || :query || '%'
           OR url LIKE '%' || :query || '%'
           OR category LIKE '%' || :query || '%'
        ORDER BY is_favorite DESC, title ASC
    """)
    fun search(query: String): Flow<List<PasswordEntry>>

    @Query("SELECT * FROM passwords WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PasswordEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: PasswordEntry): Long

    @Update
    suspend fun update(entry: PasswordEntry)

    @Delete
    suspend fun delete(entry: PasswordEntry)

    @Query("DELETE FROM passwords WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM passwords")
    suspend fun getAll(): List<PasswordEntry>

    @Query("DELETE FROM passwords")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<PasswordEntry>)

    @Query("SELECT DISTINCT category FROM passwords ORDER BY category ASC")
    fun observeCategories(): Flow<List<String>>

    // ─── Autofill queries ─────────────────────────────────────────────────────

    /**
     * Returns entries whose URL or title contains [domain].
     * Used by the autofill service to find matching credentials for a web domain
     * or app package name.
     */
    @Query("""
        SELECT * FROM passwords
        WHERE url   LIKE '%' || :domain || '%'
           OR title LIKE '%' || :domain || '%'
        ORDER BY updated_at DESC
        LIMIT 5
    """)
    suspend fun getByDomain(domain: String): List<PasswordEntry>

    /** Returns the [limit] most recently updated entries — fallback when no domain match. */
    @Query("SELECT * FROM passwords ORDER BY updated_at DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<PasswordEntry>
}
