package com.dawidggs.onedroidkeychain.util.autofill

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import com.dawidggs.onedroidkeychain.util.passwords.PasswordRepository
import com.dawidggs.onedroidkeychain.util.VaultDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Transparent activity that slides up a [ModalBottomSheet] asking the user whether
 * to save a newly detected credential or update an existing one.
 *
 * Launched from [KeychainAutofillService.onSaveRequest]. It is never shown in the
 * recents screen and has no visible window of its own — only the sheet.
 */
class SaveBottomSheetActivity : FragmentActivity() {

    companion object {
        const val EXTRA_USERNAME   = "save_username"
        const val EXTRA_PASSWORD   = "save_password"
        const val EXTRA_WEB_DOMAIN = "save_web_domain"
        const val EXTRA_PKG_NAME   = "save_pkg_name"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Transparent window — only the Compose bottom sheet is visible
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )

        val username  = intent.getStringExtra(EXTRA_USERNAME)  ?: ""
        val password  = intent.getStringExtra(EXTRA_PASSWORD)  ?: ""
        val webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        val pkgName   = intent.getStringExtra(EXTRA_PKG_NAME)

        if (password.isBlank()) { finish(); return }

        val db = VaultDatabase.getInstance()
        if (db == null || !VaultDatabase.isOpen()) { finish(); return }

        lifecycleScope.launch {
            val displayLabel = webDomain ?: pkgName ?: "Unknown"

            // Find existing entries for this domain (strict root-domain match, no heuristic fallbacks)
            val existing = withContext(Dispatchers.IO) {
                PasswordRepository(db.passwordDao()).getByRootDomain(webDomain)
            }

            // Determine mode: update if an entry with the same username exists, save otherwise
            val entryToUpdate = existing.firstOrNull { it.username == username }

            setContent {
                // Use AppTheme but make the window background transparent so only the
                // sheet is visible
                MaterialTheme {
                    SaveSheet(
                        displayLabel  = displayLabel,
                        username      = username,
                        password      = password,
                        webDomain     = webDomain,
                        pkgName       = pkgName,
                        entryToUpdate = entryToUpdate,
                        onSave        = { titleOverride, usernameOverride ->
                            lifecycleScope.launch {
                                withContext(Dispatchers.IO) {
                                    if (entryToUpdate != null) {
                                        db.passwordDao().update(
                                            entryToUpdate.copy(
                                                password  = password,
                                                updatedAt = System.currentTimeMillis()
                                            )
                                        )
                                    } else {
                                        db.passwordDao().insert(
                                            PasswordEntry(
                                                title    = titleOverride,
                                                username = usernameOverride,
                                                password = password,
                                                url      = webDomain?.let { "https://$it" } ?: "",
                                                category = "Autofill"
                                            )
                                        )
                                    }
                                }
                                finish()
                            }
                        },
                        onDismiss = ::finish
                    )
                }
            }
        }
    }
}

// ─── Bottom sheet composable ──────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SaveSheet(
    displayLabel:  String,
    username:      String,
    password:      String,
    webDomain:     String?,
    pkgName:       String?,
    entryToUpdate: PasswordEntry?,
    onSave:        (title: String, username: String) -> Unit,
    onDismiss:     () -> Unit
) {
    val isUpdate = entryToUpdate != null

    // Editable fields — pre-populated, user can correct before saving
    var titleField    by remember { mutableStateOf(entryToUpdate?.title ?: displayLabel) }
    var usernameField by remember { mutableStateOf(username) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState       = sheetState,
        dragHandle       = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Header ──────────────────────────────────────────────────────
            Row(
                verticalAlignment    = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (isUpdate) Icons.Outlined.Update else Icons.Outlined.SaveAlt,
                    contentDescription = null,
                    tint     = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        text       = stringResource(
                            if (isUpdate) R.string.autofill_save_title_update
                            else          R.string.autofill_save_title_new
                        ),
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text  = displayLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider()

            // ── Editable fields ──────────────────────────────────────────────
            if (!isUpdate) {
                OutlinedTextField(
                    value         = titleField,
                    onValueChange = { titleField = it },
                    label         = { Text(stringResource(R.string.autofill_save_field_title)) },
                    leadingIcon   = { Icon(Icons.AutoMirrored.Outlined.Label, null) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value         = usernameField,
                onValueChange = { usernameField = it },
                label         = { Text(stringResource(R.string.autofill_save_field_username)) },
                leadingIcon   = { Icon(Icons.Outlined.Person, null) },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth()
            )

            // Password shown as masked, read-only — just for confirmation
            OutlinedTextField(
                value         = "•".repeat(minOf(password.length, 20)),
                onValueChange = {},
                label         = { Text(stringResource(R.string.pass_list_detail_password)) },
                leadingIcon   = { Icon(Icons.Outlined.Lock, null) },
                readOnly      = true,
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth()
            )

            // ── Actions ──────────────────────────────────────────────────────
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    onClick  = { onSave(titleField.ifBlank { displayLabel }, usernameField) },
                    enabled  = titleField.isNotBlank()
                ) {
                    Text(
                        stringResource(
                            if (isUpdate) R.string.autofill_save_button_update
                            else          R.string.autofill_save_button_save
                        )
                    )
                }
            }
        }
    }
}
