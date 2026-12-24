package com.example.cold

import com.example.qr.InMemoryReplayNonceStore
import com.example.qr.QrProtocol
import com.example.qr.ReplayNonceStore
import com.example.qr.UnsignedQrEnvelope
import com.example.security.LocalAuthManager
import com.example.security.SecureLogger
import com.example.walletcore.DecodedTronTransaction
import com.example.walletcore.TronTransactionCodec

data class ColdReviewPackage(
    val envelope: UnsignedQrEnvelope,
    val decodedTx: DecodedTronTransaction,
    val validation: TransactionValidationReport
)

/**
 * ColdWalletManager owns the air-gapped signing workflow.
 * CRITICAL ISOLATION RULE: ZERO imports from com.example.networking or com.example.hot.
 */
class ColdWalletManager(
    private val authManager: LocalAuthManager,
    private val offlineSigner: OfflineSigner,
    private val replayStore: ReplayNonceStore = InMemoryReplayNonceStore()
) {
    val isLocked: Boolean
        get() = authManager.isLocked.value

    fun parseUnsignedQrForConfirmation(
        qrPayload: String,
        expectedNetworkId: String,
        expectedSignerAddress: String? = null
    ): Result<ColdReviewPackage> {
        if (isLocked) {
            SecureLogger.w("ColdWallet", "Rejected QR processing while wallet is locked")
            return Result.failure(IllegalStateException("Wallet is locked"))
        }

        val envelope = QrProtocol.parseUnsignedEnvelope(
            qrPayload = qrPayload,
            expectedNetworkId = expectedNetworkId,
            replayStore = replayStore
        ).getOrElse { return Result.failure(it) }

        val decoded = TronTransactionCodec.decodeRawData(envelope.rawDataHex)
            .getOrElse { return Result.failure(it) }

        if (!decoded.txIdHex.equals(envelope.txIdHex, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Decoded txID mismatch"))
        }

        val validation = TransactionValidator.validate(
            tx = decoded,
            expectedNetworkId = expectedNetworkId,
            expectedSignerAddress = expectedSignerAddress
        )
        if (!validation.isValid) {
            return Result.failure(IllegalArgumentException(validation.errors.joinToString("; ")))
        }

        return Result.success(ColdReviewPackage(envelope, decoded, validation))
    }

    /**
     * Signs an explicitly user-confirmed transaction package, marks its nonce & txID as seen
     * for anti-replay protection, and exports a signed QR envelope.
     */
    fun signConfirmedPackage(
        reviewPackage: ColdReviewPackage,
        addressIndex: Int = 0
    ): Result<String> {
        if (isLocked) {
            return Result.failure(IllegalStateException("Wallet is locked"))
        }

        // Reserve before signing to prevent concurrent requests from signing the same
        // nonce/txID pair. A failed attempt consumes the envelope by design (fail closed).
        if (!replayStore.claim(
                reviewPackage.envelope.nonce,
                reviewPackage.envelope.txIdHex,
                System.currentTimeMillis()
            )
        ) {
            return Result.failure(IllegalStateException("Replay blocked: transaction already claimed"))
        }

        val signed = offlineSigner.signDecodedTransaction(
            rawDataHex = reviewPackage.envelope.rawDataHex,
            addressIndex = addressIndex
        ).getOrElse { return Result.failure(it) }

        return QrProtocol.encodeSignedEnvelope(
            networkId = reviewPackage.envelope.networkId,
            txIdHex = signed.txIdHex,
            rawDataHex = signed.rawDataHex,
            signatureHex = signed.signatureHex,
            signerAddress = signed.signerAddress,
            nonce = reviewPackage.envelope.nonce
        )
    }
}
