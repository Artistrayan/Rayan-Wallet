package com.example.hot

import com.example.crypto.HexUtils
import com.example.crypto.TronSigner
import com.example.networking.BroadcastOutcome
import com.example.networking.FeeEstimate
import com.example.networking.TronNetwork
import com.example.networking.TronNetworkConfig
import com.example.networking.TronRpcClient
import com.example.networking.TronTxRecord
import com.example.qr.QrProtocol
import com.example.security.LocalAuthManager
import com.example.security.ProductionSafety
import com.example.security.SecureLogger
import com.example.walletcore.TronTransactionCodec
import java.math.BigInteger

/**
 * HotWalletManager coordinates all online operations: balances, history, fee estimation,
 * unsigned transaction construction for Cold Wallet QR signing, and signed transaction broadcast.
 */
class HotWalletManager(
    private val authManager: LocalAuthManager,
    private val balanceChecker: OnlineBalanceChecker,
    private val rpcClient: TronRpcClient
) {
    val isLocked: Boolean
        get() = authManager.isLocked.value

    suspend fun getAccountOverview(network: TronNetwork, address: String) =
        if (isLocked) Result.failure(IllegalStateException("Wallet is locked"))
        else balanceChecker.fetchAccountOverview(network, address)

    suspend fun getHistory(network: TronNetwork, address: String): Result<List<TronTxRecord>> =
        if (isLocked) Result.failure(IllegalStateException("Wallet is locked"))
        else rpcClient.getTransactionHistory(network, address)

    suspend fun getTransactionDetails(network: TronNetwork, txId: String): Result<TronTxRecord> =
        if (isLocked) Result.failure(IllegalStateException("Wallet is locked"))
        else rpcClient.getTransactionDetails(network, txId)

    suspend fun estimateFee(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        isUsdt: Boolean
    ): Result<FeeEstimate> =
        if (isLocked) Result.failure(IllegalStateException("Wallet is locked"))
        else rpcClient.estimateTransferFee(network, fromAddress, toAddress, isUsdt)

    suspend fun createUnsignedTrxTransfer(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        amountSun: Long
    ): Result<String> {
        if (isLocked) return Result.failure(IllegalStateException("Wallet is locked"))
        return rpcClient.createUnsignedTrxTransfer(network, fromAddress, toAddress, amountSun)
    }

    suspend fun createUnsignedUsdtTransfer(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        amountBaseUnits: BigInteger,
        feeLimitSun: Long = TronNetworkConfig.DEFAULT_TRC20_FEE_LIMIT_SUN
    ): Result<String> {
        if (isLocked) return Result.failure(IllegalStateException("Wallet is locked"))
        return rpcClient.createUnsignedTrc20Transfer(
            network = network,
            fromAddress = fromAddress,
            toAddress = toAddress,
            contractAddress = network.verifiedUsdtContract,
            amountBaseUnits = amountBaseUnits,
            feeLimitSun = feeLimitSun
        )
    }

    fun exportUnsignedTxQr(network: TronNetwork, rawDataHex: String): Result<String> {
        if (isLocked) return Result.failure(IllegalStateException("Wallet is locked"))
        return QrProtocol.encodeUnsignedEnvelope(network.id, rawDataHex)
    }

    suspend fun broadcastSignedQr(
        network: TronNetwork,
        qrPayload: String
    ): Result<BroadcastOutcome> {
        if (isLocked) return Result.failure(IllegalStateException("Wallet is locked"))
        val envelope = QrProtocol.parseSignedEnvelope(qrPayload, expectedNetworkId = network.id)
            .getOrElse { return Result.failure(it) }
        verifySignedTransaction(
            network = network,
            txId = envelope.txIdHex,
            rawDataHex = envelope.rawDataHex,
            signatureHex = envelope.signatureHex,
            expectedSignerAddress = envelope.signerAddress
        ).getOrElse { return Result.failure(it) }

        SecureLogger.d("HotWallet", "Broadcasting cryptographically verified signed QR on ${network.id}")
        return rpcClient.broadcastSignedTransaction(
            network = network,
            txId = envelope.txIdHex,
            rawDataHex = envelope.rawDataHex,
            signatureHex = envelope.signatureHex
        )
    }

    suspend fun broadcastSignedTransaction(
        network: TronNetwork,
        txId: String,
        rawDataHex: String,
        signatureHex: String
    ): Result<BroadcastOutcome> {
        if (isLocked) return Result.failure(IllegalStateException("Wallet is locked"))
        verifySignedTransaction(network, txId, rawDataHex, signatureHex, null)
            .getOrElse { return Result.failure(it) }
        return rpcClient.broadcastSignedTransaction(network, txId, rawDataHex, signatureHex)
    }

    private fun verifySignedTransaction(
        network: TronNetwork,
        txId: String,
        rawDataHex: String,
        signatureHex: String,
        expectedSignerAddress: String?
    ): Result<String> = runCatching {
        ProductionSafety.checkBroadcastAllowed(network.isMainnet).getOrThrow()
        val decoded = TronTransactionCodec.decodeRawData(rawDataHex).getOrThrow()
        val computedTxId = TronTransactionCodec.computeTxId(HexUtils.hexToBytes(rawDataHex))
        require(computedTxId.equals(txId, ignoreCase = true)) { "Broadcast transaction ID does not match raw transaction bytes" }
        val signature = HexUtils.hexToBytes(signatureHex)
        require(signature.size == 65) { "TRON signature must be exactly 65 bytes" }
        val recoveredAddress = TronSigner.recoverTronAddress(HexUtils.hexToBytes(computedTxId), signature)
            ?: throw SecurityException("Signature recovery failed")
        require(recoveredAddress == decoded.ownerAddress) { "Signature does not belong to transaction owner" }
        if (expectedSignerAddress != null) {
            require(recoveredAddress == expectedSignerAddress) { "Signed QR signer address does not match recovered signer" }
        }
        recoveredAddress
    }

}
