package com.dawidggs.onedroidkeychain

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dawidggs.onedroidkeychain.ui.navigation.BottomBar
import com.dawidggs.onedroidkeychain.ui.navigation.Tab
import com.dawidggs.onedroidkeychain.ui.navigation.TopBar
import com.dawidggs.onedroidkeychain.ui.navigation.SecurityBadgeState
import com.dawidggs.onedroidkeychain.ui.screens.*
import com.dawidggs.onedroidkeychain.ui.theme.AppTheme
import com.dawidggs.onedroidkeychain.compat.PasskeysCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

object Routes {
    const val LOCK            = "lock"
    const val MAIN            = "main"
    const val ADD             = "add"
    const val EDIT            = "edit/{entryId}"
    const val SETTINGS        = "settings"
    const val ABOUT           = "about"
    const val ADD_TOTP        = "add_totp"
    const val EDIT_TOTP       = "edit_totp/{totpId}"
    const val GROUP_DETAIL    = "group_detail/{domain}"
    const val SECURITY_CHECKUP = "security_checkup"
    fun edit(id: Long)        = "edit/$id"
    fun editTotp(id: Long)    = "edit_totp/$id"
    fun groupDetail(domain: String) = "group_detail/${android.net.Uri.encode(domain)}"
}

class MainActivity : FragmentActivity() {
    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            AppTheme(themeMode = themeMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    VaultNavHost(viewModel = viewModel, activity = this)
                }
            }
        }
    }
}

