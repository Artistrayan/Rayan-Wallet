package com.example.dapp

import com.example.networking.TronNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WalletConnectChainIdTest {

    @Test
    fun `Nile uses the official TRON CAIP-2 chain id`() {
        assertEquals("tron:0x94a9059e", RayanWalletConnect.chainId(TronNetwork.NILE_TESTNET))
        assertEquals(TronNetwork.NILE_TESTNET.id, RayanWalletConnect.networkId("tron:0x94a9059e"))
    }

    @Test
    fun `mainnet and Shasta chain ids remain distinct`() {
        assertEquals("tron:0x2b6653dc", RayanWalletConnect.chainId(TronNetwork.MAINNET))
        assertEquals("tron:0xcd8690dc", RayanWalletConnect.chainId(TronNetwork.SHASTA_TESTNET))
        assertEquals(TronNetwork.MAINNET.id, RayanWalletConnect.networkId("tron:0x2b6653dc"))
        assertEquals(TronNetwork.SHASTA_TESTNET.id, RayanWalletConnect.networkId("tron:0xcd8690dc"))
    }

    @Test
    fun `unknown chain ids are rejected`() {
        assertNull(RayanWalletConnect.networkId("tron:0xdeadbeef"))
    }
}
