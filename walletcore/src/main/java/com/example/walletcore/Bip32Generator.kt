package com.example.walletcore

import com.example.crypto.SecureMemory
import org.bouncycastle.crypto.digests.SHA512Digest
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.KeyParameter
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * BIP-32 Hierarchical Deterministic (HD) key derivation on secp256k1.
 */
object Bip32Generator {
    const val HARDENED_OFFSET: Int = 0x80000000.toInt()
    private val MASTER_KEY = "Bitcoin seed".toByteArray(StandardCharsets.UTF_8)
    private val CURVE = CustomNamedCurves.getByName("secp256k1")
    private val DOMAIN = ECDomainParameters(CURVE.curve, CURVE.g, CURVE.n, CURVE.h)

    class ExtendedKey(
        val privateKey: ByteArray,
        val chainCode: ByteArray,
        val depth: Byte,
        val index: Int
    ) {
        fun clear() {
            SecureMemory.clear(privateKey)
            SecureMemory.clear(chainCode)
        }
    }

    fun deriveMasterKey(seed: ByteArray): ExtendedKey {
        require(seed.size in 16..64) { "BIP-32 seed must be between 16 and 64 bytes" }
        val hmac = HMac(SHA512Digest())
        hmac.init(KeyParameter(MASTER_KEY))
        hmac.update(seed, 0, seed.size)
        val out = ByteArray(64)
        try {
            hmac.doFinal(out, 0)
            val privateKey = out.copyOfRange(0, 32)
            val chainCode = out.copyOfRange(32, 64)
            val ilBN = BigInteger(1, privateKey)
            check(ilBN > BigInteger.ZERO && ilBN < DOMAIN.n) {
                "Invalid master key derived from seed"
            }
            return ExtendedKey(privateKey, chainCode, 0, 0)
        } finally {
            SecureMemory.clear(out)
        }
    }

    fun deriveChildKey(parent: ExtendedKey, index: Int): ExtendedKey {
        require(parent.privateKey.size == 32 && parent.chainCode.size == 32) {
            "Invalid parent extended key size"
        }
        val isHardened = (index and HARDENED_OFFSET) != 0
        val hmac = HMac(SHA512Digest())
        hmac.init(KeyParameter(parent.chainCode))

        val out = ByteArray(64)
        val indexBytes = ByteBuffer.allocate(4).putInt(index).array()
        try {
            if (isHardened) {
                hmac.update(0.toByte())
                hmac.update(parent.privateKey, 0, 32)
            } else {
                val parentPrivKeyBN = BigInteger(1, parent.privateKey)
                val parentPubKey = DOMAIN.g.multiply(parentPrivKeyBN).getEncoded(true)
                hmac.update(parentPubKey, 0, parentPubKey.size)
            }
            hmac.update(indexBytes, 0, 4)
            hmac.doFinal(out, 0)

            val il = out.copyOfRange(0, 32)
            val childChainCode = out.copyOfRange(32, 64)
            val ilBN = BigInteger(1, il)
            SecureMemory.clear(il)

            check(ilBN > BigInteger.ZERO && ilBN < DOMAIN.n) {
                "Derived IL out of curve order bounds"
            }
            val parentPrivBN = BigInteger(1, parent.privateKey)
            val childPrivBN = ilBN.add(parentPrivBN).mod(DOMAIN.n)
            check(childPrivBN > BigInteger.ZERO) {
                "Derived child key is zero"
            }

            val childPrivBytes = childPrivBN.toFixedUnsignedBytes(32)
            return ExtendedKey(childPrivBytes, childChainCode, (parent.depth + 1).toByte(), index)
        } finally {
            SecureMemory.clear(out)
            SecureMemory.clear(indexBytes)
        }
    }

    /**
     * Parses and derives a standard BIP-32 path such as "m/44'/195'/0'/0/0".
     */
    fun derivePath(seed: ByteArray, path: String): ExtendedKey {
        val segments = path.trim().split("/")
        require(segments.isNotEmpty() && segments[0] == "m") { "Path must start with m/" }
        var current = deriveMasterKey(seed)
        try {
            for (i in 1 until segments.size) {
                val seg = segments[i]
                require(seg.isNotEmpty()) { "Empty path segment" }
                val hardened = seg.endsWith("'") || seg.endsWith("h") || seg.endsWith("H")
                val numStr = if (hardened) seg.dropLast(1) else seg
                val rawIndex = numStr.toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid path segment: $seg")
                require(rawIndex in 0..0x7FFFFFFF) { "Path index out of range: $rawIndex" }
                val fullIndex = if (hardened) rawIndex or HARDENED_OFFSET else rawIndex
                val next = deriveChildKey(current, fullIndex)
                current.clear()
                current = next
            }
            return current
        } catch (e: Exception) {
            current.clear()
            throw e
        }
    }

    private fun BigInteger.toFixedUnsignedBytes(length: Int): ByteArray {
        val bytes = this.toByteArray()
        val srcOffset = if (bytes.size > 1 && bytes[0].toInt() == 0) 1 else 0
        val effectiveLen = bytes.size - srcOffset
        require(effectiveLen <= length) { "Integer exceeds target byte length" }
        val result = ByteArray(length)
        System.arraycopy(bytes, srcOffset, result, length - effectiveLen, effectiveLen)
        return result
    }
}
