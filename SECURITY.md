# Security Architecture (`SECURITY.md`)

- **Key Hierarchy:** Android Keystore master AES-256-GCM key (`rayan_wallet_master_key`, StrongBox attempted on API 28+, explicit TEE fallback) wraps a 32-byte random KDS. `PBKDF2WithHmacSHA256(pinChars, kds, 100_000, 256)` derives the AppKey that encrypts the 64-byte BIP-39 seed and optional encrypted mnemonic backup.
- **Fail-Closed Design:** No software fallback key exists in production code. Missing/corrupted ciphertext fails authentication closed and leaves `sessionSeed` null.
- **PIN Protection:** Constant-time comparison (`MessageDigest.isEqual`), persistent synchronous `.commit()` lockout after 5 failures with exponential backoff (30s base).
- **Biometrics:** `BiometricPrompt` (`BIOMETRIC_STRONG`) unlocks a separate Keystore-bound AES-256-GCM key (`rayan_wallet_bio_key`) configured with `setInvalidatedByBiometricEnrollment(true)`.
- **Device Hardening:** `FLAG_SECURE`, `allowBackup="false"`, strict `backup_rules.xml` & `data_extraction_rules.xml`, `usesCleartextTraffic="false"`, HTTPS-only `network_security_config.xml`, R8/ProGuard rules stripping verbose logs.
- **Redacted Logging:** `SecureLogger` blocks sensitive keywords and redacts 40+ char hex strings; disabled in release builds.

## Honest Limitations
1. Pure Kotlin/ART cannot guarantee zero residual heap copies across garbage collection cycles without native JNI `mlock`.
2. Software root/debugger/emulator heuristics in `IntrusionDetection` can be bypassed on a fully compromised OS.
3. Hardware-backed key status depends on device OEM hardware (StrongBox vs TEE vs software) and is reported accurately via `KeyInfo`.
