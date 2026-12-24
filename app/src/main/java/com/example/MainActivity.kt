package com.example

import android.os.Bundle
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.WalletViewModel
import com.example.ui.i18n.LocalWalletStrings
import com.example.ui.i18n.ProvideWalletStrings
import com.example.ui.onboarding.*
import com.example.ui.screens.*
import com.example.ui.theme.RayanWalletTheme
import com.example.wallet.AppLanguage

object WalletRoutes {
    const val ONBOARDING = "onboarding"
    const val CREATE_WALLET = "create_wallet"
    const val VERIFY_BACKUP = "verify_backup"
    const val RESTORE_WALLET = "restore_wallet"
    const val PIN_SETUP = "pin_setup"
    const val BIOMETRIC_SETUP = "biometric_setup"
    const val PIN_LOGIN = "pin_login"

    const val DASHBOARD = "dashboard"
    const val ASSETS = "assets"
    const val ASSET_DETAIL = "asset_detail/{symbol}"
    const val RECEIVE = "receive/{symbol}"
    const val SEND = "send/{symbol}"
    const val TX_CONFIRM = "tx_confirm"
    const val TX_HISTORY = "tx_history"
    const val TX_DETAILS = "tx_details"

    const val DAPPS = "dapps"
    const val CONNECTED_DAPPS = "connected_dapps"
    const val SECURITY = "security"
    const val BACKUP_RECOVERY = "backup_recovery"
    const val ACCOUNTS = "accounts"
    const val NETWORKS = "networks"
    const val HOT_COLD = "hot_cold"
    const val ESCROW = "escrow"
    const val SETTINGS = "settings"

    fun assetDetail(symbol: String) = "asset_detail/$symbol"
    fun receive(symbol: String) = "receive/$symbol"
    fun send(symbol: String) = "send/$symbol"
}

class MainActivity : FragmentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Prevent screenshots, screen recording, and task-switcher snapshots in release builds.
        // Debug builds omit FLAG_SECURE so virtual/streaming emulator previews can render the UI.
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }

        appContainer = (application as RayanWalletApplication).container
        appContainer.walletConnect.handleDeepLink(intent?.data)
        val startDestination = if (appContainer.authManager.hasPin()) {
            WalletRoutes.PIN_LOGIN
        } else {
            WalletRoutes.ONBOARDING
        }

        enableEdgeToEdge()
        setContent {
            val vm: WalletViewModel = viewModel(factory = WalletViewModel.Factory(appContainer))
            val language by vm.selectedLanguage.collectAsStateWithLifecycle()
            val isLocked by vm.isLocked.collectAsStateWithLifecycle()

            RayanWalletTheme(language = language) {
                ProvideWalletStrings(language = language) {
                    RayanWalletApp(
                        vm = vm,
                        startDestination = startDestination,
                        isLocked = isLocked
                    )
                }
            }
        }
    }


    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::appContainer.isInitialized) appContainer.walletConnect.handleDeepLink(intent.data)
    }

    override fun onStop() {
        super.onStop()
        if (::appContainer.isInitialized) {
            appContainer.authManager.onAppBackgrounded()
        }
    }

    override fun onStart() {
        super.onStart()
        if (::appContainer.isInitialized) {
            appContainer.authManager.onAppForegrounded()
            appContainer.intrusionDetection.checkAndLockOnCriticalThreat()
        }
    }
}

