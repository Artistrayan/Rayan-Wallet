package com.example.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class BiometricAvailability {
    AVAILABLE,
    NOT_ENROLLED,
    NO_HARDWARE,
    UNAVAILABLE
}

/**
 * Hardware-bound BiometricPrompt integration using an Android Keystore AES-256-GCM key
 * that requires strong biometric authentication per use (invalidated if biometrics change).
 */
object BiometricHelper {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val BIO_KEY_ALIAS = "rayan_wallet_bio_key"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val CIPHER_MODE = "AES/GCM/NoPadding"

    fun checkAvailability(context: Context): BiometricAvailability {
        val bm = BiometricManager.from(context)
        return when (bm.canAuthenticate(BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
            else -> BiometricAvailability.UNAVAILABLE
        }
    }

    private fun getOrCreateBiometricKey(recreate: Boolean = false): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (recreate && keyStore.containsAlias(BIO_KEY_ALIAS)) {
            keyStore.deleteEntry(BIO_KEY_ALIAS)
        }
        if (!keyStore.containsAlias(BIO_KEY_ALIAS)) {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val builder = KeyGenParameterSpec.Builder(
                BIO_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            }
            kg.init(builder.build())
            kg.generateKey()
        }
        return keyStore.getKey(BIO_KEY_ALIAS, null) as SecretKey
    }

    fun deleteBiometricKey() {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(BIO_KEY_ALIAS)) {
                keyStore.deleteEntry(BIO_KEY_ALIAS)
            }
        } catch (_: Exception) {
            SecureLogger.w("Biometric", "Failed to delete biometric keystore key")
        }
    }

    fun enrollBiometricEncryption(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        cancelText: String,
        seed: ByteArray,
        onSuccess: (wrappedBase64: String) -> Unit,
        onError: (message: String) -> Unit
    ) {
        val cipher = try {
            val key = getOrCreateBiometricKey(recreate = true)
            Cipher.getInstance(CIPHER_MODE).apply { init(Cipher.ENCRYPT_MODE, key) }
        } catch (e: Exception) {
            onError("Biometric keystore unavailable")
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val authedCipher = result.cryptoObject?.cipher
                            ?: throw IllegalStateException("Missing authenticated cipher")
                        val iv = authedCipher.iv
                        val encrypted = authedCipher.doFinal(seed)
                        val combined = ByteArray(iv.size + encrypted.size)
                        System.arraycopy(iv, 0, combined, 0, iv.size)
                        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
                        onSuccess(Base64.encodeToString(combined, Base64.NO_WRAP))
                    } catch (_: Exception) {
                        onError("Failed to protect wallet with biometrics")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(cancelText)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    fun unlockWithBiometrics(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        cancelText: String,
        wrappedBase64: String,
        onSuccess: (decryptedSeed: ByteArray) -> Unit,
        onError: (message: String) -> Unit
    ) {
        val combined = try {
            Base64.decode(wrappedBase64, Base64.NO_WRAP)
        } catch (_: Exception) {
            onError("Corrupted biometric record")
            return
        }
        if (combined.size <= GCM_IV_LEN + 16) {
            onError("Invalid biometric record")
            return
        }
        val iv = combined.copyOfRange(0, GCM_IV_LEN)
        val ciphertext = combined.copyOfRange(GCM_IV_LEN, combined.size)

        val cipher = try {
            val key = getOrCreateBiometricKey(recreate = false)
            Cipher.getInstance(CIPHER_MODE).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
        } catch (_: Exception) {
            onError("Biometrics changed or unavailable; please unlock with PIN")
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val authedCipher = result.cryptoObject?.cipher
                            ?: throw IllegalStateException("Missing authenticated cipher")
                        val decrypted = authedCipher.doFinal(ciphertext)
                        onSuccess(decrypted)
                    } catch (_: Exception) {
                        onError("Biometric unlock failed; please use PIN")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(cancelText)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}
