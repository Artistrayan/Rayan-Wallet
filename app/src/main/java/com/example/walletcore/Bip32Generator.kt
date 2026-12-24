package com.example.walletcore

import org.bouncycastle.crypto.digests.SHA512Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.KeyParameter
import java.math.BigInteger
import java.nio.ByteBuffer
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.crypto.params.ECDomainParameters

/**
 * BIP-32 Hierarchical Deterministic (HD) Wallet core math.
 */
object Bip32Generator {
    private const val HARDENED_OFFSET = 0x80000000.toInt()
    private val CURVE = CustomNamedCurves.getByName("secp256k1")
    private val DOMAIN = ECDomainParameters(CURVE.curve, CURVE.g, CURVE.n, CURVE.h)

    class ExtendedKey(val privateKey: ByteArray, val chainCode: ByteArray, val depth: Byte, val index: Int) {
        fun clear() {
            com.example.crypto.SecureMemory.clear(privateKey)
            com.example.crypto.SecureMemory.clear(chainCode)
        }
    }

    /**
     * Master Key Derivation (BIP-32)
     */
    fun deriveMasterKey(seed: ByteArray): ExtendedKey {
        val hmac = HMac(SHA512Digest())
        hmac.init(KeyParameter("Bitcoin seed".toByteArray()))
        hmac.update(seed, 0, seed.size)
        val out = ByteArray(64)
        hmac.doFinal(out, 0)
        
        val privateKey = out.copyOfRange(0, 32)
        val chainCode = out.copyOfRange(32, 64)
        
        com.example.crypto.SecureMemory.clear(out)
        return ExtendedKey(privateKey, chainCode, 0, 0)
    }

    /**
     * Child Key Derivation (CKD) for Private -> Private
     */
    fun deriveChildKey(parent: ExtendedKey, index: Int): ExtendedKey {
        val isHardened = (index and HARDENED_OFFSET) != 0
        
        val hmac = HMac(SHA512Digest())
        hmac.init(KeyParameter(parent.chainCode))
        
        if (isHardened) {
            hmac.update(0.toByte())
            hmac.update(parent.privateKey, 0, 32)
        } else {
            // Unhardened derivation requires public key of parent
            val parentPrivKeyBN = BigInteger(1, parent.privateKey)
            val parentPubKey = DOMAIN.g.multiply(parentPrivKeyBN).getEncoded(true)
            hmac.update(parentPubKey, 0, parentPubKey.size)
        }
        
        val indexBytes = ByteBuffer.allocate(4).putInt(index).array()
        hmac.update(indexBytes, 0, 4)
        
        val out = ByteArray(64)
        hmac.doFinal(out, 0)
        
        val il = out.copyOfRange(0, 32)
        val childChainCode = out.copyOfRange(32, 64)
        
        val ilBN = BigInteger(1, il)
        val parentPrivBN = BigInteger(1, parent.privateKey)
        val childPrivBN = ilBN.add(parentPrivBN).mod(DOMAIN.n)
        
        val childPrivBytes = childPrivBN.toByteArrayUnsigned(32)
        
        com.example.crypto.SecureMemory.clear(out)
        com.example.crypto.SecureMemory.clear(il)
        
        return ExtendedKey(childPrivBytes, childChainCode, (parent.depth + 1).toByte(), index)
    }

    private fun BigInteger.toByteArrayUnsigned(length: Int): ByteArray {
        val bytes = this.toByteArray()
        val offset = if (bytes[0].toInt() == 0) 1 else 0
        val effectiveLength = bytes.size - offset
        
        val result = ByteArray(length)
        val destOffset = length - effectiveLength
        System.arraycopy(bytes, offset, result, destOffset, effectiveLength)
        return result
    }
}
