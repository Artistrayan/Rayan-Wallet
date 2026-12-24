package com.example.crypto

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * Best-effort memory clearing utilities for sensitive byte/char/int arrays.
 *
 * JVM/ART Limitation: The garbage collector may relocate or retain copies of
 * arrays in heap memory, and pure Kotlin cannot mlock pages without native JNI.
 * Always use ByteArray/CharArray for secrets and invoke clear() inside finally blocks.
 */
object SecureMemory {

    fun clear(data: ByteArray?) {
        if (data == null) return
        data.fill(0)
    }

    fun clear(data: CharArray?) {
        if (data == null) return
        data.fill('\u0000')
    }

    fun clear(data: IntArray?) {
        if (data == null) return
        data.fill(0)
    }

    inline fun <R> useBytes(data: ByteArray, block: (ByteArray) -> R): R {
        try {
            return block(data)
        } finally {
            clear(data)
        }
    }

    inline fun <R> useChars(data: CharArray, block: (CharArray) -> R): R {
        try {
            return block(data)
        } finally {
            clear(data)
        }
    }
}

/**
 * Strict hexadecimal encoding/decoding helpers.
 */
object HexUtils {
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun bytesToHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().removePrefix("0x").removePrefix("0X")
        require(clean.isNotEmpty() && clean.length % 2 == 0) { "Hex string must have even non-zero length" }
        val result = ByteArray(clean.length / 2)
        for (i in result.indices) {
            val hi = hexDigit(clean[i * 2])
            val lo = hexDigit(clean[i * 2 + 1])
            result[i] = ((hi shl 4) or lo).toByte()
        }
        return result
    }

    fun isValidHex(hex: String): Boolean {
        val clean = hex.trim().removePrefix("0x").removePrefix("0X")
        if (clean.isEmpty() || clean.length % 2 != 0) return false
        return clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> 10 + (c - 'a')
        in 'A'..'F' -> 10 + (c - 'A')
        else -> throw IllegalArgumentException("Invalid hex character")
    }
}

/**
 * Exact integer base-unit arithmetic for TRON (TRX in Sun) and TRC20 tokens (e.g. USDT).
 * Never uses Float or Double for financial amounts.
 */
object AmountMath {
    const val TRX_DECIMALS = 6
    const val USDT_DECIMALS = 6
    val SUN_PER_TRX: BigInteger = BigInteger.TEN.pow(TRX_DECIMALS)
    val MAX_UINT256: BigInteger = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
    val MAX_LONG_AMOUNT: BigInteger = BigInteger.valueOf(Long.MAX_VALUE)

    private val DECIMAL_REGEX = Regex("^\\d+(\\.\\d+)?$")

    /**
     * Parses a human decimal string (e.g. "12.345678") into exact base units.
     * Rejects negative values, zero (when allowZero=false), excess decimals, scientific notation,
     * whitespace-only strings, and values exceeding [maxBaseUnits].
     */
    fun parseToBaseUnits(
        input: String,
        decimals: Int,
        allowZero: Boolean = false,
        maxBaseUnits: BigInteger = MAX_UINT256
    ): Result<BigInteger> {
        require(decimals in 0..36) { "Unsupported decimals: $decimals" }
        val normalized = input.trim().replace(',', '.')
        if (normalized.isEmpty()) return Result.failure(IllegalArgumentException("Amount is required"))
        if (!DECIMAL_REGEX.matches(normalized)) {
            return Result.failure(IllegalArgumentException("Invalid amount format"))
        }

        val dotIndex = normalized.indexOf('.')
        if (dotIndex != -1) {
            val fracLen = normalized.length - dotIndex - 1
            if (fracLen > decimals) {
                return Result.failure(IllegalArgumentException("Maximum $decimals decimal places allowed"))
            }
        }

        return try {
            val bd = BigDecimal(normalized)
            val scaled = bd.movePointRight(decimals).setScale(0, RoundingMode.UNNECESSARY).toBigIntegerExact()
            if (scaled < BigInteger.ZERO) {
                Result.failure(IllegalArgumentException("Amount cannot be negative"))
            } else if (!allowZero && scaled == BigInteger.ZERO) {
                Result.failure(IllegalArgumentException("Amount must be greater than zero"))
            } else if (scaled > maxBaseUnits) {
                Result.failure(IllegalArgumentException("Amount exceeds maximum allowed bound"))
            } else {
                Result.success(scaled)
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Amount conversion failed"))
        }
    }

    /**
     * Formats exact base units into a human-readable decimal string without floating-point rounding.
     */
    fun formatFromBaseUnits(
        baseUnits: BigInteger,
        decimals: Int,
        maxDisplayDecimals: Int = decimals,
        trimTrailingZeros: Boolean = true
    ): String {
        require(decimals in 0..36) { "Unsupported decimals: $decimals" }
        val negative = baseUnits < BigInteger.ZERO
        val absVal = baseUnits.abs()
        val bd = BigDecimal(absVal).movePointLeft(decimals)
        val scaled = if (maxDisplayDecimals < decimals) {
            bd.setScale(maxDisplayDecimals, RoundingMode.DOWN)
        } else {
            bd.setScale(decimals, RoundingMode.UNNECESSARY)
        }
        val text = if (trimTrailingZeros) {
            scaled.stripTrailingZeros().toPlainString()
        } else {
            scaled.toPlainString()
        }
        return if (negative) "-$text" else text
    }

    /**
     * Safely parses a uint256 hex ABI word returned by a TRC20 contract.
     */
    fun parseUint256Hex(hex: String): Result<BigInteger> {
        val clean = hex.trim().removePrefix("0x").removePrefix("0X")
        if (clean.isEmpty() || clean.length > 64 || !clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return Result.failure(IllegalArgumentException("Invalid uint256 hex"))
        }
        val value = BigInteger(clean, 16)
        if (value < BigInteger.ZERO || value > MAX_UINT256) {
            return Result.failure(IllegalArgumentException("uint256 out of range"))
        }
        return Result.success(value)
    }

    /**
     * Encodes a non-negative uint256 into a 64-character lowercase hex ABI word.
     */
    fun encodeUint256Hex(value: BigInteger): String {
        require(value >= BigInteger.ZERO && value <= MAX_UINT256) { "Value out of uint256 range" }
        val raw = value.toString(16)
        return raw.padStart(64, '0')
    }

    /**
     * True if an approval amount represents an effectively unlimited ERC20/TRC20 allowance.
     */
    fun isUnlimitedApproval(amount: BigInteger): Boolean {
        val threshold = BigInteger.ONE.shiftLeft(255)
        return amount >= threshold
    }
}
