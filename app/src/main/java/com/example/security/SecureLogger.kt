package com.example.security

import android.util.Log
import com.example.BuildConfig

/**
 * Redacting logger that strictly forbids printing seeds, mnemonics, private keys,
 * PINs, KDS material, signatures, or raw secrets. Verbose logging is disabled in release builds.
 */
object SecureLogger {
    private val sensitiveKeywords = listOf(
        "seed", "mnemonic", "privatekey", "privkey", "pin", "kds",
        "secret", "signature", "password", "passphrase", "apikey", "bearer"
    )
    private val longHexPattern = Regex("\\b[0-9a-fA-F]{40,}\\b")

    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d("Rayan/$tag", redact(message))
        }
    }

    fun w(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.w("Rayan/$tag", redact(message))
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            val safe = redact(message)
            if (throwable != null) {
                Log.e("Rayan/$tag", "$safe (${throwable::class.java.simpleName})")
            } else {
                Log.e("Rayan/$tag", safe)
            }
        }
    }

    fun redact(message: String): String {
        val lower = message.lowercase()
        if (sensitiveKeywords.any { lower.contains(it) }) {
            return "[REDACTED_SENSITIVE_EVENT]"
        }
        return longHexPattern.replace(message, "[REDACTED_HEX]")
    }
}
