# Hardware Wallet Compatibility (`HARDWARE_WALLET.md`)

- Interface: `com.example.hardware.HardwareWalletAdapter`
- Ledger Boundary: `com.example.hardware.LedgerAdapter` (USB-HID / BLE transport enums and TRON APDU CLA/INS constants defined).
- **Status:** Fail-closed adapter boundary ONLY. Physical Ledger Nano S+/X/Stax/Flex USB-HID/BLE APDU communication and on-device confirmation have **not** been tested on real hardware in this cloud environment. No private key is ever requested or exported across this interface.
