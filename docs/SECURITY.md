# Security

This document describes the cryptographic design of Onedroid Keychain, the threat model it addresses, and its known limitations.

---

## Threat model

Onedroid Keychain is designed to protect against:

- **Device theft** — an attacker with physical access to a locked or powered-off device cannot read vault data without the master password.
- **Malicious app extraction** — a root-capable attacker that copies the database file cannot open it on another device or with a repackaged APK.
- **Biometric spoofing** — the biometric key is invalidated if new biometric data is enrolled on the device (OS-enforced).
- **Shoulder surfing** — passwords are hidden by default in all list and detail views.

It does **not** protect against:

- An attacker who has already unlocked the device (screen unlocked, vault open).
- OS-level compromise (rooted device with a custom keystore implementation).
- The user choosing a weak master password.

---

## Master password

The master password is **never stored in plaintext**. On first setup, a random 32-byte salt is generated and the password is hashed with PBKDF2:

```
algorithm  : PBKDF2WithHmacSHA256
iterations : 310 000
key length : 256 bits
salt       : 32 bytes (SecureRandom), stored in EncryptedSharedPreferences
```

On subsequent unlocks, the entered password is hashed with the stored salt and compared using `MessageDigest.isEqual()` (constant-time comparison) to prevent timing attacks.

---

## Database key derivation

The SQLCipher passphrase is **not** the master password. It is derived via a second PBKDF2 pass over a composite input:

```
input = masterPassword + ":" + installId + ":" + appSignatureHash + ":" + DB_DOMAIN
salt  = SHA-256("vault_salt_" + installId)

algorithm  : PBKDF2WithHmacSHA256
iterations : 310 000
key length : 256 bits
output     : 64-character hex string (used as SQLCipher passphrase)
```

### Why composite input?

| Component | Purpose |
|---|---|
| `masterPassword` | User secret |
| `installId` | Unique UUID generated on first install, stored in EncryptedSharedPreferences — binds the database to this installation |
| `appSignatureHash` | SHA-256 of the APK signing certificate — prevents a repackaged APK from opening the vault |
| `DB_DOMAIN` | Domain separation constant (`com.dawidggs.onedroidkeychain.db.v1`) |

This means the same master password on a different device, or the same APK file re-signed with a different key, produces a completely different database passphrase.

---

## Biometric unlock

The biometric flow uses an Android Keystore AES-256-GCM key bound to strong biometric authentication:

```
1. User enables biometric in Settings
   └── CryptoManager.getBiometricEncryptCipher()
         └── Keystore key generated with setUserAuthenticationRequired(true)
                                     setInvalidatedByBiometricEnrollment(true)
   └── BiometricPrompt authenticates the Cipher
   └── Cipher encrypts currentDerivedKey (the DB passphrase)
   └── (ciphertext, IV) stored in EncryptedSharedPreferences

2. User unlocks with biometric
   └── IV loaded from EncryptedSharedPreferences
   └── CryptoManager.getBiometricDecryptCipher(iv)
   └── BiometricPrompt authenticates the Cipher
   └── Cipher decrypts ciphertext → derivedKey in memory
   └── VaultDatabase.open(derivedKey)
```

The master password plaintext is **never** involved in biometric unlock after initial setup. The Keystore key is automatically invalidated (and biometric unlock disabled) if:
- The user adds a new fingerprint or face.
- The user changes the master password (biometric credentials are explicitly cleared in `changeMasterPassword()`).

---

## Storage

All sensitive persistent data is stored in **EncryptedSharedPreferences** (backed by `MasterKey` with AES256-GCM). This includes:

- Master password hash and salt
- Biometric ciphertext and IV
- Install ID

The SQLCipher database file is stored in the app's private data directory, inaccessible to other apps on non-rooted devices.

---

## Password change

Master password change is performed atomically using SQLCipher's `PRAGMA rekey`:

1. Current password is verified against the stored hash.
2. A new database key is derived using the new password.
3. `PRAGMA rekey` re-encrypts the database file in-place (atomic — no data loss on crash).
4. The new hash is saved to EncryptedSharedPreferences.
5. Biometric credentials are cleared — the user must re-enrol biometrics with the new password.

---

## Passkey private keys

Passkey private keys (EC P-256) are generated in and never leave the **Android Keystore**. The `passkey_entries` database table stores only:

- Credential ID (random 16-byte handle)
- Relying party metadata (rpId, rpName)
- User metadata (userHandle, username, displayName)
- COSE-encoded public key
- Signature counter

The Keystore alias for each credential is `passkey_<credentialId>`. When a passkey is deleted from the vault, `PasskeyCrypto.deleteKey(credentialId)` removes the Keystore entry as well.

---

## TOTP secrets

TOTP secrets are stored in the SQLCipher database (encrypted at rest). They are Base32-encoded strings and are only decoded in memory at the moment a code is generated. No TOTP secret is ever written to a log or exported except via explicit user action (CSV export).

---

## Backup exclusion

`res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml` exclude the database file and EncryptedSharedPreferences from Android Backup and cloud sync. Vault data never leaves the device via automatic backup.
