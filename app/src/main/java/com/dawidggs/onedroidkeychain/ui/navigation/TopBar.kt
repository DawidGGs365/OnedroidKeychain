package com.dawidggs.onedroidkeychain.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.dawidggs.onedroidkeychain.AppViewModel
import com.dawidggs.onedroidkeychain.R

data class SecurityBadgeState(
    val hasIssues: Boolean,
    val issueCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(
    selectedTab: Tab,
    securityState: SecurityBadgeState,
    securityCheckupEnabled: Boolean,
    onNavigateToSecurityCheckup: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    TopAppBar(
        title = {
            Text(
                stringResource(
                    when (selectedTab) {
                        Tab.PASSWORDS     -> R.string.nav_passwords
                        Tab.PASSKEYS      -> R.string.nav_passkeys
                        Tab.AUTHENTICATOR -> R.string.nav_authenticator
                    }
                ),
                fontWeight = FontWeight.Bold
            )
        },
        actions = {
            if (securityCheckupEnabled) {
                BadgedBox(
                    badge = {
                        if (securityState.hasIssues) {
                            Badge { Text(securityState.issueCount.toString()) }
                        }
                    }
                ) {
                    IconButton(onClick = onNavigateToSecurityCheckup) {
                        Icon(
                            Icons.Outlined.Shield,
                            stringResource(R.string.action_security_checkup),
                            tint = if (securityState.hasIssues) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            IconButton(onClick = onNavigateToSettings) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.action_settings))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    )
}
