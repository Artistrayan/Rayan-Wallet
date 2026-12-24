package com.example.ui.onboarding

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.crypto.SecureMemory
import com.example.security.LocalAuthManager
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.SecurityNoticeBanner
import com.example.ui.components.VaultTopBar
import com.example.ui.i18n.LocalWalletStrings
import com.example.walletcore.Bip39Generator

@Composable
fun RestoreWalletScreen(
    authManager: LocalAuthManager,
    onRestored: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    var inputText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val currentLastWord = remember(inputText) {
        if (inputText.endsWith(" ")) "" else inputText.substringAfterLast(" ").trim()
    }
    val suggestions = remember(currentLastWord) {
        if (currentLastWord.length >= 2) Bip39Generator.suggestWords(currentLastWord, 5) else emptyList()
    }
    val wordCount = remember(inputText) {
        inputText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.restoreWallet, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = s.restoreSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = inputText,
                onValueChange = {
                    inputText = it.lowercase()
                    errorMessage = null
                },
                label = { Text(if (s.isPersian) "عبارت بازیابی ($wordCount کلمه)" else "Recovery Phrase ($wordCount words)") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp)
                    .testTag("restore_mnemonic_input"),
                maxLines = 6,
                isError = errorMessage != null
            )

            if (suggestions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestions.forEach { suggestion ->
                        AssistChip(
                            onClick = {
                                val prefix = inputText.substringBeforeLast(" ", missingDelimiterValue = "")
                                inputText = if (prefix.isEmpty() || !inputText.contains(" ")) {
                                    "$suggestion "
                                } else {
                                    "$prefix $suggestion "
                                }
                            },
                            label = { Text(suggestion) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            errorMessage?.let {
                SecurityNoticeBanner(text = it, isCritical = true)
            }

            GoldPrimaryButton(
                text = s.continueBtn,
                enabled = wordCount in listOf(12, 15, 18, 21, 24),
                modifier = Modifier.testTag("restore_confirm_button"),
                onClick = {
                    val chars = inputText.trim().toCharArray()
                    try {
                        if (!Bip39Generator.validateMnemonic(chars)) {
                            errorMessage = s.invalidMnemonicError
                        } else {
                            val seed = Bip39Generator.mnemonicToSeed(chars)
                            authManager.setTemporarySeed(seed)
                            authManager.setTemporaryMnemonic(chars)
                            authManager.setBackupVerified(true)
                            SecureMemory.clear(seed)
                            inputText = ""
                            onRestored()
                        }
                    } finally {
                        SecureMemory.clear(chars)
                    }
                }
            )
        }
    }
}
