package com.example

import com.example.cold.ColdWalletManager
import com.example.hot.HotWalletManager
import com.example.qr.QrProtocol
import com.example.security.LocalAuthManager
import com.example.networking.TronRpcClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.reflect.full.memberFunctions
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.javaType

class SecurityArchitectureTest {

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
        val authManager = LocalAuthManager()
        // Default is locked
        assertTrue(authManager.isLocked.value)

        val hotWallet = HotWalletManager(authManager, com.example.hot.OnlineBalanceChecker(MockRpcClient()), MockRpcClient())
        
        val result = hotWallet.createUnsignedTxQr("addr", "100")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("locked") == true)
    }

    @Test
    fun `Locked state prevents sensitive operations in Cold Wallet`() {
        val authManager = LocalAuthManager()
        val coldWallet = ColdWalletManager(authManager, com.example.cold.OfflineSigner())
        
        val result = coldWallet.processUnsignedQr("dummy_data")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("locked") == true)
    }
}

// Mock ONLY for testing, NEVER in production
class MockRpcClient : TronRpcClient {
    override suspend fun getBalance(address: String): Result<String> = Result.success("0")
    override suspend fun broadcastTransaction(signedTxHex: String): Result<String> = Result.success("Success")
}
