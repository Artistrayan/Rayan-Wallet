package com.example.crypto

/**
 * TRON Address derivation logic.
 * Address derivation: 
 * 1. Keccak-256 of Public Key (without 0x04 prefix).
 * 2. Take the last 20 bytes.
 * 3. Prepend 0x41 (TRON Mainnet/Testnet prefix).
 * 4. Apply Base58Check encoding.
 */
object TronAddress {
    const val TRON_PREFIX: Byte = 0x41

    fun fromUncompressedPublicKey(pubKeyUncompressed: ByteArray): String {
        require(pubKeyUncompressed.size == 65 && pubKeyUncompressed[0] == 0x04.toByte()) {
            "Invalid uncompressed public key format"
        }

        // 1. Remove 0x04 prefix
        val pubKeyNoPrefix = ByteArray(64)
        System.arraycopy(pubKeyUncompressed, 1, pubKeyNoPrefix, 0, 64)

        // 2. Keccak-256
        val hash = TronCryptoUtils.keccak256(pubKeyNoPrefix)

        // 3. Take last 20 bytes and prepend 0x41
        val rawAddress = ByteArray(21)
        rawAddress[0] = TRON_PREFIX
        System.arraycopy(hash, hash.size - 20, rawAddress, 1, 20)

        // 4. Base58Check
        return TronCryptoUtils.base58CheckEncode(rawAddress)
    }
}
