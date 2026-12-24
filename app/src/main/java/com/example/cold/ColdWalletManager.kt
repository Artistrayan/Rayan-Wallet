package com.example.cold

import com.example.security.LocalAuthManager
import com.example.qr.QrProtocol
import com.example.security.SecureLogger

/**
 * ColdWalletManager handles the offline signing environment.
 * CRITICAL RULE: No network dependencies allowed here.
 */
class ColdWalletManager(
    private val authManager: LocalAuthManager,
    private val offlineSigner: OfflineSigner
) {
    val isLocked: Boolean
        get() = authManager.isLocked.value

    /**
     * Processes a QR payload from the Hot Wallet.
     * Parses and returns the decoded transaction details for the user to confirm.
     * Does NOT sign it yet.
     */
    fun parseUnsignedQrForConfirmation(qrPayload: String): Result<String> {
        if (isLocked) {
            SecureLogger.w("ColdWallet", "Attempted to process QR while locked")
            return Result.failure(Exception("Wallet is locked"))
        }

        val unsignedTx = QrProtocol.parseUnsignedTx(qrPayload)
            ?: return Result.failure(Exception("Invalid QR payload or version"))

        if (!TransactionValidator.validate(unsignedTx)) {
            return Result.failure(Exception("Transaction validation failed (e.g. Expired, Wrong Network)"))
        }
        
        // In a real app, this returns a structured object:
        // { From: ..., To: ..., Asset: USDT, Amount: ..., Network: TRON, Fee Limit: ... }
        // For now, we return the placeholder payload string for UI display.
        return Result.success(unsignedTx)
    }

    /**
     * Signs the transaction AFTER user explicitly confirms on the UI.
     */
    fun signConfirmedTransaction(unsignedTx: String): Result<String> {
        if (isLocked) return Result.failure(Exception("Wallet is locked"))
        
        val signResult = offlineSigner.signTransaction(unsignedTx)
        return signResult.map { signedTx ->
            QrProtocol.encodeSignedTx(signedTx)
        }
    }
}
