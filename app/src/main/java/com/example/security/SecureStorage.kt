package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import com.example.crypto.SecureMemory

interface CryptoProvider {
    fun getKeystoreKey(): SecretKey
}

object DefaultCryptoProvider : CryptoProvider {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val ALIAS_WALLET = "vlive_wallet_key"

    override fun getKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        
        if (!keyStore.containsAlias(ALIAS_WALLET)) {
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val builder = KeyGenParameterSpec.Builder(
                ALIAS_WALLET,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            
            keyGenerator.init(builder.build())
            keyGenerator.generateKey()
        }
        
        return keyStore.getKey(ALIAS_WALLET, null) as SecretKey
    }
}

object SecureStorage {
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_LENGTH = 128

    var cryptoProvider: CryptoProvider = DefaultCryptoProvider

    private fun getKeystoreKey(): SecretKey = cryptoProvider.getKeystoreKey()

    /**
     * Encrypts a randomly generated Key Derivation Secret (KDS) using Android Keystore.
     */
    fun generateAndEncryptKds(): Pair<ByteArray, String> {
        val kds = ByteArray(32)
        SecureRandom().nextBytes(kds)
        
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getKeystoreKey())
        
        val iv = cipher.iv
        val cipherText = cipher.doFinal(kds)
        
        val combined = ByteArray(iv.size + cipherText.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherText, 0, combined, iv.size, cipherText.size)
        
        val encryptedKdsBase64 = Base64.encodeToString(combined, Base64.NO_WRAP)
        return Pair(kds, encryptedKdsBase64)
    }

    /**
     * Decrypts the KDS using Android Keystore.
     */
    fun decryptKds(encryptedKdsBase64: String): ByteArray {
        val combined = Base64.decode(encryptedKdsBase64, Base64.NO_WRAP)
        val iv = ByteArray(GCM_IV_LENGTH)
        val cipherText = ByteArray(combined.size - GCM_IV_LENGTH)
        
        System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH)
        System.arraycopy(combined, GCM_IV_LENGTH, cipherText, 0, cipherText.size)
        
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.DECRYPT_MODE, getKeystoreKey(), spec)
        
        return cipher.doFinal(cipherText)
    }

    /**
     * Derives an App Key securely using PBKDF2 with the given PIN and KDS as salt.
     * The combination of PIN (user knowledge) and KDS (hardware bound Keystore secret)
     * prevents offline brute force attacks.
     */
    private fun deriveAppKey(pin: CharArray, kds: ByteArray): SecretKey {
        val iterations = 100000
        val keyLength = 256
        val spec = PBEKeySpec(pin, kds, iterations, keyLength)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val secretBytes = factory.generateSecret(spec).encoded
            val secretKey = SecretKeySpec(secretBytes, "AES")
            SecureMemory.clear(secretBytes)
            return secretKey
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Encrypts the wallet seed using the derived App Key.
     */
    fun encryptSeed(seed: ByteArray, pin: CharArray, kds: ByteArray): String {
        val appKey = deriveAppKey(pin, kds)
        
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        
        val iv = ByteArray(GCM_IV_LENGTH)
        SecureRandom().nextBytes(iv)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        
        cipher.init(Cipher.ENCRYPT_MODE, appKey, spec)
        val cipherText = cipher.doFinal(seed)
        
        val combined = ByteArray(iv.size + cipherText.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherText, 0, combined, iv.size, cipherText.size)
        
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * Decrypts the wallet seed using the derived App Key.
     */
    fun decryptSeed(encryptedSeedBase64: String, pin: CharArray, kds: ByteArray): ByteArray {
        val appKey = deriveAppKey(pin, kds)
        val combined = Base64.decode(encryptedSeedBase64, Base64.NO_WRAP)
        
        val iv = ByteArray(GCM_IV_LENGTH)
        val cipherText = ByteArray(combined.size - GCM_IV_LENGTH)
        
        System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH)
        System.arraycopy(combined, GCM_IV_LENGTH, cipherText, 0, cipherText.size)
        
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.DECRYPT_MODE, appKey, spec)
        
        return cipher.doFinal(cipherText)
    }
}
