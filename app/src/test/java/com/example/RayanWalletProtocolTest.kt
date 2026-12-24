package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.cold.ColdWalletManager
import com.example.cold.OfflineSigner
import com.example.crypto.AmountMath
import com.example.crypto.HexUtils
import com.example.crypto.TronAddress
import com.example.crypto.TronCryptoUtils
import com.example.crypto.TronSigner
import com.example.dapp.DAppSecurityAnalyzer
import com.example.market.MarketAuthChallenge
import com.example.market.MarketAuthManager
import com.example.networking.TronNetwork
import com.example.qr.InMemoryReplayNonceStore
import com.example.qr.QrProtocol
import com.example.security.DefaultCryptoProvider
import com.example.security.LocalAuthManager
import com.example.security.SecureStorage
import com.example.walletcore.Bip39Generator
import com.example.walletcore.Trc20Action
import com.example.walletcore.TronBip44
import com.example.walletcore.TronContractKind
import com.example.walletcore.TronTransactionCodec
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigInteger

@RunWith(RobolectricTestRunner::class)
class RayanWalletProtocolTest {

    private lateinit var authManager: LocalAuthManager
    private lateinit var senderAddress: String
    private val recipientAddress = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
    private val nileUsdt = TronNetwork.NILE_TESTNET.verifiedUsdtContract

