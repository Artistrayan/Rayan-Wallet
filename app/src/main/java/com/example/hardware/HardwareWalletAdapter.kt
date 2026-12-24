package com.example.hardware

/**
 * Hardware wallet abstraction (e.g., Ledger Nano S+/X/Stax/Flex).
 * Private keys MUST never leave the hardware device or be requested by this interface.
 */
enum class HardwareTransport {
    USB_HID,
    BLE
}

enum class HardwareConnectionState {
    DISCONNECTED,
    TRANSPORT_NOT_CONFIGURED,
    REQUIRES_DEVICE_TESTING
}

data class HardwareDeviceInfo(
    val vendor: String,
    val model: String,
    val transport: HardwareTransport,
    val state: HardwareConnectionState,
    val statusNote: String
)

interface HardwareWalletAdapter {
    val vendorName: String
    val state: HardwareConnectionState

    suspend fun connect(transport: HardwareTransport): Result<HardwareDeviceInfo>
    suspend fun getTronAddress(derivationPath: String, verifyOnDevice: Boolean): Result<String>
    suspend fun signTransactionRawData(derivationPath: String, rawDataHex: String): Result<String>
    suspend fun disconnect()
}

/**
 * Ledger TRON adapter boundary.
 * HONEST STATUS: Physical USB-HID/BLE APDU transport and Ledger TRON app signing have NOT been
 * tested on real Ledger hardware in this build environment. This adapter fails closed rather
 * than faking device connectivity or signatures.
 */
class LedgerAdapter : HardwareWalletAdapter {
    override val vendorName: String = "Ledger"
    override val state: HardwareConnectionState = HardwareConnectionState.REQUIRES_DEVICE_TESTING

    companion object {
        const val TRON_CLA = 0xE0.toByte()
        const val INS_GET_PUBLIC_KEY = 0x02.toByte()
        const val INS_SIGN_TX = 0x04.toByte()
        const val INS_SIGN_MESSAGE = 0x08.toByte()
    }

    override suspend fun connect(transport: HardwareTransport): Result<HardwareDeviceInfo> {
        return Result.failure(
            UnsupportedOperationException(
                "Ledger ${transport.name} transport requires physical Ledger hardware, " +
                    "the Ledger TRON app, and verified APDU integration testing before enabling."
            )
        )
    }

    override suspend fun getTronAddress(derivationPath: String, verifyOnDevice: Boolean): Result<String> {
        return Result.failure(
            UnsupportedOperationException(
                "Cannot retrieve Ledger address: no verified physical Ledger transport connected."
            )
        )
    }

    override suspend fun signTransactionRawData(
        derivationPath: String,
        rawDataHex: String
    ): Result<String> {
        return Result.failure(
            UnsupportedOperationException(
                "Cannot sign on Ledger: hardware transport is not verified on a physical device."
            )
        )
    }

    override suspend fun disconnect() {
        // No active hardware transport session.
    }
}
