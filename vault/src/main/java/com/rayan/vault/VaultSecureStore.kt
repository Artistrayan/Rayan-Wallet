package com.rayan.vault

import android.content.Context
import android.os.Build
import android.os.Debug
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.crypto.SecureMemory
import com.example.qr.ReplayNonceStore
import com.example.walletcore.Bip39Generator
import com.example.walletcore.TronBip44
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class VaultKeystoreLevel { STRONGBOX, TEE, SOFTWARE, UNKNOWN }

class VaultDraft(val mnemonic: CharArray, val seed: ByteArray, val address: String) {
    fun destroy() {
        SecureMemory.clear(mnemonic)
        SecureMemory.clear(seed)
    }
}

/**
 * Standalone Vault storage. The Vault package has a distinct Android UID and its merged
 * manifest is CI-checked to contain no network permissions.
 */
class VaultSecureStore(context: Context) : ReplayNonceStore {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("rayan_vault_store_v1", Context.MODE_PRIVATE)
    private val replayPrefs = app.getSharedPreferences("rayan_vault_replay_v1", Context.MODE_PRIVATE)
    private var sessionSeed: ByteArray? = null
    private var pendingDraft: VaultDraft? = null
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()
    private val _draft = MutableStateFlow<VaultDraft?>(null)
    val draft: StateFlow<VaultDraft?> = _draft.asStateFlow()

    companion object {
        private val REPLAY_LOCK = Any()
        private const val KEY_ALIAS = "rayan_vault_master_aes_gcm_v1"
        private const val ITERATIONS = 600_000
        private const val DERIVED_BITS = 512
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val MAX_ATTEMPTS = 5
        private const val BASE_LOCKOUT_MS = 30_000L
        private const val REPLAY_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
        private const val REPLAY_LIMIT = 5000
        private val KDS_AAD = "rayan-vault-kds-v1".toByteArray()
        private val SEED_AAD = "rayan-vault-seed-v1".toByteArray()
        private val REPLAY_AAD = "rayan-vault-replay-v1".toByteArray()
    }

    fun hasWallet(): Boolean =
        prefs.contains("salt") && prefs.contains("verifier") &&
            prefs.contains("encrypted_kds") && prefs.contains("encrypted_seed")

    fun createDraft(): VaultDraft {
        check(!hasWallet()) { "A Vault wallet already exists" }
        requireDeviceReadyForWalletCreation()
        clearDraft()
        val entropy = Bip39Generator.generateEntropy(128)
        val mnemonic = try {
            Bip39Generator.entropyToMnemonic(entropy)
        } finally {
            SecureMemory.clear(entropy)
        }
        val seed = try {
            Bip39Generator.mnemonicToSeed(mnemonic)
        } catch (error: Throwable) {
            SecureMemory.clear(mnemonic)
            throw error
        }
        val address = try {
            TronBip44.deriveAddress(seed, 0)
        } catch (error: Throwable) {
            SecureMemory.clear(mnemonic)
            SecureMemory.clear(seed)
            throw error
        }
        return VaultDraft(mnemonic, seed, address).also {
            pendingDraft = it
            _draft.value = it
        }
    }

    fun saveDraft(pin: String) {
        val current = pendingDraft ?: throw IllegalStateException("No wallet draft is available")
        persistSeed(current.seed, pin)
        sessionSeed = current.seed.clone()
        _unlocked.value = true
        clearDraft()
    }

    fun restoreWallet(mnemonicText: String, pin: String) {
        check(!hasWallet()) { "A Vault wallet already exists" }
        requireDeviceReadyForWalletCreation()
        val words = mnemonicText.trim().split(Regex("\\s+")).joinToString(" ").toCharArray()
        var seed: ByteArray? = null
        try {
            require(Bip39Generator.validateMnemonic(words)) { "Recovery phrase is invalid or its checksum does not match" }
            seed = Bip39Generator.mnemonicToSeed(words)
            persistSeed(seed, pin)
            sessionSeed = seed.clone()
            _unlocked.value = true
        } finally {
            SecureMemory.clear(words)
            SecureMemory.clear(seed)
        }
    }

