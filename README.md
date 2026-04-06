# 🔐 Onedroid Keychain

<!--suppress HtmlDeprecatedAttribute -->
<p align="center">
  <img src="app/src/main/res/drawable/ic_launcher_foreground.xml" width="96" alt="Onedroid Keychain icon" />
</p>

<p align="center">
  A local-first, fully encrypted password manager for Android — no cloud, no sync, no nonsense.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-API%2028%2B-green?logo=android"  alt=""/>
  <img src="https://img.shields.io/badge/Kotlin-2.3-blueviolet?logo=kotlin"  alt=""/>
  <img src="https://img.shields.io/badge/Compose-2026.02-blue?logo=jetpackcompose"  alt=""/>
  <img src="https://img.shields.io/badge/SQLCipher-4.13-red"  alt=""/>
  <img src="https://img.shields.io/badge/license-MIT-lightgrey"  alt=""/>
</p>

---

## Features

| Category               | What it does                                                                                                            |
|------------------------|-------------------------------------------------------------------------------------------------------------------------|
| **Passwords**          | Store logins with title, username, password, URL, notes, and category. Favorites, grouping by domain, full-text search. |
| **Authenticator**      | Built-in TOTP (2FA) manager. Scan QR codes, import from Google Authenticator migration QR, import/export CSV.           |
| **Passkeys**           | Android Credential Provider integration — create and use FIDO2/WebAuthn passkeys from any app or browser.               |
| **Autofill**           | System-level autofill service that fills credentials in any app and offers to save new ones.                            |
| **Security Checkup**   | Detects duplicate and weak passwords across your vault.                                                                 |
| **Biometric unlock**   | Fingerprint / face unlock backed by the Android Keystore — the master password never touches the sensor.                |
| **CSV import/export**  | Compatible with the app's own format and Google Passwords CSV export.                                                   |
| **Lock on screen-off** | Vault auto-locks when the device screen turns off.                                                                      |
| **Theming**            | System / Light / Dark mode via Material You (Material3).                                                                |
| **Localised**          | English, Polish, German, French, Spanish, Italian, Portuguese, Russian, Ukrainian, Japanese, Simplified Chinese.        |

---

## Security model

All data is stored locally in a **SQLCipher**-encrypted database. The database key is derived with **PBKDF2-HMAC-SHA256 (310 000 iterations)** from:

```
masterPassword + installId + appSignatureHash
```

This means the database is bound to the specific device installation and app signing key — even if the raw file is extracted, it cannot be opened on another device or with a repackaged APK.

Biometric unlock uses an **AES-256-GCM** key stored in the **Android Keystore**, which is bound to strong biometric authentication and invalidated on new biometric enrolment.

> See [docs/SECURITY.md](docs/SECURITY.md) for the full cryptographic design.

---

## Requirements

- Android **9.0 (API 28)** or higher
- For passkeys: Android **14 (API 34)** or higher
- For biometric unlock: enrolled fingerprint or face

---

## Building

```bash
# Clone the repo
git clone https://github.com/DawidGGs/OnedroidKeychain.git
cd OnedroidKeychain

# Debug build
./gradlew assembleDebug

# Release build (requires keystore config in local.properties)
./gradlew assembleRelease
```

The project uses a **Gradle version catalog** (`gradle/libs.versions.toml`). All dependency versions are defined there — do not hardcode versions in `build.gradle.kts` files.

---

## Documentation

| Document                                               | Description                                |
|--------------------------------------------------------|--------------------------------------------|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)           | App architecture, state machine, data flow |
| [docs/SECURITY.md](docs/SECURITY.md)                   | Cryptographic design and threat model      |
| [docs/AUTOFILL_PASSKEYS.md](docs/AUTOFILL_PASSKEYS.md) | How autofill and passkey integration works |
| [docs/CSV_FORMAT.md](docs/CSV_FORMAT.md)               | CSV import/export format reference         |
| [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md)           | How to contribute                          |

---

## AI note

*This project is mostly written by Claude. If it's a problem for you then don't use my app.*

---

## License

MIT — see [LICENSE](LICENSE) for details.
