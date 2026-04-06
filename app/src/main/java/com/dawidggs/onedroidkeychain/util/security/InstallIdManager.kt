@file:Suppress("DEPRECATION")

package com.dawidggs.onedroidkeychain.util.security

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.UUID
import androidx.core.content.edit

/**
 * Manages a cryptographically random install ID that is:
 * - Generated once on first launch
 * - Stored in EncryptedSharedPreferences (backed by Android Keystore)
 * - Tied to this specific app installation on this device
 * - NOT transferable: copying the SQLCipher DB to another device/install
 *   is useless because the DB key is derived using this ID, which cannot
 *   be extracted from the Keystore hardware.
 */
object InstallIdManager {

    private const val PREF_FILE = "vault_install_prefs"
    private const val KEY_INSTALL_ID = "install_id"
    private const val KEY_MASTER_HASH = "master_password_hash"
    private const val KEY_MASTER_SALT = "master_password_salt"
    private const val KEY_BIOMETRIC_ENABLED        = "biometric_enabled"
    private const val KEY_LOCK_ON_SCREEN_OFF        = "lock_on_screen_off"
    private const val KEY_BIOMETRIC_ENCRYPTED_PWD  = "biometric_encrypted_pwd"
    private const val KEY_BIOMETRIC_IV             = "biometric_iv"

    @Volatile
    private var cachedPrefs: android.content.SharedPreferences? = null

    private fun getPrefs(context: Context): android.content.SharedPreferences {
        cachedPrefs?.let { return it }
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            // Require device authentication to use the Keystore key on supported devices
            .setUserAuthenticationRequired(false) // keep false so app works pre-auth too
            .build()

        return EncryptedSharedPreferences.create(
            context,
            PREF_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        ).also { cachedPrefs = it }
    }

    /** Returns the stable install ID, creating it on first call. */
    fun getInstallId(context: Context): String {
        val prefs = getPrefs(context)
        var id = prefs.getString(KEY_INSTALL_ID, null)
        if (id == null) {
            id = UUID.randomUUID().toString()
            prefs.edit { putString(KEY_INSTALL_ID, id) }
        }
        return id
    }

    fun saveMasterHash(context: Context, hash: String, salt: String) {
        getPrefs(context).edit {
            putString(KEY_MASTER_HASH, hash)
                .putString(KEY_MASTER_SALT, salt)
        }
    }

    fun getMasterHash(context: Context): String? =
        getPrefs(context).getString(KEY_MASTER_HASH, null)

    fun getMasterSalt(context: Context): String? =
        getPrefs(context).getString(KEY_MASTER_SALT, null)

    fun hasMasterPassword(context: Context): Boolean =
        getMasterHash(context) != null

    fun setBiometricEnabled(context: Context, enabled: Boolean) =
        getPrefs(context).edit { putBoolean(KEY_BIOMETRIC_ENABLED, enabled) }

    fun isBiometricEnabled(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_BIOMETRIC_ENABLED, false)

    fun setLockOnScreenOff(context: Context, enabled: Boolean) =
        getPrefs(context).edit { putBoolean(KEY_LOCK_ON_SCREEN_OFF, enabled) }

    fun isLockOnScreenOff(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_LOCK_ON_SCREEN_OFF, true)

    /** Stores the biometric-encrypted master password and its IV. */
    fun saveBiometricCredentials(context: Context, encryptedPwd: String, iv: String) {
        getPrefs(context).edit {
            putString(KEY_BIOMETRIC_ENCRYPTED_PWD, encryptedPwd)
            putString(KEY_BIOMETRIC_IV, iv)
        }
    }

    /** Returns (encryptedPwd, iv) or null if not stored. */
    fun getBiometricCredentials(context: Context): Pair<String, String>? {
        val prefs = getPrefs(context)
        val enc   = prefs.getString(KEY_BIOMETRIC_ENCRYPTED_PWD, null) ?: return null
        val iv    = prefs.getString(KEY_BIOMETRIC_IV,            null) ?: return null
        return enc to iv
    }

    fun clearBiometricCredentials(context: Context) {
        getPrefs(context).edit {
            remove(KEY_BIOMETRIC_ENCRYPTED_PWD)
            remove(KEY_BIOMETRIC_IV)
        }
    }
}
