package com.example.calcplus

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.min

class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)
    val isSet get() = prefs.contains("hash")
    var fingerprint
        get() = prefs.getBoolean("fp", false)
        private set(v) = prefs.edit().putBoolean("fp", v).apply()

    private fun derive(code: String, salt: ByteArray) =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(code.toCharArray(), salt, 200_000, 256)).encoded

    fun set(code: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("salt", Base64.encodeToString(salt, 0))
            .putString("hash", Base64.encodeToString(derive(code, salt), 0)).apply()
    }

    // Silent growing delay after 5 wrong codes
    fun check(code: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < prefs.getLong("until", 0)) return false
        val salt = Base64.decode(prefs.getString("salt", ""), 0)
        val ok = derive(code, salt).contentEquals(Base64.decode(prefs.getString("hash", ""), 0))
        val fails = if (ok) 0 else prefs.getInt("fails", 0) + 1
        val delay = if (fails >= 5) min(30_000L shl min(fails - 5, 7), 3_600_000L) else 0L
        prefs.edit().putInt("fails", fails).putLong("until", now + delay).apply()
        return ok
    }

    // The key is invalidated by Android if a new fingerprint is enrolled
    fun enableFingerprint(): Boolean = try {
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder("fp", KeyProperties.PURPOSE_ENCRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .build())
        gen.generateKey()
        fingerprint = true
        true
    } catch (e: Exception) { false }

    fun disableFingerprint() { fingerprint = false }

    fun cipher(): Cipher? = try {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, store.getKey("fp", null) as SecretKey)
        }
    } catch (e: Exception) { null }
}
