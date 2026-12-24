package com.example.crypto

import org.bouncycastle.asn1.x9.X9ECParameters
import org.bouncycastle.asn1.x9.X9IntegerConverter
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.crypto.signers.ECDSASigner
import org.bouncycastle.crypto.signers.HMacDSAKCalculator
import org.bouncycastle.math.ec.ECAlgorithms
import org.bouncycastle.math.ec.ECPoint
import org.bouncycastle.math.ec.FixedPointCombMultiplier
import java.math.BigInteger
import java.nio.charset.StandardCharsets

/**
 * TRON SECP256K1 ECDSA signing, verification, and public-key recovery.
 * Uses RFC 6979 deterministic k generation and enforces canonical low-S (BIP-62).
 */
object TronSigner {
    private val CURVE: X9ECParameters = CustomNamedCurves.getByName("secp256k1")
    private val DOMAIN = ECDomainParameters(CURVE.curve, CURVE.g, CURVE.n, CURVE.h)
    private val HALF_CURVE_ORDER = CURVE.n.shiftRight(1)
    private const val TRON_MESSAGE_PREFIX = "\u0019TRON Signed Message:\n"

    fun isValidPrivateKey(privateKeyBytes: ByteArray): Boolean {
        if (privateKeyBytes.size != 32) return false
        val d = BigInteger(1, privateKeyBytes)
        return d >= BigInteger.ONE && d < DOMAIN.n
    }

    fun getUncompressedPublicKey(privateKeyBytes: ByteArray): ByteArray {
        require(isValidPrivateKey(privateKeyBytes)) { "Invalid secp256k1 private key" }
        val privKey = BigInteger(1, privateKeyBytes)
        val point: ECPoint = FixedPointCombMultiplier().multiply(DOMAIN.g, privKey).normalize()
        return point.getEncoded(false)
    }

    /**
     * Signs a 32-byte transaction hash (SHA-256 of raw_data protobuf bytes).
     * Returns 65 bytes: r (32 bytes) || s (32 bytes) || v (1 byte, 0 or 1).
     */
    fun signTransactionHash(txHash: ByteArray, privateKeyBytes: ByteArray): ByteArray {
        require(txHash.size == 32) { "Transaction hash must be 32 bytes" }
        require(isValidPrivateKey(privateKeyBytes)) { "Invalid secp256k1 private key" }

        val privKey = BigInteger(1, privateKeyBytes)
        val signer = ECDSASigner(HMacDSAKCalculator(SHA256Digest()))
        signer.init(true, ECPrivateKeyParameters(privKey, DOMAIN))

        val signatureArray = signer.generateSignature(txHash)
        val r = signatureArray[0]
        var s = signatureArray[1]

        // Canonical low-S (BIP-62)
        if (s > HALF_CURVE_ORDER) {
            s = DOMAIN.n.subtract(s)
        }

        val v = calculateRecoveryId(txHash, r, s, privKey)

        val rBytes = r.toFixedUnsignedBytes(32)
        val sBytes = s.toFixedUnsignedBytes(32)

        val sig = ByteArray(65)
        System.arraycopy(rBytes, 0, sig, 0, 32)
        System.arraycopy(sBytes, 0, sig, 32, 32)
        sig[64] = v.toByte()

        // Sanity check: confirm recovery matches signer before returning
        val recovered = recoverUncompressedPublicKey(txHash, sig)
        val expected = getUncompressedPublicKey(privateKeyBytes)
        check(recovered != null && recovered.contentEquals(expected)) {
            "Signature self-verification failed"
        }
        return sig
    }

    /**
     * Signs an arbitrary UTF-8 challenge/message using the TRON personal-sign prefix
     * (Keccak-256("\x19TRON Signed Message:\n" + byteLen + message)).
     * Returns 65 bytes with v = 27 or 28 (TIP-191 / TronWeb compatible).
     */
    fun signPersonalMessage(message: ByteArray, privateKeyBytes: ByteArray): ByteArray {
        val digest = hashPersonalMessage(message)
        val sig = signTransactionHash(digest, privateKeyBytes)
        sig[64] = (sig[64].toInt() + 27).toByte()
        return sig
    }

    fun hashPersonalMessage(message: ByteArray): ByteArray {
        val prefixBytes = (TRON_MESSAGE_PREFIX + message.size).toByteArray(StandardCharsets.UTF_8)
        val combined = ByteArray(prefixBytes.size + message.size)
        System.arraycopy(prefixBytes, 0, combined, 0, prefixBytes.size)
        System.arraycopy(message, 0, combined, prefixBytes.size, message.size)
        return TronCryptoUtils.keccak256(combined)
    }

