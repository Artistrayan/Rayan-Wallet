package com.example.security

/**
 * A secure logger that strips sensitive information.
 * Rule: NEVER log Seed, Private Key, PIN, Wallet Secret, or Transaction Signatures.
 */
object SecureLogger {
    private val sensitiveKeywords = listOf("seed", "privatekey", "pin", "secret", "signature", "password")

    fun d(tag: String, message: String) {
        if (!containsSensitiveData(message)) {
            // android.util.Log.d(tag, message)
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (!containsSensitiveData(message)) {
            // android.util.Log.e(tag, message, throwable)
        }
    }

    fun w(tag: String, message: String) {
        if (!containsSensitiveData(message)) {
            // android.util.Log.w(tag, message)
        }
    }

    private fun containsSensitiveData(message: String): Boolean {
        val lowerMessage = message.lowercase()
        return sensitiveKeywords.any { lowerMessage.contains(it) }
    }
}
