package com.example.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.crypto.SecureMemory
import com.example.security.BiometricAvailability
import com.example.security.BiometricHelper
import com.example.security.LocalAuthManager
import com.example.ui.components.NumericPinPad
import com.example.ui.components.PinDotsRow
import com.example.ui.components.SecurityNoticeBanner
import com.example.ui.i18n.LocalWalletStrings
import kotlinx.coroutines.delay

@Composable
fun PinLoginScreen(
    authManager: LocalAuthManager,
    onAuthenticated: () -> Unit
) {
    val s = LocalWalletStrings.current
    val context = LocalContext.current
    val pinBuffer = remember { CharArray(6) }
    var pinLen by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lockoutMillis by remember { mutableLongStateOf(authManager.getLockoutRemainingMillis()) }

    val biometricEnabled by authManager.biometricEnabled.collectAsState()
    val canUseBiometric = remember(biometricEnabled) {
        biometricEnabled &&
            authManager.getBiometricWrappedSeed() != null &&
            BiometricHelper.checkAvailability(context) == BiometricAvailability.AVAILABLE
    }

    LaunchedEffect(lockoutMillis) {
        while (lockoutMillis > 0L) {
            delay(1000L)
            lockoutMillis = authManager.getLockoutRemainingMillis()
        }
    }

    DisposableEffect(Unit) {
        onDispose { SecureMemory.clear(pinBuffer) }
    }

    fun triggerBiometric() {
        val activity = context as? FragmentActivity ?: return
        val wrapped = authManager.getBiometricWrappedSeed() ?: return
        BiometricHelper.unlockWithBiometrics(
            activity = activity,
            title = s.unlockTitle,
            subtitle = s.appName,
            cancelText = s.cancelBtn,
            wrappedBase64 = wrapped,
            onSuccess = { decryptedSeed ->
                authManager.unlockWithDecryptedBiometricSeed(decryptedSeed)
                SecureMemory.clear(decryptedSeed)
                onAuthenticated()
            },
            onError = { msg -> errorMessage = msg }
        )
    }

    fun handleDigit(c: Char) {
        if (lockoutMillis > 0L) return
        errorMessage = null
        if (pinLen < 6) {
            pinBuffer[pinLen] = c
            pinLen++
            if (pinLen == 6) {
                val ok = authManager.authenticate(pinBuffer)
                SecureMemory.clear(pinBuffer)
                pinLen = 0
                if (ok) {
                    onAuthenticated()
                } else {
                    lockoutMillis = authManager.getLockoutRemainingMillis()
                    if (lockoutMillis <= 0L) {
                        val remaining = (LocalAuthManager.MAX_FAILED_ATTEMPTS - authManager.getFailedAttempts()).coerceAtLeast(0)
                        errorMessage = "${s.wrongPin} $remaining"
                    }
                }
            }
        }
    }

    fun handleBackspace() {
        if (pinLen > 0) {
            pinLen--
            pinBuffer[pinLen] = '\u0000'
            errorMessage = null
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(top = 24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = s.unlockTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = s.enterPin,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                PinDotsRow(
                    filledCount = pinLen,
                    totalLength = 6,
                    isError = errorMessage != null || lockoutMillis > 0L
                )
                if (lockoutMillis > 0L) {
                    val secs = ((lockoutMillis + 999L) / 1000L)
                    SecurityNoticeBanner(
                        text = "${s.lockedOutPrefix} ${secs}s",
                        isCritical = true
                    )
                } else errorMessage?.let {
                    SecurityNoticeBanner(text = it, isCritical = true)
                }
            }

            NumericPinPad(
                enabled = lockoutMillis <= 0L,
                showBiometric = canUseBiometric && lockoutMillis <= 0L,
                onBiometric = ::triggerBiometric,
                onDigit = ::handleDigit,
                onBackspace = ::handleBackspace
            )
        }
    }
}