@Composable
private fun RayanWalletApp(
    vm: WalletViewModel,
    startDestination: String,
    isLocked: Boolean
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val s = LocalWalletStrings.current

    val activeAccount by vm.activeAccount.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val network by vm.selectedNetwork.collectAsStateWithLifecycle()
    val language by vm.selectedLanguage.collectAsStateWithLifecycle()
    val mode by vm.walletMode.collectAsStateWithLifecycle()
    val autoLock by vm.autoLockTimeout.collectAsStateWithLifecycle()
    val overviewState by vm.overviewState.collectAsStateWithLifecycle()
    val historyState by vm.historyState.collectAsStateWithLifecycle()
    val selectedTx by vm.selectedTx.collectAsStateWithLifecycle()
    val pendingSend by vm.pendingSend.collectAsStateWithLifecycle()
    val lastExportedQr by vm.lastExportedUnsignedQr.collectAsStateWithLifecycle()
    val lastBroadcast by vm.lastBroadcast.collectAsStateWithLifecycle()
    val coldReview by vm.coldReview.collectAsStateWithLifecycle()
    val dappSessions by vm.dappSessions.collectAsStateWithLifecycle()
    val pendingWalletConnectProposal by vm.pendingWalletConnectProposal.collectAsStateWithLifecycle()
    val pendingWalletConnectVerification by vm.walletConnect.pendingProposalVerification.collectAsStateWithLifecycle()
    val walletConnectReview by vm.walletConnectReview.collectAsStateWithLifecycle()
    val walletConnectConfigured by vm.walletConnect.isConfigured.collectAsStateWithLifecycle()
    val walletConnectState by vm.walletConnect.connectionState.collectAsStateWithLifecycle()
    val walletConnectError by vm.walletConnect.lastError.collectAsStateWithLifecycle()
    val escrowActivity by vm.escrowActivity.collectAsStateWithLifecycle()
    val securityReport by vm.securityReport.collectAsStateWithLifecycle()
    val lastEscrowValidation by vm.lastEscrowValidation.collectAsStateWithLifecycle()
    val lastMarketAuth by vm.lastMarketAuth.collectAsStateWithLifecycle()

    // Automatically route back to PIN Login if wallet becomes locked while on an authenticated route
    val publicRoutes = remember {
        setOf(
            WalletRoutes.ONBOARDING,
            WalletRoutes.CREATE_WALLET,
            WalletRoutes.VERIFY_BACKUP,
            WalletRoutes.RESTORE_WALLET,
            WalletRoutes.PIN_SETUP,
            WalletRoutes.BIOMETRIC_SETUP,
            WalletRoutes.PIN_LOGIN
        )
    }
    LaunchedEffect(isLocked, currentRoute) {
        if (isLocked && currentRoute != null && currentRoute !in publicRoutes) {
            navController.navigate(WalletRoutes.PIN_LOGIN) {
                popUpTo(0) { inclusive = true }
            }
        }
    }
    LaunchedEffect(isLocked, pendingWalletConnectProposal, walletConnectReview, walletConnectError) {
        if (!isLocked && (pendingWalletConnectProposal != null || walletConnectReview != null || walletConnectError != null) &&
            currentRoute != WalletRoutes.DAPPS
        ) {
            navController.navigate(WalletRoutes.DAPPS) { launchSingleTop = true }
        }
    }

    val topLevelTabs = remember {
        setOf(WalletRoutes.DASHBOARD, WalletRoutes.ASSETS, WalletRoutes.DAPPS, WalletRoutes.SECURITY)
    }
    val showBottomBar = currentRoute in topLevelTabs

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    NavigationBarItem(
                        selected = currentRoute == WalletRoutes.DASHBOARD,
                        onClick = {
                            navController.navigate(WalletRoutes.DASHBOARD) {
                                popUpTo(WalletRoutes.DASHBOARD) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = s.navHome) },
                        label = { Text(s.navHome) },
                        modifier = Modifier.testTag("nav_home")
                    )
                    NavigationBarItem(
                        selected = currentRoute == WalletRoutes.ASSETS,
                        onClick = {
                            navController.navigate(WalletRoutes.ASSETS) {
                                popUpTo(WalletRoutes.DASHBOARD) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.PieChart, contentDescription = s.navAssets) },
                        label = { Text(s.navAssets) },
                        modifier = Modifier.testTag("nav_assets")
                    )
                    NavigationBarItem(
                        selected = currentRoute == WalletRoutes.DAPPS,
                        onClick = {
                            navController.navigate(WalletRoutes.DAPPS) {
                                popUpTo(WalletRoutes.DASHBOARD) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.Explore, contentDescription = s.navDApps) },
                        label = { Text(s.navDApps) },
                        modifier = Modifier.testTag("nav_dapps")
                    )
                    NavigationBarItem(
                        selected = currentRoute == WalletRoutes.SECURITY,
                        onClick = {
                            navController.navigate(WalletRoutes.SECURITY) {
                                popUpTo(WalletRoutes.DASHBOARD) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.Shield, contentDescription = s.navSecurity) },
                        label = { Text(s.navSecurity) },
                        modifier = Modifier.testTag("nav_security")
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
        ) {
            composable(WalletRoutes.ONBOARDING) {
                OnboardingScreen(
                    language = language,
                    onToggleLanguage = {
                        vm.setLanguage(if (language == AppLanguage.ENGLISH) AppLanguage.PERSIAN else AppLanguage.ENGLISH)
                    },
                    onCreateWallet = { navController.navigate(WalletRoutes.CREATE_WALLET) },
                    onRestoreWallet = { navController.navigate(WalletRoutes.RESTORE_WALLET) }
                )
            }
            composable(WalletRoutes.CREATE_WALLET) {
                CreateWalletScreen(
                    authManager = vm.container.authManager,
                    onContinueToVerify = { navController.navigate(WalletRoutes.VERIFY_BACKUP) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.VERIFY_BACKUP) {
                VerifyBackupScreen(
                    authManager = vm.container.authManager,
                    onVerified = { navController.navigate(WalletRoutes.PIN_SETUP) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.RESTORE_WALLET) {
                RestoreWalletScreen(
                    authManager = vm.container.authManager,
                    onRestored = { navController.navigate(WalletRoutes.PIN_SETUP) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.PIN_SETUP) {
                PinSetupScreen(
                    authManager = vm.container.authManager,
                    onPinSetupComplete = {
                        vm.ensureDefaultAccountExists()
                        navController.navigate(WalletRoutes.BIOMETRIC_SETUP) {
                            popUpTo(WalletRoutes.ONBOARDING) { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.BIOMETRIC_SETUP) {
                BiometricSetupScreen(
                    authManager = vm.container.authManager,
                    onDone = {
                        navController.navigate(WalletRoutes.DASHBOARD) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }
            composable(WalletRoutes.PIN_LOGIN) {
                PinLoginScreen(
                    authManager = vm.container.authManager,
                    onAuthenticated = {
                        navController.navigate(WalletRoutes.DASHBOARD) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }
            composable(WalletRoutes.DASHBOARD) {
                DashboardScreen(
                    activeAccount = activeAccount,
                    network = network,
                    mode = mode,
                    overviewState = overviewState,
                    onRefresh = { vm.refreshNetworkData() },
                    onOpenSend = { navController.navigate(WalletRoutes.send(it)) },
                    onOpenReceive = { navController.navigate(WalletRoutes.receive(it)) },
                    onOpenHistory = { navController.navigate(WalletRoutes.TX_HISTORY) },
                    onOpenHotCold = { navController.navigate(WalletRoutes.HOT_COLD) },
                    onOpenNetworks = { navController.navigate(WalletRoutes.NETWORKS) },
                    onOpenAccounts = { navController.navigate(WalletRoutes.ACCOUNTS) },
                    onOpenAssetDetail = { navController.navigate(WalletRoutes.assetDetail(it)) },
                    onOpenEscrow = { navController.navigate(WalletRoutes.ESCROW) },
                    onLockNow = { vm.lockWallet() }
                )
            }
            composable(WalletRoutes.ASSETS) {
                AssetListScreen(
                    overviewState = overviewState,
                    network = network,
                    onSelectAsset = { navController.navigate(WalletRoutes.assetDetail(it)) }
                )
            }
            composable(
                route = WalletRoutes.ASSET_DETAIL,
                arguments = listOf(navArgument("symbol") { type = NavType.StringType })
            ) { entry ->
                val symbol = entry.arguments?.getString("symbol") ?: "USDT"
                AssetDetailScreen(
                    symbol = symbol,
                    network = network,
                    overviewState = overviewState,
                    onSend = { navController.navigate(WalletRoutes.send(symbol)) },
                    onReceive = { navController.navigate(WalletRoutes.receive(symbol)) },
                    onHistory = { navController.navigate(WalletRoutes.TX_HISTORY) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = WalletRoutes.RECEIVE,
                arguments = listOf(navArgument("symbol") { type = NavType.StringType })
            ) { entry ->
                val symbol = entry.arguments?.getString("symbol") ?: "USDT"
                ReceiveScreen(
                    symbol = symbol,
                    activeAccount = activeAccount,
                    network = network,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = WalletRoutes.SEND,
                arguments = listOf(navArgument("symbol") { type = NavType.StringType })
            ) { entry ->
                val symbol = entry.arguments?.getString("symbol") ?: "USDT"
                SendScreen(
                    initialAsset = symbol,
                    network = network,
                    onPrepareDraft = { asset, to, amt, feeLimit, onErr ->
                        vm.prepareTransferDraft(
                            assetSymbol = asset,
                            toAddress = to,
                            amountInput = amt,
                            feeLimitTrxInput = feeLimit,
                            onReady = { navController.navigate(WalletRoutes.TX_CONFIRM) },
                            onError = onErr
                        )
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.TX_CONFIRM) {
                TransactionConfirmationScreen(
                    draft = pendingSend,
                    exportedQr = lastExportedQr,
                    broadcastOutcome = lastBroadcast,
                    onExportColdQr = { onErr ->
                        vm.exportDraftAsColdQr { it.onFailure { e -> onErr(e.message ?: "QR export failed") } }
                    },
                    onSignAndBroadcast = { onErr ->
                        vm.signAndBroadcastPendingDraft { it.onFailure { e -> onErr(e.message ?: "Broadcast failed") } }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.TX_HISTORY) {
                TransactionHistoryScreen(
                    historyState = historyState,
                    onSelectTx = {
                        vm.selectTx(it)
                        navController.navigate(WalletRoutes.TX_DETAILS)
                    },
                    onRefresh = { vm.refreshNetworkData() },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.TX_DETAILS) {
                TransactionDetailsScreen(
                    tx = selectedTx,
                    network = network,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.DAPPS) {
                DAppConnectScreen(
                    relayConfigured = walletConnectConfigured,
                    connectionState = walletConnectState,
                    lastError = walletConnectError,
                    pendingProposal = pendingWalletConnectProposal,
                    proposalVerification = pendingWalletConnectVerification,
                    activeAddress = activeAccount?.address,
                    requestReview = walletConnectReview,
                    onPair = { uri, callback -> vm.pairWalletConnect(uri, callback) },
                    onApproveProposal = { callback -> vm.approveWalletConnectProposal(callback) },
                    onRejectProposal = { callback -> vm.rejectWalletConnectProposal(callback) },
                    onApproveRequest = { callback -> vm.approveWalletConnectRequest(callback) },
                    onRejectRequest = { callback -> vm.rejectWalletConnectRequest(callback) },
                    onClearError = { vm.walletConnect.clearError() },
                    onOpenConnected = { navController.navigate(WalletRoutes.CONNECTED_DAPPS) }
                )
            }
            composable(WalletRoutes.CONNECTED_DAPPS) {
                ConnectedDAppsScreen(
                    sessions = dappSessions,
                    onRevoke = { vm.revokeDAppSession(it) },
                    onRevokeAll = { vm.revokeAllDApps() },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.SECURITY) {
                SecurityCenterScreen(
                    securityReport = securityReport,
                    authManager = vm.container.authManager,
                    onRefreshReport = { vm.refreshSecurityReport() },
                    onOpenBackup = { navController.navigate(WalletRoutes.BACKUP_RECOVERY) },
                    onOpenAccounts = { navController.navigate(WalletRoutes.ACCOUNTS) },
                    onOpenNetworks = { navController.navigate(WalletRoutes.NETWORKS) },
                    onOpenHotCold = { navController.navigate(WalletRoutes.HOT_COLD) },
                    onOpenSettings = { navController.navigate(WalletRoutes.SETTINGS) }
                )
            }
            composable(WalletRoutes.BACKUP_RECOVERY) {
                BackupRecoveryScreen(
                    authManager = vm.container.authManager,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.ACCOUNTS) {
                AccountManagementScreen(
                    accounts = accounts,
                    onCreateAccount = { name -> vm.createNextAccount(name) {} },
                    onSwitchAccount = { vm.switchAccount(it) },
                    onRenameAccount = { id, newName -> vm.renameAccount(id, newName) },
                    onImportWatchOnlyAddress = { name, address, onResult ->
                        vm.importWatchOnlyAddress(name, address, onResult)
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.NETWORKS) {
                NetworkSelectionScreen(
                    selectedNetwork = network,
                    onSelectNetwork = { vm.selectNetwork(it) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.HOT_COLD) {
                HotColdWalletScreen(
                    mode = mode,
                    network = network,
                    coldReview = coldReview,
                    onChangeMode = { vm.setWalletMode(it) },
                    onParseColdQr = { payload, onErr ->
                        vm.parseColdQr(payload) { it.onFailure { e -> onErr(e.message ?: "Invalid QR") } }
                    },
                    onSignColdPackage = { onOk, onErr ->
                        vm.signColdReviewPackage { res ->
                            res.onSuccess(onOk).onFailure { onErr(it.message ?: "Signing failed") }
                        }
                    },
                    onBroadcastSignedQr = { payload, onRes ->
                        vm.broadcastSignedQr(payload, onRes)
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.ESCROW) {
                EscrowActivityScreen(
                    network = network,
                    activity = escrowActivity,
                    validation = lastEscrowValidation,
                    lastAuth = lastMarketAuth,
                    onValidateContract = { addr -> vm.validateEscrowContract(addr) {} },
                    onSignMarketAuth = { onErr ->
                        vm.signMarketAuthChallenge { it.onFailure { e -> onErr(e.message ?: "Challenge sign failed") } }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(WalletRoutes.SETTINGS) {
                SettingsScreen(
                    language = language,
                    autoLockTimeout = autoLock,
                    onSelectLanguage = { vm.setLanguage(it) },
                    onSelectAutoLock = { vm.setAutoLockTimeout(it) },
                    onResetWallet = {
                        vm.resetWallet {
                            navController.navigate(WalletRoutes.ONBOARDING) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