    private fun persistSeed(seed: ByteArray, pin: String) {
        require(pin.matches(Regex("^[0-9]{8,12}$"))) { "Vault PIN must contain 8–12 digits" }
        require(seed.size == 64) { "Invalid BIP-39 seed length" }
        require(isHardwareBacked()) { "Hardware-backed Android Keystore is required; wallet creation is blocked on this device." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val kds = ByteArray(32).also { SecureRandom().nextBytes(it) }
        var derived: ByteArray? = null
        var verifier: ByteArray? = null
        try {
            derived = derive(pin, salt, kds)
            verifier = derived.copyOfRange(0, 32)
            val encryptedKds = encryptWithKeystore(kds, KDS_AAD)
            val encryptionKey = derived.copyOfRange(32, 64)
            val encryptedSeed = try {
                encryptAesGcm(encryptionKey, seed, SEED_AAD)
            } finally {
                SecureMemory.clear(encryptionKey)
            }
            check(prefs.edit()
                .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("verifier", Base64.encodeToString(verifier, Base64.NO_WRAP))
                .putString("encrypted_kds", encryptedKds)
                .putString("encrypted_seed", encryptedSeed)
                .putInt("failed_attempts", 0)
                .putLong("lockout_until", 0L)
                .putBoolean("replay_initialized", false)
                .commit()) { "Vault storage transaction failed" }
        } finally {
            SecureMemory.clear(salt)
            SecureMemory.clear(kds)
            SecureMemory.clear(derived)
            SecureMemory.clear(verifier)
        }
    }

    fun unlock(pin: String): Boolean {
        if (_unlocked.value || !hasWallet() || lockoutRemainingMillis() > 0L) return false
        var kds: ByteArray? = null
        var derived: ByteArray? = null
        var seed: ByteArray? = null
        return try {
            val salt = Base64.decode(prefs.getString("salt", null) ?: error("Missing salt"), Base64.NO_WRAP)
            val expectedVerifier = Base64.decode(prefs.getString("verifier", null) ?: error("Missing verifier"), Base64.NO_WRAP)
            kds = decryptWithKeystore(prefs.getString("encrypted_kds", null) ?: error("Missing KDS"), KDS_AAD)
            derived = derive(pin, salt, kds)
            val actualVerifier = derived.copyOfRange(0, 32)
            val validPin = MessageDigest.isEqual(expectedVerifier, actualVerifier)
            SecureMemory.clear(actualVerifier)
            SecureMemory.clear(expectedVerifier)
            SecureMemory.clear(salt)
            if (!validPin) {
                recordFailedAttempt()
                lock()
                return false
            }
            val encryptionKey = derived.copyOfRange(32, 64)
            seed = try {
                decryptAesGcm(encryptionKey, prefs.getString("encrypted_seed", null) ?: error("Missing seed"), SEED_AAD)
            } finally {
                SecureMemory.clear(encryptionKey)
            }
            if (seed.size != 64) error("Invalid decrypted seed length")
            sessionSeed?.let(SecureMemory::clear)
            sessionSeed = seed
            seed = null
            prefs.edit().putInt("failed_attempts", 0).putLong("lockout_until", 0L).commit()
            _unlocked.value = true
            true
        } catch (_: Exception) {
            recordFailedAttempt()
            lock()
            false
        } finally {
            SecureMemory.clear(kds)
            SecureMemory.clear(derived)
            SecureMemory.clear(seed)
        }
    }

    fun getSessionSeed(): ByteArray? = if (_unlocked.value) sessionSeed?.clone() else null

    fun currentAddress(): String {
        val seed = getSessionSeed() ?: throw IllegalStateException("Vault is locked")
        return try { TronBip44.deriveAddress(seed, 0) } finally { SecureMemory.clear(seed) }
    }

    fun clearDraft() {
        pendingDraft?.destroy()
        pendingDraft = null
        _draft.value = null
    }

    fun lock() {
        sessionSeed?.let(SecureMemory::clear)
        sessionSeed = null
        _unlocked.value = false
    }

    fun keystoreLevel(): VaultKeystoreLevel {
        return try {
            val key = getMasterKey()
            val factory = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (info.securityLevel) {
                    KeyProperties.SECURITY_LEVEL_STRONGBOX -> VaultKeystoreLevel.STRONGBOX
                    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> VaultKeystoreLevel.TEE
                    KeyProperties.SECURITY_LEVEL_SOFTWARE -> VaultKeystoreLevel.SOFTWARE
                    else -> VaultKeystoreLevel.UNKNOWN
                }
            } else {
                @Suppress("DEPRECATION")
                if (info.isInsideSecureHardware) VaultKeystoreLevel.TEE else VaultKeystoreLevel.SOFTWARE
            }
        } catch (_: Exception) { VaultKeystoreLevel.UNKNOWN }
    }

