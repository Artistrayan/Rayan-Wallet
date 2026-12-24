# WalletConnect v2 — TRON wallet integration

Rayan Wallet uses the official Reown Android WalletKit SDK. WalletConnect is initialized at application startup only when `WALLETCONNECT_PROJECT_ID` is available through the Secrets Gradle Plugin.

## Required configuration

Set `WALLETCONNECT_PROJECT_ID` in Google AI Studio Secrets. The Gradle configuration bridges the three supported environment variables into the ignored `.env` properties file before the Secrets Gradle Plugin generates `BuildConfig`; no secret values are printed or committed. Do not commit `.env` or paste the Project ID into source code. `.env.example` documents the supported variable names.

## Supported TRON networks

| Network | CAIP-2 chain ID |
| --- | --- |
| TRON Mainnet | `tron:0x2b6653dc` |
| TRON Nile | `tron:0x94a9059e` |
| TRON Shasta | `tron:0xcd8690dc` |

The approved namespace is `tron`; sessions advertise `tron_method_version: v1`.

## Supported wallet methods

- `tron_signTransaction`
- `tron_signMessage`

Every request is presented for explicit user review. Transaction signing independently decodes `raw_data_hex`, checks the requested chain and account, runs the transaction validator, and signs through the existing local `OfflineSigner`. Message signing uses TRON TIP-191. Private keys and seed material are never passed to WalletKit.

WalletConnect `tron_signTransaction` returns a signed transaction to the DApp; it does not broadcast it. The optional `tron_sendTransaction` and `tron_getBalance` methods are not advertised. Mainnet transaction signing remains disabled by `ProductionSafety.isMainnetSigningEnabled` until the security review and live-network verification are completed. Nile is the default test network.

## Pairing and session management

Paste a WalletConnect v2 URI in the DApps screen, or open a supported `wc:` / `rayanwallet://wc?uri=...` deep link. The app reads the DApp metadata and requested TRON permissions from the actual session proposal; the user must approve or reject it. Active sessions are persisted in Room and can be disconnected from the Connected DApps screen. Incoming signing requests bring the app to the DApps screen and require individual approval.

The Android CI workflow runs unit tests and assembles a debug APK on an x86-64 GitHub Actions runner. Local ARM64 build containers cannot execute Google's x86-64 AAPT2 binary, so local Kotlin compilation is not a substitute for the full CI build.
