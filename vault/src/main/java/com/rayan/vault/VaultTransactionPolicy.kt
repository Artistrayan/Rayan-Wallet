package com.rayan.vault

import com.example.crypto.AmountMath
import com.example.crypto.TronAddress
import com.example.walletcore.DecodedTronTransaction
import com.example.walletcore.TronContractKind
import com.example.walletcore.Trc20Action
import com.example.qr.UnsignedQrEnvelope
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
    const val MAX_FEE_LIMIT_SUN = 200_000_000L
    const val MAX_TX_FUTURE_MILLIS = 15 * 60 * 1000L
    const val MAINNET_SIGNING_ENABLED = false

    fun isSupportedNetwork(networkId: String): Boolean = networkId == SIGNING_NETWORK

    fun validate(
        envelope: UnsignedQrEnvelope,
        tx: DecodedTronTransaction,
        expectedAddress: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<VaultTransactionReview> = runCatching {
        require(isSupportedNetwork(envelope.networkId)) { "Vault transaction signing is currently restricted to TRON Nile testnet." }
        require(TronAddress.isValidBase58Address(tx.ownerAddress)) { "Invalid transaction owner address" }
        require(tx.ownerAddress == expectedAddress) { "Transaction owner does not match this Vault" }
        require(TronAddress.isValidBase58Address(tx.toAddress)) { "Invalid recipient address" }
        require(tx.expirationMillis > nowMillis) { "Transaction has expired" }
        require(tx.expirationMillis - nowMillis <= MAX_TX_FUTURE_MILLIS) { "Transaction expiry is outside the permitted window" }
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
            require(tx.trc20Action == Trc20Action.TRANSFER) { "Vault only permits explicit USDT transfer calls" }
            require(!tx.isUnlimitedApproval) { "Unlimited token approval is forbidden" }
            require(tx.amountBaseUnits > BigInteger.ZERO) { "USDT amount must be positive" }
            asset = "USDT"
            baseUnits = tx.amountBaseUnits
        }
        VaultTransactionReview(envelope, tx, asset, AmountMath.formatFromBaseUnits(baseUnits, 6))
    }
}
