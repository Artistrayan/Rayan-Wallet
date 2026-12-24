# Architecture (`ARCHITECTURE.md`)

- `com.example.walletcore`: Isolated pure-Kotlin cryptographic standards (`Bip39Generator`, `Bip39Wordlist`, `Bip32Generator`, `TronBip44`, `TronTransactionCodec`). Zero network/UI dependencies.
- `com.example.crypto`: Low-level primitives (`SecureMemory`, `HexUtils`, `AmountMath`, `TronCryptoUtils`, `TronAddress`, `TronSigner`).
- `com.example.security`: `SecureStorage`, `LocalAuthManager`, `BiometricHelper`, `IntrusionDetection`, `ProductionSafety`, `SecureLogger`.
- `com.example.qr`: `QrProtocol` (`RAYAN_QR_V2`) and `QrCodeBitmap` (ZXing).
- `com.example.cold`: Air-gapped signing domain (`ColdWalletManager`, `OfflineSigner`, `TransactionValidator`). Enforced zero imports from `networking` or `hot`.
- `com.example.networking`: `TronNetworkConfig`, `TronModels`, `TronRpcClient` (`TronRpcClientImpl` using OkHttp).
- `com.example.hot`: Online coordination (`HotWalletManager`, `OnlineBalanceChecker`).
- `com.example.hardware`: `HardwareWalletAdapter` + fail-closed `LedgerAdapter`.
- `com.example.dapp`: `DAppSecurityAnalyzer` (WalletConnect v2 URI validation, HTTPS checks, signing risk engine).
- `com.example.market`: `MarketAuthManager` (single-use TIP-191 auth challenge) and `EscrowService` (contract bytecode validator).
- `com.example.wallet`: `WalletModels`, Room `RayanDatabase` (non-secret local metadata & replay nonces).
- `com.example.ui`: Material 3 dark gold theme, EN/FA runtime strings, `WalletViewModel`, onboarding & wallet screens.
- `AppContainer` (`RayanWalletApplication`): Single application-scoped dependency graph ensuring shared auth/session state across every screen.
