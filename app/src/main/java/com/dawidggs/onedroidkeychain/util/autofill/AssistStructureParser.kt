package com.dawidggs.onedroidkeychain.util.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId

data class ParsedStructure(
    val usernameId: AutofillId?,
    val passwordId: AutofillId?,
    val webDomain: String?,
    val packageName: String?
)

object AssistStructureParser {

    fun parse(structure: AssistStructure): ParsedStructure {
        var usernameId: AutofillId? = null
        var passwordId: AutofillId? = null
        var webDomain: String? = null
        val packageName = structure.activityComponent?.packageName

        for (i in 0 until structure.windowNodeCount) {
            val result = parseNode(structure.getWindowNodeAt(i).rootViewNode)
            if (usernameId == null) usernameId = result.usernameId
            if (passwordId == null) passwordId = result.passwordId
            if (webDomain == null) webDomain = result.webDomain
        }

        return ParsedStructure(
            usernameId = usernameId,
            passwordId = passwordId,
            webDomain = webDomain?.takeIf { it.isNotBlank() },
            packageName = packageName
        )
    }

    // ─── Node traversal ───────────────────────────────────────────────────────

    private data class NodeResult(
        val usernameId: AutofillId?,
        val passwordId: AutofillId?,
        val webDomain: String?
    )

    private fun parseNode(node: AssistStructure.ViewNode): NodeResult {
        var usernameId: AutofillId? = null
        var passwordId: AutofillId? = null
        var webDomain: String? = node.webDomain

        val id = node.autofillId
        if (id != null && node.visibility == View.VISIBLE) {
            val type = classifyNode(node)
            if (type == FieldType.PASSWORD) passwordId = id
            else if (type == FieldType.USERNAME) usernameId = id
        }

        for (i in 0 until node.childCount) {
            val child = parseNode(node.getChildAt(i))
            if (usernameId == null) usernameId = child.usernameId
            if (passwordId == null) passwordId = child.passwordId
            if (webDomain == null) webDomain = child.webDomain
        }

        return NodeResult(usernameId, passwordId, webDomain)
    }

    // ─── Field classification ─────────────────────────────────────────────────

    private enum class FieldType { USERNAME, PASSWORD, UNKNOWN }

    private fun classifyNode(node: AssistStructure.ViewNode): FieldType {
        val hints = node.autofillHints ?: emptyArray()

        // 1. Explicit autofill hints take priority
        for (hint in hints) {
            when (hint.lowercase()) {
                View.AUTOFILL_HINT_PASSWORD,
                "current-password",
                "new-password"          -> return FieldType.PASSWORD

                View.AUTOFILL_HINT_USERNAME,
                View.AUTOFILL_HINT_EMAIL_ADDRESS,
                "email",
                "username",
                "login"                 -> return FieldType.USERNAME
            }
        }

        // 2. InputType for password
        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        ) return FieldType.PASSWORD

        // 3. Heuristic: check hint / resource ID / HTML name
        val hint     = node.hint.orEmpty().lowercase()
        val idEntry  = node.idEntry?.lowercase() ?: ""
        val htmlName = node.htmlInfo?.attributes
            ?.firstOrNull { it.first.equals("name", ignoreCase = true) }
            ?.second?.lowercase() ?: ""

        val combined = "$hint $idEntry $htmlName"
        return when {
            combined.containsAny("pass", "pwd", "secret")          -> FieldType.PASSWORD
            combined.containsAny("user", "email", "login", "mail") -> FieldType.USERNAME
            else -> FieldType.UNKNOWN
        }
    }

    private fun String.containsAny(vararg tokens: String) = tokens.any { this.contains(it) }
}
