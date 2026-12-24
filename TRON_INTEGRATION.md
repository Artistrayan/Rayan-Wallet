# TRON Integration (`TRON_INTEGRATION.md`)

Networks supported in `TronNetworkConfig.kt`:
- **Nile Testnet (Default):** `https://nile.trongrid.io` (fallback: `https://api.nileex.io`)
- **Mainnet (Broadcast Safety-Gated):** `https://api.trongrid.io` (fallback: `https://api.tronstack.io`)
- **Shasta Testnet:** `https://api.shasta.trongrid.io`

Implemented endpoints via OkHttp (`TronRpcClientImpl`):
- `/wallet/getaccount` (TRX balance in Sun, activation check)
- `/wallet/getaccountresource` (bandwidth & energy)
- `/wallet/getnowblock` & `/walletsolidity/getnowblock` (ref block & solidified confirmation tracking)
- `/wallet/triggerconstantcontract` (TRC20 `balanceOf`)
- `/wallet/gettransactionbyid` & `/wallet/gettransactioninfobyid` (details, receipt, fee, status)
- `/wallet/getcontract` (bytecode existence & SHA-256 hash)
- `/wallet/broadcasthex` with `/wallet/broadcasttransaction` fallback (gated on Mainnet)
- `/v1/accounts/{address}/transactions` & `/transactions/trc20` (history)

Bounded retry with exponential backoff, HTTP 429 handling, HTTPS-only enforcement, and optional `TRON-PRO-API-KEY` header sourced from `BuildConfig` / AI Studio Secrets.
