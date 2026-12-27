package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private val Context.securityDataStore by preferencesDataStore(name = "almufakira_security_prefs")

/**
 * Manages salted PBKDF2-HMAC-SHA256 passcode hashing, one-time recovery code hashing,
 * Android Keystore-wrapped HMAC key for instant variable-length editor scanning,
 * failed-attempt lockout backoff, and auto-lock settings.
 *
 * Plaintext passcode and passcode length are NEVER persisted anywhere.
 */
class PasscodeManager(private val context: Context) {

    data class SecuritySettings(
        val isConfigured: Boolean = false,
        val autoLockOnBackground: Boolean = true,
        val autoLockTimeoutSeconds: Int = 30,
        val failedAttempts: Int = 0,
        val lockedUntilEpochMs: Long = 0L,
        val verifiedSafetyFingerprint: String = "",
    )

    val settingsFlow: Flow<SecuritySettings> = context.securityDataStore.data.map { prefs ->
        SecuritySettings(
            isConfigured = !prefs[KEY_PASSCODE_HASH].isNullOrBlank(),
            autoLockOnBackground = prefs[KEY_AUTO_LOCK] ?: true,
            autoLockTimeoutSeconds = prefs[KEY_AUTO_LOCK_TIMEOUT] ?: 30,
            failedAttempts = prefs[KEY_FAILED_ATTEMPTS] ?: 0,
            lockedUntilEpochMs = prefs[KEY_LOCKED_UNTIL] ?: 0L,
            verifiedSafetyFingerprint = prefs[KEY_VERIFIED_PEER_FP] ?: "",
        )
    }

    suspend fun isConfigured(): Boolean = settingsFlow.first().isConfigured

    suspend fun setAutoLock(enabled: Boolean, timeoutSeconds: Int) {
        context.securityDataStore.edit { prefs ->
            prefs[KEY_AUTO_LOCK] = enabled
            prefs[KEY_AUTO_LOCK_TIMEOUT] = timeoutSeconds.coerceIn(0, 300)
        }
    }

    suspend fun setVerifiedPeerFingerprint(fingerprint: String) {
        context.securityDataStore.edit { prefs ->
            prefs[KEY_VERIFIED_PEER_FP] = fingerprint
        }
    }

    /**
     * Configures the initial passcode and generates a one-time recovery key (returned once to display).
     */
    suspend fun configurePasscode(passcode: String): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val hash = pbkdf2(passcode, salt, PBKDF2_ITERATIONS)

        val hmacKeyBytes = ByteArray(32).also(random::nextBytes)
        val wrappedHmacKey = wrapWithKeystore(hmacKeyBytes)
        val triggerMac = hmacSha256(passcode, hmacKeyBytes)

        val recoveryCode = generateRecoveryCode(random)
        val recoveryNormalized = normalizeRecoveryCode(recoveryCode)
        val recoverySalt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val recoveryHash = pbkdf2(recoveryNormalized, recoverySalt, PBKDF2_ITERATIONS)

