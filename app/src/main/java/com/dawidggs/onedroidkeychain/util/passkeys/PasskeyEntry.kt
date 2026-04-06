package com.dawidggs.onedroidkeychain.util.passkeys

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Stores passkey (FIDO2/WebAuthn) credential metadata.
 *
 * The private key is NOT stored here — it lives in the Android Keystore under the alias
 * "passkey_<credentialId>". This table holds the public key (COSE-encoded) and all the
 * metadata needed for the CredentialProviderService to show / use the credential.
 */
@Entity(tableName = "passkey_entries")
data class PasskeyEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    /** Relying-party identifier, e.g. "example.com" */
    @ColumnInfo(name = "rp_id")
    val rpId: String,

    /** Human-readable relying-party name, e.g. "Example Site" */
    @ColumnInfo(name = "rp_name")
    val rpName: String,

    /** Base64url-encoded 16-byte random credential ID */
    @ColumnInfo(name = "credential_id")
    val credentialId: String,

    /** Base64url-encoded user handle (opaque ID assigned by the RP) */
    @ColumnInfo(name = "user_handle")
    val userHandle: String,

    /** Human-readable username / email */
    @ColumnInfo(name = "username")
    val username: String,

    /** Human-readable display name */
    @ColumnInfo(name = "display_name")
    val displayName: String,

    /** Base64-encoded COSE_Key structure (EC P-256 public key) */
    @ColumnInfo(name = "public_key_cose")
    val publicKeyCose: String,

    /**
     * Monotonically increasing signature counter. Incremented on every "get" assertion.
     * Some RPs use this to detect cloned authenticators.
     */
    @ColumnInfo(name = "sign_count")
    val signCount: Long = 0L,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "last_used_at")
    val lastUsedAt: Long = 0L,

    /**
     * Comma-separated transport hints reported to the RP, e.g. "internal,hybrid".
     * "internal" means the authenticator is built into the device (platform authenticator).
     */
    @ColumnInfo(name = "transports")
    val transports: String = "internal"
)
