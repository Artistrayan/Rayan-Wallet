package com.example.cold

import com.example.crypto.HexUtils
import com.example.crypto.SecureMemory
import com.example.crypto.TronAddress
import com.example.crypto.TronSigner
import com.example.security.LocalAuthManager
import com.example.security.SecureLogger
import com.example.walletcore.TronBip44
import com.example.walletcore.TronTransactionCodec

data class SignedTransactionResult(
    val txIdHex: String,
    val rawDataHex: String,
    val signatureHex: String,
    val signerAddress: String
)

/**
 * Real offline SECP256K1 transaction & challenge signer.
 * CRITICAL ISOLATION RULE: NEVER import anything from com.example.networking or com.example.hot.
 */
class OfflineSigner(
    private val authManager: LocalAuthManager,
    private val signingGate: () -> Result<Unit> = { Result.success(Unit) }
) {
    private fun enforceAegisGate(): Result<Unit> {
        if (!com.example.security.ProductionSafety.isLegacyInAppSigningEnabled) {
            authManager.lockApp()
            return Result.failure(
                SecurityException("Legacy in-app signing is disabled. Use the separate Rayan Vault application.")
            )
        }
        val result = try {
            signingGate()
        } catch (error: Throwable) {
            Result.failure(error)
        }
        if (result.isFailure) {
            authManager.lockApp()
            return Result.failure(result.exceptionOrNull() ?: SecurityException("AEGIS denied private-key operation"))
        }
        return Result.success(Unit)
    }

    fun signDecodedTransaction(
        rawDataHex: String,
        addressIndex: Int = 0
    ): Result<SignedTransactionResult> {
        if (authManager.isLocked.value) {
            return Result.failure(IllegalStateException("Wallet is locked"))
        }
        enforceAegisGate().getOrElse { return Result.failure(it) }

        val decoded = TronTransactionCodec.decodeRawData(rawDataHex)
            .getOrElse { return Result.failure(it) }

        val seed = authManager.getSessionSeed()
            ?: return Result.failure(IllegalStateException("Session seed unavailable"))

        var privateKey: ByteArray? = null
        return try {
            privateKey = TronBip44.deriveTronPrivateKey(seed, addressIndex)
            val signerAddress = TronAddress.fromPrivateKey(privateKey)
            if (decoded.ownerAddress != signerAddress) {
                return Result.failure(
                    IllegalStateException("Owner address mismatch: cannot sign for a different account")
                )
            }

            val txIdBytes = HexUtils.hexToBytes(decoded.txIdHex)
            val signatureBytes = TronSigner.signTransactionHash(txIdBytes, privateKey)
            val recoveredAddress = TronSigner.recoverTronAddress(txIdBytes, signatureBytes)
            check(recoveredAddress == signerAddress) {
                "Signature recovery verification failed"
            }

            SecureLogger.d("OfflineSigner", "Transaction signed and locally verified")
            Result.success(
                SignedTransactionResult(
                    txIdHex = decoded.txIdHex,
                    rawDataHex = decoded.rawDataHex,
                    signatureHex = HexUtils.bytesToHex(signatureBytes),
                    signerAddress = signerAddress
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            SecureMemory.clear(seed)
            SecureMemory.clear(privateKey)
        }
    }

    /**
     * Signs a single-use UTF-8 authentication challenge (TIP-191 personal sign)
     * without exposing private keys or seed.
     */
    fun signChallenge(challengeBytes: ByteArray, addressIndex: Int = 0): Result<Pair<String, String>> {
        if (authManager.isLocked.value) {
            return Result.failure(IllegalStateException("Wallet is locked"))
        }
        enforceAegisGate().getOrElse { return Result.failure(it) }
        val seed = authManager.getSessionSeed()
            ?: return Result.failure(IllegalStateException("Session seed unavailable"))

        var privateKey: ByteArray? = null
        return try {
            privateKey = TronBip44.deriveTronPrivateKey(seed, addressIndex)
            val signerAddress = TronAddress.fromPrivateKey(privateKey)
            val sig = TronSigner.signPersonalMessage(challengeBytes, privateKey)
            val recovered = TronSigner.recoverPersonalMessageAddress(challengeBytes, sig)
            check(recovered == signerAddress) { "Challenge signature self-check failed" }
            Result.success(Pair(signerAddress, HexUtils.bytesToHex(sig)))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            SecureMemory.clear(seed)
            SecureMemory.clear(privateKey)
        }
    }
}
