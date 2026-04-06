package com.dawidggs.onedroidkeychain.compat

import android.os.Build

/**
 * Single source of truth for API-level feature gates.
 *
 * Consumers should import only this object rather than scattering
 * [Build.VERSION.SDK_INT] checks across the codebase.
 *
 * Passkey-specific gating lives in [PasskeysCompat].
 */
object CompatManager {

    /**
     * True on Android 11+ (API 30).
     * Controls which biometric key-generation API is used inside [BiometricKeyCompat].
     */
    val modernBiometricKeyApi: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R                  // 30

    /**
     * True on Android 13+ (API 33).
     * Controls which Autofill Dataset / FillResponse builder overloads are used
     * inside [AutofillCompat].
     */
    val modernAutofillApi: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU           // 33
}
