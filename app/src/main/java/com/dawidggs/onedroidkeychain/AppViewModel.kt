package com.dawidggs.onedroidkeychain

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dawidggs.onedroidkeychain.util.security.CryptoManager
import com.dawidggs.onedroidkeychain.util.security.InstallIdManager
import com.dawidggs.onedroidkeychain.ui.UiPrefsManager
import com.dawidggs.onedroidkeychain.util.csv.PasswordCsvExporter
import com.dawidggs.onedroidkeychain.util.csv.PasswordCsvImporter
import com.dawidggs.onedroidkeychain.util.csv.TotpCsvExporter
import com.dawidggs.onedroidkeychain.util.csv.TotpCsvImporter
import com.dawidggs.onedroidkeychain.util.VaultDatabase
import com.dawidggs.onedroidkeychain.util.authenticator.GoogleAuthMigrationParser
import com.dawidggs.onedroidkeychain.util.authenticator.TotpEntry
import com.dawidggs.onedroidkeychain.util.authenticator.TotpRepository
import com.dawidggs.onedroidkeychain.util.passkeys.PasskeyCrypto
import com.dawidggs.onedroidkeychain.util.passkeys.PasskeyEntry
import com.dawidggs.onedroidkeychain.util.passkeys.PasskeyRepository
import com.dawidggs.onedroidkeychain.util.passwords.DomainUtil
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import com.dawidggs.onedroidkeychain.util.passwords.PasswordRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.Cipher

object LockState {
    private val _isLocked = MutableStateFlow(true)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()
    fun lock()   { _isLocked.value = true  }
    fun unlock() { _isLocked.value = false }
}

sealed class AppState {
    object Loading : AppState()
    object Setup   : AppState()
    object Locked  : AppState()
    object Unlocked: AppState()
}

data class PasswordListUiState(
    val entries: List<PasswordEntry> = emptyList(),       // search-filtered
    val allEntries: List<PasswordEntry> = emptyList(),    // unfiltered – used by GroupDetailScreen
    val totalEntries: Int = 0,
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    val categories: List<String> = emptyList()
)

data class SecurityCheckupUiState(
    /** Groups of entries that share the same password (size ≥ 2). */
    val duplicatePasswordGroups: List<List<PasswordEntry>> = emptyList(),
    /** Entries whose password is short/weak but not already in a duplicate group. */
    val weakPasswordEntries: List<PasswordEntry> = emptyList(),
    val isLoading: Boolean = true
) {
    val issueCount: Int get() = duplicatePasswordGroups.size + weakPasswordEntries.size
    val hasIssues:  Boolean get() = issueCount > 0
}

data class AuthenticatorUiState(
    val entries: List<TotpEntry> = emptyList(),
    val totalEntries: Int = 0,
    val searchQuery: String = "",
    val isLoading: Boolean = false
)

data class PasskeyListUiState(
    val entries: List<PasskeyEntry> = emptyList(),
    val isLoading: Boolean = true
)

class AppViewModel(private val appContext: Context) : ViewModel() {

    private val _appState    = MutableStateFlow<AppState>(AppState.Loading)
    val appState: StateFlow<AppState> = _appState.asStateFlow()

    private val _listState   = MutableStateFlow(PasswordListUiState())
    val listState: StateFlow<PasswordListUiState> = _listState.asStateFlow()

    private val _authState   = MutableStateFlow(AuthenticatorUiState())
    val authState: StateFlow<AuthenticatorUiState> = _authState.asStateFlow()

    private val _passkeyState = MutableStateFlow(PasskeyListUiState())
    val passkeyState: StateFlow<PasskeyListUiState> = _passkeyState.asStateFlow()

    private val _authError   = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _exportImportMessage = MutableSharedFlow<String>()
    val exportImportMessage: SharedFlow<String> = _exportImportMessage.asSharedFlow()

    private val _securityState = MutableStateFlow(SecurityCheckupUiState())
    val securityState: StateFlow<SecurityCheckupUiState> = _securityState.asStateFlow()

    private var repository:     PasswordRepository? = null
    private var totpRepository: TotpRepository?     = null
    private var passkeyRepository: PasskeyRepository? = null
    private var currentDerivedKey: String? = null

    init {
        viewModelScope.launch {
            LockState.isLocked.collect { locked ->
                if (locked && _appState.value == AppState.Unlocked) lockApp()
            }
        }
        initializeState()
    }

