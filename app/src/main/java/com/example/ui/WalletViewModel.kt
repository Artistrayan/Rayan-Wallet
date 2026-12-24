package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.cold.ColdReviewPackage
import com.example.crypto.AmountMath
import com.example.crypto.HexUtils
import com.example.crypto.SecureMemory
import com.example.crypto.TronAddress
import com.example.market.EscrowState
import com.example.market.EscrowValidationResult
import com.example.market.MarketAuthChallenge
import com.example.market.SignedMarketAuthResponse
import com.example.networking.AccountOverview
import com.example.networking.BroadcastOutcome
import com.example.networking.DataLoadState
import com.example.networking.FeeEstimate
import com.example.networking.TronNetwork
import com.example.networking.TronTxRecord
import com.example.security.AutoLockTimeout
import com.example.security.DeviceSecurityReport
import com.example.wallet.AppLanguage
import com.example.wallet.DAppSessionEntity
import com.example.wallet.EscrowActivityEntity
import com.example.wallet.WalletAccount
import com.example.wallet.WalletAccountEntity
import com.example.wallet.WalletOperationMode
import com.example.walletcore.DecodedTronTransaction
import com.example.walletcore.TronBip44
import com.example.walletcore.TronTransactionCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigInteger

data class PendingSendDraft(
    val network: TronNetwork,
    val assetSymbol: String,
    val fromAddress: String,
    val toAddress: String,
    val amountBaseUnits: BigInteger,
    val feeLimitSun: Long,
    val rawDataHex: String,
    val decodedTx: DecodedTronTransaction,
    val derivationIndex: Int,
    val feeEstimate: FeeEstimate?
)

