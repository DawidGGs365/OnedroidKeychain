package com.dawidggs.onedroidkeychain.util.passkeys

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.util.Base64
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.provider.*
import com.dawidggs.onedroidkeychain.util.VaultDatabase
import kotlinx.coroutines.*
import java.security.MessageDigest

/**
 * Credential Provider Service — makes Onedroid Keychain a system-level passkey store.
 *
 * The user enables it in:
 *   Settings → Passwords & accounts → Passwords, passkeys & data services
 *
 * Requires Android 14 (API 34+). On older devices the service is registered but
 * the system simply ignores it.
 *
 * Flow overview:
 *  CREATE: RP calls navigator.credentials.create()
 *    → system calls onBeginCreateCredentialRequest()
 *    → we return a CreateEntry with a PendingIntent → PasskeyProcessingActivity
 *    → activity generates key pair, builds attestation, stores metadata in DB
 *    → returns CreatePublicKeyCredentialResponse via PendingIntentHandler
 *
 *  GET: RP calls navigator.credentials.get()
 *    → system calls onBeginGetCredentialRequest()
 *    → we query DB for matching credentials by rpId, return PublicKeyCredentialEntry list
 *    → user taps one → PendingIntent → PasskeyProcessingActivity
 *    → activity signs the challenge, updates sign count
 *    → returns GetCredentialResponse via PendingIntentHandler
 */
@RequiresApi(34)
class PasskeyCredentialService : CredentialProviderService() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // ─── Create ───────────────────────────────────────────────────────────────

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>
    ) {
        if (request !is BeginCreatePublicKeyCredentialRequest) {
            // We only handle WebAuthn / passkeys
            callback.onResult(BeginCreateCredentialResponse())
            return
        }

        val intent = Intent(this, PasskeyProcessingActivity::class.java).apply {
            putExtra(PasskeyProcessingActivity.EXTRA_MODE, PasskeyProcessingActivity.MODE_CREATE)
            putExtra(PasskeyProcessingActivity.EXTRA_CREATE_REQUEST_JSON, request.requestJson)
            putExtra(PasskeyProcessingActivity.EXTRA_ORIGIN, resolveOrigin(request.callingAppInfo))
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            PasskeyProcessingActivity.REQ_CREATE,
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val createEntry = CreateEntry(
            accountName   = getString(com.dawidggs.onedroidkeychain.R.string.app_name),
            pendingIntent = pendingIntent
        )

        callback.onResult(BeginCreateCredentialResponse(listOf(createEntry)))
    }

    // ─── Get ──────────────────────────────────────────────────────────────────

    @SuppressLint("RestrictedApi")
    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>
    ) {
        // Only handle public-key credential options
        val pkOptions = request.beginGetCredentialOptions
            .filterIsInstance<BeginGetPublicKeyCredentialOption>()

        if (pkOptions.isEmpty()) {
            callback.onResult(BeginGetCredentialResponse())
            return
        }

        if (!VaultDatabase.isOpen()) {
            // Vault locked: return an AuthenticationAction so the system shows
            // an "unlock" entry that opens the app.
            val unlockIntent = Intent(
                this,
                com.dawidggs.onedroidkeychain.MainActivity::class.java
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            val unlockPi = PendingIntent.getActivity(
                this,
                0,
                unlockIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val authAction = AuthenticationAction(
                title         = getString(com.dawidggs.onedroidkeychain.R.string.passkey_unlock_to_use),
                pendingIntent = unlockPi
            )
            callback.onResult(BeginGetCredentialResponse(authenticationActions = listOf(authAction)))
            return
        }

        scope.launch {
            try {
                val db       = VaultDatabase.getInstance() ?: run {
                    callback.onResult(BeginGetCredentialResponse())
                    return@launch
                }
                val passkeyDao = db.passkeyDao()

                val entries = mutableListOf<CredentialEntry>()

                for (option in pkOptions) {
                    val rpId = parseRpIdFromRequestJson(option.requestJson)
                    val stored = if (rpId != null) {
                        passkeyDao.getByRpId(rpId)
                    } else {
                        // rpId not explicit in request — return all passkeys,
                        // the system credential picker will filter by what the RP accepts
                        passkeyDao.getAll()
                    }

                    for (passkey in stored) {
                        val intent = Intent(
                            this@PasskeyCredentialService,
                            PasskeyProcessingActivity::class.java
                        ).apply {
                            putExtra(PasskeyProcessingActivity.EXTRA_MODE, PasskeyProcessingActivity.MODE_GET)
                            putExtra(PasskeyProcessingActivity.EXTRA_GET_REQUEST_JSON, option.requestJson)
                            putExtra(PasskeyProcessingActivity.EXTRA_CREDENTIAL_ID, passkey.credentialId)
                            putExtra(PasskeyProcessingActivity.EXTRA_ORIGIN, resolveOrigin(request.callingAppInfo))
                        }

                        val pi = PendingIntent.getActivity(
                            this@PasskeyCredentialService,
                            (PasskeyProcessingActivity.REQ_GET + passkey.id).toInt(),
                            intent,
                            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                        )

                        val pkEntry = PublicKeyCredentialEntry.Builder(
                            context         = this@PasskeyCredentialService,
                            username        = passkey.username,
                            pendingIntent   = pi,
                            beginGetPublicKeyCredentialOption = option
                        )
                            .setDisplayName(passkey.displayName.ifBlank { null })
                            .build()

                        entries.add(pkEntry)
                    }
                }

                callback.onResult(BeginGetCredentialResponse(credentialEntries = entries))
            } catch (e: Exception) {
                callback.onResult(BeginGetCredentialResponse())
            }
        }
    }

    // ─── Clear ────────────────────────────────────────────────────────────────

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>
    ) {
        // No session state to clear — keys stay in vault until explicitly deleted
        callback.onResult(null)
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /**
     * Extracts the `rpId` field from the PublicKeyCredentialRequestOptions JSON.
     * Uses simple string search to avoid a full JSON dependency.
     */
    private fun parseRpIdFromRequestJson(json: String): String? = runCatching {
        val key = "\"rpId\""
        val idx = json.indexOf(key)
        if (idx < 0) return null
        val start = json.indexOf('"', idx + key.length + 1)
        val end   = json.indexOf('"', start + 1)
        if (start < 0 || end < 0) null else json.substring(start + 1, end)
    }.getOrNull()

    /**
     * Resolves the correct WebAuthn origin for the calling app.
     *
     * - Web (Chrome): callingAppInfo.origin is set → use it directly
     * - Native Android app: callingAppInfo.origin is null → build
     *   "android:apk-key-hash:<base64url(sha256(signingCert))>"
     *   as per the WebAuthn spec for Android native callers.
     */
    @SuppressLint("RestrictedApi")
    private fun resolveOrigin(callingAppInfo: CallingAppInfo?): String? {
        if (callingAppInfo == null) return null
        // Web caller sets origin explicitly
        callingAppInfo.origin?.let { return it }
        // Native Android caller — derive origin from signing cert
        return runCatching {
            val certs = callingAppInfo.signingInfo.apkContentsSigners
            if (certs.isEmpty()) return null
            val certBytes = certs[0].toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(certBytes)
            val b64 = Base64.encodeToString(hash, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            "android:apk-key-hash:$b64"
        }.getOrNull()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
