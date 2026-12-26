package dev.alsatianconsulting.phoneintegrity.security

import android.content.Context
import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

class DatabaseKeyManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("database_key", Context.MODE_PRIVATE)
    private val keyStoreManager = KeyStoreManager()

    fun getOrCreatePassphrase(): ByteArray {
        val stored = prefs.getString("wrapped_passphrase", null)
        if (stored != null) return unwrap(stored)

        val passphrase = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("wrapped_passphrase", wrap(passphrase)).apply()
        return passphrase
    }

    fun cryptoErase() {
        prefs.edit().clear().apply()
        keyStoreManager.deleteKey(KEY_ALIAS)
    }

    private fun wrap(plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyStoreManager.getOrCreateAesKey(KEY_ALIAS))
        val encrypted = cipher.doFinal(plain)
        return "${b64(cipher.iv)}:${b64(encrypted)}"
    }

    private fun unwrap(stored: String): ByteArray {
        val parts = stored.split(":", limit = 2)
        require(parts.size == 2) { "Invalid wrapped database passphrase" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            keyStoreManager.getOrCreateAesKey(KEY_ALIAS),
            GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))
        )
        return cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP))
    }

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    companion object {
        private const val KEY_ALIAS = "phone_integrity_room_database_key"
    }
}
