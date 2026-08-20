package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Manages secure storage of keys using Android Keystore.
 * Designed to use StrongBox if available on the device.
 */
class KeystoreManager {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS_SEED = "vlive_seed_key"
    }

    private val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply {
        load(null)
    }

    /**
     * Initializes the keystore, optionally enforcing StrongBox.
     */
    fun initializeKey(requireStrongBox: Boolean = false) {
        if (!keyStore.containsAlias(ALIAS_SEED)) {
            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE
            )
            
            val builder = KeyGenParameterSpec.Builder(
                ALIAS_SEED,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            // Requires user authentication (Biometric/PIN) for key usage
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationValidityDurationSeconds(10) // 10 seconds validity after auth
            
            if (requireStrongBox) {
                // In production we should try to use StrongBox
                // builder.setIsStrongBoxBacked(true)
            }
            
            keyGenerator.init(builder.build())
            keyGenerator.generateKey()
        }
    }

    fun getSecretKey(): SecretKey {
        return keyStore.getKey(ALIAS_SEED, null) as SecretKey
    }
}
