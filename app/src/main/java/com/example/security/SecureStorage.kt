package com.example.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.crypto.SecureMemory
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class KeystoreSecurityLevel {
    STRONGBOX,
    TEE_HARDWARE,
    SOFTWARE,
    UNKNOWN,
    TEST_ONLY
}

interface CryptoProvider {
    fun getKeystoreKey(): SecretKey
    fun getSecurityLevel(): KeystoreSecurityLevel = KeystoreSecurityLevel.UNKNOWN
}

object DefaultCryptoProvider : CryptoProvider {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val ALIAS_WALLET = "rayan_wallet_master_key"

    override fun getKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

        if (!keyStore.containsAlias(ALIAS_WALLET)) {
            generateMasterKey(tryStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        }

        val entry = keyStore.getKey(ALIAS_WALLET, null)
        return entry as? SecretKey
            ?: throw IllegalStateException("Android Keystore master key unavailable")
    }

    private fun generateMasterKey(tryStrongBox: Boolean) {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        if (tryStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val strongBoxSpec = KeyGenParameterSpec.Builder(
                    ALIAS_WALLET,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .setIsStrongBoxBacked(true)
                    .build()
                keyGenerator.init(strongBoxSpec)
                keyGenerator.generateKey()
                return
            } catch (_: Exception) {
                // StrongBox not available on this device; fall back explicitly to TEE/Keystore.
                SecureLogger.w("Keystore", "StrongBox unavailable; falling back to standard AndroidKeyStore")
            }
        }

        val standardSpec = KeyGenParameterSpec.Builder(
            ALIAS_WALLET,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(standardSpec)
        keyGenerator.generateKey()
    }

    override fun getSecurityLevel(): KeystoreSecurityLevel {
        return try {
            val key = getKeystoreKey()
            val factory = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
            val keyInfo = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (keyInfo.securityLevel) {
                    KeyProperties.SECURITY_LEVEL_STRONGBOX -> KeystoreSecurityLevel.STRONGBOX
                    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> KeystoreSecurityLevel.TEE_HARDWARE
                    KeyProperties.SECURITY_LEVEL_SOFTWARE -> KeystoreSecurityLevel.SOFTWARE
                    else -> KeystoreSecurityLevel.UNKNOWN
                }
            } else {
                @Suppress("DEPRECATION")
                if (keyInfo.isInsideSecureHardware) KeystoreSecurityLevel.TEE_HARDWARE
                else KeystoreSecurityLevel.SOFTWARE
            }
        } catch (_: Exception) {
            KeystoreSecurityLevel.UNKNOWN
        }
    }
}

object SecureStorage {
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_TAG_LENGTH_BYTES = GCM_TAG_LENGTH_BITS / 8
    private const val PBKDF2_ITERATIONS = 100_000
    private const val APP_KEY_LENGTH_BITS = 256
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"

    var cryptoProvider: CryptoProvider = DefaultCryptoProvider

    private fun getKeystoreKey(): SecretKey = cryptoProvider.getKeystoreKey()

    fun getKeystoreSecurityLevel(): KeystoreSecurityLevel = cryptoProvider.getSecurityLevel()

    /**
     * Generates a random 32-byte Key Derivation Secret (KDS) and encrypts it with Android Keystore.
     * Caller MUST clear the returned raw KDS ByteArray once finished.
     */
    fun generateAndEncryptKds(): Pair<ByteArray, String> {
        val kds = ByteArray(32)
        SecureRandom().nextBytes(kds)
        val encrypted = encryptWithKeystore(kds)
        return Pair(kds, encrypted)
    }

    fun decryptKds(encryptedKdsBase64: String): ByteArray {
        return decryptWithKeystore(encryptedKdsBase64)
    }

    fun encryptWithKeystore(plaintext: ByteArray): String {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getKeystoreKey())
        val iv = cipher.iv
        require(iv.size == GCM_IV_LENGTH) { "Unexpected GCM IV length" }
        val cipherText = cipher.doFinal(plaintext)
        val combined = ByteArray(iv.size + cipherText.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherText, 0, combined, iv.size, cipherText.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decryptWithKeystore(encryptedBase64: String): ByteArray {
        val combined = Base64.decode(encryptedBase64, Base64.NO_WRAP)
        require(combined.size > GCM_IV_LENGTH + GCM_TAG_LENGTH_BYTES) {
            "Corrupted or truncated ciphertext"
        }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
        val cipherText = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getKeystoreKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    private fun deriveAppKey(pin: CharArray, kds: ByteArray): SecretKey {
        require(pin.isNotEmpty()) { "PIN must not be empty" }
        require(kds.size >= 16) { "KDS length insufficient" }
        val spec = PBEKeySpec(pin, kds, PBKDF2_ITERATIONS, APP_KEY_LENGTH_BITS)
        var secretBytes: ByteArray? = null
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            secretBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(secretBytes, "AES")
        } finally {
            spec.clearPassword()
            SecureMemory.clear(secretBytes)
        }
    }

    fun encryptSeed(seed: ByteArray, pin: CharArray, kds: ByteArray): String {
        return encryptWithPinAndKds(seed, pin, kds)
    }

    fun decryptSeed(encryptedSeedBase64: String, pin: CharArray, kds: ByteArray): ByteArray {
        return decryptWithPinAndKds(encryptedSeedBase64, pin, kds)
    }

    fun encryptWithPinAndKds(plaintext: ByteArray, pin: CharArray, kds: ByteArray): String {
        val appKey = deriveAppKey(pin, kds)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        val iv = ByteArray(GCM_IV_LENGTH)
        SecureRandom().nextBytes(iv)
        cipher.init(Cipher.ENCRYPT_MODE, appKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val cipherText = cipher.doFinal(plaintext)
        val combined = ByteArray(iv.size + cipherText.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherText, 0, combined, iv.size, cipherText.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decryptWithPinAndKds(encryptedBase64: String, pin: CharArray, kds: ByteArray): ByteArray {
        val combined = Base64.decode(encryptedBase64, Base64.NO_WRAP)
        require(combined.size > GCM_IV_LENGTH + GCM_TAG_LENGTH_BYTES) {
            "Corrupted or truncated ciphertext"
        }
        val appKey = deriveAppKey(pin, kds)
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
        val cipherText = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, appKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(cipherText)
    }
}
