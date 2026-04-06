package com.dawidggs.onedroidkeychain.util.passkeys

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PublicKeyCredential
import androidx.credentials.provider.PendingIntentHandler
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.dawidggs.onedroidkeychain.AppState
import com.dawidggs.onedroidkeychain.AppViewModel
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.ui.screens.LockScreen
import com.dawidggs.onedroidkeychain.ui.theme.AppTheme
import com.dawidggs.onedroidkeychain.util.VaultDatabase
import com.dawidggs.onedroidkeychain.util.security.BiometricHelper
import com.dawidggs.onedroidkeychain.util.security.BiometricResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Transparent activity that executes the actual WebAuthn create or get operation.
 *
 * Called via a PendingIntent from [PasskeyCredentialService].
 * The activity:
 *  1. If the vault is locked, shows the existing [LockScreen] inline so the user can unlock.
 *  2. Once unlocked, optionally authenticates via biometrics for the specific operation.
 *  3. Performs the cryptographic operation.
 *  4. Returns the result via [PendingIntentHandler] and finishes.
 */
@RequiresApi(34)
class PasskeyProcessingActivity : FragmentActivity() {

    companion object {
        const val EXTRA_MODE              = "mode"
        const val EXTRA_CREATE_REQUEST_JSON = "create_request_json"
        const val EXTRA_GET_REQUEST_JSON  = "get_request_json"
        const val EXTRA_CREDENTIAL_ID     = "credential_id"

        const val MODE_CREATE = "create"
        const val MODE_GET    = "get"

        const val REQ_CREATE = 1001
        const val REQ_GET    = 2000  // + entry id

        const val EXTRA_ORIGIN = "origin"
    }

    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (VaultDatabase.isOpen()) {
            dispatchMode()
        } else {
            // Vault locked — show the existing LockScreen, then proceed once unlocked
            setContent {
                AppTheme {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        val appState by viewModel.appState.collectAsStateWithLifecycle()

                        LaunchedEffect(appState) {
                            if (appState == AppState.Unlocked) dispatchMode()
                        }

                        LockScreen(viewModel = viewModel, activity = this@PasskeyProcessingActivity)
                    }
                }
            }
        }
    }

    private fun dispatchMode() {
        when (intent.getStringExtra(EXTRA_MODE)) {
            MODE_CREATE -> handleCreate()
            MODE_GET    -> handleGet()
            else        -> { setResult(RESULT_CANCELED); finish() }
        }
    }

    // ─── Create ───────────────────────────────────────────────────────────────

    private fun handleCreate() {
        val requestJson = intent.getStringExtra(EXTRA_CREATE_REQUEST_JSON)
            ?: return cancelAndFinish()

        lifecycleScope.launch {
            // Ask user to confirm the passkey creation with biometrics
            val authOk = authenticate(
                title    = getString(com.dawidggs.onedroidkeychain.R.string.passkey_create_biometric_title),
                subtitle = getString(com.dawidggs.onedroidkeychain.R.string.passkey_create_biometric_subtitle)
            )
            if (!authOk) { cancelAndFinish(); return@launch }

            val result = withContext(Dispatchers.IO) {
                runCatching { createPasskey(requestJson) }
            }

            result.fold(
                onSuccess = { (response, entry) ->
                    try {
                        withContext(Dispatchers.IO) {
                            VaultDatabase.getInstance()?.passkeyDao()?.insert(entry)
                        }
                        val resultIntent = Intent()
                        PendingIntentHandler.setCreateCredentialResponse(resultIntent, response)
                        setResult(RESULT_OK, resultIntent)
                        finish()
                    } catch (e: Exception) {
                        Log.e("PasskeyCreate", "Failed to return result", e)
                        cancelAndFinish()
                    }
                },
                onFailure = { e ->
                    Log.e("PasskeyCreate", "Failed", e)
                    cancelAndFinish()
                }
            )
        }
    }

    @SuppressLint("NewApi")
    private fun createPasskey(requestJson: String): Pair<CreatePublicKeyCredentialResponse, PasskeyEntry> {
        val req      = JSONObject(requestJson)
        val rp       = req.getJSONObject("rp")
        val rpId     = rp.optString("id", "")
        val rpName   = rp.optString("name", rpId)
        val user     = req.getJSONObject("user")
        val username    = user.optString("name", "")
        val displayName = user.optString("displayName", username)
        val userHandle  = user.optString("id", "")   // base64url from RP
        val challenge   = req.optString("challenge", "") // base64url

        // Generate credential ID and key pair
        val credentialId   = PasskeyCrypto.generateCredentialId()
        val credIdBytes    = PasskeyCrypto.decodeBase64Url(credentialId)
        val publicKey      = PasskeyCrypto.generateKeyPair(credentialId)  // stored in Keystore

        // COSE public key → goes into authenticatorData and DB
        val cosePublicKey  = PasskeyCrypto.encodeCosePublicKey(publicKey)

        // Build authenticatorData (create)
        val authData = PasskeyCrypto.buildAuthDataCreate(rpId, credIdBytes, cosePublicKey)

        // Build attestation object (fmt: "none")
        val attestationObject = PasskeyCrypto.buildAttestationObject(authData)

        // Client data JSON
        val origin         = intent.getStringExtra(EXTRA_ORIGIN) ?: "https://$rpId"
        val clientDataJson = PasskeyCrypto.buildClientDataJson("webauthn.create", challenge, origin)
        val clientDataB64  = Base64.encodeToString(
            clientDataJson.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        val attObjB64 = Base64.encodeToString(
            attestationObject,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        // WebAuthn Level 3 JSON response
        val responseJson = JSONObject().apply {
            put("id",       credentialId)
            put("rawId",    credentialId)
            put("type",     "public-key")
            put("authenticatorAttachment", "platform")
            put("clientExtensionResults", JSONObject())
            put("response", JSONObject().apply {
                put("clientDataJSON",    clientDataB64)
                put("attestationObject", attObjB64)
                put("transports",        org.json.JSONArray().apply { put("internal") })
            })
        }.toString()

        val entry = PasskeyEntry(
            rpId          = rpId,
            rpName        = rpName,
            credentialId  = credentialId,
            userHandle    = userHandle,
            username      = username,
            displayName   = displayName,
            publicKeyCose = Base64.encodeToString(cosePublicKey, Base64.NO_WRAP),
            signCount     = 0L,
            transports    = "internal"
        )

        return CreatePublicKeyCredentialResponse(responseJson) to entry
    }

    // ─── Get ──────────────────────────────────────────────────────────────────

    private fun handleGet() {
        val requestJson  = intent.getStringExtra(EXTRA_GET_REQUEST_JSON)  ?: return cancelAndFinish()
        val credentialId = intent.getStringExtra(EXTRA_CREDENTIAL_ID)     ?: return cancelAndFinish()

        lifecycleScope.launch {
            val authOk = authenticate(
                title    = getString(com.dawidggs.onedroidkeychain.R.string.passkey_use_biometric_title),
                subtitle = getString(com.dawidggs.onedroidkeychain.R.string.passkey_use_biometric_subtitle)
            )
            if (!authOk) { cancelAndFinish(); return@launch }

            // Fetch the stored metadata on IO thread before doing crypto
            val entry = withContext(Dispatchers.IO) {
                VaultDatabase.getInstance()?.passkeyDao()?.getByCredentialId(credentialId)
            }
            if (entry == null) { cancelAndFinish(); return@launch }

            val result = withContext(Dispatchers.IO) {
                runCatching { getPasskey(requestJson, credentialId, entry) }
            }

            result.fold(
                onSuccess = { (response, newSignCount) ->
                    try {
                        withContext(Dispatchers.IO) {
                            VaultDatabase.getInstance()?.passkeyDao()
                                ?.updateSignCount(credentialId, newSignCount, System.currentTimeMillis())
                        }
                        val resultIntent = Intent()
                        PendingIntentHandler.setGetCredentialResponse(resultIntent, response)
                        setResult(RESULT_OK, resultIntent)
                        finish()
                    } catch (e: Exception) {
                        Log.e("PasskeyGet", "Failed to return result", e)
                        cancelAndFinish()
                    }
                },
                onFailure = { e ->
                    Log.e("PasskeyGet", "Failed", e)
                    cancelAndFinish()
                }
            )
        }
    }

    private fun getPasskey(
        requestJson:  String,
        credentialId: String,
        entry:        com.dawidggs.onedroidkeychain.util.passkeys.PasskeyEntry
    ): Pair<GetCredentialResponse, Long> {
        val req       = JSONObject(requestJson)
        val challenge = req.optString("challenge", "")   // base64url
        val rpId      = req.optString("rpId", entry.rpId)

        val newSignCount = entry.signCount + 1

        // Build authenticatorData for assertion (no attestedCredentialData)
        val authData = PasskeyCrypto.buildAuthDataGet(rpId, newSignCount, userVerified = true)

        // Client data JSON
        val origin         = intent.getStringExtra(EXTRA_ORIGIN) ?: "https://$rpId"
        val clientDataJson = PasskeyCrypto.buildClientDataJson("webauthn.get", challenge, origin)
        val clientDataBytes = clientDataJson.toByteArray(Charsets.UTF_8)

        // Data to sign = authData || SHA-256(clientDataJson)
        val clientDataHash   = java.security.MessageDigest.getInstance("SHA-256").digest(clientDataBytes)
        val dataToSign       = authData + clientDataHash

        // Sign with Keystore private key
        val signatureBytes = PasskeyCrypto.sign(credentialId, dataToSign)

        val clientDataB64 = Base64.encodeToString(clientDataBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val authDataB64   = Base64.encodeToString(authData, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val sigB64        = Base64.encodeToString(signatureBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val userHandleB64 = entry.userHandle

        val authenticatorAssertionJson = JSONObject().apply {
            put("id",       credentialId)
            put("rawId",    credentialId)
            put("type",     "public-key")
            put("authenticatorAttachment", "platform")
            put("clientExtensionResults", JSONObject())
            put("response", JSONObject().apply {
                put("clientDataJSON",    clientDataB64)
                put("authenticatorData", authDataB64)
                put("signature",         sigB64)
                put("userHandle",        userHandleB64)
            })
        }.toString()

        val response = GetCredentialResponse(PublicKeyCredential(authenticatorAssertionJson))
        return response to newSignCount
    }

    // ─── Biometric Auth ───────────────────────────────────────────────────────

    private suspend fun authenticate(title: String, subtitle: String): Boolean {
        if (!BiometricHelper.canAuthenticate(this)) return true  // no biometric → allow
        return when (BiometricHelper.authenticate(this, title, subtitle,
            getString(com.dawidggs.onedroidkeychain.R.string.common_cancel))) {
            is BiometricResult.Success -> true
            else -> false
        }
    }

    private fun cancelAndFinish() {
        setResult(RESULT_CANCELED)
        finish()
    }
}
