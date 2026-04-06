package com.dawidggs.onedroidkeychain.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.authenticator.TotpEntry
import com.dawidggs.onedroidkeychain.util.authenticator.TotpGenerator
import com.dawidggs.onedroidkeychain.AppViewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AuthenticatorScreen(
    viewModel: AppViewModel,
    onNavigateToEditTotp: (Long) -> Unit,
    contentPadding: PaddingValues = PaddingValues()
) {
    val uiState by viewModel.authState.collectAsStateWithLifecycle()

    var showDeleteDialog by remember { mutableStateOf<TotpEntry?>(null) }
    var showQrDialog     by remember { mutableStateOf<TotpEntry?>(null) }

    val hasEntries  = uiState.entries.isNotEmpty()
    val hasQuery    = uiState.searchQuery.isNotEmpty()
    val showSearch  = uiState.totalEntries > 0

    var manualRefreshTick by remember { mutableIntStateOf(0) }
    var isRefreshing      by remember { mutableStateOf(false) }
    val refreshScope      = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {

        // Search bar
        if (showSearch) {
            OutlinedTextField(
                value         = uiState.searchQuery,
                onValueChange = viewModel::setTotpSearchQuery,
                placeholder   = { Text(stringResource(R.string.auth_search_placeholder)) },
                leadingIcon   = { Icon(Icons.Outlined.Search, null) },
                trailingIcon  = {
                    if (hasQuery) {
                        IconButton(onClick = { viewModel.setTotpSearchQuery("") }) {
                            Icon(Icons.Filled.Clear, stringResource(R.string.pass_list_search_clear))
                        }
                    }
                },
                modifier   = Modifier
                    .fillMaxWidth()
                    .padding(
                        top   = contentPadding.calculateTopPadding() + 8.dp,
                        start = 16.dp, end = 16.dp, bottom = 4.dp
                    ),
                singleLine = true,
                shape      = androidx.compose.foundation.shape.RoundedCornerShape(50)
            )
        }

        if (!hasEntries && !hasQuery) {
            AuthenticatorEmptyState(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        bottom = contentPadding.calculateBottomPadding(),
                        start  = contentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                        end    = contentPadding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
                    )
            )
        } else if (!hasEntries && hasQuery) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.SearchOff, null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.pass_list_empty_search_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh    = {
                    refreshScope.launch {
                        isRefreshing = true
                        manualRefreshTick++
                        delay(600L)
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top    = 4.dp,
                        bottom = contentPadding.calculateBottomPadding() + 88.dp,
                        start  = contentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                        end    = contentPadding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
                    )
                ) {
                    items(uiState.entries, key = { it.id }) { entry ->
                        TotpCard(
                            entry       = entry,
                            refreshTick = manualRefreshTick,
                            onQrExport  = { showQrDialog = entry },
                            onEdit      = { onNavigateToEditTotp(entry.id) },
                            onDelete    = { showDeleteDialog = entry },
                            modifier    = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }

    // QR export dialog
    showQrDialog?.let { entry ->
        QrExportDialog(entry = entry, onDismiss = { showQrDialog = null })
    }

    // Delete confirmation
    showDeleteDialog?.let { entry ->
        val displayName = entry.issuer.ifBlank { entry.accountName }
        AlertDialog(
            onDismissRequest = { showDeleteDialog = null },
            title = { Text(stringResource(R.string.auth_remove_title)) },
            text  = { Text(stringResource(R.string.auth_remove_text, displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTotpEntry(entry)
                    showDeleteDialog = null
                }) { Text(stringResource(R.string.common_remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TotpCard(
    entry: TotpEntry,
    refreshTick: Int = 0,
    onQrExport: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic      = LocalHapticFeedback.current
    val context     = LocalContext.current
    val clipLabel   = stringResource(R.string.clip_label_totp)

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(refreshTick) {
        while (true) {
            now = System.currentTimeMillis()
            delay(200L)
        }
    }

    val code     = remember(now / (entry.period * 1000L)) {
        TotpGenerator.generate(entry.secret, entry.algorithm, entry.digits, entry.period, now)
    }
    val progress = TotpGenerator.periodProgress(entry.period, now)
    val secsLeft = TotpGenerator.secondsRemaining(entry.period, now)

    val displayCode = if (entry.digits == 6)
        "${code.substring(0, 3)} ${code.substring(3)}" else code

    val primaryColor   = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    var showMenu by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .combinedClickable(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText(clipLabel, code))
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showMenu = true
                }
            ),
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = (entry.issuer.ifBlank { entry.accountName }).firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                if (entry.issuer.isNotBlank()) {
                    Text(entry.issuer, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold)
                }
                Text(entry.accountName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = displayCode,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                    color = if (secsLeft <= 5) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.width(12.dp))

            // Countdown ring
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                Canvas(modifier = Modifier.size(44.dp)) {
                    val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    val inset  = stroke.width / 2
                    drawArc(color = surfaceVariant, startAngle = -90f, sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke.width, size.height - stroke.width),
                        style = stroke)
                    drawArc(
                        color = if (secsLeft <= 5) Color(0xFFE53935) else primaryColor,
                        startAngle = -90f,
                        sweepAngle = -360f * progress,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke.width, size.height - stroke.width),
                        style = stroke)
                }
                Text(
                    text = secsLeft.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (secsLeft <= 5) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }

    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.auth_menu_export_qr)) },
            leadingIcon = { Icon(Icons.Outlined.QrCode, null) },
            onClick = { showMenu = false; onQrExport() }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_edit)) },
            leadingIcon = { Icon(Icons.Outlined.Edit, null) },
            onClick = { showMenu = false; onEdit() }
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_remove), color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
            onClick = { showMenu = false; onDelete() }
        )
    }
}

@Composable
private fun QrExportDialog(entry: TotpEntry, onDismiss: () -> Unit) {
    val uri    = entry.toOtpAuthUri()
    val bitmap = remember(uri) { generateQrBitmap(uri) }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.auth_qr_dialog_title),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = if (entry.issuer.isNotBlank()) "${entry.issuer} (${entry.accountName})"
                           else entry.accountName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.auth_qr_content_desc),
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(8.dp))
                    )
                } else {
                    Text(stringResource(R.string.auth_qr_gen_failed),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp))
                }
                Text(stringResource(R.string.auth_qr_keep_private),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.common_close))
                }
            }
        }
    }
}

private fun generateQrBitmap(content: String): Bitmap? = runCatching {
    val size  = 512
    val bits  = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size,
                    mapOf(EncodeHintType.MARGIN to 2))
    val bmp   = createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) for (y in 0 until size) {
        bmp[x, y] = if (bits[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    bmp
}.getOrNull()

@Composable
private fun AuthenticatorEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = Icons.Outlined.Lock, contentDescription = null,
            modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.auth_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.auth_empty_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
    }
}
