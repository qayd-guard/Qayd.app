package com.qayd.android.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * Pure JVM-testable ECDSA P-256 helpers (canonical payload, SHA-256, DER -> IEEE P1363, X||Y hex)
 * + Android Keystore hardware-backed signing key for the Accountability Partner.
 */
object PartnerCrypto {
    fun sha256HexLower(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return CryptoPrimitives.toHex(digest)
    }

    /**
     * Canonical ASCII decision payload — MUST match Supabase Deno & Windows C++ byte-for-byte!
     * Approved decisions NEVER expire before first consumption (no apply_expires_at field).
     */
    fun buildCanonicalDecisionPayload(
        requestCode: String,
        deviceCode: String,
        actionType: String,
        targetSha256: String,
        decision: String,
        decidedAtEpochSec: Long
    ): String = "v1|${requestCode.trim().uppercase()}|${deviceCode.trim().uppercase()}|$actionType|${targetSha256.lowercase()}|$decision|$decidedAtEpochSec"

    /**
     * Exports raw 64-byte big-endian X||Y coordinates (128 lowercase hex chars)
     * matching Windows BCRYPT_ECCPUBLIC_BLOB and Web Crypto raw P-256 format.
     */
    fun publicKeyToXYHex(publicKey: PublicKey): String {
        val ec = publicKey as? ECPublicKey
            ?: throw IllegalArgumentException("Expected ECPublicKey (P-256)")
        val x = toFixed32(ec.w.affineX)
        val y = toFixed32(ec.w.affineY)
        return CryptoPrimitives.toHex(x + y)
    }

    private fun toFixed32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        if (raw.size <= 32) {
            System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
        } else {
            // Strip leading 0x00 sign byte(s)
            System.arraycopy(raw, raw.size - 32, out, 0, 32)
        }
        return out
    }

    /**
     * Converts ASN.1 DER ECDSA signature produced by Java SHA256withECDSA
     * into raw 64-byte IEEE P1363 (r || s) required by Windows BCryptVerifySignature & Web Crypto!
     */
    fun derToP1363(der: ByteArray): ByteArray {
        var idx = 0
        require(der.size >= 8 && der[idx++].toInt() == 0x30) { "Invalid DER sequence" }
        var seqLen = der[idx++].toInt() and 0xFF
        if ((seqLen and 0x80) != 0) {
            val lenBytes = seqLen and 0x7F
            seqLen = 0
            repeat(lenBytes) { seqLen = (seqLen shl 8) or (der[idx++].toInt() and 0xFF) }
        }
        require(idx + seqLen <= der.size) { "Truncated DER sequence" }

        fun readInt32(): ByteArray {
            require(der[idx++].toInt() == 0x02) { "Expected DER INTEGER" }
            val len = der[idx++].toInt() and 0xFF
            require(idx + len <= der.size && len > 0) { "Invalid DER INTEGER length" }
            val raw = der.copyOfRange(idx, idx + len)
            idx += len
            val out = ByteArray(32)
            // Trim leading sign zero bytes if present
            var start = 0
            while (start < raw.size - 1 && raw[start].toInt() == 0) start++
            val sigLen = raw.size - start
            require(sigLen <= 32) { "ECDSA integer exceeds 32 bytes" }
            System.arraycopy(raw, start, out, 32 - sigLen, sigLen)
            return out
        }

        val r = readInt32()
        val s = readInt32()
        return r + s
    }

    /**
     * Pure JVM verifier for unit tests & Android-to-Android local signature verification.
     */
    fun verifyP1363WithXYHex(
        canonicalPayload: String,
        sigP1363B64: String,
        pubXYHex: String
    ): Boolean = runCatching {
        val xy = CryptoPrimitives.fromHex(pubXYHex)
        if (xy.size != 64) return false
        val sig64 = Base64.getDecoder().decode(sigP1363B64.replace("\\s".toRegex(), ""))
        if (sig64.size != 64) return false

        val x = BigInteger(1, xy.copyOfRange(0, 32))
        val y = BigInteger(1, xy.copyOfRange(32, 64))
        val params = java.security.AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec("secp256r1"))
        }.getParameterSpec(java.security.spec.ECParameterSpec::class.java)

        val pub = java.security.KeyFactory.getInstance("EC")
            .generatePublic(java.security.spec.ECPublicKeySpec(java.security.spec.ECPoint(x, y), params))

        val der = p1363ToDer(sig64)
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(pub)
        verifier.update(canonicalPayload.toByteArray(StandardCharsets.UTF_8))
        verifier.verify(der)
    }.getOrDefault(false)

    private fun p1363ToDer(sig64: ByteArray): ByteArray {
        fun encodeInt(slice: ByteArray): ByteArray {
            var start = 0
            while (start < slice.size - 1 && slice[start].toInt() == 0) start++
            val needZero = (slice[start].toInt() and 0x80) != 0
            val bodyLen = (slice.size - start) + if (needZero) 1 else 0
            val out = ByteArray(2 + bodyLen)
            out[0] = 0x02
            out[1] = bodyLen.toByte()
            var p = 2
            if (needZero) out[p++] = 0x00
            System.arraycopy(slice, start, out, p, slice.size - start)
            return out
        }
        val r = encodeInt(sig64.copyOfRange(0, 32))
        val s = encodeInt(sig64.copyOfRange(32, 64))
        return byteArrayOf(0x30, (r.size + s.size).toByte()) + r + s
    }
}

object PartnerSigningKey {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "qayd_partner_ecdsa_p256_v1"

    @Synchronized
    private fun ensureKeyPair(): java.security.KeyPair {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existingEntry = ks.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
        if (existingEntry != null) {
            return java.security.KeyPair(existingEntry.certificate.publicKey, existingEntry.privateKey)
        }
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .build()
        kpg.initialize(spec)
        return kpg.generateKeyPair()
    }

    fun getPublicKeyXYHex(): String = PartnerCrypto.publicKeyToXYHex(ensureKeyPair().public)

    fun signCanonicalDecisionP1363B64(canonicalPayload: String): String {
        val kp = ensureKeyPair()
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(kp.private)
        sig.update(canonicalPayload.toByteArray(StandardCharsets.UTF_8))
        val p1363 = PartnerCrypto.derToP1363(sig.sign())
        return Base64.getEncoder().encodeToString(p1363)
    }
}
