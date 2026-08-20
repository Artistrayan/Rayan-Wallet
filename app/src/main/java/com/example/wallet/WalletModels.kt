package com.example.wallet

/**
 * Represents the offline, highly secure wallet.
 */
data class ColdWallet(
    val address: String,
    val isLocked: Boolean
)

/**
 * Represents the online wallet for daily use.
 */
data class HotWallet(
    val address: String,
    val isLocked: Boolean
)

sealed class WalletState {
    object Locked : WalletState()
    data class Unlocked(val balance: String?) : WalletState()
    data class Error(val message: String) : WalletState()
}
