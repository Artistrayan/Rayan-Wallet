package com.example.walletcore

import com.example.crypto.SecureMemory
import com.example.crypto.TronAddress

/**
 * TRON BIP-44 Derivation Path: m/44'/195'/account'/0/addressIndex
 */
object TronBip44 {
    const val COIN_TYPE_TRON = 195
    private const val HARDENED_OFFSET = Bip32Generator.HARDENED_OFFSET

    fun derivationPath(addressIndex: Int, account: Int = 0): String {
        require(account in 0..0x7FFFFFFF) { "Account index must be non-negative" }
        require(addressIndex in 0..0x7FFFFFFF) { "Address index must be non-negative" }
        return "m/44'/$COIN_TYPE_TRON'/$account'/0/$addressIndex"
    }

    fun deriveTronPrivateKey(
        seed: ByteArray,
        addressIndex: Int = 0,
        account: Int = 0
    ): ByteArray {
        require(account in 0..0x7FFFFFFF) { "Account index must be non-negative" }
        require(addressIndex in 0..0x7FFFFFFF) { "Address index must be non-negative" }

        var masterKey: Bip32Generator.ExtendedKey? = null
        var purposeKey: Bip32Generator.ExtendedKey? = null
        var coinTypeKey: Bip32Generator.ExtendedKey? = null
        var accountKey: Bip32Generator.ExtendedKey? = null
        var changeKey: Bip32Generator.ExtendedKey? = null
        var indexKey: Bip32Generator.ExtendedKey? = null

        return try {
            masterKey = Bip32Generator.deriveMasterKey(seed)
            purposeKey = Bip32Generator.deriveChildKey(masterKey, 44 or HARDENED_OFFSET)
            coinTypeKey = Bip32Generator.deriveChildKey(purposeKey, COIN_TYPE_TRON or HARDENED_OFFSET)
            accountKey = Bip32Generator.deriveChildKey(coinTypeKey, account or HARDENED_OFFSET)
            changeKey = Bip32Generator.deriveChildKey(accountKey, 0)
            indexKey = Bip32Generator.deriveChildKey(changeKey, addressIndex)
            indexKey.privateKey.copyOf()
        } finally {
            masterKey?.clear()
            purposeKey?.clear()
            coinTypeKey?.clear()
            accountKey?.clear()
            changeKey?.clear()
            indexKey?.clear()
        }
    }

    /**
     * Derives the public TRON Base58Check address for a given index and wipes the private key immediately.
     */
    fun deriveAddress(seed: ByteArray, addressIndex: Int = 0, account: Int = 0): String {
        val privKey = deriveTronPrivateKey(seed, addressIndex, account)
        return try {
            TronAddress.fromPrivateKey(privKey)
        } finally {
            SecureMemory.clear(privKey)
        }
    }
}
