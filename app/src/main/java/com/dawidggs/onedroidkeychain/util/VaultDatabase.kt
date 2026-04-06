package com.dawidggs.onedroidkeychain.util

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dawidggs.onedroidkeychain.util.authenticator.TotpDao
import com.dawidggs.onedroidkeychain.util.authenticator.TotpEntry
import com.dawidggs.onedroidkeychain.util.passkeys.PasskeyDao
import com.dawidggs.onedroidkeychain.util.passkeys.PasskeyEntry
import com.dawidggs.onedroidkeychain.util.passwords.PasswordDao
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [PasswordEntry::class, TotpEntry::class, PasskeyEntry::class],
    version = 3,
    exportSchema = false
)
abstract class VaultDatabase : RoomDatabase() {

    abstract fun passwordDao(): PasswordDao
    abstract fun totpDao(): TotpDao
    abstract fun passkeyDao(): PasskeyDao

    companion object {
        private const val DB_NAME = "vault.db"

        @Volatile
        private var instance: VaultDatabase? = null

        /** Migration from v1 -> v2: adds totp_entries table. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `totp_entries` (
                        `id`           INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `issuer`       TEXT    NOT NULL,
                        `account_name` TEXT    NOT NULL,
                        `secret`       TEXT    NOT NULL,
                        `algorithm`    TEXT    NOT NULL DEFAULT 'SHA1',
                        `digits`       INTEGER NOT NULL DEFAULT 6,
                        `period`       INTEGER NOT NULL DEFAULT 30,
                        `created_at`   INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /** Migration from v2 -> v3: adds passkey_entries table. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `passkey_entries` (
                        `id`             INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `rp_id`          TEXT    NOT NULL,
                        `rp_name`        TEXT    NOT NULL,
                        `credential_id`  TEXT    NOT NULL,
                        `user_handle`    TEXT    NOT NULL,
                        `username`       TEXT    NOT NULL,
                        `display_name`   TEXT    NOT NULL,
                        `public_key_cose` TEXT   NOT NULL,
                        `sign_count`     INTEGER NOT NULL DEFAULT 0,
                        `created_at`     INTEGER NOT NULL,
                        `last_used_at`   INTEGER NOT NULL DEFAULT 0,
                        `transports`     TEXT    NOT NULL DEFAULT 'internal'
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Calling this with a different key than was used to create the DB will
         * result in a SQLiteException -- the correct way to handle a wrong password.
         *
         * This must be called after the user successfully authenticates.
         */
        fun open(context: Context, passphrase: String): VaultDatabase {
            val passphraseBytes = passphrase.toByteArray(Charsets.UTF_8)
            val factory = SupportOpenHelperFactory(passphraseBytes)

            return Room.databaseBuilder(
                context.applicationContext,
                VaultDatabase::class.java,
                DB_NAME
            )
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
                .also { instance = it }
        }

        fun getInstance(): VaultDatabase? = instance

        fun closeAndClear() {
            instance?.close()
            instance = null
        }

        fun isOpen() = instance?.isOpen == true

        /**
         * Re-encrypts the database in-place using SQLCipher's PRAGMA rekey.
         *
         * Unlike the previous drop-and-recreate approach, this is atomic at the
         * SQLCipher/WAL level: the database file is re-written with the new key
         * in a single operation, so there is no window where data could be lost
         * on a crash. The caller does NOT need to snapshot and re-insert data.
         *
         * After this call the instance is closed and must be re-opened with
         * [open] using [newPassphrase] before any DAO access.
         *
         * @throws IllegalStateException if the database is not currently open.
         */
        fun reEncrypt(context: Context, newPassphrase: String) {
            val supportDb = instance?.openHelper?.writableDatabase
                ?: throw IllegalStateException("VaultDatabase is not open -- call open() first")

            // PRAGMA rekey routes through SQLCipher's statement engine and rewrites
            // the entire database with the new key atomically. Single-quote the value
            // and escape any embedded single-quotes to prevent SQL injection.
            val escaped = newPassphrase.replace("'", "''")
            supportDb.execSQL("PRAGMA rekey = '$escaped'")

            // Discard the now-stale Room instance. The caller must call open() with
            // newPassphrase to obtain a fresh, usable instance.
            closeAndClear()
        }
    }
}
