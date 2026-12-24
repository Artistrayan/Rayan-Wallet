# Rayan Digital Market & Escrow Integration (`RAYAN_MARKET_INTEGRATION.md`)

- **Domain Separation:** `MarketAuthManager` strictly validates domain (`market.rayan.digital`), active network ID, minimum nonce length, expiration TTL (<= 5 min), and single-use replay rejection.
- **No Secret Sharing:** Authentication produces a TIP-191 personal message signature; seed, mnemonic, private key, PIN, and Keystore keys are never exposed.
- **Escrow Validation:** `EscrowService.validateEscrowContract` inspects on-chain contract existence, bytecode presence, optional bytecode SHA-256 hash, and verified USDT TRC20 address.
- **Safety Gate:** `ProductionSafety.isRealEscrowEnabled` remains `false` until the audited Escrow smart contract is deployed and verified on Nile Testnet and Mainnet.
