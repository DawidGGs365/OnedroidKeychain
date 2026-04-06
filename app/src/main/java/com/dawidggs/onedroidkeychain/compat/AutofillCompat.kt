package com.dawidggs.onedroidkeychain.compat

import android.content.IntentSender
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillResponse
import android.service.autofill.Presentations
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.annotation.RequiresApi

/**
 * Version-branched wrappers for Autofill API surface that changed in API 33 (Tiramisu):
 *
 *   Pre-33  → Dataset.Builder(RemoteViews),  Dataset.Builder.setValue(id, value, presentation)
 *   API 33+ → Dataset.Builder(),             Dataset.Builder.setField(id, Field),
 *             plus Presentations.Builder for attaching RemoteViews at the field level
 *
 * Centralised here so neither the service nor the activity needs to repeat
 * the @RequiresApi / @Suppress("DEPRECATION") dance.
 */
internal object AutofillCompat {

    // ─── Dataset ──────────────────────────────────────────────────────────────

    /**
     * Builds a [Dataset] whose fields are filled with the supplied credential values.
     * Each field uses [presentation] as its drop-down suggestion view.
     */
    fun buildDataset(
        usernameId: AutofillId?,
        passwordId: AutofillId?,
        usernameValue: String,
        passwordValue: String,
        presentation: RemoteViews
    ): Dataset? = if (CompatManager.modernAutofillApi) {
        buildDatasetModern(usernameId, passwordId, usernameValue, passwordValue, presentation)
    } else {
        buildDatasetLegacy(usernameId, passwordId, usernameValue, passwordValue, presentation)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun buildDatasetModern(
        usernameId: AutofillId?,
        passwordId: AutofillId?,
        usernameValue: String,
        passwordValue: String,
        presentation: RemoteViews
    ): Dataset? {
        val presentations = Presentations.Builder()
            .setMenuPresentation(presentation)
            .build()

        val builder = Dataset.Builder()
        usernameId?.let {
            builder.setField(
                it,
                Field.Builder()
                    .setValue(AutofillValue.forText(usernameValue))
                    .setPresentations(presentations)
                    .build()
            )
        }
        passwordId?.let {
            builder.setField(
                it,
                Field.Builder()
                    .setValue(AutofillValue.forText(passwordValue))
                    .setPresentations(presentations)
                    .build()
            )
        }
        return runCatching { builder.build() }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun buildDatasetLegacy(
        usernameId: AutofillId?,
        passwordId: AutofillId?,
        usernameValue: String,
        passwordValue: String,
        presentation: RemoteViews
    ): Dataset? {
        val builder = Dataset.Builder(presentation)
        usernameId?.let { builder.setValue(it, AutofillValue.forText(usernameValue), presentation) }
        passwordId?.let { builder.setValue(it, AutofillValue.forText(passwordValue), presentation) }
        return runCatching { builder.build() }.getOrNull()
    }

    // ─── FillResponse authentication gate ─────────────────────────────────────

    /**
     * Calls the correct overload of [FillResponse.Builder.setAuthentication] for the
     * running API level, attaching [presentation] as the locked-vault suggestion row.
     */
    fun FillResponse.Builder.setAuthenticationCompat(
        ids: Array<AutofillId>,
        sender: IntentSender,
        presentation: RemoteViews
    ): FillResponse.Builder = if (CompatManager.modernAutofillApi) {
        setAuthModern(ids, sender, presentation)
    } else {
        setAuthLegacy(ids, sender, presentation)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun FillResponse.Builder.setAuthModern(
        ids: Array<AutofillId>,
        sender: IntentSender,
        presentation: RemoteViews
    ): FillResponse.Builder = setAuthentication(
        ids, sender,
        Presentations.Builder().setMenuPresentation(presentation).build()
    )

    @Suppress("DEPRECATION")
    private fun FillResponse.Builder.setAuthLegacy(
        ids: Array<AutofillId>,
        sender: IntentSender,
        presentation: RemoteViews
    ): FillResponse.Builder = setAuthentication(ids, sender, presentation)
}