    private fun initializeState() {
        viewModelScope.launch {
            _appState.value = if (InstallIdManager.hasMasterPassword(appContext))
                AppState.Locked else AppState.Setup
        }
    }

    // ─── Auth ─────────────────────────────────────────────────────────────────

    fun authenticateWithPassword(password: String) {
        viewModelScope.launch {
            _authError.value = null
            val result = withContext(Dispatchers.IO) {
                try {
                    if (_appState.value == AppState.Setup) {
                        val salt = CryptoManager.generateSalt()
                        val hash = CryptoManager.hashMasterPassword(password, salt)
                        InstallIdManager.saveMasterHash(appContext, hash, salt)
                        openDatabase(password)
                        true
                    } else {
                        val salt =
                            InstallIdManager.getMasterSalt(appContext) ?: return@withContext false
                        val hash =
                            InstallIdManager.getMasterHash(appContext) ?: return@withContext false
                        if (CryptoManager.verifyMasterPassword(password, salt, hash)) {
                            openDatabase(password); true
                        } else false
                    }
                } catch (e: Exception) {
                    false
                }
            }
            if (result) {
                LockState.unlock()
                _appState.value = AppState.Unlocked
                startObservingData()
            } else {
                _authError.value = appContext.getString(R.string.msg_auth_wrong_password)
            }
        }
    }

    fun authenticateWithBiometrics(authenticatedCipher: Cipher) {
        viewModelScope.launch {
            val credentials = InstallIdManager.getBiometricCredentials(appContext)
            if (credentials == null) {
                _authError.value = appContext.getString(R.string.msg_auth_session_expired)
                return@launch
            }
            val (encryptedKey, _) = credentials
            val derivedKey = runCatching {
                CryptoManager.decryptMasterPassword(encryptedKey, authenticatedCipher)
            }.getOrNull()
            if (derivedKey == null) {
                _authError.value = appContext.getString(R.string.msg_auth_session_expired)
                return@launch
            }
            val opened = withContext(Dispatchers.IO) {
                try {
                    if (!VaultDatabase.isOpen()) VaultDatabase.open(
                        appContext,
                        derivedKey
                    )
                    val db = VaultDatabase.getInstance()!!
                    repository = PasswordRepository(db.passwordDao())
                    totpRepository = TotpRepository(db.totpDao())
                    passkeyRepository = PasskeyRepository(db.passkeyDao())
                    currentDerivedKey = derivedKey
                    true
                } catch (e: Exception) {
                    false
                }
            }
            if (opened) {
                LockState.unlock()
                _appState.value = AppState.Unlocked
                startObservingData()
            } else {
                _authError.value = appContext.getString(R.string.msg_auth_reenter_password)
            }
        }
    }

    /** Returns a Cipher initialised for decryption to pass to BiometricPrompt. */
    fun getBiometricDecryptCipher(): Cipher? {
        val iv = InstallIdManager.getBiometricCredentials(appContext)?.second ?: return null
        val ivBytes = Base64.decode(iv, Base64.NO_WRAP)
        return runCatching { CryptoManager.getBiometricDecryptCipher(ivBytes) }.getOrNull()
    }

    /** Called from Settings after biometric enrolment succeeds. */
    fun encryptAndStoreDerivedKey(authenticatedCipher: Cipher): Boolean {
        val key = currentDerivedKey ?: return false
        return runCatching {
            val (enc, iv) = CryptoManager.encryptMasterPassword(key, authenticatedCipher)
            InstallIdManager.saveBiometricCredentials(appContext, enc, iv)
            InstallIdManager.setBiometricEnabled(appContext, true)
        }.isSuccess
    }

    private fun openDatabase(masterPassword: String) {
        val installId = InstallIdManager.getInstallId(appContext)
        val sigHash   = CryptoManager.getAppSignatureHash(appContext)
        val key       = CryptoManager.deriveDatabaseKey(masterPassword, installId, sigHash)
        currentDerivedKey = key
        val db = VaultDatabase.open(appContext, key)
        repository     = PasswordRepository(db.passwordDao())
        totpRepository = TotpRepository(db.totpDao())
        passkeyRepository = PasskeyRepository(db.passkeyDao())
    }

