package com.example.ui.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.crypto.SecureMemory
import com.example.security.LocalAuthManager
import com.example.ui.components.NumericPinPad
import com.example.ui.components.PinDotsRow
import com.example.ui.components.SecurityNoticeBanner
import com.example.ui.components.VaultTopBar
import com.example.ui.i18n.LocalWalletStrings

@Composable
fun PinSetupScreen(
    authManager: LocalAuthManager,
    onPinSetupComplete: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    val firstPin = remember { CharArray(6) }
    val confirmPin = remember { CharArray(6) }
    var firstLen by remember { mutableIntStateOf(0) }
    var confirmLen by remember { mutableIntStateOf(0) }
    var isConfirmStep by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            SecureMemory.clear(firstPin)
            SecureMemory.clear(confirmPin)
        }
    }

    fun handleDigit(c: Char) {
        errorMessage = null
        if (!isConfirmStep) {
            if (firstLen < 6) {
                firstPin[firstLen] = c
                firstLen++
                if (firstLen == 6) {
                    isConfirmStep = true
                }
            }
        } else {
            if (confirmLen < 6) {
                confirmPin[confirmLen] = c
                confirmLen++
                if (confirmLen == 6) {
                    if (firstPin.contentEquals(confirmPin)) {
                        try {
                            authManager.setupPin(firstPin)
                            SecureMemory.clear(firstPin)
                            SecureMemory.clear(confirmPin)
                            onPinSetupComplete()
                        } catch (e: Exception) {
                            errorMessage = e.message ?: "Failed to save PIN"
                            SecureMemory.clear(firstPin)
                            SecureMemory.clear(confirmPin)
                            firstLen = 0
                            confirmLen = 0
                            isConfirmStep = false
                        }
                    } else {
                        errorMessage = s.pinMismatch
                        SecureMemory.clear(confirmPin)
                        confirmLen = 0
                    }
                }
            }
        }
    }

    fun handleBackspace() {
        errorMessage = null
        if (!isConfirmStep) {
            if (firstLen > 0) {
                firstLen--
                firstPin[firstLen] = '\u0000'
            }
        } else {
            if (confirmLen > 0) {
                confirmLen--
                confirmPin[confirmLen] = '\u0000'
            } else {
                isConfirmStep = false
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.pinSetupTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (isConfirmStep) s.pinConfirmSubtitle else s.pinSetupSubtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                PinDotsRow(
                    filledCount = if (isConfirmStep) confirmLen else firstLen,
                    totalLength = 6,
                    isError = errorMessage != null
                )
                errorMessage?.let {
                    Spacer(Modifier.height(8.dp))
                    SecurityNoticeBanner(text = it, isCritical = true)
                }
            }

            NumericPinPad(
                onDigit = ::handleDigit,
                onBackspace = ::handleBackspace
            )
        }
    }
}
