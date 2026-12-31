package com.qayd.android.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qayd.android.QaydApplication
import com.qayd.android.core.cloud.AuthDeepLinkParser
import com.qayd.android.core.cloud.IncomingApprovalRequest
import com.qayd.android.core.cloud.PartnerOverview
import com.qayd.android.core.cloud.SupabaseClient
import com.qayd.android.core.cloud.SupabaseConfig
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.AppKeywordException
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.model.BlockLogEntry
import com.qayd.android.core.model.DomainKeywordException
import com.qayd.android.core.model.DomainRules
import com.qayd.android.core.model.ExceptionMode
import com.qayd.android.core.model.FocusSchedule
import com.qayd.android.core.model.KeywordMatchMode
import com.qayd.android.core.model.KeywordMatcher
import com.qayd.android.core.model.KeywordRule
import com.qayd.android.core.model.KeywordRuleGuard
import com.qayd.android.core.model.KeywordScopeMode
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.AndroidUpdateManager
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.CryptoPrimitives
import com.qayd.android.core.security.DeviceAdminPolicyHelper
import com.qayd.android.core.security.KeystoreCrypto
import com.qayd.android.core.security.UpdateStatus
import com.qayd.android.service.QaydAccessibilityService
import java.io.File
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class InstalledAppItem(val packageName: String, val label: String)

sealed class PendingSendConfirm {
    abstract val detail: String
    abstract val isCritical: Boolean

    data class Challenge(
        val action: String,
        override val detail: String,
        val targetJson: String
    ) : PendingSendConfirm() {
        override val isCritical: Boolean
            get() = action in setOf("UNINSTALL", "UNLINK_PARTNER", "SWITCH_ACCOUNTABILITY_MODE")
    }

    data class PartnerInvite(
        val partnerEmail: String,
        val partnerName: String
    ) : PendingSendConfirm() {
        override val detail: String
            get() = if (partnerName.isNotBlank()) "$partnerName ($partnerEmail)" else partnerEmail
        override val isCritical: Boolean = false
    }
}

sealed class PartnerAuthUiState {
    data object Idle : PartnerAuthUiState()
    data object Working : PartnerAuthUiState()
    data class Error(val message: String) : PartnerAuthUiState()
    data class EmailConfirmationRequired(val email: String) : PartnerAuthUiState()
    data class PasswordResetSent(val email: String) : PartnerAuthUiState()
    data class Verified(val email: String, val deviceRegistered: Boolean) : PartnerAuthUiState()
}

/**
 * Helper to match pending challenges against specific UI controls for inline "X" cancellation badges.
 */
object PendingMatcher {
    fun findForFlag(pending: List<PendingChallenge>, field: String): PendingChallenge? =
        pending.firstOrNull { ch ->
            ch.action == "DISABLE_FLAG" &&
                runCatching { JSONObject(ch.targetJson).optString("field") == field }.getOrDefault(false)
        }

    fun findForRule(pending: List<PendingChallenge>, ruleId: String): PendingChallenge? =
        pending.firstOrNull { ch ->
            ch.action in setOf("DISABLE_RULE", "DELETE_RULE", "UPDATE_RULE") &&
                runCatching { JSONObject(ch.targetJson).optString("id") == ruleId }.getOrDefault(false)
        }

    fun findForDomain(pending: List<PendingChallenge>, domain: String): PendingChallenge? =
        pending.firstOrNull { ch ->
            ch.action == "REMOVE_DOMAIN" &&
                runCatching { JSONObject(ch.targetJson).optString("value") == domain }.getOrDefault(false)
        }

    fun findForApp(pending: List<PendingChallenge>, pkg: String): PendingChallenge? =
        pending.firstOrNull { ch ->
            ch.action == "REMOVE_APP" &&
                runCatching { JSONObject(ch.targetJson).optString("value") == pkg }.getOrDefault(false)
        }

    fun findForBrowser(pending: List<PendingChallenge>, pkg: String): PendingChallenge? =
        pending.firstOrNull { ch ->
            ch.action == "REMOVE_BROWSER" &&
                runCatching { JSONObject(ch.targetJson).optString("value") == pkg }.getOrDefault(false)
        }

    fun findForSchedule(pending: List<PendingChallenge>, scheduleId: String): PendingChallenge? =
        pending.firstOrNull { ch ->
            ch.action in setOf("DISABLE_SCHEDULE", "DELETE_SCHEDULE") &&
                runCatching { JSONObject(ch.targetJson).optString("id") == scheduleId }.getOrDefault(false)
        }

    fun findForAction(pending: List<PendingChallenge>, action: String): PendingChallenge? =
        pending.firstOrNull { it.action == action }

    fun findForModeSwitch(pending: List<PendingChallenge>, targetMode: AccountabilityMode): PendingChallenge? =
        pending.firstOrNull { ch ->
            ch.action == "SWITCH_ACCOUNTABILITY_MODE" &&
                runCatching { JSONObject(ch.targetJson).optString("targetMode") == targetMode.wireName }.getOrDefault(false)
        }

    fun badgeLabel(ch: PendingChallenge): String = when (ch.action) {
        "DISABLE_FLAG" -> "طلب إيقاف معلّق"
        "DISABLE_RULE" -> "طلب إيقاف معلّق"
        "DELETE_RULE" -> "طلب حذف معلّق"
        "UPDATE_RULE" -> "طلب تعديل معلّق"
        "REMOVE_DOMAIN", "REMOVE_APP", "REMOVE_BROWSER" -> "طلب حذف معلّق"
        "DISABLE_SCHEDULE" -> "طلب إيقاف معلّق"
        "DELETE_SCHEDULE" -> "طلب حذف معلّق"
        "SWITCH_ACCOUNTABILITY_MODE" -> "طلب تحويل معلّق"
        "UNLINK_PARTNER" -> "طلب فك ارتباط معلّق"
        "UNINSTALL" -> "طلب إزالة معلّق"
        else -> "طلب معلّق"
    }
}

/**
 * Sorts apps with Arabic-named apps FIRST (natural Arabic collation),
 * then English/Latin and other scripts alphabetically.
 */
object ArabicFirstAppSorter {
    private val arabicCollator: Collator = Collator.getInstance(Locale("ar")).apply {
        strength = Collator.PRIMARY
    }

    private fun isArabicStart(label: String): Boolean {
        val firstLetter = label.trim().firstOrNull { it.isLetter() } ?: return false
        return firstLetter in '\u0600'..'\u06FF' ||
            firstLetter in '\u0750'..'\u077F' ||
            firstLetter in '\u08A0'..'\u08FF' ||
            firstLetter in '\uFB50'..'\uFDFF' ||
            firstLetter in '\uFE70'..'\uFEFF'
    }

    val comparator: Comparator<InstalledAppItem> = Comparator { a, b ->
        val aAr = isArabicStart(a.label)
        val bAr = isArabicStart(b.label)
        when {
            aAr && !bAr -> -1
            !aAr && bAr -> 1
            aAr && bAr -> arabicCollator.compare(a.label.trim(), b.label.trim())
            else -> a.label.trim().lowercase(Locale.ROOT).compareTo(b.label.trim().lowercase(Locale.ROOT))
        }
    }
}

data class HealthState(
    val protectionEnabled: Boolean = true,
    val accessibilityEnabled: Boolean = false,
    val deviceAdminActive: Boolean = false,
    val deviceOwnerActive: Boolean = false,
    val overlayAllowed: Boolean = false,
    val batteryIgnored: Boolean = false,
    val lockArmed: Boolean = false,
    val hasRecoveryCode: Boolean = false,
    val blocklistCount: Int = 0,
    val uninstallLockRemainingSec: Long = 0L
)

class QaydViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as QaydApplication
    private val store = app.configStore
    private val cloud = app.partnerCloudManager
    private val accountability = app.accountabilityManager

    val config: StateFlow<QaydConfig> = store.config
    val pending: StateFlow<List<PendingChallenge>> = store.pending
    val logs: StateFlow<List<BlockLogEntry>> = store.logs

    private val _partnerOverview = MutableStateFlow(PartnerOverview(ok = false))
    val partnerOverview: StateFlow<PartnerOverview> = _partnerOverview.asStateFlow()

    private val _health = MutableStateFlow(HealthState())
    val health: StateFlow<HealthState> = _health.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _updateStatus = MutableStateFlow(UpdateStatus())
    val updateStatus: StateFlow<UpdateStatus> = _updateStatus.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _authUiState = MutableStateFlow<PartnerAuthUiState>(PartnerAuthUiState.Idle)
    val authUiState: StateFlow<PartnerAuthUiState> = _authUiState.asStateFlow()

    private val _openAuthScreenTrigger = MutableStateFlow(0)
    val openAuthScreenTrigger: StateFlow<Int> = _openAuthScreenTrigger.asStateFlow()

    private val _pendingSendConfirm = MutableStateFlow<PendingSendConfirm?>(null)
    val pendingSendConfirm: StateFlow<PendingSendConfirm?> = _pendingSendConfirm.asStateFlow()

    private val inFlightChallengeKeys = HashSet<String>()

    init {
        refreshHealth()
        loadInstalledApps()
        checkForAppUpdate(silent = true)
    }

    fun openUpdateDialog() {
        _showUpdateDialog.value = true
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        val current = _updateStatus.value
        if (current.checking || current.downloading) {
            if (!silent) _showUpdateDialog.value = true
            return
        }
        if (!silent && current.readyToInstall && current.downloadedApkPath.isNotBlank() && File(current.downloadedApkPath).exists()) {
            _showUpdateDialog.value = true
            return
        }
        viewModelScope.launch {
            _updateStatus.value = current.copy(checking = true, error = "")
            val result = AndroidUpdateManager.checkForUpdate()
            _updateStatus.value = result
            if (!silent) {
                when {
                    result.updateAvailable && result.verified -> _showUpdateDialog.value = true
                    result.error.isNotBlank() -> showToast(result.error)
                    else -> showToast("أنت تستخدم أحدث إصدار من قَيد (${result.currentVersion}) ✓")
                }
            }
        }
    }

    fun installAvailableUpdate() {
        val current = _updateStatus.value
        if (current.downloading) return
        if (current.readyToInstall && current.downloadedApkPath.isNotBlank()) {
            val cached = File(current.downloadedApkPath)
            if (cached.exists()) {
                val launched = runCatching { AndroidUpdateManager.launchApkInstaller(app, cached) }.getOrDefault(false)
                if (!launched) {
                    showToast("اسمح لتطبيق قَيد بتثبيت التطبيقات ثم اضغط «تثبيت التحديث الآن».")
                } else {
                    _showUpdateDialog.value = false
                }
                return
            }
        }
        if (!current.updateAvailable || !current.verified) {
            checkForAppUpdate(silent = false)
            return
        }
        viewModelScope.launch {
            _updateStatus.value = current.copy(downloading = true, progressPct = 0, error = "")
            val (apkFile, err) = AndroidUpdateManager.downloadAndVerifyApk(app, current) { pct ->
                _updateStatus.value = _updateStatus.value.copy(progressPct = pct)
            }
            if (apkFile == null) {
                _updateStatus.value = _updateStatus.value.copy(
                    downloading = false,
                    progressPct = 0,
                    error = err.ifBlank { "تعذّر تنزيل التحديث." }
                )
                return@launch
            }
            _updateStatus.value = _updateStatus.value.copy(
                downloading = false,
                readyToInstall = true,
                progressPct = 100,
                downloadedApkPath = apkFile.absolutePath,
                error = ""
            )
            val launched = runCatching { AndroidUpdateManager.launchApkInstaller(app, apkFile) }.getOrDefault(false)
            if (!launched) {
                showToast("فعّل خيار «السماح بتثبيت التطبيقات» لقَيد ثم اضغط «تثبيت التحديث الآن».")
            } else {
                _showUpdateDialog.value = false
            }
        }
    }

    fun showToast(msg: String) {
        _toast.value = msg
    }

    fun clearToast() {
        _toast.value = null
    }

    fun refreshHealth() {
        val ctx = app.applicationContext
        val cfg = store.get()
        val pm = ctx.getSystemService(PowerManager::class.java)
        val uninstallRem = if (ClockGuard.isUninstallProtectionActive(
                ctx,
                cfg.uninstallProtectionStartedAtMs,
                cfg.uninstallProtectionExpireAtMs,
                cfg.uninstallProtectionElapsedAtStartMs,
                cfg.uninstallProtectionBootCount,
                lastTrustedWallEpochSec = cfg.lastTrustedWallEpochSec
            )
        ) {
            ((cfg.uninstallProtectionExpireAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
        } else 0L

        val accEnabled = QaydAccessibilityService.isConnected ||
            DomainRules.isAccessibilityEnabledAccurate(ctx, "QaydAccessibilityService")

        _health.value = HealthState(
            protectionEnabled = cfg.protectionEnabled,
            accessibilityEnabled = accEnabled,
            deviceAdminActive = DeviceAdminPolicyHelper.isDeviceAdminActive(ctx),
            deviceOwnerActive = DeviceAdminPolicyHelper.isDeviceOwner(ctx),
            overlayAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(ctx),
            batteryIgnored = pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true,
            lockArmed = accountability.isLockArmed(),
            hasRecoveryCode = accountability.hasRecoveryCode(),
            blocklistCount = app.blocklistUpdater.getDomainCount(),
            uninstallLockRemainingSec = uninstallRem
        )
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = app.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launcherApps = pm.queryIntentActivities(mainIntent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == app.packageName) return@mapNotNull null
                    val label = ri.loadLabel(pm).toString()
                    InstalledAppItem(pkg, label)
                }
            // Always include Settings so user can easily target Settings in KeywordRules!
            val settingsItem = InstalledAppItem("com.android.settings", "الإعدادات (Settings)")
            val items = (launcherApps + settingsItem)
                .distinctBy { it.packageName }
                .sortedWith(ArabicFirstAppSorter.comparator)
            _installedApps.value = items
        }
    }

    // ---------- Free UI & hardening actions ----------

    fun toggleTheme() {
        store.updateConfig { it.copy(darkTheme = !it.darkTheme) }
    }

    fun completeOnboarding() {
        store.updateConfig { it.copy(onboardingCompleted = true) }
    }

    fun updateMotivationalMessage(msg: String) {
        store.updateConfig { it.copy(motivationalMessage = msg.trim()) }
        showToast("تم حفظ العبارة التحفيزية.")
    }

    fun setShowBlockScreen(show: Boolean) {
        store.updateConfig { it.copy(showBlockScreen = show) }
    }

    fun setRedirectUrl(url: String) {
        store.updateConfig { it.copy(redirectUrlOnBlock = url.trim()) }
        showToast("تم حفظ رابط إعادة التوجيه.")
    }

    fun setCountdownSeconds(sec: Int) {
        store.updateConfig { it.copy(blockScreenCountdownSeconds = sec.coerceIn(0, 10)) }
    }

    fun setFocusDefaultMinutes(mins: Int) {
        val m = mins.coerceIn(1, 1440)
        store.updateConfig { it.copy(focusDefaultMinutes = m) }
        showToast("تم ضبط مدة التركيز على $m دقيقة.")
    }

    fun enableDeepFocusNow() {
        val cfg = store.get()
        val until = ClockGuard.nowEpochSec() + cfg.focusDefaultMinutes.coerceIn(1, 1440) * 60L
        store.updateConfig { it.copy(focusModeForceEnabled = true, focusActiveUntilEpochSec = until) }
        showToast("تم تفعيل التركيز العميق لمدة ${cfg.focusDefaultMinutes} دقيقة.")
    }

    fun restoreProtectionNow() {
        store.updateConfig { it.copy(protectionEnabled = true, strictTamperLock = true) }
        DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
        refreshHealth()
        showToast("تمت إعادة تفعيل الحماية بنجاح ✓")
    }

    private fun ensureProtectionEnabledIfPaused() {
        if (!store.get().protectionEnabled) {
            store.updateConfig { it.copy(protectionEnabled = true, strictTamperLock = true) }
            DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
            refreshHealth()
        }
    }

    // ---------- Unified KeywordRule CRUD (tightening = FREE; loosening = Partner approval!) ----------

    fun addOrUpdateKeywordRule(rule: KeywordRule) {
        val clean = rule.keyword.trim()
        if (clean.length < 2) {
            showToast("أدخل كلمة من حرفين على الأقل.")
            return
        }
        val normalizedRule = rule.copy(keyword = clean)
        val existing = store.get().keywordRules.firstOrNull { it.id == normalizedRule.id }

        if (existing == null || !accountability.isLockArmed() || !isRuleLoosening(existing, normalizedRule)) {
            ensureProtectionEnabledIfPaused()
            store.updateConfig { c ->
                val others = c.keywordRules.filterNot { it.id == normalizedRule.id }
                c.copy(keywordRules = listOf(normalizedRule) + others)
            }
            showToast(if (existing == null) "تمت إضافة قاعدة الكلمة فوراً." else "تم تحديث قاعدة الكلمة.")
            return
        }

        requestPartnerAction(
            action = "UPDATE_RULE",
            detail = "تخفيف قاعدة الكلمة: «${existing.keyword}»",
            targetJson = ruleToJson(normalizedRule).toString()
        )
    }

    internal fun isRuleLoosening(old: KeywordRule, updated: KeywordRule): Boolean =
        KeywordRuleGuard.isLoosening(old, updated)

    fun requestToggleKeywordRule(rule: KeywordRule, enable: Boolean) {
        if (enable || !accountability.isLockArmed()) {
            store.updateConfig { c ->
                c.copy(keywordRules = c.keywordRules.map { if (it.id == rule.id) it.copy(enabled = enable) else it })
            }
            return
        }
        requestPartnerAction(
            action = "DISABLE_RULE",
            detail = "إيقاف قاعدة الكلمة: «${rule.keyword}»",
            targetJson = JSONObject().put("id", rule.id).toString()
        )
    }

    fun requestDeleteKeywordRule(rule: KeywordRule) {
        if (!accountability.isLockArmed()) {
            store.updateConfig { c ->
                c.copy(keywordRules = c.keywordRules.filterNot { it.id == rule.id })
            }
            showToast("تم حذف القاعدة.")
            return
        }
        requestPartnerAction(
            action = "DELETE_RULE",
            detail = "حذف قاعدة الكلمة: «${rule.keyword}»",
            targetJson = JSONObject().put("id", rule.id).toString()
        )
    }

    fun selectAppRole(role: AppRole) {
        store.updateConfig {
            it.copy(
                appRole = role,
                onboardingCompleted = if (role == AppRole.PARTNER_ONLY) true else it.onboardingCompleted
            )
        }
        refreshHealth()
    }

    fun upgradePartnerOnlyToBoth() {
        store.updateConfig {
            it.copy(appRole = AppRole.BOTH, onboardingCompleted = false)
        }
        refreshHealth()
        showToast("يمكنك الآن تفعيل أذونات حماية هذا الهاتف أيضاً.")
    }

    fun addDomainImmediate(domain: String) {
        val norm = DomainRules.normalizeHost(domain)
        if (!norm.contains('.')) {
            showToast("أدخل نطاقاً صحيحاً مثل example.com")
            return
        }
        if (SupabaseConfig.isProtectedCloudHost(norm)) {
            showToast("لا يمكن حظر نطاق خدمة موافقات قَيد.")
            return
        }
        ensureProtectionEnabledIfPaused()
        store.updateConfig { it.copy(blockedDomains = (it.blockedDomains + norm).distinct()) }
        showToast("تم حظر الموقع فوراً: $norm")
    }

    fun addBlockedAppImmediate(pkg: String) {
        if (pkg.isBlank() || pkg in DomainRules.PROTECTED_SYSTEM_PACKAGES) return
        ensureProtectionEnabledIfPaused()
        store.updateConfig { it.copy(blockedApps = (it.blockedApps + pkg).distinct()) }
        showToast("تم حظر التطبيق فوراً.")
    }

    fun addAllowedBrowserImmediate(pkg: String) {
        if (pkg.isBlank()) return
        store.updateConfig { it.copy(allowedBrowsers = (it.allowedBrowsers + pkg).distinct()) }
        showToast("تمت إضافة المتصفح للقائمة المسموح بها.")
    }

    fun addFocusScheduleImmediate(schedule: FocusSchedule) {
        ensureProtectionEnabledIfPaused()
        store.updateConfig { it.copy(focusSchedules = it.focusSchedules + schedule) }
        showToast("تم إضافة جدول التركيز: ${schedule.name}")
    }

    fun enableFocusSchedule(id: String) {
        store.updateConfig { cfg ->
            cfg.copy(focusSchedules = cfg.focusSchedules.map { if (it.id == id) it.copy(enabled = true) else it })
        }
    }

    fun updateAdultBlocklist() {
        viewModelScope.launch {
            _busy.value = true
            val res = app.blocklistUpdater.updateFromStevenBlack()
            _busy.value = false
            refreshHealth()
            if (res.ok) showToast("تم تحديث قاعدة المواقع: ${res.domainCount} نطاقاً محظوراً.")
            else showToast("تعذّر تحديث القائمة: ${res.error}")
        }
    }

    fun clearLogs() {
        store.clearLogs()
        showToast("تم مسح السجل المحلي.")
    }

    fun startUninstallProtection(days: Int) {
        val d = days.coerceIn(1, 365)
        val now = System.currentTimeMillis()
        store.updateConfig {
            it.copy(
                uninstallProtectionDays = d,
                uninstallProtectionStartedAtMs = now,
                uninstallProtectionExpireAtMs = now + d * 86_400_000L,
                uninstallProtectionElapsedAtStartMs = ClockGuard.elapsedMs(),
                uninstallProtectionBootCount = ClockGuard.currentBootCount(app)
            )
        }
        DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
        refreshHealth()
        showToast("تم تفعيل مؤقت حماية الإلغاء لمدة $d يوم.")
    }

    // ---------- Strictness-gated toggles ----------

    fun setBoolToggle(field: String, newValue: Boolean, labelAr: String) {
        if (!newValue && field == "strictTamperLock" && !accountability.isLockArmed() && accountability.isUninstallTimerLocked()) {
            showToast("لا يمكن تعطيل الحماية القصوى أثناء سريان مؤقت حماية الإلغاء.")
            return
        }
        if (newValue || !accountability.isLockArmed()) {
            if (newValue) ensureProtectionEnabledIfPaused()
            applyBoolToggle(field, newValue)
            DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
            refreshHealth()
            return
        }
        requestPartnerAction(
            action = "DISABLE_FLAG",
            detail = "تعطيل: $labelAr",
            targetJson = JSONObject().put("field", field).put("value", false).toString()
        )
    }

    private fun applyBoolToggle(field: String, value: Boolean) {
        store.updateConfig { c ->
            when (field) {
                "blockAdultSites" -> c.copy(blockAdultSites = value)
                "enforceSafeSearch" -> c.copy(enforceSafeSearch = value)
                "blockImageVideoSearch" -> c.copy(blockImageVideoSearch = value)
                "blockWhileTyping" -> c.copy(blockWhileTyping = value)
                "blockYouTubeShorts" -> c.copy(blockYouTubeShorts = value)
                "blockInstagramReels" -> c.copy(blockInstagramReels = value)
                "blockInstagramSearch" -> c.copy(blockInstagramSearch = value)
                "blockFacebookReels" -> c.copy(blockFacebookReels = value)
                "blockTikTok" -> c.copy(blockTikTok = value)
                "blockSnapchatStories" -> c.copy(blockSnapchatStories = value)
                "blockWhatsAppChannels" -> c.copy(blockWhatsAppChannels = value)
                "blockTelegramSearch" -> c.copy(blockTelegramSearch = value)
                "blockUnsupportedBrowsers" -> c.copy(blockUnsupportedBrowsers = value)
                "blockInAppBrowsers" -> c.copy(blockInAppBrowsers = value)
                "blockNewApps" -> {
                    val approved = if (value) {
                        runCatching {
                            app.packageManager.getInstalledApplications(0).map { it.packageName }
                        }.getOrDefault(_installedApps.value.map { it.packageName }).distinct()
                    } else c.approvedApps
                    c.copy(blockNewApps = value, approvedApps = approved)
                }
                "strictTamperLock" -> c.copy(strictTamperLock = value)
                "notifyPartnerOnTamper" -> c.copy(notifyPartnerOnTamper = value)
                "focusModeForceEnabled" -> c.copy(
                    focusModeForceEnabled = value,
                    focusActiveUntilEpochSec = if (value) c.focusActiveUntilEpochSec else 0L
                )
                "blockAdbWhenDeviceOwner" -> c.copy(blockAdbWhenDeviceOwner = value)
                "blockUninstallOtherAppsWhenDeviceOwner" -> c.copy(blockUninstallOtherAppsWhenDeviceOwner = value)
                else -> c
            }
        }
    }

    fun requestRemoveDomain(domain: String) {
        if (!accountability.isLockArmed()) {
            store.updateConfig { it.copy(blockedDomains = it.blockedDomains.filterNot { d -> d == domain }) }
            return
        }
        requestPartnerAction("REMOVE_DOMAIN", "إزالة موقع محظور: $domain", JSONObject().put("value", domain).toString())
    }

    fun requestRemoveApp(pkg: String) {
        if (!accountability.isLockArmed()) {
            store.updateConfig { it.copy(blockedApps = it.blockedApps.filterNot { p -> p == pkg }) }
            return
        }
        requestPartnerAction("REMOVE_APP", "إزالة تطبيق محظور: $pkg", JSONObject().put("value", pkg).toString())
    }

    fun requestRemoveAllowedBrowser(pkg: String) {
        if (!accountability.isLockArmed()) {
            store.updateConfig { it.copy(allowedBrowsers = it.allowedBrowsers.filterNot { p -> p == pkg }) }
            return
        }
        requestPartnerAction("REMOVE_BROWSER", "إزالة متصفح مسموح: $pkg", JSONObject().put("value", pkg).toString())
    }

    fun requestAddDomainException(ex: DomainKeywordException) {
        if (!accountability.isLockArmed()) {
            store.updateConfig { it.copy(domainExceptions = it.domainExceptions + ex) }
            showToast("تمت إضافة استثناء الموقع الشامل.")
            return
        }
        val payload = JSONObject()
            .put("domain", ex.domain)
            .put("mode", ex.mode.name)
            .put("keywords", JSONArray(ex.keywords))
        requestPartnerAction("ADD_DOMAIN_EX", "إضافة استثناء شامل للموقع: ${ex.domain}", payload.toString())
    }

    fun requestRemoveDomainException(domain: String) {
        store.updateConfig { it.copy(domainExceptions = it.domainExceptions.filterNot { e -> e.domain == domain }) }
        showToast("تم حذف استثناء الموقع.")
    }

    fun requestAddAppException(ex: AppKeywordException) {
        if (!accountability.isLockArmed()) {
            store.updateConfig { it.copy(appExceptions = it.appExceptions + ex) }
            showToast("تمت إضافة استثناء التطبيق الشامل.")
            return
        }
        val payload = JSONObject()
            .put("packageName", ex.packageName)
            .put("label", ex.label)
            .put("mode", ex.mode.name)
            .put("keywords", JSONArray(ex.keywords))
        requestPartnerAction("ADD_APP_EX", "إضافة استثناء شامل للتطبيق: ${ex.label.ifBlank { ex.packageName }}", payload.toString())
    }

    fun requestRemoveAppException(pkg: String) {
        store.updateConfig { it.copy(appExceptions = it.appExceptions.filterNot { e -> e.packageName == pkg }) }
        showToast("تم حذف استثناء التطبيق.")
    }

    fun requestDisableFocusSchedule(id: String, name: String) {
        if (!accountability.isLockArmed()) {
            store.updateConfig { cfg ->
                cfg.copy(focusSchedules = cfg.focusSchedules.map { if (it.id == id) it.copy(enabled = false) else it })
            }
            return
        }
        requestPartnerAction("DISABLE_SCHEDULE", "إيقاف جدول التركيز: $name", JSONObject().put("id", id).toString())
    }

    fun requestDeleteFocusSchedule(id: String, name: String, enabled: Boolean = true) {
        if (!enabled || !accountability.isLockArmed()) {
            store.updateConfig { cfg -> cfg.copy(focusSchedules = cfg.focusSchedules.filterNot { it.id == id }) }
            showToast("تم حذف جدول التركيز.")
            return
        }
        requestPartnerAction("DELETE_SCHEDULE", "حذف جدول التركيز: $name", JSONObject().put("id", id).toString())
    }

    fun requestUninstall() {
        if (accountability.isLockArmed()) {
            requestPartnerAction("UNINSTALL", "فك الحماية القصوى وإزالة تطبيق قَيد بالكامل")
            return
        }
        viewModelScope.launch {
            _busy.value = true
            val trustedNow = withContext(Dispatchers.IO) { ClockGuard.fetchTrustedNetworkEpochSec() }
            _busy.value = false
            if (accountability.isUninstallTimerLocked(trustedNow)) {
                val cfg = store.get()
                val nowMs = (trustedNow ?: ClockGuard.nowEpochSec()) * 1000L
                val remSec = ((cfg.uninstallProtectionExpireAtMs - nowMs) / 1000L).coerceAtLeast(1L)
                showToast("مؤقت حماية الإلغاء ما زال نشطاً (${com.qayd.android.core.security.AccountabilityManager.formatDuration(remSec)} متبقية).")
                return@launch
            }
            store.updateConfig {
                it.copy(
                    strictTamperLock = false,
                    protectionEnabled = false,
                    uninstallProtectionDays = 0,
                    uninstallProtectionStartedAtMs = 0L,
                    uninstallProtectionExpireAtMs = 0L
                )
            }
            DeviceAdminPolicyHelper.releaseAllLocksForUninstall(app)
            refreshHealth()
            showToast("تم فك الحماية — يمكنك الآن إلغاء تثبيت قَيد من إعدادات النظام.")
        }
    }

    private fun requestPartnerAction(action: String, detail: String, targetJson: String = "") {
        val normTarget = targetJson.ifBlank { "{}" }
        val key = "$action|$normTarget"
        if (accountability.findExistingPending(action, normTarget) != null) {
            showToast("يوجد طلب معلّق بالفعل لهذا الإجراء — يمكنك إلغاؤه من علامة X بجانبه أو من الطلبات المعلّقة.")
            return
        }
        synchronized(inFlightChallengeKeys) {
            if (key in inFlightChallengeKeys) return
        }
        _pendingSendConfirm.value = PendingSendConfirm.Challenge(
            action = action,
            detail = detail,
            targetJson = normTarget
        )
    }

    fun dismissPendingSendConfirm() {
        _pendingSendConfirm.value = null
    }

    fun confirmPendingSend() {
        val pendingReq = _pendingSendConfirm.value ?: return
        _pendingSendConfirm.value = null
        when (pendingReq) {
            is PendingSendConfirm.Challenge -> executeChallengeCreation(
                action = pendingReq.action,
                detail = pendingReq.detail,
                normTarget = pendingReq.targetJson
            )
            is PendingSendConfirm.PartnerInvite -> executePartnerInviteSend(
                partnerEmail = pendingReq.partnerEmail,
                partnerName = pendingReq.partnerName
            )
        }
    }

    private fun executeChallengeCreation(action: String, detail: String, normTarget: String) {
        val key = "$action|$normTarget"
        if (accountability.findExistingPending(action, normTarget) != null) {
            showToast("يوجد طلب معلّق بالفعل لهذا الإجراء — يمكنك إلغاؤه من علامة X بجانبه أو من الطلبات المعلّقة.")
            return
        }
        synchronized(inFlightChallengeKeys) {
            if (!inFlightChallengeKeys.add(key)) return
        }
        viewModelScope.launch {
            _busy.value = true
            try {
                val res = accountability.createChallenge(action, detail, normTarget)
                showToast(res.message)
            } finally {
                synchronized(inFlightChallengeKeys) { inFlightChallengeKeys.remove(key) }
                _busy.value = false
            }
        }
    }

    fun requestSwitchAccountabilityMode(targetMode: AccountabilityMode) {
        val acc = store.get().accountability
        if (!accountability.isLockArmed()) {
            store.updateConfig { c -> c.copy(accountability = c.accountability.copy(mode = targetMode)) }
            return
        }
        if (acc.mode == targetMode) return
        val targetLabel = when (targetMode) {
            AccountabilityMode.MOBILE_APP -> "تطبيق قَيد"
            AccountabilityMode.PARTNER_PIN -> "رمز شريك الأمان"
            AccountabilityMode.TIME_DELAY -> "مؤقت التهدئة"
        }
        val currentLabel = when (acc.mode) {
            AccountabilityMode.MOBILE_APP -> "تطبيق قَيد"
            AccountabilityMode.PARTNER_PIN -> "رمز الشريك الحالي"
            AccountabilityMode.TIME_DELAY -> "مؤقت التهدئة الحالي"
        }
        requestPartnerAction(
            action = "SWITCH_ACCOUNTABILITY_MODE",
            detail = "تحويل طريقة شريك الأمان إلى ($targetLabel) عبر $currentLabel",
            targetJson = JSONObject().put("targetMode", targetMode.wireName).toString()
        )
    }

    fun verifyChallenge(requestId: String, code: String) {
        viewModelScope.launch {
            _busy.value = true
            val trustedNow = withContext(Dispatchers.IO) { ClockGuard.fetchTrustedNetworkEpochSec() }
            val res = withContext(Dispatchers.IO) { accountability.verifyAndConsume(requestId, code, trustedNow) }
            _busy.value = false
            if (!res.ok || res.challenge == null) {
                if (res.error.contains("5 محاولات")) {
                    viewModelScope.launch(Dispatchers.IO) {
                        accountability.sendTamperAlert("تم رصد 5 محاولات خاطئة متتالية لإدخال رمز الموافقة وتم قفل التحقق لمدة 15 دقيقة.")
                    }
                }
                showToast(res.error)
                return@launch
            }
            executeApprovedChallenge(res.challenge)
        }
    }

    fun useRecoveryCode(code: String) {
        viewModelScope.launch {
            _busy.value = true
            val trustedNow = withContext(Dispatchers.IO) { ClockGuard.fetchTrustedNetworkEpochSec() }
            val (ok, err) = withContext(Dispatchers.IO) { accountability.verifyAndConsumeRecoveryCode(code, trustedNow) }
            _busy.value = false
            if (!ok) {
                if (err.contains("5 محاولات")) {
                    viewModelScope.launch(Dispatchers.IO) {
                        accountability.sendTamperAlert("تم رصد 5 محاولات خاطئة متتالية لإدخال رمز الإنقاذ الاحتياطي وتم قفله 15 دقيقة.")
                    }
                }
                showToast(err)
                return@launch
            }
            val hadActiveLink = store.get().accountability.partnerLinkStatus == "active"
            store.updateConfig {
                it.copy(
                    accountability = it.accountability.copy(
                        isArmed = false,
                        partnerLinkStatus = "none",
                        partnerLinkId = "",
                        partnerAccountEmail = "",
                        partnerSignPubKeyHex = "",
                        partnerKeyId = "",
                        pendingRecoveryConsumedAlert = hadActiveLink,
                        failedVerifyAttempts = 0,
                        verifyLockoutUntilEpochSec = 0L
                    )
                )
            }
            store.savePending(emptyList())
            if (hadActiveLink) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        cloud.notifyRecoveryConsumed()
                        store.updateConfig {
                            it.copy(accountability = it.accountability.copy(pendingRecoveryConsumedAlert = false))
                        }
                    }
                }
            }
            refreshHealth()
            showToast("تم قبول رمز الإنقاذ (يُستخدم مرة واحدة فقط) وفك ارتباط الشريك لإعادة الإعداد.")
        }
    }

    fun cancelChallenge(requestId: String) {
        val wasMobile = store.get().accountability.mode == AccountabilityMode.MOBILE_APP
        accountability.cancelChallenge(requestId)
        if (wasMobile) {
            viewModelScope.launch(Dispatchers.IO) { cloud.cancelRequestFromThisAndroid(requestId) }
        }
        showToast("تم إلغاء الطلب المعلّق.")
    }

    private fun executeApprovedChallenge(ch: PendingChallenge) {
        val obj = runCatching { JSONObject(ch.targetJson) }.getOrDefault(JSONObject())
        when (ch.action) {
            "DISABLE_FLAG" -> {
                applyBoolToggle(obj.optString("field"), false)
                DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
                showToast("تم تنفيذ الموافقة: ${ch.detail}")
            }
            "UPDATE_RULE" -> {
                val updated = ruleFromJson(obj)
                if (updated != null) {
                    store.updateConfig { c ->
                        val others = c.keywordRules.filterNot { it.id == updated.id }
                        c.copy(keywordRules = listOf(updated) + others)
                    }
                    showToast("تم تعديل القاعدة بعد موافقة الشريك.")
                }
            }
            "DISABLE_RULE" -> {
                val id = obj.optString("id")
                store.updateConfig { c ->
                    c.copy(keywordRules = c.keywordRules.map { if (it.id == id) it.copy(enabled = false) else it })
                }
                showToast("تم إيقاف القاعدة بعد موافقة الشريك.")
            }
            "DELETE_RULE" -> {
                val id = obj.optString("id")
                store.updateConfig { c -> c.copy(keywordRules = c.keywordRules.filterNot { it.id == id }) }
                showToast("تم حذف القاعدة بعد موافقة الشريك.")
            }
            "REMOVE_DOMAIN" -> {
                val v = obj.optString("value")
                store.updateConfig { it.copy(blockedDomains = it.blockedDomains.filterNot { d -> d == v }) }
                showToast("تم حذف الموقع بعد موافقة الشريك.")
            }
            "REMOVE_APP" -> {
                val v = obj.optString("value")
                store.updateConfig { it.copy(blockedApps = it.blockedApps.filterNot { p -> p == v }) }
                showToast("تم حذف التطبيق بعد موافقة الشريك.")
            }
            "REMOVE_BROWSER" -> {
                val v = obj.optString("value")
                store.updateConfig { it.copy(allowedBrowsers = it.allowedBrowsers.filterNot { p -> p == v }) }
                showToast("تم تحديث المتصفحات المسموح بها.")
            }
            "ADD_DOMAIN_EX" -> {
                val arr = obj.optJSONArray("keywords")
                val kws = List(arr?.length() ?: 0) { arr!!.optString(it) }
                val mode = runCatching { ExceptionMode.valueOf(obj.optString("mode")) }
                    .getOrDefault(ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS)
                store.updateConfig {
                    it.copy(domainExceptions = it.domainExceptions + DomainKeywordException(obj.optString("domain"), mode, kws))
                }
                showToast("تمت إضافة استثناء الموقع بعد موافقة الشريك.")
            }
            "ADD_APP_EX" -> {
                val arr = obj.optJSONArray("keywords")
                val kws = List(arr?.length() ?: 0) { arr!!.optString(it) }
                val mode = runCatching { ExceptionMode.valueOf(obj.optString("mode")) }
                    .getOrDefault(ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS)
                store.updateConfig {
                    it.copy(
                        appExceptions = it.appExceptions + AppKeywordException(
                            obj.optString("packageName"), obj.optString("label"), mode, kws
                        )
                    )
                }
                showToast("تمت إضافة استثناء التطبيق بعد موافقة الشريك.")
            }
            "DISABLE_SCHEDULE" -> {
                val id = obj.optString("id")
                store.updateConfig { c ->
                    c.copy(focusSchedules = c.focusSchedules.map { if (it.id == id) it.copy(enabled = false) else it })
                }
                showToast("تم إيقاف جدول التركيز.")
            }
            "DELETE_SCHEDULE" -> {
                val id = obj.optString("id")
                store.updateConfig { c -> c.copy(focusSchedules = c.focusSchedules.filterNot { it.id == id }) }
                showToast("تم حذف جدول التركيز.")
            }
            "UNLINK_PARTNER" -> {
                viewModelScope.launch(Dispatchers.IO) { cloud.unlinkProtectedDevice() }
                store.updateConfig {
                    it.copy(
                        accountability = it.accountability.copy(
                            isArmed = false,
                            partnerLinkId = "",
                            partnerLinkStatus = "none",
                            partnerAccountEmail = "",
                            partnerName = "",
                            partnerSignPubKeyHex = "",
                            partnerKeyId = "",
                            recoveryCodeSaltHex = "",
                            recoveryCodeHashHex = ""
                        )
                    )
                }
                showToast("تم فك ارتباط شريك الأمان بنجاح.")
            }
            "SWITCH_ACCOUNTABILITY_MODE" -> {
                val targetMode = AccountabilityMode.fromWire(obj.optString("targetMode"))
                val prevMode = store.get().accountability.mode
                if (prevMode == AccountabilityMode.MOBILE_APP) {
                    viewModelScope.launch(Dispatchers.IO) { cloud.unlinkProtectedDevice() }
                }
                store.updateConfig { c ->
                    c.copy(
                        accountability = c.accountability.copy(
                            mode = targetMode,
                            isArmed = false,
                            partnerLinkId = "",
                            partnerLinkStatus = "none",
                            partnerAccountEmail = "",
                            partnerName = if (targetMode == AccountabilityMode.MOBILE_APP) "" else c.accountability.partnerName,
                            partnerSignPubKeyHex = "",
                            partnerKeyId = "",
                            partnerPinSaltHex = "",
                            partnerPinHashHex = "",
                            recoveryCodeSaltHex = "",
                            recoveryCodeHashHex = "",
                            failedVerifyAttempts = 0,
                            verifyLockoutUntilEpochSec = 0L
                        )
                    )
                }
                store.savePending(emptyList())
                val targetLabel = when (targetMode) {
                    AccountabilityMode.MOBILE_APP -> "تطبيق قَيد"
                    AccountabilityMode.PARTNER_PIN -> "رمز شريك الأمان"
                    AccountabilityMode.TIME_DELAY -> "مؤقت التهدئة"
                }
                showToast("تمت الموافقة وفك القفل مؤقتاً — يمكنك الآن إعداد وتفعيل ($targetLabel).")
            }
            "UNINSTALL" -> {
                store.updateConfig {
                    it.copy(
                        strictTamperLock = false,
                        protectionEnabled = false,
                        uninstallProtectionDays = 0,
                        uninstallProtectionStartedAtMs = 0L,
                        uninstallProtectionExpireAtMs = 0L,
                        accountability = it.accountability.copy(isArmed = false)
                    )
                }
                DeviceAdminPolicyHelper.releaseAllLocksForUninstall(app)
                showToast("تم فك جميع الأقفال بموافقة الشريك — يمكنك الآن إلغاء تثبيت قَيد.")
            }
        }
        refreshHealth()
    }

    // ---------- Accountability Mode: Mobile App + Cloud Partner Hub ----------

    fun resetPartnerAuthUiState() {
        _authUiState.value = PartnerAuthUiState.Idle
    }

    fun isAccountChangeLocked(): Boolean = accountability.isAccountChangeLocked()

    fun handleAuthDeepLink(rawUri: String) {
        val parsed = AuthDeepLinkParser.parse(rawUri)
        if (!parsed.isAuthLink) return

        val openAuthIfProtected = {
            if (store.get().appRole != AppRole.PARTNER_ONLY) {
                _openAuthScreenTrigger.value += 1
            }
        }

        if (parsed.error.isNotBlank() || parsed.errorCode.isNotBlank() || parsed.errorDescription.isNotBlank()) {
            val rawErr = "${parsed.errorCode} ${parsed.errorDescription}".lowercase(Locale.ROOT)
            val msg = if ("expired" in rawErr || "invalid" in rawErr || "already" in rawErr || "otp" in rawErr) {
                "تم استخدام رابط التأكيد مسبقاً أو انتهت صلاحيته. إذا كنت قد أكّدت بريدك بالفعل، سجّل الدخول مباشرة الآن."
            } else {
                parsed.errorDescription.ifBlank { "تعذّر إتمام التحقق عبر الرابط — سجّل الدخول من هنا." }
            }
            _authUiState.value = PartnerAuthUiState.Error(msg)
            openAuthIfProtected()
            showToast(msg)
            return
        }

        if (parsed.accessToken.isBlank()) {
            showToast("تم فتح قَيد — إذا أكّدت بريدك الإلكتروني، يمكنك الآن تسجيل الدخول.")
            openAuthIfProtected()
            return
        }

        if (isAccountChangeLocked()) {
            val msg = "لا يمكن تغيير الحساب أثناء ارتباط هذا الجهاز بشريك الأمان — اطلب فك الارتباط أولاً."
            _authUiState.value = PartnerAuthUiState.Error(msg)
            showToast(msg)
            return
        }

        viewModelScope.launch {
            _busy.value = true
            _authUiState.value = PartnerAuthUiState.Working
            openAuthIfProtected()

            val userRes = SupabaseClient.getUser(parsed.accessToken, parsed.refreshToken)
            if (!userRes.ok) {
                _busy.value = false
                val errMsg = "تم فتح الرابط ولكن تعذّر التحقق من الجلسة — سجّل الدخول ببريدك وكلمة المرور."
                _authUiState.value = PartnerAuthUiState.Error(errMsg)
                showToast(errMsg)
                return@launch
            }

            cloud.saveSessionAndSyncPartnerKey(userRes)
            var devRegistered = true
            if (store.get().appRole != AppRole.PARTNER_ONLY) {
                val (okDev, errDev) = cloud.registerThisAndroidAsProtectedDevice(com.qayd.android.BuildConfig.VERSION_NAME)
                devRegistered = okDev
                if (!okDev && errDev.isNotBlank()) {
                    _busy.value = false
                    _authUiState.value = PartnerAuthUiState.Error("تم تأكيد البريد ولكن تعذّر تسجيل الجهاز: $errDev")
                    showToast(errDev)
                    return@launch
                }
            }
            _busy.value = false
            _authUiState.value = PartnerAuthUiState.Verified(userRes.email, devRegistered)
            refreshHealth()
            refreshPartnerOverview()
            showToast("تم تأكيد بريدك الإلكتروني وتفعيل الحساب بنجاح ✓")
        }
    }

    fun loginAccount(email: String, password: String) {
        if (isAccountChangeLocked()) {
            val msg = "لا يمكن تغيير الحساب أثناء ارتباط هذا الجهاز بشريك الأمان — اطلب فك الارتباط أولاً."
            _authUiState.value = PartnerAuthUiState.Error(msg)
            showToast(msg)
            return
        }
        val cleanEmail = email.trim().lowercase()
        if (!cleanEmail.contains('@') || password.length < 6) {
            val msg = "أدخل بريداً صحيحاً وكلمة مرور من 6 خانات على الأقل."
            _authUiState.value = PartnerAuthUiState.Error(msg)
            showToast(msg)
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _authUiState.value = PartnerAuthUiState.Working
            val res = SupabaseClient.signIn(cleanEmail, password)
            if (!res.ok) {
                _busy.value = false
                _authUiState.value = PartnerAuthUiState.Error(res.error)
                showToast(res.error)
                return@launch
            }
            cloud.saveSessionAndSyncPartnerKey(res)
            var devRegistered = true
            if (store.get().appRole != AppRole.PARTNER_ONLY) {
                val (okDev, errDev) = cloud.registerThisAndroidAsProtectedDevice(com.qayd.android.BuildConfig.VERSION_NAME)
                devRegistered = okDev
                if (!okDev && errDev.isNotBlank()) {
                    _busy.value = false
                    _authUiState.value = PartnerAuthUiState.Error("تم تسجيل الدخول ولكن تعذّر تسجيل الجهاز: $errDev")
                    showToast(errDev)
                    return@launch
                }
            }
            _busy.value = false
            _authUiState.value = PartnerAuthUiState.Verified(res.email.ifBlank { cleanEmail }, devRegistered)
            refreshHealth()
            refreshPartnerOverview()
            showToast("تم تسجيل الدخول وتأكيد الحساب بنجاح ✓")
        }
    }

    fun signUpAccount(email: String, password: String) {
        if (isAccountChangeLocked()) {
            val msg = "لا يمكن إنشاء حساب آخر أو تغييره أثناء ارتباط هذا الجهاز بشريك الأمان — اطلب فك الارتباط أولاً."
            _authUiState.value = PartnerAuthUiState.Error(msg)
            showToast(msg)
            return
        }
        val cleanEmail = email.trim().lowercase()
        if (!cleanEmail.contains('@') || password.length < 6) {
            val msg = "أدخل بريداً صحيحاً وكلمة مرور من 6 خانات على الأقل."
            _authUiState.value = PartnerAuthUiState.Error(msg)
            showToast(msg)
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _authUiState.value = PartnerAuthUiState.Working
            val res = SupabaseClient.signUp(cleanEmail, password)
            if (!res.ok) {
                _busy.value = false
                _authUiState.value = PartnerAuthUiState.Error(res.error)
                showToast(res.error)
                return@launch
            }
            if (res.emailConfirmationRequired) {
                _busy.value = false
                _authUiState.value = PartnerAuthUiState.EmailConfirmationRequired(cleanEmail)
                showToast("تم إنشاء الحساب — أكّد بريدك الإلكتروني من الرسالة الواردة ثم سجّل الدخول.")
                return@launch
            }
            cloud.saveSessionAndSyncPartnerKey(res)
            var devRegistered = true
            if (store.get().appRole != AppRole.PARTNER_ONLY) {
                val (okDev, errDev) = cloud.registerThisAndroidAsProtectedDevice(com.qayd.android.BuildConfig.VERSION_NAME)
                devRegistered = okDev
                if (!okDev && errDev.isNotBlank()) {
                    _busy.value = false
                    _authUiState.value = PartnerAuthUiState.Error("تم إنشاء الحساب ولكن تعذّر تسجيل الجهاز: $errDev")
                    showToast(errDev)
                    return@launch
                }
            }
            _busy.value = false
            _authUiState.value = PartnerAuthUiState.Verified(res.email.ifBlank { cleanEmail }, devRegistered)
            refreshHealth()
            refreshPartnerOverview()
            showToast("تم إنشاء الحساب وتأكيده بنجاح ✓")
        }
    }

    fun resetAccountPassword(email: String) {
        val cleanEmail = email.trim().lowercase()
        if (!cleanEmail.contains('@')) {
            val msg = "أدخل بريدك الإلكتروني أولاً."
            _authUiState.value = PartnerAuthUiState.Error(msg)
            showToast(msg)
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _authUiState.value = PartnerAuthUiState.Working
            val r = SupabaseClient.resetPassword(cleanEmail)
            _busy.value = false
            if (r.ok) {
                _authUiState.value = PartnerAuthUiState.PasswordResetSent(cleanEmail)
                showToast("أرسلنا رابط إعادة تعيين كلمة المرور إلى بريدك.")
            } else {
                _authUiState.value = PartnerAuthUiState.Error(r.error)
                showToast(r.error)
            }
        }
    }

    fun logoutAccount() {
        if (isAccountChangeLocked()) {
            showToast("لا يمكن تسجيل الخروج أثناء ارتباط هذا الجهاز بشريك الأمان — اطلب فك الارتباط أولاً.")
            return
        }
        if (store.get().accountability.partnerLinkStatus == "pending") {
            viewModelScope.launch(Dispatchers.IO) { cloud.cancelPendingInviteFromThisAndroid() }
        }
        store.updateConfig {
            it.copy(
                accountability = it.accountability.copy(
                    ownerAccountEmail = "",
                    authAccessTokenEnc = "",
                    authRefreshTokenEnc = "",
                    deviceTokenEnc = "",
                    supabaseDeviceUuid = "",
                    myPartnerKeyId = "",
                    needsKeyRotationPrompt = false,
                    partnerLinkId = "",
                    partnerLinkStatus = "none",
                    partnerAccountEmail = "",
                    partnerSignPubKeyHex = "",
                    partnerKeyId = ""
                )
            )
        }
        _partnerOverview.value = PartnerOverview(ok = false)
        refreshHealth()
        showToast("تم تسجيل الخروج.")
    }

    private var silentOverviewInFlight = false

    fun refreshPartnerOverview(silent: Boolean = false) {
        if (silent && (_busy.value || silentOverviewInFlight)) return
        viewModelScope.launch {
            if (silent) silentOverviewInFlight = true else _busy.value = true
            try {
                val ov = cloud.fetchPartnerOverview()
                if (!silent || ov.ok) {
                    _partnerOverview.value = ov
                }
            } finally {
                if (silent) silentOverviewInFlight = false else _busy.value = false
            }
        }
    }

    fun refreshPartnerOverviewIfSignedIn() {
        if (store.get().accountability.ownerAccountEmail.isNotBlank()) {
            refreshPartnerOverview(silent = true)
        }
    }

    fun markAllAlertsRead() {
        val unread = _partnerOverview.value.alerts.filter { !it.isRead }
        if (unread.isEmpty()) return
        _partnerOverview.value = _partnerOverview.value.copy(
            alerts = _partnerOverview.value.alerts.map { it.copy(isRead = true) }
        )
        viewModelScope.launch(Dispatchers.IO) {
            unread.forEach { alert ->
                runCatching { cloud.markAlertRead(alert.id) }
            }
        }
        showToast("تم تحديد جميع التنبيهات كمقروءة ✓")
    }

    fun deleteAlert(alertId: String) {
        val previous = _partnerOverview.value.alerts
        if (previous.none { it.id == alertId }) return
        _partnerOverview.value = _partnerOverview.value.copy(
            alerts = previous.filterNot { it.id == alertId }
        )
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { cloud.deleteAlert(alertId) }.getOrDefault(false)
            if (!ok) {
                _partnerOverview.value = _partnerOverview.value.copy(alerts = previous)
                showToast("تعذّر حذف الإشعار — تحقق من اتصال الإنترنت.")
            } else {
                showToast("تم حذف الإشعار.")
            }
        }
    }

    fun deleteAllAlerts() {
        val previous = _partnerOverview.value.alerts
        if (previous.isEmpty()) return
        _partnerOverview.value = _partnerOverview.value.copy(alerts = emptyList())
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { cloud.deleteAllAlerts() }.getOrDefault(false)
            if (!ok) {
                _partnerOverview.value = _partnerOverview.value.copy(alerts = previous)
                showToast("تعذّر حذف الإشعارات — تحقق من اتصال الإنترنت.")
            } else {
                showToast("تم حذف جميع الإشعارات.")
            }
        }
    }

    fun rotatePartnerKeyNow() {
        viewModelScope.launch {
            _busy.value = true
            val (ok, msg) = cloud.rotatePartnerKeyNow()
            _busy.value = false
            showToast(msg)
            if (ok) refreshPartnerOverview()
        }
    }

    fun respondToInvite(linkId: String, accept: Boolean) {
        viewModelScope.launch {
            _busy.value = true
            val (ok, msg) = cloud.respondToInvite(linkId, accept)
            _busy.value = false
            showToast(msg)
            if (ok) refreshPartnerOverview()
        }
    }

    fun decideIncomingRequest(req: IncomingApprovalRequest, allow: Boolean) {
        viewModelScope.launch {
            _busy.value = true
            val (ok, msg) = cloud.decideRequest(req, allow)
            _busy.value = false
            showToast(msg)
            if (ok) refreshPartnerOverview()
        }
    }

    fun loadRecoveryCodeForPartner(linkId: String, onLoaded: (String) -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            val (ok, valOrErr) = cloud.fetchRecoveryCodeForDevice(linkId)
            _busy.value = false
            if (ok) onLoaded(valOrErr)
            else showToast(valOrErr)
        }
    }

    fun unlinkDeviceAsPartner(linkId: String) {
        viewModelScope.launch {
            _busy.value = true
            val (ok, msg) = cloud.unlinkDeviceAsPartner(linkId)
            _busy.value = false
            showToast(msg)
            if (ok) refreshPartnerOverview()
        }
    }

    fun renameLinkedDevice(linkId: String, newAlias: String) {
        val clean = newAlias.trim().take(60)
        val previous = _partnerOverview.value
        if (previous.linkedDevices.none { it.linkId == linkId }) return

        // Optimistically replace the displayed device name across devices, requests, and alerts
        _partnerOverview.value = previous.copy(
            linkedDevices = previous.linkedDevices.map { dev ->
                if (dev.linkId == linkId) {
                    val raw = dev.rawDeviceName.ifBlank { dev.deviceName }
                    dev.copy(alias = clean, deviceName = clean.ifBlank { raw })
                } else dev
            },
            pendingRequests = previous.pendingRequests.map { req ->
                if (req.linkId == linkId) {
                    val raw = req.rawDeviceName.ifBlank { req.deviceName }
                    req.copy(deviceName = clean.ifBlank { raw })
                } else req
            },
            alerts = previous.alerts.map { a ->
                if (a.linkId == linkId) {
                    val raw = a.rawDeviceName.ifBlank { a.deviceName }
                    a.copy(deviceName = clean.ifBlank { raw })
                } else a
            }
        )

        viewModelScope.launch(Dispatchers.IO) {
            val (ok, msg) = runCatching { cloud.renameLinkedDevice(linkId, clean) }
                .getOrElse { false to "تعذّر تغيير اسم الجهاز — تحقق من اتصال الإنترنت." }
            if (!ok) {
                _partnerOverview.value = previous
            }
            showToast(msg)
        }
    }

    fun sendPartnerInviteFromThisPhone(partnerEmail: String, partnerName: String) {
        if (accountability.isLockArmed()) {
            showToast("القفل مفعّل بالفعل — اطلب فك الارتباط من شريكك الحالي أولاً.")
            return
        }
        val cleanEmail = partnerEmail.trim().lowercase(Locale.ROOT)
        val cleanName = partnerName.trim()
        if (!cleanEmail.contains('@') || !cleanEmail.contains('.')) {
            showToast("أدخل بريد شريك الأمان بشكل صحيح.")
            return
        }
        val ownerEmail = store.get().accountability.ownerAccountEmail.trim().lowercase(Locale.ROOT)
        if (ownerEmail.isNotBlank() && cleanEmail == ownerEmail) {
            showToast("لا يمكنك ربط نفسك كشريك أمان — استخدم بريد شخص آخر.")
            return
        }
        _pendingSendConfirm.value = PendingSendConfirm.PartnerInvite(cleanEmail, cleanName)
    }

    private fun executePartnerInviteSend(partnerEmail: String, partnerName: String) {
        if (accountability.isLockArmed()) {
            showToast("القفل مفعّل بالفعل — اطلب فك الارتباط من شريكك الحالي أولاً.")
            return
        }
        viewModelScope.launch {
            _busy.value = true
            val (ok, msg) = cloud.sendInviteFromThisAndroid(partnerEmail, partnerName)
            _busy.value = false
            refreshHealth()
            showToast(msg)
        }
    }

    fun cancelPartnerInviteFromThisPhone() {
        viewModelScope.launch {
            _busy.value = true
            val (_, msg) = cloud.cancelPendingInviteFromThisAndroid()
            _busy.value = false
            refreshHealth()
            showToast(msg)
        }
    }

    fun regenerateRecoveryCodeToPartner() {
        viewModelScope.launch {
            _busy.value = true
            val acc = store.get().accountability
            val prevSalt = acc.recoveryCodeSaltHex
            val prevHash = acc.recoveryCodeHashHex
            val plain = accountability.generateAndStoreRecoveryCode()
            val (ok, err) = cloud.uploadRecoveryCode(plain)
            _busy.value = false
            if (!ok) {
                store.updateConfig {
                    it.copy(accountability = it.accountability.copy(recoveryCodeSaltHex = prevSalt, recoveryCodeHashHex = prevHash))
                }
                showToast(err)
            } else {
                refreshHealth()
                showToast("تم تحديث رمز الطوارئ — سيظهر داخل تطبيق شريكك فقط ✓")
            }
        }
    }

    fun requestUnlinkPartner() {
        if (!accountability.isLockArmed()) {
            viewModelScope.launch(Dispatchers.IO) { cloud.unlinkProtectedDevice() }
            store.updateConfig {
                it.copy(
                    accountability = it.accountability.copy(
                        isArmed = false, partnerLinkId = "", partnerLinkStatus = "none",
                        partnerAccountEmail = "", partnerSignPubKeyHex = "", partnerKeyId = ""
                    )
                )
            }
            refreshHealth()
            return
        }
        requestPartnerAction("UNLINK_PARTNER", "فك ارتباط شريك الأمان بهذا الهاتف")
    }

    private var syncProtectedInFlight = false

    fun syncProtectedDeviceSilent() {
        syncProtectedDevice(silent = true)
    }

    fun syncProtectedDeviceNow() {
        syncProtectedDevice(silent = false)
    }

    private fun syncProtectedDevice(silent: Boolean) {
        val cfg = store.get()
        if (cfg.accountability.deviceTokenEnc.isBlank()) return
        if (syncProtectedInFlight || (silent && _busy.value)) return
        viewModelScope.launch {
            syncProtectedInFlight = true
            if (!silent) _busy.value = true
            try {
                val resp = cloud.syncProtectedDevice()
                if (!resp.ok || !resp.json.optBoolean("ok", false)) {
                    if (!silent) showToast("تعذّر التحقق الآن — تحقق من اتصال الإنترنت.")
                    return@launch
                }

                var handledAny = false
                val link = resp.json.optJSONObject("link")
                if (link != null) {
                    val transition = cloud.applyLinkUpdateFromSync(link)
                    if (transition == "activated") {
                        handledAny = true
                        DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
                        showToast("شريك الأمان مرتبط الآن — تم تفعيل القفل والحماية ✓")
                        if (!accountability.hasRecoveryCode()) regenerateRecoveryCodeToPartner()
                    } else if (transition == "revoked") {
                        handledAny = true
                        store.savePending(emptyList())
                        showToast("تم فك ارتباط شريك الأمان من قِبل الشريك.")
                    }
                }

                val decisions = resp.json.optJSONArray("decisions")
                if (decisions != null) {
                    for (i in 0 until decisions.length()) {
                        val d = decisions.optJSONObject(i) ?: continue
                        val reqCode = d.optString("requestCode")
                        val status = d.optString("status")
                        val res = accountability.consumeRemoteDecision(
                            requestCode = reqCode,
                            actionType = d.optString("actionType"),
                            targetSha256 = d.optString("targetSha256"),
                            status = status,
                            signatureP1363B64 = d.optString("signatureP1363B64"),
                            decidedAtEpochSec = d.optLong("decidedAt")
                        )
                        if (!res.ok || res.challenge == null) {
                            if (status == "expired") cloud.markDecisionConsumed(reqCode)
                            continue
                        }
                        handledAny = true
                        when (status) {
                            "approved" -> {
                                executeApprovedChallenge(res.challenge)
                                cloud.markDecisionConsumed(reqCode)
                            }
                            "denied" -> {
                                cloud.markDecisionConsumed(reqCode)
                                showToast("رفض شريك الأمان الطلب: ${res.challenge.detail}")
                            }
                            "expired" -> {
                                cloud.markDecisionConsumed(reqCode)
                                showToast("انتهت مهلة انتظار الطلب: ${res.challenge.detail}")
                            }
                        }
                    }
                }
                refreshHealth()
                if (!silent && !handledAny) {
                    showToast("الحالة محدّثة — لا توجد قرارات جديدة بعد.")
                }
            } finally {
                syncProtectedInFlight = false
                if (!silent) _busy.value = false
            }
        }
    }

    fun savePartnerPinAndArm(name: String, pin: String) {
        if (accountability.isLockArmed()) {
            if (store.get().accountability.mode != AccountabilityMode.PARTNER_PIN) {
                requestSwitchAccountabilityMode(AccountabilityMode.PARTNER_PIN)
            } else {
                showToast("القفل مفعّل بالفعل — اطلب موافقة الشريك للتعديل.")
            }
            return
        }
        if (pin.length < 6) {
            showToast("يجب أن يتكون رمز الشريك من 6 خانات على الأقل.")
            return
        }
        val saltHex = CryptoPrimitives.toHex(CryptoPrimitives.randomBytes(16))
        val hashHex = CryptoPrimitives.hashPinPbkdf2(saltHex, pin)
        store.updateConfig {
            it.copy(
                protectionEnabled = true,
                strictTamperLock = true,
                accountability = it.accountability.copy(
                    mode = AccountabilityMode.PARTNER_PIN,
                    isArmed = true,
                    partnerName = name.trim(),
                    partnerPinSaltHex = saltHex,
                    partnerPinHashHex = hashHex
                )
            )
        }
        DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
        refreshHealth()
        showToast("تم حفظ رمز شريك الأمان وتفعيل القفل بنجاح.")
    }

    fun activateTimeDelayAndArm(minutes: Int) {
        if (accountability.isLockArmed() && store.get().accountability.mode == AccountabilityMode.TIME_DELAY && minutes < store.get().accountability.timeDelayMinutes) {
            showToast("لا يمكن تقليل مدة التهدئة أثناء قفل الحماية.")
            return
        }
        if (accountability.isLockArmed() && store.get().accountability.mode != AccountabilityMode.TIME_DELAY) {
            requestSwitchAccountabilityMode(AccountabilityMode.TIME_DELAY)
            return
        }
        store.updateConfig {
            it.copy(
                protectionEnabled = true,
                strictTamperLock = true,
                accountability = it.accountability.copy(
                    mode = AccountabilityMode.TIME_DELAY,
                    isArmed = true,
                    timeDelayMinutes = minutes.coerceIn(60, 10_080)
                )
            )
        }
        DeviceAdminPolicyHelper.applyMaximumLockIfOwner(app, store.get())
        refreshHealth()
        showToast("تم تفعيل قفل مؤقت التهدئة المحمي ضد تغيير الساعة.")
    }

    private fun ruleToJson(r: KeywordRule): JSONObject = JSONObject().apply {
        put("id", r.id)
        put("keyword", r.keyword)
        put("matchMode", r.matchMode.name)
        put("scopeMode", r.scopeMode.name)
        put("targetApps", JSONArray(r.targetApps))
        put("targetDomains", JSONArray(r.targetDomains))
        put("exemptApps", JSONArray(r.exemptApps))
        put("exemptDomains", JSONArray(r.exemptDomains))
        put("enabled", r.enabled)
    }

    private fun ruleFromJson(o: JSONObject): KeywordRule? {
        val kw = o.optString("keyword").trim()
        if (kw.isEmpty()) return null
        fun arr(k: String): List<String> {
            val a = o.optJSONArray(k) ?: return emptyList()
            return List(a.length()) { a.optString(it) }.filter { it.isNotBlank() }
        }
        return KeywordRule(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            keyword = kw,
            matchMode = runCatching { KeywordMatchMode.valueOf(o.optString("matchMode")) }.getOrDefault(KeywordMatchMode.CONTAINS),
            scopeMode = runCatching { KeywordScopeMode.valueOf(o.optString("scopeMode")) }.getOrDefault(KeywordScopeMode.EVERYWHERE),
            targetApps = arr("targetApps"),
            targetDomains = arr("targetDomains"),
            exemptApps = arr("exemptApps"),
            exemptDomains = arr("exemptDomains"),
            enabled = o.optBoolean("enabled", true)
        )
    }

    fun newScheduleId(): String = UUID.randomUUID().toString()
}
