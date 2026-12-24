package com.example.dapp

import com.example.BuildConfig
import com.example.crypto.AmountMath
import com.example.networking.TronNetwork
import com.example.networking.TronNetworkConfig
import com.example.walletcore.DecodedTronTransaction
import com.example.walletcore.Trc20Action
import java.net.URI

data class DAppRiskWarning(
    val code: String,
    val severity: RiskSeverity,
    val messageEn: String,
    val messageFa: String
)

enum class RiskSeverity {
    INFO,
    WARNING,
    CRITICAL
}

data class WalletConnectUriInfo(
    val rawUri: String,
    val topic: String,
    val version: Int,
    val relayProtocol: String
)

data class DAppSessionRecord(
    val topic: String,
    val dappName: String,
    val dappUrl: String,
    val networkId: String,
    val accountAddress: String,
    val connectedAtMillis: Long
)

/**
 * WalletConnect v2-compatible session & request safety analyzer.
 * Never auto-approves connections or signing requests.
 * Live relay connections require WALLETCONNECT_PROJECT_ID in Secrets/BuildConfig.
 */
object DAppSecurityAnalyzer {

    fun getWalletConnectProjectId(): String? {
        val raw = runCatching { BuildConfig.WALLETCONNECT_PROJECT_ID }.getOrNull()
        return raw?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("REPLACE_WITH_") }
    }

    fun isRelayConfigured(): Boolean = getWalletConnectProjectId() != null

    /**
     * Parses and validates a WalletConnect v2 pairing URI (wc:<topic>@2?relay-protocol=irn&symKey=...).
     */
    fun parseWalletConnectUri(uri: String): Result<WalletConnectUriInfo> {
        return try {
            val trimmed = uri.trim()
            require(trimmed.startsWith("wc:")) { "URI must start with wc:" }
            val withoutScheme = trimmed.removePrefix("wc:")
            val atIndex = withoutScheme.indexOf('@')
            require(atIndex > 8) { "Invalid WalletConnect topic" }
            val topic = withoutScheme.substring(0, atIndex)
            val rest = withoutScheme.substring(atIndex + 1)
            val qIndex = rest.indexOf('?')
            val versionStr = if (qIndex == -1) rest else rest.substring(0, qIndex)
            val version = versionStr.toIntOrNull() ?: throw IllegalArgumentException("Invalid WC version")
            require(version == 2) { "Only WalletConnect v2 URIs are supported" }
            val query = if (qIndex != -1) rest.substring(qIndex + 1) else ""
            val params = query.split("&").mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq > 0) part.substring(0, eq) to part.substring(eq + 1) else null
            }.toMap()
            val relay = params["relay-protocol"] ?: "irn"
            Result.success(
                WalletConnectUriInfo(
                    rawUri = trimmed,
                    topic = topic,
                    version = version,
                    relayProtocol = relay
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(e.message ?: "Invalid WalletConnect URI"))
        }
    }

    /**
     * Validates a DApp origin URL (HTTPS-only).
     */
    fun validateDAppUrl(url: String): Boolean {
        return try {
            val uri = URI(url.trim())
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Evaluates a decoded transaction requested by a DApp for security risks before user approval.
     */
    fun analyzeSigningRequest(
        tx: DecodedTronTransaction,
        activeNetwork: TronNetwork,
        requestNetworkId: String
    ): List<DAppRiskWarning> {
        val warnings = mutableListOf<DAppRiskWarning>()

        if (!requestNetworkId.equals(activeNetwork.id, ignoreCase = true)) {
            warnings.add(
                DAppRiskWarning(
                    code = "NETWORK_MISMATCH",
                    severity = RiskSeverity.CRITICAL,
                    messageEn = "Network mismatch: DApp requested $requestNetworkId while wallet is on ${activeNetwork.id}.",
                    messageFa = "عدم تطابق شبکه: DApp شبکه $requestNetworkId را درخواست کرده است."
                )
            )
        }

        val contractAddress = tx.contractAddress
        if (contractAddress != null && !TronNetworkConfig.isVerifiedUsdtContract(activeNetwork, contractAddress)) {
            warnings.add(
                DAppRiskWarning(
                    code = "UNVERIFIED_CONTRACT",
                    severity = RiskSeverity.WARNING,
                    messageEn = "Unverified smart contract: verify contract address before approving.",
                    messageFa = "قرارداد هوشمند تأییدنشده: پیش از تأیید، آدرس قرارداد را بررسی کنید."
                )
            )
        }

        if (tx.isUnlimitedApproval) {
            warnings.add(
                DAppRiskWarning(
                    code = "UNLIMITED_APPROVAL",
                    severity = RiskSeverity.CRITICAL,
                    messageEn = "CRITICAL: This DApp requests UNLIMITED token spending permission (MAX_UINT256).",
                    messageFa = "هشدار بحرانی: این DApp درخواست مجوز برداشت نامحدود توکن دارد."
                )
            )
        } else if (tx.trc20Action == Trc20Action.APPROVE && tx.amountBaseUnits > java.math.BigInteger.ZERO) {
            val formatted = AmountMath.formatFromBaseUnits(tx.amountBaseUnits, 6)
            warnings.add(
                DAppRiskWarning(
                    code = "TOKEN_APPROVAL",
                    severity = RiskSeverity.WARNING,
                    messageEn = "Token approval grants the spender permission to transfer up to $formatted units.",
                    messageFa = "این مجوز به قرارداد اجازه می‌دهد تا سقف $formatted واحد توکن برداشت کند."
                )
            )
        }

        if (tx.trc20Action == Trc20Action.UNKNOWN) {
            warnings.add(
                DAppRiskWarning(
                    code = "OPAQUE_CONTRACT_CALL",
                    severity = RiskSeverity.WARNING,
                    messageEn = "Unknown contract method selector. Only proceed if you trust this contract.",
                    messageFa = "تابع قرارداد ناشناخته است. تنها در صورت اطمینان کامل ادامه دهید."
                )
            )
        }

        return warnings
    }
}
