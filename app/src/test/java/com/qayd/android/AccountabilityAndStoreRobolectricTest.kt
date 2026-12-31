package com.qayd.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.qayd.android.core.cloud.PartnerCloudManager
import com.qayd.android.core.model.AccountabilityConfig
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.model.KeywordMatchMode
import com.qayd.android.core.model.KeywordScopeMode
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.AccountabilityManager
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.CryptoPrimitives
import com.qayd.android.core.security.SecureConfigStore
import com.qayd.android.ui.ArabicFirstAppSorter
import com.qayd.android.ui.InstalledAppItem
import kotlinx.coroutines.runBlocking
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

    @Test
    fun configFromJsonPurgesRemovedBrowsersLikeYandex() {
        val json = JSONObject().apply {
            put("allowedBrowsers", JSONArray(listOf("com.android.chrome", "com.yandex.browser", "com.microsoft.emmx", "org.mozilla.firefox")))
        }
        val parsed = QaydConfig.fromJson(json)
        assertEquals(listOf("com.android.chrome", "org.mozilla.firefox"), parsed.allowedBrowsers)
    }

    @Test
    fun duplicatePendingChallengesAreRejected() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(ctx, secretEncryptor = { "test_enc_$it" })
        val mgr = AccountabilityManager(ctx, store)
        val salt = CryptoPrimitives.toHex(CryptoPrimitives.randomBytes(16))
        val hash = CryptoPrimitives.hashPinPbkdf2(salt, "123456")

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
        store.savePending(emptyList())

        val target = JSONObject().put("field", "blockTikTok").put("value", false).toString()
        val first = mgr.createChallenge("DISABLE_FLAG", "تعطيل: حظر TikTok", target)
        val second = mgr.createChallenge("DISABLE_FLAG", "تعطيل: حظر TikTok", target)
        val third = mgr.createChallenge("DISABLE_FLAG", "تعطيل: حظر TikTok", target)

        assertTrue(first.ok)
        assertFalse(second.ok)
        assertTrue(second.alreadyPending)
        assertFalse(third.ok)
        assertTrue(third.alreadyPending)
        assertEquals(1, store.pending.value.size)
        assertEquals(first.requestId, second.requestId)
    }

    @Test
    fun arabicAppsSortBeforeEnglishApps() {
        val apps = listOf(
            InstalledAppItem("com.zhiliaoapp.musically", "TikTok"),
            InstalledAppItem("com.android.chrome", "Chrome"),
            InstalledAppItem("com.whatsapp", "واتساب"),
            InstalledAppItem("com.android.settings", "الإعدادات"),
            InstalledAppItem("com.alpha", "Alpha"),
            InstalledAppItem("com.app.bravo", "تطبيق ب")
        )
        val sorted = apps.sortedWith(ArabicFirstAppSorter.comparator).map { it.label }
        // First 3 MUST be Arabic, last 3 MUST be English (alphabetical)
        assertTrue(sorted.take(3).all { it.first() in '\u0600'..'\u06FF' })
        assertEquals(listOf("Alpha", "Chrome", "TikTok"), sorted.drop(3))
    }

    @Test
    fun accountabilityLockRemainsArmedEvenWhenStrictTamperLockIsFalse() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(ctx, secretEncryptor = { "test_enc_$it" })
        val mgr = AccountabilityManager(ctx, store)

        // MOBILE_APP active link must still lock options even if strictTamperLock was false
        store.updateConfig {
            it.copy(
                protectionEnabled = false,
                strictTamperLock = false,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.MOBILE_APP,
                    isArmed = false,
                    partnerLinkStatus = "active",
                    partnerLinkId = "link-1",
                    partnerSignPubKeyHex = "b".repeat(128)
                )
            )
        }
        assertTrue(mgr.isLockArmed())

        // PARTNER_PIN armed must still lock options even if strictTamperLock was false
        val salt = CryptoPrimitives.toHex(CryptoPrimitives.randomBytes(16))
        val hash = CryptoPrimitives.hashPinPbkdf2(salt, "123456")
        store.updateConfig {
            it.copy(
                strictTamperLock = false,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.PARTNER_PIN,
                    isArmed = true,
                    partnerPinSaltHex = salt,
                    partnerPinHashHex = hash
                )
            )
        }
        assertTrue(mgr.isLockArmed())

        // TIME_DELAY armed must still lock options even if strictTamperLock was false
        store.updateConfig {
            it.copy(
                strictTamperLock = false,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.TIME_DELAY,
                    isArmed = true,
                    timeDelayMinutes = 60
                )
            )
        }
        assertTrue(mgr.isLockArmed())
    }

    @Test
    fun applyLinkUpdateFromSyncRestoresProtectionAndArmsMobileAppMode() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(ctx, secretEncryptor = { "test_enc_$it" })
        val cloud = PartnerCloudManager(store)

        // Simulate device previously unlocked via requestUninstall() and drifted to TIME_DELAY
        store.updateConfig {
            it.copy(
                protectionEnabled = false,
                strictTamperLock = false,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.TIME_DELAY,
                    isArmed = false,
                    partnerLinkStatus = "active"
                )
            )
        }

        val serverLink = JSONObject()
            .put("id", "link-active-1")
            .put("status", "active")
            .put("partnerEmail", "partner@example.com")
            .put("partnerName", "شريك")
            .put("partnerSignPubKeyXYHex", "c".repeat(128))
            .put("partnerKeyId", "key-1")

        val transition = cloud.applyLinkUpdateFromSync(serverLink)
        val after = store.get()
        assertEquals("activated", transition)
        assertTrue(after.protectionEnabled)
        assertTrue(after.strictTamperLock)
        assertTrue(after.accountability.isArmed)
        assertEquals(AccountabilityMode.MOBILE_APP, after.accountability.mode)
        assertEquals("active", after.accountability.partnerLinkStatus)
        assertEquals("partner@example.com", after.accountability.partnerAccountEmail)
    }

    @Test
    fun accountChangeIsLockedWhilePartnerLinkIsActiveAndUnlockedForPartnerOnly() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(ctx, secretEncryptor = { "test_enc_$it" })
        val mgr = AccountabilityManager(ctx, store)

        // Partner-only monitoring phone (no active link on itself) can always log out/switch
        store.updateConfig {
            it.copy(
                appRole = AppRole.PARTNER_ONLY,
                accountability = AccountabilityConfig(
                    mode = AccountabilityMode.MOBILE_APP,
                    ownerAccountEmail = "partner@example.com",
                    partnerLinkStatus = "none"
                )
            )
        }
        assertFalse(mgr.isAccountChangeLocked())

        // Pending invite is not yet linked -> still allowed to switch/cancel
        store.updateConfig {
            it.copy(
                appRole = AppRole.PROTECTED_ONLY,
                accountability = it.accountability.copy(partnerLinkStatus = "pending")
            )
        }
        assertFalse(mgr.isAccountChangeLocked())

        // Active partner link MUST block logout/re-login even if strictTamperLock is false
        store.updateConfig {
            it.copy(
                strictTamperLock = false,
                accountability = it.accountability.copy(
                    mode = AccountabilityMode.MOBILE_APP,
                    isArmed = false,
                    partnerLinkStatus = "active",
                    partnerLinkId = "link-active-2",
                    partnerSignPubKeyHex = "d".repeat(128)
                )
            )
        }
        assertTrue(mgr.isAccountChangeLocked())

        // After partner unlinks -> unlocked again
        store.updateConfig {
            it.copy(
                accountability = it.accountability.copy(
                    partnerLinkStatus = "none",
                    partnerLinkId = "",
                    partnerSignPubKeyHex = ""
                )
            )
        }
        assertFalse(mgr.isAccountChangeLocked())
    }

    @Test
    fun partnerOverviewReplacesDisplayedNameWithAliasAndFallsBackWhenBlank() {
        val json = JSONObject().apply {
            put("linkedDevices", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "link-1")
                    put("owner_email_lower", "user@example.com")
                    put("partner_device_alias", "جوال أحمد")
                    put("devices", JSONObject().apply {
                        put("device_name", "Samsung SM-S928B")
                        put("device_code", "DEV1")
                        put("platform", "android")
                    })
                })
                put(JSONObject().apply {
                    put("id", "link-2")
                    put("owner_email_lower", "user@example.com")
                    put("partner_device_alias", "")
                    put("devices", JSONObject().apply {
                        put("device_name", "ASEELO")
                        put("device_code", "DEV2")
                        put("platform", "windows")
                    })
                })
            })
            put("pendingRequests", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "req-1")
                    put("request_code", "ABCD-1234")
                    put("link_id", "link-1")
                    put("action_type", "DISABLE_FLAG")
                    put("action_label", "تعطيل خيار")
                    put("devices", JSONObject().put("device_name", "Samsung SM-S928B").put("platform", "android"))
                    put("partner_links", JSONObject().put("partner_device_alias", "جوال أحمد"))
                })
            })
            put("alerts", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "alert-1")
                    put("link_id", "link-1")
                    put("title", "تنبيه عبث")
                    put("body", "محاولة حذف")
                    put("devices", JSONObject().put("device_name", "Samsung SM-S928B").put("platform", "android"))
                    put("partner_links", JSONObject().put("partner_device_alias", "جوال أحمد"))
                })
            })
        }

        val ov = PartnerCloudManager.parsePartnerOverviewJson(json)
        assertEquals("جوال أحمد", ov.linkedDevices[0].deviceName)
        assertEquals("Samsung SM-S928B", ov.linkedDevices[0].rawDeviceName)
        assertEquals("جوال أحمد", ov.linkedDevices[0].alias)
        assertEquals("ASEELO", ov.linkedDevices[1].deviceName)
        assertEquals("", ov.linkedDevices[1].alias)
        assertEquals("جوال أحمد", ov.pendingRequests[0].deviceName)
        assertEquals("جوال أحمد", ov.alerts[0].deviceName)
        assertEquals("link-1", ov.alerts[0].linkId)
    }

    @Test
    fun blockInAppBrowsersDefaultsOffAndPersistsSeparatelyFromUnsupportedBrowsers() {
        val defaultCfg = QaydConfig()
        assertTrue(defaultCfg.blockUnsupportedBrowsers)
        assertFalse(defaultCfg.blockInAppBrowsers)

        // Legacy config with blockUnsupportedBrowsers=true MUST keep blockInAppBrowsers=false
        val legacyJson = JSONObject().put("blockUnsupportedBrowsers", true)
        val parsedLegacy = QaydConfig.fromJson(legacyJson)
        assertTrue(parsedLegacy.blockUnsupportedBrowsers)
        assertFalse(parsedLegacy.blockInAppBrowsers)

        // Explicit round-trip with both toggles independent
        val custom = QaydConfig(blockUnsupportedBrowsers = false, blockInAppBrowsers = true)
        val roundTripped = QaydConfig.fromJson(custom.toJson())
        assertFalse(roundTripped.blockUnsupportedBrowsers)
        assertTrue(roundTripped.blockInAppBrowsers)
    }
}
