package com.rayan.vault

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPolicyTest {
    @Test
    fun onlyNileIsEnabledForInitialVaultSigning() {
        assertTrue(VaultTransactionPolicy.isSupportedNetwork("nile"))
        assertFalse(VaultTransactionPolicy.isSupportedNetwork("mainnet"))
        assertFalse(VaultTransactionPolicy.isSupportedNetwork("shasta"))
        assertFalse(VaultTransactionPolicy.MAINNET_SIGNING_ENABLED)
    }
}
