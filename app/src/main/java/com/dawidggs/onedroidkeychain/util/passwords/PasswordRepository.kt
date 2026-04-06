package com.dawidggs.onedroidkeychain.util.passwords

import kotlinx.coroutines.flow.Flow

class PasswordRepository(private val dao: PasswordDao) {

    // ─── Autofill queries ─────────────────────────────────────────────────────

    /**
     * Returns entries matching [webDomain] or [packageName] for autofill fill suggestions.
     *
     * Priority:
     *  1. If [webDomain] is provided, match by root domain (e.g. "google.com").
     *     Entries with no URL fall back to a title-contains-SLD heuristic.
     *  2. Otherwise if [packageName] is provided, strip common prefixes and match
     *     by the first meaningful package token against URL and title.
     *  3. If neither is provided, returns an empty list.
     */
    suspend fun getForAutofill(webDomain: String?, packageName: String?): List<PasswordEntry> {
        val rootDomain = webDomain?.let { DomainUtil.extractRootDomain(it) }
        return when {
            rootDomain != null -> dao.getAll().filter { entry ->
                if (entry.url.isNotBlank()) {
                    DomainUtil.extractRootDomain(entry.url) == rootDomain
                } else {
                    // No URL stored — heuristic: title contains the second-level domain
                    // (e.g. rootDomain = "google.com" → sld = "google")
                    val sld = rootDomain.substringBefore('.')
                    entry.title.contains(sld, ignoreCase = true)
                }
            }
            packageName != null -> {
                val pkgToken = packageName
                    .removePrefix("com.").removePrefix("org.").removePrefix("net.")
                    .substringBefore('.')
                    .lowercase()
                dao.getAll().filter { entry ->
                    entry.url.contains(pkgToken, ignoreCase = true) ||
                    entry.title.contains(pkgToken, ignoreCase = true)
                }
            }
            else -> emptyList()
        }
    }

    /**
     * Returns entries whose stored URL matches [webDomain] exactly by root domain.
     *
     * Intentionally stricter than [getForAutofill]: no SLD-title heuristic and no
     * package-name fallback. Used by the save/update flow where a loose match could
     * propose updating the wrong entry.
     */
    suspend fun getByRootDomain(webDomain: String?): List<PasswordEntry> {
        val rootDomain = webDomain?.let { DomainUtil.extractRootDomain(it) }
            ?: return emptyList()
        return dao.getAll().filter { entry ->
            DomainUtil.extractRootDomain(entry.url) == rootDomain
        }
    }

    fun observeAll(): Flow<List<PasswordEntry>> = dao.observeAll()

    fun search(query: String): Flow<List<PasswordEntry>> =
        if (query.isBlank()) dao.observeAll() else dao.search(query)

    fun observeCategories(): Flow<List<String>> = dao.observeCategories()

    suspend fun getById(id: Long): PasswordEntry? = dao.getById(id)

    suspend fun save(entry: PasswordEntry): Long {
        return if (entry.id == 0L) {
            dao.insert(entry.copy(
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            ))
        } else {
            dao.update(entry.copy(updatedAt = System.currentTimeMillis()))
            entry.id
        }
    }

    suspend fun delete(entry: PasswordEntry) = dao.delete(entry)
    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun getAll(): List<PasswordEntry> = dao.getAll()
    suspend fun deleteAll() = dao.deleteAll()
    suspend fun insertAll(entries: List<PasswordEntry>) = dao.insertAll(entries)

    suspend fun toggleFavorite(entry: PasswordEntry) =
        dao.update(entry.copy(isFavorite = !entry.isFavorite, updatedAt = System.currentTimeMillis()))
}
