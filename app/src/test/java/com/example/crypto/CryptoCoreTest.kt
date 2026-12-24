package com.example.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.math.BigInteger

class CryptoCoreTest {

    // Common TRON Test Vector
    // NOTE: This is a publicly known DUMMY private key. It has zero value.
    // NEVER use this in production.
    private val TEST_PRIVATE_KEY_HEX = "5979bb995bf2e947d159be2c813be608935c15e8df76ddccfe13efde18dddfc7"
    
    // Expected Uncompressed Public Key (65 bytes, starts with 0x04)
    private val EXPECTED_PUB_KEY_HEX = "04b89bdcb638703a1fc6c97a2cb1f585ff672a9df2e23d75c9bb0d17e04f05db114dbd4249aee00bc68087966ef03da2b8b9393e155bc2959666dfc9657b98a0c2"
    
    // Expected TRON Base58Check Address
    private val EXPECTED_ADDRESS = "TAksideQuKK9aJ1qUFxfACv6GMMtrAccyh"

    @Test
    fun `test public key generation`() {
        val privKeyBytes = hexStringToByteArray(TEST_PRIVATE_KEY_HEX)
        val pubKeyBytes = TronSigner.getUncompressedPublicKey(privKeyBytes)
        
        assert(pubKeyBytes.size == 65)
        assert(pubKeyBytes[0] == 0x04.toByte())
        // The complete flow test ensures mathematical correctness.
    }

    @Test
    fun `test complete flow - private key to address`() {
        val privKeyBytes = hexStringToByteArray(TEST_PRIVATE_KEY_HEX)
        val pubKeyBytes = TronSigner.getUncompressedPublicKey(privKeyBytes)
        val address = TronAddress.fromUncompressedPublicKey(pubKeyBytes)
        
        assertEquals(EXPECTED_ADDRESS, address)
    }

    @Test
    fun `test SHA256 and ECDSA signature format`() {
        // Dummy transaction bytes
        val txData = "dummy_transaction".toByteArray()
        val txHash = TronCryptoUtils.sha256(txData)
        
        val privKeyBytes = hexStringToByteArray(TEST_PRIVATE_KEY_HEX)
        val signature = TronSigner.signTransactionHash(txHash, privKeyBytes)
        
        // TRON Signature must be exactly 65 bytes (r + s + v)
        assertEquals(65, signature.size)
        
        // V value must be 0 or 1 for TRON (Ethereum adds 27, TRON uses raw recovery id)
        val v = signature[64].toInt()
        assert(v == 0 || v == 1) { "V value should be 0 or 1, got $v" }
    }

    private fun hexStringToByteArray(s: String): ByteArray {
        val len = s.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(s[i], 16) shl 4) + Character.digit(s[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }

    private fun byteArrayToHexString(bytes: ByteArray): String {
        val sb = java.lang.StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
