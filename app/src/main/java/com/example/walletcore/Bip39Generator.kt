package com.example.walletcore

import com.example.crypto.SecureMemory
import java.security.SecureRandom
import org.bouncycastle.crypto.digests.SHA512Digest
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.KeyParameter
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * BIP-39 implementation for generating mnemonics and deriving the root seed.
 * STRICT ISOLATION: No networking, RPC, or Mainnet usage here.
 */
object Bip39Generator {
    
    fun generateEntropy(bits: Int = 128): ByteArray {
        require(bits in listOf(128, 160, 192, 224, 256)) { "Entropy must be 128-256 bits and a multiple of 32" }
        val random = SecureRandom()
        val entropy = ByteArray(bits / 8)
        random.nextBytes(entropy)
        return entropy
    }

    /**
     * Converts entropy into a BIP-39 mnemonic phrase.
     */
    fun entropyToMnemonic(entropy: ByteArray): CharArray {
        val hash = MessageDigest.getInstance("SHA-256").digest(entropy)
        val entropyBits = entropy.size * 8
        val checksumLengthBits = entropyBits / 32
        
        // Build binary string
        val binString = StringBuilder(entropyBits + checksumLengthBits)
        for (b in entropy) {
            binString.append(String.format("%8s", Integer.toBinaryString(b.toInt() and 0xFF)).replace(' ', '0'))
        }
        
        val hashBinString = StringBuilder()
        for (b in hash) {
            hashBinString.append(String.format("%8s", Integer.toBinaryString(b.toInt() and 0xFF)).replace(' ', '0'))
        }
        binString.append(hashBinString.substring(0, checksumLengthBits))
        
        val words = mutableListOf<String>()
        val bits = binString.toString()
        for (i in 0 until bits.length step 11) {
            val chunk = bits.substring(i, i + 11)
            val index = Integer.parseInt(chunk, 2)
            words.add(Bip39Wordlist.ENGLISH[index])
        }
        
        val resultString = words.joinToString(" ")
        val charArray = resultString.toCharArray()
        
        // Clear variables
        binString.clear()
        hashBinString.clear()
        
        return charArray
    }

    /**
     * Validates a given mnemonic phrase.
     */
    fun validateMnemonic(mnemonic: CharArray): Boolean {
        val mnemonicStr = String(mnemonic).trim()
        val words = mnemonicStr.split("\\s+".toRegex())
        if (words.size !in listOf(12, 15, 18, 21, 24)) return false
        
        val binString = java.lang.StringBuilder()
        for (word in words) {
            val index = Bip39Wordlist.ENGLISH.indexOf(word)
            if (index == -1) return false
            binString.append(String.format("%11s", Integer.toBinaryString(index)).replace(' ', '0'))
        }
        
        val bits = binString.toString()
        val checksumLengthBits = bits.length / 33
        val entropyBits = bits.length - checksumLengthBits
        
        val entropyBin = bits.substring(0, entropyBits)
        val checksumBin = bits.substring(entropyBits)
        
        val entropy = ByteArray(entropyBits / 8)
        for (i in entropy.indices) {
            entropy[i] = Integer.parseInt(entropyBin.substring(i * 8, (i + 1) * 8), 2).toByte()
        }
        
        val hash = MessageDigest.getInstance("SHA-256").digest(entropy)
        val hashBinString = java.lang.StringBuilder()
        for (b in hash) {
            hashBinString.append(String.format("%8s", Integer.toBinaryString(b.toInt() and 0xFF)).replace(' ', '0'))
        }
        
        val expectedChecksum = hashBinString.substring(0, checksumLengthBits)
        return expectedChecksum == checksumBin
    }

    /**
     * Converts a mnemonic phrase (char array for security) and a passphrase into a 512-bit seed.
     */
    fun mnemonicToSeed(mnemonic: CharArray, passphrase: CharArray = CharArray(0)): ByteArray {
        val mnemonicBytes = charsToUtf8Bytes(mnemonic)
        val saltChars = "mnemonic".toCharArray() + passphrase
        val saltBytes = charsToUtf8Bytes(saltChars)
        
        try {
            val generator = PKCS5S2ParametersGenerator(SHA512Digest())
            generator.init(mnemonicBytes, saltBytes, 2048)
            val key = generator.generateDerivedParameters(512) as KeyParameter
            return key.key
        } finally {
            SecureMemory.clear(mnemonicBytes)
            SecureMemory.clear(saltBytes)
            SecureMemory.clear(saltChars)
        }
    }

    private fun charsToUtf8Bytes(chars: CharArray): ByteArray {
        return String(chars).toByteArray(StandardCharsets.UTF_8)
    }
}
