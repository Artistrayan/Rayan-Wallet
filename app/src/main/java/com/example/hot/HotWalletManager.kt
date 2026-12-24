package com.example.hot

import com.example.security.LocalAuthManager
import com.example.networking.TronRpcClient
import com.example.qr.QrProtocol
import com.example.security.SecureLogger

/**
 * HotWalletManager handles the online environment (RPC, Broadcast).
 */
class HotWalletManager(
    private val authManager: LocalAuthManager,
    private val balanceChecker: OnlineBalanceChecker,
    private val rpcClient: TronRpcClient
) {
    val isLocked: Boolean
        get() = authManager.isLocked.value

    suspend fun getBalance(address: String): String {
        if (isLocked) return "Unavailable"
        return balanceChecker.checkBalance(address)
    }

    /**
     * Constructs a transaction but doesn't sign it. 
     * Encodes it into a QR payload for the Cold Wallet.
     */
    fun createUnsignedTxQr(toAddress: String, amount: String): Result<String> {
        if (isLocked) return Result.failure(Exception("Wallet is locked"))
        
        // Construct transaction hex (Pending Phase 6 RPC implementation)
        val placeholderUnsignedTx = "UNSIGNED_$amount"
        return Result.success(QrProtocol.encodeUnsignedTx(placeholderUnsignedTx))
    }

    /**
     * Reads the signed QR payload from the Cold Wallet and broadcasts it.
     */
    suspend fun broadcastSignedQr(qrPayload: String): Result<String> {
        if (isLocked) return Result.failure(Exception("Wallet is locked"))

        val signedTx = QrProtocol.parseSignedTx(qrPayload)
            ?: return Result.failure(Exception("Invalid signed QR payload"))

        SecureLogger.d("HotWallet", "Broadcasting transaction")
        return rpcClient.broadcastTransaction(signedTx)
    }
}
