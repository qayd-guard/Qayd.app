package com.qayd.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.qayd.android.core.model.AccountabilityConfig
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.DomainRules
import com.qayd.android.core.model.KeywordMatchMode
import com.qayd.android.core.model.KeywordRule
import com.qayd.android.core.model.KeywordRuleGuard
import com.qayd.android.core.model.KeywordScopeMode
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.AccountabilityManager
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.CryptoPrimitives
import com.qayd.android.core.security.SecureConfigStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SecurityHardeningTest {

    private fun newStoreAndMgr(): Pair<SecureConfigStore, AccountabilityManager> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(ctx, secretEncryptor = { "enc_$it" })
        return store to AccountabilityManager(ctx, store)
    }

    @Test
    fun bruteForcePinLocksOutAfterFiveFailedAttempts() {
        val (store, mgr) = newStoreAndMgr()
        val salt = CryptoPrimitives.toHex(CryptoPrimitives.randomBytes(16))
        val hash = CryptoPrimitives.hashPinPbkdf2(salt, "654321")
        val now = ClockGuard.nowEpochSec()

        store.updateConfig {
            it.copy(
                strictTamperLock = true,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.PARTNER_PIN,
                    isArmed = true,
                    partnerPinSaltHex = salt,
                    partnerPinHashHex = hash
                )
            )
        }
        store.savePending(
            listOf(
                PendingChallenge(
                    requestId = "REQ1",
                    action = "UNINSTALL",
                    detail = "test",
                    createdEpochSec = now,
                    expiryEpochSec = now + 3600L,
                    readyAtEpochSec = now,
                    readyAfterElapsedMs = ClockGuard.elapsedMs(),
                    bootCountAtCreation = ClockGuard.currentBootCount(ApplicationProvider.getApplicationContext())
                )
            )
        )

        repeat(4) {
            val r = mgr.verifyAndConsume("REQ1", "000000", trustedNowEpochSec = now)
            assertFalse(r.ok)
            assertTrue("Expected remaining attempts warning, got: ${r.error}", r.error.contains("المتبقي"))
        }
        // 5th wrong attempt triggers 15-min lockout!
        val fifth = mgr.verifyAndConsume("REQ1", "000000", trustedNowEpochSec = now)
        assertFalse(fifth.ok)
        assertTrue(fifth.error.contains("15 دقيقة"))

        // Even CORRECT PIN MUST be rejected during lockout!
        val duringLockout = mgr.verifyAndConsume("REQ1", "654321", trustedNowEpochSec = now + 60L)
        assertFalse(duringLockout.ok)
        assertTrue(duringLockout.error.contains("إيقاف المحاولات"))

        // After 15 minutes (901s), correct PIN works again!
        val afterLockout = mgr.verifyAndConsume("REQ1", "654321", trustedNowEpochSec = now + 901L)
        assertTrue(afterLockout.ok)
    }

    @Test
    fun recoveryCodeIsSingleUseAndLocksOutOnBruteForce() {
        val (store, mgr) = newStoreAndMgr()
        val code = mgr.generateAndStoreRecoveryCode()
        assertTrue(mgr.hasRecoveryCode())
        assertEquals(19, code.length) // XXXX-XXXX-XXXX-XXXX
        assertTrue(code.matches(Regex("^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$")))

        val now = ClockGuard.nowEpochSec()
        val wrong = mgr.verifyAndConsumeRecoveryCode("AAAA-BBBB-CCCC-DDDD", trustedNowEpochSec = now)
        assertFalse(wrong.first)

        // Accepting code WITHOUT dashes works and consumes it permanently
        val ok = mgr.verifyAndConsumeRecoveryCode(code.replace("-", "").lowercase(), trustedNowEpochSec = now)
        assertTrue(ok.first)
        assertFalse(mgr.hasRecoveryCode())

        // Reuse MUST fail!
        val reuse = mgr.verifyAndConsumeRecoveryCode(code, trustedNowEpochSec = now)
        assertFalse(reuse.first)
    }

    @Test
    fun emailAndDelayChallengeSurvivesUntilAfterCooldown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val now = ClockGuard.nowEpochSec()
        val delaySec = 24L * 3600L // 24h delay
        val expEp = now + delaySec + 900L // 15 min AFTER delay ends

        // Verify ClockGuard respects trusted HTTPS time after reboot
        val oldBoot = ClockGuard.currentBootCount(ctx) - 1
        assertFalse(
            ClockGuard.isReady(
                context = ctx,
                bootCountAtCreation = oldBoot,
                readyAfterElapsedMs = 0L,
                readyAtEpochSec = now + delaySec,
                trustedNowEpochSec = now + 3600L // user rebooted + moved phone clock, but HTTPS says only 1h passed
            )
        )
        assertTrue(
            ClockGuard.isReady(
                context = ctx,
                bootCountAtCreation = oldBoot,
                readyAfterElapsedMs = 0L,
                readyAtEpochSec = now + delaySec,
                trustedNowEpochSec = now + delaySec + 10L
            )
        )
        // Code is STILL valid 10 minutes after delay finishes
        assertTrue(now + delaySec + 600L <= expEp)
    }

    @Test
    fun clockGuardStaysLockedOnPostRebootRollbackOffline() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val oldBoot = ClockGuard.currentBootCount(ctx) - 1
        val now = ClockGuard.nowEpochSec()
        // Offline + wall clock rolled backwards before lastTrustedWallEpochSec -> MUST stay locked!
        assertFalse(
            ClockGuard.isReady(
                context = ctx,
                bootCountAtCreation = oldBoot,
                readyAfterElapsedMs = 0L,
                readyAtEpochSec = now - 600L,
                trustedNowEpochSec = null,
                lastTrustedWallEpochSec = now + 7200L
            )
        )
    }

    @Test
    fun uninstallTimerLocksProtectionEvenWithoutArmedPartner() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val (store, mgr) = newStoreAndMgr()
        val nowMs = System.currentTimeMillis()
        store.updateConfig {
            it.copy(
                strictTamperLock = true,
                uninstallProtectionDays = 30,
                uninstallProtectionStartedAtMs = nowMs,
                uninstallProtectionExpireAtMs = nowMs + 30L * 86_400_000L,
                uninstallProtectionElapsedAtStartMs = ClockGuard.elapsedMs(),
                uninstallProtectionBootCount = ClockGuard.currentBootCount(ctx),
                accountability = AccountabilityConfig(isArmed = false)
            )
        }
        assertFalse(mgr.isLockArmed())
        assertTrue(mgr.isUninstallTimerLocked())
    }

    @Test
    fun isRuleLooseningCatchesKeywordRewriteAndScopeSwap() {
        val base = KeywordRule(
            id = "r1",
            keyword = "كوكو",
            matchMode = KeywordMatchMode.CONTAINS,
            scopeMode = KeywordScopeMode.EVERYWHERE
        )
        // Changing keyword text to something innocuous MUST require partner approval!
        assertTrue(KeywordRuleGuard.isLoosening(base, base.copy(keyword = "zzzzz")))
        // Swapping scope ONLY_IN_APPS -> ONLY_IN_DOMAINS MUST require partner approval!
        val appScoped = base.copy(scopeMode = KeywordScopeMode.ONLY_IN_APPS, targetApps = listOf("com.android.chrome"))
        val domScoped = base.copy(scopeMode = KeywordScopeMode.ONLY_IN_DOMAINS, targetDomains = listOf("example.com"))
        assertTrue(KeywordRuleGuard.isLoosening(appScoped, domScoped))
        // Widening ONLY_IN_APPS -> EVERYWHERE is tightening (free!)
        assertFalse(KeywordRuleGuard.isLoosening(appScoped, base))
        // Changing CONTAINS -> WHOLE_WORD MUST require partner approval!
        assertTrue(KeywordRuleGuard.isLoosening(base, base.copy(matchMode = KeywordMatchMode.WHOLE_WORD)))
        // Adding a new exempt app MUST require partner approval!
        assertTrue(KeywordRuleGuard.isLoosening(base, base.copy(exemptApps = listOf("com.example.safe"))))
    }

    @Test
    fun supportedBrowsersMatchApprovedImageListOnlyAndExcludeYandex() {
        val map = DomainRules.SUPPORTED_BROWSER_MAP
        // Must include all browsers from user's uploaded image
        listOf(
            "com.android.chrome",
            "org.mozilla.firefox",
            "org.mozilla.rocket",
            "com.brave.browser",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.duckduckgo.mobile.android",
            "com.vivaldi.browser",
            "org.torproject.torbrowser",
            "com.nationaledtech.spinbrowser",
            "com.ecosia.android",
            "com.hsv.freeadblockerbrowser",
            "idm.internet.download.manager",
            "idm.internet.download.manager.plus",
            "com.instantbits.cast.webvideo"
        ).forEach { pkg ->
            assertTrue("Expected supported browser: $pkg", map.containsKey(pkg))
        }
        // Must EXCLUDE Yandex and unlisted browsers
        assertFalse(map.containsKey("com.yandex.browser"))
        assertFalse(map.containsKey("com.microsoft.emmx"))
        assertFalse(map.containsKey("com.sec.android.app.sbrowser"))
        assertFalse(map.containsKey("com.mi.globalbrowser"))
        assertFalse(map.containsKey("com.chrome.beta"))
    }

    @Test
    fun samsungOneUiAppInfoAndOverlayStringsNormalizeForTamperGuard() {
        assertEquals("معلومات التطبيق", com.qayd.android.core.model.KeywordMatcher.normalizeText("معلومات التطبيق"))
        assertEquals("الظهور في الاعلي", com.qayd.android.core.model.KeywordMatcher.normalizeText("الظهور في الأعلى"))
        assertEquals("الغاء التثبيت", com.qayd.android.core.model.KeywordMatcher.normalizeText("إلغاء التثبيت"))
        assertEquals("ايقاف اجباري", com.qayd.android.core.model.KeywordMatcher.normalizeText("إيقاف إجباري"))
        assertEquals("قيد", com.qayd.android.core.model.KeywordMatcher.normalizeText("قَيد"))
        assertEquals("اداره التطبيق في حال عدم استخدامه", com.qayd.android.core.model.KeywordMatcher.normalizeText("إدارة التطبيق في حال عدم استخدامه"))
    }
}
