package com.qayd.android

import com.qayd.android.core.security.AndroidUpdateManager
import com.qayd.android.core.security.PartnerCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class UpdateManagerTest {

    @Test
    fun parseAndCompareSemVer() {
        assertEquals(Triple(2, 1, 0), AndroidUpdateManager.parseSemVer("v2.1.0"))
        assertEquals(Triple(3, 10, 2), AndroidUpdateManager.parseSemVer(" 3.10.2 "))
        assertTrue(AndroidUpdateManager.compareVersions("v2.2.0", "2.1.9") > 0)
        assertTrue(AndroidUpdateManager.compareVersions("2.1.0", "v2.1.0") == 0)
        assertTrue(AndroidUpdateManager.compareVersions("1.9.9", "2.0.0") < 0)
    }

    @Test
    fun downloadUrlRestrictedToOfficialQaydAppRepo() {
        assertTrue(
            AndroidUpdateManager.isAllowedDownloadUrl(
                "https://github.com/qayd-guard/Qayd.app/releases/download/v2.2.0/Qayd-Android.apk"
            )
        )
        assertFalse(
            AndroidUpdateManager.isAllowedDownloadUrl(
                "https://github.com/altarbiwi/qayd/releases/download/v2.2.0/Qayd-Android.apk"
            )
        )
        assertFalse(
            AndroidUpdateManager.isAllowedDownloadUrl(
                "https://github.com/qayd-guard/Qayd.win/releases/download/v2.2.0/Qayd-Android.apk"
            )
        )
        assertFalse(
            AndroidUpdateManager.isAllowedDownloadUrl(
                "http://github.com/qayd-guard/Qayd.app/releases/download/v2.2.0/Qayd-Android.apk"
            )
        )
        assertFalse(
            AndroidUpdateManager.isAllowedDownloadUrl(
                "https://github.com/qayd-guard/Qayd.app/releases/download/"
            )
        )
    }

    @Test
    fun embeddedPublicKeyMatchesExpectedFormatAndCryptoVerifiesP1363() {
        assertEquals(128, AndroidUpdateManager.UPDATE_PUBLIC_KEY_XY_HEX.length)
        assertTrue(AndroidUpdateManager.UPDATE_PUBLIC_KEY_XY_HEX.matches(Regex("^[0-9a-f]{128}$")))

        // Round-trip ECDSA P-256 IEEE P1363 signature verification test
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pub = kp.public as ECPublicKey
        fun to32(bi: BigInteger): ByteArray {
            val raw = bi.toByteArray()
            return when {
                raw.size == 32 -> raw
                raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
                else -> ByteArray(32 - raw.size) + raw
            }
        }
        val xyHex = (to32(pub.w.affineX) + to32(pub.w.affineY))
            .joinToString("") { "%02x".format(it) }

        val manifest = """{"version":"2.2.0","versionCode":4,"apkName":"Qayd-Android.apk"}"""
        val signer = Signature.getInstance("SHA256withECDSAinP1363Format")
        signer.initSign(kp.private)
        signer.update(manifest.toByteArray(Charsets.UTF_8))
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign())

        assertTrue(PartnerCrypto.verifyP1363WithXYHex(manifest, sigB64, xyHex))
        assertFalse(PartnerCrypto.verifyP1363WithXYHex(manifest + " ", sigB64, xyHex))
        assertFalse(
            PartnerCrypto.verifyP1363WithXYHex(
                manifest,
                sigB64,
                AndroidUpdateManager.UPDATE_PUBLIC_KEY_XY_HEX
            )
        )
    }
}
