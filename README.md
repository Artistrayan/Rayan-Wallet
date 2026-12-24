# Rayan Wallet

Production-oriented, non-custodial TRON & USDT TRC20 Android cryptocurrency wallet built with Kotlin, Jetpack Compose, Material Design 3, and BouncyCastle.

## Key Capabilities
- **Non-Custodial HD Wallet:** BIP-39 (12/24 words with NFKD normalization), BIP-32, BIP-44 (`m/44'/195'/0'/0/index`), SECP256K1, Keccak-256, Base58Check, multi-account naming/switching.
- **Android Security:** Android Keystore AES-256-GCM (StrongBox preferred with explicit TEE fallback), PBKDF2-HMAC-SHA256 (100,000 iterations), persistent exponential PIN lockout, `BiometricPrompt` bound to Keystore `CryptoObject`, `FLAG_SECURE`, auto-lock on background timeout, disabled Android backup, redacted logging, R8 release rules.
- **Real TRON & USDT TRC20:** OkHttp TronGrid client supporting Mainnet, Nile Testnet (default), and Shasta Testnet. Exact integer base-unit arithmetic (`BigInteger` / Sun, never `Float`/`Double`).
- **Offline Signing & Hot/Cold Separation:** Pure-Kotlin TRON protobuf encoder/independent decoder (`TronTransactionCodec`) with `RAYAN_QR_V2` versioned QR protocol (network binding, `txID` verification, SHA-256 checksum, expiration, persistent Room anti-replay store).
- **Hardware Wallet Boundary:** Fail-closed `HardwareWalletAdapter` / `LedgerAdapter` awaiting physical USB/BLE Ledger device testing.
- **DApp & Market/Escrow:** WalletConnect v2 URI validation, HTTPS-only origins, unlimited approval & network mismatch warnings, domain-separated single-use TIP-191 Rayan Market auth challenge, and Escrow contract bytecode validator.
- **Bilingual UI:** Obsidian black, graphite, and restrained gold Material 3 theme with bundled Google Fonts (`Space Grotesk`, `Inter`, `JetBrains Mono`, `Vazirmatn`) and instant English (LTR) / Persian (RTL) switching.

## Environment Configuration
Configure optional API keys in the AI Studio Secrets panel (referenced via `.env.example` / `BuildConfig` — never commit real keys or use `local.properties`):
- `TRON_MAINNET_API_KEY`
- `TRON_NILE_API_KEY`
- `WALLETCONNECT_PROJECT_ID`

## Safety Gates
Mainnet transaction broadcasting (`ProductionSafety.isMainnetBroadcastEnabled`) and live Escrow transactions (`ProductionSafety.isRealEscrowEnabled`) remain **disabled by default** until formal audit, live testnet verification, and release checklist approval pass.


## Security architecture

See [AEGIS_SECURITY.md](AEGIS_SECURITY.md) for the Rayan Vault isolation boundary, implemented controls, explicit limitations, and adversarial test plan.
