package com.example.security

/**
 * Production Safety Gate.
 * Enforces disabled states for Mainnet and Real transfers until Phase 4 is verified.
 */
object ProductionSafety {
    const val isMainnetEnabled = false
    const val isRealTransferEnabled = false
    const val isDebugWalletEnabled = false
    const val isDemoBalanceEnabled = false

    fun checkSafetyForBroadcast() {
        if (!isMainnetEnabled) {
            throw IllegalStateException("Mainnet broadcast is currently disabled for security reasons.")
        }
        if (!isRealTransferEnabled) {
            throw IllegalStateException("Real transfers are currently disabled for security reasons.")
        }
    }
}
