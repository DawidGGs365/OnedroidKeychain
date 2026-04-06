package com.dawidggs.onedroidkeychain.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.passwords.EntryGroup
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import com.dawidggs.onedroidkeychain.util.passwords.DomainUtil
import com.dawidggs.onedroidkeychain.AppViewModel

/**
 * Full-screen list of all accounts that share [domain].
 * Used when a [com.dawidggs.onedroidkeychain.data.EntryGroup.Multi] group is tapped.
 *
 * Entries with identical username+password are collapsed into a [CollapsedCard]
 * so they don't appear as duplicates.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GroupDetailScreen(
    viewModel: AppViewModel,
    domain: String,
    onNavigateBack: () -> Unit,
    onNavigateToEdit: (Long) -> Unit
) {
    val uiState by viewModel.listState.collectAsStateWithLifecycle()

    // All entries for this domain
    val entries = remember(uiState.allEntries) {
        uiState.allEntries.filter { DomainUtil.extractRootDomain(it.url) == domain }
    }

    // Sub-group by (username, password): same credentials → Collapsed, unique → Single
    val subGroups = remember(entries) {
        entries
            .groupBy { it.username to it.password }
            .values
            .map { group ->
                if (group.size == 1) EntryGroup.Single(group.first())
                else EntryGroup.Collapsed(group.first(), group)
            }
            .sortedWith(
                compareByDescending<EntryGroup> { g ->
                    when (g) {
                        is EntryGroup.Single    -> if (g.entry.isFavorite) 1 else 0
                        is EntryGroup.Collapsed -> if (g.representative.isFavorite) 1 else 0
                        is EntryGroup.Multi     -> 0
                    }
                }.thenBy { g ->
                    when (g) {
                        is EntryGroup.Single    -> g.entry.title.lowercase()
                        is EntryGroup.Collapsed -> g.representative.title.lowercase()
                        is EntryGroup.Multi     -> ""
                    }
                }
            )
    }

    var selectedEntry            by remember { mutableStateOf<PasswordEntry?>(null) }
    var selectedCollapsed        by remember { mutableStateOf<EntryGroup.Collapsed?>(null) }
    var showDeleteDialog         by remember { mutableStateOf<PasswordEntry?>(null) }
    var showDeleteCollapsedDialog by remember { mutableStateOf<EntryGroup.Collapsed?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(domain, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.group_accounts_count, entries.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        if (subGroups.isEmpty()) {
            Box(
                modifier         = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.pass_list_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier       = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top    = padding.calculateTopPadding() + 4.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp
                )
            ) {
                items(subGroups, key = { group ->
                    when (group) {
                        is EntryGroup.Single    -> "s_${group.entry.id}"
                        is EntryGroup.Collapsed -> "c_${group.representative.id}"
                        is EntryGroup.Multi     -> "m"
                    }
                }) { group ->
                    when (group) {
                        is EntryGroup.Single ->
                            PasswordCard(
                                entry            = group.entry,
                                onClick          = { selectedEntry = group.entry },
                                onLongClick      = { selectedEntry = group.entry },
                                onFavoriteToggle = { viewModel.toggleFavorite(group.entry) },
                                modifier         = Modifier.animateItem()
                            )
                        is EntryGroup.Collapsed ->
                            CollapsedCard(
                                group            = group,
                                onClick          = { selectedCollapsed = group },
                                onLongClick      = { selectedCollapsed = group },
                                onFavoriteToggle = { viewModel.toggleFavorite(group.representative) },
                                modifier         = Modifier.animateItem()
                            )
                        is EntryGroup.Multi -> Unit // cannot appear here
                    }
                }
            }
        }
    }

    // Single entry detail sheet
    selectedEntry?.let { entry ->
        EntryDetailSheet(
            title        = entry.title,
            username     = entry.username,
            password     = entry.password,
            urls         = if (entry.url.isNotBlank()) listOf(entry.url) else emptyList(),
            notes        = entry.notes,
            hasPasskey   = viewModel.hasPasskeyForEntry(entry),
            updatedAt    = entry.updatedAt,
            urlsCopyable = true,
            onEdit       = { selectedEntry = null; onNavigateToEdit(entry.id) },
            onDelete     = { showDeleteDialog = entry; selectedEntry = null },
            onDismiss    = { selectedEntry = null }
        )
    }

    // Collapsed group detail sheet
    selectedCollapsed?.let { collapsed ->
        val rep = collapsed.representative
        EntryDetailSheet(
            title     = rep.title,
            username  = rep.username,
            password  = rep.password,
            urls      = collapsed.entries.map { it.url.ifBlank { it.title } },
            notes     = rep.notes,
            onEdit    = { selectedCollapsed = null; onNavigateToEdit(rep.id) },
            onDelete  = { showDeleteCollapsedDialog = collapsed; selectedCollapsed = null },
            onDismiss = { selectedCollapsed = null }
        )
    }

    // Delete confirmation (single)
    showDeleteDialog?.let { entry ->
        AlertDialog(
            onDismissRequest = { showDeleteDialog = null },
            title = { Text(stringResource(R.string.pass_list_delete_title)) },
            text  = { Text(stringResource(R.string.pass_list_delete_text, entry.title)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteEntry(entry)
                    showDeleteDialog = null
                }) {
                    Text(stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Delete confirmation (collapsed group — removes all entries sharing the same credentials)
    showDeleteCollapsedDialog?.let { group ->
        AlertDialog(
            onDismissRequest = { showDeleteCollapsedDialog = null },
            title = { Text(stringResource(R.string.pass_list_delete_title)) },
            text  = { Text(stringResource(R.string.pass_list_delete_text, group.representative.title)) },
            confirmButton = {
                TextButton(onClick = {
                    group.entries.forEach { viewModel.deleteEntry(it) }
                    showDeleteCollapsedDialog = null
                }) {
                    Text(stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCollapsedDialog = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}