    private fun startObservingData() {
        val repo       = repository     ?: return
        val totpRepo   = totpRepository ?: return
        val passkeyRepo = passkeyRepository

        viewModelScope.launch {
            repo.observeAll().combine(repo.observeCategories()) { entries, cats -> entries to cats }
                .collect { (entries, cats) ->
                    allPasswordEntries = entries
                    val query    = _listState.value.searchQuery
                    val filtered = if (query.isBlank()) entries
                        else entries.filter { e ->
                            e.title.contains(query, ignoreCase = true) ||
                            e.username.contains(query, ignoreCase = true) ||
                            e.url.contains(query, ignoreCase = true)
                        }
                    _listState.value = _listState.value.copy(
                        allEntries   = entries,
                        entries      = filtered,
                        totalEntries = entries.size,
                        categories   = cats,
                        isLoading    = false
                    )
                    updateSecurityCheckup()
                }
        }
        viewModelScope.launch {
            totpRepo.observeAll().collect { entries ->
                allTotpEntries = entries
                val query    = _authState.value.searchQuery
                val filtered = if (query.isBlank()) entries
                    else entries.filter { entry ->
                        entry.issuer.contains(query, ignoreCase = true) ||
                        entry.accountName.contains(query, ignoreCase = true)
                    }
                _authState.value = _authState.value.copy(
                    entries = filtered, totalEntries = entries.size, isLoading = false
                )
            }
        }
        if (passkeyRepo != null) {
            viewModelScope.launch {
                passkeyRepo.observeAll().collect { entries ->
                    _passkeyState.value = PasskeyListUiState(entries = entries, isLoading = false)
                }
            }
        } else {
            _passkeyState.value = PasskeyListUiState(isLoading = false)
        }
    }

    fun lockApp() {
        VaultDatabase.closeAndClear()
        repository     = null
        totpRepository = null
        passkeyRepository = null
        allPasswordEntries = emptyList()
        allTotpEntries = emptyList()
        _appState.value   = AppState.Locked
        _listState.value  = PasswordListUiState()
        _authState.value  = AuthenticatorUiState()
        _passkeyState.value = PasskeyListUiState(isLoading = false)
        _securityState.value = SecurityCheckupUiState()
        LockState.lock()
    }

    // ─── Password Search ──────────────────────────────────────────────────────

    fun setSearchQuery(query: String) {
        val filtered = if (query.isBlank()) allPasswordEntries
            else allPasswordEntries.filter { e ->
                e.title.contains(query, ignoreCase = true) ||
                e.username.contains(query, ignoreCase = true) ||
                e.url.contains(query, ignoreCase = true)
            }
        val cats = filtered.map { it.category }.distinct()
        _listState.value = _listState.value.copy(
            searchQuery  = query,
            entries      = filtered,
            allEntries   = allPasswordEntries,
            totalEntries = allPasswordEntries.size,
            categories   = cats
        )
    }

    private fun updateSecurityCheckup() {
        if (!UiPrefsManager.isSecurityCheckupEnabled(appContext)) return
        val entries = allPasswordEntries

        // Deduplicate entries that share (username, password, rootDomain) — these are
        // the same account saved under multiple URLs (Collapsed groups in the UI).
        // Using only the representative prevents false duplicate-password alerts.
        val deduplicatedEntries = entries
            .groupBy { entry ->
                Triple(
                    entry.username,
                    entry.password,
                    DomainUtil.extractRootDomain(entry.url) ?: entry.url
                )
            }
            .values
            .map { group -> group.first() }

        val withPassword    = deduplicatedEntries.filter { it.password.isNotBlank() }
        val byPassword      = withPassword.groupBy { it.password }
        val duplicateGroups = byPassword.values.filter { it.size > 1 }
        val duplicateIds    = duplicateGroups.flatten().map { it.id }.toSet()
        val weakEntries     = withPassword.filter { it.password.length < 8 && it.id !in duplicateIds }

        _securityState.value = SecurityCheckupUiState(
            duplicatePasswordGroups = duplicateGroups,
            weakPasswordEntries     = weakEntries,
            isLoading               = false
        )
    }

    // ─── Password CRUD ────────────────────────────────────────────────────────

