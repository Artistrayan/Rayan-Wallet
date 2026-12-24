package com.example.crypto

import org.bouncycastle.asn1.x9.X9ECParameters
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.signers.ECDSASigner
import org.bouncycastle.crypto.signers.HMacDSAKCalculator
import org.bouncycastle.math.ec.ECPoint
import org.bouncycastle.math.ec.FixedPointCombMultiplier
import java.math.BigInteger

/**
 * TRON Transaction Signing logic.
 * Uses BouncyCastle for SECP256K1 ECDSA.
 */
object TronSigner {
    private val CURVE: X9ECParameters = CustomNamedCurves.getByName("secp256k1")
    private val DOMAIN = ECDomainParameters(CURVE.curve, CURVE.g, CURVE.n, CURVE.h)
    private val HALF_CURVE_ORDER = CURVE.n.shiftRight(1)

    fun getUncompressedPublicKey(privateKeyBytes: ByteArray): ByteArray {
        val privKey = BigInteger(1, privateKeyBytes)
        var point: ECPoint = FixedPointCombMultiplier().multiply(DOMAIN.g, privKey)
        // Ensure uncompressed
        return point.getEncoded(false)
    }

    /**
     * Signs the transaction hash (SHA256) and returns the 65-byte signature.
     * format: r (32 bytes) || s (32 bytes) || v (1 byte)
     */
    fun signTransactionHash(txHash: ByteArray, privateKeyBytes: ByteArray): ByteArray {
        require(txHash.size == 32) { "Transaction hash must be 32 bytes" }
        require(privateKeyBytes.size == 32) { "Private key must be 32 bytes" }

        val privKey = BigInteger(1, privateKeyBytes)
        val signer = ECDSASigner(HMacDSAKCalculator(SHA256Digest()))
        signer.init(true, ECPrivateKeyParameters(privKey, DOMAIN))

        val signatureArray = signer.generateSignature(txHash)
        var r = signatureArray[0]
        var s = signatureArray[1]

        // Enforce low S (BIP-62)
        if (s > HALF_CURVE_ORDER) {
            s = CURVE.n.subtract(s)
        }

        // Recovery ID (v) Calculation.
        // TRON usually uses recovery id 0 or 1.
        val v = calculateRecoveryId(txHash, r, s, privKey)
        
        val rBytes = r.toByteArrayUnsigned()
        val sBytes = s.toByteArrayUnsigned()

        val sig = ByteArray(65)
        System.arraycopy(rBytes, 0, sig, 32 - rBytes.size, rBytes.size)
        System.arraycopy(sBytes, 0, sig, 64 - sBytes.size, sBytes.size)
        sig[64] = v.toByte()

        return sig
    }

    private fun calculateRecoveryId(txHash: ByteArray, r: BigInteger, s: BigInteger, privKey: BigInteger): Int {
        var recId = -1
        val pubKey = FixedPointCombMultiplier().multiply(DOMAIN.g, privKey).normalize()
        for (i in 0..3) {
            val k = recoverPubBytesFromSignature(i, r, s, txHash)
            if (k != null && k == pubKey) {
                recId = i
                break
            }
        }
        require(recId != -1) { "Could not construct a recoverable key." }
        return recId
    }

    private fun recoverPubBytesFromSignature(recId: Int, r: BigInteger, s: BigInteger, message: ByteArray): ECPoint? {
        val n = DOMAIN.n
        val i = BigInteger.valueOf(recId.toLong() / 2)
        val x = r.add(i.multiply(n))
        val prime = DOMAIN.curve.field.characteristic
        if (x >= prime) return null

        val R = decompressKey(x, (recId and 1) == 1) ?: return null
        if (!R.multiply(n).isInfinity) return null

        val e = BigInteger(1, message)
        val eInv = BigInteger.ZERO.subtract(e).mod(n)
        val rInv = r.modInverse(n)
        val srInv = rInv.multiply(s).mod(n)
        val eInvrInv = rInv.multiply(eInv).mod(n)
        return org.bouncycastle.math.ec.ECAlgorithms.sumOfTwoMultiplies(DOMAIN.g, eInvrInv, R, srInv).normalize()
    }

    private fun decompressKey(xBN: BigInteger, yBit: Boolean): ECPoint? {
        val x9 = org.bouncycastle.asn1.x9.X9IntegerConverter()
        val compEnc = x9.integerToBytes(xBN, 1 + x9.getByteLength(DOMAIN.curve))
        compEnc[0] = (if (yBit) 0x03 else 0x02).toByte()
        return try {
            DOMAIN.curve.decodePoint(compEnc)
        } catch (e: Exception) {
            null
        }
    }

    private fun BigInteger.toByteArrayUnsigned(): ByteArray {
        val bytes = this.toByteArray()
        if (bytes[0].toInt() == 0) {
            val tmp = ByteArray(bytes.size - 1)
            System.arraycopy(bytes, 1, tmp, 0, tmp.size)
            return tmp
        }
        return bytes
    }
}
