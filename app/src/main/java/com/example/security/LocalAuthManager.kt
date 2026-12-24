package com.example.security

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.example.crypto.SecureMemory
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class LocalAuthManager(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    
    private val _isLocked = MutableStateFlow(true)
    val isLocked: StateFlow<Boolean> = _isLocked
    
    // In-memory session state
    private var sessionSeed: ByteArray? = null

    companion object {
        private const val PREFS_NAME = "wallet_security_prefs"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_ENCRYPTED_KDS = "encrypted_kds"
        private const val KEY_ENCRYPTED_SEED = "encrypted_seed"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "pin_lockout_until"
        
        const val MAX_FAILED_ATTEMPTS = 5
        private const val BASE_LOCKOUT_MILLIS = 30_000L // 30 seconds
    }

    fun hasPin(): Boolean {
        return prefs.contains(KEY_PIN_HASH)
    }

    fun getFailedAttempts(): Int {
        return prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
    }

    fun getLockoutRemainingMillis(): Long {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val remaining = lockoutUntil - System.currentTimeMillis()
        return if (remaining > 0) remaining else 0L
    }

    fun isLockedOut(): Boolean {
        return getLockoutRemainingMillis() > 0L
    }

    /**
     * Setup PIN using CharArray. This expects that the seed is already set in the Session.
     */
    fun setupPin(pinChars: CharArray) {
        if (sessionSeed == null) {
            throw IllegalStateException("Cannot setup PIN without a valid session seed.")
        }
        
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        
        val hash = hashPin(pinChars, salt)
        
        // Generate and encrypt KDS (Hardware bound)
        val (kds, encryptedKds) = SecureStorage.generateAndEncryptKds()
        
        // Encrypt seed with AppKey (PIN + KDS)
        val encryptedSeed = SecureStorage.encryptSeed(sessionSeed!!, pinChars, kds)
        
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .putString(KEY_ENCRYPTED_KDS, encryptedKds)
            .putString(KEY_ENCRYPTED_SEED, encryptedSeed)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .commit()
            
        SecureMemory.clear(hash)
        SecureMemory.clear(kds)
        _isLocked.value = false
    }

    /**
     * Backward-compatible setupPin with String.
     */
    fun setupPin(pin: String) {
        val chars = pin.toCharArray()
        try {
            setupPin(chars)
        } finally {
            SecureMemory.clear(chars)
        }
    }

    /**
     * Authenticate using CharArray PIN.
     */
    fun authenticate(pinChars: CharArray): Boolean {
        if (!hasPin()) return false

        // Check persistent lockout state first
        if (isLockedOut()) {
            SecureLogger.w("Auth", "Authentication blocked: wallet is in persistent lockout.")
            return false
        }

        val saltBase64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val storedHashBase64 = prefs.getString(KEY_PIN_HASH, null) ?: return false
        
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
        val storedHash = Base64.decode(storedHashBase64, Base64.NO_WRAP)
        val calculatedHash = hashPin(pinChars, salt)
        
        // Constant-time comparison to prevent timing attacks
        val isPinCorrect = MessageDigest.isEqual(calculatedHash, storedHash)
        SecureMemory.clear(calculatedHash)
        
        if (isPinCorrect) {
            // Decrypt the seed into memory
            try {
                val encryptedKds = prefs.getString(KEY_ENCRYPTED_KDS, null) ?: run {
                    recordFailedAttempt()
                    return false
                }
                val encryptedSeed = prefs.getString(KEY_ENCRYPTED_SEED, null) ?: run {
                    recordFailedAttempt()
                    return false
                }
                
                val kds = SecureStorage.decryptKds(encryptedKds)
                val decryptedSeed = SecureStorage.decryptSeed(encryptedSeed, pinChars, kds)
                
                sessionSeed = decryptedSeed
                SecureMemory.clear(kds)
                
                // Reset failed attempts and lockout on successful authentication
                prefs.edit()
                    .putInt(KEY_FAILED_ATTEMPTS, 0)
                    .putLong(KEY_LOCKOUT_UNTIL, 0L)
                    .commit()

                _isLocked.value = false
                SecureLogger.d("Auth", "User authenticated successfully")
                return true
            } catch (e: Exception) {
                SecureLogger.w("Auth", "Failed to decrypt wallet during authentication")
                lockApp()
                recordFailedAttempt()
                return false
            }
        } else {
            recordFailedAttempt()
            return false
        }
    }

    /**
     * Backward-compatible authenticate with String.
     */
    fun authenticate(pin: String): Boolean {
        val chars = pin.toCharArray()
        try {
            return authenticate(chars)
        } finally {
            SecureMemory.clear(chars)
        }
    }

    private fun hashPin(pinChars: CharArray, salt: ByteArray): ByteArray {
        val iterations = 100000
        val keyLength = 256
        val spec = PBEKeySpec(pinChars, salt, iterations, keyLength)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return factory.generateSecret(spec).encoded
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
            SecureLogger.w("Auth", "Max failed attempts reached ($currentAttempts). Locked out for ${lockoutDuration / 1000}s")
            lockApp()
        } else {
            SecureLogger.w("Auth", "Failed authentication attempt: $currentAttempts / $MAX_FAILED_ATTEMPTS")
        }
        // Commit synchronously to disk so Force Stop / crash cannot reset counter
        editor.commit()
    }

    fun lockApp() {
        _isLocked.value = true
        sessionSeed?.let { SecureMemory.clear(it) }
        sessionSeed = null
        SecureLogger.d("Auth", "App locked, clearing session.")
    }
    
    fun setTemporarySeed(seed: ByteArray) {
        sessionSeed = seed.clone()
    }
    
    fun getSessionSeed(): ByteArray? {
        return sessionSeed?.clone()
    }
}
