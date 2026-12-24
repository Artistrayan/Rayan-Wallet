package com.example.security

/**
 * Production Release Safety Gates.
 *
 * Non-custodial financial safety policy:
 * - Mainnet broadcasting and real Escrow transactions remain disabled by default
 *   until formal security review, live testnet verification, and contract audit pass.
 * - Demo/fabricated balances and debug wallets are permanently disabled.
 */
object ProductionSafety {
    const val isLegacyInAppSigningEnabled = false
    const val isMainnetBroadcastEnabled = false
    const val isMainnetSigningEnabled = false
    const val isRealEscrowEnabled = false
    const val isDebugWalletEnabled = false
    const val isDemoBalanceEnabled = false

    fun checkBroadcastAllowed(isMainnet: Boolean): Result<Unit> {
        if (isMainnet && !isMainnetBroadcastEnabled) {
            return Result.failure(
                IllegalStateException(
                    "Mainnet broadcast is gated pending release verification. Switch to Nile Testnet."
                )
            )
        }
        return Result.success(Unit)
    }

    fun checkEscrowExecutionAllowed(): Result<Unit> {
        if (!isRealEscrowEnabled) {
            return Result.failure(
                IllegalStateException(
                    "Live escrow transactions are gated until the audited Escrow contract is deployed and verified."
                )
            )
        }
        return Result.success(Unit)
    }
}
