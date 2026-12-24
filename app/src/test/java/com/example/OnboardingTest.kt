package com.example

import com.example.walletcore.Bip39Generator
import com.example.walletcore.Bip32Generator
import com.example.crypto.TronAddress
import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.crypto.params.ECDomainParameters

class OnboardingTest {

    @Test
    fun `Create Wallet generates valid BIP-39 mnemonic`() {
        val entropy = Bip39Generator.generateEntropy(128)
        val mnemonic = Bip39Generator.entropyToMnemonic(entropy)
        
        assertTrue("Mnemonic validation should succeed", Bip39Generator.validateMnemonic(mnemonic))
        
        val mnemonicStr = String(mnemonic)
        val words = mnemonicStr.split(" ")
        assertEquals("Mnemonic should have 12 words", 12, words.size)
    }

    @Test
    fun `Two Wallet creations do not produce identical entropy`() {
        val entropy1 = Bip39Generator.generateEntropy(128)
        val entropy2 = Bip39Generator.generateEntropy(128)
        
        assertFalse("Entropy should be cryptographically unique", entropy1.contentEquals(entropy2))
    }

    @Test
    fun `Invalid mnemonic is rejected`() {
        val invalidMnemonic = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon zoo".toCharArray()
        assertFalse("Invalid checksum mnemonic should be rejected", Bip39Generator.validateMnemonic(invalidMnemonic))
        
        val tooShortMnemonic = "abandon abandon".toCharArray()
        assertFalse("Too short mnemonic should be rejected", Bip39Generator.validateMnemonic(tooShortMnemonic))
    }

    @Test
    fun `Mnemonic generates expected Seed and Address`() {
        val entropy = Bip39Generator.generateEntropy(128)
        val mnemonic = Bip39Generator.entropyToMnemonic(entropy)
        
        val seed = Bip39Generator.mnemonicToSeed(mnemonic)
        assertNotNull(seed)
        assertEquals(64, seed.size)
        
        val hardenedOffset = 0x80000000.toInt()
        val rootNode = Bip32Generator.deriveMasterKey(seed)
        val purpose = Bip32Generator.deriveChildKey(rootNode, 44 or hardenedOffset)
        val coinType = Bip32Generator.deriveChildKey(purpose, 195 or hardenedOffset)
        val account = Bip32Generator.deriveChildKey(coinType, 0 or hardenedOffset)
        val change = Bip32Generator.deriveChildKey(account, 0)
        val addressNode = Bip32Generator.deriveChildKey(change, 0)
        
        val CURVE = CustomNamedCurves.getByName("secp256k1")
        val DOMAIN = ECDomainParameters(CURVE.curve, CURVE.g, CURVE.n, CURVE.h)
        val privBN = BigInteger(1, addressNode.privateKey)
        val pubKeyUncompressed = DOMAIN.g.multiply(privBN).getEncoded(false)
        
        val address = TronAddress.fromUncompressedPublicKey(pubKeyUncompressed)
        assertTrue(address.startsWith("T"))
        assertEquals(34, address.length)
        
        // Restore with same mnemonic produces identical address
        val restoredSeed = Bip39Generator.mnemonicToSeed(mnemonic)
        val restoredRootNode = Bip32Generator.deriveMasterKey(restoredSeed)
        val restoredPurpose = Bip32Generator.deriveChildKey(restoredRootNode, 44 or hardenedOffset)
        val restoredCoinType = Bip32Generator.deriveChildKey(restoredPurpose, 195 or hardenedOffset)
        val restoredAccount = Bip32Generator.deriveChildKey(restoredCoinType, 0 or hardenedOffset)
        val restoredChange = Bip32Generator.deriveChildKey(restoredAccount, 0)
        val restoredAddressNode = Bip32Generator.deriveChildKey(restoredChange, 0)
        
        val restoredPrivBN = BigInteger(1, restoredAddressNode.privateKey)
        val restoredPubKeyUncompressed = DOMAIN.g.multiply(restoredPrivBN).getEncoded(false)
        val restoredAddress = TronAddress.fromUncompressedPublicKey(restoredPubKeyUncompressed)
        
        assertEquals("Restore produces identical Address", address, restoredAddress)
    }
}