@Composable
fun VaultNavHost(viewModel: AppViewModel, activity: FragmentActivity) {
    val appState    by viewModel.appState.collectAsStateWithLifecycle()
    val navController = rememberNavController()

    LaunchedEffect(appState) {
        when (appState) {
            AppState.Loading -> Unit
            AppState.Setup, AppState.Locked ->
                navController.navigate(Routes.LOCK) { popUpTo(0) { inclusive = true } }
            AppState.Unlocked ->
                navController.navigate(Routes.MAIN) { popUpTo(0) { inclusive = true } }
        }
    }

    NavHost(
        navController        = navController,
        startDestination     = Routes.LOCK,
        enterTransition      = { slideInHorizontally { it }   + fadeIn()  },
        exitTransition       = { slideOutHorizontally { -it } + fadeOut() },
        popEnterTransition   = { slideInHorizontally { -it }  + fadeIn()  },
        popExitTransition    = { slideOutHorizontally { it }  + fadeOut() }
    ) {
        composable(Routes.LOCK) { LockScreen(viewModel = viewModel, activity = activity) }
        composable(Routes.MAIN) {
            MainTabHost(
                viewModel                 = viewModel,
                onNavigateToAdd           = { navController.navigate(Routes.ADD) },
                onNavigateToEdit          = { id -> navController.navigate(Routes.edit(id)) },
                onNavigateToSettings      = { navController.navigate(Routes.SETTINGS) },
                onNavigateToAddTotp       = { navController.navigate(Routes.ADD_TOTP) },
                onNavigateToEditTotp      = { id -> navController.navigate(Routes.editTotp(id)) },
                onNavigateToGroupDetail   = { domain -> navController.navigate(Routes.groupDetail(domain)) },
                onNavigateToSecurityCheckup = { navController.navigate(Routes.SECURITY_CHECKUP) }
            )
        }
        composable(Routes.ADD) {
            AddEditPasswordScreen(viewModel = viewModel, entryId = null,
                onNavigateBack = { navController.popBackStack() })
        }
        composable(Routes.EDIT,
            arguments = listOf(navArgument("entryId") { type = NavType.LongType })
        ) { back ->
            AddEditPasswordScreen(viewModel = viewModel,
                entryId = back.arguments?.getLong("entryId"),
                onNavigateBack = { navController.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(viewModel = viewModel, activity = activity,
                onNavigateBack    = { navController.popBackStack() },
                onNavigateToAbout = { navController.navigate(Routes.ABOUT) },
                onLockApp         = { viewModel.lockApp() })
        }
        composable(Routes.ABOUT) {
            AboutScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable(Routes.ADD_TOTP) {
            AddEditTotpScreen(viewModel = viewModel, entryId = null,
                onNavigateBack = { navController.popBackStack() })
        }
        composable(Routes.EDIT_TOTP,
            arguments = listOf(navArgument("totpId") { type = NavType.LongType })
        ) { back ->
            AddEditTotpScreen(viewModel = viewModel,
                entryId = back.arguments?.getLong("totpId"),
                onNavigateBack = { navController.popBackStack() })
        }
        composable(
            Routes.GROUP_DETAIL,
            arguments = listOf(navArgument("domain") { type = NavType.StringType })
        ) { back ->
            val domain = back.arguments?.getString("domain") ?: return@composable
            GroupDetailScreen(
                viewModel        = viewModel,
                domain           = domain,
                onNavigateBack   = { navController.popBackStack() },
                onNavigateToEdit = { id -> navController.navigate(Routes.edit(id)) }
            )
        }
        composable(Routes.SECURITY_CHECKUP) {
            SecurityCheckupScreen(
                viewModel        = viewModel,
                onNavigateBack   = { navController.popBackStack() },
                onNavigateToEdit = { id -> navController.navigate(Routes.edit(id)) }
            )
        }
    }
}

// ─── Expandable FAB item data ─────────────────────────────────────────────────

private data class FabItem(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val onClick: () -> Unit
)

// ─── Expandable FAB ───────────────────────────────────────────────────────────

@Composable
private fun ExpandableFab(
    items: List<FabItem>,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = tween(200),
        label = "fab_rotation"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sub-items — animate each one in/out
        items.forEach { item ->
            AnimatedVisibility(
                visible = expanded,
                enter   = fadeIn(tween(150)) + slideInVertically(tween(150)) { it / 2 },
                exit    = fadeOut(tween(100)) + slideOutVertically(tween(100)) { it / 2 }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Label chip
                    Surface(
                        shape   = MaterialTheme.shapes.small,
                        color   = MaterialTheme.colorScheme.surfaceVariant,
                        shadowElevation = 2.dp
                    ) {
                        Text(
                            text     = item.label,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style    = MaterialTheme.typography.labelLarge,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SmallFloatingActionButton(
                        onClick = { expanded = false; item.onClick() },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor   = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Icon(item.icon, contentDescription = item.label)
                    }
                }
            }
        }

        // Main FAB — rotates + → ×
        FloatingActionButton(onClick = { expanded = !expanded }) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = if (expanded) stringResource(R.string.common_close)
                                     else stringResource(R.string.fab_menu_open),
                modifier = Modifier.rotate(rotation)
            )
        }
    }
}

// ─── Main tab scaffold ────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTabHost(
    viewModel: AppViewModel,
    onNavigateToAdd:      () -> Unit,
    onNavigateToEdit:     (Long) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAddTotp:  () -> Unit,
    onNavigateToEditTotp: (Long) -> Unit,
    onNavigateToGroupDetail: (String) -> Unit,
    onNavigateToSecurityCheckup: () -> Unit,
) {
    val context = LocalContext.current
    val authScanPrompt = stringResource(R.string.auth_scan_prompt)
    var selectedTab by remember { mutableStateOf(Tab.PASSWORDS) }

    // On legacy devices passkeys tab is hidden — reset if somehow stuck there
    LaunchedEffect(PasskeysCompat.supported) {
        if (!PasskeysCompat.supported && selectedTab == Tab.PASSKEYS) {
            selectedTab = Tab.PASSWORDS
        }
    }

    val securityState          by viewModel.securityState.collectAsStateWithLifecycle()
    val securityCheckupEnabled by viewModel.securityCheckupEnabled.collectAsStateWithLifecycle()

    // Snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.exportImportMessage.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

    // CSV import launcher (Passwords tab FAB)
    var pendingImportUri        by remember { mutableStateOf<Uri?>(null) }
    var pendingImportHasDupes   by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val hasDupes = viewModel.hasPasswordImportDuplicates(context, uri)
                if (hasDupes) {
                    pendingImportHasDupes = true
                    pendingImportUri = uri
                } else {
                    viewModel.importFromCsv(context, uri, merge = true)
                }
            }
        }
    }

    // QR scanner (Authenticator tab FAB)
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { viewModel.importTotpFromUri(it) }
    }

    Scaffold(
        topBar = {
            TopBar(
                selectedTab                 = selectedTab,
                securityState               = SecurityBadgeState(securityState.hasIssues, securityState.issueCount),
                securityCheckupEnabled      = securityCheckupEnabled,
                onNavigateToSecurityCheckup = onNavigateToSecurityCheckup,
                onNavigateToSettings        = onNavigateToSettings
            )
        },
        bottomBar = {
            BottomBar(
                selectedTab   = selectedTab,
                onTabSelected = { selectedTab = it }
            )
        },
        floatingActionButton = {
            when (selectedTab) {
                Tab.PASSWORDS -> ExpandableFab(
                    items = listOf(
                        FabItem(
                            icon    = Icons.Outlined.Download,
                            label   = stringResource(R.string.action_import_csv),
                            onClick = {
                                importLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "*/*"))
                            }
                        ),
                        FabItem(
                            icon    = Icons.Outlined.Password,
                            label   = stringResource(R.string.action_add_password),
                            onClick = onNavigateToAdd
                        )
                    )
                )
                Tab.PASSKEYS -> { /* Passkeys are created by external sites/apps */ }
                Tab.AUTHENTICATOR -> ExpandableFab(
                    items = listOf(
                        FabItem(
                            icon    = Icons.Outlined.QrCodeScanner,
                            label   = stringResource(R.string.action_scan_qr),
                            onClick = {
                                val opts = ScanOptions().apply {
                                    setPrompt(authScanPrompt)
                                    setBeepEnabled(false)
                                    setOrientationLocked(true)
                                }
                                scanLauncher.launch(opts)
                            }
                        ),
                        FabItem(
                            icon    = Icons.Outlined.Edit,
                            label   = stringResource(R.string.action_add_account),
                            onClick = onNavigateToAddTotp
                        )
                    )
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        AnimatedContent(
            targetState   = selectedTab,
            transitionSpec = {
                val toRight = targetState.ordinal > initialState.ordinal
                (slideInHorizontally(tween(280)) { if (toRight) it else -it } +
                 fadeIn(tween(280))) togetherWith
                (slideOutHorizontally(tween(280)) { if (toRight) -it else it } +
                 fadeOut(tween(140)))
            },
            label = "tab_transition"
        ) { tab ->
            when (tab) {
                Tab.PASSWORDS ->
                    PasswordListScreen(
                        viewModel               = viewModel,
                        onNavigateToEdit        = onNavigateToEdit,
                        onNavigateToGroupDetail = onNavigateToGroupDetail,
                        contentPadding          = padding
                    )
                Tab.PASSKEYS ->
                    PasskeyListScreen(
                        viewModel      = viewModel,
                        contentPadding = padding
                    )
                Tab.AUTHENTICATOR ->
                    AuthenticatorScreen(
                        viewModel            = viewModel,
                        onNavigateToEditTotp = onNavigateToEditTotp,
                        contentPadding       = padding
                    )
            }
        }
    }

    // Import confirmation dialog — only shown when the CSV has duplicate entries
    if (pendingImportHasDupes) {
        pendingImportUri?.let { uri ->
            AlertDialog(
                onDismissRequest = { pendingImportUri = null; pendingImportHasDupes = false },
                title = { Text(stringResource(R.string.pass_list_import_title)) },
                text  = { Text(stringResource(R.string.pass_list_import_text)) },
                confirmButton = {
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        TextButton(onClick = {
                            pendingImportUri = null; pendingImportHasDupes = false
                        }) {
                            Text(stringResource(R.string.common_cancel))
                        }
                        TextButton(onClick = {
                            viewModel.importFromCsv(context, uri, merge = false)
                            pendingImportUri = null; pendingImportHasDupes = false
                        }) {
                            Text(stringResource(R.string.pass_list_import_replace),
                                color = MaterialTheme.colorScheme.error)
                        }
                        TextButton(onClick = {
                            viewModel.importFromCsv(context, uri, merge = true)
                            pendingImportUri = null; pendingImportHasDupes = false
                        }) {
                            Text(stringResource(R.string.pass_list_import_merge))
                        }
                    }
                }
            )
        }
    }
}
