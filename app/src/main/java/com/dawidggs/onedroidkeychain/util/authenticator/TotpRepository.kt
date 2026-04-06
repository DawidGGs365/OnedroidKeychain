package com.dawidggs.onedroidkeychain.util.authenticator

import kotlinx.coroutines.flow.Flow

class TotpRepository(private val dao: TotpDao) {

    fun observeAll(): Flow<List<TotpEntry>> = dao.observeAll()

    suspend fun getById(id: Long): TotpEntry? = dao.getById(id)

    suspend fun save(entry: TotpEntry): Long =
        if (entry.id == 0L) dao.insert(entry) else { dao.update(entry); entry.id }

    suspend fun delete(entry: TotpEntry) = dao.delete(entry)
    suspend fun deleteById(id: Long) = dao.deleteById(id)
    suspend fun getAll(): List<TotpEntry> = dao.getAll()
    suspend fun insertAll(entries: List<TotpEntry>) = dao.insertAll(entries)
    suspend fun deleteAll() = dao.deleteAll()
}
