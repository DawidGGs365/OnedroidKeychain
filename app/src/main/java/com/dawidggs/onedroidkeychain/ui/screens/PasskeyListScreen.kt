package com.dawidggs.onedroidkeychain.ui.screens

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.passkeys.PasskeyEntry
import com.dawidggs.onedroidkeychain.AppViewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun PasskeyListScreen(
    viewModel: AppViewModel,
    contentPadding: PaddingValues
) {
    val state by viewModel.passkeyState.collectAsStateWithLifecycle()

    // Android 14+ check notice
    val showApiNotice = Build.VERSION.SDK_INT < 34

    if (showApiNotice) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Filled.Fingerprint,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint     = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.passkey_requires_android14),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.passkey_requires_android14_desc),
                style     = MaterialTheme.typography.bodySmall,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        return
    }

    if (state.isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (state.entries.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Filled.Fingerprint,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint     = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.passkey_list_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.passkey_list_empty_subtitle),
                style     = MaterialTheme.typography.bodySmall,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        return
    }

    var deleteTarget by remember { mutableStateOf<PasskeyEntry?>(null) }

    LazyColumn(
        modifier           = Modifier.fillMaxSize(),
        contentPadding     = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Group by RP ID
        val grouped = state.entries.groupBy { it.rpId }
        grouped.forEach { (rpId, entries) ->
            item(key = "header_$rpId") {
                Text(
                    text  = entries.firstOrNull()?.rpName?.ifBlank { rpId } ?: rpId,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            items(entries, key = { it.id }) { entry ->
                PasskeyItem(
                    entry       = entry,
                    onDeleteClick = { deleteTarget = entry }
                )
            }
        }
    }

    // Delete confirmation dialog
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon  = { Icon(Icons.Outlined.DeleteForever, contentDescription = null) },
            title = { Text(stringResource(R.string.passkey_delete_title)) },
            text  = {
                Text(stringResource(R.string.passkey_delete_text,
                    target.username.ifBlank { target.displayName },
                    target.rpName.ifBlank { target.rpId }
                ))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePasskey(target)
                        deleteTarget = null
                    }
                ) {
                    Text(
                        stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasskeyItem(
    entry:         PasskeyEntry,
    onDeleteClick: () -> Unit
) {
    val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)
    val lastUsed   = if (entry.lastUsedAt > 0)
        dateFormat.format(Date(entry.lastUsedAt))
    else
        stringResource(R.string.passkey_never_used)

    var expanded by remember { mutableStateOf(false) }

    Card(
        onClick   = { expanded = !expanded },
        modifier  = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .animateContentSize(),
        colors    = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment      = Alignment.CenterVertically,
                horizontalArrangement  = Arrangement.SpaceBetween,
                modifier               = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Filled.Fingerprint,
                    contentDescription = null,
                    tint     = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text     = entry.username.ifBlank { entry.displayName },
                        style    = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entry.displayName.isNotBlank() && entry.displayName != entry.username) {
                        Text(
                            text  = entry.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.common_delete),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                    )
                }
            }

            if (expanded) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(10.dp))
                PasskeyDetailRow(Icons.Outlined.Language, stringResource(R.string.passkey_rp_id), entry.rpId)
                PasskeyDetailRow(Icons.Outlined.Badge, stringResource(R.string.passkey_user_handle), entry.userHandle.take(24) + "…")
                PasskeyDetailRow(Icons.Outlined.AccessTime, stringResource(R.string.passkey_last_used), lastUsed)
                PasskeyDetailRow(Icons.Outlined.Tag, stringResource(R.string.passkey_sign_count), entry.signCount.toString())
                PasskeyDetailRow(Icons.Outlined.CalendarToday, stringResource(R.string.passkey_created),
                    dateFormat.format(Date(entry.createdAt)))
            }
        }
    }
}

@Composable
private fun PasskeyDetailRow(
    icon:  androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint     = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "$label: ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
