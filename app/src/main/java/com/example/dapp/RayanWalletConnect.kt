package com.example.dapp

import android.app.Application
import android.net.Uri
import com.example.BuildConfig
import com.example.crypto.TronAddress
import com.example.networking.TronNetwork
import com.reown.android.Core
import com.reown.android.CoreClient
import com.reown.android.relay.ConnectionType
import com.reown.walletkit.client.Wallet
import com.reown.walletkit.client.WalletKit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Application-scoped WalletConnect v2 wallet-side integration for TRON.
 * Private keys are never passed to Reown; all signing remains in OfflineSigner.
 */
class RayanWalletConnect(private val application: Application) :
    WalletKit.WalletDelegate,
    CoreClient.CoreDelegate {

    private val initialized = AtomicBoolean(false)
    private val projectId: String? = runCatching { BuildConfig.WALLETCONNECT_PROJECT_ID }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.startsWith("REPLACE_WITH_") }

    private val _isConfigured = MutableStateFlow(projectId != null)
    val isConfigured: StateFlow<Boolean> = _isConfigured.asStateFlow()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _connectionState = MutableStateFlow("Not connected")
    val connectionState: StateFlow<String> = _connectionState.asStateFlow()

    private val _pendingProposal = MutableStateFlow<Wallet.Model.SessionProposal?>(null)
    val pendingProposal: StateFlow<Wallet.Model.SessionProposal?> = _pendingProposal.asStateFlow()
    private val _pendingProposalVerification = MutableStateFlow<Wallet.Model.VerifyContext?>(null)
    val pendingProposalVerification: StateFlow<Wallet.Model.VerifyContext?> = _pendingProposalVerification.asStateFlow()

    private val _pendingRequest = MutableStateFlow<Wallet.Model.SessionRequest?>(null)
    private val _pendingRequestVerification = MutableStateFlow<Wallet.Model.VerifyContext?>(null)
    val pendingRequestVerification: StateFlow<Wallet.Model.VerifyContext?> = _pendingRequestVerification.asStateFlow()
    private val _lastSettledSession = MutableStateFlow<Wallet.Model.Session?>(null)
    private val _lastDeletedTopic = MutableStateFlow<String?>(null)
    val lastDeletedTopic: StateFlow<String?> = _lastDeletedTopic.asStateFlow()
    val lastSettledSession: StateFlow<Wallet.Model.Session?> = _lastSettledSession.asStateFlow()
    val pendingRequest: StateFlow<Wallet.Model.SessionRequest?> = _pendingRequest.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun initialize() {
        if (projectId == null || !initialized.compareAndSet(false, true)) return
        try {
            val metadata = Core.Model.AppMetaData(
                name = "Rayan Wallet",
                description = "Non-custodial TRON and USDT TRC20 wallet",
                url = "https://github.com/Artistrayan/Rayan-Wallet",
                icons = emptyList(),
                redirect = REDIRECT_URI,
                appLink = "",
                linkMode = false
            )
            CoreClient.initialize(
                application = application,
                projectId = projectId,
                metaData = metadata,
                connectionType = ConnectionType.AUTOMATIC,
                onError = { error ->
                    _lastError.value = error.throwable.message ?: "WalletConnect Core initialization failed"
                }
            )
            CoreClient.setDelegate(this)
            WalletKit.initialize(
                Wallet.Params.Init(core = CoreClient),
                onSuccess = {
                    WalletKit.setWalletDelegate(this)
                    _isInitialized.value = true
                    _connectionState.value = "Relay initialized"
                    _lastError.value = null
                    queuedDeepLink?.also { queuedDeepLink = null; pair(it) }
                },
                onError = { error ->
                    _isInitialized.value = false
                    _lastError.value = error.throwable.message ?: "WalletConnect initialization failed"
                }
            )
        } catch (error: Exception) {
            initialized.set(false)
            _isInitialized.value = false
            _lastError.value = error.message ?: "WalletConnect initialization failed"
        }
    }

    fun pair(uri: String, onResult: (Result<Unit>) -> Unit = {}) {
        if (!_isInitialized.value) {
            onResult(Result.failure(IllegalStateException("WalletConnect is not initialized. Check the Project ID in AI Studio Secrets.")))
            return
        }
        val cleanUri = uri.trim()
        if (!cleanUri.startsWith("wc:", ignoreCase = true) || cleanUri.length > MAX_URI_LENGTH) {
            onResult(Result.failure(IllegalArgumentException("Invalid WalletConnect v2 URI")))
            return
        }
        _lastError.value = null
        try {
            WalletKit.pair(
            Wallet.Params.Pair(cleanUri),
            onSuccess = {
                _connectionState.value = "Pairing request sent"
                onResult(Result.success(Unit))
            },
            onError = { error ->
                val throwable = error.throwable
                _lastError.value = throwable.message ?: "WalletConnect pairing failed"
                onResult(Result.failure(throwable))
            }
            )
        } catch (error: Exception) {
            _lastError.value = error.message ?: "WalletConnect pairing failed"
            onResult(Result.failure(error))
        }
    }

    private var queuedDeepLink: String? = null

    fun handleDeepLink(uri: Uri?) {
        if (uri == null) return
        val pairingUri = when {
            uri.scheme.equals("wc", ignoreCase = true) -> uri.toString()
            uri.scheme.equals("rayanwallet", ignoreCase = true) && uri.host == "wc" ->
                uri.getQueryParameter("uri")
            else -> null
        }
        if (!pairingUri.isNullOrBlank()) {
            if (projectId == null) {
                _lastError.value = "WalletConnect Project ID is not configured in AI Studio Secrets."
            } else if (_isInitialized.value) {
                pair(pairingUri)
            } else {
                queuedDeepLink = pairingUri
            }
        }
    }

    fun approveProposal(address: String, onResult: (Result<Unit>) -> Unit) {
        val proposal = _pendingProposal.value
            ?: return onResult(Result.failure(IllegalStateException("No pending connection request")))
        if (!_isInitialized.value) {
            return onResult(Result.failure(IllegalStateException("WalletConnect is not initialized")))
        }
        try {
            require(DAppSecurityAnalyzer.validateDAppUrl(proposal.url)) { "Only HTTPS DApp origins are allowed." }
            val verification = _pendingProposalVerification.value
            require(verification?.validation != Wallet.Model.Validation.INVALID && verification?.isScam != true) {
                "WalletConnect Verify marked this DApp as invalid or potentially malicious."
            }
            require(proposal.requiredNamespaces.keys.all { it == TRON_NAMESPACE }) {
                "This wallet only approves TRON namespace requests"
            }
            val requested = proposal.requiredNamespaces[TRON_NAMESPACE]
                ?: proposal.optionalNamespaces[TRON_NAMESPACE]
                ?: throw IllegalArgumentException("The DApp did not request the TRON namespace")
            val chainsRequested = requested.chains?.takeIf { it.isNotEmpty() } ?: SUPPORTED_CHAINS
            val chains = chainsRequested.filter { it in SUPPORTED_CHAINS }.distinct()
            require(chains.isNotEmpty()) { "The DApp requested an unsupported TRON network" }
            require(requested.methods.all { it in SUPPORTED_METHODS }) {
                "The DApp requires a signing method that this wallet does not support"
            }
            require(requested.events.isEmpty()) { "The DApp requires unsupported TRON events" }
            require(TronAddress.isValidBase58Address(address)) { "Active TRON account is invalid" }

            val supported = mapOf(
                TRON_NAMESPACE to Wallet.Model.Namespace.Session(
                    chains = chains,
                    accounts = chains.map { "$it:$address" },
                    methods = SUPPORTED_METHODS,
                    events = emptyList()
                )
            )
            val approvedNamespaces = WalletKit.generateApprovedNamespaces(
                sessionProposal = proposal,
                supportedNamespaces = supported
            )
            require(approvedNamespaces[TRON_NAMESPACE]?.accounts?.isNotEmpty() == true) {
                "No compatible TRON account could be approved"
            }
            WalletKit.approveSession(
                Wallet.Params.SessionApprove(
                    proposerPublicKey = proposal.proposerPublicKey,
                    namespaces = approvedNamespaces,
                    properties = mapOf("tron_method_version" to "v1")
                ),
                onSuccess = {
                    _pendingProposal.value = null
                    _pendingProposalVerification.value = null
                    _lastError.value = null
                    _connectionState.value = "DApp connected"
                    onResult(Result.success(Unit))
                },
                onError = { error ->
                    _lastError.value = error.throwable.message ?: "Could not approve DApp connection"
                    onResult(Result.failure(error.throwable))
                }
            )
        } catch (error: Exception) {
            _lastError.value = error.message ?: "Invalid DApp connection proposal"
            onResult(Result.failure(error))
        }
    }

    fun rejectProposal(onResult: (Result<Unit>) -> Unit = {}) {
        val proposal = _pendingProposal.value
            ?: return onResult(Result.failure(IllegalStateException("No pending connection request")))
        try {
            WalletKit.rejectSession(
            Wallet.Params.SessionReject(proposal.proposerPublicKey, "User rejected the connection"),
            onSuccess = {
                _pendingProposal.value = null
                _pendingProposalVerification.value = null
                onResult(Result.success(Unit))
            },
            onError = { error ->
                _lastError.value = error.throwable.message
                onResult(Result.failure(error.throwable))
            }
            )
        } catch (error: Exception) {
            _lastError.value = error.message ?: "Could not reject DApp connection"
            onResult(Result.failure(error))
        }
    }

    fun respondToRequest(request: Wallet.Model.SessionRequest, result: String, onResult: (Result<Unit>) -> Unit) {
        try {
            WalletKit.respondSessionRequest(
            Wallet.Params.SessionRequestResponse(
                sessionTopic = request.topic,
                jsonRpcResponse = Wallet.Model.JsonRpcResponse.JsonRpcResult(
                    id = request.request.id,
                    result = result
                )
            ),
            onSuccess = {
                if (_pendingRequest.value?.request?.id == request.request.id) {
                    _pendingRequest.value = null
                    _pendingRequestVerification.value = null
                }
                onResult(Result.success(Unit))
            },
            onError = { error ->
                _lastError.value = error.throwable.message ?: "Could not return the signature to the DApp"
                onResult(Result.failure(error.throwable))
            }
            )
        } catch (error: Exception) {
            _lastError.value = error.message ?: "Could not respond to DApp request"
            onResult(Result.failure(error))
        }
    }

    fun rejectRequest(request: Wallet.Model.SessionRequest, reason: String = "User rejected the request", onResult: (Result<Unit>) -> Unit = {}) {
        try {
            WalletKit.respondSessionRequest(
            Wallet.Params.SessionRequestResponse(
                sessionTopic = request.topic,
                jsonRpcResponse = Wallet.Model.JsonRpcResponse.JsonRpcError(
                    id = request.request.id,
                    code = 500,
                    message = reason.take(256)
                )
            ),
            onSuccess = {
                if (_pendingRequest.value?.request?.id == request.request.id) {
                    _pendingRequest.value = null
                    _pendingRequestVerification.value = null
                }
                onResult(Result.success(Unit))
            },
            onError = { error ->
                _lastError.value = error.throwable.message
                onResult(Result.failure(error.throwable))
            }
            )
        } catch (error: Exception) {
            _lastError.value = error.message ?: "Could not reject DApp request"
            onResult(Result.failure(error))
        }
    }

    fun activeSessions(): List<Wallet.Model.Session> =
        if (_isInitialized.value) runCatching { WalletKit.getListOfActiveSessions() }.getOrDefault(emptyList())
        else emptyList()

    fun disconnect(topic: String, onResult: (Result<Unit>) -> Unit = {}) {
        if (!_isInitialized.value) {
            onResult(Result.failure(IllegalStateException("WalletConnect is not initialized")))
            return
        }
        try {
            WalletKit.disconnectSession(
            Wallet.Params.SessionDisconnect(topic),
            onSuccess = { onResult(Result.success(Unit)) },
            onError = { error ->
                _lastError.value = error.throwable.message
                onResult(Result.failure(error.throwable))
            }
            )
        } catch (error: Exception) {
            _lastError.value = error.message ?: "Could not disconnect DApp session"
            onResult(Result.failure(error))
        }
    }

    fun clearError() { _lastError.value = null }

    override fun onSessionProposal(sessionProposal: Wallet.Model.SessionProposal, verifyContext: Wallet.Model.VerifyContext) {
        _pendingProposalVerification.value = verifyContext
        _pendingProposal.value = sessionProposal
        _lastError.value = null
    }

    override fun onSessionRequest(sessionRequest: Wallet.Model.SessionRequest, verifyContext: Wallet.Model.VerifyContext) {
        _pendingRequestVerification.value = verifyContext
        _pendingRequest.value = sessionRequest
        _lastError.value = null
    }

    override fun onSessionDelete(sessionDelete: Wallet.Model.SessionDelete) {
        _connectionState.value = "Session disconnected"
        _pendingRequest.value = null
        _pendingRequestVerification.value = null
        if (sessionDelete is Wallet.Model.SessionDelete.Success) {
            _lastDeletedTopic.value = sessionDelete.topic
        }
    }

    override fun onSessionExtend(session: Wallet.Model.Session) = Unit

    override fun onSessionSettleResponse(settleSessionResponse: Wallet.Model.SettledSessionResponse) {
        when (settleSessionResponse) {
            is Wallet.Model.SettledSessionResponse.Result -> {
                _connectionState.value = "DApp connected"
                _lastSettledSession.value = settleSessionResponse.session
            }
            is Wallet.Model.SettledSessionResponse.Error -> _lastError.value = settleSessionResponse.errorMessage
        }
    }

    override fun onSessionUpdateResponse(sessionUpdateResponse: Wallet.Model.SessionUpdateResponse) = Unit

    override fun onProposalExpired(proposal: Wallet.Model.ExpiredProposal) {
        _pendingProposal.value = null
        _pendingProposalVerification.value = null
        _lastError.value = "DApp connection request expired. Please reconnect."
    }

    override fun onRequestExpired(request: Wallet.Model.ExpiredRequest) {
        if (_pendingRequest.value?.request?.id == request.id) {
            _pendingRequest.value = null
            _pendingRequestVerification.value = null
        }
        _lastError.value = "DApp signing request expired."
    }

    override fun onConnectionStateChange(state: Wallet.Model.ConnectionState) {
        _connectionState.value = if (state.isAvailable) "Relay connected" else "Relay disconnected"
        if (!state.isAvailable) {
            _lastError.value = when (val reason = state.reason) {
                is Wallet.Model.ConnectionState.Reason.ConnectionFailed -> reason.throwable.message
                is Wallet.Model.ConnectionState.Reason.ConnectionClosed -> reason.message
                null -> null
            }
        }
    }

    override fun onError(error: Wallet.Model.Error) {
        _lastError.value = error.throwable.message ?: "WalletConnect protocol error"
    }

    @Suppress("DEPRECATION")
    override fun onPairingDelete(deletedPairing: Core.Model.DeletedPairing) = Unit
    @Suppress("DEPRECATION")
    override fun onPairingExpired(expiredPairing: Core.Model.ExpiredPairing) = Unit
    override fun onPairingState(pairingState: Core.Model.PairingState) {
        _connectionState.value = if (pairingState.isPairingState) "Pairing in progress" else "Relay ready"
    }

    companion object {
        const val REDIRECT_URI = "rayanwallet://wc"
        const val TRON_NAMESPACE = "tron"
        const val TRON_SIGN_TRANSACTION = "tron_signTransaction"
        const val TRON_SIGN_MESSAGE = "tron_signMessage"
        const val MAX_URI_LENGTH = 4096

        val SUPPORTED_METHODS = listOf(TRON_SIGN_TRANSACTION, TRON_SIGN_MESSAGE)
        val SUPPORTED_CHAINS = listOf(
            "tron:0x2b6653dc", // TRON Mainnet
            "tron:0x94a9059e", // TRON Nile
            "tron:0xcd8690dc"  // TRON Shasta
        )

        fun chainId(network: TronNetwork): String = when (network) {
            TronNetwork.MAINNET -> SUPPORTED_CHAINS[0]
            TronNetwork.NILE_TESTNET -> SUPPORTED_CHAINS[1]
            TronNetwork.SHASTA_TESTNET -> SUPPORTED_CHAINS[2]
        }

        fun networkId(chainId: String?): String? = when (chainId?.lowercase()) {
            SUPPORTED_CHAINS[0] -> TronNetwork.MAINNET.id
            SUPPORTED_CHAINS[1] -> TronNetwork.NILE_TESTNET.id
            SUPPORTED_CHAINS[2] -> TronNetwork.SHASTA_TESTNET.id
            else -> null
        }
    }
}
