package com.dawidggs.onedroidkeychain.util.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.crypto.Cipher
import kotlin.coroutines.resume

sealed class BiometricResult {
    object Success : BiometricResult()
    data class SuccessWithCipher(val cipher: Cipher) : BiometricResult()
    data class Error(val code: Int, val message: String) : BiometricResult()
    object NotAvailable : BiometricResult()
}

object BiometricHelper {

    fun canAuthenticate(activity: FragmentActivity): Boolean =
        BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) ==
                BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Simple biometric prompt without a CryptoObject (used for verify-identity flows
     * such as the key reveal dialog).
     */
    suspend fun authenticate(
        activity: FragmentActivity,
        title: String = "Authenticate",
        subtitle: String = "Use your biometric credential",
        negativeButtonText: String = "Cancel"
    ): BiometricResult = suspendCancellableCoroutine { cont ->

        if (BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) !=
            BiometricManager.BIOMETRIC_SUCCESS) {
            cont.resume(BiometricResult.NotAvailable)
            return@suspendCancellableCoroutine
        }

        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (cont.isActive) cont.resume(BiometricResult.Success)
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (cont.isActive) cont.resume(BiometricResult.Error(errorCode, errString.toString()))
                }
                override fun onAuthenticationFailed() { /* prompt stays open */ }
            })

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(info)
        cont.invokeOnCancellation { prompt.cancelAuthentication() }
    }

    /**
     * Biometric prompt backed by a CryptoObject. Used for encrypt/decrypt flows.
     * Returns [BiometricResult.SuccessWithCipher] containing the authenticated cipher.
     */
    suspend fun authenticateWithCipher(
        activity: FragmentActivity,
        cipher: Cipher,
        title: String,
        subtitle: String,
        negativeButtonText: String
    ): BiometricResult = suspendCancellableCoroutine { cont ->

        if (BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) !=
            BiometricManager.BIOMETRIC_SUCCESS) {
            cont.resume(BiometricResult.NotAvailable)
            return@suspendCancellableCoroutine
        }

        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authenticatedCipher = result.cryptoObject?.cipher
                    if (cont.isActive) {
                        if (authenticatedCipher != null)
                            cont.resume(BiometricResult.SuccessWithCipher(authenticatedCipher))
                        else
                            cont.resume(BiometricResult.Error(-1, "No cipher in result"))
                    }
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (cont.isActive) cont.resume(BiometricResult.Error(errorCode, errString.toString()))
                }
                override fun onAuthenticationFailed() { /* prompt stays open */ }
            })

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        cont.invokeOnCancellation { prompt.cancelAuthentication() }
    }
}
