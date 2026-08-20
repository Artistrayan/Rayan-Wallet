package com.example.qr

/**
 * Protocol for exchanging transactions between Hot Wallet and Cold Wallet via QR Code.
 * Ensures Versioning, Validation, and Anti-Replay Attack mechanisms.
 */
object QrProtocol {
    
    private const val VERSION = "V1"
    private const val PREFIX_UNSIGNED = "VLIVE_UNSIGNED"
    private const val PREFIX_SIGNED = "VLIVE_SIGNED"

    fun encodeUnsignedTx(txData: String): String {
        val timestamp = System.currentTimeMillis() // Used for anti-replay
        return "$VERSION:$PREFIX_UNSIGNED:$timestamp:$txData"
    }

    fun parseUnsignedTx(qrData: String): String? {
        val parts = qrData.split(":", limit = 4)
        if (parts.size == 4 && parts[0] == VERSION && parts[1] == PREFIX_UNSIGNED) {
            val timestamp = parts[2].toLongOrNull() ?: return null
            if (isReplay(timestamp)) return null
            return parts[3]
        }
        return null
    }

    fun encodeSignedTx(signedTxData: String): String {
        return "$VERSION:$PREFIX_SIGNED:$signedTxData"
    }

    fun parseSignedTx(qrData: String): String? {
        val parts = qrData.split(":", limit = 3)
        if (parts.size == 3 && parts[0] == VERSION && parts[1] == PREFIX_SIGNED) {
            return parts[2]
        }
        return null
    }

    private fun isReplay(timestamp: Long): Boolean {
        // Prevent replay attacks (e.g., discard if older than 5 minutes or already processed)
        val current = System.currentTimeMillis()
        return (current - timestamp) > 5 * 60 * 1000 // 5 minutes validity
    }
}
