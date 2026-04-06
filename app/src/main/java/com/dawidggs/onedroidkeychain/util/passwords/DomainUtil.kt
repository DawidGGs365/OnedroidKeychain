package com.dawidggs.onedroidkeychain.util.passwords

import androidx.core.net.toUri
import com.dawidggs.onedroidkeychain.util.passwords.EntryGroup
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry

object DomainUtil {

    // ─── Domain helpers ───────────────────────────────────────────────────────

    /**
     * Extracts the registrable root domain from a URL string.
     *
     * Examples:
     *   "https://my.facebook.com/foo"   →  "facebook.com"
     *   "http://accounts.google.com"    →  "google.com"
     *   "192.168.1.1"                   →  "192.168.1.1"  (IP kept as-is)
     *   ""  / null URL                  →  null
     */
    fun extractRootDomain(url: String): String? {
        if (url.isBlank()) return null
        return runCatching {
            val clean = url.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
            val host = clean
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .lowercase()
                .trim()
            if (host.isBlank()) return null
            // IP address – return as-is (strip port if present)
            val hostNoPort = host.substringBefore(':')
            if (hostNoPort.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))) return hostNoPort
            // Registrable domain = last two labels
            val parts = hostNoPort.split('.')
            if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
            else hostNoPort
        }.getOrNull()
    }

    /**
     * Derives a URL the user can visit to change their password.
     * If the entry URL already starts with a scheme it is used as-is (trimmed
     * to origin); otherwise "https://" is prepended.
     */
    fun changePasswordUrl(url: String): String {
        if (url.isBlank()) return ""
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            val uri = trimmed.toUri()
            "${uri.scheme}://${uri.host}"
        } else {
            "https://$trimmed"
        }
    }

    // ─── Grouping ─────────────────────────────────────────────────────────────

    /**
     * Converts a flat entry list into a grouped list for display.
     *
     * Rules:
     * 1. Entries with no usable URL → always [EntryGroup.Single].
     * 2. Entries whose root domain is unique in the list → [EntryGroup.Single].
     * 3. Multiple entries sharing the same root domain:
     *    a. All have identical username + password → [EntryGroup.Collapsed]
     *       (shown as one card; detail sheet lists all URLs).
     *    b. At least two distinct credential pairs  → [EntryGroup.Multi]
     *       (group card navigating to GroupDetailScreen).
     *
     * The resulting list is sorted: favorites first (Singles/Collapsed),
     * then alphabetically by title/domain.
     */
    fun computeGroups(entries: List<PasswordEntry>): List<EntryGroup> {
        val result = mutableListOf<EntryGroup>()

        val withDomain    = entries.filter { extractRootDomain(it.url) != null }
        val withoutDomain = entries.filter { extractRootDomain(it.url) == null }

        withDomain
            .groupBy { extractRootDomain(it.url)!! }
            .forEach { (domain, domainEntries) ->
                when {
                    domainEntries.size == 1 ->
                        result.add(EntryGroup.Single(domainEntries.first()))

                    domainEntries.map { it.username to it.password }.toSet().size == 1 ->
                        result.add(EntryGroup.Collapsed(domainEntries.first(), domainEntries))

                    else ->
                        result.add(EntryGroup.Multi(domain, domainEntries))
                }
            }

        withoutDomain.forEach { result.add(EntryGroup.Single(it)) }

        return result.sortedWith(
            compareByDescending<EntryGroup> { group ->
                when (group) {
                    is EntryGroup.Single    -> if (group.entry.isFavorite) 1 else 0
                    is EntryGroup.Collapsed -> if (group.representative.isFavorite) 1 else 0
                    is EntryGroup.Multi     -> 0
                }
            }.thenBy { group ->
                when (group) {
                    is EntryGroup.Single    -> group.entry.title.lowercase()
                    is EntryGroup.Collapsed -> group.representative.title.lowercase()
                    is EntryGroup.Multi     -> group.domain.lowercase()
                }
            }
        )
    }
}
