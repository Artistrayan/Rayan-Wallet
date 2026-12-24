package com.example.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Debug
import java.io.File

data class DeviceSecurityReport(
    val isRootIndicatorsDetected: Boolean,
    val isDebuggerAttached: Boolean,
    val isDebuggableBuild: Boolean,
    val isEmulatorDetected: Boolean,
    val keystoreLevel: KeystoreSecurityLevel,
    val riskSummaryKeys: List<String>
) {
    val hasElevatedRisk: Boolean
        get() = isRootIndicatorsDetected || isDebuggerAttached || isDebuggableBuild
}

/**
 * Software-level device risk signal detector.
 * IMPORTANT: Client-side checks cannot guarantee protection on a fully compromised/rooted device.
 * Signals are reported honestly to the user and logged safely without exposing secrets.
 */
class IntrusionDetection(
    private val context: Context,
    private val authManager: LocalAuthManager
) {
    private val rootBinaryPaths = listOf(
        "/system/app/Superuser.apk",
        "/sbin/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/data/local/xbin/su",
        "/data/local/bin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/data/local/su",
        "/su/bin/su",
        "/data/adb/magisk"
    )

    fun evaluate(): DeviceSecurityReport {
        val rootDetected = hasRootIndicators()
        val debugger = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val emulator = hasEmulatorIndicators()
        val ksLevel = SecureStorage.getKeystoreSecurityLevel()

        val risks = mutableListOf<String>()
        if (rootDetected) risks.add("root_detected")
        if (debugger) risks.add("debugger_attached")
        if (debuggable) risks.add("debuggable_build")
        if (emulator) risks.add("emulator_detected")
        if (ksLevel == KeystoreSecurityLevel.SOFTWARE) risks.add("software_keystore")

        return DeviceSecurityReport(
            isRootIndicatorsDetected = rootDetected,
            isDebuggerAttached = debugger,
            isDebuggableBuild = debuggable,
            isEmulatorDetected = emulator,
            keystoreLevel = ksLevel,
            riskSummaryKeys = risks
        )
    }

    /**
     * AEGIS signing gate. Re-evaluates device risk immediately before each private-key operation.
     * Hardware-backed Android Keystore is mandatory for signing.
     */
    fun checkSigningAllowed(): Result<Unit> {
        val report = evaluate()
        if (!isSigningAllowed(report)) {
            authManager.lockApp()
            val blockers = buildList {
                if (report.isRootIndicatorsDetected) add("root indicators")
                if (report.isDebuggerAttached) add("debugger")
                if (report.isEmulatorDetected) add("emulator")
                if (report.keystoreLevel !in setOf(KeystoreSecurityLevel.STRONGBOX, KeystoreSecurityLevel.TEE_HARDWARE)) add("non-hardware Keystore")
            }
            SecureLogger.w("AEGIS", "Signing denied; blockers=${blockers.joinToString()}")
            return Result.failure(SecurityException("AEGIS blocked signing because the device did not pass security checks."))
        }
        return Result.success(Unit)
    }

    companion object {
        /** Pure policy function for deterministic security tests. */
        fun isSigningAllowed(report: DeviceSecurityReport): Boolean =
            !report.isRootIndicatorsDetected &&
                !report.isDebuggerAttached &&
                !report.isEmulatorDetected &&
                report.keystoreLevel in setOf(KeystoreSecurityLevel.STRONGBOX, KeystoreSecurityLevel.TEE_HARDWARE)
    }

    fun checkAndLockOnCriticalThreat(): DeviceSecurityReport {
        val report = evaluate()
        if (report.isDebuggerAttached) {
            SecureLogger.w("Security", "Active debugger detected; locking session")
            authManager.lockApp()
        }
        return report
    }

    private fun hasRootIndicators(): Boolean {
        val buildTags = Build.TAGS
        if (buildTags != null && buildTags.contains("test-keys")) return true
        return rootBinaryPaths.any { path ->
            try {
                File(path).exists()
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun hasEmulatorIndicators(): Boolean {
        val fp = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val product = Build.PRODUCT.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        return fp.startsWith("generic") ||
            fp.contains("unknown") ||
            model.contains("google_sdk") ||
            model.contains("emulator") ||
            model.contains("android sdk built for x86") ||
            manufacturer.contains("genymotion") ||
            hardware.contains("goldfish") ||
            hardware.contains("ranchu") ||
            product.contains("sdk_gphone") ||
            product.contains("vbox86p")
    }
}
