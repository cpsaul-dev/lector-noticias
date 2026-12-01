package dev.cpsaul.noticias.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Almacén criptográfico unificado sobre AndroidKeyStore (AES-256-GCM, sin padding).
 * Reutilizado por AppPreferences y AndroidKeystoreChatGptSessionStore para evitar duplicación.
 */
class SecretStore(
    private val keyAlias: String
) {

    fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plain)
        return iv + cipherText
    }

    fun decryptBytes(encrypted: ByteArray): ByteArray {
        require(encrypted.size >= IV_BYTES + 1) { "Encrypted payload too short" }
        val iv = encrypted.copyOfRange(0, IV_BYTES)
        val cipherText = encrypted.copyOfRange(IV_BYTES, encrypted.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    fun encryptString(plain: String, prefix: String = DEFAULT_ENC_PREFIX): String {
        if (plain.isBlank()) return ""
        return runCatching {
            val combined = encryptBytes(plain.toByteArray(Charsets.UTF_8))
            prefix + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault(plain)
    }

    fun decryptString(stored: String, prefix: String = DEFAULT_ENC_PREFIX): String {
        if (stored.isBlank()) return ""
        if (!stored.startsWith(prefix)) return stored
        return runCatching {
            val raw = Base64.decode(stored.removePrefix(prefix), Base64.NO_WRAP)
            decryptBytes(raw).toString(Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_BITS)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val AES_KEY_BITS = 256
        const val DEFAULT_ENC_PREFIX = "enc_v1:"
    }
}
