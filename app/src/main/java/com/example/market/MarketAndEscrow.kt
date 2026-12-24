package com.example.market

import com.example.cold.OfflineSigner
import com.example.crypto.HexUtils
import com.example.crypto.TronAddress
import com.example.crypto.TronCryptoUtils
import com.example.networking.ContractInspection
import com.example.networking.TronNetwork
import com.example.networking.TronNetworkConfig
import com.example.networking.TronRpcClient
import com.example.security.ProductionSafety
import java.nio.charset.StandardCharsets

/**
 * Rayan Digital Market authentication & Escrow validation module.
 *
 * Security Domain Separation:
 * - Never shares mnemonic, seed, private key, PIN, or Keystore keys with Rayan Market.
 * - Uses single-use, domain-bound, expiring signed challenges (TIP-191 personal sign).
 * - Escrow contract execution remains gated behind ProductionSafety.isRealEscrowEnabled.
 */
data class MarketAuthChallenge(
    val domain: String,
    val nonce: String,
    val networkId: String,
    val issuedAtMillis: Long,
    val expiresAtMillis: Long,
    val statement: String
) {
    fun canonicalPayload(): String {
        return buildString {
            appendLine("Rayan Digital Market Auth")
            appendLine("Domain: $domain")
            appendLine("Network: $networkId")
            appendLine("Nonce: $nonce")
            appendLine("IssuedAt: $issuedAtMillis")
            appendLine("ExpiresAt: $expiresAtMillis")
            append("Statement: $statement")
        }
    }
}

data class SignedMarketAuthResponse(
    val address: String,
    val domain: String,
    val nonce: String,
    val signatureHex: String,
    val payloadHashHex: String
)

enum class EscrowState {
    AWAITING_CONTRACT_DEPLOYMENT,
    DEPOSIT_PENDING,
    FUNDED,
    RELEASED,
    DISPUTED,
    REFUNDED,
    REJECTED
}

data class EscrowActivityItem(
    val escrowId: String,
    val networkId: String,
    val contractAddress: String,
    val counterpartyAddress: String,
    val amountUsdtBaseUnits: String,
    val state: EscrowState,
    val updatedAtMillis: Long
)

data class EscrowValidationResult(
    val isValid: Boolean,
    val contractInspection: ContractInspection?,
    val issues: List<String>
)

class MarketAuthManager(
    private val offlineSigner: OfflineSigner
) {
    private val usedNonces = mutableSetOf<String>()

    companion object {
        const val ALLOWED_MARKET_DOMAIN = "market.rayan.digital"
        const val MAX_CHALLENGE_TTL_MILLIS = 5 * 60 * 1000L
    }

    @Synchronized
    fun validateChallenge(
        challenge: MarketAuthChallenge,
        expectedNetworkId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<Unit> {
        if (!challenge.domain.equals(ALLOWED_MARKET_DOMAIN, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Untrusted auth domain: ${challenge.domain}"))
        }
        if (!challenge.networkId.equals(expectedNetworkId, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Challenge network mismatch"))
        }
        if (challenge.nonce.length < 16) {
            return Result.failure(IllegalArgumentException("Challenge nonce too short"))
        }
        if (usedNonces.contains(challenge.nonce)) {
            return Result.failure(IllegalStateException("Replay detected: challenge nonce already used"))
        }
        if (challenge.expiresAtMillis <= nowMillis) {
            return Result.failure(IllegalArgumentException("Auth challenge has expired"))
        }
        if (challenge.expiresAtMillis - challenge.issuedAtMillis > MAX_CHALLENGE_TTL_MILLIS) {
            return Result.failure(IllegalArgumentException("Auth challenge validity window too long"))
        }
        return Result.success(Unit)
    }

    @Synchronized
    fun signChallengeAfterUserApproval(
        challenge: MarketAuthChallenge,
        expectedNetworkId: String,
        addressIndex: Int = 0
    ): Result<SignedMarketAuthResponse> {
        validateChallenge(challenge, expectedNetworkId)
            .onFailure { return Result.failure(it) }

        val payloadBytes = challenge.canonicalPayload().toByteArray(StandardCharsets.UTF_8)
        val (address, signatureHex) = offlineSigner.signChallenge(payloadBytes, addressIndex)
            .getOrElse { return Result.failure(it) }

        usedNonces.add(challenge.nonce)
        val hashHex = HexUtils.bytesToHex(TronCryptoUtils.sha256(payloadBytes))
        return Result.success(
            SignedMarketAuthResponse(
                address = address,
                domain = challenge.domain,
                nonce = challenge.nonce,
                signatureHex = signatureHex,
                payloadHashHex = hashHex
            )
        )
    }
}

class EscrowService(
    private val rpcClient: TronRpcClient
) {
    /**
     * Validates an Escrow smart contract on-chain before allowing any user interaction.
     * Note: Actual escrow transactions remain gated until ProductionSafety.isRealEscrowEnabled = true.
     */
    suspend fun validateEscrowContract(
        network: TronNetwork,
        escrowContractAddress: String,
        tokenContractAddress: String,
        expectedBytecodeSha256: String? = null
    ): EscrowValidationResult {
        val issues = mutableListOf<String>()

        if (!ProductionSafety.isRealEscrowEnabled) {
            issues.add("Live escrow transactions are currently gated pending audited contract deployment.")
        }
        if (!TronAddress.isValidBase58Address(escrowContractAddress)) {
            issues.add("Invalid escrow contract address.")
            return EscrowValidationResult(false, null, issues)
        }
        if (!TronNetworkConfig.isVerifiedUsdtContract(network, tokenContractAddress)) {
            issues.add("Escrow token contract does not match verified USDT TRC20 on ${network.id}.")
        }

        val inspection = rpcClient.inspectContract(network, escrowContractAddress).getOrNull()
        if (inspection == null) {
            issues.add("Unable to reach TRON node to inspect escrow contract bytecode.")
        } else {
            if (!inspection.existsOnChain || !inspection.hasBytecode) {
                issues.add("Escrow contract bytecode not found on ${network.displayNameEn}.")
            } else if (expectedBytecodeSha256 != null &&
                !expectedBytecodeSha256.equals(inspection.bytecodeHashSha256, ignoreCase = true)
            ) {
                issues.add("Escrow contract bytecode hash mismatch!")
            }
        }

        return EscrowValidationResult(
            isValid = issues.isEmpty(),
            contractInspection = inspection,
            issues = issues
        )
    }
}
