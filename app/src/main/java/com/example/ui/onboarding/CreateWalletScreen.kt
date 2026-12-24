package com.example.ui.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.walletcore.Bip39Generator
import com.example.crypto.SecureMemory
import java.util.Arrays

@Composable
fun CreateWalletScreen(navController: NavController) {
    var mnemonicWords by remember { mutableStateOf<List<String>?>(null) }
    var mnemonicChars by remember { mutableStateOf<CharArray?>(null) }
    var showVerify by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val entropy = Bip39Generator.generateEntropy(128)
        val generatedMnemonic = Bip39Generator.entropyToMnemonic(entropy)
        mnemonicChars = generatedMnemonic
        mnemonicWords = String(generatedMnemonic).split(" ")
        SecureMemory.clear(entropy)
    }

    if (showVerify && mnemonicWords != null && mnemonicChars != null) {
        VerifyBackupScreen(
            words = mnemonicWords!!,
            mnemonicChars = mnemonicChars!!,
            onVerified = {
                navController.navigate("pin_setup") {
                    popUpTo("onboarding") { inclusive = true }
                }
            },
            onBack = { showVerify = false }
        )
    } else {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Secret Recovery Phrase",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(16.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        text = "WARNING: This phrase is the ONLY way to recover your wallet. Do not share it with anyone. Write it down offline.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))

                mnemonicWords?.let { words ->
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(words) { index, word ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Text(
                                    text = "${index + 1}. $word",
                                    modifier = Modifier.padding(12.dp).fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                
                Button(
                    onClick = { showVerify = true },
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text("I've written it down")
                }
            }
        }
    }
}
