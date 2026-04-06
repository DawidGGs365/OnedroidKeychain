package com.dawidggs.onedroidkeychain.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.compat.PasskeysCompat

@Composable
fun BottomBar(
    selectedTab: Tab,
    onTabSelected: (Tab) -> Unit
) {
    NavigationBar {
        NavigationBarItem(
            selected = selectedTab == Tab.PASSWORDS,
            onClick  = { onTabSelected(Tab.PASSWORDS) },
            icon = {
                Icon(
                    if (selectedTab == Tab.PASSWORDS) Icons.Filled.Password
                    else Icons.Outlined.Password,
                    stringResource(R.string.nav_passwords)
                )
            },
            label = { Text(stringResource(R.string.nav_passwords)) }
        )
        if (PasskeysCompat.supported) {
            NavigationBarItem(
                selected = selectedTab == Tab.PASSKEYS,
                onClick  = { onTabSelected(Tab.PASSKEYS) },
                icon = {
                    Icon(
                        if (selectedTab == Tab.PASSKEYS) Icons.Filled.Fingerprint
                        else Icons.Outlined.Fingerprint,
                        stringResource(R.string.nav_passkeys)
                    )
                },
                label = { Text(stringResource(R.string.nav_passkeys)) }
            )
        }
        NavigationBarItem(
            selected = selectedTab == Tab.AUTHENTICATOR,
            onClick  = { onTabSelected(Tab.AUTHENTICATOR) },
            icon = {
                Icon(
                    if (selectedTab == Tab.AUTHENTICATOR) Icons.Filled.Key
                    else Icons.Outlined.Key,
                    stringResource(R.string.nav_authenticator)
                )
            },
            label = { Text(stringResource(R.string.nav_authenticator)) }
        )
    }
}
