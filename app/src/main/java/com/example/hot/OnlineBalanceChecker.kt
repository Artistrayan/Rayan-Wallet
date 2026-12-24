package com.example.hot

import com.example.networking.AccountOverview
import com.example.networking.TronNetwork
import com.example.networking.TronRpcClient

/**
 * Online account balance & resource reader (Hot Wallet layer).
 * Returns honest errors when RPC is unreachable — never fabricates balances.
 */
class OnlineBalanceChecker(private val rpcClient: TronRpcClient) {

    suspend fun fetchAccountOverview(network: TronNetwork, address: String): Result<AccountOverview> {
        return rpcClient.getAccountOverview(network, address)
    }
}
