# Autofill & Passkeys

---

## Autofill service

Onedroid Keychain implements `android.service.autofill.AutofillService` as `KeychainAutofillService`.

### Enabling

Go to **System Settings → Passwords & accounts → Autofill service** and select *Onedroid Keychain*. The exact path varies by Android version and manufacturer.

### How it works

```
App/browser triggers autofill
       │
       ▼
KeychainAutofillService.onFillRequest()
       │
       ├── AssistStructureParser.parse(structure)
       │     extracts: usernameId, passwordId, webDomain, packageName
       │
       ├── passwordId == null? → no suggestion shown
       │
       ├── vault locked?
       │     └── shows "Unlock Onedroid Keychain" chip → AuthActivity → unlock → fill
       │
       └── vault unlocked?
             └── PasswordRepository.queryByDomain() or packageName
                   └── builds FillResponse with Dataset per matching entry
```

`AssistStructureParser` walks the `ViewNode` tree and identifies fields using:
- Autofill hints (`AUTOFILL_HINT_USERNAME`, `AUTOFILL_HINT_PASSWORD`, etc.)
- HTML field types for WebViews
- Package name and web domain for matching vault entries

Domain matching uses `DomainUtil.extractRootDomain()` — `login.example.com` and `account.example.com` both match entries stored for `example.com`.

### Save

After the user submits a login form, `KeychainAutofillService.onSaveRequest()` checks whether the filled credentials differ from anything already in the vault. If so, a `SaveBottomSheetActivity` is shown — a transparent activity containing a bottom sheet asking if the user wants to save the new credentials.

---

## Passkey (FIDO2 / WebAuthn) integration

Passkeys are supported on **Android 14 (API 34) and above** via the `androidx.credentials` Credential Provider API.

`PasskeyCredentialService` extends `CredentialProviderService` and handles two flows:

### Registration (create)

```
Website / app requests passkey creation
       │
       ▼
PasskeyCredentialService.onBeginCreatePublicKeyCredentialRequest()
       └── returns list of existing accounts for this RP (to offer overwrite)

PasskeyCredentialService.onCreateCredential()
       │
       ├── Generate EC P-256 key pair in Android Keystore
       │     alias = "passkey_<credentialId>"
       │
       ├── Build authenticatorData (CBOR):
       │     rpIdHash + flags + counter + credentialId + COSE public key
       │
       ├── Sign clientDataHash with the private key
       │
       └── Store PasskeyEntry in Room DB (public key + metadata only)
```

### Assertion (get)

```
Website / app requests passkey authentication
       │
       ▼
PasskeyCredentialService.onBeginGetCredentialRequest()
       └── queries PasskeyRepository for matching rpId
       └── returns CredentialEntry list

PasskeyCredentialService.onGetCredential() (user selects entry)
       │
       ├── Load private key from Android Keystore
       │
       ├── Build authenticatorData with incremented signCount
       │
       ├── Sign SHA-256(clientDataJSON) with the private key (ECDSA-SHA256)
       │
       ├── Update signCount in Room DB
       │
       └── Return PublicKeyCredential JSON to the caller
```

### Data model

`PasskeyEntry` (Room entity, table `passkey_entries`):

| Column | Type | Description |
|---|---|---|
| `id` | Long | Auto-generated primary key |
| `rp_id` | String | Relying party domain, e.g. `example.com` |
| `rp_name` | String | Human-readable RP name |
| `credential_id` | String | Base64url-encoded 16-byte credential handle |
| `user_handle` | String | Base64url-encoded opaque user ID from the RP |
| `username` | String | Human-readable username |
| `display_name` | String | Human-readable display name |
| `public_key_cose` | String | Base64-encoded COSE_Key (EC P-256 public key) |
| `sign_count` | Long | Monotonically increasing signature counter |
| `created_at` | Long | Unix timestamp (ms) |
| `last_used_at` | Long | Unix timestamp (ms), updated on every assertion |
| `transports` | String | Comma-separated transport hints, default `internal` |

### Deleting a passkey

When a passkey is deleted via the UI (`AppViewModel.deletePasskey()`), both the Room entry and the Android Keystore key are removed:

```kotlin
passkeyRepository.delete(entry)
PasskeyCrypto.deleteKey(entry.credentialId)  // KeyStore.deleteEntry("passkey_<id>")
```

### Password–passkey association

`AppViewModel.hasPasskeyForEntry(passwordEntry)` checks whether any stored passkey's `rpId` matches the domain extracted from the password entry's URL. If it does, the entry detail sheet shows a passkey badge. This is a UI hint only — it does not affect functionality.
