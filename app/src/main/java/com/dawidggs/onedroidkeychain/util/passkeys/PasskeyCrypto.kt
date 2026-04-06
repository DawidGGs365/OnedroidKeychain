package com.dawidggs.onedroidkeychain.util.passkeys

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec

/**
 * Cryptographic helpers for the WebAuthn / FIDO2 passkey provider.
 *
 * Key design:
 *  - EC P-256 (prime256v1) key pairs are generated inside the Android Keystore
 *  - Key alias: KEYSTORE_PREFIX + credentialId  (base64url-encoded credential ID)
 *  - The COSE_Key (public key) is stored in the encrypted SQLCipher DB
 *  - Private keys never leave the Keystore
 */
object PasskeyCrypto {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEYSTORE_PREFIX   = "passkey_"
    private const val EC_CURVE          = "secp256r1"    // P-256

    // ─── Key Management ───────────────────────────────────────────────────────

    /**
     * Generates a new EC P-256 key pair in the Android Keystore.
     * @return alias used to retrieve the key later
     */
    fun generateKeyPair(credentialId: String): ECPublicKey {
        val alias = keystoreAlias(credentialId)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_SIGN
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec(EC_CURVE))
            .setDigests(KeyProperties.DIGEST_SHA256)
            // App-layer auth (master password + optional biometric) is sufficient;
            // we don't bind to Keystore-level user auth to avoid timeout issues.
            .setUserAuthenticationRequired(false)
            .build()

        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
        generator.initialize(spec)
        val pair = generator.generateKeyPair()
        return pair.public as ECPublicKey
    }

    /**
     * Deletes the Keystore key associated with [credentialId].
     * Called when the user removes a passkey from the vault.
     */
    fun deleteKey(credentialId: String) {
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            ks.deleteEntry(keystoreAlias(credentialId))
        }
    }

    fun keystoreAlias(credentialId: String): String = "$KEYSTORE_PREFIX$credentialId"

    // ─── Signing ──────────────────────────────────────────────────────────────

    /**
     * Signs [data] with the EC P-256 key identified by [credentialId].
     * Returns the DER-encoded ECDSA signature (r||s in DER form as produced by Java).
     */
    fun sign(credentialId: String, data: ByteArray): ByteArray {
        val ks    = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val entry = ks.getEntry(keystoreAlias(credentialId), null) as KeyStore.PrivateKeyEntry
        val sig   = java.security.Signature.getInstance("SHA256withECDSA")
        sig.initSign(entry.privateKey)
        sig.update(data)
        return sig.sign()  // DER-encoded
    }

    // ─── Credential ID ────────────────────────────────────────────────────────

    /** Generates a random 16-byte credential ID and returns it base64url-encoded. */
    fun generateCredentialId(): String {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun decodeBase64Url(s: String): ByteArray =
        Base64.decode(s, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun encodeBase64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    // ─── Authenticator Data ───────────────────────────────────────────────────

    /**
     * Builds the authenticatorData binary structure (§6.1 of the WebAuthn spec).
     *
     * Layout:
     *   [0..31]  rpIdHash      – SHA-256 of rpId
     *   [32]     flags         – UP=0x01, UV=0x04, AT=0x40 (for create), BE=0x08
     *   [33..36] signCount     – 4-byte big-endian
     *   [37..]   attestedCredentialData (only for create):
     *              AAGUID (16 bytes of zeros — "none" attestation)
     *              credIdLen  (2 bytes big-endian)
     *              credId     (variable)
     *              COSE key   (variable)
     */
    fun buildAuthDataCreate(
        rpId:         String,
        credentialId: ByteArray,
        cosePublicKey: ByteArray
    ): ByteArray {
        val rpIdHash  = sha256(rpId.toByteArray())
        val flags     = (0x01 or 0x04 or 0x40 or 0x08).toByte()  // UP | UV | AT | BE
        val signCount = ByteArray(4)                       // 0 on creation
        val aaguid    = ByteArray(16)                      // all-zeros
        val credIdLen = ByteBuffer.allocate(2).putShort(credentialId.size.toShort()).array()

        val flagsArr  = byteArrayOf(flags)
        return rpIdHash + flagsArr + signCount + aaguid + credIdLen + credentialId + cosePublicKey
    }

    fun buildAuthDataGet(
        rpId:      String,
        signCount: Long,
        userVerified: Boolean = true
    ): ByteArray {
        val rpIdHash   = sha256(rpId.toByteArray())
        val flags      = ((0x01) or (if (userVerified) 0x04 else 0x00) or 0x08).toByte()  // UP | UV | BE
        val countBytes = ByteBuffer.allocate(4).putInt(signCount.toInt()).array()
        return rpIdHash + byteArrayOf(flags) + countBytes
    }

    // ─── COSE Public Key ──────────────────────────────────────────────────────

    /**
     * Encodes an EC P-256 public key as a COSE_Key map (RFC 8152 §13.1.1).
     *
     * CBOR structure:
     *   {
     *     1: 2,    kty = EC2
     *     3: -7,   alg = ES256
     *    -1: 1,    crv = P-256
     *    -2: x,    x-coordinate (32 bytes)
     *    -3: y,    y-coordinate (32 bytes)
     *   }
     */
    fun encodeCosePublicKey(publicKey: ECPublicKey): ByteArray {
        val w = publicKey.w
        val x = w.affineX.toByteArray().let { it.dropWhile { b -> b == 0.toByte() }.toByteArray() }.padStart(32)
        val y = w.affineY.toByteArray().let { it.dropWhile { b -> b == 0.toByte() }.toByteArray() }.padStart(32)

        return cborMap(
            cborInt(1)  to cborInt(2),   // kty: EC2
            cborInt(3)  to cborInt(-7),  // alg: ES256
            cborInt(-1) to cborInt(1),   // crv: P-256
            cborInt(-2) to cborBytes(x), // x
            cborInt(-3) to cborBytes(y)  // y
        )
    }

    // ─── Attestation Object ───────────────────────────────────────────────────

    /**
     * Builds a "none" attestation object (CBOR map).
     *   { "fmt": "none", "attStmt": {}, "authData": authData }
     */
    fun buildAttestationObject(authData: ByteArray): ByteArray =
        cborMap(
            cborText("fmt")      to cborText("none"),
            cborText("attStmt")  to cborMap(),
            cborText("authData") to cborBytes(authData)
        )

    // ─── Client Data JSON ─────────────────────────────────────────────────────

    fun buildClientDataJson(type: String, challenge: String, origin: String): String =
        """{"type":"$type","challenge":"$challenge","origin":"$origin","crossOrigin":false}"""

    // ─── Utilities ────────────────────────────────────────────────────────────

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun ByteArray.padStart(size: Int): ByteArray {
        if (this.size >= size) return this
        return ByteArray(size - this.size) + this
    }

    // ─── Minimal CBOR Encoder ────────────────────────────────────────────────

    private fun cborInt(value: Int): ByteArray = when {
        value >= 0 && value <= 23        -> byteArrayOf(value.toByte())
        value >= 0 && value <= 0xFF      -> byteArrayOf(0x18, value.toByte())
        value >= 0                       -> byteArrayOf(0x19, (value shr 8).toByte(), value.toByte())
        value >= -24                     -> byteArrayOf((0x20 or (-value - 1)).toByte())
        value >= -0x100                  -> byteArrayOf(0x38, (-value - 1).toByte())
        else                             -> byteArrayOf(0x39,
            ((-value - 1) shr 8).toByte(), (-value - 1).toByte())
    }

    private fun cborBytes(data: ByteArray): ByteArray {
        val header = cborLengthHeader(0x40, data.size)
        return header + data
    }

    private fun cborText(text: String): ByteArray {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        return cborLengthHeader(0x60, utf8.size) + utf8
    }

    private fun cborMap(vararg pairs: Pair<ByteArray, ByteArray>): ByteArray {
        val header = cborLengthHeader(0xA0, pairs.size)
        return pairs.fold(header) { acc, (k, v) -> acc + k + v }
    }

    private fun cborLengthHeader(majorByte: Int, length: Int): ByteArray = when {
        length <= 23      -> byteArrayOf((majorByte or length).toByte())
        length <= 0xFF    -> byteArrayOf((majorByte or 0x18).toByte(), length.toByte())
        length <= 0xFFFF  -> byteArrayOf(
            (majorByte or 0x19).toByte(),
            (length shr 8).toByte(),
            length.toByte()
        )
        else              -> byteArrayOf(
            (majorByte or 0x1A).toByte(),
            (length shr 24).toByte(), (length shr 16).toByte(),
            (length shr 8).toByte(), length.toByte()
        )
    }

}
