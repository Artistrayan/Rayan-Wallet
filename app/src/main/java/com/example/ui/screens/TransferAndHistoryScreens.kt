package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.crypto.AmountMath
import com.example.crypto.TronAddress
import com.example.networking.*
import com.example.security.ProductionSafety
import com.example.ui.PendingSendDraft
import com.example.ui.components.*
import com.example.ui.i18n.LocalWalletStrings
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun SendScreen(
    initialAsset: String,
    network: TronNetwork,
    onPrepareDraft: (asset: String, to: String, amount: String, feeLimitTrx: String, onError: (String) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    var assetSymbol by remember { mutableStateOf(initialAsset) }
    var recipient by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var feeLimitTrx by remember { mutableStateOf("40") }
    var isBuilding by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.sendTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (network.isMainnet && !ProductionSafety.isMainnetBroadcastEnabled) {
                SecurityNoticeBanner(text = s.mainnetGatedWarning)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = assetSymbol == "USDT",
                    onClick = { assetSymbol = "USDT"; errorMsg = null },
                    label = { Text("USDT TRC20") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                )
                FilterChip(
                    selected = assetSymbol == "TRX",
                    onClick = { assetSymbol = "TRX"; errorMsg = null },
                    label = { Text("TRX") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                )
            }

            OutlinedTextField(
                value = recipient,
                onValueChange = { recipient = it.trim(); errorMsg = null },
                label = { Text(s.recipientAddress) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("send_recipient_input")
            )

            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it.trim(); errorMsg = null },
                label = { Text("${s.amountLabel} ($assetSymbol)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("send_amount_input")
            )

            if (assetSymbol == "USDT") {
                OutlinedTextField(
                    value = feeLimitTrx,
                    onValueChange = { feeLimitTrx = it.trim(); errorMsg = null },
                    label = { Text(s.maxFeeLimit) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("send_feelimit_input")
                )
            }

            errorMsg?.let { SecurityNoticeBanner(text = it, isCritical = true) }

            GoldPrimaryButton(
                text = if (isBuilding) "..." else s.reviewTx,
                enabled = !isBuilding && recipient.isNotBlank() && amount.isNotBlank(),
                modifier = Modifier.testTag("send_review_button"),
                onClick = {
                    isBuilding = true
                    errorMsg = null
                    onPrepareDraft(assetSymbol, recipient, amount, feeLimitTrx) { err ->
                        isBuilding = false
                        errorMsg = err
                    }
                }
            )
        }
    }
}

@Composable
fun TransactionConfirmationScreen(
    draft: PendingSendDraft?,
    exportedQr: String?,
    broadcastOutcome: BroadcastOutcome?,
    onExportColdQr: (onError: (String) -> Unit) -> Unit,
    onSignAndBroadcast: (onError: (String) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    val clipboard = LocalClipboardManager.current
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.txConfirmTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (draft == null) {
                Text("No transaction draft loaded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }

            val tx = draft.decodedTx
            val amountStr = AmountMath.formatFromBaseUnits(tx.amountBaseUnits, 6)

            VaultCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) {
                Text("Independent On-Wire Review (WYSIWYS)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                DetailRow("Network", draft.network.displayNameEn)
                DetailRow("Asset", draft.assetSymbol)
                DetailRow("Amount", "$amountStr ${draft.assetSymbol}")
                DetailRow("From", TronAddress.shortened(tx.ownerAddress))
                DetailRow("To", TronAddress.shortened(tx.toAddress))
                tx.contractAddress?.let { DetailRow("Contract", TronAddress.shortened(it)) }
                if (tx.feeLimitSun > java.math.BigInteger.ZERO) {
                    DetailRow("Fee Limit", "${AmountMath.formatFromBaseUnits(tx.feeLimitSun, 6)} TRX")
                }
                draft.feeEstimate?.let { est ->
                    DetailRow(s.estimatedFee, "${AmountMath.formatFromBaseUnits(java.math.BigInteger.valueOf(est.estimatedTrxFeeSun), 6)} TRX")
                }
                DetailRow("txID", TronAddress.shortened(tx.txIdHex, 10, 8))
            }

            if (tx.isUnlimitedApproval) {
                SecurityNoticeBanner(text = "CRITICAL: Unlimited TRC20 token approval detected!", isCritical = true)
            }

            if (draft.network.isMainnet && !ProductionSafety.isMainnetBroadcastEnabled) {
                SecurityNoticeBanner(text = s.mainnetGatedWarning)
            }

            errorMsg?.let { SecurityNoticeBanner(text = it, isCritical = true) }

            broadcastOutcome?.let { out ->
                VaultCard(borderColor = MaterialTheme.colorScheme.tertiary) {
                    Text(
                        text = if (out.accepted) "Broadcast Accepted" else "Broadcast Rejected: ${out.code ?: out.message}",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (out.accepted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(6.dp))
                    MonoText(out.txId, fontSizeSp = 11)
                }
            }

            if (exportedQr != null) {
                VaultCard {
                    Text("Unsigned Cold QR Payload", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        QrCodeDisplay(content = exportedQr, sizeDp = 210)
                    }
                    Spacer(Modifier.height(10.dp))
                    GraphiteSecondaryButton(
                        text = s.copyBtn,
                        onClick = { clipboard.setText(AnnotatedString(exportedQr)) }
                    )
                }
            }

            GoldPrimaryButton(
                text = if (working) "..." else s.signAndBroadcast,
                enabled = !working && (!draft.network.isMainnet || ProductionSafety.isMainnetBroadcastEnabled),
                modifier = Modifier.testTag("confirm_sign_broadcast_button"),
                onClick = {
                    working = true
                    errorMsg = null
                    onSignAndBroadcast { err ->
                        working = false
                        errorMsg = err
                    }
                }
            )

            GraphiteSecondaryButton(
                text = s.exportColdQr,
                icon = Icons.Default.QrCode2,
                modifier = Modifier.testTag("export_cold_qr_button"),
                onClick = {
                    onExportColdQr { err -> errorMsg = err }
                }
            )
        }
    }
}

@Composable
fun TransactionHistoryScreen(
    historyState: DataLoadState<List<TronTxRecord>>,
    onSelectTx: (TronTxRecord) -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.txHistoryTitle, onBack = onBack) }
    ) { padding ->
        when (historyState) {
            is DataLoadState.Loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            is DataLoadState.Unavailable -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SecurityNoticeBanner(text = historyState.reason)
                GraphiteSecondaryButton(text = s.refreshBtn, onClick = onRefresh)
            }
            is DataLoadState.Success -> {
                if (historyState.data.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(s.noTransactions, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(historyState.data, key = { "${it.txId}:${it.assetSymbol}" }) { tx ->
                            val isIncoming = tx.direction == TxDirection.INCOMING
                            val formattedAmount = AmountMath.formatFromBaseUnits(tx.amountBaseUnits, tx.decimals)
                            VaultCard(onClick = { onSelectTx(tx) }) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (isIncoming) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                                            contentDescription = tx.direction.name,
                                            tint = if (isIncoming) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                        )
                                        Column {
                                            Text(
                                                text = if (isIncoming) "Received ${tx.assetSymbol}" else "Sent ${tx.assetSymbol}",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onBackground
                                            )
                                            Text(
                                                text = TronAddress.shortened(if (isIncoming) tx.fromAddress else tx.toAddress),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        MonoText(
                                            text = "${if (isIncoming) "+" else "-"}$formattedAmount",
                                            color = if (isIncoming) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onBackground
                                        )
                                        StatusPill(
                                            text = tx.state.name,
                                            tone = when (tx.state) {
                                                TxConfirmationState.SOLIDIFIED, TxConfirmationState.CONFIRMED -> BadgeTone.EMERALD
                                                TxConfirmationState.PENDING -> BadgeTone.AMBER
                                                else -> BadgeTone.CRIMSON
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            DataLoadState.Idle -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                GraphiteSecondaryButton(text = s.refreshBtn, onClick = onRefresh, modifier = Modifier.padding(24.dp))
            }
        }
    }
}

@Composable
fun TransactionDetailsScreen(
    tx: TronTxRecord?,
    network: TronNetwork,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    val clipboard = LocalClipboardManager.current
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.txDetailsTitle, onBack = onBack) }
    ) { padding ->
        if (tx == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("No transaction selected.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            VaultCard {
                DetailRow("Status", tx.state.name)
                DetailRow("Asset", tx.assetSymbol)
                DetailRow("Amount", "${AmountMath.formatFromBaseUnits(tx.amountBaseUnits, tx.decimals)} ${tx.assetSymbol}")
                DetailRow("Fee", "${AmountMath.formatFromBaseUnits(tx.feeSun, 6)} TRX")
                DetailRow("From", TronAddress.shortened(tx.fromAddress))
                DetailRow("To", TronAddress.shortened(tx.toAddress))
                tx.blockNumber?.let { DetailRow("Block", it.toString()) }
                if (tx.timestampMillis > 0L) {
                    DetailRow("Time", dateFmt.format(Date(tx.timestampMillis)))
                }
            }

            VaultCard {
                Text("Transaction ID (txID)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                MonoText(tx.txId, fontSizeSp = 11)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = TronNetworkConfig.txExplorerUrl(network, tx.txId),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            GraphiteSecondaryButton(
                text = s.copyBtn,
                onClick = { clipboard.setText(AnnotatedString(tx.txId)) }
            )
        }
    }
}

@Composable
internal fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MonoText(value, fontSizeSp = 12)
    }
}