    fun verifySignature(
        messageHash: ByteArray,
        signature: ByteArray,
        expectedPublicKeyUncompressed: ByteArray
    ): Boolean {
        if (messageHash.size != 32 || signature.size != 65) return false
        return try {
            val r = BigInteger(1, signature.copyOfRange(0, 32))
            val s = BigInteger(1, signature.copyOfRange(32, 64))
            if (r < BigInteger.ONE || r >= DOMAIN.n) return false
            if (s < BigInteger.ONE || s >= DOMAIN.n) return false
            val point = DOMAIN.curve.decodePoint(expectedPublicKeyUncompressed).normalize()
            val verifier = ECDSASigner()
            verifier.init(false, ECPublicKeyParameters(point, DOMAIN))
            verifier.verifySignature(messageHash, r, s)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Recovers uncompressed 65-byte public key from a 65-byte signature.
     * Supports both raw recovery IDs (0..3) and Ethereum/TRON shifted IDs (27..30).
     */
    fun recoverUncompressedPublicKey(messageHash: ByteArray, signature: ByteArray): ByteArray? {
        if (messageHash.size != 32 || signature.size != 65) return null
        val rawV = signature[64].toInt() and 0xFF
        val recId = when (rawV) {
            in 0..3 -> rawV
            in 27..30 -> rawV - 27
            else -> return null
        }
        val r = BigInteger(1, signature.copyOfRange(0, 32))
        val s = BigInteger(1, signature.copyOfRange(32, 64))
        if (r < BigInteger.ONE || r >= DOMAIN.n) return null
        if (s < BigInteger.ONE || s >= DOMAIN.n) return null

        return try {
            recoverPubPoint(recId, r, s, messageHash)?.getEncoded(false)
        } catch (_: Exception) {
            null
        }
    }

    fun recoverTronAddress(messageHash: ByteArray, signature: ByteArray): String? {
        val pubKey = recoverUncompressedPublicKey(messageHash, signature) ?: return null
        return try {
            TronAddress.fromUncompressedPublicKey(pubKey)
        } catch (_: Exception) {
            null
        }
    }

    fun recoverPersonalMessageAddress(message: ByteArray, signature: ByteArray): String? {
        val digest = hashPersonalMessage(message)
        return recoverTronAddress(digest, signature)
    }

    private fun calculateRecoveryId(
        txHash: ByteArray,
        r: BigInteger,
        s: BigInteger,
        privKey: BigInteger
    ): Int {
        val pubKey = FixedPointCombMultiplier().multiply(DOMAIN.g, privKey).normalize()
        for (i in 0..3) {
            val k = recoverPubPoint(i, r, s, txHash)
            if (k != null && k == pubKey) {
                return i
            }
        }
        throw IllegalStateException("Could not compute recovery ID for signature")
    }

    private fun recoverPubPoint(
        recId: Int,
        r: BigInteger,
        s: BigInteger,
        message: ByteArray
    ): ECPoint? {
        val n = DOMAIN.n
        val i = BigInteger.valueOf((recId / 2).toLong())
        val x = r.add(i.multiply(n))
        val prime = DOMAIN.curve.field.characteristic
        if (x >= prime) return null

        val rPoint = decompressKey(x, (recId and 1) == 1) ?: return null
        if (!rPoint.multiply(n).isInfinity) return null

        val e = BigInteger(1, message)
        val eInv = BigInteger.ZERO.subtract(e).mod(n)
        val rInv = r.modInverse(n)
        val srInv = rInv.multiply(s).mod(n)
        val eInvrInv = rInv.multiply(eInv).mod(n)
        return ECAlgorithms.sumOfTwoMultiplies(DOMAIN.g, eInvrInv, rPoint, srInv).normalize()
    }

    private fun decompressKey(xBN: BigInteger, yBit: Boolean): ECPoint? {
        val x9 = X9IntegerConverter()
        val compEnc = x9.integerToBytes(xBN, 1 + x9.getByteLength(DOMAIN.curve))
        compEnc[0] = (if (yBit) 0x03 else 0x02).toByte()
        return try {
            DOMAIN.curve.decodePoint(compEnc)
        } catch (_: Exception) {
            null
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
