package com.example.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.crypto.SecureMemory
import com.example.security.BiometricAvailability
import com.example.security.BiometricHelper
import com.example.security.LocalAuthManager
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.GraphiteSecondaryButton
import com.example.ui.components.SecurityNoticeBanner
import com.example.ui.components.VaultTopBar
import com.example.ui.i18n.LocalWalletStrings

@Composable
fun BiometricSetupScreen(
    authManager: LocalAuthManager,
    onDone: () -> Unit
) {
    val s = LocalWalletStrings.current
    val context = LocalContext.current
    val availability = remember { BiometricHelper.checkAvailability(context) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.biometricSetupTitle) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.padding(top = 36.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = "Biometrics",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(52.dp)
                    )
                }

                Text(
                    text = s.biometricSetupTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = s.biometricSetupDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (availability != BiometricAvailability.AVAILABLE) {
                    val reason = when (availability) {
                        BiometricAvailability.NOT_ENROLLED -> if (s.isPersian) "اثر انگشت یا چهره روی دستگاه ثبت نشده است." else "No strong biometric is enrolled in device Settings."
                        BiometricAvailability.NO_HARDWARE -> if (s.isPersian) "سخت‌افزار بیومتریک روی این دستگاه وجود ندارد." else "This device does not support strong biometric hardware."
                        else -> if (s.isPersian) "بیومتریک در دسترس نیست." else "Strong biometrics unavailable on this device."
                    }
                    SecurityNoticeBanner(text = reason)
                }

                statusMessage?.let {
                    SecurityNoticeBanner(text = it, isCritical = true)
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (availability == BiometricAvailability.AVAILABLE) {
                    GoldPrimaryButton(
                        text = s.enableBiometric,
                        icon = Icons.Default.Fingerprint,
                        modifier = Modifier.testTag("enable_biometric_button"),
                        onClick = {
                            val activity = context as? FragmentActivity ?: run {
                                statusMessage = "Biometric prompt unavailable in current host."
                                return@GoldPrimaryButton
                            }
                            val seed = authManager.getSessionSeed() ?: run {
                                statusMessage = "Unlock wallet first."
                                return@GoldPrimaryButton
                            }
                            BiometricHelper.enrollBiometricEncryption(
                                activity = activity,
                                title = s.biometricSetupTitle,
                                subtitle = s.appName,
                                cancelText = s.cancelBtn,
                                seed = seed,
                                onSuccess = { wrapped ->
                                    SecureMemory.clear(seed)
                                    authManager.saveBiometricWrappedSeed(wrapped)
                                    onDone()
                                },
                                onError = { msg ->
                                    SecureMemory.clear(seed)
                                    statusMessage = msg
                                }
                            )
                        }
                    )
                }
                GraphiteSecondaryButton(
                    text = s.skipForNow,
                    modifier = Modifier.testTag("skip_biometric_button"),
                    onClick = onDone
                )
            }
        }
    }
}
