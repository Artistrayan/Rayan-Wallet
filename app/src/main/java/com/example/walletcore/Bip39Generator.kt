package com.example.walletcore

import com.example.crypto.SecureMemory
import org.bouncycastle.crypto.digests.SHA512Digest
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.KeyParameter
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer

/**
 * BIP-39 implementation for 12/15/18/21/24-word mnemonic generation,
 * NFKD-normalized validation, and PBKDF2-HMAC-SHA512 root seed derivation.
 *
 * STRICT ISOLATION: No networking, RPC, or UI imports allowed.
 */
object Bip39Generator {
    private val VALID_ENTROPY_BITS = setOf(128, 160, 192, 224, 256)
    private val VALID_WORD_COUNTS = setOf(12, 15, 18, 21, 24)
    private val WORD_INDEX: Map<String, Int> by lazy {
        Bip39Wordlist.ENGLISH.withIndex().associate { (idx, word) -> word to idx }
    }

    fun generateEntropy(bits: Int = 128): ByteArray {
        require(bits in VALID_ENTROPY_BITS) { "Entropy must be 128, 160, 192, 224, or 256 bits" }
        val entropy = ByteArray(bits / 8)
        SecureRandom().nextBytes(entropy)
        return entropy
    }

    /**
     * Converts entropy bytes into a BIP-39 mnemonic CharArray.
     */
    fun entropyToMnemonic(entropy: ByteArray): CharArray {
        val entropyBits = entropy.size * 8
        require(entropyBits in VALID_ENTROPY_BITS) { "Invalid entropy length: $entropyBits bits" }
        val checksumBits = entropyBits / 32
        val totalBits = entropyBits + checksumBits
        val hash = MessageDigest.getInstance("SHA-256").digest(entropy)

        val wordCount = totalBits / 11
        val out = StringBuilder(wordCount * 8)

        fun readBit(bitIndex: Int): Int {
            val src = if (bitIndex < entropyBits) entropy else hash
            val localIndex = if (bitIndex < entropyBits) bitIndex else bitIndex - entropyBits
            val byteVal = src[localIndex / 8].toInt() and 0xFF
            return (byteVal ushr (7 - (localIndex % 8))) and 1
        }

        for (w in 0 until wordCount) {
            var idx = 0
            for (b in 0 until 11) {
                idx = (idx shl 1) or readBit(w * 11 + b)
            }
            if (w > 0) out.append(' ')
            out.append(Bip39Wordlist.ENGLISH[idx])
        }

        val chars = CharArray(out.length)
        out.getChars(0, out.length, chars, 0)
        for (i in 0 until out.length) out.setCharAt(i, '\u0000')
        SecureMemory.clear(hash)
        return chars
    }

    /**
     * Validates mnemonic word membership, length (12/15/18/21/24), and SHA-256 checksum.
     */
    fun validateMnemonic(mnemonic: CharArray): Boolean {
        val normalized = normalizeNfkd(mnemonic)
        val trimmed = String(normalized).trim()
        SecureMemory.clear(normalized)
        if (trimmed.isEmpty()) return false

        val words = trimmed.split(Regex("\\s+"))
        if (words.size !in VALID_WORD_COUNTS) return false

        val totalBits = words.size * 11
        val checksumBits = totalBits / 33
        val entropyBits = totalBits - checksumBits
        val entropy = ByteArray(entropyBits / 8)
        val providedChecksum = BooleanArray(checksumBits)

        var bitPos = 0
        for (word in words) {
            val index = WORD_INDEX[word] ?: return false
            for (b in 10 downTo 0) {
                val bit = (index ushr b) and 1
                if (bitPos < entropyBits) {
                    if (bit == 1) {
                        entropy[bitPos / 8] = (entropy[bitPos / 8].toInt() or (1 shl (7 - (bitPos % 8)))).toByte()
                    }
                } else {
                    providedChecksum[bitPos - entropyBits] = bit == 1
                }
                bitPos++
            }
        }

        val hash = MessageDigest.getInstance("SHA-256").digest(entropy)
        SecureMemory.clear(entropy)

        var diff = 0
        for (i in 0 until checksumBits) {
            val byteVal = hash[i / 8].toInt() and 0xFF
            val expectedBit = ((byteVal ushr (7 - (i % 8))) and 1) == 1
            if (expectedBit != providedChecksum[i]) diff = 1
        }
        SecureMemory.clear(hash)
        return diff == 0
    }

    /**
     * Derives the 512-bit (64-byte) BIP-39 seed via PBKDF2-HMAC-SHA512 (2048 iterations)
     * with NFKD normalization per the BIP-39 specification.
     */
    fun mnemonicToSeed(mnemonic: CharArray, passphrase: CharArray = CharArray(0)): ByteArray {
        val normMnemonic = normalizeNfkdTrimCollapse(mnemonic)
        val normPass = normalizeNfkd(passphrase)
        val mnemonicBytes = charsToUtf8Bytes(normMnemonic)
        val prefix = "mnemonic".toCharArray()
        val saltChars = CharArray(prefix.size + normPass.size)
        System.arraycopy(prefix, 0, saltChars, 0, prefix.size)
        System.arraycopy(normPass, 0, saltChars, prefix.size, normPass.size)
        val saltBytes = charsToUtf8Bytes(saltChars)

        return try {
            val generator = PKCS5S2ParametersGenerator(SHA512Digest())
            generator.init(mnemonicBytes, saltBytes, 2048)
            val key = generator.generateDerivedParameters(512) as KeyParameter
            key.key.copyOf()
        } finally {
            SecureMemory.clear(normMnemonic)
            SecureMemory.clear(normPass)
            SecureMemory.clear(mnemonicBytes)
            SecureMemory.clear(saltChars)
            SecureMemory.clear(saltBytes)
        }
    }

    fun isValidWord(word: String): Boolean = WORD_INDEX.containsKey(word.trim().lowercase())

    fun suggestWords(prefix: String, limit: Int = 5): List<String> {
        val clean = prefix.trim().lowercase()
        if (clean.isEmpty()) return emptyList()
        return Bip39Wordlist.ENGLISH.filter { it.startsWith(clean) }.take(limit)
    }

    private fun normalizeNfkd(chars: CharArray): CharArray {
        if (chars.isEmpty()) return CharArray(0)
        val norm = Normalizer.normalize(CharBuffer.wrap(chars), Normalizer.Form.NFKD)
        return norm.toCharArray()
    }

    private fun normalizeNfkdTrimCollapse(chars: CharArray): CharArray {
        if (chars.isEmpty()) return CharArray(0)
        val norm = Normalizer.normalize(CharBuffer.wrap(chars), Normalizer.Form.NFKD)
        val collapsed = norm.trim().split(Regex("\\s+")).joinToString(" ")
        return collapsed.toCharArray()
    }

    private fun charsToUtf8Bytes(chars: CharArray): ByteArray {
        val byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val bytes = ByteArray(byteBuffer.remaining())
        byteBuffer.get(bytes)
        if (byteBuffer.hasArray()) {
            SecureMemory.clear(byteBuffer.array())
        }
        return bytes
    }
}
