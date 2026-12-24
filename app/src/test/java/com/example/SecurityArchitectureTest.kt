package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.cold.ColdWalletManager
import com.example.cold.OfflineSigner
import com.example.hot.HotWalletManager
import com.example.hot.OnlineBalanceChecker
import com.example.networking.*
import com.example.security.CryptoProvider
import com.example.security.DefaultCryptoProvider
import com.example.security.KeystoreSecurityLevel
import com.example.security.LocalAuthManager
import com.example.security.DeviceSecurityReport
import com.example.security.IntrusionDetection
import com.example.security.ProductionSafety
import com.example.security.SecureStorage
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigInteger
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class TestCryptoProvider : CryptoProvider {
    private val key: SecretKey by lazy {
        val kg = KeyGenerator.getInstance("AES")
        kg.init(256)
        kg.generateKey()
    }

    override fun getKeystoreKey(): SecretKey = key
    override fun getSecurityLevel(): KeystoreSecurityLevel = KeystoreSecurityLevel.TEST_ONLY
}

@RunWith(RobolectricTestRunner::class)
class SecurityArchitectureTest {

    @Before
    fun setup() {
        SecureStorage.cryptoProvider = TestCryptoProvider()
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("wallet_security_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun teardown() {
        SecureStorage.cryptoProvider = DefaultCryptoProvider
    }

    @Test
    fun `Cold module classes have ZERO networking or hot wallet dependencies`() {
        val coldClasses = listOf(
            ColdWalletManager::class.java,
            OfflineSigner::class.java,
            com.example.cold.TransactionValidator::class.java
        )
        for (cls in coldClasses) {
            for (field in cls.declaredFields) {
                val typeName = field.type.name
                assertFalse("Forbidden networking field in ${cls.simpleName}: $typeName", typeName.contains("networking"))
                assertFalse("Forbidden hot field in ${cls.simpleName}: $typeName", typeName.contains(".hot."))
                assertFalse("Forbidden RPC/HTTP field in ${cls.simpleName}: $typeName", typeName.contains("Rpc") || typeName.contains("OkHttp"))
            }
        }
    }

    @Test
    fun `Locked state blocks Hot and Cold operations`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = LocalAuthManager(context)
        assertTrue(auth.isLocked.value)

        val stubRpc = StubRpcClient()
        val hot = HotWalletManager(auth, OnlineBalanceChecker(stubRpc), stubRpc)
        val cold = ColdWalletManager(auth, OfflineSigner(auth))

        assertTrue(hot.createUnsignedTrxTransfer(TronNetwork.NILE_TESTNET, "T1", "T2", 1_000_000L).isFailure)
        assertTrue(hot.exportUnsignedTxQr(TronNetwork.NILE_TESTNET, "00").isFailure)
        assertTrue(cold.parseUnsignedQrForConfirmation("{}", "nile").isFailure)
    }

    @Test
    fun `Persistent PIN Lockout prevents brute force across restarts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth1 = LocalAuthManager(context)
        auth1.setTemporarySeed(ByteArray(64) { 1 })
        auth1.setupPin("123456")

        repeat(5) {
            assertFalse(auth1.authenticate("000000"))
        }
        assertTrue(auth1.isLockedOut())
        assertEquals(5, auth1.getFailedAttempts())

        // Simulate process restart with new instance reading SharedPreferences
        val auth2 = LocalAuthManager(context)
        assertTrue(auth2.isLockedOut())
        assertEquals(5, auth2.getFailedAttempts())
        assertFalse(auth2.authenticate("123456"))
    }

    @Test
    fun `Session lock clears session seed safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = LocalAuthManager(context)
        auth.setTemporarySeed(ByteArray(64) { 7 })
        auth.setupPin("654321")

        assertTrue(auth.authenticate("654321"))
        assertFalse(auth.isLocked.value)
        assertNotNull(auth.getSessionSeed())

