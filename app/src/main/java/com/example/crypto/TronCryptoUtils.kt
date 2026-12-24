package com.example.crypto

import org.bouncycastle.crypto.digests.KeccakDigest
import java.security.MessageDigest
import java.util.Arrays

object TronCryptoUtils {

    /**
     * TRON uses Keccak-256 for address generation, NOT SHA3-256.
     */
    fun keccak256(input: ByteArray): ByteArray {
        val digest = KeccakDigest(256)
        digest.update(input, 0, input.size)
        val output = ByteArray(32)
        digest.doFinal(output, 0)
        return output
    }

    fun sha256(input: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(input)
    }

    /**
     * Base58 encoding with checksum (Base58Check).
     * Used for formatting TRON addresses.
     */
    fun base58CheckEncode(input: ByteArray): String {
        val hash1 = sha256(input)
        val hash2 = sha256(hash1)
        val checksum = Arrays.copyOfRange(hash2, 0, 4)
        
        val payload = ByteArray(input.size + 4)
        System.arraycopy(input, 0, payload, 0, input.size)
        System.arraycopy(checksum, 0, payload, input.size, 4)
        
        return encodeBase58(payload)
    }

    // Standard Base58 alphabet
    private val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz".toCharArray()
    private val INDEXES = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) {
            this[ALPHABET[i].code] = i
        }
    }

    private fun encodeBase58(input: ByteArray): String {
        if (input.isEmpty()) return ""
        var zeros = 0
        while (zeros < input.size && input[zeros].toInt() == 0) {
            ++zeros
        }
        val temp = input.copyOf()
        var j = temp.size * 2
        var startAt = zeros
        val mod = ByteArray(j)
        while (startAt < temp.size) {
            val modAndNewStart = divMod58(temp, startAt)
            val remainder = modAndNewStart.first
            startAt = modAndNewStart.second
            mod[--j] = ALPHABET[remainder.toInt()].code.toByte()
        }
        while (j < mod.size && mod[j].toInt() == ALPHABET[0].code) {
            ++j
        }
        while (--zeros >= 0) {
            mod[--j] = ALPHABET[0].code.toByte()
        }
        val output = ByteArray(mod.size - j)
        System.arraycopy(mod, j, output, 0, output.size)
        return String(output)
    }

    private fun divMod58(number: ByteArray, startAt: Int): Pair<Byte, Int> {
        var remainder = 0
        var newStartAt = startAt
        var started = false
        for (i in startAt until number.size) {
            val digit = number[i].toInt() and 0xFF
            val temp = remainder * 256 + digit
            val quotient = temp / 58
            number[i] = quotient.toByte()
            remainder = temp % 58
            if (number[i].toInt() == 0 && !started) {
                newStartAt = i + 1
            } else {
                started = true
            }
        }
        return Pair(remainder.toByte(), newStartAt)
    }
}
