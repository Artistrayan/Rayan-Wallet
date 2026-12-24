package com.example.cold

import com.example.crypto.AmountMath
import com.example.crypto.TronAddress
import com.example.walletcore.DecodedTronTransaction
import com.example.walletcore.Trc20Action
import java.math.BigInteger

data class TransactionValidationReport(
    val isValid: Boolean,
    val errors: List<String>,
    val warnings: List<String>
)

/**
 * Strict offline transaction validator for the Cold Wallet (WYSIWYS).
 * Validates decoded raw protobuf bytes independently — NEVER trusts external display labels.
 * ZERO network imports allowed.
 */
object TransactionValidator {
    const val MAX_ALLOWED_FEE_LIMIT_SUN = 200_000_000L // 200 TRX hard safety warning cap
    private const val KNOWN_MAINNET_USDT = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
    private const val KNOWN_NILE_USDT = "TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf"
    private const val KNOWN_SHASTA_USDT = "TG3XXyExBkPp9nzdajDZsozEu4BkaSJozs"

    fun validate(
        tx: DecodedTronTransaction,
        expectedNetworkId: String,
        expectedSignerAddress: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): TransactionValidationReport {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (!TronAddress.isValidBase58Address(tx.ownerAddress)) {
            errors.add("Invalid sender address")
        }
        if (!TronAddress.isValidBase58Address(tx.toAddress)) {
            errors.add("Invalid recipient address")
        }
        if (expectedSignerAddress != null && tx.ownerAddress != expectedSignerAddress) {
            errors.add("Transaction sender does not match selected Cold Wallet account")
        }
        if (tx.expirationMillis <= nowMillis) {
            errors.add("Transaction has expired")
        }
        if (tx.amountBaseUnits <= BigInteger.ZERO && tx.trc20Action != Trc20Action.APPROVE) {
            errors.add("Amount must be greater than zero")
        }

        val expectedUsdt = when (expectedNetworkId.lowercase()) {
            "mainnet" -> KNOWN_MAINNET_USDT
            "nile" -> KNOWN_NILE_USDT
            "shasta" -> KNOWN_SHASTA_USDT
            else -> null
        }

        val contractAddress = tx.contractAddress
        if (contractAddress != null) {
            if (!TronAddress.isValidBase58Address(contractAddress)) {
                errors.add("Invalid smart contract address")
            }
            if (tx.feeLimitSun <= BigInteger.ZERO) {
                errors.add("Smart contract transaction requires positive fee_limit")
            }
            if (tx.feeLimitSun > BigInteger.valueOf(MAX_ALLOWED_FEE_LIMIT_SUN)) {
                warnings.add("Unusually high fee_limit (${AmountMath.formatFromBaseUnits(tx.feeLimitSun, 6)} TRX)")
            }
            if (expectedUsdt != null && tx.contractAddress != expectedUsdt) {
                warnings.add("Contract is not the verified USDT TRC20 contract for $expectedNetworkId")
            }
            if (tx.trc20Action == Trc20Action.UNKNOWN) {
                warnings.add("Unknown smart contract function selector — inspect raw call data carefully")
            }
            if (tx.isUnlimitedApproval) {
                warnings.add("DANGER: Unlimited token approval (MAX_UINT256) requested!")
            }
        }

        if (tx.ownerAddress == tx.toAddress && tx.contractAddress == null) {
            warnings.add("Self-transfer detected")
        }

        return TransactionValidationReport(
            isValid = errors.isEmpty(),
            errors = errors,
            warnings = warnings
        )
    }
}
