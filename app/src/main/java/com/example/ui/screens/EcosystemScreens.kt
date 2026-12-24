package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.cold.ColdReviewPackage
import com.example.crypto.AmountMath
import com.example.crypto.TronAddress
import com.example.dapp.DAppSecurityAnalyzer
import com.example.ui.WalletConnectRequestReview
import com.reown.walletkit.client.Wallet
import com.example.hardware.LedgerAdapter
import com.example.market.EscrowValidationResult
import com.example.market.SignedMarketAuthResponse
import com.example.networking.BroadcastOutcome
import com.example.networking.TronNetwork
import com.example.security.ProductionSafety
import com.example.ui.components.*
import com.example.ui.i18n.LocalWalletStrings
import com.example.wallet.DAppSessionEntity
import com.example.wallet.EscrowActivityEntity
import com.example.wallet.WalletOperationMode

@Composable
fun DAppConnectScreen(
    relayConfigured: Boolean,
    connectionState: String,
    lastError: String?,
    pendingProposal: Wallet.Model.SessionProposal?,
    proposalVerification: Wallet.Model.VerifyContext?,
    activeAddress: String?,
    requestReview: WalletConnectRequestReview?,
    onPair: (String, (Result<Unit>) -> Unit) -> Unit,
    onApproveProposal: ((Result<Unit>) -> Unit) -> Unit,
    onRejectProposal: ((Result<Unit>) -> Unit) -> Unit,
    onApproveRequest: ((Result<Unit>) -> Unit) -> Unit,
    onRejectRequest: ((Result<Unit>) -> Unit) -> Unit,
    onClearError: () -> Unit,
    onOpenConnected: () -> Unit
) {
    val s = LocalWalletStrings.current
    var wcUri by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(s.dappTitle, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)

        VaultCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("WalletConnect v2", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                StatusPill(
                    text = if (relayConfigured) connectionState.uppercase() else "NOT CONFIGURED",
                    tone = if (relayConfigured) BadgeTone.GOLD else BadgeTone.NEUTRAL
                )
            }
            if (!relayConfigured) {
                Spacer(Modifier.height(8.dp))
                SecurityNoticeBanner(
                    text = "Add WALLETCONNECT_PROJECT_ID in AI Studio Secrets. The wallet will then initialize the official Reown relay client."
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Connect to a TRON DApp by pasting its WalletConnect v2 URI. The DApp identity and requested permissions will be read from the actual WalletConnect session proposal and its Verify status; they are not entered manually.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = wcUri,
                onValueChange = { wcUri = it; feedback = null; onClearError() },
                label = { Text("wc:...@2?relay-protocol=irn") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("dapp_wc_uri_input")
            )
            Spacer(Modifier.height(12.dp))
            GoldPrimaryButton(
                text = if (busy) "Connecting…" else "Connect DApp",
                enabled = relayConfigured && !busy && wcUri.isNotBlank(),
                onClick = {
                    busy = true
                    onPair(wcUri) { result ->
                        busy = false
                        result.onSuccess {
                            feedback = "Pairing request sent. Review the DApp permissions when they arrive."
                            isError = false
                            wcUri = ""
                        }.onFailure {
                            feedback = it.message ?: "WalletConnect pairing failed."
                            isError = true
                        }
                    }
                }
            )
        }

        lastError?.let {
            SecurityNoticeBanner(text = it, isCritical = true)
        }
        feedback?.let {
            SecurityNoticeBanner(text = it, isCritical = isError)
        }

        GraphiteSecondaryButton(text = s.connectedDapps, onClick = onOpenConnected)
    }

    pendingProposal?.let { proposal ->
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Approve DApp connection?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(proposal.name.ifBlank { "Unknown DApp" }, style = MaterialTheme.typography.titleMedium)
                    Text(proposal.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    if (proposal.description.isNotBlank()) Text(proposal.description, style = MaterialTheme.typography.bodySmall)
                    Text("Public TRON address shared with this DApp", style = MaterialTheme.typography.labelLarge)
                    Text(activeAddress ?: "Wallet account unavailable", style = MaterialTheme.typography.bodySmall)
                    Text("Required namespaces: " + proposal.requiredNamespaces.keys.joinToString(), style = MaterialTheme.typography.bodySmall)
                    Text("Optional namespaces: " + proposal.optionalNamespaces.keys.joinToString(), style = MaterialTheme.typography.bodySmall)
                    Text("WalletConnect verification: " + (proposalVerification?.validation?.name ?: "UNKNOWN"), style = MaterialTheme.typography.bodySmall)
                    if (proposalVerification?.validation != Wallet.Model.Validation.VALID || proposalVerification?.isScam == true) {
                        SecurityNoticeBanner(text = "This DApp is not fully verified by WalletConnect. Review its origin carefully before connecting.")
                    }
                    (proposal.requiredNamespaces["tron"] ?: proposal.optionalNamespaces["tron"])?.let { ns ->
                        Text("TRON chains: " + (ns.chains ?: emptyList()).joinToString(), style = MaterialTheme.typography.bodySmall)
                        Text("Methods: " + ns.methods.joinToString(), style = MaterialTheme.typography.bodySmall)
                        Text("Events: " + ns.events.joinToString().ifBlank { "None" }, style = MaterialTheme.typography.bodySmall)
                    }
                    SecurityNoticeBanner(text = "Connection approval shares the selected public TRON address and grants the listed signing methods. Every signature still requires a separate confirmation.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    busy = true
                    onApproveProposal { result ->
                        busy = false
                        result.onSuccess {
                            feedback = "DApp connected successfully."
                            isError = false
                        }.onFailure {
                            feedback = it.message ?: "Could not approve DApp connection."
                            isError = true
                        }
                    }
                }, enabled = !busy) { Text("Approve") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onRejectProposal { result ->
                        result.onFailure { feedback = it.message; isError = true }
                    }
                }) { Text("Reject") }
            }
        )
    }

    requestReview?.let { review ->
        AlertDialog(
            onDismissRequest = { },
            title = { Text("DApp signature request") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(review.dappName, style = MaterialTheme.typography.titleMedium)
                    Text(review.dappUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    DetailRow("Verify", review.verificationStatus + if (review.isScam) " • SCAM WARNING" else "")
                    DetailRow("Method", review.method)
                    DetailRow("Network", review.chainId)
                    DetailRow("Account", review.accountAddress)
                    review.recipientAddress?.let { DetailRow("Recipient", it) }
                    review.amountLabel?.let { DetailRow("Amount / action", it) }
                    review.contractAddress?.let { DetailRow("Contract", it) }
                    review.feeLimitLabel?.let { DetailRow("Fee limit", it) }
                    review.message?.let {
                        Text("Message to sign", style = MaterialTheme.typography.labelLarge)
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    review.errors.forEach { SecurityNoticeBanner(text = it, isCritical = true) }
                    review.warnings.forEach { SecurityNoticeBanner(text = it) }
                    if (review.rawDataHex != null) {
                        Text("Raw transaction data", style = MaterialTheme.typography.labelLarge)
                        Text(review.rawDataHex.take(320) + if (review.rawDataHex.length > 320) "…" else "", style = MaterialTheme.typography.bodySmall)
                    }
                    SecurityNoticeBanner(text = "Approving returns a signature to the DApp. It does not broadcast the transaction from this wallet. Never approve a request you do not understand.")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        busy = true
                        onApproveRequest { result ->
                            busy = false
                            result.onSuccess {
                                feedback = "Signature returned to the DApp."
                                isError = false
                            }.onFailure {
                                feedback = it.message ?: "Signing failed."
                                isError = true
                            }
                        }
                    },
                    enabled = review.canApprove && !busy
                ) { Text("Review and Sign") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onRejectRequest { result ->
                        result.onFailure { feedback = it.message; isError = true }
                    }
                }) { Text("Reject request") }
            }
        )
    }
}

