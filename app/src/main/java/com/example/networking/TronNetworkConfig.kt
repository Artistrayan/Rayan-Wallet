package com.example.networking

import com.example.BuildConfig

enum class TronNetwork(
    val id: String,
    val displayNameEn: String,
    val displayNameFa: String,
    val isMainnet: Boolean,
    val primaryRpcUrl: String,
    val fallbackRpcUrls: List<String>,
    val explorerBaseUrl: String,
    val verifiedUsdtContract: String,
    val usdtDecimals: Int = 6
) {
    NILE_TESTNET(
        id = "nile",
        displayNameEn = "TRON Nile Testnet",
        displayNameFa = "شبکه تست TRON Nile",
        isMainnet = false,
        primaryRpcUrl = "https://nile.trongrid.io",
        fallbackRpcUrls = listOf("https://api.nileex.io"),
        explorerBaseUrl = "https://nile.tronscan.org",
        verifiedUsdtContract = "TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf",
        usdtDecimals = 6
    ),
    MAINNET(
        id = "mainnet",
        displayNameEn = "TRON Mainnet",
        displayNameFa = "شبکه اصلی TRON",
        isMainnet = true,
        primaryRpcUrl = "https://api.trongrid.io",
        fallbackRpcUrls = listOf("https://api.tronstack.io"),
        explorerBaseUrl = "https://tronscan.org",
        verifiedUsdtContract = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t",
        usdtDecimals = 6
    ),
    SHASTA_TESTNET(
        id = "shasta",
        displayNameEn = "TRON Shasta Testnet",
        displayNameFa = "شبکه تست TRON Shasta",
        isMainnet = false,
        primaryRpcUrl = "https://api.shasta.trongrid.io",
        fallbackRpcUrls = emptyList(),
        explorerBaseUrl = "https://shasta.tronscan.org",
        verifiedUsdtContract = "TG3XXyExBkPp9nzdajDZsozEu4BkaSJozs",
        usdtDecimals = 6
    );

    val allEndpoints: List<String>
        get() = listOf(primaryRpcUrl) + fallbackRpcUrls

    companion object {
        fun fromId(id: String?): TronNetwork =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: NILE_TESTNET
    }
}

object TronNetworkConfig {
    const val MAINNET_USDT_CONTRACT = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
    const val DEFAULT_TRC20_FEE_LIMIT_SUN = 40_000_000L // 40 TRX safety cap
    const val DEFAULT_TRX_BANDWIDTH_ESTIMATE = 270
    const val DEFAULT_NEW_ACCOUNT_ACTIVATION_SUN = 1_100_000L // ~1.1 TRX

    fun isVerifiedUsdtContract(network: TronNetwork, contractAddress: String): Boolean {
        return network.verifiedUsdtContract.equals(contractAddress.trim(), ignoreCase = false)
    }

    fun getApiKey(network: TronNetwork): String? {
        val raw = when (network) {
            TronNetwork.MAINNET -> runCatching { BuildConfig.TRON_MAINNET_API_KEY }.getOrNull()
            TronNetwork.NILE_TESTNET -> runCatching { BuildConfig.TRON_NILE_API_KEY }.getOrNull()
            TronNetwork.SHASTA_TESTNET -> null
        }
        return raw?.trim()?.takeIf {
            it.isNotEmpty() && !it.startsWith("REPLACE_WITH_")
        }
    }

    fun txExplorerUrl(network: TronNetwork, txId: String): String {
        return "${network.explorerBaseUrl}/#/transaction/$txId"
    }

    fun addressExplorerUrl(network: TronNetwork, address: String): String {
        return "${network.explorerBaseUrl}/#/address/$address"
    }
}
