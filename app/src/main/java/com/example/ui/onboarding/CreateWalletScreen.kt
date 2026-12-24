package com.example.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.crypto.SecureMemory
import com.example.security.LocalAuthManager
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.MonoText
import com.example.ui.components.SecurityNoticeBanner
import com.example.ui.components.VaultTopBar
import com.example.ui.i18n.LocalWalletStrings
import com.example.walletcore.Bip39Generator

@Composable
fun CreateWalletScreen(
    authManager: LocalAuthManager,
    onContinueToVerify: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    var wordCount by remember { mutableIntStateOf(12) }
    var entropyBits by remember { mutableIntStateOf(128) }
    var mnemonicChars by remember { mutableStateOf<CharArray?>(null) }
    var displayWords by remember { mutableStateOf<List<String>>(emptyList()) }

    fun regenerate(bits: Int) {
        mnemonicChars?.let { SecureMemory.clear(it) }
        val entropy = Bip39Generator.generateEntropy(bits)
        val chars = Bip39Generator.entropyToMnemonic(entropy)
        SecureMemory.clear(entropy)
        mnemonicChars = chars
        displayWords = String(chars).split(" ")
    }

    LaunchedEffect(entropyBits) {
        regenerate(entropyBits)
    }

    DisposableEffect(Unit) {
        onDispose {
            mnemonicChars?.let { SecureMemory.clear(it) }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.recoveryPhraseTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = wordCount == 12,
                    onClick = {
                        wordCount = 12
                        entropyBits = 128
                    },
                    label = { Text(s.words12) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("select_12_words")
                )
                FilterChip(
                    selected = wordCount == 24,
                    onClick = {
                        wordCount = 24
                        entropyBits = 256
                    },
                    label = { Text(s.words24) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("select_24_words")
                )
            }

            SecurityNoticeBanner(text = s.recoveryWarning, isCritical = false)

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(displayWords) { idx, word ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            MonoText(
                                text = "${idx + 1}.",
                                color = MaterialTheme.colorScheme.primary,
                                fontSizeSp = 11
                            )
                            MonoText(
                                text = word,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSizeSp = 12
                            )
                        }
                    }
                }
            }

            GoldPrimaryButton(
                text = s.wroteItDown,
                modifier = Modifier.testTag("continue_to_verify_button"),
                onClick = {
                    val chars = mnemonicChars ?: return@GoldPrimaryButton
                    val seed = Bip39Generator.mnemonicToSeed(chars)
                    authManager.setTemporarySeed(seed)
                    authManager.setTemporaryMnemonic(chars)
                    SecureMemory.clear(seed)
                    onContinueToVerify()
                }
            )
        }
    }
}
