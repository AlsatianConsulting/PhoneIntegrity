package dev.alsatianconsulting.phoneintegrity.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The session PIN.
 *
 * Two defences against guessing:
 * - The stored check value is PBKDF2 of the PIN, then HMAC'd with a
 *   non-exportable Keystore key (StrongBox where the phone has one). A copy
 *   of the app's files is useless off the phone: every guess has to go
 *   through this phone's secure hardware, and so through this class.
 * - Wrong PINs lock entry for longer and longer ([PinThrottle]). The lockout
 *   survives an app restart, and a reboot starts the current wait again
 *   rather than ending it. Each wrong PIN is reported to [onWrongPin] so an
 *   active session logs it.
 *
 * Limit: someone with root on the unlocked phone can still reset the counter
 * and drive the Keystore key as this app; the throttle is there for everyone
 * else.
 */
class PinManager(private val context: Context) {
    sealed class Check {
        object Ok : Check()
        data class Wrong(val failures: Int, val freeTriesLeft: Int, val lockoutMs: Long) : Check()
        data class Locked(val remainingMs: Long) : Check()
        object NoPin : Check()
    }

    // Lazy: this is credential-encrypted storage, which throws if touched before the user is
    // unlocked. A PinManager may be constructed in direct boot (BootResumeReceiver -> SessionManager);
    // only the PIN methods below touch it, and those run after unlock.
    private val prefs by lazy { context.getSharedPreferences("pin_gate", Context.MODE_PRIVATE) }

    fun hasPin(): Boolean = prefs.contains("pin_hash")

    fun setPin(pin: String) {
        require(pin.length >= 4) { "PIN must be at least 4 digits" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        synchronized(LOCK) {
            prefs.edit()
                .putString("pin_salt", b64(salt))
                .putString("pin_hash", hashV2(pin, salt))
                .putInt("pin_version", 2)
                .remove(FAILS).remove(LOCK_MS).remove(LOCK_UNTIL).remove(LOCK_BOOT)
                .commit()
        }
    }

    fun verify(pin: String): Boolean = check(pin) == Check.Ok

    fun check(pin: String): Check = synchronized(LOCK) {
        val result = checkLocked(pin)
        lastFailureText = when (result) {
            Check.Ok -> ""
            Check.NoPin -> "No PIN is set."
            is Check.Locked -> "Too many wrong PINs. Try again in ${PinThrottle.describe(result.remainingMs)}."
            is Check.Wrong -> if (result.lockoutMs > 0)
                "Wrong PIN. Locked for ${PinThrottle.describe(result.lockoutMs)}."
            else if (result.freeTriesLeft == 0)
                "Wrong PIN. The next wrong PIN locks entry for ${PinThrottle.describe(PinThrottle.lockoutMs(result.failures + 1))}."
            else
                "Wrong PIN. ${result.freeTriesLeft} more before a wait."
        }
        when (result) {
            is Check.Wrong -> onWrongPin?.invoke(result.failures, result.lockoutMs, false)
            is Check.Locked -> onWrongPin?.invoke(prefs.getInt(FAILS, 0), result.remainingMs, true)
            else -> Unit
        }
        result
    }

    /** Time left on the current lockout, for the UI. */
    fun lockoutRemainingMs(): Long = synchronized(LOCK) { remainingLocked() }

    fun resetPinForCryptoErase() {
        synchronized(LOCK) {
            prefs.edit().clear().commit()
            runCatching { keystore().deleteEntry(PEPPER_ALIAS) }
        }
    }

    private fun checkLocked(pin: String): Check {
        val salt = prefs.getString("pin_salt", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return Check.NoPin
        val expected = prefs.getString("pin_hash", null) ?: return Check.NoPin
        val remaining = remainingLocked()
        if (remaining > 0) return Check.Locked(remaining)

        val v2 = prefs.getInt("pin_version", 1) >= 2
        val actual = if (v2) hashV2(pin, salt) else hashV1(pin, salt)
        if (MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())) {
            val edit = prefs.edit().remove(FAILS).remove(LOCK_MS).remove(LOCK_UNTIL).remove(LOCK_BOOT)
            if (!v2) edit.putString("pin_hash", hashV2(pin, salt)).putInt("pin_version", 2)
            edit.commit()
            return Check.Ok
        }
        val failures = prefs.getInt(FAILS, 0) + 1
        val lockout = PinThrottle.lockoutMs(failures)
        prefs.edit()
            .putInt(FAILS, failures)
            .putLong(LOCK_MS, lockout)
            .putLong(LOCK_UNTIL, SystemClock.elapsedRealtime() + lockout)
            .putInt(LOCK_BOOT, bootCount())
            .commit()
        return Check.Wrong(failures, PinThrottle.freeTriesLeft(failures), lockout)
    }

    /**
     * Uses the time since boot, which the clock in Settings can't change. After
     * a reboot that clock restarts, so the whole lockout starts again.
     */
    private fun remainingLocked(): Long {
        val lockMs = prefs.getLong(LOCK_MS, 0)
        if (lockMs <= 0) return 0
        val now = SystemClock.elapsedRealtime()
        if (prefs.getInt(LOCK_BOOT, -1) != bootCount()) {
            prefs.edit().putLong(LOCK_UNTIL, now + lockMs).putInt(LOCK_BOOT, bootCount()).commit()
            return lockMs
        }
        return maxOf(0, prefs.getLong(LOCK_UNTIL, 0) - now)
    }

    private fun bootCount(): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    /** Version 1, kept only to check and upgrade PINs set before version 2. */
    private fun hashV1(pin: String, salt: ByteArray): String = b64(pbkdf2(pin, salt))

    private fun hashV2(pin: String, salt: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(pepperKey())
        return b64(mac.doFinal(pbkdf2(pin, salt)))
    }

    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun pepperKey(): SecretKey {
        (keystore().getKey(PEPPER_ALIAS, null) as? SecretKey)?.let { return it }
        fun generate(strongBox: Boolean): SecretKey {
            val spec = KeyGenParameterSpec.Builder(PEPPER_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .apply { if (strongBox) setIsStrongBoxBacked(true) }
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
                .apply { init(spec) }.generateKey()
        }
        return try { generate(strongBox = true) } catch (_: StrongBoxUnavailableException) { generate(strongBox = false) }
    }

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    companion object {
        private val LOCK = Any()
        private const val PEPPER_ALIAS = "pin_pepper_v1"
        private const val FAILS = "pin_failures"
        private const val LOCK_MS = "pin_lock_ms"
        private const val LOCK_UNTIL = "pin_lock_until_elapsed"
        private const val LOCK_BOOT = "pin_lock_boot"

        /** What the last failed check should tell the user. */
        @Volatile var lastFailureText: String = ""
            private set

        /** Set by the app to log wrong PINs into an active session: (failures, lockout or remaining ms, whileLocked). */
        @Volatile var onWrongPin: ((Int, Long, Boolean) -> Unit)? = null
    }
}
