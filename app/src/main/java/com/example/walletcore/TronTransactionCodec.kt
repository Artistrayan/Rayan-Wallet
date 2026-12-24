package com.example.walletcore

import com.example.crypto.AmountMath
import com.example.crypto.HexUtils
import com.example.crypto.TronAddress
import com.example.crypto.TronCryptoUtils
import java.io.ByteArrayOutputStream
import java.math.BigInteger

enum class TronContractKind(val protoTypeId: Int) {
    TRANSFER_CONTRACT(1),
    TRIGGER_SMART_CONTRACT(31),
    UNSUPPORTED(-1);

    companion object {
        fun fromProtoId(id: Int): TronContractKind =
            entries.firstOrNull { it.protoTypeId == id } ?: UNSUPPORTED
    }
}

enum class Trc20Action {
    TRANSFER,
    APPROVE,
    UNKNOWN
}

data class DecodedTronTransaction(
    val txIdHex: String,
    val contractKind: TronContractKind,
    val ownerAddress: String,
    val toAddress: String,
    val contractAddress: String?,
    val callValueSun: BigInteger,
    val amountBaseUnits: BigInteger,
    val trc20Action: Trc20Action?,
    val feeLimitSun: BigInteger,
    val expirationMillis: Long,
    val timestampMillis: Long,
    val refBlockBytesHex: String,
    val refBlockHashHex: String,
    val rawDataHex: String,
    val callDataHex: String?,
    val memoUtf8: String?
) {
    val isUnlimitedApproval: Boolean
        get() = trc20Action == Trc20Action.APPROVE && AmountMath.isUnlimitedApproval(amountBaseUnits)
}

/**
 * Pure Kotlin TRON Protocol Buffers raw_data encoder & independent decoder.
 * Used by BOTH Hot Wallet (verification before signing) and Cold Wallet (WYSIWYS offline verification).
 * ZERO network imports allowed.
 */
object TronTransactionCodec {
    const val SELECTOR_TRANSFER = "a9059cbb"
    const val SELECTOR_APPROVE = "095ea7b3"
    const val SELECTOR_BALANCE_OF = "70a08231"
    const val SELECTOR_DECIMALS = "313ce567"
    const val SELECTOR_SYMBOL = "95d89b41"

    private const val TYPE_URL_TRANSFER = "type.googleapis.com/protocol.TransferContract"
    private const val TYPE_URL_TRIGGER = "type.googleapis.com/protocol.TriggerSmartContract"

    fun computeTxId(rawDataBytes: ByteArray): String {
        return HexUtils.bytesToHex(TronCryptoUtils.sha256(rawDataBytes))
    }

    fun encodeBalanceOfCallData(base58Address: String): String {
        return SELECTOR_BALANCE_OF + TronAddress.toAbiAddressWord(base58Address)
    }

    fun encodeTrc20TransferCallData(toBase58: String, amountBaseUnits: BigInteger): String {
        require(amountBaseUnits > BigInteger.ZERO && amountBaseUnits <= AmountMath.MAX_UINT256) {
            "TRC20 transfer amount out of range"
        }
        return SELECTOR_TRANSFER +
            TronAddress.toAbiAddressWord(toBase58) +
            AmountMath.encodeUint256Hex(amountBaseUnits)
    }

    fun encodeTrc20ApproveCallData(spenderBase58: String, amountBaseUnits: BigInteger): String {
        require(amountBaseUnits >= BigInteger.ZERO && amountBaseUnits <= AmountMath.MAX_UINT256) {
            "TRC20 approve amount out of range"
        }
        return SELECTOR_APPROVE +
            TronAddress.toAbiAddressWord(spenderBase58) +
            AmountMath.encodeUint256Hex(amountBaseUnits)
    }

