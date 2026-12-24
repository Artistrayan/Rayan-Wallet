package com.rayan.vault

import com.example.crypto.HexUtils
import com.example.qr.UnsignedQrEnvelope
import com.example.walletcore.DecodedTronTransaction
import com.example.walletcore.TronContractKind
import com.example.walletcore.Trc20Action
import com.example.walletcore.TronTransactionCodec
import java.math.BigInteger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPolicyTest {
    private val owner = "T9yD14Nj9j7xAB4dbGeiX9h8unkKHxuWwb"
    private val recipient = VaultTransactionPolicy.NILE_USDT_CONTRACT

    @Test
    fun onlyNileIsEnabledForInitialVaultSigning() {
        assertTrue(VaultTransactionPolicy.isSupportedNetwork("nile"))
        assertFalse(VaultTransactionPolicy.isSupportedNetwork("mainnet"))
        assertFalse(VaultTransactionPolicy.isSupportedNetwork("shasta"))
        assertFalse(VaultTransactionPolicy.MAINNET_SIGNING_ENABLED)
    }

    @Test
    fun validNileUsdtTransferPassesIndependentPolicy() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now)
        val result = VaultTransactionPolicy.validate(envelope, transaction(envelope, now), owner, now)
        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().asset == "USDT")
    }

    @Test
    fun mainnetLabelIsRejected() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now, network = "mainnet")
        assertFalse(VaultTransactionPolicy.validate(envelope, transaction(envelope, now), owner, now).isSuccess)
    }

    @Test
    fun unknownContractIsRejected() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now)
        val tx = transaction(envelope, now, contract = owner)
        assertFalse(VaultTransactionPolicy.validate(envelope, tx, owner, now).isSuccess)
    }

    @Test
    fun approvalCallIsRejected() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now)
        val tx = transaction(envelope, now, action = Trc20Action.APPROVE)
        assertFalse(VaultTransactionPolicy.validate(envelope, tx, owner, now).isSuccess)
    }

    @Test
    fun excessiveFeeLimitIsRejected() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now)
        val tx = transaction(envelope, now, fee = BigInteger.valueOf(VaultTransactionPolicy.MAX_FEE_LIMIT_SUN + 1))
        assertFalse(VaultTransactionPolicy.validate(envelope, tx, owner, now).isSuccess)
    }

    @Test
    fun wrongOwnerIsRejected() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now)
        assertFalse(VaultTransactionPolicy.validate(envelope, transaction(envelope, now), recipient, now).isSuccess)
    }

    @Test
    fun expiredEnvelopeIsRejected() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now, expires = now - 1)
        assertFalse(VaultTransactionPolicy.validate(envelope, transaction(envelope, now), owner, now).isSuccess)
    }

    @Test
    fun decodedTransactionIdMustMatchEnvelope() {
        val now = System.currentTimeMillis()
        val envelope = envelope(now)
        val tx = transaction(envelope, now).copy(txIdHex = "f".repeat(64))
        assertFalse(VaultTransactionPolicy.validate(envelope, tx, owner, now).isSuccess)
    }

    private fun envelope(
        now: Long,
        network: String = "nile",
        expires: Long = now + 60_000L
    ): UnsignedQrEnvelope {
        val rawData = byteArrayOf(0)
        return UnsignedQrEnvelope(
            version = "RAYAN_QR_V2",
            networkId = network,
            txIdHex = TronTransactionCodec.computeTxId(rawData),
            rawDataHex = HexUtils.bytesToHex(rawData),
            nonce = "a".repeat(32),
            issuedAtMillis = now,
            expiresAtMillis = expires,
            checksumHex = "00"
        )
    }

    private fun transaction(
        envelope: UnsignedQrEnvelope,
        now: Long,
        contract: String = VaultTransactionPolicy.NILE_USDT_CONTRACT,
        action: Trc20Action? = Trc20Action.TRANSFER,
        fee: BigInteger = BigInteger.valueOf(40_000_000L)
    ) = DecodedTronTransaction(
        txIdHex = envelope.txIdHex,
        contractKind = TronContractKind.TRIGGER_SMART_CONTRACT,
        ownerAddress = owner,
        toAddress = recipient,
        contractAddress = contract,
        callValueSun = BigInteger.ZERO,
        amountBaseUnits = BigInteger.valueOf(1_000_000L),
        trc20Action = action,
        feeLimitSun = fee,
        expirationMillis = now + 60_000L,
        timestampMillis = now,
        refBlockBytesHex = "0001",
        refBlockHashHex = "0000000000000001",
        rawDataHex = envelope.rawDataHex,
        callDataHex = null,
        memoUtf8 = null
    )
}
