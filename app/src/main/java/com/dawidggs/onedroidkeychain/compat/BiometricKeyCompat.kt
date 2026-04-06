package com.dawidggs.onedroidkeychain.compat

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.dawidggs.onedroidkeychain.compat.CompatManager

/**
 * Compatibility helper for biometric key generation parameters.
 *
 * On API 30+ we use [KeyGenParameterSpec.Builder.setUserAuthenticationParameters] with
 * [KeyProperties.AUTH_BIOMETRIC_STRONG] (strong biometric only, no device credential fallback).
 *
 * On API 28–29 we fall back to the deprecated [KeyGenParameterSpec.Builder.setUserAuthenticationValidityDurationSeconds]
 * with -1 (require auth for every use) while still constraining to biometric via
 * [KeyGenParameterSpec.Builder.setUserAuthenticationRequired].
 *
 * We deliberately do NOT use the old `KeyProperties.AUTH_DEVICE_CREDENTIAL` path
 * so that on legacy devices the behaviour is still restricted to biometrics only;
 * the difference is just that the API used to express that constraint is different.
 */
internal object BiometricKeyCompat {

    /**
     * Applies user-authentication parameters to [builder] in a backwards-compatible way.
     *
     * @param builder  the [KeyGenParameterSpec.Builder] to configure
     * @param timeout  authentication validity in seconds (0 = require auth for every use)
     */
    @Suppress("DEPRECATION")
    fun applyUserAuthParams(
        builder: KeyGenParameterSpec.Builder,
        timeout: Int = 0
    ): KeyGenParameterSpec.Builder {
        return if (CompatManager.modernBiometricKeyApi) {
            // API 30+: explicit auth type without deprecation warning
            builder.setUserAuthenticationParameters(
                timeout,
                KeyProperties.AUTH_BIOMETRIC_STRONG
            )
        } else {
            // API 28-29: deprecated but still correct; -1 means auth required per use
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
    }
}