    /**
     * Encodes a valid TRON TransferContract (TRX) raw_data protobuf payload.
     */
    fun encodeTrxTransferRawData(
        ownerBase58: String,
        toBase58: String,
        amountSun: Long,
        refBlockBytes: ByteArray,
        refBlockHash: ByteArray,
        timestampMillis: Long,
        expirationMillis: Long,
        memo: String? = null
    ): ByteArray {
        require(amountSun > 0L) { "TRX amount must be positive" }
        require(refBlockBytes.size == 2) { "refBlockBytes must be 2 bytes" }
        require(refBlockHash.size == 8) { "refBlockHash must be 8 bytes" }

        val ownerRaw = TronAddress.toRawBytes(ownerBase58)
        val toRaw = TronAddress.toRawBytes(toBase58)

        val paramOut = ByteArrayOutputStream()
        writeBytesField(paramOut, 1, ownerRaw)
        writeBytesField(paramOut, 2, toRaw)
        writeVarintField(paramOut, 3, amountSun)
        val paramBytes = paramOut.toByteArray()

        val anyOut = ByteArrayOutputStream()
        writeStringField(anyOut, 1, TYPE_URL_TRANSFER)
        writeBytesField(anyOut, 2, paramBytes)

        val contractOut = ByteArrayOutputStream()
        writeVarintField(contractOut, 1, TronContractKind.TRANSFER_CONTRACT.protoTypeId.toLong())
        writeBytesField(contractOut, 2, anyOut.toByteArray())

        val rawOut = ByteArrayOutputStream()
        writeBytesField(rawOut, 1, refBlockBytes)
        writeBytesField(rawOut, 4, refBlockHash)
        writeVarintField(rawOut, 8, expirationMillis)
        if (!memo.isNullOrEmpty()) {
            writeBytesField(rawOut, 10, memo.toByteArray(Charsets.UTF_8))
        }
        writeBytesField(rawOut, 11, contractOut.toByteArray())
        writeVarintField(rawOut, 14, timestampMillis)
        return rawOut.toByteArray()
    }

    /**
     * Encodes a valid TRON TriggerSmartContract (TRC20) raw_data protobuf payload.
     */
    fun encodeTriggerSmartContractRawData(
        ownerBase58: String,
        contractBase58: String,
        callDataHex: String,
        feeLimitSun: Long,
        refBlockBytes: ByteArray,
        refBlockHash: ByteArray,
        timestampMillis: Long,
        expirationMillis: Long,
        callValueSun: Long = 0L
    ): ByteArray {
        require(feeLimitSun > 0L) { "fee_limit must be positive" }
        require(refBlockBytes.size == 2) { "refBlockBytes must be 2 bytes" }
        require(refBlockHash.size == 8) { "refBlockHash must be 8 bytes" }

        val ownerRaw = TronAddress.toRawBytes(ownerBase58)
        val contractRaw = TronAddress.toRawBytes(contractBase58)
        val callData = HexUtils.hexToBytes(callDataHex)

        val paramOut = ByteArrayOutputStream()
        writeBytesField(paramOut, 1, ownerRaw)
        writeBytesField(paramOut, 2, contractRaw)
        if (callValueSun > 0L) {
            writeVarintField(paramOut, 3, callValueSun)
        }
        writeBytesField(paramOut, 4, callData)
        val paramBytes = paramOut.toByteArray()

        val anyOut = ByteArrayOutputStream()
        writeStringField(anyOut, 1, TYPE_URL_TRIGGER)
        writeBytesField(anyOut, 2, paramBytes)

        val contractOut = ByteArrayOutputStream()
        writeVarintField(contractOut, 1, TronContractKind.TRIGGER_SMART_CONTRACT.protoTypeId.toLong())
        writeBytesField(contractOut, 2, anyOut.toByteArray())

        val rawOut = ByteArrayOutputStream()
        writeBytesField(rawOut, 1, refBlockBytes)
        writeBytesField(rawOut, 4, refBlockHash)
        writeVarintField(rawOut, 8, expirationMillis)
        writeBytesField(rawOut, 11, contractOut.toByteArray())
        writeVarintField(rawOut, 14, timestampMillis)
        writeVarintField(rawOut, 18, feeLimitSun)
        return rawOut.toByteArray()
    }

