# Threat Model (`THREAT_MODEL.md`)

| Threat | Mitigation | Residual Risk |
|---|---|---|
| Local device theft / offline brute force | KDS bound to Android Keystore + PBKDF2-HMAC-SHA256 (100k) + persistent lockout | Weak 6-digit PIN if Keystore is compromised on rooted hardware |
| Malicious Hot Wallet / spoofed tx UI | Cold Wallet independently decodes raw protobuf bytes (`TronTransactionCodec`) & checks `txID` | Compromised OS on Cold device itself |
| QR replay / tampering / cross-network | `RAYAN_QR_V2` SHA-256 checksum, `txID` recomputation, expiration, network ID binding, Room `ReplayNonceStore` | Clock manipulation on offline device |
| Unlimited TRC20 approval / phishing DApp | `DAppSecurityAnalyzer` raises critical alerts for `MAX_UINT256`, unverified contracts, network mismatch | User ignoring explicit warnings |
| Screenshot / cloud backup extraction | `FLAG_SECURE`, `allowBackup="false"`, excluded cloud backup & device transfer rules | Physical camera photographing screen |
| Log leakage | `SecureLogger` keyword + hex redaction, release log stripping | External OS instrumentation |
| Mainnet accidental loss before audit | `ProductionSafety.isMainnetBroadcastEnabled = false` and `isRealEscrowEnabled = false` | Must be lifted only after checklist passes |
