package com.example.ui.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.walletcore.Bip39Generator
import com.example.security.LocalAuthManager
import com.example.crypto.SecureMemory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestoreWalletScreen(navController: NavController) {
    var mnemonicInput by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    
    val context = LocalContext.current
    val authManager = remember { LocalAuthManager(context) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Restore Wallet",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "Enter your Secret Recovery Phrase to restore your wallet.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(32.dp))
            
            OutlinedTextField(
                value = mnemonicInput,
                onValueChange = { 
                    mnemonicInput = it
                    showError = false 
                },
                label = { Text("Recovery Phrase (12-24 words)") },
                modifier = Modifier.fillMaxWidth().height(150.dp),
                isError = showError,
                maxLines = 5
            )
            
            if (showError) {
                Text(
                    text = "Invalid recovery phrase. Please check your spelling.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.Start).padding(top = 4.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Button(
                onClick = {
                    val chars = mnemonicInput.trim().toCharArray()
                    if (Bip39Generator.validateMnemonic(chars)) {
                        val seed = Bip39Generator.mnemonicToSeed(chars)
                        authManager.setTemporarySeed(seed)
                        SecureMemory.clear(chars)
                        // Clear input from memory
                        mnemonicInput = ""
                        navController.navigate("pin_setup") {
                            popUpTo("onboarding") { inclusive = true }
                        }
                    } else {
                        showError = true
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Restore")
            }
        }
    }
}
