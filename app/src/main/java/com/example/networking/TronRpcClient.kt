package com.example.networking

import com.example.crypto.AmountMath
import com.example.crypto.HexUtils
import com.example.crypto.TronAddress
import com.example.crypto.TronCryptoUtils
import com.example.security.ProductionSafety
import com.example.security.SecureLogger
import com.example.walletcore.TronTransactionCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigInteger
import java.util.concurrent.TimeUnit

/**
 * Interface for interacting with the TRON Blockchain HTTP/RPC API.
 * STRICT SEPARATION: Never import or inject this into com.example.cold.
 */
interface TronRpcClient {
    suspend fun getAccountOverview(network: TronNetwork, address: String): Result<AccountOverview>
    suspend fun getTrc20Balance(network: TronNetwork, address: String, contractAddress: String): Result<BigInteger>
    suspend fun getLatestBlockRef(network: TronNetwork): Result<BlockRefInfo>
    suspend fun getTransactionHistory(network: TronNetwork, address: String, limit: Int = 30): Result<List<TronTxRecord>>
    suspend fun getTransactionDetails(network: TronNetwork, txId: String): Result<TronTxRecord>
    suspend fun estimateTransferFee(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        isUsdt: Boolean
    ): Result<FeeEstimate>
    suspend fun createUnsignedTrxTransfer(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        amountSun: Long
    ): Result<String>
    suspend fun createUnsignedTrc20Transfer(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        contractAddress: String,
        amountBaseUnits: BigInteger,
        feeLimitSun: Long = TronNetworkConfig.DEFAULT_TRC20_FEE_LIMIT_SUN
    ): Result<String>
    suspend fun inspectContract(network: TronNetwork, contractAddress: String): Result<ContractInspection>
    suspend fun broadcastSignedTransaction(
        network: TronNetwork,
        txId: String,
        rawDataHex: String,
        signatureHex: String
    ): Result<BroadcastOutcome>
}

/**
 * Production OkHttp-based TRON Grid Full Node & v1 REST client.
 * - Enforces HTTPS-only endpoints
 * - Never fabricates balances, transactions, or receipts
 * - Supports bounded retry with backoff and endpoint failover
 * - Respects ProductionSafety gates for Mainnet broadcasts
 */