    /**
     * Independently decodes raw TRON protobuf bytes so Cold Wallet & TransactionConfirmationScreen
     * can display verified on-wire fields instead of trusting external display strings.
     */
    fun decodeRawData(rawDataHex: String): Result<DecodedTronTransaction> {
        return try {
            val rawBytes = HexUtils.hexToBytes(rawDataHex)
            var refBlockBytes = ByteArray(0)
            var refBlockHash = ByteArray(0)
            var expiration = 0L
            var timestamp = 0L
            var feeLimit = 0L
            var memo: String? = null
            val contractEntries = mutableListOf<ByteArray>()

            val reader = ProtoReader(rawBytes)
            while (!reader.isAtEnd()) {
                val (fieldNumber, wireType) = reader.readTag()
                when (fieldNumber) {
                    1 -> refBlockBytes = reader.readBytes()
                    4 -> refBlockHash = reader.readBytes()
                    8 -> expiration = reader.readVarint()
                    10 -> memo = String(reader.readBytes(), Charsets.UTF_8)
                    11 -> contractEntries.add(reader.readBytes())
                    14 -> timestamp = reader.readVarint()
                    18 -> feeLimit = reader.readVarint()
                    else -> reader.skipField(wireType)
                }
            }

            require(contractEntries.size == 1) {
                "Expected exactly 1 contract entry, found ${contractEntries.size}"
            }

            var contractTypeId = -1
            var anyBytes = ByteArray(0)
            val contractReader = ProtoReader(contractEntries[0])
            while (!contractReader.isAtEnd()) {
                val (fieldNumber, wireType) = contractReader.readTag()
                when (fieldNumber) {
                    1 -> contractTypeId = contractReader.readVarint().toInt()
                    2 -> anyBytes = contractReader.readBytes()
                    else -> contractReader.skipField(wireType)
                }
            }

            val contractKind = TronContractKind.fromProtoId(contractTypeId)
            require(contractKind != TronContractKind.UNSUPPORTED) {
                "Unsupported TRON contract type: $contractTypeId"
            }

            var paramBytes = ByteArray(0)
            val anyReader = ProtoReader(anyBytes)
            while (!anyReader.isAtEnd()) {
                val (fieldNumber, wireType) = anyReader.readTag()
                when (fieldNumber) {
                    2 -> paramBytes = anyReader.readBytes()
                    else -> anyReader.skipField(wireType)
                }
            }

            val txIdHex = computeTxId(rawBytes)

            when (contractKind) {
                TronContractKind.TRANSFER_CONTRACT -> {
                    var ownerRaw = ByteArray(0)
                    var toRaw = ByteArray(0)
                    var amount = 0L
                    val pr = ProtoReader(paramBytes)
                    while (!pr.isAtEnd()) {
                        val (fieldNumber, wireType) = pr.readTag()
                        when (fieldNumber) {
                            1 -> ownerRaw = pr.readBytes()
                            2 -> toRaw = pr.readBytes()
                            3 -> amount = pr.readVarint()
                            else -> pr.skipField(wireType)
                        }
                    }
                    require(amount > 0L) { "Transfer amount must be positive" }
                    val ownerAddr = TronAddress.fromRawBytes(ownerRaw)
                    val toAddr = TronAddress.fromRawBytes(toRaw)
                    Result.success(
                        DecodedTronTransaction(
                            txIdHex = txIdHex,
                            contractKind = contractKind,
                            ownerAddress = ownerAddr,
                            toAddress = toAddr,
                            contractAddress = null,
                            callValueSun = BigInteger.valueOf(amount),
                            amountBaseUnits = BigInteger.valueOf(amount),
                            trc20Action = null,
                            feeLimitSun = BigInteger.valueOf(feeLimit),
                            expirationMillis = expiration,
                            timestampMillis = timestamp,
                            refBlockBytesHex = HexUtils.bytesToHex(refBlockBytes),
                            refBlockHashHex = HexUtils.bytesToHex(refBlockHash),
                            rawDataHex = HexUtils.bytesToHex(rawBytes),
                            callDataHex = null,
                            memoUtf8 = memo
                        )
                    )
                }

                TronContractKind.TRIGGER_SMART_CONTRACT -> {
                    var ownerRaw = ByteArray(0)
                    var contractRaw = ByteArray(0)
                    var callValue = 0L
                    var callData = ByteArray(0)
                    val pr = ProtoReader(paramBytes)
                    while (!pr.isAtEnd()) {
                        val (fieldNumber, wireType) = pr.readTag()
                        when (fieldNumber) {
                            1 -> ownerRaw = pr.readBytes()
                            2 -> contractRaw = pr.readBytes()
                            3 -> callValue = pr.readVarint()
                            4 -> callData = pr.readBytes()
                            else -> pr.skipField(wireType)
                        }
                    }
                    val ownerAddr = TronAddress.fromRawBytes(ownerRaw)
                    val contractAddr = TronAddress.fromRawBytes(contractRaw)
                    val dataHex = if (callData.isNotEmpty()) HexUtils.bytesToHex(callData) else ""

                    var toAddr = contractAddr
                    var amount = BigInteger.ZERO
                    var action = Trc20Action.UNKNOWN

                    if (dataHex.length >= 8 + 64 + 64) {
                        val selector = dataHex.substring(0, 8).lowercase()
                        when (selector) {
                            SELECTOR_TRANSFER -> {
                                action = Trc20Action.TRANSFER
                                toAddr = TronAddress.fromAbiAddressWord(dataHex.substring(8, 72))
                                amount = AmountMath.parseUint256Hex(dataHex.substring(72, 136)).getOrThrow()
                            }
                            SELECTOR_APPROVE -> {
                                action = Trc20Action.APPROVE
                                toAddr = TronAddress.fromAbiAddressWord(dataHex.substring(8, 72))
                                amount = AmountMath.parseUint256Hex(dataHex.substring(72, 136)).getOrThrow()
                            }
                        }
                    }

                    Result.success(
                        DecodedTronTransaction(
                            txIdHex = txIdHex,
                            contractKind = contractKind,
                            ownerAddress = ownerAddr,
                            toAddress = toAddr,
                            contractAddress = contractAddr,
                            callValueSun = BigInteger.valueOf(callValue),
                            amountBaseUnits = amount,
                            trc20Action = action,
                            feeLimitSun = BigInteger.valueOf(feeLimit),
                            expirationMillis = expiration,
                            timestampMillis = timestamp,
                            refBlockBytesHex = HexUtils.bytesToHex(refBlockBytes),
                            refBlockHashHex = HexUtils.bytesToHex(refBlockHash),
                            rawDataHex = HexUtils.bytesToHex(rawBytes),
                            callDataHex = dataHex.ifEmpty { null },
                            memoUtf8 = memo
                        )
                    )
                }

                TronContractKind.UNSUPPORTED -> {
                    Result.failure(IllegalArgumentException("Unsupported contract type"))
                }
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to decode raw TRON transaction: ${e.message}"))
        }
    }

    private fun writeTag(out: ByteArrayOutputStream, fieldNumber: Int, wireType: Int) {
        writeVarint(out, ((fieldNumber shl 3) or wireType).toLong())
    }

    private fun writeVarintField(out: ByteArrayOutputStream, fieldNumber: Int, value: Long) {
        writeTag(out, fieldNumber, 0)
        writeVarint(out, value)
    }

    private fun writeBytesField(out: ByteArrayOutputStream, fieldNumber: Int, data: ByteArray) {
        writeTag(out, fieldNumber, 2)
        writeVarint(out, data.size.toLong())
        out.write(data)
    }

    private fun writeStringField(out: ByteArrayOutputStream, fieldNumber: Int, value: String) {
        writeBytesField(out, fieldNumber, value.toByteArray(Charsets.UTF_8))
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v.toInt() and 0x7F) or 0x80))
            v = v ushr 7
        }
        out.write(v.toInt() and 0x7F)
    }

    private class ProtoReader(private val data: ByteArray) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= data.size

        fun readTag(): Pair<Int, Int> {
            val tag = readVarint().toInt()
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x07
            require(fieldNumber > 0) { "Invalid protobuf field number 0" }
            return Pair(fieldNumber, wireType)
        }

        fun readVarint(): Long {
            var shift = 0
            var result = 0L
            while (shift < 64) {
                require(pos < data.size) { "Truncated protobuf varint" }
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            throw IllegalArgumentException("Malformed protobuf varint")
        }

        fun readBytes(): ByteArray {
            val length = readVarint().toInt()
            require(length >= 0 && pos + length <= data.size) { "Truncated protobuf bytes" }
            val out = data.copyOfRange(pos, pos + length)
            pos += length
            return out
        }

        fun skipField(wireType: Int) {
            when (wireType) {
                0 -> readVarint()
                1 -> {
                    require(pos + 8 <= data.size) { "Truncated 64-bit field" }
                    pos += 8
                }
                2 -> {
                    val len = readVarint().toInt()
                    require(len >= 0 && pos + len <= data.size) { "Truncated length-delimited field" }
                    pos += len
                }
                5 -> {
                    require(pos + 4 <= data.size) { "Truncated 32-bit field" }
                    pos += 4
                }
                else -> throw IllegalArgumentException("Unsupported wire type: $wireType")
            }
        }
    }
}