    fun saveEntry(entry: PasswordEntry, onComplete: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { repository?.save(entry) ?: -1L }
            onComplete(id)
        }
    }

    fun deleteEntry(entry: PasswordEntry) {
        viewModelScope.launch(Dispatchers.IO) { repository?.delete(entry) }
    }

    fun deleteEntries(entries: List<PasswordEntry>) {
        viewModelScope.launch(Dispatchers.IO) {
            entries.forEach { repository?.delete(it) }
        }
    }

    fun toggleFavorite(entry: PasswordEntry) {
        viewModelScope.launch(Dispatchers.IO) { repository?.toggleFavorite(entry) }
    }

    private var allPasswordEntries: List<PasswordEntry> = emptyList()
    private var allTotpEntries: List<TotpEntry> = emptyList()

    // ─── TOTP Search ──────────────────────────────────────────────────────────

    fun setTotpSearchQuery(query: String) {
        val filtered = if (query.isBlank()) allTotpEntries
            else allTotpEntries.filter { entry ->
                entry.issuer.contains(query, ignoreCase = true) ||
                entry.accountName.contains(query, ignoreCase = true)
            }
        _authState.value = _authState.value.copy(
            searchQuery = query, entries = filtered, totalEntries = allTotpEntries.size
        )
    }

    fun saveTotpEntry(entry: TotpEntry, onComplete: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { totpRepository?.save(entry) ?: -1L }
            onComplete(id)
        }
    }

    fun deleteTotpEntry(entry: TotpEntry) {
        viewModelScope.launch(Dispatchers.IO) { totpRepository?.delete(entry) }
    }

    // ─── Passkey CRUD ─────────────────────────────────────────────────────────

    fun deletePasskey(entry: PasskeyEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            passkeyRepository?.delete(entry)
            // Also remove the private key from Android Keystore
            PasskeyCrypto.deleteKey(entry.credentialId)
        }
    }

    /**
     * Returns true if there is at least one passkey whose rpId matches the domain
     * extracted from [entry]'s URL, or the entry title (used as fallback by some RPs).
     */
    fun hasPasskeyForEntry(entry: PasswordEntry): Boolean {
        val passkeys = _passkeyState.value.entries
        if (passkeys.isEmpty()) return false
        val domain = DomainUtil.extractRootDomain(entry.url) ?: entry.title.lowercase()
        return passkeys.any { pk ->
            pk.rpId.contains(domain, ignoreCase = true) ||
            domain.contains(pk.rpId, ignoreCase = true)
        }
    }

    suspend fun getTotpEntryById(id: Long): TotpEntry? =
        withContext(Dispatchers.IO) { totpRepository?.getById(id) }

    fun importTotpFromUri(uri: String) {
        viewModelScope.launch {
            // ── Google Authenticator batch migration QR (otpauth-migration://...) ──
            val migrationEntries =
                GoogleAuthMigrationParser.parse(uri)
            if (migrationEntries != null) {
                if (migrationEntries.isEmpty()) {
                    _exportImportMessage.emit(appContext.getString(R.string.msg_totp_parse_failed))
                    return@launch
                }
                val existing =
                    withContext(Dispatchers.IO) { totpRepository?.getAll() ?: emptyList() }
                val existingKeys = existing
                    .map { "${it.issuer}|${it.accountName}|${it.secret}" }.toHashSet()
                val newEntries = migrationEntries.filter {
                    "${it.issuer}|${it.accountName}|${it.secret}" !in existingKeys
                }
                withContext(Dispatchers.IO) { newEntries.forEach { totpRepository?.save(it) } }
                val skipped = migrationEntries.size - newEntries.size
                val base = appContext.getString(R.string.msg_imported, newEntries.size)
                val msg  = if (skipped > 0) "$base ($skipped duplicate(s) skipped)" else base
                _exportImportMessage.emit(msg)
                return@launch
            }

            // ── Standard single otpauth://totp/ URI ───────────────────────────────
            val entry = TotpEntry.fromOtpAuthUri(uri)
            if (entry != null) {
                withContext(Dispatchers.IO) { totpRepository?.save(entry) }
                _exportImportMessage.emit(
                    appContext.getString(R.string.msg_totp_added, entry.issuer.ifBlank { entry.accountName })
                )
            } else {
                _exportImportMessage.emit(appContext.getString(R.string.msg_totp_parse_failed))
            }
        }
    }

    // ─── CSV Export / Import ──────────────────────────────────────────────────

    /** Returns true when the CSV at [uri] contains entries that already exist in the vault. */
    suspend fun hasPasswordImportDuplicates(context: Context, uri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val imported = PasswordCsvImporter.import(context, uri).getOrNull()
                ?: return@withContext false
            val existing = repository?.getAll() ?: return@withContext false
            val existingKeys = existing.map { "${it.title}|${it.username}|${it.url}" }.toHashSet()
            imported.any { "${it.title}|${it.username}|${it.url}" in existingKeys }
        }

    fun exportToCsv(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) { repository?.getAll() ?: emptyList() }
                withContext(Dispatchers.IO) { PasswordCsvExporter.export(context, uri, entries) }
                _exportImportMessage.emit(appContext.getString(R.string.msg_exported, entries.size))
            } catch (e: Exception) {
                _exportImportMessage.emit(appContext.getString(R.string.msg_export_failed, e.message ?: ""))
            }
        }
    }

    fun importFromCsv(context: Context, uri: Uri, merge: Boolean = true) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { PasswordCsvImporter.import(context, uri) }
            result.fold(
                onSuccess = { entries ->
                    val dbResult = runCatching {
                        withContext(Dispatchers.IO) {
                            if (!merge) {
                                repository?.deleteAll()
                                repository?.insertAll(entries)
                            } else {
                                // Deduplicate: skip entries whose title+username+url already exist
                                val existing = repository?.getAll() ?: emptyList()
                                val existingKeys = existing
                                    .map { "${it.title}|${it.username}|${it.url}" }.toHashSet()
                                val newEntries = entries.filter {
                                    "${it.title}|${it.username}|${it.url}" !in existingKeys
                                }
                                repository?.insertAll(newEntries)
                                val skipped = entries.size - newEntries.size
                                return@withContext skipped to newEntries.size
                            }
                            0 to entries.size
                        }
                    }
                    if (dbResult.isSuccess) {
                        val (skipped, added) = dbResult.getOrDefault(0 to entries.size)
                        val base = appContext.getString(R.string.msg_imported, added)
                        val msg  = if (skipped > 0) "$base ($skipped duplicate(s) skipped)" else base
                        _exportImportMessage.emit(msg)
                    } else {
                        _exportImportMessage.emit(
                            appContext.getString(R.string.msg_import_failed, dbResult.exceptionOrNull()?.message ?: "")
                        )
                    }
                },
                onFailure = { e ->
                    _exportImportMessage.emit(appContext.getString(R.string.msg_import_failed, e.message ?: ""))
                }
            )
        }
    }

    fun exportTotpToCsv(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val entries =
                    withContext(Dispatchers.IO) { totpRepository?.getAll() ?: emptyList() }
                withContext(Dispatchers.IO) { TotpCsvExporter.export(context, uri, entries) }
                _exportImportMessage.emit(appContext.getString(R.string.msg_exported, entries.size))
            } catch (e: Exception) {
                _exportImportMessage.emit(appContext.getString(R.string.msg_export_failed, e.message ?: ""))
            }
        }
    }

    fun importTotpFromCsv(context: Context, uri: Uri, merge: Boolean = true) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { TotpCsvImporter.import(context, uri) }
            result.fold(
                onSuccess = { entries ->
                    val dbResult = runCatching {
                        withContext(Dispatchers.IO) {
                            if (!merge) {
                                totpRepository?.deleteAll()
                                entries.forEach { totpRepository?.save(it) }
                                0 to entries.size
                            } else {
                                // Deduplicate: skip entries whose issuer+account+secret already exist
                                val existing = totpRepository?.getAll() ?: emptyList()
                                val existingKeys = existing
                                    .map { "${it.issuer}|${it.accountName}|${it.secret}" }
                                    .toHashSet()
                                val newEntries = entries.filter {
                                    "${it.issuer}|${it.accountName}|${it.secret}" !in existingKeys
                                }
                                newEntries.forEach { totpRepository?.save(it) }
                                val skipped = entries.size - newEntries.size
                                skipped to newEntries.size
                            }
                        }
                    }
                    if (dbResult.isSuccess) {
                        val (skipped, added) = dbResult.getOrDefault(0 to entries.size)
                        val base = appContext.getString(R.string.msg_imported, added)
                        val msg  = if (skipped > 0) "$base ($skipped duplicate(s) skipped)" else base
                        _exportImportMessage.emit(msg)
                    } else {
                        _exportImportMessage.emit(
                            appContext.getString(R.string.msg_import_failed, dbResult.exceptionOrNull()?.message ?: "")
                        )
                    }
                },
                onFailure = { e ->
                    _exportImportMessage.emit(appContext.getString(R.string.msg_import_failed, e.message ?: ""))
                }
            )
        }
    }

    // ─── Settings ─────────────────────────────────────────────────────────────

    fun getDerivedKeyForDisplay(masterPassword: String): String? = runCatching {
        val salt = InstallIdManager.getMasterSalt(appContext) ?: return null
        val hash = InstallIdManager.getMasterHash(appContext) ?: return null
        if (!CryptoManager.verifyMasterPassword(masterPassword, salt, hash)) return null
        currentDerivedKey?.let { CryptoManager.formatKeyForDisplay(it) }
    }.getOrNull()

    fun getDerivedKeyForDisplayBiometric(): String? =
        currentDerivedKey?.let { CryptoManager.formatKeyForDisplay(it) }

    fun clearAuthError() { _authError.value = null }

    /** Called when biometric credentials are missing — tells LockScreen to show an error. */
    fun showBiometricSetupRequired() {
        _authError.value = appContext.getString(R.string.msg_auth_biometric_setup_required)
    }
    fun isBiometricEnabled()                  = InstallIdManager.isBiometricEnabled(appContext)
    fun setBiometricEnabled(enabled: Boolean) {
        InstallIdManager.setBiometricEnabled(appContext, enabled)
        if (!enabled) {
            InstallIdManager.clearBiometricCredentials(appContext)
            CryptoManager.deleteBiometricKey()
        }
    }
    fun isLockOnScreenOff()                  = InstallIdManager.isLockOnScreenOff(appContext)
    fun setLockOnScreenOff(enabled: Boolean) = InstallIdManager.setLockOnScreenOff(appContext, enabled)
    fun hasMasterPassword()                  = InstallIdManager.hasMasterPassword(appContext)

    // ── Theme ─────────────────────────────────────────────────────────────────
    private val _themeMode = MutableStateFlow(UiPrefsManager.getThemeMode(appContext))
    val themeMode: StateFlow<UiPrefsManager.ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: UiPrefsManager.ThemeMode) {
        UiPrefsManager.setThemeMode(appContext, mode)
        _themeMode.value = mode
    }

    // ── Security Checkup ──────────────────────────────────────────────────────
    private val _securityCheckupEnabled =
        MutableStateFlow(UiPrefsManager.isSecurityCheckupEnabled(appContext))
    val securityCheckupEnabled: StateFlow<Boolean> = _securityCheckupEnabled.asStateFlow()

    fun isSecurityCheckupEnabled() = UiPrefsManager.isSecurityCheckupEnabled(appContext)

    fun setSecurityCheckupEnabled(enabled: Boolean) {
        UiPrefsManager.setSecurityCheckupEnabled(appContext, enabled)
        _securityCheckupEnabled.value = enabled
        if (enabled) updateSecurityCheckup()
        else _securityState.value = SecurityCheckupUiState(isLoading = false)
    }

    fun changeMasterPassword(
        currentPassword: String,
        newPassword: String,
        onResult: (success: Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    // 1. Verify the current master password before touching anything.
                    val salt = InstallIdManager.getMasterSalt(appContext) ?: return@runCatching false
                    val hash = InstallIdManager.getMasterHash(appContext) ?: return@runCatching false
                    if (!CryptoManager.verifyMasterPassword(currentPassword, salt, hash))
                        return@runCatching false

                    // 2. Derive the new database key.
                    val installId = InstallIdManager.getInstallId(appContext)
                    val sigHash   = CryptoManager.getAppSignatureHash(appContext)
                    val newKey    = CryptoManager.deriveDatabaseKey(newPassword, installId, sigHash)

                    // 3. Re-key the database in-place via PRAGMA rekey (atomic, no data loss on crash).
                    //    reEncrypt() rewrites the file with the new key and closes the instance --
                    //    no snapshot/re-insert needed.
                    VaultDatabase.reEncrypt(appContext, newKey)

                    // 4. Re-open with the new key and rebuild all DAO references, including passkeys.
                    val db = VaultDatabase.open(appContext, newKey)
                    repository        = PasswordRepository(db.passwordDao())
                    totpRepository    = TotpRepository(db.totpDao())
                    passkeyRepository = PasskeyRepository(db.passkeyDao())

                    // 5. Persist the new master-password hash.
                    val newSalt = CryptoManager.generateSalt()
                    val newHash = CryptoManager.hashMasterPassword(newPassword, newSalt)
                    InstallIdManager.saveMasterHash(appContext, newHash, newSalt)
                    currentDerivedKey = newKey

                    // 6. Biometric credentials encrypt the master password with a Keystore key.
                    //    After a password change they are stale -- clear them so the user is
                    //    prompted to re-enrol biometrics in Settings.
                    InstallIdManager.clearBiometricCredentials(appContext)
                    CryptoManager.deleteBiometricKey()
                    InstallIdManager.setBiometricEnabled(appContext, false)

                    true
                }.getOrDefault(false)
            }
            onResult(success)
        }
    }

    // ─── Factory ──────────────────────────────────────────────────────────────

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AppViewModel(context.applicationContext) as T
    }
}