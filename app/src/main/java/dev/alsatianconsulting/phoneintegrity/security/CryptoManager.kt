package dev.alsatianconsulting.phoneintegrity.security

import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class CryptoManager(private val keyStoreManager: KeyStoreManager = KeyStoreManager()) {
    fun encrypt(sessionId: String, plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(sessionId))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return "${b64(cipher.iv)}:${b64(encrypted)}"
    }

    fun decrypt(sessionId: String, ciphertext: String): String {
        return decryptBytes(sessionId, ciphertext.toByteArray(Charsets.UTF_8)).toString(Charsets.UTF_8)
    }

    fun encryptBytes(sessionId: String, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(sessionId))
        val encrypted = cipher.doFinal(plaintext)
        return "${b64(cipher.iv)}:${b64(encrypted)}".toByteArray(Charsets.UTF_8)
    }

    fun decryptBytes(sessionId: String, ciphertext: ByteArray): ByteArray {
        val parts = ciphertext.toString(Charsets.UTF_8).split(":", limit = 2)
        require(parts.size == 2) { "Invalid encrypted payload" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(sessionId),
            GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))
        )
        return cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP))
    }

    fun cryptoErase(sessionId: String) {
        keyStoreManager.deleteKey(alias(sessionId))
    }

    private fun key(sessionId: String): SecretKey = keyStoreManager.getOrCreateAesKey(alias(sessionId))
    private fun alias(sessionId: String) = "phone_integrity_session_$sessionId"
    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
