package com.qayd.android

import com.qayd.android.core.model.KeywordMatcher
import com.qayd.android.core.security.AndroidUpdateManager
import com.qayd.android.core.security.PartnerCrypto
import com.qayd.android.core.security.SelfUpdateGuard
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

    @Test
    fun selfUpdateGuardAllowsOnlyVerifiedUpdateDialogsAndNeverUninstall() {
        val now = 10_000L
        val until = now + 120_000L

        val arUpdateDialog = KeywordMatcher.normalizeText("قَيد هل المطلوب تحديث هذا التطبيق؟ إلغاء تحديث")
        val enUpdateDialog = KeywordMatcher.normalizeText("Qayd Do you want to update this app? Cancel Update")
        val stagingDialog = KeywordMatcher.normalizeText("قَيد جارٍ تحضير التطبيق")
        val arUninstallDialog = KeywordMatcher.normalizeText("قَيد هل تريد إلغاء تثبيت هذا التطبيق؟ إلغاء موافق")
        val enUninstallDialog = KeywordMatcher.normalizeText("Qayd Do you want to uninstall this app? Cancel OK")
        val unknownSourcesAr = KeywordMatcher.normalizeText("قَيد تثبيت التطبيقات غير المعروفة السماح من هذا المصدر")
        val appInfoPage = KeywordMatcher.normalizeText("قَيد معلومات التطبيق إلغاء التثبيت إيقاف إجباري")

        // Expired / inactive window MUST block everything
        assertFalse(SelfUpdateGuard.isSelfUpdateDialogAllowed(arUpdateDialog, now, 0L))
        assertFalse(SelfUpdateGuard.isSelfUpdateDialogAllowed(arUpdateDialog, until + 1L, until))

        // Active window ALLOWS genuine update / staging dialogs (bare "إلغاء" = Cancel MUST be allowed!)
        assertTrue(SelfUpdateGuard.isSelfUpdateDialogAllowed(arUpdateDialog, now, until))
        assertTrue(SelfUpdateGuard.isSelfUpdateDialogAllowed(enUpdateDialog, now, until))
        assertTrue(SelfUpdateGuard.isSelfUpdateDialogAllowed(stagingDialog, now, until))

        // Active window MUST STILL BLOCK any uninstall/tamper dialog!
        assertFalse(SelfUpdateGuard.isSelfUpdateDialogAllowed(arUninstallDialog, now, until))
        assertFalse(SelfUpdateGuard.isSelfUpdateDialogAllowed(enUninstallDialog, now, until))
        assertFalse(SelfUpdateGuard.isSelfUpdateDialogAllowed(appInfoPage, now, until))

        // Unknown-sources Settings page allowed ONLY during unknown-sources window
        assertFalse(SelfUpdateGuard.isUnknownSourcesSettingsAllowed(unknownSourcesAr, now, 0L))
        assertTrue(SelfUpdateGuard.isUnknownSourcesSettingsAllowed(unknownSourcesAr, now, until))
        assertFalse(SelfUpdateGuard.isUnknownSourcesSettingsAllowed(appInfoPage, now, until))

        // Fast window-active helpers (used to skip BFS during PackageInstaller uninstalls)
        assertFalse(SelfUpdateGuard.isSelfUpdateWindowActive(now, 0L))
        assertFalse(SelfUpdateGuard.isSelfUpdateWindowActive(until, until))
        assertTrue(SelfUpdateGuard.isSelfUpdateWindowActive(now, until))
        assertFalse(SelfUpdateGuard.isUnknownSourcesWindowActive(now, 0L))
        assertTrue(SelfUpdateGuard.isUnknownSourcesWindowActive(now, until))
    }
}
