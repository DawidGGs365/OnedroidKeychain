package com.dawidggs.onedroidkeychain.util.autofill

import android.content.Intent
import android.os.Bundle
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.util.Base64
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.compat.AutofillCompat.buildDataset
import com.dawidggs.onedroidkeychain.util.passwords.PasswordRepository
import com.dawidggs.onedroidkeychain.util.VaultDatabase
import com.dawidggs.onedroidkeychain.util.security.BiometricHelper
import com.dawidggs.onedroidkeychain.util.security.BiometricResult
import com.dawidggs.onedroidkeychain.util.security.CryptoManager
import com.dawidggs.onedroidkeychain.util.security.InstallIdManager
import com.dawidggs.onedroidkeychain.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Transparent overlay activity shown when the vault is locked at autofill time.
 *
 * Flow:
 *  1. If DB is already open (main app was recently used) → query and reply immediately, no UI.
 *  2. If biometric is enabled → prompt fingerprint/face first as a fast-path.
 *     • Biometric success only works here if the master key is already cached in memory
 *       (i.e. the service process is still alive). If not, we fall through to password.
 *  3. Otherwise show a minimal password dialog, derive the DB key, open the DB, query, reply.
 */
class AutofillActivity : FragmentActivity() {

    companion object {
        const val EXTRA_WEB_DOMAIN   = "extra_web_domain"
        const val EXTRA_PACKAGE_NAME = "extra_pkg_name"
        const val EXTRA_USERNAME_ID  = "extra_username_id"
        const val EXTRA_PASSWORD_ID  = "extra_password_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        @Suppress("DEPRECATION")
        val usernameId = intent.getParcelableExtra<AutofillId>(EXTRA_USERNAME_ID)
        @Suppress("DEPRECATION")
        val passwordId = intent.getParcelableExtra<AutofillId>(EXTRA_PASSWORD_ID)
        val webDomain  = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        val pkgName    = intent.getStringExtra(EXTRA_PACKAGE_NAME)

        // Fast path: DB already open (app is alive in background)
        if (VaultDatabase.isOpen()) {
            lifecycleScope.launch {
                fillAndFinish(PasswordRepository(VaultDatabase.getInstance()!!.passwordDao()),
                    webDomain, pkgName, usernameId, passwordId)
            }
            return
        }

        val biometricAvailable = BiometricHelper.canAuthenticate(this)
        val biometricEnabled   = InstallIdManager.isBiometricEnabled(this)

        if (biometricAvailable && biometricEnabled) {
            // Retrieve the biometric-encrypted master password stored during enrolment.
            // If credentials are missing the biometric path was never completed — fall back.
            val credentials = InstallIdManager.getBiometricCredentials(this)
            val ivBytes     = credentials?.second?.let { Base64.decode(it, Base64.NO_WRAP) }
            val cipher      = ivBytes?.let {
                runCatching { CryptoManager.getBiometricDecryptCipher(it) }.getOrNull()
            }

            if (cipher != null) {
                lifecycleScope.launch {
                    when (val result = BiometricHelper.authenticateWithCipher(
                        activity           = this@AutofillActivity,
                        cipher             = cipher,
                        title              = getString(R.string.lock_biometric_title),
                        subtitle           = getString(R.string.autofill_biometric_subtitle),
                        negativeButtonText = getString(R.string.lock_biometric_negative)
                    )) {
                        is BiometricResult.SuccessWithCipher -> {
                            // Cipher is now authenticated — decrypt master password and open DB.
                            val opened = withContext(Dispatchers.IO) {
                                runCatching {
                                    val encPwd    = credentials.first
                                    val masterPwd = CryptoManager.decryptMasterPassword(encPwd, result.cipher)
                                    val installId = InstallIdManager.getInstallId(this@AutofillActivity)
                                    val sigHash   = CryptoManager.getAppSignatureHash(this@AutofillActivity)
                                    val key       = CryptoManager.deriveDatabaseKey(masterPwd, installId, sigHash)
                                    if (!VaultDatabase.isOpen()) VaultDatabase.open(this@AutofillActivity, key)
                                    true
                                }.getOrDefault(false)
                            }
                            if (opened) {
                                fillAndFinish(PasswordRepository(VaultDatabase.getInstance()!!.passwordDao()),
                                    webDomain, pkgName, usernameId, passwordId)
                            } else {
                                showPasswordUi(webDomain, pkgName, usernameId, passwordId)
                            }
                        }
                        // User cancelled or error — offer password fallback
                        else -> showPasswordUi(webDomain, pkgName, usernameId, passwordId)
                    }
                }
            } else {
                // Biometric key/credentials missing or corrupt — fall back to password
                showPasswordUi(webDomain, pkgName, usernameId, passwordId)
            }
        } else {
            showPasswordUi(webDomain, pkgName, usernameId, passwordId)
        }
    }

