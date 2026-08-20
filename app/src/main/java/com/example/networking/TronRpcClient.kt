package com.example.networking

/**
 * Interface for interacting with the TRON Blockchain RPC.
 * Strict separation: This interface must NEVER be used or injected into the Cold module.
 */
interface TronRpcClient {
    suspend fun getBalance(address: String): Result<String>
    suspend fun broadcastTransaction(signedTxHex: String): Result<String>
}

class TronRpcClientImpl : TronRpcClient {
    override suspend fun getBalance(address: String): Result<String> {
        // In this phase, we do not have real API integration.
        // Rule: If real data is unavailable, return Unavailable status.
        return Result.failure(Exception("Unavailable"))
    }

    override suspend fun broadcastTransaction(signedTxHex: String): Result<String> {
        // Real broadcast logic will go here later.
        return Result.failure(Exception("Unknown Status"))
    }
}
