package com.example.qr

import com.example.crypto.HexUtils
import com.example.crypto.TronCryptoUtils
import com.example.walletcore.TronTransactionCodec
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

interface ReplayNonceStore {
    fun hasSeen(nonce: String, txId: String): Boolean
    fun markSeen(nonce: String, txId: String, timestampMillis: Long)

    /**
     * Atomically reserves a nonce/txID pair before signing. A failed signing attempt
     * intentionally consumes the request; callers must request a fresh envelope.
     */
    fun claim(nonce: String, txId: String, timestampMillis: Long): Boolean =
        synchronized(this) {
            if (hasSeen(nonce, txId)) false
            else {
                markSeen(nonce, txId, timestampMillis)
                true
            }
        }
}

class InMemoryReplayNonceStore : ReplayNonceStore {
    private val seenNonces = mutableSetOf<String>()
    private val seenTxIds = mutableSetOf<String>()

    @Synchronized
    override fun hasSeen(nonce: String, txId: String): Boolean {
        return seenNonces.contains(nonce) || seenTxIds.contains(txId.lowercase())
    }

    @Synchronized
    override fun markSeen(nonce: String, txId: String, timestampMillis: Long) {
        seenNonces.add(nonce)
        seenTxIds.add(txId.lowercase())
    }
}

data class UnsignedQrEnvelope(
    val version: String,
    val networkId: String,
    val txIdHex: String,
    val rawDataHex: String,
    val nonce: String,
    val issuedAtMillis: Long,
    val expiresAtMillis: Long,
    val checksumHex: String
)

data class SignedQrEnvelope(
    val version: String,
    val networkId: String,
    val txIdHex: String,
    val rawDataHex: String,
    val signatureHex: String,
    val signerAddress: String,
    val nonce: String,
    val issuedAtMillis: Long,
    val expiresAtMillis: Long,
    val checksumHex: String
)

/**
 * Versioned, integrity-protected, replay-resistant Hot <-> Cold QR exchange protocol.
 *
 * Security guarantees:
 * - Strict payload size limit (MAX_PAYLOAD_BYTES = 4096)
 * - Schema & version enforcement (RAYAN_QR_V2)
 * - Exact network/chain ID binding
 * - Recomputed SHA-256 txID verified against raw_data_hex
 * - Envelope SHA-256 integrity checksum
 * - Expiration window validation + persistent ReplayNonceStore support
 * - ZERO network imports
 */
object QrProtocol {
    const val PROTOCOL_VERSION = "RAYAN_QR_V2"
    const val KIND_UNSIGNED = "UNSIGNED_TX"
    const val KIND_SIGNED = "SIGNED_TX"
    const val MAX_PAYLOAD_BYTES = 4096
    const val DEFAULT_VALIDITY_MILLIS = 5 * 60 * 1000L
    const val MAX_CLOCK_SKEW_MILLIS = 60_000L