        auth.lockApp()
        assertTrue(auth.isLocked.value)
        assertNull(auth.getSessionSeed())
    }

    @Test
    fun `AEGIS gate failure locks the session and blocks transaction and message signing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = LocalAuthManager(context)
        auth.setTemporarySeed(ByteArray(64) { 4 })
        auth.setupPin("246810")
        assertFalse(auth.isLocked.value)

        val signer = OfflineSigner(auth) { Result.failure(SecurityException("test threat")) }
        assertTrue(signer.signDecodedTransaction("00").isFailure)
        assertTrue(auth.isLocked.value)
        assertNull(auth.getSessionSeed())
        assertTrue(signer.signChallenge("challenge".toByteArray()).isFailure)
    }

    @Test
    fun `Corrupted storage fails closed`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = LocalAuthManager(context)
        auth.setTemporarySeed(ByteArray(64) { 9 })
        auth.setupPin("112233")
        auth.lockApp()

        context.getSharedPreferences("wallet_security_prefs", Context.MODE_PRIVATE)
            .edit().putString("encrypted_seed", "corrupted_ciphertext_data").commit()

        assertFalse(auth.authenticate("112233"))
        assertNull(auth.getSessionSeed())
    }

    @Test
    fun `PIN change re-encrypts seed and mnemonic safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = LocalAuthManager(context)
        val mnemonic = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about".toCharArray()
        auth.setTemporarySeed(ByteArray(64) { 3 })
        auth.setTemporaryMnemonic(mnemonic)
        auth.setupPin("123456")

        assertTrue(auth.changePin("123456".toCharArray(), "654321".toCharArray()))
        auth.lockApp()
        assertFalse(auth.authenticate("123456"))
        assertTrue(auth.authenticate("654321"))
        val revealed = auth.revealMnemonic("654321".toCharArray())
        assertNotNull(revealed)
        assertTrue(String(revealed!!).startsWith("abandon"))
    }

    @Test
    fun `AEGIS denies signing on compromised device reports`() {
        fun report(rooted: Boolean = false, debugger: Boolean = false, emulator: Boolean = false, level: KeystoreSecurityLevel = KeystoreSecurityLevel.TEE_HARDWARE) =
            DeviceSecurityReport(rooted, debugger, false, emulator, level, emptyList())

        assertTrue(IntrusionDetection.isSigningAllowed(report()))
        assertTrue(IntrusionDetection.isSigningAllowed(report(level = KeystoreSecurityLevel.STRONGBOX)))
        assertFalse(IntrusionDetection.isSigningAllowed(report(rooted = true)))
        assertFalse(IntrusionDetection.isSigningAllowed(report(debugger = true)))
        assertFalse(IntrusionDetection.isSigningAllowed(report(emulator = true)))
        assertFalse(IntrusionDetection.isSigningAllowed(report(level = KeystoreSecurityLevel.SOFTWARE)))
        assertFalse(IntrusionDetection.isSigningAllowed(report(level = KeystoreSecurityLevel.UNKNOWN)))
        assertFalse(IntrusionDetection.isSigningAllowed(report(level = KeystoreSecurityLevel.TEST_ONLY)))
    }

    @Test
    fun `Production safety gates block Mainnet broadcast and Demo balances`() {
        assertFalse(ProductionSafety.isDemoBalanceEnabled)
        assertFalse(ProductionSafety.isLegacyInAppSigningEnabled)
        assertFalse(ProductionSafety.isDebugWalletEnabled)
        assertTrue(ProductionSafety.checkBroadcastAllowed(isMainnet = true).isFailure)
        assertTrue(ProductionSafety.checkBroadcastAllowed(isMainnet = false).isSuccess)
        assertTrue(ProductionSafety.checkEscrowExecutionAllowed().isFailure)
    }
}

class StubRpcClient : TronRpcClient {
    override suspend fun getAccountOverview(network: TronNetwork, address: String) =
        Result.failure<AccountOverview>(Exception("Unavailable"))
    override suspend fun getTrc20Balance(network: TronNetwork, address: String, contractAddress: String) =
        Result.success(BigInteger.ZERO)
    override suspend fun getLatestBlockRef(network: TronNetwork) =
        Result.failure<BlockRefInfo>(Exception("Unavailable"))
    override suspend fun getTransactionHistory(network: TronNetwork, address: String, limit: Int) =
        Result.success(emptyList<TronTxRecord>())
    override suspend fun getTransactionDetails(network: TronNetwork, txId: String) =
        Result.failure<TronTxRecord>(Exception("Unavailable"))
    override suspend fun estimateTransferFee(network: TronNetwork, fromAddress: String, toAddress: String, isUsdt: Boolean) =
        Result.failure<FeeEstimate>(Exception("Unavailable"))
    override suspend fun createUnsignedTrxTransfer(network: TronNetwork, fromAddress: String, toAddress: String, amountSun: Long) =
        Result.failure<String>(Exception("Unavailable"))
    override suspend fun createUnsignedTrc20Transfer(network: TronNetwork, fromAddress: String, toAddress: String, contractAddress: String, amountBaseUnits: BigInteger, feeLimitSun: Long) =
        Result.failure<String>(Exception("Unavailable"))
    override suspend fun inspectContract(network: TronNetwork, contractAddress: String) =
        Result.failure<ContractInspection>(Exception("Unavailable"))
    override suspend fun broadcastSignedTransaction(network: TronNetwork, txId: String, rawDataHex: String, signatureHex: String) =
        Result.failure<BroadcastOutcome>(Exception("Unavailable"))
}
