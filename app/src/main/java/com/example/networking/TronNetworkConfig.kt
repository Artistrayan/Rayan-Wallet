package com.example.networking

import com.example.security.ProductionSafety

object TronNetworkConfig {
    
    // Mainnet USDT TRC20 Contract Address: TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t
    // Nile Testnet USDT Contract Address: TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf (Example Nile dummy USDT)
    
    val usdtContractAddress: String
        get() = if (ProductionSafety.isMainnetEnabled) {
            "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
        } else {
            "TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf" // Nile Testnet
        }
        
    val rpcUrl: String
        get() = if (ProductionSafety.isMainnetEnabled) {
            "https://api.trongrid.io"
        } else {
            "https://nile.trongrid.io"
        }
}
