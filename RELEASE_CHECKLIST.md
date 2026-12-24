# Release Checklist (`RELEASE_CHECKLIST.md`)

Before enabling Mainnet broadcasting (`ProductionSafety.isMainnetBroadcastEnabled = true`) or live Escrow (`ProductionSafety.isRealEscrowEnabled = true`):
- [ ] Independent third-party cryptography & Android security audit completed.
- [ ] Live Nile Testnet end-to-end TRX and USDT TRC20 send/confirm/solidified broadcast verified with explorer txIDs.
- [ ] Air-gapped Hot/Cold QR signing verified across two physical Android devices.
- [ ] StrongBox / TEE `KeyInfo` and `BiometricPrompt` verified on physical Android devices (API 28–36).
- [ ] Camera QR scanner integrated and tested if camera scanning UX is desired (currently paste/display QR via ZXing).
- [ ] Audited Rayan Escrow smart contract deployed, bytecode SHA-256 pinned, and end-to-end deposit/release/dispute/refund tested on Nile Testnet.
- [ ] `TRON_MAINNET_API_KEY` / backend RPC proxy deployed (avoid embedding high-privilege keys in public APKs).
- [ ] `WALLETCONNECT_PROJECT_ID` configured and live relay integration tested.
- [ ] Release upload keystore configured via secure CI environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) and R8 release APK regression-tested.
- [ ] Physical Ledger USB/BLE APDU integration tested before enabling hardware wallet mode.