@Composable
fun ConnectedDAppsScreen(
    sessions: List<DAppSessionEntity>,
    onRevoke: (String) -> Unit,
    onRevokeAll: () -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.connectedDapps, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (sessions.isEmpty()) {
                VaultCard {
                    Text(s.noConnectedDapps, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                sessions.forEach { session ->
                    VaultCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.dappName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                                Text(session.dappUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                MonoText("${session.networkId} • ${TronAddress.shortened(session.accountAddress)}", fontSizeSp = 11)
                            }
                            IconButton(onClick = { onRevoke(session.topic) }) {
                                Icon(Icons.Default.LinkOff, contentDescription = "Disconnect", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                GraphiteSecondaryButton(text = "Disconnect All Sessions", onClick = onRevokeAll)
            }
        }
    }
}

@Composable
fun HotColdWalletScreen(
    mode: WalletOperationMode,
    network: TronNetwork,
    coldReview: ColdReviewPackage?,
    onChangeMode: (WalletOperationMode) -> Unit,
    onParseColdQr: (String, (String) -> Unit) -> Unit,
    onSignColdPackage: (onSuccess: (String) -> Unit, onError: (String) -> Unit) -> Unit,
    onBroadcastSignedQr: (String, onResult: (Result<BroadcastOutcome>) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    val clipboard = LocalClipboardManager.current
    var qrInput by remember { mutableStateOf("") }
    var signedQrExport by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var isErr by remember { mutableStateOf(false) }
    val ledgerAdapter = remember { LedgerAdapter() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.hotColdTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = mode == WalletOperationMode.HOT_ONLINE,
                    onClick = { onChangeMode(WalletOperationMode.HOT_ONLINE) },
                    label = { Text("Hot (Online)") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                )
                FilterChip(
                    selected = mode == WalletOperationMode.COLD_OFFLINE,
                    onClick = { onChangeMode(WalletOperationMode.COLD_OFFLINE) },
                    label = { Text("Cold (Air-Gap)") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                )
            }

            VaultCard {
                Text(
                    text = if (mode == WalletOperationMode.COLD_OFFLINE) "Cold Signer: Paste Unsigned QR (RAYAN_QR_V2)"
                    else "Hot Broadcaster: Paste Signed QR (RAYAN_QR_V2)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = qrInput,
                    onValueChange = { qrInput = it; message = null },
                    label = { Text("QR Payload JSON") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                    maxLines = 5
                )
                Spacer(Modifier.height(10.dp))
                if (mode == WalletOperationMode.COLD_OFFLINE) {
                    GoldPrimaryButton(
                        text = "Verify Offline (WYSIWYS)",
                        icon = Icons.Default.QrCode2,
                        onClick = {
                            onParseColdQr(qrInput) { err ->
                                isErr = true
                                message = err
                            }
                        }
                    )
                } else {
                    GoldPrimaryButton(
                        text = "Verify & Broadcast Signed QR",
                        enabled = !network.isMainnet || ProductionSafety.isMainnetBroadcastEnabled,
                        onClick = {
                            onBroadcastSignedQr(qrInput) { res ->
                                res.onSuccess {
                                    isErr = !it.accepted
                                    message = if (it.accepted) "Accepted: ${it.txId}" else "Rejected: ${it.code ?: it.message}"
                                }.onFailure {
                                    isErr = true
                                    message = it.message
                                }
                            }
                        }
                    )
                }
            }

            coldReview?.let { pkg ->
                VaultCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) {
                    Text("Cold Offline Review", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    DetailRow("Network", pkg.envelope.networkId)
                    DetailRow("To", TronAddress.shortened(pkg.decodedTx.toAddress))
                    DetailRow("Amount", AmountMath.formatFromBaseUnits(pkg.decodedTx.amountBaseUnits, 6))
                    DetailRow("txID", TronAddress.shortened(pkg.decodedTx.txIdHex, 8, 8))
                    pkg.validation.warnings.forEach { w ->
                        Spacer(Modifier.height(6.dp))
                        SecurityNoticeBanner(text = w)
                    }
                    Spacer(Modifier.height(10.dp))
                    GoldPrimaryButton(
                        text = "Sign Offline & Export QR",
                        onClick = {
                            onSignColdPackage(
                                { exported ->
                                    signedQrExport = exported
                                    isErr = false
                                    message = "Signed offline successfully."
                                },
                                { err ->
                                    isErr = true
                                    message = err
                                }
                            )
                        }
                    )
                }
            }

            signedQrExport?.let { qr ->
                VaultCard {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        QrCodeDisplay(content = qr, sizeDp = 210)
                    }
                    Spacer(Modifier.height(10.dp))
                    GraphiteSecondaryButton(
                        text = s.copyBtn,
                        onClick = { clipboard.setText(AnnotatedString(qr)) }
                    )
                }
            }

            message?.let { SecurityNoticeBanner(text = it, isCritical = isErr) }

            // Honest Hardware Wallet Status Card
            VaultCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Usb, contentDescription = "Ledger", tint = MaterialTheme.colorScheme.secondary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hardware Wallet (${ledgerAdapter.vendorName})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                        Text(
                            text = "Adapter boundary implemented. Physical USB/BLE APDU signing requires real Ledger device testing before activation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(text = "UNTESTED", tone = BadgeTone.NEUTRAL)
                }
            }
        }
    }
}

@Composable
fun EscrowActivityScreen(
    network: TronNetwork,
    activity: List<EscrowActivityEntity>,
    validation: EscrowValidationResult?,
    lastAuth: SignedMarketAuthResponse?,
    onValidateContract: (String) -> Unit,
    onSignMarketAuth: ((String) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val s = LocalWalletStrings.current
    var contractInput by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VaultTopBar(title = s.escrowTitle, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!ProductionSafety.isRealEscrowEnabled) {
                SecurityNoticeBanner(
                    text = "Real escrow transactions are gated until the audited Rayan Escrow smart contract is deployed and verified on ${network.displayNameEn}."
                )
            }

            VaultCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Market Domain Auth (Separate Domain)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Generates a single-use TIP-191 signed challenge bound to market.rayan.digital. Seed, private key, and PIN are never shared.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                GoldPrimaryButton(
                    text = "Sign Single-Use Market Challenge",
                    onClick = { onSignMarketAuth { err -> authError = err } }
                )
                lastAuth?.let { resp ->
                    Spacer(Modifier.height(10.dp))
                    MonoText("Signed by: ${TronAddress.shortened(resp.address)}\nDomain: ${resp.domain}\nNonce: ${resp.nonce.take(12)}...", fontSizeSp = 11)
                }
                authError?.let {
                    Spacer(Modifier.height(8.dp))
                    SecurityNoticeBanner(text = it, isCritical = true)
                }
            }

            VaultCard {
                Text("Verify Escrow Contract On-Chain", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = contractInput,
                    onValueChange = { contractInput = it.trim() },
                    label = { Text("Escrow Contract Address (T...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                GraphiteSecondaryButton(
                    text = "Inspect Bytecode & Network",
                    enabled = contractInput.isNotBlank(),
                    onClick = { onValidateContract(contractInput) }
                )
                validation?.let { v ->
                    Spacer(Modifier.height(10.dp))
                    if (v.issues.isEmpty()) {
                        StatusPill("CONTRACT VERIFIED", BadgeTone.EMERALD)
                    } else {
                        v.issues.forEach { issue ->
                            Text("• $issue", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (activity.isEmpty()) {
                VaultCard {
                    Text("No escrow activity recorded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                activity.forEach { item ->
                    VaultCard {
                        DetailRow("Escrow ID", item.escrowId)
                        DetailRow("State", item.stateName)
                        DetailRow("Contract", TronAddress.shortened(item.contractAddress))
                    }
                }
            }
        }
    }
}
