package com.dawidggs.onedroidkeychain.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.authenticator.TotpEntry
import com.dawidggs.onedroidkeychain.util.authenticator.TotpGenerator
import com.dawidggs.onedroidkeychain.AppViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditTotpScreen(
    viewModel: AppViewModel,
    entryId: Long?,
    onNavigateBack: () -> Unit
) {
    val isEditing = entryId != null && entryId != 0L
    var loaded by remember { mutableStateOf(false) }

    var issuer      by remember { mutableStateOf("") }
    var accountName by remember { mutableStateOf("") }
    var secret      by remember { mutableStateOf("") }
    var algorithm   by remember { mutableStateOf("SHA1") }
    var digits      by remember { mutableIntStateOf(6) }
    var period      by remember { mutableIntStateOf(30) }

    LaunchedEffect(entryId) {
        if (isEditing && !loaded) {
            viewModel.getTotpEntryById(entryId)?.let { e ->
                issuer = e.issuer; accountName = e.accountName; secret = e.secret
                algorithm = e.algorithm; digits = e.digits; period = e.period
                loaded = true
            }
        }
    }

    val secretError      = secret.isNotBlank() && !TotpGenerator.isValidSecret(secret)
    val accountNameError = accountName.isBlank()

    // Advanced options are hidden by default; auto-detect non-default values when editing
    var showAdvanced by remember(isEditing, loaded) {
        mutableStateOf(
            isEditing && loaded &&
                (algorithm != "SHA1" || digits != 6 || period != 30)
        )
    }

    val previewCode = remember(secret, algorithm, digits, period) {
        if (secret.isNotBlank() && !secretError)
            runCatching { TotpGenerator.generate(secret, algorithm, digits, period) }.getOrElse { "------" }
        else null
    }

    val canSave = accountName.isNotBlank() && secret.isNotBlank() && !secretError

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (isEditing) R.string.add_totp_title_edit
                                        else           R.string.add_totp_title_add))
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            viewModel.saveTotpEntry(
                                TotpEntry(
                                    id = entryId ?: 0L,
                                    issuer = issuer.trim(), accountName = accountName.trim(),
                                    secret = secret.uppercase().trim().replace(" ", ""),
                                    algorithm = algorithm, digits = digits, period = period
                                )
                            ) { onNavigateBack() }
                        },
                        enabled = canSave
                    ) { Text(stringResource(R.string.common_save), fontWeight = FontWeight.Bold) }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live preview card
            if (previewCode != null) {
                Card(colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.common_preview),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.height(4.dp))
                        val display = if (digits == 6)
                            "${previewCode.substring(0,3)} ${previewCode.substring(3)}"
                        else previewCode
                        Text(display, fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            OutlinedTextField(
                value = issuer, onValueChange = { issuer = it },
                label = { Text(stringResource(R.string.add_totp_field_issuer)) },
                placeholder = { Text(stringResource(R.string.add_totp_placeholder_issuer)) },
                leadingIcon = { Icon(Icons.Outlined.Business, null) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
            )

            OutlinedTextField(
                value = accountName, onValueChange = { accountName = it },
                label = { Text(stringResource(R.string.add_totp_field_account)) },
                placeholder = { Text(stringResource(R.string.add_totp_placeholder_account)) },
                leadingIcon = { Icon(Icons.Outlined.AccountCircle, null) },
                isError = accountNameError && accountName.isNotEmpty(),
                supportingText = if (accountNameError && accountName.isNotEmpty()) {
                    { Text(stringResource(R.string.add_totp_error_account_required)) }
                } else null,
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )

            OutlinedTextField(
                value = secret, onValueChange = { secret = it.uppercase().replace(" ", "") },
                label = { Text(stringResource(R.string.add_totp_field_secret)) },
                placeholder = { Text(stringResource(R.string.add_totp_secret_placeholder)) },
                leadingIcon = { Icon(Icons.Outlined.Key, null) },
                isError = secretError,
                supportingText = if (secretError) {
                    { Text(stringResource(R.string.add_totp_error_invalid_secret)) }
                } else null,
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false)
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Advanced options (hidden by default) ─────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.add_totp_advanced_settings),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (showAdvanced) {
                // Algorithm chips (auto-selected: SHA1 is default)
                Row(modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("SHA1", "SHA256", "SHA512").forEach { algo ->
                        FilterChip(selected = algorithm == algo, onClick = { algorithm = algo },
                            label = { Text(algo) })
                    }
                }

                // Digits chips (auto-selected: 6 is default)
                Row(modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.add_totp_label_digits),
                        style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(6, 8).forEach { d ->
                            FilterChip(selected = digits == d, onClick = { digits = d },
                                label = { Text(stringResource(R.string.add_totp_digits_label, d)) })
                        }
                    }
                }

                // Period chips (auto-selected: 30s is default)
                Row(modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.add_totp_label_period),
                        style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60).forEach { p ->
                            FilterChip(selected = period == p, onClick = { period = p },
                                label = { Text(stringResource(R.string.add_totp_period_format, p)) })
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (isEditing) {
                OutlinedButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }
}
