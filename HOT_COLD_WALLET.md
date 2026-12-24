# Hot / Cold Wallet & Secure QR Protocol (`HOT_COLD_WALLET.md`)

## Strict Separation
`com.example.cold` has **zero imports** from `com.example.networking` or `com.example.hot`, enforced by automated tests in `SecurityArchitectureTest`.

## `RAYAN_QR_V2` Envelope Format
JSON payload capped at `4096` UTF-8 bytes:
- `v`: `"RAYAN_QR_V2"`
- `t`: `"UNSIGNED_TX"` or `"SIGNED_TX"`
- `net`: exact TRON network ID (`"nile"`, `"mainnet"`, `"shasta"`)
- `txid`: lowercase hex `SHA-256(raw_data)`
- `raw`: TRON protobuf `raw_data` hex
- `nonce`: 16-byte random hex nonce
- `iat` / `exp`: issued/expiration timestamps (default 5 min TTL)
- `chk`: SHA-256 canonical integrity checksum
- `sig` & `addr` (signed envelope only)

## WYSIWYS Review
Cold Wallet **never trusts external display strings**. It decodes `raw` protobuf bytes via `TronTransactionCodec.decodeRawData`, verifies `txID`, expiration, sender address, fee limit, contract address, and replay history (Room `ReplayNonceStore`) before signing offline.
