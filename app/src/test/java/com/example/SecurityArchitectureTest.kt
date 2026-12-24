package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.cold.ColdWalletManager
import com.example.hot.HotWalletManager
import com.example.qr.QrProtocol
import com.example.security.LocalAuthManager
import com.example.networking.TronRpcClient
import com.example.security.CryptoProvider
import com.example.security.SecureStorage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.reflect.full.memberFunctions
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.javaType

class TestCryptoProvider : CryptoProvider {
    private val key: SecretKey by lazy {
        val keyGenerator = KeyGenerator.getInstance("AES")
        keyGenerator.init(256)
        keyGenerator.generateKey()
    }
    
    override fun getKeystoreKey(): SecretKey {
        return key
    }
}

@RunWith(RobolectricTestRunner::class)
class SecurityArchitectureTest {

    @Before
    fun setup() {
        SecureStorage.cryptoProvider = TestCryptoProvider()
    }

    @After
    fun teardown() {
        SecureStorage.cryptoProvider = com.example.security.DefaultCryptoProvider
    }

    @Test
    fun `ColdWalletManager has NO networking dependencies`() {
        // Assert that ColdWalletManager does not import or use TronRpcClient or anything from networking
        val coldWalletClass = com.example.cold.ColdWalletManager::class.java
        
        // Check fields
        val fields = coldWalletClass.declaredFields
        for (field in fields) {
            val typeName = field.type.name
            assertFalse(
                "Cold Wallet must not contain networking dependencies. Found: $typeName", 
                typeName.contains("networking")
            )
            assertFalse(
                "Cold Wallet must not contain RPC clients. Found: $typeName",
                typeName.contains("Rpc") || typeName.contains("Http")
            )
        }
    }

    @Test
    fun `Locked state prevents sensitive operations in Hot Wallet`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val authManager = LocalAuthManager(context)
        // Default is locked
        assertTrue(authManager.isLocked.value)

        val hotWallet = HotWalletManager(authManager, com.example.hot.OnlineBalanceChecker(MockRpcClient()), MockRpcClient())
        
        val result = hotWallet.createUnsignedTxQr("addr", "100")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("locked") == true)
    }

    @Test
    fun `Locked state prevents sensitive operations in Cold Wallet`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val authManager = LocalAuthManager(context)
        val coldWallet = ColdWalletManager(authManager, com.example.cold.OfflineSigner())
        
        val result = coldWallet.parseUnsignedQrForConfirmation("dummy_data")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("locked") == true)
    }

    @Test
    fun `Persistent PIN Lockout prevents brute force across restarts`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val authManager1 = LocalAuthManager(context)
        
        // Setup a temporary seed and PIN
        val dummySeed = ByteArray(64) { 1 }
        authManager1.setTemporarySeed(dummySeed)
        authManager1.setupPin("123456")
        
        // Perform 5 wrong attempts
        for (i in 1..5) {
            val success = authManager1.authenticate("000000")
            assertFalse("Authentication should fail with wrong PIN", success)
        }
        
        // Check lockout status
        assertTrue("Auth manager should be locked out", authManager1.isLockedOut())
        assertTrue("Failed attempts should be 5", authManager1.getFailedAttempts() >= 5)
        
        // Simulate App Restart / Force Stop by creating a new instance
        val authManager2 = LocalAuthManager(context)
        assertTrue("Lockout must persist across restart", authManager2.isLockedOut())
        assertEquals("Failed attempts counter must persist across restart", 5, authManager2.getFailedAttempts())
        
        // Even with correct PIN, authentication must be blocked during active lockout
        val attemptDuringLockout = authManager2.authenticate("123456")
        assertFalse("Authentication must be blocked during active lockout", attemptDuringLockout)
    }

    @Test
    fun `Session lock clears session seed safely`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val authManager = LocalAuthManager(context)
        
        val dummySeed = ByteArray(64) { 7 }
        authManager.setTemporarySeed(dummySeed)
        authManager.setupPin("654321")
        
        val authenticated = authManager.authenticate("654321")
        assertTrue("Authentication should succeed with correct PIN", authenticated)
        assertFalse("App should be unlocked", authManager.isLocked.value)
        org.junit.Assert.assertNotNull(authManager.getSessionSeed())
        
        // Lock app
        authManager.lockApp()
        assertTrue("App should be locked", authManager.isLocked.value)
        org.junit.Assert.assertNull("Session seed must be null after locking", authManager.getSessionSeed())
    }

    @Test
    fun `Corrupted storage fails closed`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val authManager = LocalAuthManager(context)
        
        val dummySeed = ByteArray(64) { 9 }
        authManager.setTemporarySeed(dummySeed)
        authManager.setupPin("112233")
        authManager.lockApp()
        
        // Corrupt encrypted seed in storage
        val prefs = context.getSharedPreferences("wallet_security_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("encrypted_seed", "corrupted_ciphertext_data").commit()
        
        val success = authManager.authenticate("112233")
        assertFalse("Authentication must fail-closed on corrupted ciphertext", success)
        org.junit.Assert.assertNull("Session seed must remain null on decryption failure", authManager.getSessionSeed())
    }
}

// Mock ONLY for testing, NEVER in production
class MockRpcClient : TronRpcClient {
    override suspend fun getBalance(address: String): Result<String> = Result.success("0")
    override suspend fun broadcastTransaction(signedTxHex: String): Result<String> = Result.success("Success")
}
