package com.qayd.android.core.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ExceptionMode {
    EXEMPT_SPECIFIC_KEYWORDS,
    EXEMPT_ALL_KEYWORDS
}

enum class KeywordMatchMode {
    /** Default: matches anywhere inside a word (e.g. "كوكو" matches "لاكوكو") */
    CONTAINS,
    /** Matches only as a standalone word with Unicode letter/digit boundaries */
    WHOLE_WORD
}

enum class KeywordScopeMode {
    /** Active in ALL apps (including browsers, Settings, social apps, etc.) */
    EVERYWHERE,
    /** Active ONLY inside targetApps */
    ONLY_IN_APPS,
    /** Active ONLY inside targetDomains (when a browser URL is detected) */
    ONLY_IN_DOMAINS
}

data class KeywordRule(
    val id: String = UUID.randomUUID().toString(),
    val keyword: String,
    val matchMode: KeywordMatchMode = KeywordMatchMode.CONTAINS,
    val scopeMode: KeywordScopeMode = KeywordScopeMode.EVERYWHERE,
    val targetApps: List<String> = emptyList(),
    val targetDomains: List<String> = emptyList(),
    val exemptApps: List<String> = emptyList(),
    val exemptDomains: List<String> = emptyList(),
    val enabled: Boolean = true
)

data class DomainKeywordException(
    val domain: String,
    val mode: ExceptionMode = ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS,
    val keywords: List<String> = emptyList()
)

data class AppKeywordException(
    val packageName: String,
    val label: String = "",
    val mode: ExceptionMode = ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS,
    val keywords: List<String> = emptyList()
)

data class FocusSchedule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    /** Bit 0 = Sun ... Bit 6 = Sat */
    val daysMask: Int = 0x7F,
    val startMinutes: Int = 22 * 60 + 30,
    val endMinutes: Int = 6 * 60,
    val whitelistedPackages: List<String> = emptyList()
)

enum class AppRole {
    UNSET,
    PROTECTED_ONLY,
    PARTNER_ONLY,
    BOTH
}

enum class AccountabilityMode(val wireName: String) {
    MOBILE_APP("mobile_app"),
    PARTNER_PIN("partner_pin"),
    TIME_DELAY("time_delay");

    companion object {
        fun fromWire(value: String?): AccountabilityMode = when (value) {
            "partner_pin" -> PARTNER_PIN
            "time_delay" -> TIME_DELAY
            else -> MOBILE_APP
        }
    }
}

data class AccountabilityConfig(
    val mode: AccountabilityMode = AccountabilityMode.MOBILE_APP,
    /** Explicit activation flag — browsing/selecting a mode tab NEVER arms the lock! */
    val isArmed: Boolean = false,
    val partnerName: String = "",
    val ownerAccountEmail: String = "",
    val partnerAccountEmail: String = "",
    val partnerLinkId: String = "",
    val partnerLinkStatus: String = "none",
    val partnerSignPubKeyHex: String = "",
    val partnerKeyId: String = "",
    val supabaseDeviceUuid: String = "",
    val deviceTokenEnc: String = "",
    val authAccessTokenEnc: String = "",
    val authRefreshTokenEnc: String = "",
    val myPartnerKeyId: String = "",
    val needsKeyRotationPrompt: Boolean = false,
    val pendingRecoveryConsumedAlert: Boolean = false,
    val timeDelayMinutes: Int = 1440,
    val deviceId: String = "",
    val partnerSecretEnc: String = "",
    val partnerPinSaltHex: String = "",
    val partnerPinHashHex: String = "",
    val failedVerifyAttempts: Int = 0,
    val verifyLockoutUntilEpochSec: Long = 0L,
    val recoveryCodeSaltHex: String = "",
    val recoveryCodeHashHex: String = "",
    val recoveryFailedAttempts: Int = 0,
    val recoveryLockoutUntilEpochSec: Long = 0L
)

data class PendingChallenge(
    val requestId: String,
    val remoteRequestUuid: String = "",
    val action: String,
    val detail: String,
    val targetJson: String = "",
    val targetSha256: String = "",
    val createdEpochSec: Long,
    val expiryEpochSec: Long,
    val readyAtEpochSec: Long,
    val readyAfterElapsedMs: Long,
    val bootCountAtCreation: Int,
    val expectedCodeEnc: String = ""
)

