package com.example.walletcore

/**
 * TRON BIP-44 Derivation Path: m/44'/195'/0'/0/<index>
 */
object TronBip44 {
    private const val HARDENED_OFFSET = 0x80000000.toInt()
    
    // TRON coin type is 195
    private const val PURPOSE = 44 or HARDENED_OFFSET
    private const val COIN_TYPE = 195 or HARDENED_OFFSET
    private const val ACCOUNT = 0 or HARDENED_OFFSET
    private const val CHANGE = 0

    fun deriveTronPrivateKey(seed: ByteArray, accountIndex: Int = 0): ByteArray {
        val masterKey = Bip32Generator.deriveMasterKey(seed)
        
        val purposeKey = Bip32Generator.deriveChildKey(masterKey, PURPOSE)
        val coinTypeKey = Bip32Generator.deriveChildKey(purposeKey, COIN_TYPE)
        val accountKey = Bip32Generator.deriveChildKey(coinTypeKey, ACCOUNT)
        val changeKey = Bip32Generator.deriveChildKey(accountKey, CHANGE)
        val indexKey = Bip32Generator.deriveChildKey(changeKey, accountIndex)
        
        val finalPrivateKey = indexKey.privateKey.copyOf()
        
        // Cleanup intermediate keys from memory
        masterKey.clear()
        purposeKey.clear()
        coinTypeKey.clear()
        accountKey.clear()
        changeKey.clear()
        indexKey.clear()
        
        return finalPrivateKey
    }
}
