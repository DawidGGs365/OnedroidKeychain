package com.dawidggs.onedroidkeychain.ui.screens

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import com.dawidggs.onedroidkeychain.util.passwords.DomainUtil
import com.dawidggs.onedroidkeychain.AppViewModel
import com.dawidggs.onedroidkeychain.SecurityCheckupUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityCheckupScreen(
    viewModel: AppViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToEdit: (Long) -> Unit
) {
    val state by viewModel.securityState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.security_checkup_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
        LazyColumn(
            modifier       = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top    = padding.calculateTopPadding() + 16.dp,
                bottom = padding.calculateBottomPadding() + 32.dp,
                start  = 16.dp, end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Summary card ─────────────────────────────────────────────────
            item(key = "summary") {
                SummaryCard(state)
            }

            // ── Duplicate passwords section ───────────────────────────────────
            if (state.duplicatePasswordGroups.isNotEmpty()) {
                item(key = "dup_header") {
                    SectionHeader(
                        icon  = Icons.Outlined.ContentCopy,
                        tint  = MaterialTheme.colorScheme.error,
                        title = stringResource(R.string.security_checkup_section_reused),
                        desc  = stringResource(R.string.security_checkup_section_reused_desc)
                    )
                }

                itemsIndexed(
                    items = state.duplicatePasswordGroups,
                    key   = { i, _ -> "dup_$i" }
                ) { _, group ->
                    DuplicateGroupCard(
                        group          = group,
                        onGoToService  = { url ->
                            val changeUrl = DomainUtil.changePasswordUrl(url)
                            if (changeUrl.isNotBlank()) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, changeUrl.toUri())
                                    )
                                }
                            }
                        },
                        onEdit         = onNavigateToEdit
                    )
                }
            }

            // ── Weak passwords section ────────────────────────────────────────
            if (state.weakPasswordEntries.isNotEmpty()) {
                item(key = "weak_header") {
                    SectionHeader(
                        icon  = Icons.Outlined.Warning,
                        tint  = MaterialTheme.colorScheme.tertiary,
                        title = stringResource(R.string.security_checkup_section_weak),
                        desc  = stringResource(R.string.security_checkup_section_weak_desc)
                    )
                }

                itemsIndexed(
                    items = state.weakPasswordEntries,
                    key   = { _, e -> "weak_${e.id}" }
                ) { _, entry ->
                    WeakPasswordCard(entry = entry, onEdit = { onNavigateToEdit(entry.id) })
                }
            }
        } // end LazyColumn
        } // end else
    }
}

// ─── Summary card ─────────────────────────────────────────────────────────────

@Composable
private fun SummaryCard(state: SecurityCheckupUiState) {
    val isGood = !state.hasIssues
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = if (isGood) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.errorContainer
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier         = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        if (isGood) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                        else        MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isGood) Icons.Outlined.VerifiedUser else Icons.Outlined.GppBad,
                    contentDescription = null,
                    modifier    = Modifier.size(28.dp),
                    tint        = if (isGood) MaterialTheme.colorScheme.primary
                                  else        MaterialTheme.colorScheme.error
                )
            }
            Column {
                Text(
                    text       = if (isGood) stringResource(R.string.security_checkup_all_good_title)
                                 else        stringResource(R.string.security_checkup_issues_title, state.issueCount),
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color      = if (isGood) MaterialTheme.colorScheme.onPrimaryContainer
                                 else        MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text  = if (isGood) stringResource(R.string.security_checkup_all_good_subtitle)
                            else        stringResource(
                                R.string.security_checkup_issues_breakdown,
                                state.duplicatePasswordGroups.size,
                                state.weakPasswordEntries.size
                            ),
                    style = MaterialTheme.typography.bodySmall,
                    color = (if (isGood) MaterialTheme.colorScheme.onPrimaryContainer
                             else        MaterialTheme.colorScheme.onErrorContainer).copy(alpha = 0.8f)
                )
            }
        }
    }
}

// ─── Section header ───────────────────────────────────────────────────────────

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    desc: String
) {
    Row(
        modifier          = Modifier.padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(desc, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ─── Duplicate password group card ───────────────────────────────────────────

@Composable
private fun DuplicateGroupCard(
    group: List<PasswordEntry>,
    onGoToService: (String) -> Unit,
    onEdit: (Long) -> Unit
) {
    var expanded by remember { mutableStateOf(true) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column {
            // Header row – shows count and toggles expand
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment    = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment    = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier         = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.errorContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text       = group.size.toString(),
                            style      = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Column {
                        Text(
                            stringResource(R.string.security_checkup_reused_in, group.size),
                            style      = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            // Show services as a short list
                            text  = group.joinToString(" · ") { it.title }.let {
                                if (it.length > 60) it.take(57) + "…" else it
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    null, tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter   = expandVertically(),
                exit    = shrinkVertically()
            ) {
                Column {
                    HorizontalDivider(thickness = 0.5.dp)
                    group.forEachIndexed { idx, entry ->
                        DuplicateEntryRow(
                            entry         = entry,
                            onGoToService = { onGoToService(entry.url) },
                            onEdit        = { onEdit(entry.id) }
                        )
                        if (idx < group.lastIndex) {
                            HorizontalDivider(
                                modifier  = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateEntryRow(
    entry: PasswordEntry,
    onGoToService: () -> Unit,
    onEdit: () -> Unit
) {
    Row(
        modifier             = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment    = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Avatar
        Box(
            modifier         = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text       = entry.title.firstOrNull()?.uppercase() ?: "?",
                style      = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color      = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(entry.title,
                style      = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines   = 1, overflow = TextOverflow.Ellipsis)
            if (entry.username.isNotBlank()) {
                Text(entry.username,
                    style   = MaterialTheme.typography.bodySmall,
                    color   = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // Actions
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            if (entry.url.isNotBlank()) {
                IconButton(onClick = onGoToService) {
                    Icon(Icons.Outlined.OpenInBrowser,
                        stringResource(R.string.security_checkup_go_to_service),
                        tint     = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp))
                }
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit,
                    stringResource(R.string.common_edit),
                    tint     = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ─── Weak password card ───────────────────────────────────────────────────────

@Composable
private fun WeakPasswordCard(
    entry: PasswordEntry,
    onEdit: () -> Unit
) {
    Card(
        modifier  = Modifier.fillMaxWidth(),
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier             = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment    = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier         = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text       = entry.title.firstOrNull()?.uppercase() ?: "?",
                    style      = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color      = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(entry.title,
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines   = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text  = stringResource(R.string.security_checkup_weak_length, entry.password.length),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit,
                    stringResource(R.string.common_edit),
                    tint     = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp))
            }
        }
    }
}
