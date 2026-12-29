package com.qayd.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.qayd.android.core.model.AccountabilityConfig
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.model.KeywordMatchMode
import com.qayd.android.core.model.KeywordScopeMode
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.AccountabilityManager
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.SecureConfigStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AccountabilityAndStoreRobolectricTest {
    @Test
    fun timeDelayDoesNotAutoArmWithoutExplicitConfirmation() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(ctx, secretEncryptor = { "test_enc_$it" })
        val mgr = AccountabilityManager(ctx, store)

        // Switching/viewing TIME_DELAY mode WITHOUT isArmed = true MUST NOT lock user!
        store.updateConfig {
            it.copy(
                strictTamperLock = true,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.TIME_DELAY,
                    isArmed = false,
                    timeDelayMinutes = 1440
                )
            )
        }
        assertFalse(mgr.isLockArmed())

        // Explicit arming MUST lock user!
        store.updateConfig {
            it.copy(accountability = it.accountability.copy(isArmed = true))
        }
        assertTrue(mgr.isLockArmed())
    }

    @Test
    fun legacyV1ConfigMigratesGlobalKeywordsAndDoesNotAutoArmTimeDelay() {
        val legacyJson = JSONObject().apply {
            put("globalKeywords", JSONArray(listOf("كوكو", "badword")))
            put("accountability", JSONObject().apply {
                put("mode", "time_delay")
                // legacy had no "isArmed" field!
                put("timeDelayMinutes", 1440)
            })
        }
        val migrated = QaydConfig.fromJson(legacyJson)
        assertEquals(2, migrated.keywordRules.size)
        assertEquals("كوكو", migrated.keywordRules[0].keyword)
        assertEquals(KeywordMatchMode.CONTAINS, migrated.keywordRules[0].matchMode)
        assertEquals(KeywordScopeMode.EVERYWHERE, migrated.keywordRules[0].scopeMode)
        assertFalse(migrated.accountability.isArmed)
    }

    @Test
    fun mobileAppModeDoesNotArmUntilPartnerAcceptsLink() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(ctx, secretEncryptor = { "test_enc_$it" })
        val mgr = AccountabilityManager(ctx, store)

        // Pending invite MUST NOT lock the user!
        store.updateConfig {
            it.copy(
                strictTamperLock = true,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.MOBILE_APP,
                    partnerLinkStatus = "pending",
                    partnerLinkId = "link-1",
                    partnerSignPubKeyHex = ""
                )
            )
        }
        assertFalse(mgr.isLockArmed())

        // Active link + valid 128-hex P-256 key MUST arm the lock!
        store.updateConfig {
            it.copy(
                accountability = it.accountability.copy(
                    partnerLinkStatus = "active",
                    partnerSignPubKeyHex = "a".repeat(128)
                )
            )
        }
        assertTrue(mgr.isLockArmed())
    }

    @Test
    fun appRoleRoundTripsAndPartnerOnlyDefaultsSafely() {
        val cfg = QaydConfig(appRole = AppRole.PARTNER_ONLY, onboardingCompleted = true)
        val parsed = QaydConfig.fromJson(cfg.toJson())
        assertEquals(AppRole.PARTNER_ONLY, parsed.appRole)

        // Legacy email mode migrates cleanly to MOBILE_APP without arming
        val legacyEmail = JSONObject().apply {
            put("onboardingCompleted", true)
            put("accountability", JSONObject().put("mode", "email"))
        }
        val migrated = QaydConfig.fromJson(legacyEmail)
        assertEquals(AppRole.PROTECTED_ONLY, migrated.appRole)
        assertEquals(AccountabilityMode.MOBILE_APP, migrated.accountability.mode)
        assertFalse(migrated.accountability.isArmed)
    }

    @Test
    fun clockGuardBlocksWallClockJumpWithinSameBoot() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val boot = ClockGuard.currentBootCount(ctx)
        val futureElapsed = ClockGuard.elapsedMs() + 3600_000L
        val pastWallEpoch = ClockGuard.nowEpochSec() - 10_000L // simulate user moving wall clock forward past readyAtEpochSec
        assertFalse(ClockGuard.isReady(ctx, boot, futureElapsed, pastWallEpoch))
    }
}
