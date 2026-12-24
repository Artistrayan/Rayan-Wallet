# USDT TRC20 (`USDT_TRC20.md`)

- **Mainnet Canonical Contract:** `TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t` (6 decimals)
- **Nile Testnet Contract:** `TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf` (6 decimals)
- **Shasta Testnet Contract:** `TG3XXyExBkPp9nzdajDZsozEu4BkaSJozs` (6 decimals)

## Arithmetic & ABI Safety
- All amounts are parsed/formatted with `AmountMath` using exact `BigInteger` base units (`1 USDT = 1_000_000` base units). Floating-point types are never used.
- Rejects negative numbers, zero transfers, scientific notation, excess decimal places, and `uint256` overflow.
- Standard ABI selectors: `balanceOf(address)` (`70a08231`), `transfer(address,uint256)` (`a9059cbb`), `approve(address,uint256)` (`095ea7b3`).
- `TransactionValidator` flags unverified contract addresses and unlimited (`>= 2^255`) approvals.