    // ─── Password dialog ───────────────────────────────────────────────────────

    private fun showPasswordUi(
        webDomain:  String?,
        pkgName:    String?,
        usernameId: AutofillId?,
        passwordId: AutofillId?
    ) {
        setContent {
            AppTheme {
                AutofillAuthDialog(
                    onConfirm = { password ->
                        lifecycleScope.launch {
                            val opened = withContext(Dispatchers.IO) {
                                runCatching {
                                    val salt = InstallIdManager.getMasterSalt(this@AutofillActivity)
                                        ?: return@runCatching false
                                    val hash = InstallIdManager.getMasterHash(this@AutofillActivity)
                                        ?: return@runCatching false
                                    if (!CryptoManager.verifyMasterPassword(password, salt, hash))
                                        return@runCatching false

                                    val installId = InstallIdManager.getInstallId(this@AutofillActivity)
                                    val sigHash   = CryptoManager.getAppSignatureHash(this@AutofillActivity)
                                    val key       = CryptoManager.deriveDatabaseKey(password, installId, sigHash)
                                    if (!VaultDatabase.isOpen()) VaultDatabase.open(this@AutofillActivity, key)
                                    true
                                }.getOrDefault(false)
                            }
                            if (opened) {
                                fillAndFinish(PasswordRepository(VaultDatabase.getInstance()!!.passwordDao()),
                                    webDomain, pkgName, usernameId, passwordId)
                            } else {
                                cancel()
                            }
                        }
                    },
                    onDismiss = ::cancel
                )
            }
        }
    }

    // ─── Query and reply ───────────────────────────────────────────────────────

    private suspend fun fillAndFinish(
        repo:       PasswordRepository,
        webDomain:  String?,
        pkgName:    String?,
        usernameId: AutofillId?,
        passwordId: AutofillId?
    ) {
        if (usernameId == null && passwordId == null) { cancel(); return }

        val entries = withContext(Dispatchers.IO) {
            repo.getForAutofill(webDomain, pkgName)
        }

        if (entries.isEmpty()) { cancel(); return }

        val responseBuilder = FillResponse.Builder()

        entries.forEach { entry ->
            val presentation = RemoteViews(packageName, R.layout.autofill_item).apply {
                setTextViewText(R.id.autofill_title, entry.title)
                setTextViewText(R.id.autofill_subtitle, entry.username.ifBlank { "\u00A0" })
            }
            buildDataset(
                usernameId    = usernameId,
                passwordId    = passwordId,
                usernameValue = entry.username,
                passwordValue = entry.password,
                presentation  = presentation
            )?.let { responseBuilder.addDataset(it) }
        }

        // Re-attach save info so Android can offer to save after the user submits
        val saveIds = listOfNotNull(usernameId, passwordId).toTypedArray()
        if (saveIds.isNotEmpty()) {
            val saveType = when {
                usernameId != null && passwordId != null ->
                    SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
                else -> SaveInfo.SAVE_DATA_TYPE_PASSWORD
            }
            responseBuilder.setSaveInfo(SaveInfo.Builder(saveType, saveIds).build())
        }

        val fillResponse = runCatching { responseBuilder.build() }.getOrNull()
        setResult(RESULT_OK, Intent().apply {
            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, fillResponse)
        })
        finish()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }
}

// ─── Auth dialog composable ───────────────────────────────────────────────────

@Composable
private fun AutofillAuthDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password        by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var error           by remember { mutableStateOf<String?>(null) }
    val errEnterPwd     = stringResource(R.string.autofill_error_enter_password)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lock_biometric_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text  = stringResource(R.string.autofill_dialog_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value         = password,
                    onValueChange = { password = it; error = null },
                    label         = { Text(stringResource(R.string.lock_field_master_password)) },
                    leadingIcon   = { Icon(Icons.Outlined.Key, null) },
                    trailingIcon  = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                if (passwordVisible) Icons.Outlined.VisibilityOff
                                else                 Icons.Outlined.Visibility,
                                contentDescription = stringResource(R.string.lock_toggle_visibility)
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None
                                           else PasswordVisualTransformation(),
                    singleLine      = true,
                    isError         = error != null,
                    supportingText  = error?.let { msg -> { Text(msg, color = MaterialTheme.colorScheme.error) } },
                    modifier        = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick  = { if (password.isNotEmpty()) onConfirm(password) else error = errEnterPwd },
                enabled  = password.isNotEmpty()
            ) { Text(stringResource(R.string.lock_button_unlock)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}
