package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.crypto.AmountMath
import com.example.crypto.TronAddress
import com.example.networking.AccountOverview
import com.example.networking.DataLoadState
import com.example.networking.TronNetwork
import com.example.networking.TronNetworkConfig
import com.example.security.ProductionSafety
import com.example.ui.components.*
import com.example.ui.i18n.LocalWalletStrings
import com.example.wallet.WalletAccount
import com.example.wallet.WalletOperationMode

@Composable
fun DashboardScreen(
    activeAccount: WalletAccount?,
    network: TronNetwork,
    mode: WalletOperationMode,
    overviewState: DataLoadState<AccountOverview>,
    onRefresh: () -> Unit,
    onOpenSend: (String) -> Unit,
    onOpenReceive: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenHotCold: () -> Unit,
    onOpenNetworks: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenAssetDetail: (String) -> Unit,
    onOpenEscrow: () -> Unit,
    onLockNow: () -> Unit
) {
    val s = LocalWalletStrings.current
    val clipboard = LocalClipboardManager.current
    val overview = (overviewState as? DataLoadState.Success)?.data
    val trxText = overview?.let { AmountMath.formatFromBaseUnits(it.trxBalanceSun, 6) } ?: "—"
    val usdtText = overview?.usdtBalanceBaseUnits?.let { AmountMath.formatFromBaseUnits(it, 6) } ?: "—"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.clickable(onClick = onOpenAccounts)) {
                Text(
                    text = activeAccount?.name ?: s.appName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = activeAccount?.let { TronAddress.shortened(it.address) } ?: "—",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    text = if (mode == WalletOperationMode.COLD_OFFLINE) s.coldMode else if (!network.isMainnet) s.testnetBadge else "MAINNET",
                    tone = when {
                        mode == WalletOperationMode.COLD_OFFLINE -> BadgeTone.ICE
                        !network.isMainnet -> BadgeTone.AMBER
                        else -> BadgeTone.GOLD
                    },
                    modifier = Modifier.clickable(onClick = onOpenNetworks)
                )
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("dashboard_refresh_button")) {
                    Icon(Icons.Default.Refresh, contentDescription = s.refreshBtn, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onLockNow, modifier = Modifier.testTag("dashboard_lock_button")) {
                    Icon(Icons.Default.Lock, contentDescription = s.lockNow, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (network.isMainnet && !ProductionSafety.isMainnetBroadcastEnabled) {
            SecurityNoticeBanner(text = s.mainnetGatedWarning)
        }

        // Primary Vault Card
        VaultCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.totalPortfolio,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (s.isPersian) network.displayNameFa else network.displayNameEn,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "$usdtText USDT",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(4.dp))
            MonoText(
                text = "$trxText TRX",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSizeSp = 15
            )

            if (overviewState is DataLoadState.Loading) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (overviewState is DataLoadState.Unavailable) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = s.networkUnavailable,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (overview != null && !overview.isActivated) {
                Spacer(Modifier.height(8.dp))
                StatusPill(text = s.notActivated, tone = BadgeTone.AMBER)
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionIconButton(
                    label = s.send,
                    icon = Icons.Default.ArrowUpward,
                    modifier = Modifier.weight(1f).testTag("action_send"),
                    onClick = { onOpenSend("USDT") }
                )
                ActionIconButton(
                    label = s.receive,
                    icon = Icons.Default.ArrowDownward,
                    modifier = Modifier.weight(1f).testTag("action_receive"),
                    onClick = { onOpenReceive("USDT") }
                )
                ActionIconButton(
                    label = s.history,
                    icon = Icons.Default.History,
                    modifier = Modifier.weight(1f).testTag("action_history"),
                    onClick = onOpenHistory
                )
                ActionIconButton(
                    label = s.coldMode,
                    icon = Icons.Default.QrCode2,
                    modifier = Modifier.weight(1f).testTag("action_cold"),
                    onClick = onOpenHotCold
                )
            }
        }

        // Address Copy Strip
        activeAccount?.let { acc ->
            VaultCard(
                onClick = { clipboard.setText(AnnotatedString(acc.address)) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (s.isPersian) "آدرس فعال TRON" else "Active TRON Address",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        MonoText(text = acc.address, fontSizeSp = 11)
                    }
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = s.copyBtn,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Assets Quick List
        Text(
            text = s.assetsTitle,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        AssetRowCard(
            symbol = "USDT",
            name = "Tether USD (TRC20)",
            amountText = usdtText,
            badgeText = "TRC20",
            tone = BadgeTone.EMERALD,
            onClick = { onOpenAssetDetail("USDT") }
        )

        AssetRowCard(
            symbol = "TRX",
            name = "TRON Native",
            amountText = trxText,
            badgeText = "NATIVE",
            tone = BadgeTone.GOLD,
            onClick = { onOpenAssetDetail("TRX") }
        )

        // Ecosystem Shortcut
        VaultCard(onClick = onOpenEscrow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(s.escrowTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                        Text(
                            text = if (s.isPersian) "احراز هویت امضاشده و بررسی قرارداد Escrow" else "Domain-separated auth & Escrow validation",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(text = "GATED", tone = BadgeTone.AMBER)
            }
        }
    }
}

@Composable
private fun ActionIconButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
    }
}

@Composable
fun AssetListScreen(
    overviewState: DataLoadState<AccountOverview>,
    network: TronNetwork,
    onSelectAsset: (String) -> Unit
) {
    val s = LocalWalletStrings.current
    val overview = (overviewState as? DataLoadState.Success)?.data
    val trxText = overview?.let { AmountMath.formatFromBaseUnits(it.trxBalanceSun, 6) } ?: "—"
    val usdtText = overview?.usdtBalanceBaseUnits?.let { AmountMath.formatFromBaseUnits(it, 6) } ?: "—"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(s.assetsTitle, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Text(
            text = if (s.isPersian) network.displayNameFa else network.displayNameEn,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )

        AssetRowCard("USDT", "Tether USD (TRC20)", usdtText, "TRC20", BadgeTone.EMERALD) { onSelectAsset("USDT") }
        AssetRowCard("TRX", "TRON Native Coin", trxText, "NATIVE", BadgeTone.GOLD) { onSelectAsset("TRX") }

        VaultCard {
            Text(
                text = s.verifiedContract,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            MonoText(text = network.verifiedUsdtContract, fontSizeSp = 11)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (s.isPersian) "اعشار: ۶ • تنها قراردادهای تأییدشده نمایش داده می‌شوند." else "Decimals: 6 • Only verified contracts are shown by default.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AssetRowCard(
    symbol: String,
    name: String,
    amountText: String,
    badgeText: String,
    tone: BadgeTone,
    onClick: () -> Unit
) {
    VaultCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Text(symbol.take(1), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(symbol, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                        StatusPill(text = badgeText, tone = tone)
                    }
                    Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            MonoText(text = amountText, fontSizeSp = 14)
        }
    }
}

@Composable
fun AssetDetailScreen(
    symbol: String,
    network: TronNetwork,
    overviewState: DataLoadState<AccountOverview>,
    onSend: () -> Unit,
    onReceive: () -> Unit,
    onHistory: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    val overview = (overviewState as? DataLoadState.Success)?.data
    val isUsdt = symbol.equals("USDT", ignoreCase = true)
    val amount = if (isUsdt) {
        overview?.usdtBalanceBaseUnits?.let { AmountMath.formatFromBaseUnits(it, 6) } ?: "—"
    } else {
        overview?.let { AmountMath.formatFromBaseUnits(it.trxBalanceSun, 6) } ?: "—"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = if (isUsdt) "USDT TRC20" else "TRX", onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            VaultCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)) {
                Text(s.balanceLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text("$amount ${if (isUsdt) "USDT" else "TRX"}", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    GoldPrimaryButton(text = s.send, onClick = onSend, modifier = Modifier.weight(1f))
                    GraphiteSecondaryButton(text = s.receive, onClick = onReceive, modifier = Modifier.weight(1f))
                }
            }

            if (isUsdt) {
                VaultCard {
                    Text(s.verifiedContract, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    MonoText(network.verifiedUsdtContract, fontSizeSp = 12)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Mainnet Canonical USDT: ${TronNetworkConfig.MAINNET_USDT_CONTRACT}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                VaultCard {
                    Text("Network Resources", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(s.bandwidth, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MonoText(overview?.let { "${it.freeBandwidthRemaining + it.stakedBandwidthRemaining}" } ?: "—")
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(s.energy, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MonoText(overview?.let { "${it.energyRemaining} / ${it.energyLimit}" } ?: "—")
                    }
                }
            }

            GraphiteSecondaryButton(text = s.txHistoryTitle, icon = Icons.Default.History, onClick = onHistory)
        }
    }
}

@Composable
fun ReceiveScreen(
    symbol: String,
    activeAccount: WalletAccount?,
    network: TronNetwork,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    val clipboard = LocalClipboardManager.current
    val address = activeAccount?.address.orEmpty()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = "${s.receiveTitle} ($symbol)", onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StatusPill(
                text = if (s.isPersian) network.displayNameFa else network.displayNameEn,
                tone = if (network.isMainnet) BadgeTone.GOLD else BadgeTone.AMBER
            )

            if (address.isNotEmpty()) {
                QrCodeDisplay(content = address, sizeDp = 240)
            }

            VaultCard {
                Text(
                    text = if (s.isPersian) "آدرس TRON شما" else "Your TRON Address",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                MonoText(text = address.ifEmpty { "—" }, fontSizeSp = 12)
            }

            if (symbol.equals("USDT", ignoreCase = true)) {
                SecurityNoticeBanner(
                    text = if (s.isPersian) "فقط USDT شبکه TRON (TRC20) را به این آدرس ارسال کنید." else "Send only TRON (TRC20) USDT to this address on ${network.displayNameEn}."
                )
            }

            GoldPrimaryButton(
                text = s.copyBtn,
                icon = Icons.Default.ContentCopy,
                enabled = address.isNotEmpty(),
                modifier = Modifier.testTag("copy_receive_address_button"),
                onClick = { clipboard.setText(AnnotatedString(address)) }
            )
        }
    }
}
