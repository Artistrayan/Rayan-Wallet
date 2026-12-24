package com.example.ui.onboarding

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
import com.example.ui.components.VaultCard
import com.example.ui.components.VaultTopBar
import com.example.ui.i18n.LocalWalletStrings
import com.example.walletcore.Bip39Wordlist
import kotlin.random.Random

@Composable
fun VerifyBackupScreen(
    authManager: LocalAuthManager,
    onVerified: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    val stagedWords = remember {
        val chars = authManager.getTemporaryMnemonic()
        val list = if (chars != null) {
            val res = String(chars).trim().split(Regex("\\s+"))
            SecureMemory.clear(chars)
            res
        } else emptyList()
        list
    }

    val challengeIndices = remember(stagedWords) {
        if (stagedWords.size >= 12) {
            stagedWords.indices.shuffled(Random(System.nanoTime())).take(3).sorted()
        } else emptyList()
    }

    val optionsByIndex = remember(challengeIndices, stagedWords) {
        challengeIndices.associateWith { targetIdx ->
            val correct = stagedWords[targetIdx]
            val decoys = mutableSetOf<String>()
            while (decoys.size < 3) {
                val candidate = Bip39Wordlist.ENGLISH[Random.nextInt(Bip39Wordlist.ENGLISH.size)]
                if (candidate != correct) decoys.add(candidate)
            }
            (decoys + correct).shuffled()
        }
    }

    val selections = remember { mutableStateMapOf<Int, String>() }
    var showError by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.verifyBackupTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = s.verifyBackupDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (showError) {
                SecurityNoticeBanner(
                    text = if (s.isPersian) "انتخاب‌ها صحیح نیستند. لطفاً دوباره بررسی کنید." else "One or more selected words do not match your recovery phrase.",
                    isCritical = true
                )
            }

            challengeIndices.forEach { idx ->
                val options = optionsByIndex[idx].orEmpty()
                VaultCard {
                    Text(
                        text = if (s.isPersian) "کلمه شماره ${idx + 1}" else "Word #${idx + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        options.take(2).forEach { word ->
                            FilterChip(
                                selected = selections[idx] == word,
                                onClick = {
                                    selections[idx] = word
                                    showError = false
                                },
                                label = { Text(word, maxLines = 1) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        options.drop(2).forEach { word ->
                            FilterChip(
                                selected = selections[idx] == word,
                                onClick = {
                                    selections[idx] = word
                                    showError = false
                                },
                                label = { Text(word, maxLines = 1) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            GoldPrimaryButton(
                text = s.confirmBtn,
                enabled = challengeIndices.isNotEmpty() && selections.size == challengeIndices.size,
                modifier = Modifier.testTag("verify_backup_confirm_button"),
                onClick = {
                    val allMatch = challengeIndices.all { idx -> selections[idx] == stagedWords[idx] }
                    if (allMatch) {
                        authManager.setBackupVerified(true)
                        onVerified()
                    } else {
                        showError = true
                    }
                }
            )
        }
    }
}
