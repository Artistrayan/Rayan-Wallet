package com.example.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.BadgeTone
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.GraphiteSecondaryButton
import com.example.ui.components.StatusPill
import com.example.ui.components.VaultCard
import com.example.ui.i18n.LocalWalletStrings
import com.example.wallet.AppLanguage

@Composable
fun OnboardingScreen(
    language: AppLanguage,
    onToggleLanguage: () -> Unit,
    onCreateWallet: () -> Unit,
    onRestoreWallet: () -> Unit
) {
    val s = LocalWalletStrings.current
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(text = "NON-CUSTODIAL • TRON", tone = BadgeTone.GOLD)
                    TextButton(
                        onClick = onToggleLanguage,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("language_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Switch language",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (language == AppLanguage.ENGLISH) "فارسی" else "EN",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.widthIn(max = 460.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "Rayan Wallet Vault",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    Text(
                        text = s.appName,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = s.tagline,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    VaultCard(
                        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (s.isPersian) "معماری امنیتی" else "Security Architecture",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (s.isPersian) {
                                    "• کلیدهای خصوصی فقط روی دستگاه شما نگهداری می‌شوند\n• رمزنگاری AES-256-GCM متصل به Android Keystore\n• جداسازی کامل کیف پول سرد و گرم با پروتکل QR\n• محاسبات دقیق عددی برای TRX و USDT TRC20"
                                } else {
                                    "• Private keys never leave your device\n• AES-256-GCM bound to Android Keystore\n• Air-gapped Hot / Cold QR signing protocol\n• Exact integer base-unit math for TRX & USDT"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GoldPrimaryButton(
                        text = s.createWallet,
                        icon = Icons.Default.AddCircleOutline,
                        onClick = onCreateWallet,
                        modifier = Modifier.testTag("create_wallet_button")
                    )
                    GraphiteSecondaryButton(
                        text = s.restoreWallet,
                        icon = Icons.Default.Restore,
                        onClick = onRestoreWallet,
                        modifier = Modifier.testTag("restore_wallet_button")
                    )
                }
            }
        }
    }
}