        context.securityDataStore.edit { prefs ->
            prefs[KEY_PASSCODE_SALT] = encodeB64(salt)
            prefs[KEY_PASSCODE_HASH] = encodeB64(hash)
            prefs[KEY_HMAC_KEY_WRAPPED] = wrappedHmacKey
            prefs[KEY_TRIGGER_HMAC] = encodeB64(triggerMac)
            prefs[KEY_RECOVERY_SALT] = encodeB64(recoverySalt)
            prefs[KEY_RECOVERY_HASH] = encodeB64(recoveryHash)
            prefs[KEY_FAILED_ATTEMPTS] = 0
            prefs[KEY_LOCKED_UNTIL] = 0L
        }
        return recoveryCode
    }

    /**
     * Fast HMAC check against the wrapped device key for live note-editor scanning.
     * Followed immediately by [verifyPasscodeFull] before opening the hidden portal.
     */
    suspend fun matchesTriggerQuick(candidate: String): Boolean {
        val prefs = context.securityDataStore.data.first()
        val wrapped = prefs[KEY_HMAC_KEY_WRAPPED] ?: return false
        val expectedB64 = prefs[KEY_TRIGGER_HMAC] ?: return false
        return try {
            val hmacKey = unwrapWithKeystore(wrapped)
            val expected = decodeB64(expectedB64)
            val actual = hmacSha256(candidate, hmacKey)
            MessageDigest.isEqual(actual, expected)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Full PBKDF2-HMAC-SHA256 verification with constant-time comparison and lockout check.
     */
    suspend fun verifyPasscodeFull(passcode: String): Boolean {
        val prefs = context.securityDataStore.data.first()
        val lockedUntil = prefs[KEY_LOCKED_UNTIL] ?: 0L
        if (System.currentTimeMillis() < lockedUntil) return false

        val saltB64 = prefs[KEY_PASSCODE_SALT] ?: return false
        val hashB64 = prefs[KEY_PASSCODE_HASH] ?: return false
        val ok = try {
            val actual = pbkdf2(passcode, decodeB64(saltB64), PBKDF2_ITERATIONS)
            MessageDigest.isEqual(actual, decodeB64(hashB64))
        } catch (_: Exception) {
            false
        }
        recordAttemptResult(ok)
        return ok
    }

    /**
     * Verifies the one-time recovery code (PBKDF2) with constant-time comparison and lockout check.
     */
    suspend fun verifyRecoveryCode(recoveryInput: String): Boolean {
        val prefs = context.securityDataStore.data.first()
        val lockedUntil = prefs[KEY_LOCKED_UNTIL] ?: 0L
        if (System.currentTimeMillis() < lockedUntil) return false

        val normalized = normalizeRecoveryCode(recoveryInput)
        if (normalized.length != 16) return false

        val saltB64 = prefs[KEY_RECOVERY_SALT] ?: return false
        val hashB64 = prefs[KEY_RECOVERY_HASH] ?: return false
        val ok = try {
            val actual = pbkdf2(normalized, decodeB64(saltB64), PBKDF2_ITERATIONS)
            MessageDigest.isEqual(actual, decodeB64(hashB64))
        } catch (_: Exception) {
            false
        }
        recordAttemptResult(ok)
        return ok
    }

    /**
     * Verifies the one-time recovery code (PBKDF2) and rotates the passcode + issues a new recovery key.
     */
    suspend fun resetWithRecoveryCode(recoveryInput: String, newPasscode: String): String? {
        if (!verifyRecoveryCode(recoveryInput)) return null
        return configurePasscode(newPasscode)
    }

    suspend fun getRemainingLockoutSeconds(): Long {
        val lockedUntil = context.securityDataStore.data.first()[KEY_LOCKED_UNTIL] ?: 0L
        val remaining = lockedUntil - System.currentTimeMillis()
        return if (remaining > 0) (remaining + 999L) / 1000L else 0L
    }

    private suspend fun recordAttemptResult(success: Boolean) {
        context.securityDataStore.edit { prefs ->
            if (success) {
                prefs[KEY_FAILED_ATTEMPTS] = 0
                prefs[KEY_LOCKED_UNTIL] = 0L
            } else {
                val attempts = (prefs[KEY_FAILED_ATTEMPTS] ?: 0) + 1
                prefs[KEY_FAILED_ATTEMPTS] = attempts
                val delayMs = when {
                    attempts >= 10 -> 120_000L
                    attempts >= 5 -> 30_000L
                    else -> 0L
                }
                if (delayMs > 0L) {
                    prefs[KEY_LOCKED_UNTIL] = System.currentTimeMillis() + delayMs
                }
            }
        }
    }

    private fun wrapWithKeystore(plainBytes: ByteArray): String {
        val secretKey = getOrCreateKeystoreAesKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plainBytes)
        return "${encodeB64(iv)}:${encodeB64(ciphertext)}"
    }

    private fun unwrapWithKeystore(wrapped: String): ByteArray {
        val parts = wrapped.split(":")
        require(parts.size == 2) { "Invalid wrapped key format" }
        val iv = decodeB64(parts[0])
        val ciphertext = decodeB64(parts[1])
        val secretKey = getOrCreateKeystoreAesKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateKeystoreAesKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return keyGenerator.generateKey()
    }

    companion object {
        private const val KEYSTORE_ALIAS = "almufakira_hmac_wrap_v1"
        private const val SALT_BYTES = 16
        const val PBKDF2_ITERATIONS = 120_000
        private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        private val KEY_PASSCODE_SALT = stringPreferencesKey("passcode_salt")
        private val KEY_PASSCODE_HASH = stringPreferencesKey("passcode_hash")
        private val KEY_HMAC_KEY_WRAPPED = stringPreferencesKey("hmac_key_wrapped")
        private val KEY_TRIGGER_HMAC = stringPreferencesKey("trigger_hmac")
        private val KEY_RECOVERY_SALT = stringPreferencesKey("recovery_salt")
        private val KEY_RECOVERY_HASH = stringPreferencesKey("recovery_hash")
        private val KEY_FAILED_ATTEMPTS = intPreferencesKey("failed_attempts")
        private val KEY_LOCKED_UNTIL = longPreferencesKey("locked_until_ms")
        private val KEY_AUTO_LOCK = booleanPreferencesKey("auto_lock_bg")
        private val KEY_AUTO_LOCK_TIMEOUT = intPreferencesKey("auto_lock_timeout_sec")
        private val KEY_VERIFIED_PEER_FP = stringPreferencesKey("verified_peer_fp")

        fun pbkdf2(input: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
            val spec = PBEKeySpec(input.toCharArray(), salt, iterations, 256)
            return try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }

        fun hmacSha256(input: String, keyBytes: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
            return mac.doFinal(input.toByteArray(Charsets.UTF_8))
        }

        fun generateRecoveryCode(random: SecureRandom = SecureRandom()): String {
            return (0 until 4).joinToString("-") {
                buildString(4) {
                    repeat(4) {
                        append(RECOVERY_ALPHABET[random.nextInt(RECOVERY_ALPHABET.length)])
                    }
                }
            }
        }

        fun normalizeRecoveryCode(raw: String): String =
            raw.uppercase().replace(Regex("[^A-Z0-9]"), "")

        private fun encodeB64(bytes: ByteArray): String =
            Base64.encodeToString(bytes, Base64.NO_WRAP)

        private fun decodeB64(str: String): ByteArray =
            Base64.decode(str, Base64.NO_WRAP)
    }
}
