# AEGIS / Rayan Vault Security Architecture

## Current implementation boundary

Rayan Wallet is the network-enabled transaction builder and broadcaster. Rayan Vault is a separate Android application with a distinct package/UID. Vault's merged manifest is checked in CI for the absence of both `INTERNET` and `ACCESS_NETWORK_STATE`.

The two applications exchange only versioned QR payloads:
1. Wallet exports an unsigned transaction envelope.
2. Vault parses the raw TRON transaction again and independently validates it.
3. The user approves the displayed transaction inside Vault.
4. Vault returns a signed envelope. It never returns a seed or private key.
5. Wallet verifies the transaction ID and recovers the signer address from the signature before asking the TRON RPC client to broadcast.

The `:walletcore` module contains shared cryptographic/protocol code only. It is not a shared storage module and does not contain wallet secrets.

## Implemented controls

- Vault is a separate Android application/package with `allowBackup=false` and no network permissions.
- Vault creates or restores BIP-39 wallets locally and derives TRON BIP-44 account index zero.
- Seed storage uses AES-256-GCM. A random KDS is wrapped by Android Keystore; a 512-bit PBKDF2-HMAC-SHA256 derivation (600,000 iterations) binds the 8–12 digit Vault PIN and KDS to a verifier and seed-encryption key.
- Wallet creation fails closed unless Android Keystore reports StrongBox or TEE hardware backing.
- PIN failures use persistent exponential lockout.
- Vault locks and clears its active seed and pending recovery draft when the Activity stops.
- Vault windows use `FLAG_SECURE` to block screenshots and recents snapshots.
- Before signing, Vault checks device-risk indicators and requires a hardware-backed Keystore.
- Transaction policy currently permits Nile testnet native TRX transfers and the verified Nile USDT TRC-20 transfer contract only. Unknown contracts, approval calls, unlimited approvals, expired requests, invalid owners, invalid nonces, oversized payloads, and excessive fee limits are rejected.
- Vault re-decodes raw transaction bytes and re-runs policy validation immediately before signing. It reserves a nonce/txID pair before signing; a failed attempt consumes that request.
- Wallet-side broadcasting independently recomputes txID and verifies that the recovered signature address equals the transaction owner and the signer claimed by the QR envelope.
- Mainnet signing and broadcasting remain disabled.

## AEGIS signing policy

The legacy signer inside the network-enabled Wallet app is disabled. New transaction signatures must be created in Rayan Vault. WalletConnect signing and in-app market challenge signing therefore remain unavailable until a secure Vault handoff is implemented for those protocols.

## Explicit limitations

- A separate app on the same Android phone has a separate UID and app sandbox, but still shares the Android kernel, OS, hardware, and user session. A second, dedicated offline device provides stronger isolation.
- Root/debugger/emulator detection is heuristic and can be bypassed. It is a risk signal, not proof of device integrity.
- The Vault Keystore key is hardware-backed but is not yet configured as a biometric-authentication-bound key. The Vault PIN remains an application-level authorization layer.
- Memory clearing is best effort on the JVM/ART; immutable strings and garbage-collected copies cannot be guaranteed erased.
- QR exchange currently uses manual payload paste and QR display; a dedicated scanner and authenticated Binder handoff are not implemented.
- Mainnet signing is intentionally disabled. Nile testnet signing does not prove mainnet readiness.
- This is not a formal third-party audit or a guarantee of invulnerability. A release must pass the complete CI suite, physical-device tests, transaction test vectors, and an independent security review before real funds are moved.

## Adversarial test plan

The automated test suite and release checklist must exercise:
- QR checksum and raw-data/txID tampering.
- Wrong network, expired/future envelopes, malformed nonce, and oversized payload.
- Duplicate and concurrent nonce/txID claims.
- Sender mismatch, invalid recipient, unsupported contract, approval/unlimited approval, invalid amount, and fee-limit violations.
- Root/debugger/emulator/software-Keystore signing denial.
- Signature mutation and signer-address mismatch before broadcast.
- Merged Vault manifest permission inspection.
- PIN brute-force lockout, corrupted ciphertext, and restart persistence.

Only controlled tests against this repository and testnet are authorized. No retaliatory code, external-device compromise, or destructive testing is part of AEGIS.
