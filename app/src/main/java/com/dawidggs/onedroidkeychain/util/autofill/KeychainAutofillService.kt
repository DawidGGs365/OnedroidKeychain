package com.dawidggs.onedroidkeychain.util.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.service.autofill.*
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.compat.AutofillCompat.buildDataset
import com.dawidggs.onedroidkeychain.compat.AutofillCompat.setAuthenticationCompat
import com.dawidggs.onedroidkeychain.util.passwords.PasswordRepository
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import com.dawidggs.onedroidkeychain.util.VaultDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class KeychainAutofillService : AutofillService() {

    private val scope = CoroutineScope(Dispatchers.IO)

    // ─── Fill ──────────────────────────────────────────────────────────────────

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
            ?: run { callback.onSuccess(null); return }

        val parsed = AssistStructureParser.parse(structure)

        // Only engage autofill when a password field is present — this prevents the
        // suggestion chip from appearing on generic text fields (search boxes, chat, etc.)
        if (parsed.passwordId == null) {
            callback.onSuccess(null)
            return
        }

        val db = VaultDatabase.getInstance()
        if (db == null || !VaultDatabase.isOpen()) {
            // Vault locked → show auth prompt only if we have a domain to look up
            if (parsed.webDomain != null || parsed.packageName != null) {
                callback.onSuccess(buildLockedResponse(parsed))
            } else {
                callback.onSuccess(null)
            }
            return
        }

        scope.launch {
            val entries = queryEntries(PasswordRepository(db.passwordDao()), parsed)
            callback.onSuccess(buildFillResponse(parsed, entries))
        }
    }

    // ─── Save ──────────────────────────────────────────────────────────────────

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
            ?: run { callback.onSuccess(); return }

        @Suppress("DEPRECATION")
        val usernameId = request.clientState?.getParcelable<AutofillId>(KEY_USERNAME_ID)
        @Suppress("DEPRECATION")
        val passwordId = request.clientState?.getParcelable<AutofillId>(KEY_PASSWORD_ID)
        val webDomain  = request.clientState?.getString(KEY_WEB_DOMAIN)
        val pkgName    = request.clientState?.getString(KEY_PACKAGE_NAME)

        val username = usernameId?.let { findValue(structure, it) } ?: ""
        val password = passwordId?.let { findValue(structure, it) } ?: ""

        if (password.isBlank()) { callback.onSuccess(); return }

        // Launch the bottom-sheet activity — it handles save/update with user confirmation
        val intent = Intent(this, SaveBottomSheetActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(SaveBottomSheetActivity.EXTRA_USERNAME,   username)
            putExtra(SaveBottomSheetActivity.EXTRA_PASSWORD,   password)
            putExtra(SaveBottomSheetActivity.EXTRA_WEB_DOMAIN, webDomain)
            putExtra(SaveBottomSheetActivity.EXTRA_PKG_NAME,   pkgName)
        }
        startActivity(intent)
        callback.onSuccess()
    }

    // ─── Query helpers ─────────────────────────────────────────────────────────

    private suspend fun queryEntries(repo: PasswordRepository, parsed: ParsedStructure): List<PasswordEntry> =
        repo.getForAutofill(parsed.webDomain, parsed.packageName)

    // ─── Response builders ─────────────────────────────────────────────────────

    private fun buildFillResponse(
        parsed: ParsedStructure,
        entries: List<PasswordEntry>
    ): FillResponse? {
        if (entries.isEmpty()) return null

        val responseBuilder = FillResponse.Builder()

        entries.forEach { entry ->
            buildDataset(entry, parsed)?.let { responseBuilder.addDataset(it) }
        }

        // SaveInfo so Android can offer to save newly typed credentials
        val saveIds = listOfNotNull(parsed.usernameId, parsed.passwordId).toTypedArray()
        if (saveIds.isNotEmpty()) {
            val saveType = when {
                parsed.usernameId != null && parsed.passwordId != null ->
                    SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
                else -> SaveInfo.SAVE_DATA_TYPE_PASSWORD
            }
            responseBuilder.setSaveInfo(SaveInfo.Builder(saveType, saveIds).build())
        }

        // Pass parsed IDs to onSaveRequest via clientState
        responseBuilder.setClientState(Bundle().apply {
            parsed.usernameId?.let { putParcelable(KEY_USERNAME_ID, it) }
            parsed.passwordId?.let { putParcelable(KEY_PASSWORD_ID, it) }
            parsed.webDomain?.let  { putString(KEY_WEB_DOMAIN, it) }
            parsed.packageName?.let{ putString(KEY_PACKAGE_NAME, it) }
        })

        return runCatching { responseBuilder.build() }.getOrNull()
    }

    private fun buildDataset(entry: PasswordEntry, parsed: ParsedStructure): Dataset? {
        val presentation = entryPresentation(entry.title, entry.username)
        return buildDataset(
            usernameId    = parsed.usernameId,
            passwordId    = parsed.passwordId,
            usernameValue = entry.username,
            passwordValue = entry.password,
            presentation  = presentation
        )
    }

    /** Response shown when the vault is locked. Tapping it launches AutofillActivity. */
    private fun buildLockedResponse(parsed: ParsedStructure): FillResponse? {
        val autofillIds = listOfNotNull(parsed.usernameId, parsed.passwordId).toTypedArray()
        if (autofillIds.isEmpty()) return null

        val authIntent = Intent(this, AutofillActivity::class.java).apply {
            putExtra(AutofillActivity.EXTRA_WEB_DOMAIN,  parsed.webDomain)
            putExtra(AutofillActivity.EXTRA_PACKAGE_NAME, parsed.packageName)
            parsed.usernameId?.let { putExtra(AutofillActivity.EXTRA_USERNAME_ID, it) }
            parsed.passwordId?.let { putExtra(AutofillActivity.EXTRA_PASSWORD_ID, it) }
        }

        val flags = PendingIntent.FLAG_CANCEL_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

        val pendingIntent = PendingIntent.getActivity(this, REQUEST_CODE_AUTH, authIntent, flags)
        val presentation  = entryPresentation("Onedroid Keychain", "Tap to unlock vault")

        return runCatching {
            FillResponse.Builder()
                .setAuthenticationCompat(autofillIds, pendingIntent.intentSender, presentation)
                .build()
        }.getOrNull()
    }

    // ─── RemoteViews presentation ──────────────────────────────────────────────

    private fun entryPresentation(title: String, subtitle: String): RemoteViews =
        RemoteViews(packageName, R.layout.autofill_item).apply {
            setTextViewText(R.id.autofill_title, title)
            setTextViewText(R.id.autofill_subtitle, subtitle.ifBlank { "\u00A0" })
        }

    // ─── Save: find filled value by AutofillId ─────────────────────────────────

    private fun findValue(
        structure: android.app.assist.AssistStructure,
        id: AutofillId
    ): String? {
        for (i in 0 until structure.windowNodeCount) {
            val value = findValueInNode(structure.getWindowNodeAt(i).rootViewNode, id)
            if (value != null) return value
        }
        return null
    }

    private fun findValueInNode(
        node: android.app.assist.AssistStructure.ViewNode,
        id: AutofillId
    ): String? {
        if (node.autofillId == id) return node.autofillValue?.textValue?.toString()
        for (i in 0 until node.childCount) {
            val result = findValueInNode(node.getChildAt(i), id)
            if (result != null) return result
        }
        return null
    }

    // ─── Constants ─────────────────────────────────────────────────────────────

    companion object {
        private const val KEY_USERNAME_ID  = "username_id"
        private const val KEY_PASSWORD_ID  = "password_id"
        private const val KEY_WEB_DOMAIN   = "web_domain"
        private const val KEY_PACKAGE_NAME = "package_name"
        private const val REQUEST_CODE_AUTH = 1001
    }
}
