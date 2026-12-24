package com.rayan.vault

import com.example.crypto.AmountMath
import com.example.crypto.HexUtils
import com.example.crypto.TronAddress
import com.example.walletcore.DecodedTronTransaction
import com.example.walletcore.TronContractKind
import com.example.walletcore.Trc20Action
import com.example.qr.UnsignedQrEnvelope
import com.example.qr.QrProtocol
import com.example.walletcore.TronTransactionCodec
import java.math.BigInteger

data class VaultTransactionReview(
    val envelope: UnsignedQrEnvelope,
    val transaction: DecodedTronTransaction,
    val asset: String,
    val amount: String
)

object VaultTransactionPolicy {
    const val SIGNING_NETWORK = "nile"
    const val NILE_USDT_CONTRACT = "TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf"
    const val MAX_FEE_LIMIT_SUN = 60_000_000L
    const val MAX_TX_FUTURE_MILLIS = 15L * 60 * 1000L
    const val MAINNET_SIGNING_ENABLED = false

    fun isSupportedNetwork(networkId: String): Boolean = networkId == SIGNING_NETWORK

    fun validate(
        envelope: UnsignedQrEnvelope,
        tx: DecodedTronTransaction,
        expectedAddress: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<VaultTransactionReview> = runCatching {
        require(isSupportedNetwork(envelope.networkId)) { "Vault transaction signing is currently restricted to TRON Nile testnet." }
        require(envelope.txIdHex.length == 64 && HexUtils.isValidHex(envelope.txIdHex)) { "Invalid transaction ID" }
        require(envelope.rawDataHex.isNotBlank() && envelope.rawDataHex.length <= QrProtocol.MAX_PAYLOAD_BYTES * 2 && HexUtils.isValidHex(envelope.rawDataHex)) {
            "Raw transaction payload is invalid or too large"
        }
        require(envelope.nonce.length in 16..64 && HexUtils.isValidHex(envelope.nonce)) { "Invalid one-time request nonce" }
        require(envelope.issuedAtMillis <= nowMillis + QrProtocol.MAX_CLOCK_SKEW_MILLIS) { "Request timestamp is in the future" }
        require(envelope.expiresAtMillis > nowMillis && envelope.expiresAtMillis >= envelope.issuedAtMillis) { "Unsigned request has expired or invalid timing" }
        require(envelope.expiresAtMillis - envelope.issuedAtMillis <= QrProtocol.DEFAULT_VALIDITY_MILLIS) { "Unsigned request validity window is too long" }
        require(TronTransactionCodec.computeTxId(HexUtils.hexToBytes(envelope.rawDataHex)).equals(envelope.txIdHex, ignoreCase = true)) {
            "Transaction ID does not match the raw transaction bytes"
        }
        require(tx.txIdHex.equals(envelope.txIdHex, ignoreCase = true)) {
            "Decoded transaction ID does not match the reviewed envelope"
        }
        require(TronAddress.isValidBase58Address(expectedAddress)) { "Invalid expected Vault address" }
        require(TronAddress.isValidBase58Address(tx.ownerAddress)) { "Invalid transaction owner address" }
        require(tx.ownerAddress == expectedAddress) { "Transaction owner does not match this Vault" }
        require(TronAddress.isValidBase58Address(tx.toAddress)) { "Invalid recipient address" }
        require(tx.timestampMillis <= nowMillis + QrProtocol.MAX_CLOCK_SKEW_MILLIS) { "Transaction timestamp is in the future" }
        require(nowMillis - tx.timestampMillis <= MAX_TX_FUTURE_MILLIS) { "Transaction timestamp is too old" }
        require(tx.expirationMillis > nowMillis && tx.expirationMillis > tx.timestampMillis) {
            "Transaction has expired or has an invalid expiry timestamp"
        }
        require(tx.expirationMillis - tx.timestampMillis <= MAX_TX_FUTURE_MILLIS) { "Transaction expiry window is too long" }
        require(tx.feeLimitSun >= BigInteger.ZERO && tx.feeLimitSun <= BigInteger.valueOf(MAX_FEE_LIMIT_SUN)) {
            "Transaction fee limit exceeds the Vault safety ceiling"
        }

        val asset: String
        val baseUnits: BigInteger
        if (tx.contractAddress == null) {
            require(tx.contractKind == TronContractKind.TRANSFER_CONTRACT) { "Unsupported native transaction type" }
            require(tx.callValueSun > BigInteger.ZERO) { "TRX transfer amount must be positive" }
            asset = "TRX"
            baseUnits = tx.callValueSun
        } else {
            require(tx.contractKind == TronContractKind.TRIGGER_SMART_CONTRACT) { "Unsupported smart-contract operation" }
            require(tx.contractAddress == NILE_USDT_CONTRACT) { "Unknown contract blocked by Vault policy" }
            require(tx.feeLimitSun > BigInteger.ZERO) { "USDT contract transaction requires a positive fee limit" }
            require(tx.trc20Action == Trc20Action.TRANSFER) { "Vault only permits explicit USDT transfer calls" }
            require(!tx.isUnlimitedApproval) { "Unlimited token approval is forbidden" }
            require(tx.amountBaseUnits > BigInteger.ZERO) { "USDT amount must be positive" }
            asset = "USDT"
            baseUnits = tx.amountBaseUnits
        }
        VaultTransactionReview(envelope, tx, asset, AmountMath.formatFromBaseUnits(baseUnits, 6))
    }
}
