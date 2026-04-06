package com.dawidggs.onedroidkeychain.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.security.BiometricHelper
import com.dawidggs.onedroidkeychain.util.security.BiometricResult
import com.dawidggs.onedroidkeychain.util.security.CryptoManager
import com.dawidggs.onedroidkeychain.ui.UiPrefsManager
import com.dawidggs.onedroidkeychain.AppViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    activity: FragmentActivity,
    onNavigateBack: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onLockApp: () -> Unit
) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()

    // CSV export launcher
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let { viewModel.exportToCsv(context, it) } }

    var biometricEnabled    by remember { mutableStateOf(viewModel.isBiometricEnabled()) }
    var lockOnScreen        by remember { mutableStateOf(viewModel.isLockOnScreenOff()) }
    var securityCheckupEnabled by remember { mutableStateOf(viewModel.isSecurityCheckupEnabled()) }
    val themeMode           by viewModel.themeMode.collectAsStateWithLifecycle()

    // Key reveal state
    var showKeyDialog    by remember { mutableStateOf(false) }
    var keyAuthPassword  by remember { mutableStateOf("") }
    var keyAuthError     by remember { mutableStateOf<String?>(null) }
    var revealedKey      by remember { mutableStateOf<String?>(null) }
    var passwordVisible  by remember { mutableStateOf(false) }

    // Change password state
    var showChangePwdDialog   by remember { mutableStateOf(false) }
    var changeCurrentPassword by remember { mutableStateOf("") }
    var changeNewPassword     by remember { mutableStateOf("") }
    var changeConfirmPassword by remember { mutableStateOf("") }
    var changePwdError            by remember { mutableStateOf<String?>(null) }
    var changePwdSuccess          by remember { mutableStateOf(false) }
    var changePwdBiometricDropped by remember { mutableStateOf(false) } // true if re-enrol was cancelled
    var changePwdVisible          by remember { mutableStateOf(false) }
    var changeNewPwdVisible   by remember { mutableStateOf(false) }

    val biometricVerifyTitle    = stringResource(R.string.settings_biometric_verify_title)
    val biometricVerifySubtitle = stringResource(R.string.settings_biometric_verify_subtitle)
    val biometricEnrolTitle     = stringResource(R.string.settings_biometric_enrol_title)
    val biometricEnrolSubtitle  = stringResource(R.string.settings_biometric_enrol_subtitle)
    val biometricNegativeBtn    = stringResource(R.string.lock_biometric_negative)
    val keyWrongPasswordMsg     = stringResource(R.string.settings_key_wrong_password)

    val biometricAvailable = remember { BiometricHelper.canAuthenticate(activity) }

    val autofillManager = remember {
        context.getSystemService(android.view.autofill.AutofillManager::class.java)
    }
    var isAlreadyAutofillProvider by remember {
        mutableStateOf(autofillManager?.hasEnabledAutofillServices() == true)
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME)
                isAlreadyAutofillProvider = autofillManager?.hasEnabledAutofillServices() == true
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {

            // ── Appearance ────────────────────────────────────────────────
            SettingsSection(stringResource(R.string.settings_section_appearance)) {
                SettingsThemePicker(
                    current  = themeMode,
                    onChange = { viewModel.setThemeMode(it) }
                )
            }

            // ── Security ──────────────────────────────────────────────────
            SettingsSection(stringResource(R.string.settings_section_security)) {

                SettingsSwitchItem(
                    icon     = Icons.Outlined.Fingerprint,
                    title    = stringResource(R.string.settings_biometric_title),
                    subtitle = stringResource(
                        if (biometricAvailable) R.string.settings_biometric_available
                        else                    R.string.settings_biometric_unavailable
                    ),
                    checked  = biometricEnabled,
                    enabled  = biometricAvailable,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            // Encrypt the current derived key with a new Keystore-backed cipher,
                            // authenticated by biometrics right now.
                            scope.launch {
                                val cipher = runCatching {
                                    CryptoManager.getBiometricEncryptCipher()
                                }.getOrNull()
                                if (cipher == null) return@launch

                                val result = BiometricHelper.authenticateWithCipher(
                                    activity           = activity,
                                    cipher             = cipher,
                                    title              = biometricEnrolTitle,
                                    subtitle           = biometricEnrolSubtitle,
                                    negativeButtonText = biometricNegativeBtn
                                )
                                if (result is BiometricResult.SuccessWithCipher) {
                                    val stored = viewModel.encryptAndStoreDerivedKey(result.cipher)
                                    biometricEnabled = stored
                                }
                                // If user cancelled or key not in memory, leave toggle off
                            }
                        } else {
                            biometricEnabled = false
                            viewModel.setBiometricEnabled(false)
                        }
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                SettingsSwitchItem(
                    icon     = Icons.Outlined.Lock,
                    title    = stringResource(R.string.settings_lock_screen_title),
                    subtitle = stringResource(R.string.settings_lock_screen_subtitle),
                    checked  = lockOnScreen,
                    onCheckedChange = { enabled ->
                        lockOnScreen = enabled
                        viewModel.setLockOnScreenOff(enabled)
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                SettingsClickItem(
                    icon     = Icons.Outlined.AutoAwesome,
                    title    = stringResource(R.string.settings_autofill_title),
                    subtitle = stringResource(
                        if (isAlreadyAutofillProvider) R.string.settings_autofill_active
                        else                           R.string.settings_autofill_inactive
                    ),
                    enabled  = !isAlreadyAutofillProvider,
                    onClick  = {
                        val intent = android.content.Intent(
                            android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE
                        ).apply { data = "package:${context.packageName}".toUri() }
                        context.startActivity(intent)
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                SettingsClickItem(
                    icon    = Icons.Outlined.Password,
                    title   = stringResource(R.string.settings_change_pwd_title),
                    subtitle = stringResource(R.string.settings_change_pwd_subtitle),
                    onClick = {
                        changeCurrentPassword = ""; changeNewPassword = ""; changeConfirmPassword = ""
                        changePwdError = null; changePwdSuccess = false
                        changePwdVisible = false; changeNewPwdVisible = false
                        showChangePwdDialog = true
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                SettingsClickItem(
                    icon     = Icons.Outlined.LockOpen,
                    title    = stringResource(R.string.settings_lock_now_title),
                    subtitle = stringResource(R.string.settings_lock_now_subtitle),
                    onClick  = onLockApp
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                SettingsSwitchItem(
                    icon     = Icons.Outlined.Shield,
                    title    = stringResource(R.string.settings_security_checkup_title),
                    subtitle = stringResource(R.string.settings_security_checkup_subtitle),
                    checked  = securityCheckupEnabled,
                    onCheckedChange = { enabled ->
                        securityCheckupEnabled = enabled
                        viewModel.setSecurityCheckupEnabled(enabled)
                    }
                )
            }

            Spacer(Modifier.height(8.dp))

            // ── Data ──────────────────────────────────────────────────────
            SettingsSection(stringResource(R.string.settings_section_data)) {
                SettingsClickItem(
                    icon     = Icons.Outlined.Upload,
                    title    = stringResource(R.string.settings_export_passwords_title),
                    subtitle = stringResource(R.string.settings_export_passwords_subtitle),
                    onClick  = {
                        exportLauncher.launch("vault_export_${System.currentTimeMillis()}.csv")
                    }
                )
            }

            Spacer(Modifier.height(8.dp))

            // ── Advanced ──────────────────────────────────────────────────
            SettingsSection(stringResource(R.string.settings_section_advanced)) {
                SettingsClickItem(
                    icon    = Icons.Outlined.Key,
                    title   = stringResource(R.string.settings_show_key_title),
                    subtitle = stringResource(R.string.settings_show_key_subtitle),
                    tint    = MaterialTheme.colorScheme.primary,
                    onClick = { showKeyDialog = true }
                )
            }

            Spacer(Modifier.height(8.dp))

            // ── About ─────────────────────────────────────────────────────
            SettingsSection(stringResource(R.string.settings_section_about)) {
                SettingsClickItem(
                    icon     = Icons.Outlined.Info,
                    title    = stringResource(R.string.settings_about_button_title),
                    subtitle = stringResource(R.string.settings_about_button_subtitle),
                    onClick  = onNavigateToAbout
                )
            }

            Spacer(Modifier.height(32.dp))
        }
    }

    // ── Encryption key reveal dialog ─────────────────────────────────────
    if (showKeyDialog) {
        if (revealedKey == null) {
            AlertDialog(
                onDismissRequest = {
                    showKeyDialog = false
                    keyAuthPassword = ""
                    keyAuthError = null
                },
                title = { Text(stringResource(R.string.settings_reveal_key_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text  = stringResource(R.string.settings_reveal_key_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text  = stringResource(R.string.settings_reveal_key_auth_prompt),
                            style = MaterialTheme.typography.labelMedium
                        )

                        if (biometricEnabled && biometricAvailable) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val result = BiometricHelper.authenticate(
                                            activity = activity,
                                            title    = biometricVerifyTitle,
                                            subtitle = biometricVerifySubtitle
                                        )
                                        if (result is BiometricResult.Success)
                                            revealedKey = viewModel.currentDerivedKeyForDisplay()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Fingerprint, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.common_use_biometrics))
                            }
                            Text(
                                text     = stringResource(R.string.common_or),
                                style    = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }

                        OutlinedTextField(
                            value         = keyAuthPassword,
                            onValueChange = { keyAuthPassword = it; keyAuthError = null },
                            label         = { Text(stringResource(R.string.lock_field_master_password)) },
                            leadingIcon   = { Icon(Icons.Outlined.Key, null) },
                            trailingIcon  = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = stringResource(R.string.lock_toggle_visibility)
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None
                                                   else PasswordVisualTransformation(),
                            isError        = keyAuthError != null,
                            supportingText = keyAuthError?.let { err ->
                                { Text(err, color = MaterialTheme.colorScheme.error) }
                            },
                            modifier   = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val key = viewModel.getDerivedKeyForDisplay(keyAuthPassword)
                            if (key != null) {
                                revealedKey  = key
                                keyAuthError = null
                            } else {
                                keyAuthError = keyWrongPasswordMsg
                            }
                        },
                        enabled = keyAuthPassword.isNotEmpty()
                    ) { Text(stringResource(R.string.settings_reveal_key_button)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showKeyDialog = false
                        keyAuthPassword = ""
                        keyAuthError = null
                    }) { Text(stringResource(R.string.common_cancel)) }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { showKeyDialog = false; revealedKey = null; keyAuthPassword = "" },
                title = {
                    Row(
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Key, null, tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.settings_key_dialog_title))
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text  = stringResource(R.string.settings_key_dialog_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            SelectionContainer {
                                Text(
                                    text       = revealedKey ?: "",
                                    modifier   = Modifier.padding(12.dp),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize   = 11.sp,
                                    lineHeight = 18.sp,
                                    color      = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            text  = stringResource(R.string.settings_key_dialog_warning),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        showKeyDialog = false; revealedKey = null; keyAuthPassword = ""
                    }) { Text(stringResource(R.string.common_close)) }
                }
            )
        }
    }

    // ── Change master password dialog ────────────────────────────────────
    if (showChangePwdDialog) {
        if (changePwdSuccess) {
            AlertDialog(
                onDismissRequest = { showChangePwdDialog = false; changePwdSuccess = false; changePwdBiometricDropped = false },
                icon  = { Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text(stringResource(R.string.settings_change_pwd_success_title)) },
                text  = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_change_pwd_success_text))
                        if (changePwdBiometricDropped) {
                            Text(
                                stringResource(R.string.settings_change_pwd_biometric_reset),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        showChangePwdDialog = false; changePwdSuccess = false; changePwdBiometricDropped = false
                    }) { Text(stringResource(R.string.common_done)) }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { showChangePwdDialog = false },
                title = { Text(stringResource(R.string.settings_change_pwd_dialog_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text  = stringResource(R.string.settings_change_pwd_dialog_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value         = changeCurrentPassword,
                            onValueChange = { changeCurrentPassword = it; changePwdError = null },
                            label         = { Text(stringResource(R.string.settings_change_pwd_current)) },
                            leadingIcon   = { Icon(Icons.Outlined.Lock, null) },
                            trailingIcon  = {
                                IconButton(onClick = { changePwdVisible = !changePwdVisible }) {
                                    Icon(
                                        if (changePwdVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = stringResource(R.string.lock_toggle_visibility)
                                    )
                                }
                            },
                            visualTransformation = if (changePwdVisible) VisualTransformation.None
                                                   else PasswordVisualTransformation(),
                            modifier   = Modifier.fillMaxWidth(),
                            singleLine = true,
                            isError    = changePwdError != null
                        )

                        OutlinedTextField(
                            value         = changeNewPassword,
                            onValueChange = { changeNewPassword = it; changePwdError = null },
                            label         = { Text(stringResource(R.string.settings_change_pwd_new)) },
                            leadingIcon   = { Icon(Icons.Outlined.Key, null) },
                            trailingIcon  = {
                                IconButton(onClick = { changeNewPwdVisible = !changeNewPwdVisible }) {
                                    Icon(
                                        if (changeNewPwdVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = stringResource(R.string.lock_toggle_visibility)
                                    )
                                }
                            },
                            visualTransformation = if (changeNewPwdVisible) VisualTransformation.None
                                                   else PasswordVisualTransformation(),
                            modifier   = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        if (changeNewPassword.isNotEmpty()) {
                            PasswordStrengthBar(password = changeNewPassword)
                        }

                        OutlinedTextField(
                            value         = changeConfirmPassword,
                            onValueChange = { changeConfirmPassword = it; changePwdError = null },
                            label         = { Text(stringResource(R.string.settings_change_pwd_confirm)) },
                            leadingIcon   = { Icon(Icons.Outlined.Key, null) },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier      = Modifier.fillMaxWidth(),
                            singleLine    = true,
                            isError       = changeConfirmPassword.isNotEmpty() && changeNewPassword != changeConfirmPassword,
                            supportingText = if (changeConfirmPassword.isNotEmpty() && changeNewPassword != changeConfirmPassword) {
                                { Text(stringResource(R.string.settings_change_pwd_mismatch_inline)) }
                            } else null
                        )

                        if (changePwdError != null) {
                            Text(
                                text  = changePwdError!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                confirmButton = {
                    val errTooShort     = stringResource(R.string.settings_change_pwd_too_short)
                    val errMismatch     = stringResource(R.string.settings_change_pwd_mismatch)
                    val errSameAsCurrent = stringResource(R.string.settings_change_pwd_same_as_current)
                    val errWrongCurrent = stringResource(R.string.settings_change_pwd_wrong_current)
                    TextButton(
                        onClick = {
                            when {
                                changeNewPassword.length < 8 ->
                                    changePwdError = errTooShort
                                changeNewPassword != changeConfirmPassword ->
                                    changePwdError = errMismatch
                                changeNewPassword == changeCurrentPassword ->
                                    changePwdError = errSameAsCurrent
                                else -> viewModel.changeMasterPassword(
                                    currentPassword = changeCurrentPassword,
                                    newPassword     = changeNewPassword
                                ) { success ->
                                    if (success) {
                                        if (biometricEnabled && biometricAvailable) {
                                            // Re-enrol automatically — the old Keystore key was
                                            // deleted inside changeMasterPassword, so
                                            // getBiometricEncryptCipher() creates a fresh one
                                            // bound to the new derived key already in memory.
                                            scope.launch {
                                                val cipher = runCatching {
                                                    CryptoManager.getBiometricEncryptCipher()
                                                }.getOrNull()
                                                if (cipher != null) {
                                                    val result = BiometricHelper.authenticateWithCipher(
                                                        activity           = activity,
                                                        cipher             = cipher,
                                                        title              = biometricEnrolTitle,
                                                        subtitle           = biometricEnrolSubtitle,
                                                        negativeButtonText = biometricNegativeBtn
                                                    )
                                                    if (result is BiometricResult.SuccessWithCipher) {
                                                        biometricEnabled = viewModel.encryptAndStoreDerivedKey(result.cipher)
                                                    } else {
                                                        // User cancelled — disable cleanly
                                                        biometricEnabled = false
                                                        changePwdBiometricDropped = true
                                                    }
                                                } else {
                                                    biometricEnabled = false
                                                    changePwdBiometricDropped = true
                                                }
                                                changePwdSuccess = true
                                            }
                                        } else {
                                            changePwdSuccess = true
                                        }
                                    } else {
                                        changePwdError = errWrongCurrent
                                    }
                                }
                            }
                        },
                        enabled = changeCurrentPassword.isNotEmpty() &&
                                  changeNewPassword.isNotEmpty() &&
                                  changeConfirmPassword.isNotEmpty()
                    ) { Text(stringResource(R.string.settings_change_pwd_button)) }
                },
                dismissButton = {
                    TextButton(onClick = { showChangePwdDialog = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            )
        }
    }
}

// ─── ViewModel extension ──────────────────────────────────────────────────────
fun AppViewModel.currentDerivedKeyForDisplay(): String? = getDerivedKeyForDisplayBiometric()

// ─── Reusable Settings composables ───────────────────────────────────────────

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text       = title,
            style      = MaterialTheme.typography.labelMedium,
            color      = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier   = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsSwitchItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent  = { Text(title, fontWeight = FontWeight.Medium) },
        supportingContent = {
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        leadingContent   = {
            Icon(icon, null,
                tint = if (enabled) MaterialTheme.colorScheme.primary
                       else         MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent  = {
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    )
}

@Composable
private fun SettingsClickItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val alpha = if (enabled) 1f else 0.38f
    ListItem(
        headlineContent  = {
            Text(title, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
        },
        supportingContent = {
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
        },
        leadingContent   = { Icon(icon, null, tint = tint.copy(alpha = alpha)) },
        trailingContent  = if (enabled) {
            { Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else null,
        modifier = if (enabled) Modifier.clickable(onClick = onClick) else Modifier
    )
}

@Composable
private fun SettingsInfoItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    ListItem(
        headlineContent  = { Text(title, fontWeight = FontWeight.Medium) },
        supportingContent = {
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        leadingContent   = { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    )
}

// ─── Theme picker ─────────────────────────────────────────────────────────────

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SettingsThemePicker(
    current:  UiPrefsManager.ThemeMode,
    onChange: (UiPrefsManager.ThemeMode) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    fun labelRes(mode: UiPrefsManager.ThemeMode) = when (mode) {
        UiPrefsManager.ThemeMode.SYSTEM -> R.string.settings_theme_system
        UiPrefsManager.ThemeMode.LIGHT  -> R.string.settings_theme_light
        UiPrefsManager.ThemeMode.DARK   -> R.string.settings_theme_dark
    }

    ListItem(
        headlineContent  = { Text(stringResource(R.string.settings_theme_title)) },
        leadingContent   = {
            Icon(Icons.Outlined.DarkMode, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent  = {
            ExposedDropdownMenuBox(
                expanded        = expanded,
                onExpandedChange = { expanded = it }
            ) {
                TextField(
                    value         = stringResource(labelRes(current)),
                    onValueChange = {},
                    readOnly      = true,
                    trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    colors        = ExposedDropdownMenuDefaults.textFieldColors(
                        focusedIndicatorColor   = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        disabledIndicatorColor  = androidx.compose.ui.graphics.Color.Transparent
                    ),
                    textStyle     = MaterialTheme.typography.bodyMedium,
                    modifier      = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        .width(160.dp),
                    singleLine    = true
                )
                ExposedDropdownMenu(
                    expanded        = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    UiPrefsManager.ThemeMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text         = { Text(stringResource(labelRes(mode))) },
                            onClick      = { onChange(mode); expanded = false },
                            trailingIcon = if (mode == current) ({
                                Icon(Icons.Outlined.Check, null,
                                    modifier = Modifier.size(16.dp))
                            }) else null
                        )
                    }
                }
            }
        }
    )
}
