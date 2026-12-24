package com.rayan.vault

import com.example.crypto.HexUtils
import com.example.crypto.SecureMemory
import com.example.crypto.TronAddress
import com.example.crypto.TronSigner
import com.example.qr.QrProtocol
import com.example.walletcore.TronBip44
import com.example.walletcore.TronTransactionCodec

object VaultTransactionSigner {
    fun sign(store: VaultSecureStore, review: VaultTransactionReview): Result<String> {
        store.checkSigningAllowed().getOrElse { return Result.failure(it) }
        val envelope = review.envelope
        val now = System.currentTimeMillis()
        if (envelope.expiresAtMillis <= now) {
            return Result.failure(SecurityException("Unsigned request expired before signing."))
        }

        val seed = store.getSessionSeed()
            ?: return Result.failure(IllegalStateException("Vault is locked"))
        var privateKey: ByteArray? = null
        return try {
            val signerAddress = TronBip44.deriveAddress(seed, 0)
            val decoded = TronTransactionCodec.decodeRawData(envelope.rawDataHex).getOrThrow()
            val freshReview = VaultTransactionPolicy.validate(envelope, decoded, signerAddress, now).getOrThrow()
            require(freshReview == review) { "Reviewed transaction data changed; request a fresh review." }
            require(TronTransactionCodec.computeTxId(HexUtils.hexToBytes(envelope.rawDataHex))
                .equals(envelope.txIdHex, ignoreCase = true)) { "Raw transaction bytes changed after review." }
            if (!store.claim(envelope.nonce, envelope.txIdHex, now)) {
                throw SecurityException("Vault rejected a replayed or already claimed request.")
            }

            privateKey = TronBip44.deriveTronPrivateKey(seed, 0)
            require(TronAddress.fromPrivateKey(privateKey) == signerAddress) {
                "Vault signer address changed during signing"
            }
            val txHash = HexUtils.hexToBytes(envelope.txIdHex)
            val signature = TronSigner.signTransactionHash(txHash, privateKey)
            check(TronSigner.recoverTronAddress(txHash, signature) == signerAddress) {
                "Signature self-verification failed"
            }
            QrProtocol.encodeSignedEnvelope(
                networkId = envelope.networkId,
                txIdHex = envelope.txIdHex,
                rawDataHex = envelope.rawDataHex,
                signatureHex = HexUtils.bytesToHex(signature),
                signerAddress = signerAddress,
                nonce = envelope.nonce,
                issuedAtMillis = envelope.issuedAtMillis,
                expiresAtMillis = envelope.expiresAtMillis
            )
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            SecureMemory.clear(seed)
            SecureMemory.clear(privateKey)
        }
    }
}
