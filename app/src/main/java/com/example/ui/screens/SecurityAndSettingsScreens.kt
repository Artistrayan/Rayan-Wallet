package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.crypto.SecureMemory
import com.example.crypto.TronAddress
import com.example.networking.TronNetwork
import com.example.security.*
import com.example.ui.components.*
import com.example.ui.i18n.LocalWalletStrings
import com.example.wallet.AppLanguage
import com.example.wallet.WalletAccount
import com.example.walletcore.TronBip44

@Composable
fun SecurityCenterScreen(
    securityReport: DeviceSecurityReport?,
    authManager: LocalAuthManager,
    onRefreshReport: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenNetworks: () -> Unit,
    onOpenHotCold: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val s = LocalWalletStrings.current
    val biometricEnabled by authManager.biometricEnabled.collectAsState()

    LaunchedEffect(Unit) { onRefreshReport() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(s.securityCenter, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)

        VaultCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Keystore Protection", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                StatusPill(
                    text = securityReport?.keystoreLevel?.name ?: "CHECKING",
                    tone = when (securityReport?.keystoreLevel) {
                        KeystoreSecurityLevel.STRONGBOX, KeystoreSecurityLevel.TEE_HARDWARE -> BadgeTone.EMERALD
                        KeystoreSecurityLevel.SOFTWARE -> BadgeTone.AMBER
                        else -> BadgeTone.NEUTRAL
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            DetailRow(
                "Screenshot Protection",
                if (com.example.BuildConfig.DEBUG) "Off in Debug Preview (On in Release)" else "FLAG_SECURE Active"
            )
            DetailRow("Android Auto-Backup", "Disabled")
            DetailRow("Biometric Unlock", if (biometricEnabled) "Enabled" else "Off")
            DetailRow("Root Indicators", if (securityReport?.isRootIndicatorsDetected == true) "Detected" else "None Found")
            DetailRow("Debugger Attached", if (securityReport?.isDebuggerAttached == true) "Yes" else "No")
            DetailRow("Backup Verified", if (authManager.isBackupVerified()) "Yes" else "Pending")
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Note: Software root/debug checks cannot guarantee safety on a compromised OS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SecurityNavItem(s.backupRecovery, Icons.Default.Key, onOpenBackup)
        SecurityNavItem(s.accountsTitle, Icons.Default.ManageAccounts, onOpenAccounts)
        SecurityNavItem(s.networkTitle, Icons.Default.Public, onOpenNetworks)
        SecurityNavItem(s.hotColdTitle, Icons.Default.QrCode2, onOpenHotCold)
        SecurityNavItem(s.settingsTitle, Icons.Default.Settings, onOpenSettings)
    }
}

@Composable
private fun SecurityNavItem(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    VaultCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun BackupRecoveryScreen(
    authManager: LocalAuthManager,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    var pinInput by remember { mutableStateOf("") }
    var revealedWords by remember { mutableStateOf<List<String>?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            revealedWords = null
            pinInput = ""
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.backupRecovery, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SecurityNoticeBanner(text = s.recoveryWarning)

            if (!authManager.hasEncryptedMnemonicBackup()) {
                VaultCard {
                    Text(
                        "No encrypted mnemonic stored on device (wallet created before backup storage was enabled).",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (revealedWords == null) {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 12) pinInput = it; errorMsg = null },
                    label = { Text(s.enterPin) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let { SecurityNoticeBanner(text = it, isCritical = true) }
                GoldPrimaryButton(
                    text = "Reveal Recovery Phrase",
                    enabled = pinInput.length >= 6,
                    onClick = {
                        val pinChars = pinInput.toCharArray()
                        val phraseChars = authManager.revealMnemonic(pinChars)
                        SecureMemory.clear(pinChars)
                        pinInput = ""
                        if (phraseChars != null) {
                            revealedWords = String(phraseChars).trim().split(Regex("\\s+"))
                            SecureMemory.clear(phraseChars)
                        } else {
                            errorMsg = "Incorrect PIN or locked out."
                        }
                    }
                )
            } else {
                VaultCard(borderColor = MaterialTheme.colorScheme.primary) {
                    revealedWords!!.chunked(3).forEachIndexed { rowIdx, chunk ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            chunk.forEachIndexed { colIdx, word ->
                                val num = rowIdx * 3 + colIdx + 1
                                MonoText("$num.$word", modifier = Modifier.weight(1f), fontSizeSp = 12)
                            }
                        }
                    }
                }
                GraphiteSecondaryButton(
                    text = "Hide Phrase",
                    onClick = { revealedWords = null }
                )
            }
        }
    }
}

@Composable
fun AccountManagementScreen(
    accounts: List<WalletAccount>,
    onCreateAccount: (String) -> Unit,
    onSwitchAccount: (Long) -> Unit,
    onRenameAccount: (Long, String) -> Unit,
    onImportWatchOnlyAddress: (String, String, (Result<WalletAccount>) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    var renameTarget by remember { mutableStateOf<WalletAccount?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var vaultName by remember { mutableStateOf("Rayan Vault") }
    var vaultAddress by remember { mutableStateOf("") }
    var importMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.accountsTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            accounts.forEach { acc ->
                VaultCard(
                    borderColor = if (acc.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    onClick = { onSwitchAccount(acc.id) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(acc.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                                if (acc.isActive) StatusPill("ACTIVE", BadgeTone.GOLD)
                                if (acc.isWatchOnly) StatusPill("VAULT · WATCH ONLY", BadgeTone.EMERALD)
                            }
                            MonoText(TronAddress.shortened(acc.address), fontSizeSp = 12)
                            Text(
                                text = if (acc.isWatchOnly) {
                                    "Private key remains in Rayan Vault; this app stores only the public address."
                                } else {
                                    TronBip44.derivationPath(acc.derivationIndex)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            renameTarget = acc
                            renameInput = acc.name
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Rename", tint = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }

            VaultCard {
                Text("Import Rayan Vault Address", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Watch-only account. The private key stays inside the separate Vault app; this Wallet stores only the public TRON address.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = vaultName,
                    onValueChange = { vaultName = it.take(32) },
                    label = { Text("Account name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = vaultAddress,
                    onValueChange = { vaultAddress = it.trim() },
                    label = { Text("Vault TRON address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                GoldPrimaryButton(
                    text = "Import watch-only address",
                    enabled = TronAddress.isValidBase58Address(vaultAddress.trim()),
                    onClick = {
                        importMessage = null
                        onImportWatchOnlyAddress(vaultName, vaultAddress) { result ->
                            result.onSuccess {
                                importMessage = "Vault address imported and selected."
                                vaultAddress = ""
                            }.onFailure {
                                importMessage = it.message ?: "Address import failed."
                            }
                        }
                    }
                )
                importMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Account") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameAccount(target.id, renameInput)
                    renameTarget = null
                }) { Text(s.confirmBtn) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(s.cancelBtn) }
            }
        )
    }
}

@Composable
fun NetworkSelectionScreen(
    selectedNetwork: TronNetwork,
    onSelectNetwork: (TronNetwork) -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.networkTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TronNetwork.entries.forEach { network ->
                val isSelected = network == selectedNetwork
                VaultCard(
                    borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    onClick = { onSelectNetwork(network) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (s.isPersian) network.displayNameFa else network.displayNameEn,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            MonoText(network.primaryRpcUrl, fontSizeSp = 11, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (network.isMainnet && !ProductionSafety.isMainnetBroadcastEnabled) {
                            StatusPill("GATED", BadgeTone.AMBER)
                        } else if (isSelected) {
                            StatusPill("ACTIVE", BadgeTone.GOLD)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    language: AppLanguage,
    autoLockTimeout: AutoLockTimeout,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectAutoLock: (AutoLockTimeout) -> Unit,
    onResetWallet: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    var showResetDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.settingsTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            VaultCard {
                Text(s.languageLabel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = language == AppLanguage.ENGLISH,
                        onClick = { onSelectLanguage(AppLanguage.ENGLISH) },
                        label = { Text("English (LTR)") },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_lang_en")
                    )
                    FilterChip(
                        selected = language == AppLanguage.PERSIAN,
                        onClick = { onSelectLanguage(AppLanguage.PERSIAN) },
                        label = { Text("فارسی (RTL)") },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_lang_fa")
                    )
                }
            }

            VaultCard {
                Text(s.autoLockLabel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                AutoLockTimeout.entries.forEach { timeout ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (timeout == AutoLockTimeout.IMMEDIATE) "Immediate" else "${timeout.seconds}s",
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        RadioButton(
                            selected = timeout == autoLockTimeout,
                            onClick = { onSelectAutoLock(timeout) }
                        )
                    }
                }
            }

            VaultCard {
                DetailRow("Application", s.appName)
                DetailRow("Version", "1.0")
                DetailRow("Mainnet Broadcast", if (ProductionSafety.isMainnetBroadcastEnabled) "Enabled" else "Safety Gated")
                DetailRow("Escrow Live Tx", if (ProductionSafety.isRealEscrowEnabled) "Enabled" else "Safety Gated")
            }

            OutlinedButton(
                onClick = { showResetDialog = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("reset_wallet_button"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(s.resetWallet)
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(s.resetWallet) },
            text = { Text(s.resetWarning) },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    onResetWallet()
                }) {
                    Text(s.confirmBtn, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text(s.cancelBtn) }
            }
        )
    }
}
