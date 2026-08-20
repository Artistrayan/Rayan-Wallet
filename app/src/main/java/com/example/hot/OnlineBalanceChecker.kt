package com.example.hot

import com.example.networking.TronRpcClient

/**
 * Handles online operations like fetching balances.
 */
class OnlineBalanceChecker(private val rpcClient: TronRpcClient) {
    
    suspend fun checkBalance(address: String): String {
        val result = rpcClient.getBalance(address)
        return result.getOrElse { "Unavailable" }
    }
}
