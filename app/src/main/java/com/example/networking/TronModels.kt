package com.example.networking

import java.math.BigInteger

enum class TxConfirmationState {
    PENDING,
    CONFIRMED,
    SOLIDIFIED,
    FAILED,
    UNKNOWN
}

enum class TxDirection {
    INCOMING,
    OUTGOING,
    CONTRACT_CALL,
    SELF
}

data class AccountOverview(
    val address: String,
    val networkId: String,
    val isActivated: Boolean,
    val trxBalanceSun: BigInteger,
    val usdtBalanceBaseUnits: BigInteger?,
    val freeBandwidthRemaining: Long,
    val stakedBandwidthRemaining: Long,
    val energyRemaining: Long,
    val energyLimit: Long,
    val latestBlockNumber: Long,
    val solidifiedBlockNumber: Long,
    val fetchedAtMillis: Long,
    val endpointUsed: String
)

data class TronTxRecord(
    val txId: String,
    val networkId: String,
    val direction: TxDirection,
    val assetSymbol: String,
    val decimals: Int,
    val contractAddress: String?,
    val fromAddress: String,
    val toAddress: String,
    val amountBaseUnits: BigInteger,
    val feeSun: BigInteger,
    val timestampMillis: Long,
    val blockNumber: Long?,
    val state: TxConfirmationState,
    val errorMessage: String? = null
)

data class BlockRefInfo(
    val blockNumber: Long,
    val solidifiedBlockNumber: Long,
    val refBlockBytesHex: String,
    val refBlockHashHex: String,
    val timestampMillis: Long
)

data class FeeEstimate(
    val estimatedBandwidthBytes: Int,
    val estimatedEnergy: Long,
    val recipientNeedsActivation: Boolean,
    val suggestedFeeLimitSun: Long,
    val estimatedTrxFeeSun: Long
)

data class BroadcastOutcome(
    val txId: String,
    val accepted: Boolean,
    val code: String?,
    val message: String?
)

data class ContractInspection(
    val address: String,
    val existsOnChain: Boolean,
    val hasBytecode: Boolean,
    val bytecodeHashSha256: String?,
    val name: String?
)

sealed class DataLoadState<out T> {
    data object Idle : DataLoadState<Nothing>()
    data object Loading : DataLoadState<Nothing>()
    data class Success<T>(val data: T) : DataLoadState<T>()
    data class Unavailable(val reason: String) : DataLoadState<Nothing>()
}
