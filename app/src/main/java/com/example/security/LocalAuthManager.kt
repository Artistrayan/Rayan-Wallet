package com.example.security

import android.content.Context
import android.util.Base64
import com.example.crypto.SecureMemory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class AutoLockTimeout(val seconds: Int) {
    IMMEDIATE(0),
    THIRTY_SECONDS(30),
    ONE_MINUTE(60),
    FIVE_MINUTES(300),
    FIFTEEN_MINUTES(900);

    companion object {
        fun fromSeconds(seconds: Int): AutoLockTimeout {
            return entries.firstOrNull { it.seconds == seconds } ?: ONE_MINUTE
        }
    }
}

/**
 * Manages non-custodial wallet authentication, PIN hashing (PBKDF2-HMAC-SHA256),
 * persistent brute-force lockout, auto-lock timeout, encrypted seed/mnemonic vault,
 * and optional hardware-bound biometric unlock state.
 *
 * Must be shared as a single application-scoped instance via AppContainer in production.
 */
class LocalAuthManager(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _isLocked = MutableStateFlow(true)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _autoLockTimeout = MutableStateFlow(loadAutoLockTimeout())
    val autoLockTimeout: StateFlow<AutoLockTimeout> = _autoLockTimeout.asStateFlow()

    private val _biometricEnabled = MutableStateFlow(prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false))
    val biometricEnabled: StateFlow<Boolean> = _biometricEnabled.asStateFlow()

    private var sessionSeed: ByteArray? = null
    private var pendingMnemonic: CharArray? = null
    private var backgroundedAtMillis: Long = 0L

    companion object {
        private const val PREFS_NAME = "wallet_security_prefs"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_ENCRYPTED_KDS = "encrypted_kds"
        private const val KEY_ENCRYPTED_SEED = "encrypted_seed"
        private const val KEY_ENCRYPTED_MNEMONIC = "encrypted_mnemonic"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "pin_lockout_until"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_BIOMETRIC_WRAPPED_SEED = "biometric_wrapped_seed"
        private const val KEY_AUTO_LOCK_SECONDS = "auto_lock_seconds"
        private const val KEY_BACKUP_VERIFIED = "backup_verified"

        const val MAX_FAILED_ATTEMPTS = 5
        private const val BASE_LOCKOUT_MILLIS = 30_000L
        private const val PBKDF2_ITERATIONS = 100_000
    }

    fun hasPin(): Boolean = prefs.contains(KEY_PIN_HASH) && prefs.contains(KEY_ENCRYPTED_SEED)

    fun isBackupVerified(): Boolean = prefs.getBoolean(KEY_BACKUP_VERIFIED, false)

    fun setBackupVerified(verified: Boolean) {
        prefs.edit().putBoolean(KEY_BACKUP_VERIFIED, verified).commit()
    }

    fun getFailedAttempts(): Int = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)

    fun getLockoutRemainingMillis(): Long {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val remaining = lockoutUntil - System.currentTimeMillis()
        return if (remaining > 0L) remaining else 0L
    }

    fun isLockedOut(): Boolean = getLockoutRemainingMillis() > 0L

    fun getAutoLockTimeout(): AutoLockTimeout = _autoLockTimeout.value

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        prefs.edit().putInt(KEY_AUTO_LOCK_SECONDS, timeout.seconds).commit()
        _autoLockTimeout.value = timeout
    }

    private fun loadAutoLockTimeout(): AutoLockTimeout {
        return AutoLockTimeout.fromSeconds(prefs.getInt(KEY_AUTO_LOCK_SECONDS, AutoLockTimeout.ONE_MINUTE.seconds))
    }

    fun onAppBackgrounded() {
        if (!_isLocked.value) {
            backgroundedAtMillis = System.currentTimeMillis()
            if (_autoLockTimeout.value == AutoLockTimeout.IMMEDIATE) {
                lockApp()
            }
        }
    }

    fun onAppForegrounded() {
        if (!_isLocked.value && backgroundedAtMillis > 0L) {
            val elapsed = System.currentTimeMillis() - backgroundedAtMillis
            val timeoutMillis = _autoLockTimeout.value.seconds * 1000L
            if (elapsed >= timeoutMillis) {
                lockApp()
            }
        }
        backgroundedAtMillis = 0L
    }

    /**
     * Stages a mnemonic transiently during Create/Restore -> Verify -> PIN Setup flow.
     */
    fun setTemporaryMnemonic(mnemonic: CharArray) {
        pendingMnemonic?.let { SecureMemory.clear(it) }
        pendingMnemonic = mnemonic.clone()
    }

    fun getTemporaryMnemonic(): CharArray? = pendingMnemonic?.clone()

    fun clearTemporaryMnemonic() {
        pendingMnemonic?.let { SecureMemory.clear(it) }
        pendingMnemonic = null
    }

    fun setTemporarySeed(seed: ByteArray) {
        sessionSeed?.let { SecureMemory.clear(it) }
        sessionSeed = seed.clone()
    }

    fun getSessionSeed(): ByteArray? = sessionSeed?.clone()

    fun setupPin(pinChars: CharArray) {
        val currentSeed = sessionSeed
            ?: throw IllegalStateException("Cannot setup PIN without a valid session seed.")
        require(pinChars.size in 6..12) { "PIN must be between 6 and 12 digits" }

        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val hash = hashPin(pinChars, salt)

        val (kds, encryptedKds) = SecureStorage.generateAndEncryptKds()
        var encryptedMnemonic: String? = null
        try {
            val encryptedSeed = SecureStorage.encryptSeed(currentSeed, pinChars, kds)
            pendingMnemonic?.let { mnemonicChars ->
                val mnemonicBytes = charsToUtf8(mnemonicChars)
                try {
                    encryptedMnemonic = SecureStorage.encryptWithPinAndKds(mnemonicBytes, pinChars, kds)
                } finally {
                    SecureMemory.clear(mnemonicBytes)
                }
            }

            val editor = prefs.edit()
                .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                .putString(KEY_ENCRYPTED_KDS, encryptedKds)
                .putString(KEY_ENCRYPTED_SEED, encryptedSeed)
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
            if (encryptedMnemonic != null) {
                editor.putString(KEY_ENCRYPTED_MNEMONIC, encryptedMnemonic)
            }
            editor.commit()

            clearTemporaryMnemonic()
            _isLocked.value = false
        } finally {
            SecureMemory.clear(hash)
            SecureMemory.clear(kds)
            SecureMemory.clear(salt)
        }
    }

    fun setupPin(pin: String) {
        val chars = pin.toCharArray()
        try {
            setupPin(chars)
        } finally {
            SecureMemory.clear(chars)
        }
    }

    fun authenticate(pinChars: CharArray): Boolean {
        if (!hasPin()) return false
        if (isLockedOut()) {
            SecureLogger.w("Auth", "Authentication blocked due to active lockout")
            return false
        }

        if (!verifyPinHash(pinChars)) {
            recordFailedAttempt()
            return false
        }

        val encryptedKds = prefs.getString(KEY_ENCRYPTED_KDS, null) ?: run {
            recordFailedAttempt()
            return false
        }
        val encryptedSeed = prefs.getString(KEY_ENCRYPTED_SEED, null) ?: run {
            recordFailedAttempt()
            return false
        }

        var kds: ByteArray? = null
        return try {
            kds = SecureStorage.decryptKds(encryptedKds)
            val decryptedSeed = SecureStorage.decryptSeed(encryptedSeed, pinChars, kds)
            sessionSeed?.let { SecureMemory.clear(it) }
            sessionSeed = decryptedSeed

            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .commit()

            _isLocked.value = false
            SecureLogger.d("Auth", "Authentication succeeded")
            true
        } catch (_: Exception) {
            SecureLogger.w("Auth", "Decryption failed during authentication; failing closed")
            lockApp()
            recordFailedAttempt()
            false
        } finally {
            SecureMemory.clear(kds)
        }
    }

    fun authenticate(pin: String): Boolean {
        val chars = pin.toCharArray()
        try {
            return authenticate(chars)
        } finally {
            SecureMemory.clear(chars)
        }
    }

    /**
     * Re-verifies the user's PIN for sensitive actions (e.g. revealing backup or signing)
     * without disturbing the active session. Applies lockout tracking on failure.
     */
    fun verifyPin(pinChars: CharArray): Boolean {
        if (!hasPin() || isLockedOut()) return false
        val ok = verifyPinHash(pinChars)
        if (!ok) {
            recordFailedAttempt()
        } else {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .commit()
        }
        return ok
    }

    /**
     * Changes the wallet PIN, generating a new salt and KDS and re-encrypting the seed & mnemonic.
     */
    fun changePin(currentPin: CharArray, newPin: CharArray): Boolean {
        if (!hasPin() || isLockedOut()) return false
        require(newPin.size in 6..12) { "New PIN must be between 6 and 12 digits" }
        if (!verifyPinHash(currentPin)) {
            recordFailedAttempt()
            return false
        }

        val oldEncKds = prefs.getString(KEY_ENCRYPTED_KDS, null) ?: return false
        val oldEncSeed = prefs.getString(KEY_ENCRYPTED_SEED, null) ?: return false
        val oldEncMnemonic = prefs.getString(KEY_ENCRYPTED_MNEMONIC, null)

        var oldKds: ByteArray? = null
        var seed: ByteArray? = null
        var mnemonicBytes: ByteArray? = null
        var newKds: ByteArray? = null
        val newSalt = ByteArray(16)
        var newHash: ByteArray? = null

        return try {
            oldKds = SecureStorage.decryptKds(oldEncKds)
            seed = SecureStorage.decryptSeed(oldEncSeed, currentPin, oldKds)
            if (oldEncMnemonic != null) {
                mnemonicBytes = SecureStorage.decryptWithPinAndKds(oldEncMnemonic, currentPin, oldKds)
            }

            SecureRandom().nextBytes(newSalt)
            newHash = hashPin(newPin, newSalt)
            val pair = SecureStorage.generateAndEncryptKds()
            newKds = pair.first
            val newEncKds = pair.second
            val newEncSeed = SecureStorage.encryptSeed(seed, newPin, newKds)
            val newEncMnemonic = mnemonicBytes?.let { SecureStorage.encryptWithPinAndKds(it, newPin, newKds) }

            val editor = prefs.edit()
                .putString(KEY_PIN_SALT, Base64.encodeToString(newSalt, Base64.NO_WRAP))
                .putString(KEY_PIN_HASH, Base64.encodeToString(newHash, Base64.NO_WRAP))
                .putString(KEY_ENCRYPTED_KDS, newEncKds)
                .putString(KEY_ENCRYPTED_SEED, newEncSeed)
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
            if (newEncMnemonic != null) {
                editor.putString(KEY_ENCRYPTED_MNEMONIC, newEncMnemonic)
            }
            editor.commit()
            true
        } catch (_: Exception) {
            SecureLogger.w("Auth", "PIN change failed; preserving previous credentials")
            false
        } finally {
            SecureMemory.clear(oldKds)
            SecureMemory.clear(seed)
            SecureMemory.clear(mnemonicBytes)
            SecureMemory.clear(newKds)
            SecureMemory.clear(newSalt)
            SecureMemory.clear(newHash)
        }
    }

    /**
     * Decrypts and returns the stored BIP-39 mnemonic phrase ONLY after re-verifying PIN.
     * Caller MUST wipe the returned CharArray immediately after displaying.
     */
    fun revealMnemonic(pinChars: CharArray): CharArray? {
        if (!hasPin() || isLockedOut()) return null
        val encMnemonic = prefs.getString(KEY_ENCRYPTED_MNEMONIC, null) ?: return null
        val encKds = prefs.getString(KEY_ENCRYPTED_KDS, null) ?: return null
        if (!verifyPinHash(pinChars)) {
            recordFailedAttempt()
            return null
        }

        var kds: ByteArray? = null
        var mnemonicBytes: ByteArray? = null
        return try {
            kds = SecureStorage.decryptKds(encKds)
            mnemonicBytes = SecureStorage.decryptWithPinAndKds(encMnemonic, pinChars, kds)
            val charBuffer = StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(mnemonicBytes))
            val chars = CharArray(charBuffer.remaining())
            charBuffer.get(chars)
            if (charBuffer.hasArray()) SecureMemory.clear(charBuffer.array())
            chars
        } catch (_: Exception) {
            null
        } finally {
            SecureMemory.clear(kds)
            SecureMemory.clear(mnemonicBytes)
        }
    }

    fun hasEncryptedMnemonicBackup(): Boolean = prefs.contains(KEY_ENCRYPTED_MNEMONIC)

    fun saveBiometricWrappedSeed(encryptedBase64: String) {
        prefs.edit()
            .putString(KEY_BIOMETRIC_WRAPPED_SEED, encryptedBase64)
            .putBoolean(KEY_BIOMETRIC_ENABLED, true)
            .commit()
        _biometricEnabled.value = true
    }

    fun getBiometricWrappedSeed(): String? = prefs.getString(KEY_BIOMETRIC_WRAPPED_SEED, null)

    fun disableBiometric() {
        prefs.edit()
            .remove(KEY_BIOMETRIC_WRAPPED_SEED)
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .commit()
        _biometricEnabled.value = false
    }

    fun unlockWithDecryptedBiometricSeed(seed: ByteArray) {
        require(seed.size == 64) { "Invalid seed length" }
        sessionSeed?.let { SecureMemory.clear(it) }
        sessionSeed = seed.clone()
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .commit()
        _isLocked.value = false
    }

    fun lockApp() {
        _isLocked.value = true
        sessionSeed?.let { SecureMemory.clear(it) }
        sessionSeed = null
        backgroundedAtMillis = 0L
        SecureLogger.d("Auth", "App locked and session cleared")
    }

    fun resetWallet() {
        lockApp()
        clearTemporaryMnemonic()
        prefs.edit().clear().commit()
        _biometricEnabled.value = false
    }

    private fun verifyPinHash(pinChars: CharArray): Boolean {
        val saltBase64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val storedHashBase64 = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = try {
            Base64.decode(saltBase64, Base64.NO_WRAP)
        } catch (_: Exception) {
            return false
        }
        val storedHash = try {
            Base64.decode(storedHashBase64, Base64.NO_WRAP)
        } catch (_: Exception) {
            return false
        }
        val calculatedHash = hashPin(pinChars, salt)
        return try {
            MessageDigest.isEqual(calculatedHash, storedHash)
        } finally {
            SecureMemory.clear(calculatedHash)
        }
    }

    private fun hashPin(pinChars: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pinChars, salt, PBKDF2_ITERATIONS, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun recordFailedAttempt() {
        val currentAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, currentAttempts)
        if (currentAttempts >= MAX_FAILED_ATTEMPTS) {
            val multiplier = 1 shl ((currentAttempts - MAX_FAILED_ATTEMPTS).coerceAtMost(5))
            val lockoutDuration = BASE_LOCKOUT_MILLIS * multiplier
            val lockoutUntil = System.currentTimeMillis() + lockoutDuration
            editor.putLong(KEY_LOCKOUT_UNTIL, lockoutUntil)
            SecureLogger.w("Auth", "Lockout triggered for ${lockoutDuration / 1000}s")
            lockApp()
        }
        editor.commit()
    }

    private fun charsToUtf8(chars: CharArray): ByteArray {
        val bb = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val out = ByteArray(bb.remaining())
        bb.get(out)
        if (bb.hasArray()) SecureMemory.clear(bb.array())
        return out
    }
}
