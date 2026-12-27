package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Genuine client-side End-to-End Encryption (E2EE) engine.
 * - Uses EC P-256 (secp256r1) keypair per device/user, private key wrapped inside Android Keystore AES-256-GCM.
 * - Derives shared conversation key via ECDH + HKDF-SHA256.
 * - Encrypts every message AND every attachment chunk with AES-256-GCM and a fresh 96-bit random IV.
 * - Never transmits or logs private keys or plaintext.
 * - Generates a human-verifiable Safety Number (fingerprint) from both sorted public keys.
 */
object E2eeManager {
    private const val PREFS_NAME = "almufakira_e2ee_keys"
    private const val KEY_WRAPPED_PRIV = "wrapped_ec_private_key"
    private const val KEY_PUB_B64 = "ec_public_key_b64"
    private const val KEYSTORE_WRAP_ALIAS = "almufakira_e2ee_wrap_v1"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    data class EncryptedPayload(
        val ciphertextBase64: String,
        val ivBase64: String,
    )

    data class IdentityKeys(
        val keyPair: KeyPair,
        val publicKeyBase64: String,
        val fingerprint: String,
    )

    /** Pure crypto helper: generate a fresh EC P-256 identity keypair. */
    fun generateIdentityKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        return kpg.generateKeyPair()
    }

    /** Load existing Keystore-wrapped EC identity keypair for [userId], or generate & store a new one. */
    fun getOrCreateIdentityKeys(context: Context, userId: String): IdentityKeys {
        val prefs = context.applicationContext.getSharedPreferences("${PREFS_NAME}_$userId", Context.MODE_PRIVATE)
        val wrappedPriv = prefs.getString(KEY_WRAPPED_PRIV, null)
        val pubB64 = prefs.getString(KEY_PUB_B64, null)

        if (!wrappedPriv.isNullOrBlank() && !pubB64.isNullOrBlank()) {
            try {
                val privBytes = unwrapWithKeystore(wrappedPriv)
                val pubBytes = decodeB64(pubB64)
                val kf = KeyFactory.getInstance("EC")
                val privKey = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                val pubKey = kf.generatePublic(X509EncodedKeySpec(pubBytes))
                return IdentityKeys(
                    keyPair = KeyPair(pubKey, privKey),
                    publicKeyBase64 = pubB64,
                    fingerprint = computeKeyFingerprint(pubBytes),
                )
            } catch (_: Exception) {
                // Fall through and regenerate if keystore key was invalidated
            }
        }

        val generated = generateIdentityKeyPair()
        val newPubBytes = generated.public.encoded
        val newPubB64 = encodeB64(newPubBytes)
        val newWrappedPriv = wrapWithKeystore(generated.private.encoded)
        prefs.edit()
            .putString(KEY_WRAPPED_PRIV, newWrappedPriv)
            .putString(KEY_PUB_B64, newPubB64)
            .apply()

        return IdentityKeys(
            keyPair = generated,
            publicKeyBase64 = newPubB64,
            fingerprint = computeKeyFingerprint(newPubBytes),
        )
    }

    /** Wipe local private key when deleting account. */
    fun clearIdentityKeys(context: Context, userId: String) {
        context.applicationContext
            .getSharedPreferences("${PREFS_NAME}_$userId", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun decodePublicKey(base64Spki: String): PublicKey {
        val bytes = decodeB64(base64Spki)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    /**
     * Derive a 256-bit AES session key via ECDH(myPriv, peerPub) + HKDF-SHA256.
     */
    fun deriveSharedAesKey(
        myPrivateKey: PrivateKey,
        peerPublicKey: PublicKey,
        contextInfo: String = "almufakira-e2ee-v1",
    ): SecretKey {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPrivateKey)
        agreement.doPhase(peerPublicKey, true)
        val sharedSecret = agreement.generateSecret()

        // HKDF-SHA256 (Extract + Expand)
        val salt = "almufakira-hkdf-salt-v1".toByteArray(Charsets.UTF_8)
        val prk = hmacSha256(salt, sharedSecret)
        val infoBytes = contextInfo.toByteArray(Charsets.UTF_8) + byteArrayOf(0x01)
        val okm = hmacSha256(prk, infoBytes)
        return SecretKeySpec(okm.copyOf(32), "AES")
    }

    fun encryptBytes(plainBytes: ByteArray, sharedKey: SecretKey): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, sharedKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainBytes)
        return EncryptedPayload(
            ciphertextBase64 = encodeB64(ciphertext),
            ivBase64 = encodeB64(iv),
        )
    }

    fun decryptBytes(payload: EncryptedPayload, sharedKey: SecretKey): ByteArray {
        val iv = decodeB64(payload.ivBase64)
        val ciphertext = decodeB64(payload.ciphertextBase64)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, sharedKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    fun encryptText(plainText: String, sharedKey: SecretKey): EncryptedPayload =
        encryptBytes(plainText.toByteArray(Charsets.UTF_8), sharedKey)

    fun decryptText(payload: EncryptedPayload, sharedKey: SecretKey): String =
        String(decryptBytes(payload, sharedKey), Charsets.UTF_8)

    fun computeKeyFingerprint(publicKeyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBytes)
        return digest.take(12).joinToString(":") { "%02X".format(it) }
    }

    /**
     * Symmetric Safety Number derived identically on both devices from sorted public keys.
     * Formatted as 6 groups of 4 hex characters for easy out-of-band comparison.
     */
    fun computeSafetyNumber(pubKeyABase64: String, pubKeyBBase64: String): String {
        val sorted = listOf(pubKeyABase64.trim(), pubKeyBBase64.trim()).sorted()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${sorted[0]}|${sorted[1]}".toByteArray(Charsets.UTF_8))
        val hex = digest.take(12).joinToString("") { "%02X".format(it) }
        return hex.chunked(4).joinToString(" ")
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun wrapWithKeystore(plainBytes: ByteArray): String {
        val secretKey = getOrCreateKeystoreWrapKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        return "${encodeB64(cipher.iv)}:${encodeB64(cipher.doFinal(plainBytes))}"
    }

    private fun unwrapWithKeystore(wrapped: String): ByteArray {
        val parts = wrapped.split(":")
        require(parts.size == 2) { "Invalid wrapped E2EE key" }
        val secretKey = getOrCreateKeystoreWrapKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, decodeB64(parts[0])))
        return cipher.doFinal(decodeB64(parts[1]))
    }

    private fun getOrCreateKeystoreWrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEYSTORE_WRAP_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_WRAP_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    // Use java.util.Base64-free Android Base64 with JVM fallback safety
    private fun encodeB64(bytes: ByteArray): String =
        try {
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getEncoder().encodeToString(bytes)
        }

    private fun decodeB64(str: String): ByteArray =
        try {
            Base64.decode(str, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getDecoder().decode(str)
        }
}
