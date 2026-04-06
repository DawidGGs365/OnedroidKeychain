package com.dawidggs.onedroidkeychain.util.security

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.dawidggs.onedroidkeychain.compat.BiometricKeyCompat
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Central cryptography manager.
 *
 * DATABASE KEY DERIVATION (install-binding):
 * ───────────────────────────────────────────
 * The SQLCipher database password is derived via PBKDF2 from:
 *   input = masterPassword + ":" + installId + ":" + appSignatureHash
 *
 * BIOMETRIC UNLOCK:
 * ─────────────────
 * The master password is encrypted with an AES-256-GCM key stored in the
 * Android Keystore and bound to strong biometric authentication.
 * On biometric success the OS hands back an authenticated Cipher which is
 * used to decrypt the master password – the plaintext never leaves memory.
 */
object CryptoManager {

    private const val PBKDF2_ALGORITHM  = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 310_000
    private const val PBKDF2_KEY_LENGTH = 256

    private const val DB_DOMAIN = "com.dawidggs.onedroidkeychain.db.v1"

    // Keystore alias for the biometric-bound key
    private const val BIOMETRIC_KEY_ALIAS = "onedroid_keychain_biometric_key"
    private const val ANDROID_KEYSTORE    = "AndroidKeyStore"
    private const val AES_GCM_NOPADDING  = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH     = 128 // bits

    // ─── Master Password ────────────────────────────────────────────────────

    fun generateSalt(): String {
        val salt = ByteArray(32)
        java.security.SecureRandom().nextBytes(salt)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    fun hashMasterPassword(password: String, saltB64: String): String {
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
        val hash = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    fun verifyMasterPassword(password: String, saltB64: String, storedHash: String): Boolean {
        val computed = hashMasterPassword(password, saltB64)
        return MessageDigest.isEqual(
            Base64.decode(computed, Base64.NO_WRAP),
            Base64.decode(storedHash, Base64.NO_WRAP)
        )
    }

    // ─── Database Key Derivation ─────────────────────────────────────────────

    fun deriveDatabaseKey(masterPassword: String, installId: String, appSignatureHash: String): String {
        val combined   = "$masterPassword:$installId:$appSignatureHash:$DB_DOMAIN"
        val saltSource = "vault_salt_$installId"
        val salt       = MessageDigest.getInstance("SHA-256").digest(saltSource.toByteArray())
        val spec       = PBEKeySpec(combined.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH)
        val factory    = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
        val keyBytes   = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return keyBytes.joinToString("") { "%02x".format(it) }
    }

    fun formatKeyForDisplay(hexKey: String): String = hexKey.chunked(8).joinToString("-")

    // ─── Biometric Key (Android Keystore) ────────────────────────────────────

    /**
     * Creates (or returns existing) a biometric-bound AES-256-GCM key in the
     * Android Keystore. The key is only usable after a successful strong biometric
     * authentication in the same process.
     */
    private fun getOrCreateBiometricKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        ks.getKey(BIOMETRIC_KEY_ALIAS, null)?.let { return it as SecretKey }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        keyGen.init(
            BiometricKeyCompat.applyUserAuthParams(
                KeyGenParameterSpec.Builder(
                    BIOMETRIC_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .setInvalidatedByBiometricEnrollment(true)
            ).build()
        )
        return keyGen.generateKey()
    }

    /**
     * Returns a Cipher ready for encryption, to be passed to BiometricPrompt as
     * CryptoObject. The OS will authenticate it before allowing use.
     */
    fun getBiometricEncryptCipher(): Cipher {
        val key    = getOrCreateBiometricKey()
        val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher
    }

    /**
     * Returns a Cipher ready for decryption given the IV stored alongside the
     * ciphertext. Pass this to BiometricPrompt as CryptoObject.
     */
    fun getBiometricDecryptCipher(iv: ByteArray): Cipher {
        val ks  = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = ks.getKey(BIOMETRIC_KEY_ALIAS, null) as? SecretKey
            ?: error("Biometric key not found — call storeMasterPasswordForBiometric first")
        val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        return cipher
    }

    /**
     * Encrypts the master password with the authenticated cipher and returns
     * Pair(ciphertext, iv) both as Base64 strings.
     */
    fun encryptMasterPassword(masterPassword: String, authenticatedCipher: Cipher): Pair<String, String> {
        val ciphertext = authenticatedCipher.doFinal(masterPassword.toByteArray(Charsets.UTF_8))
        val iv         = authenticatedCipher.iv
        return Base64.encodeToString(ciphertext, Base64.NO_WRAP) to
               Base64.encodeToString(iv,         Base64.NO_WRAP)
    }

    /**
     * Decrypts the master password using the authenticated cipher.
     */
    fun decryptMasterPassword(ciphertextB64: String, authenticatedCipher: Cipher): String {
        val ciphertext = Base64.decode(ciphertextB64, Base64.NO_WRAP)
        val plaintext  = authenticatedCipher.doFinal(ciphertext)
        return String(plaintext, Charsets.UTF_8)
    }

    /**
     * Returns true if the biometric Keystore key exists (i.e. biometric data was stored).
     */
    fun hasBiometricKey(): Boolean = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        ks.containsAlias(BIOMETRIC_KEY_ALIAS)
    }.getOrDefault(false)

    /**
     * Deletes the biometric Keystore key (e.g. when the user disables biometric unlock).
     */
    fun deleteBiometricKey() = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (ks.containsAlias(BIOMETRIC_KEY_ALIAS)) ks.deleteEntry(BIOMETRIC_KEY_ALIAS)
    }

    // ─── App Signature ───────────────────────────────────────────────────────

    @Suppress("DEPRECATION")
    fun getAppSignatureHash(context: Context): String {
        return try {
            val packageInfo = context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
            )
            val signatures    = packageInfo.signingInfo?.apkContentsSigners ?: emptyArray()
            val signatureBytes = signatures.firstOrNull()?.toByteArray() ?: ByteArray(0)
            val digest        = MessageDigest.getInstance("SHA-256").digest(signatureBytes)
            Base64.encodeToString(digest, Base64.NO_WRAP)
        } catch (e: Exception) {
            "unknown_signature"
        }
    }
}
