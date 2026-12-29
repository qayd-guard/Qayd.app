package com.qayd.android.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure crypto helpers (JVM-testable) + Android Keystore AES-256-GCM envelope encryption.
 */
object CryptoPrimitives {
    private val RNG = SecureRandom()
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_BITS = 256

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also { RNG.nextBytes(it) }

    fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    fun fromHex(hex: String): ByteArray {
        val clean = hex.trim()
        if (clean.length % 2 != 0) return ByteArray(0)
        return ByteArray(clean.length / 2) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(StandardCharsets.UTF_8),
            b.toByteArray(StandardCharsets.UTF_8)
        )
    }

    fun generateRequestId(): String {
        val raw = randomBytes(4)
        return toHex(raw).uppercase()
    }

    fun generateDeviceId(): String {
        val raw = randomBytes(8)
        return toHex(raw).uppercase().chunked(4).joinToString("-")
    }

    fun generateRecoveryCode(): String {
        val bytes = randomBytes(16)
        val chars = CharArray(16) { idx ->
            RECOVERY_ALPHABET[(bytes[idx].toInt() and 0xFF) % RECOVERY_ALPHABET.length]
        }
        return String(chars).chunked(4).joinToString("-")
    }

    fun hashPinPbkdf2(saltHex: String, pin: String): String {
        val spec = PBEKeySpec(
            pin.toCharArray(),
            fromHex(saltHex),
            PBKDF2_ITERATIONS,
            PBKDF2_BITS
        )
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return toHex(factory.generateSecret(spec).encoded)
    }

    fun verifyPin(saltHex: String, expectedHashHex: String, suppliedPin: String): Boolean {
        if (saltHex.isBlank() || expectedHashHex.isBlank() || suppliedPin.isBlank()) return false
        return constantTimeEquals(hashPinPbkdf2(saltHex, suppliedPin), expectedHashHex)
    }

    /**
     * Exact Qayd per-action unlock code format:
     * 8-char human-typable Base32 prefix of HMAC-SHA256(secret, deviceId|requestId|action|expiryEpoch).
     */
    fun computeUnlockCode(
        secretBytes: ByteArray,
        deviceId: String,
        requestId: String,
        action: String,
        expiryEpochSec: Long
    ): String {
        val msg = "$deviceId|$requestId|$action|$expiryEpochSec"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secretBytes, "HmacSHA256"))
        val digest = mac.doFinal(msg.toByteArray(StandardCharsets.UTF_8))
        return encodeBase32(digest).take(8)
    }

    fun encodeBase32(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                val idx = (buffer ushr (bitsLeft - 5)) and 0x1F
                out.append(BASE32_ALPHABET[idx])
                bitsLeft -= 5
            }
        }
        if (bitsLeft > 0) {
            val idx = (buffer shl (5 - bitsLeft)) and 0x1F
            out.append(BASE32_ALPHABET[idx])
        }
        return out.toString()
    }
}

object KeystoreCrypto {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "qayd_master_aes_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = javax.crypto.KeyGenerator.getInstance(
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
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.getEncoder().encodeToString(combined)
    }

    fun decrypt(encB64: String): String {
        if (encB64.isBlank()) return ""
        return runCatching {
            val combined = Base64.getDecoder().decode(encB64)
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen !in 12..16 || combined.size <= 1 + ivLen) return ""
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }
}
