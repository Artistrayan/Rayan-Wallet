package com.example.wallet

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    ENGLISH("en", false),
    PERSIAN("fa", true);

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
    }
}

enum class WalletOperationMode {
    HOT_ONLINE,
    COLD_OFFLINE
}

data class WalletAccount(
    val id: Long,
    val name: String,
    val derivationIndex: Int,
    val address: String,
    val isActive: Boolean,
    val createdAtMillis: Long,
    val isWatchOnly: Boolean = false
)

data class ColdWallet(
    val address: String,
    val isLocked: Boolean
)

data class HotWallet(
    val address: String,
    val isLocked: Boolean
)

sealed class WalletState {
    data object Locked : WalletState()
    data class Unlocked(val address: String) : WalletState()
    data class Error(val message: String) : WalletState()
}
