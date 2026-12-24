package com.example.crypto

/**
 * TRON Address derivation, parsing, validation, and ABI encoding.
 *
 * Derivation:
 * 1. Keccak-256 of 64-byte uncompressed public key (excluding 0x04 prefix).
 * 2. Take the last 20 bytes.
 * 3. Prepend 0x41 (TRON address version byte).
 * 4. Base58Check encode.
 */
object TronAddress {
    const val TRON_PREFIX: Byte = 0x41
    const val RAW_ADDRESS_LENGTH = 21
    const val BASE58_ADDRESS_LENGTH = 34

    fun fromUncompressedPublicKey(pubKeyUncompressed: ByteArray): String {
        require(pubKeyUncompressed.size == 65 && pubKeyUncompressed[0] == 0x04.toByte()) {
            "Invalid uncompressed public key format"
        }
        val pubKeyNoPrefix = pubKeyUncompressed.copyOfRange(1, 65)
        val hash = TronCryptoUtils.keccak256(pubKeyNoPrefix)
        val rawAddress = ByteArray(RAW_ADDRESS_LENGTH)
        rawAddress[0] = TRON_PREFIX
        System.arraycopy(hash, hash.size - 20, rawAddress, 1, 20)
        return TronCryptoUtils.base58CheckEncode(rawAddress)
    }

    fun fromPrivateKey(privateKeyBytes: ByteArray): String {
        val pubKey = TronSigner.getUncompressedPublicKey(privateKeyBytes)
        return fromUncompressedPublicKey(pubKey)
    }

    fun isValidBase58Address(address: String): Boolean {
        if (address.length != BASE58_ADDRESS_LENGTH || !address.startsWith("T")) return false
        return try {
            val raw = TronCryptoUtils.base58CheckDecode(address)
            raw.size == RAW_ADDRESS_LENGTH && raw[0] == TRON_PREFIX
        } catch (_: Exception) {
            false
        }
    }

    fun toRawBytes(base58Address: String): ByteArray {
        val raw = TronCryptoUtils.base58CheckDecode(base58Address)
        require(raw.size == RAW_ADDRESS_LENGTH && raw[0] == TRON_PREFIX) {
            "Invalid TRON address"
        }
        return raw
    }

    fun toHexAddress(base58Address: String): String {
        return HexUtils.bytesToHex(toRawBytes(base58Address))
    }

    fun fromRawBytes(rawBytes: ByteArray): String {
        require(rawBytes.size == RAW_ADDRESS_LENGTH && rawBytes[0] == TRON_PREFIX) {
            "Raw TRON address must be 21 bytes starting with 0x41"
        }
        return TronCryptoUtils.base58CheckEncode(rawBytes)
    }

    fun fromHexAddress(hexAddress: String): String {
        val clean = hexAddress.trim().removePrefix("0x").removePrefix("0X")
        val bytes = HexUtils.hexToBytes(clean)
        return when {
            bytes.size == 21 && bytes[0] == TRON_PREFIX -> fromRawBytes(bytes)
            bytes.size == 20 -> {
                val prefixed = ByteArray(RAW_ADDRESS_LENGTH)
                prefixed[0] = TRON_PREFIX
                System.arraycopy(bytes, 0, prefixed, 1, 20)
                fromRawBytes(prefixed)
            }
            else -> throw IllegalArgumentException("Invalid TRON hex address length")
        }
    }

    /**
     * Converts a Base58 TRON address to a 64-char ABI word (left-zero-padded 20-byte address).
     */
    fun toAbiAddressWord(base58Address: String): String {
        val raw = toRawBytes(base58Address)
        val evm20 = raw.copyOfRange(1, RAW_ADDRESS_LENGTH)
        return "0".repeat(24) + HexUtils.bytesToHex(evm20)
    }

    /**
     * Decodes a 64-char ABI word back into a Base58 TRON address.
     */
    fun fromAbiAddressWord(wordHex: String): String {
        val clean = wordHex.trim().removePrefix("0x").removePrefix("0X")
        require(clean.length == 64 && HexUtils.isValidHex(clean)) { "Invalid ABI address word" }
        val bytes20 = HexUtils.hexToBytes(clean.substring(24))
        val raw = ByteArray(RAW_ADDRESS_LENGTH)
        raw[0] = TRON_PREFIX
        System.arraycopy(bytes20, 0, raw, 1, 20)
        return fromRawBytes(raw)
    }

    fun shortened(address: String, prefixChars: Int = 6, suffixChars: Int = 4): String {
        if (address.length <= prefixChars + suffixChars + 3) return address
        return "${address.take(prefixChars)}...${address.takeLast(suffixChars)}"
    }
}