class TronRpcClientImpl(
    private val okHttpClient: OkHttpClient = defaultHttpClient()
) : TronRpcClient {

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val MAX_RETRIES_PER_ENDPOINT = 2
        private const val BASE_RETRY_DELAY_MS = 350L

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    override suspend fun getAccountOverview(
        network: TronNetwork,
        address: String
    ): Result<AccountOverview> = withContext(Dispatchers.IO) {
        if (!TronAddress.isValidBase58Address(address)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid TRON address"))
        }

        val payload = JSONObject()
            .put("address", address)
            .put("visible", true)

        val accountCall = executePostWithFailover(network, "/wallet/getaccount", payload)
        val (endpointUsed, accountJson) = accountCall.getOrElse { return@withContext Result.failure(it) }

        val isActivated = accountJson.has("address") && accountJson.optString("address").isNotEmpty()
        val trxBalanceSun = BigInteger.valueOf(accountJson.optLong("balance", 0L).coerceAtLeast(0L))

        val resourcesJson = executePostWithFailover(network, "/wallet/getaccountresource", payload)
            .getOrNull()?.second
        val freeNetLimit = resourcesJson?.optLong("freeNetLimit", 0L) ?: 0L
        val freeNetUsed = resourcesJson?.optLong("freeNetUsed", 0L) ?: 0L
        val netLimit = resourcesJson?.optLong("NetLimit", 0L) ?: 0L
        val netUsed = resourcesJson?.optLong("NetUsed", 0L) ?: 0L
        val energyLimit = resourcesJson?.optLong("EnergyLimit", 0L) ?: 0L
        val energyUsed = resourcesJson?.optLong("EnergyUsed", 0L) ?: 0L

        val nowBlock = executePostWithFailover(network, "/wallet/getnowblock", JSONObject())
            .getOrNull()?.second
        val latestBlockNumber = nowBlock
            ?.optJSONObject("block_header")
            ?.optJSONObject("raw_data")
            ?.optLong("number", 0L) ?: 0L

        val solidBlock = executePostWithFailover(network, "/walletsolidity/getnowblock", JSONObject())
            .getOrNull()?.second
        val solidifiedBlockNumber = solidBlock
            ?.optJSONObject("block_header")
            ?.optJSONObject("raw_data")
            ?.optLong("number", 0L) ?: 0L

        val usdtBalance = getTrc20Balance(network, address, network.verifiedUsdtContract).getOrNull()

        Result.success(
            AccountOverview(
                address = address,
                networkId = network.id,
                isActivated = isActivated,
                trxBalanceSun = trxBalanceSun,
                usdtBalanceBaseUnits = usdtBalance,
                freeBandwidthRemaining = (freeNetLimit - freeNetUsed).coerceAtLeast(0L),
                stakedBandwidthRemaining = (netLimit - netUsed).coerceAtLeast(0L),
                energyRemaining = (energyLimit - energyUsed).coerceAtLeast(0L),
                energyLimit = energyLimit,
                latestBlockNumber = latestBlockNumber,
                solidifiedBlockNumber = solidifiedBlockNumber,
                fetchedAtMillis = System.currentTimeMillis(),
                endpointUsed = endpointUsed
            )
        )
    }

    override suspend fun getTrc20Balance(
        network: TronNetwork,
        address: String,
        contractAddress: String
    ): Result<BigInteger> = withContext(Dispatchers.IO) {
        if (!TronAddress.isValidBase58Address(address) || !TronAddress.isValidBase58Address(contractAddress)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid address or contract"))
        }

        val parameter = TronAddress.toAbiAddressWord(address)
        val payload = JSONObject()
            .put("owner_address", address)
            .put("contract_address", contractAddress)
            .put("function_selector", "balanceOf(address)")
            .put("parameter", parameter)
            .put("visible", true)

        val (_, responseJson) = executePostWithFailover(network, "/wallet/triggerconstantcontract", payload)
            .getOrElse { return@withContext Result.failure(it) }

        val resultObj = responseJson.optJSONObject("result")
        if (resultObj != null && !resultObj.optBoolean("result", true)) {
            val msg = resultObj.optString("message", "Contract call failed")
            return@withContext Result.failure(IOException("balanceOf call rejected: $msg"))
        }

        val constantResult = responseJson.optJSONArray("constant_result")
            ?: return@withContext Result.failure(IOException("Missing constant_result from RPC"))
        if (constantResult.length() == 0) {
            return@withContext Result.success(BigInteger.ZERO)
        }
        AmountMath.parseUint256Hex(constantResult.optString(0, "0"))
    }

    override suspend fun getLatestBlockRef(network: TronNetwork): Result<BlockRefInfo> =
        withContext(Dispatchers.IO) {
            val (_, nowBlock) = executePostWithFailover(network, "/wallet/getnowblock", JSONObject())
                .getOrElse { return@withContext Result.failure(it) }

            val blockIdHex = nowBlock.optString("blockID", "")
            val rawHeader = nowBlock.optJSONObject("block_header")?.optJSONObject("raw_data")
                ?: return@withContext Result.failure(IOException("Missing block_header.raw_data"))
            val number = rawHeader.optLong("number", 0L)
            val timestamp = rawHeader.optLong("timestamp", System.currentTimeMillis())

            val blockNumBytes = ByteArray(8)
            var n = number
            for (i in 7 downTo 0) {
                blockNumBytes[i] = (n and 0xFFL).toByte()
                n = n ushr 8
            }
            val refBlockBytes = blockNumBytes.copyOfRange(6, 8)
            val blockIdBytes = HexUtils.hexToBytes(blockIdHex)
            require(blockIdBytes.size >= 16) { "Invalid blockID returned by node" }
            val refBlockHash = blockIdBytes.copyOfRange(8, 16)

            val solidBlock = executePostWithFailover(network, "/walletsolidity/getnowblock", JSONObject())
                .getOrNull()?.second
            val solidifiedNumber = solidBlock
                ?.optJSONObject("block_header")
                ?.optJSONObject("raw_data")
                ?.optLong("number", 0L) ?: 0L

            Result.success(
                BlockRefInfo(
                    blockNumber = number,
                    solidifiedBlockNumber = solidifiedNumber,
                    refBlockBytesHex = HexUtils.bytesToHex(refBlockBytes),
                    refBlockHashHex = HexUtils.bytesToHex(refBlockHash),
                    timestampMillis = timestamp
                )
            )
        }

    override suspend fun getTransactionHistory(
        network: TronNetwork,
        address: String,
        limit: Int
    ): Result<List<TronTxRecord>> = withContext(Dispatchers.IO) {
        if (!TronAddress.isValidBase58Address(address)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid TRON address"))
        }
        val safeLimit = limit.coerceIn(1, 50)
        val records = mutableListOf<TronTxRecord>()
        var anySuccess = false
        var lastError: Throwable? = null

        val trxResult = executeGetWithFailover(
            network,
            "/v1/accounts/$address/transactions?limit=$safeLimit&only_to=false&only_from=false"
        )
        trxResult.onSuccess { (_, json) ->
            anySuccess = true
            val arr = json.optJSONArray("data") ?: JSONArray()
            for (i in 0 until arr.length()) {
                parseTrxHistoryItem(network, address, arr.optJSONObject(i))?.let { records.add(it) }
            }
        }.onFailure { lastError = it }

        val trc20Result = executeGetWithFailover(
            network,
            "/v1/accounts/$address/transactions/trc20?limit=$safeLimit&contract_address=${network.verifiedUsdtContract}"
        )
        trc20Result.onSuccess { (_, json) ->
            anySuccess = true
            val arr = json.optJSONArray("data") ?: JSONArray()
            for (i in 0 until arr.length()) {
                parseTrc20HistoryItem(network, address, arr.optJSONObject(i))?.let { records.add(it) }
            }
        }.onFailure { lastError = it }

        if (!anySuccess) {
            return@withContext Result.failure(lastError ?: IOException("Transaction history unavailable"))
        }

        val sorted = records
            .distinctBy { "${it.txId}:${it.assetSymbol}" }
            .sortedByDescending { it.timestampMillis }
        Result.success(sorted)
    }

    override suspend fun getTransactionDetails(
        network: TronNetwork,
        txId: String
    ): Result<TronTxRecord> = withContext(Dispatchers.IO) {
        if (!HexUtils.isValidHex(txId) || txId.length != 64) {
            return@withContext Result.failure(IllegalArgumentException("Invalid txID"))
        }
        val payload = JSONObject().put("value", txId)
        val (_, txJson) = executePostWithFailover(network, "/wallet/gettransactionbyid", payload)
            .getOrElse { return@withContext Result.failure(it) }
        val infoJson = executePostWithFailover(network, "/wallet/gettransactioninfobyid", payload)
            .getOrNull()?.second
        val solidBlock = executePostWithFailover(network, "/walletsolidity/getnowblock", JSONObject())
            .getOrNull()?.second
        val solidNum = solidBlock?.optJSONObject("block_header")?.optJSONObject("raw_data")?.optLong("number", 0L) ?: 0L

        if (!txJson.has("txID")) {
            return@withContext Result.failure(IOException("Transaction not found on ${network.displayNameEn}"))
        }

        val blockNum = infoJson?.optLong("blockNumber", 0L)?.takeIf { it > 0L }
        val feeSun = BigInteger.valueOf(infoJson?.optLong("fee", 0L)?.coerceAtLeast(0L) ?: 0L)
        val receiptResult = infoJson?.optJSONObject("receipt")?.optString("result", "")
        val retArr = txJson.optJSONArray("ret")
        val contractRet = retArr?.optJSONObject(0)?.optString("contractRet", "") ?: ""

        val state = when {
            receiptResult == "REVERT" || receiptResult == "FAILED" ||
                (contractRet.isNotEmpty() && contractRet != "SUCCESS") -> TxConfirmationState.FAILED
            blockNum != null && solidNum > 0L && blockNum <= solidNum -> TxConfirmationState.SOLIDIFIED
            blockNum != null -> TxConfirmationState.CONFIRMED
            else -> TxConfirmationState.PENDING
        }

        val rawDataHex = txJson.optString("raw_data_hex", "")
        val decoded = if (rawDataHex.isNotEmpty()) {
            TronTransactionCodec.decodeRawData(rawDataHex).getOrNull()
        } else null

        val contractAddress = decoded?.contractAddress
        val assetSymbol = if (contractAddress != null &&
            TronNetworkConfig.isVerifiedUsdtContract(network, contractAddress)
        ) "USDT" else if (contractAddress != null) "TRC20" else "TRX"

        Result.success(
            TronTxRecord(
                txId = txJson.optString("txID", txId),
                networkId = network.id,
                direction = TxDirection.OUTGOING,
                assetSymbol = assetSymbol,
                decimals = 6,
                contractAddress = decoded?.contractAddress,
                fromAddress = decoded?.ownerAddress ?: "",
                toAddress = decoded?.toAddress ?: "",
                amountBaseUnits = decoded?.amountBaseUnits ?: BigInteger.ZERO,
                feeSun = feeSun,
                timestampMillis = decoded?.timestampMillis ?: infoJson?.optLong("blockTimeStamp", 0L) ?: 0L,
                blockNumber = blockNum,
                state = state
            )
        )
    }

    override suspend fun estimateTransferFee(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        isUsdt: Boolean
    ): Result<FeeEstimate> = withContext(Dispatchers.IO) {
        val recipientAccount = executePostWithFailover(
            network,
            "/wallet/getaccount",
            JSONObject().put("address", toAddress).put("visible", true)
        ).getOrNull()?.second
        val needsActivation = recipientAccount == null || recipientAccount.optString("address", "").isEmpty()

        val senderResources = executePostWithFailover(
            network,
            "/wallet/getaccountresource",
            JSONObject().put("address", fromAddress).put("visible", true)
        ).getOrNull()?.second
        val freeBw = ((senderResources?.optLong("freeNetLimit", 0L) ?: 0L) -
            (senderResources?.optLong("freeNetUsed", 0L) ?: 0L)).coerceAtLeast(0L)
        val energyRem = ((senderResources?.optLong("EnergyLimit", 0L) ?: 0L) -
            (senderResources?.optLong("EnergyUsed", 0L) ?: 0L)).coerceAtLeast(0L)

        val estBandwidth = if (isUsdt) 345 else TronNetworkConfig.DEFAULT_TRX_BANDWIDTH_ESTIMATE
        val estEnergy = if (isUsdt) {
            if (needsActivation) 65_000L else 32_000L
        } else 0L

        val bwBurnSun = if (freeBw >= estBandwidth) 0L else estBandwidth * 1_000L
        val energyShortfall = (estEnergy - energyRem).coerceAtLeast(0L)
        // Conservative estimate (420 sun/energy typical TRON governance parameter; node determines exact burn)
        val energyBurnSun = energyShortfall * 420L
        val activationSun = if (!isUsdt && needsActivation) TronNetworkConfig.DEFAULT_NEW_ACCOUNT_ACTIVATION_SUN else 0L

        Result.success(
            FeeEstimate(
                estimatedBandwidthBytes = estBandwidth,
                estimatedEnergy = estEnergy,
                recipientNeedsActivation = needsActivation,
                suggestedFeeLimitSun = if (isUsdt) TronNetworkConfig.DEFAULT_TRC20_FEE_LIMIT_SUN else 0L,
                estimatedTrxFeeSun = bwBurnSun + energyBurnSun + activationSun
            )
        )
    }

    override suspend fun createUnsignedTrxTransfer(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        amountSun: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!TronAddress.isValidBase58Address(fromAddress) || !TronAddress.isValidBase58Address(toAddress)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid TRON address"))
        }
        if (amountSun <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Amount must be positive"))
        }

        val blockRef = getLatestBlockRef(network).getOrElse { return@withContext Result.failure(it) }
        val now = System.currentTimeMillis()
        val expiration = now + 60_000L * 5 // 5 minutes validity
        val rawBytes = TronTransactionCodec.encodeTrxTransferRawData(
            ownerBase58 = fromAddress,
            toBase58 = toAddress,
            amountSun = amountSun,
            refBlockBytes = HexUtils.hexToBytes(blockRef.refBlockBytesHex),
            refBlockHash = HexUtils.hexToBytes(blockRef.refBlockHashHex),
            timestampMillis = now,
            expirationMillis = expiration
        )
        Result.success(HexUtils.bytesToHex(rawBytes))
    }

    override suspend fun createUnsignedTrc20Transfer(
        network: TronNetwork,
        fromAddress: String,
        toAddress: String,
        contractAddress: String,
        amountBaseUnits: BigInteger,
        feeLimitSun: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!TronAddress.isValidBase58Address(fromAddress) ||
            !TronAddress.isValidBase58Address(toAddress) ||
            !TronAddress.isValidBase58Address(contractAddress)
        ) {
            return@withContext Result.failure(IllegalArgumentException("Invalid TRON address or contract"))
        }
        val blockRef = getLatestBlockRef(network).getOrElse { return@withContext Result.failure(it) }
        val callDataHex = TronTransactionCodec.encodeTrc20TransferCallData(toAddress, amountBaseUnits)
        val now = System.currentTimeMillis()
        val expiration = now + 60_000L * 5 // 5 minutes validity
        val rawBytes = TronTransactionCodec.encodeTriggerSmartContractRawData(
            ownerBase58 = fromAddress,
            contractBase58 = contractAddress,
            callDataHex = callDataHex,
            feeLimitSun = feeLimitSun,
            refBlockBytes = HexUtils.hexToBytes(blockRef.refBlockBytesHex),
            refBlockHash = HexUtils.hexToBytes(blockRef.refBlockHashHex),
            timestampMillis = now,
            expirationMillis = expiration
        )
        Result.success(HexUtils.bytesToHex(rawBytes))
    }

    override suspend fun inspectContract(
        network: TronNetwork,
        contractAddress: String
    ): Result<ContractInspection> = withContext(Dispatchers.IO) {
        if (!TronAddress.isValidBase58Address(contractAddress)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid contract address"))
        }
        val payload = JSONObject()
            .put("value", contractAddress)
            .put("visible", true)
        val (_, json) = executePostWithFailover(network, "/wallet/getcontract", payload)
            .getOrElse { return@withContext Result.failure(it) }

        val bytecodeHex = json.optString("bytecode", "")
        val exists = json.has("contract_address") || bytecodeHex.isNotEmpty()
        val hasBytecode = bytecodeHex.isNotEmpty()
        val bytecodeHash = if (hasBytecode && HexUtils.isValidHex(bytecodeHex)) {
            HexUtils.bytesToHex(TronCryptoUtils.sha256(HexUtils.hexToBytes(bytecodeHex)))
        } else null

        Result.success(
            ContractInspection(
                address = contractAddress,
                existsOnChain = exists,
                hasBytecode = hasBytecode,
                bytecodeHashSha256 = bytecodeHash,
                name = json.optString("name", "").ifEmpty { null }
            )
        )
    }

    override suspend fun broadcastSignedTransaction(
        network: TronNetwork,
        txId: String,
        rawDataHex: String,
        signatureHex: String
    ): Result<BroadcastOutcome> = withContext(Dispatchers.IO) {
        ProductionSafety.checkBroadcastAllowed(network.isMainnet)
            .onFailure { return@withContext Result.failure(it) }

        val payload = JSONObject()
            .put("txID", txId)
            .put("raw_data_hex", rawDataHex)
            .put("signature", JSONArray().put(signatureHex))
            .put("visible", true)

        val (_, resp) = executePostWithFailover(network, "/wallet/broadcasthex", payload)
            .getOrElse {
                // Fallback to /wallet/broadcasttransaction
                executePostWithFailover(network, "/wallet/broadcasttransaction", payload)
                    .getOrElse { inner -> return@withContext Result.failure(inner) }
            }

        val accepted = resp.optBoolean("result", false)
        val code = resp.optString("code", "").ifEmpty { null }
        val message = resp.optString("message", "").ifEmpty { null }
        val returnedTxId = resp.optString("txid", txId).ifEmpty { txId }
        Result.success(
            BroadcastOutcome(
                txId = returnedTxId,
                accepted = accepted,
                code = code,
                message = message
            )
        )
    }

    private fun parseTrxHistoryItem(
        network: TronNetwork,
        walletAddress: String,
        obj: JSONObject?
    ): TronTxRecord? {
        obj ?: return null
        val txId = obj.optString("txID", "").ifEmpty { return null }
        val rawContract = obj.optJSONObject("raw_data")?.optJSONArray("contract")?.optJSONObject(0)
        val type = rawContract?.optString("type", "") ?: ""
        if (type != "TransferContract") return null
        val value = rawContract?.optJSONObject("parameter")?.optJSONObject("value") ?: return null
        val fromHex = value.optString("owner_address", "")
        val toHex = value.optString("to_address", "")
        val fromAddr = runCatching {
            if (fromHex.startsWith("T")) fromHex else TronAddress.fromHexAddress(fromHex)
        }.getOrDefault(fromHex)
        val toAddr = runCatching {
            if (toHex.startsWith("T")) toHex else TronAddress.fromHexAddress(toHex)
        }.getOrDefault(toHex)
        val amount = BigInteger.valueOf(value.optLong("amount", 0L).coerceAtLeast(0L))
        val fee = BigInteger.valueOf(obj.optLong("net_fee", 0L) + obj.optLong("energy_fee", 0L))
        val timestamp = obj.optLong("block_timestamp", 0L)
        val blockNumber = obj.optLong("blockNumber", 0L).takeIf { it > 0L }
        val ret = obj.optJSONArray("ret")?.optJSONObject(0)?.optString("contractRet", "") ?: ""
        val state = when {
            ret == "SUCCESS" -> TxConfirmationState.CONFIRMED
            ret.isNotEmpty() -> TxConfirmationState.FAILED
            else -> TxConfirmationState.PENDING
        }
        val direction = when {
            fromAddr == walletAddress && toAddr == walletAddress -> TxDirection.SELF
            toAddr == walletAddress -> TxDirection.INCOMING
            else -> TxDirection.OUTGOING
        }
        return TronTxRecord(
            txId = txId,
            networkId = network.id,
            direction = direction,
            assetSymbol = "TRX",
            decimals = 6,
            contractAddress = null,
            fromAddress = fromAddr,
            toAddress = toAddr,
            amountBaseUnits = amount,
            feeSun = fee,
            timestampMillis = timestamp,
            blockNumber = blockNumber,
            state = state
        )
    }

    private fun parseTrc20HistoryItem(
        network: TronNetwork,
        walletAddress: String,
        obj: JSONObject?
    ): TronTxRecord? {
        obj ?: return null
        val txId = obj.optString("transaction_id", "").ifEmpty { return null }
        val fromAddr = obj.optString("from", "")
        val toAddr = obj.optString("to", "")
        val tokenInfo = obj.optJSONObject("token_info")
        val contractAddr = tokenInfo?.optString("address", "") ?: ""
        if (!TronNetworkConfig.isVerifiedUsdtContract(network, contractAddr)) return null
        val decimals = tokenInfo?.optInt("decimals", 6) ?: 6
        val valueStr = obj.optString("value", "0")
        val amount = runCatching { BigInteger(valueStr) }.getOrDefault(BigInteger.ZERO)
        val timestamp = obj.optLong("block_timestamp", 0L)
        val direction = when {
            fromAddr == walletAddress && toAddr == walletAddress -> TxDirection.SELF
            toAddr == walletAddress -> TxDirection.INCOMING
            else -> TxDirection.OUTGOING
        }
        return TronTxRecord(
            txId = txId,
            networkId = network.id,
            direction = direction,
            assetSymbol = "USDT",
            decimals = decimals,
            contractAddress = contractAddr,
            fromAddress = fromAddr,
            toAddress = toAddr,
            amountBaseUnits = amount,
            feeSun = BigInteger.ZERO,
            timestampMillis = timestamp,
            blockNumber = null,
            state = TxConfirmationState.CONFIRMED
        )
    }

    private suspend fun executePostWithFailover(
        network: TronNetwork,
        path: String,
        body: JSONObject
    ): Result<Pair<String, JSONObject>> {
        val apiKey = TronNetworkConfig.getApiKey(network)
        var lastError: Throwable = IOException("No reachable TRON endpoint")

        for (endpoint in network.allEndpoints) {
            if (!endpoint.startsWith("https://")) continue
            val url = endpoint.trimEnd('/') + path
            for (attempt in 0 until MAX_RETRIES_PER_ENDPOINT) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .post(body.toString().toRequestBody(JSON_MEDIA))
                        .header("Accept", "application/json")
                    if (apiKey != null && endpoint.contains("trongrid.io")) {
                        reqBuilder.header("TRON-PRO-API-KEY", apiKey)
                    }
                    okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.code == 429) {
                            lastError = IOException("Rate limited (HTTP 429) by $endpoint")
                            delay(BASE_RETRY_DELAY_MS * (1L shl (attempt + 1)))
                            return@use
                        }
                        if (!resp.isSuccessful) {
                            lastError = IOException("HTTP ${resp.code} from $endpoint")
                            return@use
                        }
                        return Result.success(Pair(endpoint, JSONObject(raw.ifBlank { "{}" })))
                    }
                } catch (e: Exception) {
                    lastError = e
                    SecureLogger.w("TronRPC", "Request failed on $endpoint ($path), attempt ${attempt + 1}")
                    if (attempt + 1 < MAX_RETRIES_PER_ENDPOINT) {
                        delay(BASE_RETRY_DELAY_MS * (1L shl attempt))
                    }
                }
            }
        }
        return Result.failure(lastError)
    }

    private suspend fun executeGetWithFailover(
        network: TronNetwork,
        pathAndQuery: String
    ): Result<Pair<String, JSONObject>> {
        val apiKey = TronNetworkConfig.getApiKey(network)
        var lastError: Throwable = IOException("No reachable TRON endpoint")

        for (endpoint in network.allEndpoints) {
            if (!endpoint.startsWith("https://")) continue
            val url = endpoint.trimEnd('/') + pathAndQuery
            for (attempt in 0 until MAX_RETRIES_PER_ENDPOINT) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .get()
                        .header("Accept", "application/json")
                    if (apiKey != null && endpoint.contains("trongrid.io")) {
                        reqBuilder.header("TRON-PRO-API-KEY", apiKey)
                    }
                    okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.code == 429) {
                            lastError = IOException("Rate limited (HTTP 429) by $endpoint")
                            delay(BASE_RETRY_DELAY_MS * (1L shl (attempt + 1)))
                            return@use
                        }
                        if (!resp.isSuccessful) {
                            lastError = IOException("HTTP ${resp.code} from $endpoint")
                            return@use
                        }
                        return Result.success(Pair(endpoint, JSONObject(raw.ifBlank { "{}" })))
                    }
                } catch (e: Exception) {
                    lastError = e
                    if (attempt + 1 < MAX_RETRIES_PER_ENDPOINT) {
                        delay(BASE_RETRY_DELAY_MS * (1L shl attempt))
                    }
                }
            }
        }
        return Result.failure(lastError)
    }
}
