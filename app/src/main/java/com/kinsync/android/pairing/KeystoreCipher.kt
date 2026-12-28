package com.kinsync.android.pairing

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts one small secret with an AES key that never leaves the Android Keystore. Used instead of
 * `EncryptedSharedPreferences`, which Google has deprecated.
 */
class KeystoreCipher(private val keyAlias: String) {

    /**
     * Encrypts [plaintext] with a new key. Text encrypted earlier can no longer be read, so a key
     * that the phone has lost or damaged never blocks storing a new secret.
     */
    fun encryptWithNewKey(plaintext: ByteArray): ByteArray = translatingProviderErrors {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, generateKey())
        cipher.iv + cipher.doFinal(plaintext)
    }

    /** @throws GeneralSecurityException if the key is gone or [encrypted] was changed */
    fun decrypt(encrypted: ByteArray): ByteArray = translatingProviderErrors {
        if (encrypted.size <= IV_BYTES) throw GeneralSecurityException("Encrypted data is too short")
        val key = keyStore().getKey(keyAlias, null) as? SecretKey
            ?: throw GeneralSecurityException("Key is missing")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, encrypted, 0, IV_BYTES))
        cipher.doFinal(encrypted, IV_BYTES, encrypted.size - IV_BYTES)
    }

    fun deleteKey() = translatingProviderErrors { keyStore().deleteEntry(keyAlias) }

    private fun generateKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(spec)
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    /** The Keystore reports some faults of the phone as unchecked [ProviderException]s. */
    private fun <T> translatingProviderErrors(block: () -> T): T = try {
        block()
    } catch (error: ProviderException) {
        throw GeneralSecurityException("Android Keystore failed", error)
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
