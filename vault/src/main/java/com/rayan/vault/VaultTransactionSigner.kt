package com.rayan.vault

import com.example.crypto.HexUtils
import com.example.crypto.SecureMemory
import com.example.crypto.TronAddress
import com.example.crypto.TronSigner
import com.example.qr.QrProtocol
import com.example.walletcore.TronBip44

object VaultTransactionSigner {
    fun sign(store: VaultSecureStore, review: VaultTransactionReview): Result<String> {
        store.checkSigningAllowed().getOrElse { return Result.failure(it) }
        val envelope = review.envelope
        if (!store.claim(envelope.nonce, envelope.txIdHex, System.currentTimeMillis())) {
            return Result.failure(SecurityException("Vault rejected a replayed or already claimed request."))
        }
        val seed = store.getSessionSeed()
            ?: return Result.failure(IllegalStateException("Vault is locked"))
        var privateKey: ByteArray? = null
        return try {
            privateKey = TronBip44.deriveTronPrivateKey(seed, 0)
            val signerAddress = TronAddress.fromPrivateKey(privateKey)
            require(signerAddress == review.transaction.ownerAddress) { "Vault signer address does not match reviewed owner" }
            val txHash = HexUtils.hexToBytes(envelope.txIdHex)
            val signature = TronSigner.signTransactionHash(txHash, privateKey)
            check(TronSigner.recoverTronAddress(txHash, signature) == signerAddress) { "Signature self-verification failed" }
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
