package com.rayan.vault

import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.qr.QrProtocol
import com.example.walletcore.TronTransactionCodec
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

class MainActivity : ComponentActivity() {
    private lateinit var vaultStore: VaultSecureStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.filterTouchesWhenObscured = true
        vaultStore = VaultSecureStore(applicationContext)
        setContent { MaterialTheme { Surface { VaultScreen(vaultStore) } } }
    }

    override fun onStop() {
        if (::vaultStore.isInitialized) {
            vaultStore.lock()
            vaultStore.clearDraft()
        }
        super.onStop()
    }
}

@Composable
private fun VaultScreen(store: VaultSecureStore) {
    val unlocked by store.unlocked.collectAsState()
    val draft by store.draft.collectAsState()
    var pin by remember { mutableStateOf("") }
    var recoveryPhrase by remember { mutableStateOf("") }
    var backupConfirmed by remember { mutableStateOf(false) }
    var requestPayload by remember { mutableStateOf("") }
    var review by remember { mutableStateOf<VaultTransactionReview?>(null) }
    var signedPayload by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var approval by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                store.lock()
                store.clearDraft()
                pin = ""
                recoveryPhrase = ""
                backupConfirmed = false
                requestPayload = ""
                review = null
                approval = false
                error = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("RAYAN VAULT", style = MaterialTheme.typography.headlineMedium)
        Text("Isolated offline signer · TRON Nile testnet")
        Text("This app has no network permission. Mainnet signing is disabled.")
        Text(
            "Important: TRON transaction signatures do not cryptographically bind a chain ID. An offline Vault cannot independently prove the source chain from an unsigned payload. Use only Nile testnet here; never approve real-value transactions."
        )

        if (!store.hasWallet()) {
            val currentDraft = draft
            if (currentDraft == null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Create a new Vault wallet", style = MaterialTheme.typography.titleLarge)
                        Text("The recovery phrase is generated on this device. It is shown once and is never sent over a network.")
                        Button(onClick = {
                            error = null
                            try { store.createDraft() } catch (e: Exception) { error = e.message }
                        }) { Text("Generate new wallet") }
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Restore from recovery phrase", style = MaterialTheme.typography.titleLarge)
                        OutlinedTextField(
                            value = recoveryPhrase,
                            onValueChange = { recoveryPhrase = it },
                            label = { Text("12 / 15 / 18 / 21 / 24 words") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3
                        )
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(12) },
                            label = { Text("New Vault PIN (8–12 digits)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = {
                            error = null
                            try {
                                store.restoreWallet(recoveryPhrase, pin)
                                recoveryPhrase = ""
                                pin = ""
                                address = store.currentAddress()
                            } catch (e: Exception) { error = e.message }
                        }, enabled = pin.length >= 8 && recoveryPhrase.isNotBlank()) {
                            Text("Restore and encrypt wallet")
                        }
                    }
                }
            } else {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Recovery phrase — write it down offline", style = MaterialTheme.typography.titleLarge)
                        Text(currentDraft.mnemonic.concatToString())
                        Text("Do not photograph, message, or store this phrase in cloud notes.")
                        Text("Address: ${currentDraft.address}")
                        Row {
                            Checkbox(checked = backupConfirmed, onCheckedChange = { backupConfirmed = it })
                            Text("I have securely written down the recovery phrase.")
                        }
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(12) },
                            label = { Text("Create Vault PIN (8–12 digits)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = {
                            error = null
                            try {
                                store.saveDraft(pin)
                                pin = ""
                                backupConfirmed = false
                                address = store.currentAddress()
                            } catch (e: Exception) { error = e.message }
                        }, enabled = backupConfirmed && pin.length >= 8) {
                            Text("Confirm backup and secure wallet")
                        }
                    }
                }
            }
        } else if (!unlocked) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Vault locked", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(12) },
                        label = { Text("Vault PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        error = null
                        if (store.unlock(pin)) {
                            pin = ""
                            address = store.currentAddress()
                        } else error = "Unlock failed or a security lockout is active."
                    }, enabled = pin.length >= 8) { Text("Unlock Vault") }
                    Text("Hardware-backed Keystore: ${store.keystoreLevel()}")
                }
            }
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Vault active", style = MaterialTheme.typography.titleLarge)
                    Text(address ?: store.currentAddress())
                    Text("Hardware-backed Keystore: ${store.keystoreLevel()}")
                    Button(onClick = {
                        store.lock()
                        review = null
                        approval = false
                        requestPayload = ""
                        error = null
                    }) { Text("Lock Vault") }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Review unsigned request", style = MaterialTheme.typography.titleLarge)
                    Text("Paste the unsigned RAYAN_QR_V2 payload from Rayan Wallet. Only Nile TRX and the verified Nile USDT transfer contract are currently permitted.")
                    OutlinedTextField(
                        value = requestPayload,
                        onValueChange = {
                            requestPayload = it
                            review = null
                            approval = false
                            signedPayload = null
                        },
                        label = { Text("Unsigned QR payload") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4
                    )
                    Button(onClick = {
                        error = null
                        review = null
                        try {
                            val envelope = QrProtocol.parseUnsignedEnvelope(
                                qrPayload = requestPayload,
                                expectedNetworkId = VaultTransactionPolicy.SIGNING_NETWORK,
                                replayStore = store
                            ).getOrThrow()
                            val decoded = TronTransactionCodec.decodeRawData(envelope.rawDataHex).getOrThrow()
                            review = VaultTransactionPolicy.validate(
                                envelope,
                                decoded,
                                address ?: store.currentAddress()
                            ).getOrThrow()
                        } catch (e: Exception) {
                            error = e.message ?: "Request rejected by Vault policy"
                        }
                    }, enabled = requestPayload.isNotBlank()) {
                        Text("Parse and independently validate")
                    }
                }
            }
            review?.let { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Independent transaction review", style = MaterialTheme.typography.titleLarge)
                        Text("Network: ${item.envelope.networkId}")
                        Text("Asset: ${item.asset}")
                        Text("Amount: ${item.amount} ${item.asset}")
                        Text("From: ${item.transaction.ownerAddress}")
                        Text("To: ${item.transaction.toAddress}")
                        Text("Contract: ${item.transaction.contractAddress ?: "Native TRX transfer"}")
                        Text("Fee limit: ${item.transaction.feeLimitSun} SUN")
                        Text("Memo: ${item.transaction.memoUtf8 ?: "None"}")
                        Text("Transaction ID: ${item.envelope.txIdHex}")
                        Row {
                            Checkbox(checked = approval, onCheckedChange = { approval = it })
                            Text("I independently verified the destination and amount.")
                        }
                        Button(onClick = {
                            error = null
                            signedPayload = VaultTransactionSigner.sign(store, item).getOrElse {
                                error = it.message
                                null
                            }
                        }, enabled = approval) {
                            Text("Approve and sign in Vault")
                        }
                    }
                }
            }
        }

        signedPayload?.let { payload ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Signed response", style = MaterialTheme.typography.titleLarge)
                    Text("This contains the signature, not the private key or recovery phrase.")
                    val bitmap = remember(payload) { createQrBitmap(payload) }
                    bitmap?.let {
                        Image(it.asImageBitmap(), contentDescription = "Signed transaction QR", modifier = Modifier.size(260.dp))
                    }
                    SelectionContainer { Text(payload) }
                }
            }
        }

        error?.let { Text("Security notice: $it", color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(20.dp))
    }
}

private fun createQrBitmap(contents: String): Bitmap? = try {
    val matrix = QRCodeWriter().encode(contents, BarcodeFormat.QR_CODE, 720, 720)
    Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until 720) for (y in 0 until 720) {
            setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
} catch (_: Exception) {
    null
}