    fun checkSigningAllowed(): Result<Unit> {
        val level = keystoreLevel()
        val root = hasRootIndicators()
        val emulator = isEmulator()
        val debugger = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
        if (root || emulator || debugger || level !in setOf(VaultKeystoreLevel.STRONGBOX, VaultKeystoreLevel.TEE)) {
            lock()
            return Result.failure(SecurityException("AEGIS Vault refused signing: device integrity or hardware-key check failed."))
        }
        return Result.success(Unit)
    }

    private fun isHardwareBacked(): Boolean =
        keystoreLevel() in setOf(VaultKeystoreLevel.STRONGBOX, VaultKeystoreLevel.TEE)

    private fun getMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            var generated = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val strongBoxSpec = KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .setIsStrongBoxBacked(true)
                        .build()
                    generator.init(strongBoxSpec)
                    generator.generateKey()
                    generated = true
                } catch (_: Exception) {
                    try { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS) } catch (_: Exception) {}
                }
            }
            if (!generated) {
                val teeSpec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                generator.init(teeSpec)
                generator.generateKey()
            }
        }
        val refreshedKeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return refreshedKeyStore.getKey(KEY_ALIAS, null) as? SecretKey
            ?: throw IllegalStateException("Vault Android Keystore key unavailable")
    }

    private fun encryptWithKeystore(plain: ByteArray, aad: ByteArray): String =
        encryptAesGcm(getMasterKey(), plain, aad)

    private fun decryptWithKeystore(ciphertext: String, aad: ByteArray): ByteArray =
        decryptAesGcm(getMasterKey(), ciphertext, aad)

    private fun encryptAesGcm(keyBytes: ByteArray, plain: ByteArray, aad: ByteArray): String =
        encryptAesGcm(SecretKeySpec(keyBytes, "AES"), plain, aad)

    private fun encryptAesGcm(key: SecretKey, plain: ByteArray, aad: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad)
        val encrypted = cipher.doFinal(plain)
        val combined = ByteArray(cipher.iv.size + encrypted.size)
        System.arraycopy(cipher.iv, 0, combined, 0, cipher.iv.size)
        System.arraycopy(encrypted, 0, combined, cipher.iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptAesGcm(keyBytes: ByteArray, encoded: String, aad: ByteArray): ByteArray =
        decryptAesGcm(SecretKeySpec(keyBytes, "AES"), encoded, aad)

    private fun decryptAesGcm(key: SecretKey, encoded: String, aad: ByteArray): ByteArray {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > IV_BYTES + 16) { "Vault ciphertext is truncated" }
        val iv = combined.copyOfRange(0, IV_BYTES)
        val encrypted = combined.copyOfRange(IV_BYTES, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(encrypted)
    }

    private fun derive(pin: String, salt: ByteArray, kds: ByteArray): ByteArray {
        require(pin.matches(Regex("^[0-9]{8,12}$"))) { "Vault PIN must contain 8–12 digits" }
        val chars = pin.toCharArray()
        val combinedSalt = ByteArray(salt.size + kds.size)
        System.arraycopy(salt, 0, combinedSalt, 0, salt.size)
        System.arraycopy(kds, 0, combinedSalt, salt.size, kds.size)
        val spec = PBEKeySpec(chars, combinedSalt, ITERATIONS, DERIVED_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            SecureMemory.clear(chars)
            SecureMemory.clear(combinedSalt)
        }
    }

    private fun lockoutRemainingMillis(): Long =
        (prefs.getLong("lockout_until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    private fun recordFailedAttempt() {
        val attempts = prefs.getInt("failed_attempts", 0) + 1
        val editor = prefs.edit().putInt("failed_attempts", attempts)
        if (attempts >= MAX_ATTEMPTS) {
            val exponent = (attempts - MAX_ATTEMPTS).coerceAtMost(6)
            editor.putLong("lockout_until", System.currentTimeMillis() + BASE_LOCKOUT_MS * (1L shl exponent))
        }
        editor.commit()
    }

    private fun hasRootIndicators(): Boolean {
        if (Build.TAGS?.contains("test-keys") == true) return true
        return listOf("/system/app/Superuser.apk", "/sbin/su", "/system/bin/su", "/system/xbin/su", "/data/adb/magisk", "/sbin/.magisk")
            .any { File(it).exists() }
    }

    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.contains("unknown") ||
            Build.MODEL.contains("Emulator", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
            Build.HARDWARE.contains("ranchu", ignoreCase = true)

    private fun requireDeviceReadyForWalletCreation() {
        require(!hasRootIndicators()) { "Vault refuses wallet creation on a rooted or modified device." }
        require(!isEmulator()) { "Vault refuses wallet creation on an emulator." }
        require(!Debug.isDebuggerConnected() && !Debug.waitingForDebugger()) { "Vault refuses wallet creation while a debugger is attached." }
        require(isHardwareBacked()) { "StrongBox or TEE-backed Android Keystore is required." }
    }

    private fun replayEntries(): MutableSet<String> {
        val encrypted = replayPrefs.getString("state_cipher", null)
        if (encrypted == null) {
            if (prefs.getBoolean("replay_initialized", false)) {
                throw SecurityException("AEGIS replay ledger is missing; signing is locked.")
            }
            return mutableSetOf()
        }
        val plain = decryptWithKeystore(encrypted, REPLAY_AAD)
        return try {
            String(plain, StandardCharsets.UTF_8)
                .lineSequence()
                .filter { it.isNotBlank() }
                .toMutableSet()
        } finally {
            SecureMemory.clear(plain)
        }
    }

    private fun persistReplayEntries(entries: Set<String>): Boolean {
        val plain = entries.sorted().joinToString("\n").toByteArray(StandardCharsets.UTF_8)
        return try {
            if (!prefs.getBoolean("replay_initialized", false)) {
                if (!prefs.edit().putBoolean("replay_initialized", true).commit()) return false
            }
            val encrypted = encryptWithKeystore(plain, REPLAY_AAD)
            replayPrefs.edit().putString("state_cipher", encrypted).commit()
        } finally {
            SecureMemory.clear(plain)
        }
    }

    override fun hasSeen(nonce: String, txId: String): Boolean = synchronized(REPLAY_LOCK) {
        val now = System.currentTimeMillis()
        replayEntries().any { entry ->
            val p = entry.split('|')
            p.size == 3 && now - (p[2].toLongOrNull() ?: 0L) in 0L..REPLAY_RETENTION_MS &&
                (p[0] == nonce.lowercase() || p[1] == txId.lowercase())
        }
    }

    override fun markSeen(nonce: String, txId: String, timestampMillis: Long) {
        claim(nonce, txId, timestampMillis)
    }

    override fun claim(nonce: String, txId: String, timestampMillis: Long): Boolean = synchronized(REPLAY_LOCK) {
        val entries = replayEntries()
        entries.removeAll { entry ->
            val p = entry.split('|')
            p.size != 3 || timestampMillis - (p[2].toLongOrNull() ?: 0L) !in 0L..REPLAY_RETENTION_MS
        }
        if (entries.any { entry ->
            val p = entry.split('|')
            p.size == 3 && (p[0] == nonce.lowercase() || p[1] == txId.lowercase())
        }) return false
        entries.add("${nonce.lowercase()}|${txId.lowercase()}|$timestampMillis")
        if (entries.size > REPLAY_LIMIT) {
            val retained = entries.sortedBy { it.substringAfterLast('|').toLongOrNull() ?: 0L }.takeLast(REPLAY_LIMIT).toSet()
            entries.clear()
            entries.addAll(retained)
        }
        return persistReplayEntries(entries)
    }
}
