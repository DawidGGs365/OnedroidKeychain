package com.dawidggs.onedroidkeychain.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.passwords.EntryGroup
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import com.dawidggs.onedroidkeychain.util.passwords.DomainUtil
import com.dawidggs.onedroidkeychain.AppViewModel
import java.util.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PasswordListScreen(
    viewModel: AppViewModel,
    onNavigateToEdit: (Long) -> Unit,
    onNavigateToGroupDetail: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues()
) {
    val uiState by viewModel.listState.collectAsStateWithLifecycle()
    var showDeleteDialog          by remember { mutableStateOf<PasswordEntry?>(null) }
    var showDeleteCollapsedDialog by remember { mutableStateOf<EntryGroup.Collapsed?>(null) }
    var selectedEntry             by remember { mutableStateOf<PasswordEntry?>(null) }
    var showEntrySheet            by remember { mutableStateOf(false) }
    var selectedCollapsed         by remember { mutableStateOf<EntryGroup.Collapsed?>(null) }

    // ── Multi-select state ─────────────────────────────────────────────────
    var selectionMode        by remember { mutableStateOf(false) }
    val selectedIds          = remember { mutableStateSetOf<Long>() }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }

    fun exitSelectionMode() { selectionMode = false; selectedIds.clear() }

    val haptic     = LocalHapticFeedback.current
    val hasQuery   = uiState.searchQuery.isNotEmpty()
    val showSearch = uiState.totalEntries > 0

    val groups = remember(uiState.entries) { DomainUtil.computeGroups(uiState.entries) }

    val allSelectableEntries: List<PasswordEntry> = remember(groups) {
        groups.flatMap { group ->
            when (group) {
                is EntryGroup.Single    -> listOf(group.entry)
                is EntryGroup.Collapsed -> group.entries
                is EntryGroup.Multi     -> group.entries
            }
        }
    }

    BackHandler(enabled = selectionMode) { exitSelectionMode() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        // ── Selection action bar ───────────────────────────────────────────
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = ::exitSelectionMode) {
                    Icon(Icons.Filled.Close, contentDescription = null)
                }
                Text(
                    text       = "${selectedIds.size}",
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier   = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    if (selectedIds.size == allSelectableEntries.size) selectedIds.clear()
                    else selectedIds.addAll(allSelectableEntries.map { it.id })
                }) {
                    Icon(
                        if (selectedIds.size == allSelectableEntries.size)
                            Icons.Filled.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                        contentDescription = null
                    )
                }
                IconButton(
                    onClick = { if (selectedIds.isNotEmpty()) showBulkDeleteDialog = true },
                    enabled = selectedIds.isNotEmpty()
                ) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = if (selectedIds.isNotEmpty()) MaterialTheme.colorScheme.error
                               else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                }
            }
        }

        if (showSearch && !selectionMode) {
            OutlinedTextField(
                value         = uiState.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder   = { Text(stringResource(R.string.pass_list_search_placeholder)) },
                leadingIcon   = { Icon(Icons.Outlined.Search, null) },
                trailingIcon  = {
                    if (hasQuery) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Filled.Clear, stringResource(R.string.pass_list_search_clear))
                        }
                    }
                },
                modifier   = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                shape      = RoundedCornerShape(50)
            )
        }

        if (groups.isEmpty() && !uiState.isLoading) {
            EmptyState(hasSearch = hasQuery)
        } else {
            LazyColumn(
                modifier       = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                val byCategory = groups.groupBy { group ->
                    when (group) {
                        is EntryGroup.Single    -> group.entry.category
                        is EntryGroup.Collapsed -> group.representative.category
                        is EntryGroup.Multi     -> ""
                    }
                }
                val multipleCategories = byCategory.keys.filter { it.isNotBlank() }.size > 1

                byCategory.forEach { (category, categoryGroups) ->
                    if (multipleCategories && category.isNotBlank()) {
                        stickyHeader(key = "cat_$category") { CategoryHeader(category) }
                    }
                    items(
                        items = categoryGroups,
                        key   = { group ->
                            when (group) {
                                is EntryGroup.Single    -> "s_${group.entry.id}"
                                is EntryGroup.Collapsed -> "c_${group.representative.id}"
                                is EntryGroup.Multi     -> "m_${group.domain}"
                            }
                        }
                    ) { group ->
                        when (group) {
                            is EntryGroup.Single ->
                                PasswordCard(
                                    entry            = group.entry,
                                    selectionMode    = selectionMode,
                                    isSelected       = group.entry.id in selectedIds,
                                    onClick          = {
                                        if (selectionMode) {
                                            if (group.entry.id in selectedIds) selectedIds.remove(group.entry.id)
                                            else selectedIds.add(group.entry.id)
                                        } else {
                                            selectedEntry = group.entry; showEntrySheet = true
                                        }
                                    },
                                    onLongClick      = {
                                        if (!selectionMode) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectionMode = true
                                            selectedIds.add(group.entry.id)
                                        }
                                    },
                                    onFavoriteToggle = { viewModel.toggleFavorite(group.entry) },
                                    modifier         = Modifier.animateItem()
                                )
                            is EntryGroup.Collapsed ->
                                CollapsedCard(
                                    group            = group,
                                    selectionMode    = selectionMode,
                                    isSelected       = group.entries.any { it.id in selectedIds },
                                    onClick          = {
                                        if (selectionMode) {
                                            val ids = group.entries.map { it.id }
                                            if (ids.any { it in selectedIds }) ids.forEach { selectedIds.remove(it) }
                                            else selectedIds.addAll(ids)
                                        } else {
                                            selectedCollapsed = group
                                        }
                                    },
                                    onLongClick      = {
                                        if (!selectionMode) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectionMode = true
                                            selectedIds.addAll(group.entries.map { it.id })
                                        }
                                    },
                                    onFavoriteToggle = { viewModel.toggleFavorite(group.representative) },
                                    modifier         = Modifier.animateItem()
                                )
                            is EntryGroup.Multi ->
                                GroupCard(
                                    group         = group,
                                    selectionMode = selectionMode,
                                    isSelected    = group.entries.any { it.id in selectedIds },
                                    onClick       = {
                                        if (selectionMode) {
                                            val ids = group.entries.map { it.id }
                                            if (ids.any { it in selectedIds }) ids.forEach { selectedIds.remove(it) }
                                            else selectedIds.addAll(ids)
                                        } else {
                                            onNavigateToGroupDetail(group.domain)
                                        }
                                    },
                                    onLongClick   = {
                                        if (!selectionMode) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectionMode = true
                                            selectedIds.addAll(group.entries.map { it.id })
                                        }
                                    },
                                    modifier      = Modifier.animateItem()
                                )
                        }
                    }
                }
            }
        }
    }

    // Collapsed sheet (same creds, multiple URLs)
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

    // Single entry sheet
    if (showEntrySheet && selectedEntry != null) {
        val entry = selectedEntry!!
        EntryDetailSheet(
            title        = entry.title,
            username     = entry.username,
            password     = entry.password,
            urls         = if (entry.url.isNotBlank()) listOf(entry.url) else emptyList(),
            notes        = entry.notes,
            hasPasskey   = viewModel.hasPasskeyForEntry(entry),
            updatedAt    = entry.updatedAt,
            urlsCopyable = true,
            onEdit       = { showEntrySheet = false; onNavigateToEdit(entry.id) },
            onDelete     = { showDeleteDialog = entry; showEntrySheet = false },
            onDismiss    = { showEntrySheet = false }
        )
    }

    // Delete — single entry
    showDeleteDialog?.let { entry ->
        AlertDialog(
            onDismissRequest = { showDeleteDialog = null },
            title = { Text(stringResource(R.string.pass_list_delete_title)) },
            text  = { Text(stringResource(R.string.pass_list_delete_text, entry.title)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteEntry(entry)
                    showDeleteDialog = null
                }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    // Delete — collapsed group
    showDeleteCollapsedDialog?.let { group ->
        AlertDialog(
            onDismissRequest = { showDeleteCollapsedDialog = null },
            title = { Text(stringResource(R.string.pass_list_delete_title)) },
            text  = { Text(stringResource(R.string.pass_list_delete_text, group.representative.title)) },
            confirmButton = {
                TextButton(onClick = {
                    group.entries.forEach { viewModel.deleteEntry(it) }
                    showDeleteCollapsedDialog = null
                }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCollapsedDialog = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    // Delete — bulk
    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            icon  = { Icon(Icons.Outlined.Delete, contentDescription = null) },
            title = { Text(stringResource(R.string.pass_list_delete_title)) },
            text  = { Text(stringResource(R.string.pass_list_bulk_delete_text, selectedIds.size)) },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = allSelectableEntries.filter { it.id in selectedIds }
                    viewModel.deleteEntries(toDelete)
                    showBulkDeleteDialog = false
                    exitSelectionMode()
                }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

// ─── Category header ──────────────────────────────────────────────────────────

@Composable
private fun CategoryHeader(category: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Text(
            text       = category,
            style      = MaterialTheme.typography.labelMedium,
            color      = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
    }
}

// ─── Single entry card ────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PasswordCard(
    entry: PasswordEntry,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    ListItem(
        headlineContent = {
            Text(entry.title, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                text     = entry.username.ifBlank { entry.url }
                    .ifBlank { stringResource(R.string.pass_list_no_username) },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color    = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent  = {
            if (selectionMode) {
                Checkbox(checked = isSelected, onCheckedChange = null)
            } else {
                EntryAvatar(letter = entry.title.firstOrNull()?.uppercase() ?: "?")
            }
        },
        trailingContent = {
            if (!selectionMode) {
                IconButton(onClick = onFavoriteToggle) {
                    Icon(
                        if (entry.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.action_favorite),
                        tint     = if (entry.isFavorite) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    )
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp)
}

// ─── Collapsed card (same creds, N URLs) ─────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CollapsedCard(
    group: EntryGroup.Collapsed,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rep = group.representative
    ListItem(
        headlineContent = {
            Text(rep.title, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                text     = rep.username.ifBlank { stringResource(R.string.pass_list_no_username) },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color    = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent  = {
            if (selectionMode) {
                Checkbox(checked = isSelected, onCheckedChange = null)
            } else {
                EntryAvatar(letter = rep.title.firstOrNull()?.uppercase() ?: "?")
            }
        },
        trailingContent = {
            if (!selectionMode) {
                IconButton(onClick = onFavoriteToggle) {
                    Icon(
                        if (rep.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.action_favorite),
                        tint     = if (rep.isFavorite) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    )
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp)
}

// ─── Multi-account group card ─────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupCard(
    group: EntryGroup.Multi,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Count unique accounts (distinct credential pairs), not raw URL entries
    val uniqueAccountCount = remember(group.entries) {
        group.entries.map { it.username to it.password }.toSet().size
    }

    ListItem(
        headlineContent = {
            Text(group.domain, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                text  = stringResource(R.string.group_accounts_count, uniqueAccountCount),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            if (selectionMode) {
                Checkbox(checked = isSelected, onCheckedChange = null)
            } else {
                Box(
                    modifier         = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Folder, null,
                        tint     = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(24.dp))
                }
            }
        },
        trailingContent = {
            if (!selectionMode) {
                Icon(Icons.Outlined.ChevronRight, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    )
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp)
}

// ─── Shared helpers ───────────────────────────────────────────────────────────
// rememberClipboardCopy, EntryAvatar, DetailRow, PasskeyLinkedBadge → EntryDetailSheet.kt

@Composable
private fun EmptyState(hasSearch: Boolean) {
    Column(
        modifier            = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector        = if (hasSearch) Icons.Outlined.SearchOff else Icons.Outlined.VpnKey,
            contentDescription = null,
            modifier           = Modifier.size(64.dp),
            tint               = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text  = if (hasSearch) stringResource(R.string.pass_list_empty_search_title)
                    else stringResource(R.string.pass_list_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!hasSearch) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.pass_list_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
