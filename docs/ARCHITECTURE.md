# Architecture

Onedroid Keychain is a single-activity Android application built with Jetpack Compose, following a unidirectional data flow (UDF) pattern.

---

## App state machine

The application boot sequence is linear and deterministic:

```
         ┌─────────┐
         │ Loading │  ← app start, checks SharedPreferences
         └────┬────┘
              │ has master password?
       ┌──────┴──────┐
      NO             YES
       │               │
       ▼               ▼
   ┌───────┐       ┌────────┐
   │ Setup │       │ Locked │  ← default after any lock event
   └───┬───┘       └───┬────┘
       │               │ correct password or biometric
       └───────┬────────┘
               ▼
          ┌──────────┐
          │ Unlocked │
          └──────────┘
```

The state is exposed as `StateFlow<AppState>` from `AppViewModel` and drives the root `NavHost` — no screen is reachable unless the app is in `Unlocked`.

Locking can be triggered by:
- calling `AppViewModel.lockApp()` from the Settings screen
- the `ScreenLockReceiver` reacting to `ACTION_SCREEN_OFF` (when enabled in Settings)
- `LockState.lock()` from any component that detects a security event

---

## Component overview

```
MainActivity
│
├── setContent { AppTheme { AppNavHost(viewModel) } }
│
AppNavHost (NavHost)
│
├── LockScreen        — password / biometric unlock, vault setup
├── PasswordListScreen — main list, search, grouped by domain
├── GroupDetailScreen  — all entries sharing a root domain
├── AddEditPasswordScreen
├── EntryDetailSheet   — bottom sheet with copy actions and passkey badge
├── AuthenticatorScreen — TOTP list with live countdown rings
├── AddEditTotpScreen
├── PasskeyListScreen
├── SecurityCheckupScreen
├── SettingsScreen
└── AboutScreen
```

All screens receive `AppViewModel` and navigate via `NavController`. There are no separate per-screen ViewModels — one shared ViewModel avoids the cost of re-loading the database on every navigation event.

---

## Data layer

```
AppViewModel
├── PasswordRepository  → PasswordDao   → Room (SQLCipher)
├── TotpRepository      → TotpDao       → Room (SQLCipher)
└── PasskeyRepository   → PasskeyDao    → Room (SQLCipher)
```

`VaultDatabase` is a singleton wrapping a SQLCipher-backed `RoomDatabase`. It is opened in `AppViewModel.openDatabase()` after the master password is verified and closed (with in-memory state wiped) in `lockApp()`.

The database is only instantiated after authentication — DAOs are never accessible to screens while the vault is locked.

### Tables

| Table | Entity | Purpose |
|---|---|---|
| `passwords` | `PasswordEntry` | Logins (title, username, password, URL, notes, category) |
| `totp_entries` | `TotpEntry` | TOTP secrets (issuer, account, Base32 secret, algorithm, digits, period) |
| `passkey_entries` | `PasskeyEntry` | FIDO2 credential metadata; private key lives in Android Keystore |

---

## UI state

Each feature area has its own state data class collected from `AppViewModel`:

| Flow | Type | Screen |
|---|---|---|
| `appState` | `AppState` | Root NavHost switch |
| `listState` | `PasswordListUiState` | PasswordListScreen |
| `authState` | `AuthenticatorUiState` | AuthenticatorScreen |
| `passkeyState` | `PasskeyListUiState` | PasskeyListScreen |
| `securityState` | `SecurityCheckupUiState` | SecurityCheckupScreen |
| `exportImportMessage` | `SharedFlow<String>` | Snackbar messages across screens |
| `themeMode` | `ThemeMode` | AppTheme |

All flows are `StateFlow` (or `SharedFlow` for one-shot events) and are collected with `collectAsStateWithLifecycle` in Compose.

---

## Threading model

All database and crypto work runs on `Dispatchers.IO` inside `viewModelScope.launch { withContext(Dispatchers.IO) { ... } }`. The UI thread never blocks. `Flow` emissions from Room automatically switch to the calling coroutine's dispatcher.

---

## Compat layer

`compat/` contains thin wrappers for API-level differences:

| Class | Purpose |
|---|---|
| `BiometricKeyCompat` | Sets `setUserAuthenticationParameters()` on API 30+ vs. deprecated `setUserAuthenticationValidityDurationSeconds(-1)` on API 28–29 |
| `AutofillCompat` | `FillResponse` / `Dataset` builder differences across API levels |
| `PasskeysCompat` | Guards passkey registration and assertion APIs (API 34+) |
| `CompatManager` | Utility to check available features at runtime |

---

## Module graph

There is a single `:app` module. The project intentionally avoids multi-module complexity for a project of this size. If the codebase grows significantly, the natural extraction points are:

- `:core:crypto` — `CryptoManager`, `InstallIdManager`
- `:feature:passwords`, `:feature:totp`, `:feature:passkeys`
- `:data:vault` — Room database + DAOs
