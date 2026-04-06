package com.dawidggs.onedroidkeychain.compat

import android.os.Build

/**
 * API-level gating for Passkey / FIDO2 functionality.
 *
 * Passkey credential provider APIs require API 34 (Android 14 Upside Down Cake):
 * [android.service.credentials.CredentialProviderService],
 * [androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest], etc.
 *
 * When [supported] is false:
 * - The passkey tab is hidden in the UI.
 * - The manifest entries for [com.dawidggs.onedroidkeychain.util.passkeys.PasskeyCredentialService]
 *   and [com.dawidggs.onedroidkeychain.util.passkeys.PasskeyProcessingActivity] are present
 *   but never reached at runtime (suppressed via tools:ignore="NewApi").
 */
object PasskeysCompat {

    /**
     * True on Android 14+ (API 34).
     */
    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE   // 34
}