class WalletViewModel(
    val container: AppContainer
) : ViewModel() {

    val isLocked: StateFlow<Boolean> = container.authManager.isLocked
    val selectedNetwork: StateFlow<TronNetwork> = container.selectedNetwork
    val selectedLanguage: StateFlow<AppLanguage> = container.selectedLanguage
    val walletMode: StateFlow<WalletOperationMode> = container.walletMode
    val autoLockTimeout: StateFlow<AutoLockTimeout> = container.authManager.autoLockTimeout
    val biometricEnabled: StateFlow<Boolean> = container.authManager.biometricEnabled

    val accounts: StateFlow<List<WalletAccount>> = container.database.accountDao()
        .observeAll()
        .map { list ->
            list.map {
                WalletAccount(
                    id = it.id,
                    name = it.name,
                    derivationIndex = it.derivationIndex,
                    address = it.address,
                    isActive = it.isActive,
                    createdAtMillis = it.createdAtMillis
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dappSessions: StateFlow<List<DAppSessionEntity>> = container.database.dappSessionDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val escrowActivity: StateFlow<List<EscrowActivityEntity>> = container.database.escrowActivityDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeAccount = MutableStateFlow<WalletAccount?>(null)
    val activeAccount: StateFlow<WalletAccount?> = _activeAccount.asStateFlow()

    private val _overviewState = MutableStateFlow<DataLoadState<AccountOverview>>(DataLoadState.Idle)
    val overviewState: StateFlow<DataLoadState<AccountOverview>> = _overviewState.asStateFlow()

    private val _historyState = MutableStateFlow<DataLoadState<List<TronTxRecord>>>(DataLoadState.Idle)
    val historyState: StateFlow<DataLoadState<List<TronTxRecord>>> = _historyState.asStateFlow()

    private val _selectedTx = MutableStateFlow<TronTxRecord?>(null)
    val selectedTx: StateFlow<TronTxRecord?> = _selectedTx.asStateFlow()

    private val _pendingSend = MutableStateFlow<PendingSendDraft?>(null)
    val pendingSend: StateFlow<PendingSendDraft?> = _pendingSend.asStateFlow()

    private val _lastBroadcast = MutableStateFlow<BroadcastOutcome?>(null)
    val lastBroadcast: StateFlow<BroadcastOutcome?> = _lastBroadcast.asStateFlow()

    private val _lastExportedUnsignedQr = MutableStateFlow<String?>(null)
    val lastExportedUnsignedQr: StateFlow<String?> = _lastExportedUnsignedQr.asStateFlow()

    private val _coldReview = MutableStateFlow<ColdReviewPackage?>(null)
    val coldReview: StateFlow<ColdReviewPackage?> = _coldReview.asStateFlow()

    private val _securityReport = MutableStateFlow<DeviceSecurityReport?>(null)
    val securityReport: StateFlow<DeviceSecurityReport?> = _securityReport.asStateFlow()

    private val _lastEscrowValidation = MutableStateFlow<EscrowValidationResult?>(null)
    val lastEscrowValidation: StateFlow<EscrowValidationResult?> = _lastEscrowValidation.asStateFlow()

    private val _lastMarketAuth = MutableStateFlow<SignedMarketAuthResponse?>(null)
    val lastMarketAuth: StateFlow<SignedMarketAuthResponse?> = _lastMarketAuth.asStateFlow()

    init {
        viewModelScope.launch {
            accounts.collect { list ->
                val current = list.firstOrNull { it.isActive } ?: list.firstOrNull()
                _activeAccount.value = current
            }
        }
        viewModelScope.launch {
            isLocked.collect { locked ->
                if (!locked) {
                    ensureDefaultAccountExists()
                    refreshSecurityReport()
                    if (walletMode.value == WalletOperationMode.HOT_ONLINE) {
                        refreshNetworkData()
                    }
                } else {
                    _pendingSend.value = null
                    _coldReview.value = null
                    _lastExportedUnsignedQr.value = null
                }
            }
        }
    }

    fun ensureDefaultAccountExists() {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = container.database.accountDao().getAll()
            if (existing.isEmpty()) {
                val seed = container.authManager.getSessionSeed() ?: return@launch
                try {
                    val address = TronBip44.deriveAddress(seed, 0)
                    val id = container.database.accountDao().insert(
                        WalletAccountEntity(
                            name = "Primary Vault",
                            derivationIndex = 0,
                            address = address,
                            isActive = true
                        )
                    )
                    _activeAccount.value = WalletAccount(
                        id = id,
                        name = "Primary Vault",
                        derivationIndex = 0,
                        address = address,
                        isActive = true,
                        createdAtMillis = System.currentTimeMillis()
                    )
                } finally {
                    SecureMemory.clear(seed)
                }
            } else {
                val chosen = existing.firstOrNull { it.isActive } ?: existing.first()
                _activeAccount.value = WalletAccount(
                    id = chosen.id,
                    name = chosen.name,
                    derivationIndex = chosen.derivationIndex,
                    address = chosen.address,
                    isActive = true,
                    createdAtMillis = chosen.createdAtMillis
                )
            }
        }
    }

    fun createNextAccount(name: String, onResult: (Result<WalletAccount>) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val seed = container.authManager.getSessionSeed()
            if (seed == null) {
                withContext(Dispatchers.Main) {
                    onResult(Result.failure(IllegalStateException("Wallet is locked")))
                }
                return@launch
            }
            try {
                val existing = container.database.accountDao().getAll()
                val nextIndex = (existing.maxOfOrNull { it.derivationIndex } ?: -1) + 1
                val cleanName = name.trim().ifEmpty { "Account ${nextIndex + 1}" }.take(32)
                val address = TronBip44.deriveAddress(seed, nextIndex)
                val id = container.database.accountDao().insert(
                    WalletAccountEntity(
                        name = cleanName,
                        derivationIndex = nextIndex,
                        address = address,
                        isActive = false
                    )
                )
                container.database.accountDao().setActive(id)
                val created = WalletAccount(id, cleanName, nextIndex, address, true, System.currentTimeMillis())
                withContext(Dispatchers.Main) {
                    onResult(Result.success(created))
                }
                if (walletMode.value == WalletOperationMode.HOT_ONLINE) {
                    refreshNetworkData()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onResult(Result.failure(e)) }
            } finally {
                SecureMemory.clear(seed)
            }
        }
    }

    fun switchAccount(accountId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.accountDao().setActive(accountId)
            val chosen = container.database.accountDao().getAll().firstOrNull { it.id == accountId }
            if (chosen != null) {
                _activeAccount.value = WalletAccount(
                    chosen.id, chosen.name, chosen.derivationIndex, chosen.address, true, chosen.createdAtMillis
                )
                if (walletMode.value == WalletOperationMode.HOT_ONLINE) {
                    refreshNetworkData()
                }
            }
        }
    }

    fun renameAccount(accountId: Long, newName: String) {
        val clean = newName.trim().take(32)
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            container.database.accountDao().rename(accountId, clean)
        }
    }

    fun selectNetwork(network: TronNetwork) {
        container.setSelectedNetwork(network)
        _overviewState.value = DataLoadState.Idle
        _historyState.value = DataLoadState.Idle
        if (!isLocked.value && walletMode.value == WalletOperationMode.HOT_ONLINE) {
            refreshNetworkData()
        }
    }

    fun setLanguage(language: AppLanguage) {
        container.setLanguage(language)
    }

    fun setWalletMode(mode: WalletOperationMode) {
        container.setWalletMode(mode)
        if (mode == WalletOperationMode.COLD_OFFLINE) {
            _overviewState.value = DataLoadState.Unavailable("Offline Cold Mode active — networking disabled")
        } else if (!isLocked.value) {
            refreshNetworkData()
        }
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        container.authManager.setAutoLockTimeout(timeout)
    }

    fun refreshSecurityReport() {
        viewModelScope.launch(Dispatchers.IO) {
            _securityReport.value = container.intrusionDetection.evaluate()
        }
    }

    fun refreshNetworkData() {
        val account = _activeAccount.value ?: return
        val network = selectedNetwork.value
        if (walletMode.value == WalletOperationMode.COLD_OFFLINE) {
            _overviewState.value = DataLoadState.Unavailable("Offline Cold Mode active")
            return
        }
        viewModelScope.launch {
            _overviewState.value = DataLoadState.Loading
            _historyState.value = DataLoadState.Loading
            val overviewRes = container.hotWalletManager.getAccountOverview(network, account.address)
            _overviewState.value = overviewRes.fold(
                onSuccess = { DataLoadState.Success(it) },
                onFailure = { DataLoadState.Unavailable(it.message ?: "RPC unavailable") }
            )
            val historyRes = container.hotWalletManager.getHistory(network, account.address)
            _historyState.value = historyRes.fold(
                onSuccess = { DataLoadState.Success(it) },
                onFailure = { DataLoadState.Unavailable(it.message ?: "History unavailable") }
            )
        }
    }

    fun selectTx(tx: TronTxRecord) {
        _selectedTx.value = tx
    }

    fun prepareTransferDraft(
        assetSymbol: String,
        toAddress: String,
        amountInput: String,
        feeLimitTrxInput: String,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        val account = _activeAccount.value ?: run {
            onError("No active account selected")
            return
        }
        if (walletMode.value == WalletOperationMode.COLD_OFFLINE) {
            onError("Switch to Hot Online mode to construct network transactions")
            return
        }
        val cleanTo = toAddress.trim()
        if (!TronAddress.isValidBase58Address(cleanTo)) {
            onError("Invalid TRON Base58Check recipient address")
            return
        }
        val network = selectedNetwork.value
        val isUsdt = assetSymbol.equals("USDT", ignoreCase = true)
        val amountParsed = AmountMath.parseToBaseUnits(
            input = amountInput,
            decimals = 6,
            allowZero = false,
            maxBaseUnits = if (isUsdt) AmountMath.MAX_UINT256 else AmountMath.MAX_LONG_AMOUNT
        ).getOrElse {
            onError(it.message ?: "Invalid amount")
            return
        }
        val feeLimitSun = if (isUsdt) {
            AmountMath.parseToBaseUnits(feeLimitTrxInput.ifBlank { "40" }, 6, allowZero = false, maxBaseUnits = AmountMath.MAX_LONG_AMOUNT)
                .getOrElse {
                    onError("Invalid fee limit")
                    return
                }.toLong()
        } else 0L

        viewModelScope.launch {
            val feeEstimate = container.hotWalletManager.estimateFee(network, account.address, cleanTo, isUsdt).getOrNull()
            val rawHexRes = if (isUsdt) {
                container.hotWalletManager.createUnsignedUsdtTransfer(
                    network = network,
                    fromAddress = account.address,
                    toAddress = cleanTo,
                    amountBaseUnits = amountParsed,
                    feeLimitSun = feeLimitSun
                )
            } else {
                container.hotWalletManager.createUnsignedTrxTransfer(
                    network = network,
                    fromAddress = account.address,
                    toAddress = cleanTo,
                    amountSun = amountParsed.toLong()
                )
            }

            val rawHex = rawHexRes.getOrElse {
                onError(it.message ?: "Failed to build unsigned transaction")
                return@launch
            }
            val decoded = TronTransactionCodec.decodeRawData(rawHex).getOrElse {
                onError("Independent decode check failed")
                return@launch
            }

            _pendingSend.value = PendingSendDraft(
                network = network,
                assetSymbol = if (isUsdt) "USDT" else "TRX",
                fromAddress = account.address,
                toAddress = cleanTo,
                amountBaseUnits = amountParsed,
                feeLimitSun = feeLimitSun,
                rawDataHex = rawHex,
                decodedTx = decoded,
                derivationIndex = account.derivationIndex,
                feeEstimate = feeEstimate
            )
            _lastExportedUnsignedQr.value = null
            _lastBroadcast.value = null
            onReady()
        }
    }

    fun exportDraftAsColdQr(onResult: (Result<String>) -> Unit) {
        val draft = _pendingSend.value ?: run {
            onResult(Result.failure(IllegalStateException("No pending transaction")))
            return
        }
        val qrRes = container.hotWalletManager.exportUnsignedTxQr(draft.network, draft.rawDataHex)
        qrRes.onSuccess { _lastExportedUnsignedQr.value = it }
        onResult(qrRes)
    }

    fun signAndBroadcastPendingDraft(onResult: (Result<BroadcastOutcome>) -> Unit) {
        val draft = _pendingSend.value ?: run {
            onResult(Result.failure(IllegalStateException("No pending transaction")))
            return
        }
        viewModelScope.launch {
            val signed = withContext(Dispatchers.Default) {
                container.offlineSigner.signDecodedTransaction(draft.rawDataHex, draft.derivationIndex)
            }.getOrElse {
                onResult(Result.failure(it))
                return@launch
            }

            val outcome = container.hotWalletManager.broadcastSignedTransaction(
                network = draft.network,
                txId = signed.txIdHex,
                rawDataHex = signed.rawDataHex,
                signatureHex = signed.signatureHex
            )
            outcome.onSuccess {
                _lastBroadcast.value = it
                refreshNetworkData()
            }
            onResult(outcome)
        }
    }

    fun parseColdQr(qrPayload: String, onResult: (Result<ColdReviewPackage>) -> Unit) {
        val account = _activeAccount.value
        val res = container.coldWalletManager.parseUnsignedQrForConfirmation(
            qrPayload = qrPayload,
            expectedNetworkId = selectedNetwork.value.id,
            expectedSignerAddress = account?.address
        )
        res.onSuccess { _coldReview.value = it }
        onResult(res)
    }

    fun signColdReviewPackage(onResult: (Result<String>) -> Unit) {
        val pkg = _coldReview.value ?: run {
            onResult(Result.failure(IllegalStateException("No transaction loaded for Cold review")))
            return
        }
        val idx = _activeAccount.value?.derivationIndex ?: 0
        viewModelScope.launch(Dispatchers.Default) {
            val res = container.coldWalletManager.signConfirmedPackage(pkg, idx)
            withContext(Dispatchers.Main) { onResult(res) }
        }
    }

    fun broadcastSignedQr(qrPayload: String, onResult: (Result<BroadcastOutcome>) -> Unit) {
        viewModelScope.launch {
            val res = container.hotWalletManager.broadcastSignedQr(selectedNetwork.value, qrPayload)
            res.onSuccess { _lastBroadcast.value = it }
            onResult(res)
        }
    }

    fun addDAppSession(topic: String, name: String, url: String) {
        val addr = _activeAccount.value?.address ?: return
        viewModelScope.launch(Dispatchers.IO) {
            container.database.dappSessionDao().insert(
                DAppSessionEntity(
                    topic = topic,
                    dappName = name.take(40),
                    dappUrl = url,
                    networkId = selectedNetwork.value.id,
                    accountAddress = addr,
                    connectedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    fun revokeDAppSession(topic: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.dappSessionDao().revoke(topic)
        }
    }

    fun revokeAllDApps() {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.dappSessionDao().revokeAll()
        }
    }

    fun validateEscrowContract(escrowAddress: String, onDone: (EscrowValidationResult) -> Unit) {
        viewModelScope.launch {
            val network = selectedNetwork.value
            val res = container.escrowService.validateEscrowContract(
                network = network,
                escrowContractAddress = escrowAddress.trim(),
                tokenContractAddress = network.verifiedUsdtContract
            )
            _lastEscrowValidation.value = res
            onDone(res)
        }
    }

    fun signMarketAuthChallenge(onResult: (Result<SignedMarketAuthResponse>) -> Unit) {
        val now = System.currentTimeMillis()
        val nonce = HexUtils.bytesToHex(ByteArray(16).also { java.security.SecureRandom().nextBytes(it) })
        val challenge = MarketAuthChallenge(
            domain = "market.rayan.digital",
            nonce = nonce,
            networkId = selectedNetwork.value.id,
            issuedAtMillis = now,
            expiresAtMillis = now + 180_000L,
            statement = "Authenticate wallet ownership for Rayan Digital Market session (no funds moved)."
        )
        val idx = _activeAccount.value?.derivationIndex ?: 0
        val res = container.marketAuthManager.signChallengeAfterUserApproval(
            challenge = challenge,
            expectedNetworkId = selectedNetwork.value.id,
            addressIndex = idx
        )
        res.onSuccess { _lastMarketAuth.value = it }
        onResult(res)
    }

    fun lockWallet() {
        container.authManager.lockApp()
    }

    fun resetWallet(onComplete: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.accountDao().deleteAll()
            container.database.replayNonceDao().deleteAll()
            container.database.dappSessionDao().revokeAll()
            container.database.escrowActivityDao().deleteAll()
            container.authManager.resetWallet()
            withContext(Dispatchers.Main) {
                _activeAccount.value = null
                _overviewState.value = DataLoadState.Idle
                _historyState.value = DataLoadState.Idle
                onComplete()
            }
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WalletViewModel(container) as T
        }
    }
}
