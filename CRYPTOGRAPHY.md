# Cryptography (`CRYPTOGRAPHY.md`)

- **BIP-39:** 128–256 bit `SecureRandom` entropy (12–24 words), NFKD normalization, SHA-256 checksum validation, PBKDF2-HMAC-SHA512 (2048 iterations) seed derivation.
- **BIP-32 / BIP-44:** HMAC-SHA512 HD derivation on `secp256k1` with curve-order bounds checks (`0 < IL < n`, `child > 0`). TRON path: `m/44'/195'/0'/0/index`.
- **TRON Addresses:** Uncompressed public key (minus `0x04`) -> original **Keccak-256** (`KeccakDigest(256)`, not NIST SHA3-256) -> last 20 bytes -> prepend `0x41` -> Base58Check (double SHA-256 4-byte checksum, verified in constant time).
- **Signing:** RFC 6979 deterministic ECDSA (`HMacDSAKCalculator(SHA256Digest())`), canonical low-S (`BIP-62`), self-verification by recovering public key prior to returning signature.
  - Transactions: 65-byte `r || s || v` (`v` in `0, 1`) over `SHA-256(raw_data_bytes)`.
  - Personal/Challenge Messages: TIP-191 `"\u0019TRON Signed Message:\n" + len + message` with Keccak-256 (`v` in `27, 28`).
- **Storage:** `AES/GCM/NoPadding` (256-bit key, 12-byte random IV, 128-bit tag) + `PBKDF2WithHmacSHA256` (100,000 iterations).
