package com.example

import android.app.Application
import android.content.Context
import com.example.cold.ColdWalletManager
import com.example.cold.OfflineSigner
import com.example.dapp.RayanWalletConnect
import com.example.hot.HotWalletManager
import com.example.hot.OnlineBalanceChecker
import com.example.market.EscrowService
import com.example.market.MarketAuthManager
import com.example.networking.TronNetwork
import com.example.networking.TronRpcClient
import com.example.networking.TronRpcClientImpl
import com.example.security.IntrusionDetection
import com.example.security.LocalAuthManager
import com.example.wallet.AppLanguage
import com.example.wallet.RayanDatabase
import com.example.wallet.RoomReplayNonceStore
import com.example.wallet.WalletOperationMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Application-scoped manual dependency container.
 * Fixes the critical bug where separate screens constructed isolated LocalAuthManager instances
 * and could not share unlocked sessionSeed state.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val settingsPrefs = appContext.getSharedPreferences("rayan_app_settings", Context.MODE_PRIVATE)

    val database: RayanDatabase by lazy { RayanDatabase.getInstance(appContext) }
    val walletConnect = RayanWalletConnect(appContext as Application)
    val authManager: LocalAuthManager = LocalAuthManager(appContext)
    val intrusionDetection: IntrusionDetection = IntrusionDetection(appContext, authManager)

    val rpcClient: TronRpcClient = TronRpcClientImpl()
    val balanceChecker: OnlineBalanceChecker = OnlineBalanceChecker(rpcClient)
    val hotWalletManager: HotWalletManager = HotWalletManager(authManager, balanceChecker, rpcClient)

    // Cold wallet remains strictly isolated from networking / hot wallet layers
    val offlineSigner: OfflineSigner = OfflineSigner(authManager) { intrusionDetection.checkSigningAllowed() }
    val coldWalletManager: ColdWalletManager = ColdWalletManager(
        authManager = authManager,
        offlineSigner = offlineSigner,
        replayStore = RoomReplayNonceStore(database.replayNonceDao())
    )

    val marketAuthManager: MarketAuthManager = MarketAuthManager(offlineSigner)
    val escrowService: EscrowService = EscrowService(rpcClient)

    private val _selectedNetwork = MutableStateFlow(
        TronNetwork.fromId(settingsPrefs.getString(KEY_NETWORK, TronNetwork.NILE_TESTNET.id))
    )
    val selectedNetwork: StateFlow<TronNetwork> = _selectedNetwork.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(
        AppLanguage.fromCode(settingsPrefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.code))
    )
    val selectedLanguage: StateFlow<AppLanguage> = _selectedLanguage.asStateFlow()

    private val _walletMode = MutableStateFlow(
        if (settingsPrefs.getString(KEY_MODE, "HOT") == "COLD") WalletOperationMode.COLD_OFFLINE
        else WalletOperationMode.HOT_ONLINE
    )
    val walletMode: StateFlow<WalletOperationMode> = _walletMode.asStateFlow()

    fun setSelectedNetwork(network: TronNetwork) {
        settingsPrefs.edit().putString(KEY_NETWORK, network.id).commit()
        _selectedNetwork.value = network
    }

    fun setLanguage(language: AppLanguage) {
        settingsPrefs.edit().putString(KEY_LANGUAGE, language.code).commit()
        _selectedLanguage.value = language
    }

    fun setWalletMode(mode: WalletOperationMode) {
        settingsPrefs.edit().putString(KEY_MODE, if (mode == WalletOperationMode.COLD_OFFLINE) "COLD" else "HOT").commit()
        _walletMode.value = mode
    }

    companion object {
        private const val KEY_NETWORK = "selected_network"
        private const val KEY_LANGUAGE = "selected_language"
        private const val KEY_MODE = "wallet_mode"
    }
}

class RayanWalletApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.walletConnect.initialize()
    }
}
