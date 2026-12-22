package com.becommconcept.phototech.android

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Clés gardées par la puce de sécurité du téléphone : elles ne peuvent pas en sortir. */
interface DeviceKeys {
    /** Lie le coffre à ce téléphone : une copie des fichiers ne permet pas d'essayer des codes ailleurs. */
    fun deviceKey(): SecretKey
    fun recreateBiometricKey(): Cipher
    /** Chiffreur à débloquer par l'empreinte ; null si les empreintes du téléphone ont changé. */
    fun biometricDecryptCipher(iv: ByteArray): Cipher?
    fun deleteBiometricKey()
}

class KeystoreDeviceKeys : DeviceKeys {
    private val store by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    override fun deviceKey(): SecretKey = store.getKey(DEVICE, null) as? SecretKey ?: generate(DEVICE) {}

    override fun recreateBiometricKey(): Cipher {
        deleteBiometricKey()
        val key = generate(BIOMETRIC) {
            setUserAuthenticationRequired(true)
            setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            setInvalidatedByBiometricEnrollment(true)
        }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun biometricDecryptCipher(iv: ByteArray): Cipher? = runCatching {
        val key = store.getKey(BIOMETRIC, null) as? SecretKey ?: return null
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }.getOrNull()

    override fun deleteBiometricKey() {
        runCatching { store.deleteEntry(BIOMETRIC) }
    }

    private fun generate(alias: String, extra: KeyGenParameterSpec.Builder.() -> Unit): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .apply(extra)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val DEVICE = "vault_device"
        const val BIOMETRIC = "vault_biometric"
    }
}
