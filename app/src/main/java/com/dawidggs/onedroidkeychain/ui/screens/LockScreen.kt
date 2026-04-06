package com.dawidggs.onedroidkeychain.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.security.BiometricHelper
import com.dawidggs.onedroidkeychain.util.security.BiometricResult
import com.dawidggs.onedroidkeychain.util.passwords.PasswordGenerator
import com.dawidggs.onedroidkeychain.AppState
import com.dawidggs.onedroidkeychain.AppViewModel
import kotlinx.coroutines.launch

@Composable
fun LockScreen(
    viewModel: AppViewModel,
    activity: FragmentActivity
) {
    val appState           by viewModel.appState.collectAsStateWithLifecycle()
    val authError          by viewModel.authError.collectAsStateWithLifecycle()
    val scope              = rememberCoroutineScope()

    val isSetup            = appState == AppState.Setup
    val biometricAvailable = remember { BiometricHelper.canAuthenticate(activity) }
    val biometricEnabled   = remember { viewModel.isBiometricEnabled() }

    var password           by remember { mutableStateOf("") }
    var confirmPassword    by remember { mutableStateOf("") }
    var passwordVisible    by remember { mutableStateOf(false) }

    // Resolve biometric strings outside the suspend lambda so they're available at compose time
    val biometricTitle     = stringResource(R.string.lock_biometric_title)
    val biometricSubtitle  = stringResource(R.string.lock_biometric_subtitle)
    val biometricNegative  = stringResource(R.string.lock_biometric_negative)

    LaunchedEffect(appState) {
        if (appState == AppState.Locked && biometricEnabled && biometricAvailable) {
            kotlinx.coroutines.delay(300)
            triggerBiometric(activity, viewModel, biometricTitle, biometricSubtitle, biometricNegative)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Spacer(Modifier.height(24.dp))

            // App icon
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector        = Icons.Filled.Lock,
                    contentDescription = null,
                    modifier           = Modifier.size(40.dp),
                    tint               = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text  = stringResource(if (isSetup) R.string.lock_title_setup else R.string.lock_title_unlock),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text      = stringResource(if (isSetup) R.string.lock_subtitle_setup else R.string.lock_subtitle_unlock),
                style     = MaterialTheme.typography.bodyMedium,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            // Master password field
            OutlinedTextField(
                value         = password,
                onValueChange = { password = it; viewModel.clearAuthError() },
                label         = { Text(stringResource(R.string.lock_field_master_password)) },
                leadingIcon   = { Icon(Icons.Outlined.Key, contentDescription = null) },
                trailingIcon  = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(R.string.lock_toggle_visibility)
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None
                                       else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction    = if (isSetup) ImeAction.Next else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (!isSetup) viewModel.authenticateWithPassword(password) }
                ),
                modifier   = Modifier.fillMaxWidth(),
                singleLine = true,
                isError    = authError != null
            )

            // Confirm field (setup only)
            AnimatedVisibility(visible = isSetup) {
                OutlinedTextField(
                    value         = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label         = { Text(stringResource(R.string.lock_field_confirm_password)) },
                    leadingIcon   = { Icon(Icons.Outlined.Key, contentDescription = null) },
                    visualTransformation = if (passwordVisible) VisualTransformation.None
                                           else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction    = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (password == confirmPassword && password.length >= 8)
                                viewModel.authenticateWithPassword(password)
                        }
                    ),
                    modifier   = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError    = confirmPassword.isNotEmpty() && password != confirmPassword
                )
            }

            // Password strength (setup only)
            AnimatedVisibility(visible = isSetup && password.isNotEmpty()) {
                PasswordStrengthBar(password = password)
            }

            // Auth error message
            AnimatedVisibility(visible = authError != null) {
                Text(
                    text      = authError ?: "",
                    color     = MaterialTheme.colorScheme.error,
                    style     = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }

            // Recovery warning (setup only)
            AnimatedVisibility(visible = isSetup) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
                    )
                ) {
                    Row(
                        modifier              = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Warning, null,
                            tint     = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text  = stringResource(R.string.lock_warning_no_recovery),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Primary action button
            Button(
                onClick = {
                    if (isSetup) {
                        if (password.length >= 8 && password == confirmPassword)
                            viewModel.authenticateWithPassword(password)
                    } else {
                        viewModel.authenticateWithPassword(password)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                enabled  = password.isNotEmpty() &&
                           (!isSetup || (confirmPassword == password && password.length >= 8))
            ) {
                Text(stringResource(if (isSetup) R.string.lock_button_create_vault else R.string.lock_button_unlock))
            }

            // "or" divider before biometrics
            AnimatedVisibility(visible = !isSetup && biometricEnabled && biometricAvailable) {
                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f))
                    Text(
                        text  = stringResource(R.string.common_or),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f))
                }
            }

            // Biometric button
            AnimatedVisibility(visible = !isSetup && biometricEnabled && biometricAvailable) {
                OutlinedButton(
                    onClick  = {
                        scope.launch {
                            triggerBiometric(activity, viewModel, biometricTitle, biometricSubtitle, biometricNegative)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Icon(
                        Icons.Outlined.Fingerprint,
                        contentDescription = stringResource(R.string.lock_biometric_icon_desc),
                        modifier           = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.common_use_biometrics))
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

private suspend fun triggerBiometric(
    activity: FragmentActivity,
    viewModel: AppViewModel,
    title: String,
    subtitle: String,
    negativeButtonText: String
) {
    // Get a decryption cipher initialised with the stored IV — this is what proves
    // the biometric key exists and was enrolled for this vault.
    val cipher = viewModel.getBiometricDecryptCipher() ?: run {
        // No stored credentials yet (user enabled biometrics but key was never
        // encrypted, e.g. after a reinstall). Fall back to password.
        viewModel.showBiometricSetupRequired()
        return
    }

    when (val result = BiometricHelper.authenticateWithCipher(
        activity           = activity,
        cipher             = cipher,
        title              = title,
        subtitle           = subtitle,
        negativeButtonText = negativeButtonText
    )) {
        is BiometricResult.SuccessWithCipher -> viewModel.authenticateWithBiometrics(result.cipher)
        else -> { /* user cancelled or error — stay on lock screen */ }
    }
}

@Composable
internal fun PasswordStrengthBar(password: String) {
    val strength = remember(password) {
        PasswordGenerator.calculateStrength(password)
    }
    val color = when (strength) {
        PasswordGenerator.PasswordStrength.WEAK        -> MaterialTheme.colorScheme.error
        PasswordGenerator.PasswordStrength.MEDIUM      -> MaterialTheme.colorScheme.tertiary
        PasswordGenerator.PasswordStrength.STRONG      -> Color(0xFF4CAF50)
        PasswordGenerator.PasswordStrength.VERY_STRONG -> Color(0xFF2E7D32)
    }
    val strengthLabel = stringResource(strength.labelRes)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LinearProgressIndicator(
            progress = { strength.fraction },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small),
            color    = color
        )
        Text(
            text  = stringResource(R.string.lock_password_strength, strengthLabel),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}
