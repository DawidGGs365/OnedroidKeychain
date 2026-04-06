package com.dawidggs.onedroidkeychain.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dawidggs.onedroidkeychain.R
import java.text.SimpleDateFormat
import java.util.*

// ─── Public entry point ───────────────────────────────────────────────────────

@Composable
internal fun EntryDetailSheet(
    title:        String,
    username:     String,
    password:     String,
    urls:         List<String>,
    notes:        String,
    hasPasskey:   Boolean = false,
    updatedAt:    Long?   = null,
    urlsCopyable: Boolean = false,
    onEdit:       () -> Unit,
    onDelete:     () -> Unit,
    onDismiss:    () -> Unit
) {
    val labelUsername = stringResource(R.string.pass_list_detail_username)
    val labelPassword = stringResource(R.string.pass_list_detail_password)
    val labelUrl      = stringResource(R.string.pass_list_detail_url)
    val copy          = rememberClipboardCopy()

    EntrySheet(onDismiss = onDismiss) {
        SheetHeader(title = title, onEdit = onEdit, onDelete = onDelete)

        if (hasPasskey) { PasskeyLinkedBadge() }

        Spacer(Modifier.height(4.dp))

        if (username.isNotBlank()) {
            DetailRow(
                label  = labelUsername,
                value  = username,
                onCopy = { copy(labelUsername, username) }
            )
        }

        PasswordFieldCard(
            password = password,
            onCopy   = { copy(labelPassword, password) }
        )

        if (urls.isNotEmpty()) {
            UrlSection(
                urls   = urls,
                onCopy = if (urlsCopyable) { url -> copy(labelUrl, url) } else null
            )
        }

        if (notes.isNotBlank()) {
            DetailRow(label = stringResource(R.string.pass_list_detail_notes), value = notes)
        }

        if (updatedAt != null) {
            Text(
                text  = stringResource(
                    R.string.pass_list_detail_last_updated,
                    SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(updatedAt))
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─── Private sub-composables ──────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntrySheet(
    onDismiss: () -> Unit,
    content:   @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun SheetHeader(title: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment     = Alignment.CenterVertically
    ) {
        Text(title,
            style      = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        Row {
            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, stringResource(R.string.common_edit))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, stringResource(R.string.common_delete),
                    tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun PasswordFieldCard(password: String, onCopy: () -> Unit) {
    var showPassword by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.pass_list_detail_password),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text       = if (showPassword) password
                                 else "•".repeat(minOf(password.length, 16)),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Row {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        stringResource(R.string.pass_list_toggle_password),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Outlined.ContentCopy,
                        stringResource(R.string.pass_list_detail_copy_password),
                        modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun UrlSection(urls: List<String>, onCopy: ((String) -> Unit)? = null) {
    Text(stringResource(R.string.pass_list_detail_url),
        style      = MaterialTheme.typography.labelMedium,
        color      = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold)
    urls.forEach { url ->
        Card(colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Row(
                modifier              = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Link, null,
                    tint     = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp))
                Text(
                    text     = url,
                    style    = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (onCopy != null) {
                    IconButton(onClick = { onCopy(url) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

// ─── Shared helpers (internal — used across screens) ─────────────────────────

@Composable
internal fun rememberClipboardCopy(): (label: String, value: String) -> Unit {
    val context = LocalContext.current
    val cm = remember {
        context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
    }
    return { label, value ->
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, value))
    }
}

@Composable
internal fun DetailRow(label: String, value: String, onCopy: (() -> Unit)? = null) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
            if (onCopy != null) {
                IconButton(onClick = onCopy) {
                    Icon(Icons.Outlined.ContentCopy,
                        stringResource(R.string.pass_list_copy),
                        modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun EntryAvatar(letter: String) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text       = letter,
            style      = MaterialTheme.typography.titleMedium,
            color      = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun PasskeyLinkedBadge(modifier: Modifier = Modifier) {
    Surface(
        shape    = RoundedCornerShape(50),
        color    = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier
    ) {
        Row(
            modifier              = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector        = Icons.Filled.Fingerprint,
                    contentDescription = null,
                    modifier           = Modifier.size(20.dp),
                    tint               = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Icon(
                    imageVector        = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier           = Modifier
                        .size(10.dp)
                        .align(Alignment.BottomEnd),
                    tint               = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text       = stringResource(R.string.passkey_linked_badge),
                style      = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
