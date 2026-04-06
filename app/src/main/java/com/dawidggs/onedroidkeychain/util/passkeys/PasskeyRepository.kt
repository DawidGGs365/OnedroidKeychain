package com.dawidggs.onedroidkeychain.util.passkeys

import kotlinx.coroutines.flow.Flow

class PasskeyRepository(private val dao: PasskeyDao) {

    fun observeAll(): Flow<List<PasskeyEntry>> = dao.observeAll()

    suspend fun getByRpId(rpId: String): List<PasskeyEntry> = dao.getByRpId(rpId)

    suspend fun getByCredentialId(credentialId: String): PasskeyEntry? =
        dao.getByCredentialId(credentialId)

    suspend fun getById(id: Long): PasskeyEntry? = dao.getById(id)

    suspend fun getAll(): List<PasskeyEntry> = dao.getAll()

    suspend fun save(entry: PasskeyEntry): Long = dao.insert(entry)

    suspend fun delete(entry: PasskeyEntry) = dao.delete(entry)

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun updateSignCount(credentialId: String, signCount: Long) =
        dao.updateSignCount(credentialId, signCount, System.currentTimeMillis())
}