    fun encodeUnsignedEnvelope(
        networkId: String,
        rawDataHex: String,
        validityMillis: Long = DEFAULT_VALIDITY_MILLIS,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<String> {
        return try {
            val rawBytes = HexUtils.hexToBytes(rawDataHex)
            val txIdHex = TronTransactionCodec.computeTxId(rawBytes)
            val nonce = generateNonceHex()
            val expiresAt = nowMillis + validityMillis
            val canonical = "$PROTOCOL_VERSION|$KIND_UNSIGNED|$networkId|$txIdHex|$rawDataHex|$nonce|$nowMillis|$expiresAt"
            val checksum = HexUtils.bytesToHex(TronCryptoUtils.sha256(canonical.toByteArray(StandardCharsets.UTF_8)))
            val json = JSONObject()
                .put("v", PROTOCOL_VERSION)
                .put("t", KIND_UNSIGNED)
                .put("net", networkId)
                .put("txid", txIdHex)
                .put("raw", HexUtils.bytesToHex(rawBytes))
                .put("nonce", nonce)
                .put("iat", nowMillis)
                .put("exp", expiresAt)
                .put("chk", checksum)
            val encoded = json.toString()
            require(encoded.toByteArray(StandardCharsets.UTF_8).size <= MAX_PAYLOAD_BYTES) {
                "QR payload exceeds size limit"
            }
            Result.success(encoded)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to encode unsigned QR: ${e.message}"))
        }
    }

    fun parseUnsignedEnvelope(
        qrPayload: String,
        expectedNetworkId: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        replayStore: ReplayNonceStore? = null
    ): Result<UnsignedQrEnvelope> {
        return try {
            val trimmed = qrPayload.trim()
            require(trimmed.isNotEmpty()) { "Empty QR payload" }
            require(trimmed.toByteArray(StandardCharsets.UTF_8).size <= MAX_PAYLOAD_BYTES) {
                "QR payload exceeds maximum allowed size"
            }
            val json = JSONObject(trimmed)
            val version = json.getString("v")
            val kind = json.getString("t")
            require(version == PROTOCOL_VERSION) { "Unsupported QR protocol version: $version" }
            require(kind == KIND_UNSIGNED) { "Expected unsigned transaction QR" }

            val networkId = json.getString("net").trim()
            require(networkId.isNotEmpty()) { "Missing network ID" }
            if (expectedNetworkId != null && networkId != expectedNetworkId) {
                throw IllegalArgumentException("Network mismatch: expected $expectedNetworkId, got $networkId")
            }

            val txIdHex = json.getString("txid").lowercase()
            val rawDataHex = json.getString("raw").lowercase()
            val nonce = json.getString("nonce").lowercase()
            val issuedAt = json.getLong("iat")
            val expiresAt = json.getLong("exp")
            val checksum = json.getString("chk").lowercase()

            require(nonce.length in 16..64 && HexUtils.isValidHex(nonce)) { "Invalid nonce format" }
            require(issuedAt <= nowMillis + MAX_CLOCK_SKEW_MILLIS) { "QR timestamp is in the future" }
            require(expiresAt > nowMillis) { "QR transaction request has expired" }
            require(expiresAt >= issuedAt) { "Invalid expiration window" }

            val canonical = "$version|$kind|$networkId|$txIdHex|$rawDataHex|$nonce|$issuedAt|$expiresAt"
            val expectedChecksum = HexUtils.bytesToHex(
                TronCryptoUtils.sha256(canonical.toByteArray(StandardCharsets.UTF_8))
            )
            require(
                MessageDigest.isEqual(
                    checksum.toByteArray(StandardCharsets.UTF_8),
                    expectedChecksum.toByteArray(StandardCharsets.UTF_8)
                )
            ) { "QR integrity checksum mismatch" }

            val computedTxId = TronTransactionCodec.computeTxId(HexUtils.hexToBytes(rawDataHex))
            require(computedTxId.equals(txIdHex, ignoreCase = true)) {
                "txID does not match raw transaction bytes"
            }

            if (replayStore != null && replayStore.hasSeen(nonce, txIdHex)) {
                throw IllegalStateException("Replay detected: QR nonce or txID was already processed")
            }

            Result.success(
                UnsignedQrEnvelope(
                    version = version,
                    networkId = networkId,
                    txIdHex = txIdHex,
                    rawDataHex = rawDataHex,
                    nonce = nonce,
                    issuedAtMillis = issuedAt,
                    expiresAtMillis = expiresAt,
                    checksumHex = checksum
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun encodeSignedEnvelope(
        networkId: String,
        txIdHex: String,
        rawDataHex: String,
        signatureHex: String,
        signerAddress: String,
        nonce: String,
        issuedAtMillis: Long = System.currentTimeMillis(),
        expiresAtMillis: Long = issuedAtMillis + DEFAULT_VALIDITY_MILLIS
    ): Result<String> {
        return try {
            val cleanSig = signatureHex.lowercase()
            require(HexUtils.isValidHex(cleanSig) && cleanSig.length == 130) {
                "Signature must be 65 bytes hex"
            }
            val cleanTxId = txIdHex.lowercase()
            val cleanRaw = rawDataHex.lowercase()
            val canonical = "$PROTOCOL_VERSION|$KIND_SIGNED|$networkId|$cleanTxId|$cleanRaw|$cleanSig|$signerAddress|$nonce|$issuedAtMillis|$expiresAtMillis"
            val checksum = HexUtils.bytesToHex(TronCryptoUtils.sha256(canonical.toByteArray(StandardCharsets.UTF_8)))
            val json = JSONObject()
                .put("v", PROTOCOL_VERSION)
                .put("t", KIND_SIGNED)
                .put("net", networkId)
                .put("txid", cleanTxId)
                .put("raw", cleanRaw)
                .put("sig", cleanSig)
                .put("addr", signerAddress)
                .put("nonce", nonce)
                .put("iat", issuedAtMillis)
                .put("exp", expiresAtMillis)
                .put("chk", checksum)
            val encoded = json.toString()
            require(encoded.toByteArray(StandardCharsets.UTF_8).size <= MAX_PAYLOAD_BYTES) {
                "Signed QR payload exceeds size limit"
            }
            Result.success(encoded)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to encode signed QR: ${e.message}"))
        }
    }

    fun parseSignedEnvelope(
        qrPayload: String,
        expectedNetworkId: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<SignedQrEnvelope> {
        return try {
            val trimmed = qrPayload.trim()
            require(trimmed.isNotEmpty()) { "Empty signed QR payload" }
            require(trimmed.toByteArray(StandardCharsets.UTF_8).size <= MAX_PAYLOAD_BYTES) {
                "Signed QR exceeds maximum size"
            }
            val json = JSONObject(trimmed)
            val version = json.getString("v")
            val kind = json.getString("t")
            require(version == PROTOCOL_VERSION) { "Unsupported QR protocol version: $version" }
            require(kind == KIND_SIGNED) { "Expected signed transaction QR" }

            val networkId = json.getString("net").trim()
            if (expectedNetworkId != null && networkId != expectedNetworkId) {
                throw IllegalArgumentException("Network mismatch: expected $expectedNetworkId, got $networkId")
            }

            val txIdHex = json.getString("txid").lowercase()
            val rawDataHex = json.getString("raw").lowercase()
            val signatureHex = json.getString("sig").lowercase()
            val signerAddress = json.getString("addr")
            val nonce = json.getString("nonce").lowercase()
            val issuedAt = json.getLong("iat")
            val expiresAt = json.getLong("exp")
            val checksum = json.getString("chk").lowercase()

            require(expiresAt > nowMillis) { "Signed QR has expired" }
            val canonical = "$version|$kind|$networkId|$txIdHex|$rawDataHex|$signatureHex|$signerAddress|$nonce|$issuedAt|$expiresAt"
            val expectedChecksum = HexUtils.bytesToHex(
                TronCryptoUtils.sha256(canonical.toByteArray(StandardCharsets.UTF_8))
            )
            require(
                MessageDigest.isEqual(
                    checksum.toByteArray(StandardCharsets.UTF_8),
                    expectedChecksum.toByteArray(StandardCharsets.UTF_8)
                )
            ) { "Signed QR integrity checksum mismatch" }

            val computedTxId = TronTransactionCodec.computeTxId(HexUtils.hexToBytes(rawDataHex))
            require(computedTxId.equals(txIdHex, ignoreCase = true)) {
                "Signed QR txID does not match raw bytes"
            }

            Result.success(
                SignedQrEnvelope(
                    version = version,
                    networkId = networkId,
                    txIdHex = txIdHex,
                    rawDataHex = rawDataHex,
                    signatureHex = signatureHex,
                    signerAddress = signerAddress,
                    nonce = nonce,
                    issuedAtMillis = issuedAt,
                    expiresAtMillis = expiresAt,
                    checksumHex = checksum
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun generateNonceHex(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return HexUtils.bytesToHex(bytes)
    }
}
