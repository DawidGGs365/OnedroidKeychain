package com.dawidggs.onedroidkeychain.util.passwords

import androidx.annotation.StringRes
import com.dawidggs.onedroidkeychain.R
import java.security.SecureRandom

object PasswordGenerator {

    private val random = SecureRandom()

    private const val LOWER   = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPER   = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val DIGITS  = "0123456789"
    private const val SYMBOLS = "!@#\$%^&*()-_=+[]{}|;:,.<>?"

    data class Options(
        val length: Int = 20,
        val uppercase: Boolean = true,
        val lowercase: Boolean = true,
        val digits: Boolean = true,
        val symbols: Boolean = true
    )

    fun generate(options: Options = Options()): String {
        val charset = buildString {
            if (options.lowercase) append(LOWER)
            if (options.uppercase) append(UPPER)
            if (options.digits)    append(DIGITS)
            if (options.symbols)   append(SYMBOLS)
        }.ifEmpty { LOWER + DIGITS }

        val required = mutableListOf<Char>()
        if (options.lowercase) required.add(LOWER[random.nextInt(LOWER.length)])
        if (options.uppercase) required.add(UPPER[random.nextInt(UPPER.length)])
        if (options.digits)    required.add(DIGITS[random.nextInt(DIGITS.length)])
        if (options.symbols)   required.add(SYMBOLS[random.nextInt(SYMBOLS.length)])

        val remaining = (options.length - required.size).coerceAtLeast(0)
        val extra = (0 until remaining).map { charset[random.nextInt(charset.length)] }
        return (required + extra).shuffled(random).joinToString("")
    }

    fun calculateStrength(password: String): PasswordStrength {
        if (password.length < 8) return PasswordStrength.WEAK
        var score = 0
        if (password.length >= 12) score++
        if (password.length >= 16) score++
        if (password.any { it.isLowerCase() })     score++
        if (password.any { it.isUpperCase() })     score++
        if (password.any { it.isDigit() })         score++
        if (password.any { !it.isLetterOrDigit() }) score++
        return when {
            score <= 2 -> PasswordStrength.WEAK
            score <= 4 -> PasswordStrength.MEDIUM
            score <= 5 -> PasswordStrength.STRONG
            else       -> PasswordStrength.VERY_STRONG
        }
    }

    enum class PasswordStrength(@param:StringRes val labelRes: Int, val fraction: Float) {
        WEAK(R.string.lock_strength_weak, 0.25f),
        MEDIUM(R.string.lock_strength_medium, 0.5f),
        STRONG(R.string.lock_strength_strong, 0.75f),
        VERY_STRONG(R.string.lock_strength_very_strong, 1f)
    }
}
