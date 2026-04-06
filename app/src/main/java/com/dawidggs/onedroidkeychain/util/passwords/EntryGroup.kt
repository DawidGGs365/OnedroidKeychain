package com.dawidggs.onedroidkeychain.util.passwords

/**
 * Represents one visual row in the password list after URL-based grouping.
 *
 * [Single]    – a standalone entry (no URL, or unique domain).
 * [Collapsed] – multiple entries that share the same root domain **and** the
 *               same username + password (e.g. my.facebook.com and
 *               m.facebook.com with identical credentials).  Displayed as one
 *               card; the detail sheet lists all stored URLs.
 * [Multi]     – multiple entries that share the same root domain but have
 *               **different** credentials.  Displayed as a group card that
 *               navigates to a full-screen account list on tap.
 */
sealed class EntryGroup {

    data class Single(val entry: PasswordEntry) : EntryGroup()

    data class Collapsed(
        val representative: PasswordEntry,   // shown on the list card
        val entries: List<PasswordEntry>     // all entries in the group (≥ 2)
    ) : EntryGroup()

    data class Multi(
        val domain: String,
        val entries: List<PasswordEntry>     // all entries in the group (≥ 2)
    ) : EntryGroup()
}