data class BlockLogEntry(
    val timestampEpochSec: Long,
    val packageName: String,
    val appName: String,
    val category: String,
    val detail: String
)

data class QaydConfig(
    val protectionEnabled: Boolean = true,
    val strictTamperLock: Boolean = true,
    val uninstallProtectionDays: Int = 0,
    val uninstallProtectionStartedAtMs: Long = 0L,
    val uninstallProtectionExpireAtMs: Long = 0L,
    val uninstallProtectionElapsedAtStartMs: Long = 0L,
    val uninstallProtectionBootCount: Int = 0,
    val lastTrustedWallEpochSec: Long = 0L,
    val blockAdbWhenDeviceOwner: Boolean = false,
    val blockUninstallOtherAppsWhenDeviceOwner: Boolean = false,

    // Content & Browser Filters (Accessibility-only — DNS VPN removed per user request)
    val blockAdultSites: Boolean = true,
    val enforceSafeSearch: Boolean = true,
    val blockImageVideoSearch: Boolean = false,
    val blockWhileTyping: Boolean = true,
    val blockYouTubeShorts: Boolean = false,
    val blockInstagramReels: Boolean = false,
    val blockInstagramSearch: Boolean = false,
    val blockFacebookReels: Boolean = false,
    val blockTikTok: Boolean = false,
    val blockSnapchatStories: Boolean = false,
    val blockWhatsAppChannels: Boolean = false,
    val blockTelegramSearch: Boolean = false,
    val blockUnsupportedBrowsers: Boolean = true,
    val blockInAppBrowsers: Boolean = false,
    val blockNewApps: Boolean = false,

    // Focus Mode
    val focusModeForceEnabled: Boolean = false,
    val focusDefaultMinutes: Int = 60,
    val focusActiveUntilEpochSec: Long = 0L,

    // Block Screen (freely customizable anytime)
    val showBlockScreen: Boolean = true,
    val blockScreenCountdownSeconds: Int = 3,
    val motivationalMessage: String = "غضّ البصر راحة للقلب وصفاء للذهن — أنت أقوى من هذه اللحظة.",
    val redirectUrlOnBlock: String = "",

    // Tamper alert
    val notifyPartnerOnTamper: Boolean = false,

    // UI Preferences
    val appRole: AppRole = AppRole.UNSET,
    val darkTheme: Boolean = false,
    val onboardingCompleted: Boolean = false,

    // Lists & Unified Keyword Engine
    val allowedBrowsers: List<String> = DomainRules.DEFAULT_ALLOWED_BROWSER_PACKAGES,
    val blockedDomains: List<String> = emptyList(),
    val blockedApps: List<String> = emptyList(),
    val keywordRules: List<KeywordRule> = emptyList(),
    val whitelistedKeywords: List<String> = emptyList(),
    val approvedApps: List<String> = emptyList(),
    val domainExceptions: List<DomainKeywordException> = emptyList(),
    val appExceptions: List<AppKeywordException> = emptyList(),
    val focusSchedules: List<FocusSchedule> = emptyList(),
    val accountability: AccountabilityConfig = AccountabilityConfig()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("protectionEnabled", protectionEnabled)
        put("strictTamperLock", strictTamperLock)
        put("uninstallProtectionDays", uninstallProtectionDays)
        put("uninstallProtectionStartedAtMs", uninstallProtectionStartedAtMs)
        put("uninstallProtectionExpireAtMs", uninstallProtectionExpireAtMs)
        put("uninstallProtectionElapsedAtStartMs", uninstallProtectionElapsedAtStartMs)
        put("uninstallProtectionBootCount", uninstallProtectionBootCount)
        put("lastTrustedWallEpochSec", lastTrustedWallEpochSec)
        put("blockAdbWhenDeviceOwner", blockAdbWhenDeviceOwner)
        put("blockUninstallOtherAppsWhenDeviceOwner", blockUninstallOtherAppsWhenDeviceOwner)

        put("blockAdultSites", blockAdultSites)
        put("enforceSafeSearch", enforceSafeSearch)
        put("blockImageVideoSearch", blockImageVideoSearch)
        put("blockWhileTyping", blockWhileTyping)
        put("blockYouTubeShorts", blockYouTubeShorts)
        put("blockInstagramReels", blockInstagramReels)
        put("blockInstagramSearch", blockInstagramSearch)
        put("blockFacebookReels", blockFacebookReels)
        put("blockTikTok", blockTikTok)
        put("blockSnapchatStories", blockSnapchatStories)
        put("blockWhatsAppChannels", blockWhatsAppChannels)
        put("blockTelegramSearch", blockTelegramSearch)
        put("blockUnsupportedBrowsers", blockUnsupportedBrowsers)
        put("blockInAppBrowsers", blockInAppBrowsers)
        put("blockNewApps", blockNewApps)

        put("focusModeForceEnabled", focusModeForceEnabled)
        put("focusDefaultMinutes", focusDefaultMinutes)
        put("focusActiveUntilEpochSec", focusActiveUntilEpochSec)

        put("showBlockScreen", showBlockScreen)
        put("blockScreenCountdownSeconds", blockScreenCountdownSeconds)
        put("motivationalMessage", motivationalMessage)
        put("redirectUrlOnBlock", redirectUrlOnBlock)
        put("notifyPartnerOnTamper", notifyPartnerOnTamper)
        put("appRole", appRole.name)
        put("darkTheme", darkTheme)
        put("onboardingCompleted", onboardingCompleted)

        put("allowedBrowsers", JSONArray(allowedBrowsers))
        put("blockedDomains", JSONArray(blockedDomains))
        put("blockedApps", JSONArray(blockedApps))
        put("whitelistedKeywords", JSONArray(whitelistedKeywords))
        put("approvedApps", JSONArray(approvedApps))

        put("keywordRules", JSONArray().apply {
            keywordRules.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("keyword", r.keyword)
                    put("matchMode", r.matchMode.name)
                    put("scopeMode", r.scopeMode.name)
                    put("targetApps", JSONArray(r.targetApps))
                    put("targetDomains", JSONArray(r.targetDomains))
                    put("exemptApps", JSONArray(r.exemptApps))
                    put("exemptDomains", JSONArray(r.exemptDomains))
                    put("enabled", r.enabled)
                })
            }
        })

        put("domainExceptions", JSONArray().apply {
            domainExceptions.forEach { ex ->
                put(JSONObject().apply {
                    put("domain", ex.domain)
                    put("mode", ex.mode.name)
                    put("keywords", JSONArray(ex.keywords))
                })
            }
        })
        put("appExceptions", JSONArray().apply {
            appExceptions.forEach { ex ->
                put(JSONObject().apply {
                    put("packageName", ex.packageName)
                    put("label", ex.label)
                    put("mode", ex.mode.name)
                    put("keywords", JSONArray(ex.keywords))
                })
            }
        })
        put("focusSchedules", JSONArray().apply {
            focusSchedules.forEach { fs ->
                put(JSONObject().apply {
                    put("id", fs.id)
                    put("name", fs.name)
                    put("enabled", fs.enabled)
                    put("daysMask", fs.daysMask)
                    put("startMinutes", fs.startMinutes)
                    put("endMinutes", fs.endMinutes)
                    put("whitelistedPackages", JSONArray(fs.whitelistedPackages))
                })
            }
        })
        put("accountability", JSONObject().apply {
            put("mode", accountability.mode.wireName)
            put("isArmed", accountability.isArmed)
            put("partnerName", accountability.partnerName)
            put("ownerAccountEmail", accountability.ownerAccountEmail)
            put("partnerAccountEmail", accountability.partnerAccountEmail)
            put("partnerLinkId", accountability.partnerLinkId)
            put("partnerLinkStatus", accountability.partnerLinkStatus)
            put("partnerSignPubKeyHex", accountability.partnerSignPubKeyHex)
            put("partnerKeyId", accountability.partnerKeyId)
            put("supabaseDeviceUuid", accountability.supabaseDeviceUuid)
            put("deviceTokenEnc", accountability.deviceTokenEnc)
            put("authAccessTokenEnc", accountability.authAccessTokenEnc)
            put("authRefreshTokenEnc", accountability.authRefreshTokenEnc)
            put("myPartnerKeyId", accountability.myPartnerKeyId)
            put("needsKeyRotationPrompt", accountability.needsKeyRotationPrompt)
            put("pendingRecoveryConsumedAlert", accountability.pendingRecoveryConsumedAlert)
            put("timeDelayMinutes", accountability.timeDelayMinutes)
            put("deviceId", accountability.deviceId)
            put("partnerSecretEnc", accountability.partnerSecretEnc)
            put("partnerPinSaltHex", accountability.partnerPinSaltHex)
            put("partnerPinHashHex", accountability.partnerPinHashHex)
            put("failedVerifyAttempts", accountability.failedVerifyAttempts)
            put("verifyLockoutUntilEpochSec", accountability.verifyLockoutUntilEpochSec)
            put("recoveryCodeSaltHex", accountability.recoveryCodeSaltHex)
            put("recoveryCodeHashHex", accountability.recoveryCodeHashHex)
            put("recoveryFailedAttempts", accountability.recoveryFailedAttempts)
            put("recoveryLockoutUntilEpochSec", accountability.recoveryLockoutUntilEpochSec)
        })
    }

    companion object {
        private fun JSONObject.strList(key: String, default: List<String> = emptyList()): List<String> {
            val arr = optJSONArray(key) ?: return default
            return List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
        }

        fun fromJson(obj: JSONObject): QaydConfig {
            val rulesArr = obj.optJSONArray("keywordRules")
            val parsedRules = buildList {
                if (rulesArr != null) {
                    for (i in 0 until rulesArr.length()) {
                        val o = rulesArr.optJSONObject(i) ?: continue
                        val kw = o.optString("keyword").trim()
                        if (kw.isEmpty()) continue
                        add(
                            KeywordRule(
                                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                                keyword = kw,
                                matchMode = runCatching { KeywordMatchMode.valueOf(o.optString("matchMode")) }
                                    .getOrDefault(KeywordMatchMode.CONTAINS),
                                scopeMode = runCatching { KeywordScopeMode.valueOf(o.optString("scopeMode")) }
                                    .getOrDefault(KeywordScopeMode.EVERYWHERE),
                                targetApps = o.strList("targetApps"),
                                targetDomains = o.strList("targetDomains"),
                                exemptApps = o.strList("exemptApps"),
                                exemptDomains = o.strList("exemptDomains"),
                                enabled = o.optBoolean("enabled", true)
                            )
                        )
                    }
                } else {
                    // Seamless migration from v1.0.0 flat globalKeywords -> unified KeywordRule (CONTAINS default!)
                    obj.strList("globalKeywords").forEach { kw ->
                        add(
                            KeywordRule(
                                id = "migrated_${kw.hashCode()}",
                                keyword = kw,
                                matchMode = KeywordMatchMode.CONTAINS,
                                scopeMode = KeywordScopeMode.EVERYWHERE
                            )
                        )
                    }
                }
            }

            val domExArr = obj.optJSONArray("domainExceptions")
            val domEx = buildList {
                if (domExArr != null) {
                    for (i in 0 until domExArr.length()) {
                        val o = domExArr.optJSONObject(i) ?: continue
                        val mode = runCatching { ExceptionMode.valueOf(o.optString("mode")) }
                            .getOrDefault(ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS)
                        add(DomainKeywordException(o.optString("domain"), mode, o.strList("keywords")))
                    }
                }
            }
            val appExArr = obj.optJSONArray("appExceptions")
            val appEx = buildList {
                if (appExArr != null) {
                    for (i in 0 until appExArr.length()) {
                        val o = appExArr.optJSONObject(i) ?: continue
                        val mode = runCatching { ExceptionMode.valueOf(o.optString("mode")) }
                            .getOrDefault(ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS)
                        add(
                            AppKeywordException(
                                packageName = o.optString("packageName"),
                                label = o.optString("label"),
                                mode = mode,
                                keywords = o.strList("keywords")
                            )
                        )
                    }
                }
            }
            val fsArr = obj.optJSONArray("focusSchedules")
            val focusSchedules = buildList {
                if (fsArr != null) {
                    for (i in 0 until fsArr.length()) {
                        val o = fsArr.optJSONObject(i) ?: continue
                        add(
                            FocusSchedule(
                                id = o.optString("id"),
                                name = o.optString("name"),
                                enabled = o.optBoolean("enabled", true),
                                daysMask = o.optInt("daysMask", 0x7F),
                                startMinutes = o.optInt("startMinutes", 22 * 60 + 30),
                                endMinutes = o.optInt("endMinutes", 6 * 60),
                                whitelistedPackages = o.strList("whitelistedPackages")
                            )
                        )
                    }
                }
            }
            val accObj = obj.optJSONObject("accountability") ?: JSONObject()
            val mode = AccountabilityMode.fromWire(accObj.optString("mode", "mobile_app"))
            val linkStatus = accObj.optString("partnerLinkStatus", "none")
            val linkId = accObj.optString("partnerLinkId", "")
            val pubHex = accObj.optString("partnerSignPubKeyHex", "")
            val pinHash = accObj.optString("partnerPinHashHex", "")
            // If upgrading from v1.0.0 where isArmed didn't exist, NEVER auto-arm TIME_DELAY!
            val isArmed = if (accObj.has("isArmed")) {
                accObj.optBoolean("isArmed", false)
            } else {
                (mode == AccountabilityMode.MOBILE_APP && linkStatus == "active" && linkId.isNotBlank() && pubHex.length == 128) ||
                    (mode == AccountabilityMode.PARTNER_PIN && pinHash.isNotBlank())
            }
            val acc = AccountabilityConfig(
                mode = mode,
                isArmed = isArmed,
                partnerName = accObj.optString("partnerName", ""),
                ownerAccountEmail = accObj.optString("ownerAccountEmail", ""),
                partnerAccountEmail = accObj.optString("partnerAccountEmail", ""),
                partnerLinkId = linkId,
                partnerLinkStatus = linkStatus,
                partnerSignPubKeyHex = pubHex,
                partnerKeyId = accObj.optString("partnerKeyId", ""),
                supabaseDeviceUuid = accObj.optString("supabaseDeviceUuid", ""),
                deviceTokenEnc = accObj.optString("deviceTokenEnc", ""),
                authAccessTokenEnc = accObj.optString("authAccessTokenEnc", ""),
                authRefreshTokenEnc = accObj.optString("authRefreshTokenEnc", ""),
                myPartnerKeyId = accObj.optString("myPartnerKeyId", ""),
                needsKeyRotationPrompt = accObj.optBoolean("needsKeyRotationPrompt", false),
                pendingRecoveryConsumedAlert = accObj.optBoolean("pendingRecoveryConsumedAlert", false),
                timeDelayMinutes = accObj.optInt("timeDelayMinutes", 1440),
                deviceId = accObj.optString("deviceId", ""),
                partnerSecretEnc = accObj.optString("partnerSecretEnc", ""),
                partnerPinSaltHex = accObj.optString("partnerPinSaltHex", ""),
                partnerPinHashHex = pinHash,
                failedVerifyAttempts = accObj.optInt("failedVerifyAttempts", 0),
                verifyLockoutUntilEpochSec = accObj.optLong("verifyLockoutUntilEpochSec", 0L),
                recoveryCodeSaltHex = accObj.optString("recoveryCodeSaltHex", ""),
                recoveryCodeHashHex = accObj.optString("recoveryCodeHashHex", ""),
                recoveryFailedAttempts = accObj.optInt("recoveryFailedAttempts", 0),
                recoveryLockoutUntilEpochSec = accObj.optLong("recoveryLockoutUntilEpochSec", 0L)
            )
            val onboardingDone = obj.optBoolean("onboardingCompleted", false)
            val parsedRole = if (obj.has("appRole")) {
                runCatching { AppRole.valueOf(obj.optString("appRole")) }.getOrDefault(AppRole.UNSET)
            } else if (onboardingDone) {
                AppRole.PROTECTED_ONLY
            } else {
                AppRole.UNSET
            }
            val rawAllowedBrowsers = obj.strList("allowedBrowsers", DomainRules.DEFAULT_ALLOWED_BROWSER_PACKAGES)
            // Purge removed/unlisted browsers (such as Yandex) automatically while preserving user selections
            val sanitizedAllowedBrowsers = rawAllowedBrowsers
                .filter { it in DomainRules.SUPPORTED_BROWSER_MAP }
                .distinct()
                .ifEmpty { DomainRules.DEFAULT_ALLOWED_BROWSER_PACKAGES }
            return QaydConfig(
                protectionEnabled = obj.optBoolean("protectionEnabled", true),
                strictTamperLock = obj.optBoolean("strictTamperLock", true),
                uninstallProtectionDays = obj.optInt("uninstallProtectionDays", 0),
                uninstallProtectionStartedAtMs = obj.optLong("uninstallProtectionStartedAtMs", 0L),
                uninstallProtectionExpireAtMs = obj.optLong("uninstallProtectionExpireAtMs", 0L),
                uninstallProtectionElapsedAtStartMs = obj.optLong("uninstallProtectionElapsedAtStartMs", 0L),
                uninstallProtectionBootCount = obj.optInt("uninstallProtectionBootCount", 0),
                lastTrustedWallEpochSec = obj.optLong("lastTrustedWallEpochSec", 0L),
                blockAdbWhenDeviceOwner = obj.optBoolean("blockAdbWhenDeviceOwner", false),
                blockUninstallOtherAppsWhenDeviceOwner = obj.optBoolean("blockUninstallOtherAppsWhenDeviceOwner", false),
                blockAdultSites = obj.optBoolean("blockAdultSites", true),
                enforceSafeSearch = obj.optBoolean("enforceSafeSearch", true),
                blockImageVideoSearch = obj.optBoolean("blockImageVideoSearch", false),
                blockWhileTyping = obj.optBoolean("blockWhileTyping", true),
                blockYouTubeShorts = obj.optBoolean("blockYouTubeShorts", false),
                blockInstagramReels = obj.optBoolean("blockInstagramReels", false),
                blockInstagramSearch = obj.optBoolean("blockInstagramSearch", false),
                blockFacebookReels = obj.optBoolean("blockFacebookReels", false),
                blockTikTok = obj.optBoolean("blockTikTok", false),
                blockSnapchatStories = obj.optBoolean("blockSnapchatStories", false),
                blockWhatsAppChannels = obj.optBoolean("blockWhatsAppChannels", false),
                blockTelegramSearch = obj.optBoolean("blockTelegramSearch", false),
                blockUnsupportedBrowsers = obj.optBoolean("blockUnsupportedBrowsers", true),
                blockInAppBrowsers = obj.optBoolean("blockInAppBrowsers", false),
                blockNewApps = obj.optBoolean("blockNewApps", false),
                focusModeForceEnabled = obj.optBoolean("focusModeForceEnabled", false),
                focusDefaultMinutes = obj.optInt("focusDefaultMinutes", 60),
                focusActiveUntilEpochSec = obj.optLong("focusActiveUntilEpochSec", 0L),
                showBlockScreen = obj.optBoolean("showBlockScreen", true),
                blockScreenCountdownSeconds = obj.optInt("blockScreenCountdownSeconds", 3),
                motivationalMessage = obj.optString(
                    "motivationalMessage",
                    "غضّ البصر راحة للقلب وصفاء للذهن — أنت أقوى من هذه اللحظة."
                ),
                redirectUrlOnBlock = obj.optString("redirectUrlOnBlock", ""),
                notifyPartnerOnTamper = obj.optBoolean("notifyPartnerOnTamper", false),
                appRole = parsedRole,
                darkTheme = obj.optBoolean("darkTheme", false),
                onboardingCompleted = onboardingDone,
                allowedBrowsers = sanitizedAllowedBrowsers,
                blockedDomains = obj.strList("blockedDomains"),
                blockedApps = obj.strList("blockedApps"),
                keywordRules = parsedRules,
                whitelistedKeywords = obj.strList("whitelistedKeywords"),
                approvedApps = obj.strList("approvedApps"),
                domainExceptions = domEx,
                appExceptions = appEx,
                focusSchedules = focusSchedules,
                accountability = acc
            )
        }
    }
}
