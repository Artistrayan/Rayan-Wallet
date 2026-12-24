package com.example.ui.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.walletcore.Bip39Generator
import com.example.security.LocalAuthManager
import com.example.crypto.SecureMemory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerifyBackupScreen(
    words: List<String>,
    mnemonicChars: CharArray,
    onVerified: () -> Unit,
    onBack: () -> Unit
) {
    val wordToVerifyIndex = 3 // 4th word (0-indexed)
    var inputWord by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    
    val context = LocalContext.current
    val authManager = remember { LocalAuthManager(context) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Verify Backup",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "To ensure you have written down the recovery phrase correctly, please enter word #${wordToVerifyIndex + 1}.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(32.dp))
            
            OutlinedTextField(
                value = inputWord,
                onValueChange = { 
                    inputWord = it
                    showError = false 
                },
                label = { Text("Word #${wordToVerifyIndex + 1}") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                isError = showError
            )
            
            if (showError) {
                Text(
                    text = "Incorrect word. Please try again.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.Start).padding(top = 4.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Button(
                onClick = {
                    if (inputWord.trim().equals(words[wordToVerifyIndex], ignoreCase = true)) {
                        val seed = Bip39Generator.mnemonicToSeed(mnemonicChars)
                        authManager.setTemporarySeed(seed)
                        SecureMemory.clear(mnemonicChars)
                        onVerified()
                    } else {
                        showError = true
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Verify")
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            TextButton(onClick = onBack) {
                Text("Back to Recovery Phrase")
            }
        }
    }
}
