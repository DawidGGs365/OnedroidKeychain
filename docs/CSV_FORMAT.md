# CSV Format

Onedroid Keychain can import and export passwords and TOTP entries as CSV files.

---

## Password CSV

### Export format

The exported file uses UTF-8 encoding. The header row is always present.

```csv
title,username,password,url,notes,category
GitHub,john@example.com,hunter2,https://github.com,Work account,Development
Gmail,john@example.com,correct-horse,https://mail.google.com,,Personal
```

| Column | Required | Description |
|---|---|---|
| `title` | yes | Human-readable name for the entry |
| `username` | no | Username or email address |
| `password` | yes | The password (plaintext in the file — store the file securely) |
| `url` | no | Login URL |
| `notes` | no | Freeform notes; may contain newlines (will be quoted) |
| `category` | no | Category label; defaults to `General` if blank or missing |

### Import: supported formats

`PasswordCsvImporter` accepts both the native export format and **Google Passwords CSV** export:

| Column alias | Maps to |
|---|---|
| `name` | `title` |
| `note` | `notes` |

Any extra columns in the file are silently ignored. Column order does not matter — columns are matched by header name.

### Multi-line fields

Notes fields may contain embedded newlines. The importer accumulates physical lines until the logical CSV record is complete (balanced quotes), so multi-line notes survive a round-trip through export and import.

### Duplicate handling

On import with **Merge** mode, entries whose `title + username + url` triple already exists in the vault are skipped. The import result message includes the count of skipped duplicates.

On import with **Replace** mode, all existing password entries are deleted before the new ones are inserted.

---

## TOTP CSV

### Export format

```csv
issuer,account_name,secret,algorithm,digits,period
GitHub,john@example.com,JBSWY3DPEHPK3PXP,SHA1,6,30
Google,john@example.com,BASE32SECRET3232,SHA1,6,30
```

| Column | Required | Description |
|---|---|---|
| `issuer` | no | Service name, e.g. `GitHub` |
| `account_name` | yes | Account identifier, e.g. email |
| `secret` | yes | Base32-encoded TOTP secret |
| `algorithm` | no | `SHA1` (default), `SHA256`, or `SHA512` |
| `digits` | no | Code length — `6` (default) or `8` |
| `period` | no | Code period in seconds — `30` (default) or `60` |

### Duplicate handling

On import with Merge mode, entries whose `issuer + account_name + secret` triple already exists are skipped.

---

## Google Authenticator migration QR

In addition to CSV, Onedroid Keychain can import TOTP entries directly from a **Google Authenticator export QR code** (`otpauth-migration://offline?data=...`). Scan the QR in the Authenticator tab → scan button. Duplicates are detected by `issuer + account + secret` and skipped automatically.

---

## Standard otpauth URI

Individual TOTP entries can be imported by scanning any standard `otpauth://totp/` QR code. The format is:

```
otpauth://totp/<label>?secret=<BASE32>&issuer=<issuer>&algorithm=<algo>&digits=<n>&period=<s>
```

where `<label>` is either `account` or `issuer:account`.
