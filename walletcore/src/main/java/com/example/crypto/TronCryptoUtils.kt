package com.example.crypto

import org.bouncycastle.crypto.digests.KeccakDigest
import java.security.MessageDigest

object TronCryptoUtils {

    private const val ALPHABET_STR = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val ALPHABET = ALPHABET_STR.toCharArray()
    private val INDEXES = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) {
            this[ALPHABET[i].code] = i
        }
    }

    /**
     * TRON uses original Keccak-256 (NOT NIST SHA3-256).
     */
    fun keccak256(input: ByteArray): ByteArray {
        val digest = KeccakDigest(256)
        digest.update(input, 0, input.size)
        val output = ByteArray(32)
        digest.doFinal(output, 0)
        return output
    }

    fun sha256(input: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(input)
    }

    fun doubleSha256(input: ByteArray): ByteArray {
        return sha256(sha256(input))
    }

    /**
     * Base58Check encoding: payload || first 4 bytes of SHA256(SHA256(payload)).
     */
    fun base58CheckEncode(input: ByteArray): String {
        val checksum = doubleSha256(input).copyOfRange(0, 4)
        val payload = ByteArray(input.size + 4)
        System.arraycopy(input, 0, payload, 0, input.size)
        System.arraycopy(checksum, 0, payload, input.size, 4)
        return encodeBase58(payload)
    }

    /**
     * Base58Check decoding with constant-time 4-byte checksum verification.
     * Throws IllegalArgumentException on invalid characters, length, or checksum mismatch.
     */
    fun base58CheckDecode(input: String): ByteArray {
        val decoded = decodeBase58(input)
        require(decoded.size >= 4) { "Base58Check payload too short" }
        val payload = decoded.copyOfRange(0, decoded.size - 4)
        val checksum = decoded.copyOfRange(decoded.size - 4, decoded.size)
        val expectedChecksum = doubleSha256(payload).copyOfRange(0, 4)
        require(MessageDigest.isEqual(checksum, expectedChecksum)) { "Base58Check checksum mismatch" }
        return payload
    }

    fun encodeBase58(input: ByteArray): String {
        if (input.isEmpty()) return ""
        var zeros = 0
        while (zeros < input.size && input[zeros].toInt() == 0) {
            zeros++
        }
        val temp = input.copyOf()
        val encoded = CharArray(temp.size * 2)
        var outputStart = encoded.size
        var inputStart = zeros
        while (inputStart < temp.size) {
            val remainder = divmod(temp, inputStart, 256, 58)
            encoded[--outputStart] = ALPHABET[remainder]
            if (temp[inputStart].toInt() == 0) {
                inputStart++
            }
        }
        while (outputStart < encoded.size && encoded[outputStart] == ALPHABET[0]) {
            outputStart++
        }
        repeat(zeros) {
            encoded[--outputStart] = ALPHABET[0]
        }
        return String(encoded, outputStart, encoded.size - outputStart)
    }

    fun decodeBase58(input: String): ByteArray {
        if (input.isEmpty()) return ByteArray(0)
        val input58 = ByteArray(input.length)
        for (i in input.indices) {
            val c = input[i]
            val digit = if (c.code < 128) INDEXES[c.code] else -1
            require(digit >= 0) { "Invalid Base58 character" }
            input58[i] = digit.toByte()
        }
        var zeros = 0
        while (zeros < input58.size && input58[zeros].toInt() == 0) {
            zeros++
        }
        val decoded = ByteArray(input.length)
        var outputStart = decoded.size
        var inputStart = zeros
        while (inputStart < input58.size) {
            val remainder = divmod(input58, inputStart, 58, 256)
            decoded[--outputStart] = remainder.toByte()
            if (input58[inputStart].toInt() == 0) {
                inputStart++
            }
        }
        while (outputStart < decoded.size && decoded[outputStart].toInt() == 0) {
            outputStart++
        }
        return decoded.copyOfRange(outputStart - zeros, decoded.size)
    }

    private fun divmod(number: ByteArray, firstDigit: Int, base: Int, divisor: Int): Int {
        var remainder = 0
        for (i in firstDigit until number.size) {
            val digit = number[i].toInt() and 0xFF
            val temp = remainder * base + digit
            number[i] = (temp / divisor).toByte()
            remainder = temp % divisor
        }
        return remainder
    }
}
