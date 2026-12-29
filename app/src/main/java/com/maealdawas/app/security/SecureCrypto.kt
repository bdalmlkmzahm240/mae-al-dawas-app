package com.maealdawas.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware/Keystore-backed AES-256-GCM encryption for local sensitive data
 * and Supabase authentication session tokens.
 */
object SecureCrypto {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "maealdawas_aes_gcm_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128
    private const val CIPHERTEXT_PREFIX = "enc:v1:"

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) {
            return existingKey
        }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun isEncrypted(value: String): Boolean {
        return value.startsWith(CIPHERTEXT_PREFIX)
    }

    fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))

        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)

        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        return "$CIPHERTEXT_PREFIX$encoded"
    }

    /**
     * Decrypts an AES-256-GCM encrypted string.
     * Throws an exception if ciphertext is corrupted or tampered.
     */
    fun decrypt(ciphertext: String): String {
        require(isEncrypted(ciphertext)) { "Data is not encrypted with the expected format." }
        val raw = Base64.decode(ciphertext.removePrefix(CIPHERTEXT_PREFIX), Base64.NO_WRAP)
        require(raw.size > IV_LENGTH_BYTES) { "Invalid encrypted payload length." }

        val iv = raw.copyOfRange(0, IV_LENGTH_BYTES)
        val payload = raw.copyOfRange(IV_LENGTH_BYTES, raw.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)

        val plainBytes = cipher.doFinal(payload)
        return String(plainBytes, StandardCharsets.UTF_8)
    }
}
