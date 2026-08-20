package com.example.cold

/**
 * Handles offline transaction signing.
 * CRITICAL RULE: This class MUST NEVER import or use anything from com.example.networking.
 */
class OfflineSigner {
    
    fun signTransaction(unsignedTxData: String): Result<String> {
        // Here we would use the Android Keystore to sign the transaction.
        // It requires user authentication (Biometrics) to succeed.
        
        // Return failure by default until real implementation is added.
        return Result.failure(Exception("Signing not implemented yet"))
    }
}
