# Testing (`TESTING.md`)

All local tests run on the JVM via JUnit 4 + Robolectric (no Android Emulator or ADB is available in this cloud build environment):
- `SecurityArchitectureTest`: Cold isolation check, locked-state gating, persistent PIN lockout across restarts, session seed clearing, corrupted ciphertext fail-closed behavior, PIN change re-encryption, and Mainnet/Escrow safety gates.
- `RayanWalletProtocolTest`: Official Keccak-256 vector, Base58Check/ABI round-trip, `AmountMath` exact arithmetic & invalid input rejection, 24-word BIP-39, `TronTransactionCodec` TRX/USDT protobuf round-trip, `RAYAN_QR_V2` tampering/expiry/network/size/replay tests, `DAppSecurityAnalyzer` checks, and `MarketAuthManager` single-use challenge auth.
- `WalletCoreTest`, `CryptoCoreTest`, `OnboardingTest`: BIP-39/BIP-32/BIP-44 TRON vectors, ECDSA signing format, uniqueness, and restoration consistency.

Run via:
```bash
./gradlew :app:testDebugUnitTest
```

## Not Verified in Cloud Environment
- Live Nile Testnet / Mainnet transaction broadcasts (requires external network access and a funded testnet key).
- Physical Ledger hardware USB-HID / BLE signing.
- Android Emulator / device UI screenshot inspection or StrongBox attestation on physical hardware.