    @Before
    fun setup() {
        SecureStorage.cryptoProvider = TestCryptoProvider()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("wallet_security_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        authManager = LocalAuthManager(ctx)
        val mnemonic = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about".toCharArray()
        val seed = Bip39Generator.mnemonicToSeed(mnemonic)
        authManager.setTemporarySeed(seed)
        authManager.setupPin("123456")
        senderAddress = TronBip44.deriveAddress(seed, 0)
    }

    @After
    fun teardown() {
        SecureStorage.cryptoProvider = DefaultCryptoProvider
    }

    @Test
    fun `Replay nonce claim permits exactly one concurrent signer`() {
        val store = com.example.qr.InMemoryReplayNonceStore()
        val ready = CountDownLatch(24)
        val start = CountDownLatch(1)
        val winners = AtomicInteger(0)
        val workers = (0 until 24).map {
            Thread {
                ready.countDown()
                start.await()
                if (store.claim("nonce-unique-001", "txid-unique-001", System.currentTimeMillis())) {
                    winners.incrementAndGet()
                }
            }.apply { start() }
        }
        ready.await()
        start.countDown()
        workers.forEach { it.join() }
        assertEquals(1, winners.get())
    }
    @Test
    fun `Keccak256 matches official empty input vector`() {
        val hash = TronCryptoUtils.keccak256(ByteArray(0))
        assertEquals(
            "c5d2460186f7233c927e7db2dcc703c0e500b653ca82273b7bfad8045d85a470",
            HexUtils.bytesToHex(hash)
        )
    }

    @Test
    fun `Base58Check and TRON ABI address conversion round-trip`() {
        assertTrue(TronAddress.isValidBase58Address(recipientAddress))
        assertFalse(TronAddress.isValidBase58Address("INVALID_ADDRESS"))
        assertFalse(TronAddress.isValidBase58Address(recipientAddress.dropLast(1) + "1"))

        val hex = TronAddress.toHexAddress(recipientAddress)
        assertTrue(hex.startsWith("41") && hex.length == 42)
        assertEquals(recipientAddress, TronAddress.fromHexAddress(hex))

        val abiWord = TronAddress.toAbiAddressWord(recipientAddress)
        assertEquals(64, abiWord.length)
        assertEquals(recipientAddress, TronAddress.fromAbiAddressWord(abiWord))
    }

    @Test
    fun `AmountMath performs exact integer arithmetic and rejects invalid input`() {
        assertEquals(BigInteger("12345678"), AmountMath.parseToBaseUnits("12.345678", 6).getOrThrow())
        assertEquals("12.345678", AmountMath.formatFromBaseUnits(BigInteger("12345678"), 6))
        assertEquals("100", AmountMath.formatFromBaseUnits(BigInteger("100000000"), 6))

        assertTrue(AmountMath.parseToBaseUnits("-5", 6).isFailure)
        assertTrue(AmountMath.parseToBaseUnits("0", 6, allowZero = false).isFailure)
        assertTrue(AmountMath.parseToBaseUnits("1.1234567", 6).isFailure)
        assertTrue(AmountMath.parseToBaseUnits("1e5", 6).isFailure)
        assertTrue(AmountMath.isUnlimitedApproval(AmountMath.MAX_UINT256))
        assertFalse(AmountMath.isUnlimitedApproval(BigInteger.valueOf(100_000_000L)))
    }

    @Test
    fun `BIP39 24-word mnemonic generates and validates cleanly`() {
        val entropy = Bip39Generator.generateEntropy(256)
        val mnemonic = Bip39Generator.entropyToMnemonic(entropy)
        val words = String(mnemonic).split(" ")
        assertEquals(24, words.size)
        assertTrue(Bip39Generator.validateMnemonic(mnemonic))
    }

    @Test
    fun `TronTransactionCodec round-trips TRX and USDT TRC20 transactions`() {
        val now = System.currentTimeMillis()
        val rawTrx = TronTransactionCodec.encodeTrxTransferRawData(
            ownerBase58 = senderAddress,
            toBase58 = recipientAddress,
            amountSun = 2_500_000L,
            refBlockBytes = byteArrayOf(0x12, 0x34),
            refBlockHash = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8),
            timestampMillis = now,
            expirationMillis = now + 300_000L
        )
        val decodedTrx = TronTransactionCodec.decodeRawData(HexUtils.bytesToHex(rawTrx)).getOrThrow()
        assertEquals(TronContractKind.TRANSFER_CONTRACT, decodedTrx.contractKind)
        assertEquals(senderAddress, decodedTrx.ownerAddress)
        assertEquals(recipientAddress, decodedTrx.toAddress)
        assertEquals(BigInteger.valueOf(2_500_000L), decodedTrx.amountBaseUnits)

        val callData = TronTransactionCodec.encodeTrc20TransferCallData(recipientAddress, BigInteger("50000000"))
        val rawUsdt = TronTransactionCodec.encodeTriggerSmartContractRawData(
            ownerBase58 = senderAddress,
            contractBase58 = nileUsdt,
            callDataHex = callData,
            feeLimitSun = 40_000_000L,
            refBlockBytes = byteArrayOf(0x12, 0x34),
            refBlockHash = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8),
            timestampMillis = now,
            expirationMillis = now + 300_000L
        )
        val decodedUsdt = TronTransactionCodec.decodeRawData(HexUtils.bytesToHex(rawUsdt)).getOrThrow()
        assertEquals(TronContractKind.TRIGGER_SMART_CONTRACT, decodedUsdt.contractKind)
        assertEquals(Trc20Action.TRANSFER, decodedUsdt.trc20Action)
        assertEquals(nileUsdt, decodedUsdt.contractAddress)
        assertEquals(recipientAddress, decodedUsdt.toAddress)
        assertEquals(BigInteger("50000000"), decodedUsdt.amountBaseUnits)
    }

    @Test
    fun `Hot-Cold QR protocol enforces integrity, expiry, network, and replay protection`() {
        val now = System.currentTimeMillis()
        val callData = TronTransactionCodec.encodeTrc20TransferCallData(recipientAddress, BigInteger("1000000"))
        val rawHex = HexUtils.bytesToHex(
            TronTransactionCodec.encodeTriggerSmartContractRawData(
                ownerBase58 = senderAddress,
                contractBase58 = nileUsdt,
                callDataHex = callData,
                feeLimitSun = 40_000_000L,
                refBlockBytes = byteArrayOf(0x01, 0x02),
                refBlockHash = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8),
                timestampMillis = now,
                expirationMillis = now + 300_000L
            )
        )

        val unsignedQr = QrProtocol.encodeUnsignedEnvelope("nile", rawHex, nowMillis = now).getOrThrow()
        // Tampered payload fails
        assertTrue(QrProtocol.parseUnsignedEnvelope(unsignedQr.replace("nile", "mainnet"), "mainnet").isFailure)
        // Wrong network fails
        assertTrue(QrProtocol.parseUnsignedEnvelope(unsignedQr, "mainnet").isFailure)
        // Oversized payload fails
        assertTrue(QrProtocol.parseUnsignedEnvelope("x".repeat(QrProtocol.MAX_PAYLOAD_BYTES + 10), "nile").isFailure)

        val replayStore = InMemoryReplayNonceStore()
        val cold = ColdWalletManager(authManager, OfflineSigner(authManager), replayStore)
        val review = cold.parseUnsignedQrForConfirmation(unsignedQr, "nile", senderAddress).getOrThrow()
        val signedQr = cold.signConfirmedPackage(review, 0).getOrThrow()

        // Replay must be blocked
        assertTrue(cold.parseUnsignedQrForConfirmation(unsignedQr, "nile", senderAddress).isFailure)

        // Signed QR parses cleanly and signature recovers to senderAddress
        val parsedSigned = QrProtocol.parseSignedEnvelope(signedQr, "nile").getOrThrow()
        val recovered = TronSigner.recoverTronAddress(
            HexUtils.hexToBytes(parsedSigned.txIdHex),
            HexUtils.hexToBytes(parsedSigned.signatureHex)
        )
        assertEquals(senderAddress, recovered)
    }

    @Test
    fun `DAppSecurityAnalyzer catches network mismatch and unlimited approval`() {
        val now = System.currentTimeMillis()
        val approveData = TronTransactionCodec.encodeTrc20ApproveCallData(recipientAddress, AmountMath.MAX_UINT256)
        val rawHex = HexUtils.bytesToHex(
            TronTransactionCodec.encodeTriggerSmartContractRawData(
                ownerBase58 = senderAddress,
                contractBase58 = nileUsdt,
                callDataHex = approveData,
                feeLimitSun = 40_000_000L,
                refBlockBytes = byteArrayOf(0x01, 0x02),
                refBlockHash = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8),
                timestampMillis = now,
                expirationMillis = now + 300_000L
            )
        )
        val decoded = TronTransactionCodec.decodeRawData(rawHex).getOrThrow()
        val warnings = DAppSecurityAnalyzer.analyzeSigningRequest(decoded, TronNetwork.NILE_TESTNET, "mainnet")
        val codes = warnings.map { it.code }.toSet()
        assertTrue(codes.contains("NETWORK_MISMATCH"))
        assertTrue(codes.contains("UNLIMITED_APPROVAL"))
        assertTrue(DAppSecurityAnalyzer.validateDAppUrl("https://market.rayan.digital"))
        assertFalse(DAppSecurityAnalyzer.validateDAppUrl("http://insecure.example"))
    }

    @Test
    fun `MarketAuthManager enforces domain binding, single-use nonce, and signature recovery`() {
        val manager = MarketAuthManager(OfflineSigner(authManager))
        val now = System.currentTimeMillis()
        val badDomain = MarketAuthChallenge("evil.example", "0123456789abcdef", "nile", now, now + 60_000L, "Auth")
        assertTrue(manager.signChallengeAfterUserApproval(badDomain, "nile").isFailure)

        val valid = MarketAuthChallenge("market.rayan.digital", "fedcba9876543210", "nile", now, now + 60_000L, "Login")
        val signed = manager.signChallengeAfterUserApproval(valid, "nile", 0).getOrThrow()
        assertEquals(senderAddress, signed.address)

        // Single-use replay rejected
        assertTrue(manager.signChallengeAfterUserApproval(valid, "nile", 0).isFailure)
    }
}
