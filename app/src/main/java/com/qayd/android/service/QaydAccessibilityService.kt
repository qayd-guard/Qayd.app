package com.qayd.android.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import com.qayd.android.QaydApplication
import com.qayd.android.core.model.BlockLogEntry
import com.qayd.android.core.model.CompiledKeywordEngine
import com.qayd.android.core.model.DomainRules
import com.qayd.android.core.model.FocusEvaluator
import com.qayd.android.core.model.KeywordMatcher
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.receiver.QaydPackageReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.Locale

/**
 * Primary Filtering & Anti-Tamper Engine (v2.0.0 — DNS VPN removed per user request):
 * - Instant synchronous overlay BEFORE/WITH Back+Home on tamper attempts (zero debounce!).
 * - Full bounded tree scan (rootInActiveWindow + interactive popup windows) across ALL apps
 *   INCLUDING Settings, App Info, package installers, Play Store, Telegram, WhatsApp, browsers, etc.
 * - Precompiled O(n) Aho-Corasick CompiledKeywordEngine (rebuilt only when config reference changes!).
 * - Optional real-time blocking while typing in search/EditText fields (skips password fields).
 * - Monitors newly installed/removed apps & refreshes browser cache live.
 */
class QaydAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var overlay: QaydBlockOverlay
    private val packageReceiver = QaydPackageReceiver()

    @Volatile
    private var receiverRegistered = false

    @Volatile
    private var cachedBrowserPackages: Set<String> = emptySet()

    @Volatile
    private var cachedDefaultLauncher: String = ""

    @Volatile
    private var cachedDefaultSms: String = ""

    @Volatile
    private var cachedImePackages: Set<String> = emptySet()

    @Volatile
    private var lastForegroundAppPkg: String = ""

    // Precompiled immutable snapshots for zero-allocation event handling
    @Volatile
    private var lastConfigRef: QaydConfig? = null

    @Volatile
    private var compiledEngine: CompiledKeywordEngine? = null

    @Volatile
    private var cachedCustomDomains: Set<String> = emptySet()

    private var lastSafeSearchRedirectAt = 0L
    private var lastSafeSearchUrl = ""
    private var lastBlockAt = 0L
    private var lastBlockKey = ""
    private var lastTreeScanAt = 0L
    private var lastBrowserHost: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        instance = this

        overlay = QaydBlockOverlay(this) { goHome, redirectUrl ->
            if (goHome) {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
            if (!redirectUrl.isNullOrBlank()) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(redirectUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                }
            }
        }
        overlay.attach()

        refreshPackageCaches()
        registerPackageWatcher()
    }

    override fun onDestroy() {
        isConnected = false
        if (instance === this) instance = null
        if (receiverRegistered) {
            runCatching { unregisterReceiver(packageReceiver) }
            receiverRegistered = false
        }
        if (::overlay.isInitialized) {
            overlay.detach()
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() {
        // Keep active
    }

    fun requestPackageCacheRefresh() {
        refreshPackageCaches()
    }

    private fun ensureCompiled(cfg: QaydConfig): CompiledKeywordEngine {
        val currentRef = lastConfigRef
        val currentEngine = compiledEngine
        if (currentRef === cfg && currentEngine != null) return currentEngine
        val newEngine = CompiledKeywordEngine(cfg)
        cachedCustomDomains = cfg.blockedDomains.map { DomainRules.normalizeHost(it) }.toSet()
        compiledEngine = newEngine
        lastConfigRef = cfg
        return newEngine
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        val app = applicationContext as? QaydApplication ?: return
        val cfg = app.configStore.get()
        if (!cfg.protectionEnabled) return
        if (pkg == packageName) return

        // If overlay is already shown, keep swallowing touches and ignore background noise
        if (::overlay.isInitialized && overlay.isShowing()) {
            return
        }

        // Resolve real foreground app when events originate from an IME keyboard (e.g., Gboard suggestion strip)
        val isImeEvent = pkg in cachedImePackages || IME_PKG_REGEX.containsMatchIn(pkg)
        if (isImeEvent) {
            if (!cfg.blockWhileTyping) return
            if (event.isPassword || event.source?.isPassword == true) return
            val rootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
            val effectivePkg = rootPkg?.takeIf {
                it.isNotBlank() && it != packageName && it !in cachedImePackages && !IME_PKG_REGEX.containsMatchIn(it)
            } ?: lastForegroundAppPkg
            if (effectivePkg.isBlank() || effectivePkg == packageName || isProtectedCorePackage(effectivePkg)) return
            val imeText = collectEventOnlyText(event)
            if (imeText.length < 2) return
            val imeEngine = ensureCompiled(cfg)
            val imeHost = if (effectivePkg in DomainRules.SUPPORTED_BROWSER_MAP) lastBrowserHost else null
            val imeHit = imeEngine.findViolation(imeText, effectivePkg, imeHost)
            if (imeHit != null) {
                triggerBlockInstant(
                    app = app,
                    cfg = cfg,
                    pkg = effectivePkg,
                    category = "كلمة محظورة",
                    detail = if (imeHost != null) "كلمة مطابقة داخل $imeHost: «${imeHit.rule.keyword}»"
                    else "كلمة مطابقة داخل ${appLabel(effectivePkg)}: «${imeHit.rule.keyword}»",
                    goHome = effectivePkg !in DomainRules.SUPPORTED_BROWSER_MAP && effectivePkg !in DomainRules.SETTINGS_PACKAGES,
                    isTamper = false
                )
            }
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != "com.android.systemui") {
            lastForegroundAppPkg = pkg
        }

        val engine = ensureCompiled(cfg)

        // Check tamper guard FIRST on Settings / PackageInstaller / DeviceAdminAdd (NEVER skip!)
        val isTamperApp = pkg in DomainRules.SETTINGS_PACKAGES || pkg in DomainRules.PACKAGE_INSTALLER_PACKAGES
        val eventCls = event.className?.toString().orEmpty()
        if (isTamperApp || eventCls.contains("DeviceAdminAdd", ignoreCase = true)) {
            val tamperText = collectWindowAndEventText(event, maxNodes = 160, skipPasswords = true, forceFullScan = true)
            if (handleTamperGuard(app, cfg, pkg, eventCls, tamperText)) return

            // Fall through so user's KeywordRule rules (e.g. "private dns" / "كوكو") ALSO work in Settings!
            if (tamperText.length >= 2) {
                val settingsHit = engine.findViolation(tamperText, pkg, null)
                if (settingsHit != null) {
                    triggerBlockInstant(
                        app = app,
                        cfg = cfg,
                        pkg = pkg,
                        category = "كلمة محظورة (الإعدادات)",
                        detail = "كلمة مطابقة داخل ${appLabel(pkg)}: «${settingsHit.rule.keyword}»",
                        goHome = false,
                        isTamper = false
                    )
                    return
                }
            }
            return
        }

        // Always allow essential phone/contacts/SMS/launcher/systemui apps
        if (isProtectedCorePackage(pkg)) return

        // 2. Focus Mode (immediate countdown or scheduled windows)
        val focus = FocusEvaluator.evaluate(cfg, ClockGuard.nowEpochSec(), LocalDateTime.now())
        if (focus.active && pkg !in focus.allowedPackages) {
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "وضع التركيز",
                detail = "وضع التركيز نشط (${focus.reason}) — هذا التطبيق خارج القائمة المسموح بها مؤقتاً.",
                goHome = true,
                isTamper = false
            )
            return
        }

        // 3. Explicit Blocked Apps (includes auto-blocked newly installed apps)
        if (pkg in cfg.blockedApps) {
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "تطبيق محظور",
                detail = "التطبيق (${appLabel(pkg)}) موجود في قائمة التطبيقات المحظورة.",
                goHome = true,
                isTamper = false
            )
            return
        }

        // 4. TikTok App Blocking
        if (cfg.blockTikTok && pkg in DomainRules.TIKTOK_PACKAGES) {
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "حظر TikTok",
                detail = "تطبيق TikTok محظور في إعدادات قَيد.",
                goHome = true,
                isTamper = false
            )
            return
        }

        // 5. Unsupported Browser Blocking
        val isSupportedBrowser = pkg in DomainRules.SUPPORTED_BROWSER_MAP
        if (isSupportedBrowser && pkg !in cfg.allowedBrowsers) {
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "متصفح غير مسموح",
                detail = "المتصفح (${appLabel(pkg)}) غير مُدرج في قائمة المتصفحات المسموح بها.",
                goHome = true,
                isTamper = false
            )
            return
        }
        if (cfg.blockUnsupportedBrowsers && !isSupportedBrowser && pkg in cachedBrowserPackages) {
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "متصفح غير مدعوم",
                detail = "المتصفح (${appLabel(pkg)}) غير مدعوم. استخدم متصفحاً مدعوماً لضمان الحماية.",
                goHome = true,
                isTamper = false
            )
            return
        }

        // 6. Social-media Section Blockers
        if (handleSocialSectionBlockers(app, cfg, event, pkg)) return

        // 7. Browser URL Bar Inspection (Adult blocklist + custom domains + SafeSearch rewrite)
        var currentHost: String? = null
        val root = rootInActiveWindow
        // Inspect secondary split-screen / floating browser windows too so Split-Screen cannot bypass blocking!
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        for (w in activeWindows) {
            val wRoot = w.root ?: continue
            val wPkg = wRoot.packageName?.toString() ?: continue
            if (wPkg == packageName || wPkg == pkg) continue
            val wSpec = DomainRules.SUPPORTED_BROWSER_MAP[wPkg] ?: continue
            val wUrl = wSpec.urlBarViewIds.firstNotNullOfOrNull { id -> findTextByViewId(wRoot, id) } ?: continue
            val wHost = DomainRules.extractHost(wUrl)
            if (wHost != null) {
                val adultSet = if (cfg.blockAdultSites) app.blocklistUpdater.getDomains() else emptySet()
                if (DomainRules.isDomainBlocked(wHost, adultSet, cachedCustomDomains, cfg.blockAdultSites, cfg.blockTikTok)) {
                    triggerBlockInstant(app, cfg, wPkg, "موقع محظور (تقسيم شاشة)", "تم حظر النطاق: $wHost", goHome = false, isTamper = false)
                    return
                }
            }
            val wHit = engine.findViolation(wUrl, wPkg, wHost)
            if (wHit != null && cfg.blockWhileTyping) {
                triggerBlockInstant(app, cfg, wPkg, "كلمة محظورة (تقسيم شاشة)", "كلمة مطابقة: «${wHit.rule.keyword}»", goHome = false, isTamper = false)
                return
            }
        }
        if (isSupportedBrowser) {
            val browserSpec = DomainRules.SUPPORTED_BROWSER_MAP[pkg]
            val urlText = browserSpec?.urlBarViewIds?.firstNotNullOfOrNull { id ->
                findTextByViewId(root, id)
            } ?: event.source?.takeIf {
                val vid = it.viewIdResourceName.orEmpty()
                vid.contains("url_bar") || vid.contains("url_field") || vid.contains("omnibar")
            }?.text?.toString()

            if (!urlText.isNullOrBlank()) {
                currentHost = DomainRules.extractHost(urlText)
                lastBrowserHost = currentHost

                if (currentHost != null) {
                    val adultSet = if (cfg.blockAdultSites) app.blocklistUpdater.getDomains() else emptySet()
                    if (DomainRules.isDomainBlocked(
                            queryDomain = currentHost,
                            adultSet = adultSet,
                            customBlocked = cachedCustomDomains,
                            blockAdult = cfg.blockAdultSites,
                            blockTikTok = cfg.blockTikTok
                        )
                    ) {
                        triggerBlockInstant(
                            app = app,
                            cfg = cfg,
                            pkg = pkg,
                            category = "موقع محظور",
                            detail = "تم حظر النطاق: $currentHost",
                            goHome = false,
                            isTamper = false
                        )
                        return
                    }
                }

                // Also check the raw URL bar text against KeywordRules (catches "لاكوكو" typed directly into address bar!)
                val urlHit = engine.findViolation(urlText, pkg, currentHost)
                if (urlHit != null && (cfg.blockWhileTyping || event.source?.isFocused != true)) {
                    triggerBlockInstant(
                        app = app,
                        cfg = cfg,
                        pkg = pkg,
                        category = "كلمة محظورة",
                        detail = "كلمة مطابقة في الرابط/البحث: «${urlHit.rule.keyword}»",
                        goHome = false,
                        isTamper = false
                    )
                    return
                }

                val urlLower = urlText.lowercase(Locale.ROOT)
                if (cfg.blockYouTubeShorts && urlLower.contains("youtube.com/shorts")) {
                    triggerBlockInstant(app, cfg, pkg, "YouTube Shorts", "تم حظر مقاطع YouTube Shorts.", goHome = false, isTamper = false)
                    return
                }
                if (cfg.blockInstagramReels && urlLower.contains("instagram.com/reels")) {
                    triggerBlockInstant(app, cfg, pkg, "Instagram Reels", "تم حظر مقاطع Instagram Reels.", goHome = false, isTamper = false)
                    return
                }
                if (cfg.blockSnapchatStories && (urlLower.contains("snapchat.com/discover") || urlLower.contains("snapchat.com/spotlight"))) {
                    triggerBlockInstant(app, cfg, pkg, "Snapchat", "تم حظر قصص وأضواء Snapchat.", goHome = false, isTamper = false)
                    return
                }

                if (cfg.enforceSafeSearch) {
                    val safeUrl = DomainRules.enforceSafeSearchUrl(urlText)
                    if (safeUrl != null && shouldRedirectSafeSearch(safeUrl)) {
                        runCatching {
                            val redirect = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                                setPackage(pkg)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            startActivity(redirect)
                        }
                    }
                }
            } else {
                currentHost = lastBrowserHost
            }
        } else {
            lastBrowserHost = null
        }

        // 8. Universal Keyword & Image/Video Search Scanning (ALL apps + EditText typing!)
        val source = event.source
        if (source?.isPassword == true) return
        val isTextChanged = event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        val isFocusedEdit = source != null && source.isFocused &&
            (source.className?.toString()?.contains("EditText", ignoreCase = true) == true)
        if (!cfg.blockWhileTyping && (isTextChanged || isFocusedEdit)) return

        val forceFullScan = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            isTextChanged

        val text = collectWindowAndEventText(
            event = event,
            maxNodes = if (forceFullScan) 180 else 100,
            skipPasswords = true,
            forceFullScan = forceFullScan
        )
        if (text.length < 2) return

        // Image / Video search blocker (Arabic + multilingual)
        if (cfg.blockImageVideoSearch && (isSupportedBrowser || pkg == "com.google.android.googlequicksearchbox")) {
            val isTabClick = event.eventType in setOf(
                AccessibilityEvent.TYPE_VIEW_CLICKED,
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
                AccessibilityEvent.TYPE_VIEW_FOCUSED
            )
            val eventOnlyText = collectEventOnlyText(event)
            if ((isTabClick && eventOnlyText.length in 2..28 && DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn(eventOnlyText)) ||
                DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn(text)
            ) {
                triggerBlockInstant(
                    app = app,
                    cfg = cfg,
                    pkg = pkg,
                    category = "بحث صور/فيديو",
                    detail = "تم حظر البحث عن الصور والفيديوهات.",
                    goHome = false,
                    isTamper = false
                )
                return
            }
        }

        // Unified Aho-Corasick Keyword Rules check across ALL apps
        val hit = engine.findViolation(text, pkg, currentHost)
        if (hit != null) {
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "كلمة محظورة",
                detail = if (currentHost != null) "كلمة مطابقة داخل $currentHost: «${hit.rule.keyword}»"
                else "كلمة مطابقة داخل ${appLabel(pkg)}: «${hit.rule.keyword}»",
                goHome = !isSupportedBrowser,
                isTamper = false
            )
        }
    }

    private fun handleTamperGuard(
        app: QaydApplication,
        cfg: QaydConfig,
        pkg: String,
        cls: String,
        rawScreenText: String
    ): Boolean {
        val timerActive = ClockGuard.isUninstallProtectionActive(
            context = this,
            startedAtMs = cfg.uninstallProtectionStartedAtMs,
            expireAtMs = cfg.uninstallProtectionExpireAtMs,
            elapsedAtStartMs = cfg.uninstallProtectionElapsedAtStartMs,
            bootCountAtStart = cfg.uninstallProtectionBootCount,
            lastTrustedWallEpochSec = cfg.lastTrustedWallEpochSec
        )
        val uninstallLockActive = cfg.strictTamperLock && (app.accountabilityManager.isLockArmed() || timerActive)
        if (!uninstallLockActive) return false

        val norm = KeywordMatcher.normalizeText(rawScreenText)
        val targetsQayd = norm.contains("com.qayd.android") ||
            QAYD_AR_WORD_REGEX.containsMatchIn(norm) ||
            QAYD_EN_WORD_REGEX.containsMatchIn(norm)

        // 1. Package Installer / Uninstaller confirmation dialog targeting Qayd -> INSTANT kick!
        if (pkg in DomainRules.PACKAGE_INSTALLER_PACKAGES && targetsQayd) {
            blockTamperInstant(app, cfg, pkg, "تم منع إلغاء تثبيت تطبيق قَيد — اطلب إذن شريك الأمان من داخل التطبيق.")
            return true
        }

        // 2. DeviceAdminAdd deactivation screen targeting Qayd -> INSTANT kick!
        if (cls.contains("DeviceAdminAdd", ignoreCase = true) && targetsQayd) {
            blockTamperInstant(app, cfg, pkg, "تم منع تعطيل صلاحية مدير الجهاز لتطبيق قَيد.")
            return true
        }

        // 3. Settings screens targeting Qayd's App Info / Accessibility / Force Stop / Uninstall / Storage
        if (pkg in DomainRules.SETTINGS_PACKAGES) {
            val isTopLevelHome = cls.endsWith("Settings") && !cls.contains("SubSettings") && !cls.contains("Details")
            if (!isTopLevelHome && targetsQayd) {
                val dangerCue = norm.contains("الغاء التثبيت") || norm.contains("uninstall") ||
                    norm.contains("ايقاف اجباري") || norm.contains("force stop") ||
                    norm.contains("مسح البيانات") || norm.contains("clear data") ||
                    norm.contains("مسح التخزين") || norm.contains("clear storage") ||
                    norm.contains("تعطيل") || norm.contains("disable") ||
                    norm.contains("حذف") || norm.contains("delete") ||
                    norm.contains("امكانيه الوصول") || norm.contains("accessibility") ||
                    norm.contains("تسهيل الاستخدام") || norm.contains("معلومات التطبيق") ||
                    norm.contains("app info") || norm.contains("استخدام قيد") ||
                    norm.contains("use qayd") || norm.contains("turn off") ||
                    cls.contains("InstalledAppDetails", ignoreCase = true) ||
                    cls.contains("AppInfo", ignoreCase = true) ||
                    cls.contains("ToggleAccessibilityService", ignoreCase = true) ||
                    cls.contains("AccessibilityService", ignoreCase = true)
                if (dangerCue) {
                    blockTamperInstant(
                        app, cfg, pkg,
                        "الحماية القصوى مفعّلة — استخدم شريك الأمان من داخل قَيد لتعديل الحماية أو الحذف."
                    )
                    return true
                }
            }

            // 4. Date & Time guard whenever a Time Delay / Uninstall timer is running
            val anyTimer = app.configStore.pending.value.isNotEmpty() || timerActive
            if (anyTimer && (cls.contains("DateTime", ignoreCase = true) || norm.contains("تعيين الوقت") || norm.contains("set time"))) {
                blockTamperInstant(app, cfg, pkg, "لا يمكن تعديل الساعة أثناء سريان مؤقت الحماية أو التهدئة.")
                return true
            }
        }
        return false
    }

    private fun blockTamperInstant(app: QaydApplication, cfg: QaydConfig, pkg: String, reason: String) {
        // Show opaque touch-swallowing overlay SYNCHRONOUSLY FIRST (prevents tapping OK/Uninstall!)
        // Then kick out with Back + Home immediately!
        triggerBlockInstant(
            app = app,
            cfg = cfg,
            pkg = pkg,
            category = "حماية ضد العبث",
            detail = reason,
            goHome = true,
            isTamper = true
        )
        scope.launch { app.accountabilityManager.sendTamperAlert(reason) }
    }

    private fun handleSocialSectionBlockers(
        app: QaydApplication,
        cfg: QaydConfig,
        event: AccessibilityEvent,
        pkg: String
    ): Boolean {
        val viewId = event.source?.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
        val cls = event.className?.toString().orEmpty()
        val label = collectEventOnlyText(event).trim().lowercase(Locale.ROOT)

        if (cfg.blockYouTubeShorts && pkg in DomainRules.YOUTUBE_PACKAGES) {
            if (viewId.contains("reel_player") || viewId.contains("shorts") ||
                label == "shorts" || label == "شورتس"
            ) {
                triggerBlockInstant(app, cfg, pkg, "YouTube Shorts", "تم حظر مقاطع YouTube Shorts.", goHome = false, isTamper = false)
                return true
            }
        }
        if (pkg in DomainRules.INSTAGRAM_PACKAGES) {
            if (cfg.blockInstagramReels && (viewId.contains(":id/reel_recycler") || viewId.contains("clips_tab"))) {
                triggerBlockInstant(app, cfg, pkg, "Instagram Reels", "تم حظر مقاطع Instagram Reels.", goHome = false, isTamper = false)
                return true
            }
            if (cfg.blockInstagramSearch && (viewId.contains("search_tab") || label in DomainRules.SEARCH_TAB_LABELS)) {
                triggerBlockInstant(app, cfg, pkg, "بحث Instagram", "تم حظر قسم البحث والاستكشاف في Instagram.", goHome = false, isTamper = false)
                return true
            }
        }
        if (cfg.blockFacebookReels && pkg in DomainRules.FACEBOOK_PACKAGES) {
            if (viewId.contains(":id/reel_recycler") || label == "reels" || label == "ريلز") {
                triggerBlockInstant(app, cfg, pkg, "Facebook Reels", "تم حظر مقاطع Facebook Reels.", goHome = false, isTamper = false)
                return true
            }
        }
        if (cfg.blockSnapchatStories && pkg in DomainRules.SNAPCHAT_PACKAGES) {
            if (viewId.contains("ngs_spotlight_icon_container") || viewId.contains("ngs_community_icon_container")) {
                triggerBlockInstant(app, cfg, pkg, "Snapchat", "تم حظر قصص وأضواء Snapchat.", goHome = false, isTamper = false)
                return true
            }
        }
        if (cfg.blockWhatsAppChannels && pkg in DomainRules.WHATSAPP_PACKAGES) {
            if (cls.contains("NewsletterDirectoryCategoriesActivity", ignoreCase = true) ||
                cls.contains("Newsletter", ignoreCase = true)
            ) {
                triggerBlockInstant(app, cfg, pkg, "قنوات واتساب", "تم حظر قسم قنوات واتساب.", goHome = false, isTamper = false)
                return true
            }
        }
        if (cfg.blockTelegramSearch && DomainRules.TELEGRAM_REGEX.containsMatchIn(pkg)) {
            if (cls.contains("EditText", ignoreCase = true) && label in DomainRules.SEARCH_TAB_LABELS) {
                triggerBlockInstant(app, cfg, pkg, "بحث تيليجرام", "تم حظر البحث العام داخل تيليجرام.", goHome = false, isTamper = false)
                return true
            }
        }
        return false
    }

    private fun triggerBlockInstant(
        app: QaydApplication,
        cfg: QaydConfig,
        pkg: String,
        category: String,
        detail: String,
        goHome: Boolean,
        isTamper: Boolean
    ) {
        val now = System.currentTimeMillis()
        val key = "$pkg|$category"
        // NEVER debounce tamper-guard blocks!
        if (!isTamper && key == lastBlockKey && now - lastBlockAt < 650L) return
        lastBlockKey = key
        lastBlockAt = now

        // 1. Show touch-swallowing opaque overlay FIRST (synchronously in ~1 frame!)
        if (cfg.showBlockScreen && ::overlay.isInitialized) {
            overlay.show(
                category = category,
                reasonDetail = detail,
                motivationalQuote = cfg.motivationalMessage,
                countdownSeconds = if (isTamper) cfg.blockScreenCountdownSeconds.coerceAtLeast(2) else cfg.blockScreenCountdownSeconds,
                goHomeOnDismiss = goHome,
                redirectUrl = cfg.redirectUrlOnBlock
            )
        }

        // 2. Immediately navigate back (and Home on tamper / non-browser blocks)
        performGlobalAction(GLOBAL_ACTION_BACK)
        if (isTamper || (goHome && !cfg.showBlockScreen)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

        // 3. Log & optional tamper alert asynchronously (ZERO UI lag!)
        val label = appLabel(pkg)
        scope.launch {
            app.configStore.appendLog(
                BlockLogEntry(
                    timestampEpochSec = ClockGuard.nowEpochSec(),
                    packageName = pkg,
                    appName = label,
                    category = category,
                    detail = detail
                )
            )
            if (!isTamper) {
                app.accountabilityManager.recordBlockAndMaybeAlert(category)
            }
        }
    }

    private fun shouldRedirectSafeSearch(url: String): Boolean {
        val now = System.currentTimeMillis()
        if (url == lastSafeSearchUrl && now - lastSafeSearchRedirectAt < 3500L) return false
        lastSafeSearchUrl = url
        lastSafeSearchRedirectAt = now
        return true
    }

    private fun collectEventOnlyText(event: AccessibilityEvent): String {
        if (event.isPassword || event.source?.isPassword == true) return ""
        val sb = StringBuilder()
        event.text?.forEach { if (!it.isNullOrBlank()) sb.append(it).append(' ') }
        event.contentDescription?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
        event.source?.let { src ->
            src.text?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
            src.contentDescription?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
        }
        return sb.toString().trim()
    }

    /**
     * Collects text from the event AND traverses active window + interactive popup windows
     * using a fast bounded BFS (skips password fields, caps node count & chars to stay <1–2ms!).
     */
    private fun collectWindowAndEventText(
        event: AccessibilityEvent,
        maxNodes: Int,
        skipPasswords: Boolean,
        forceFullScan: Boolean
    ): String {
        val sb = StringBuilder(512)
        val eventPart = collectEventOnlyText(event)
        if (eventPart.isNotEmpty()) sb.append(eventPart).append(' ')

        val now = System.currentTimeMillis()
        if (!forceFullScan && now - lastTreeScanAt < 55L) {
            return sb.toString().trim()
        }
        lastTreeScanAt = now

        val roots = ArrayList<AccessibilityNodeInfo>(3)
        rootInActiveWindow?.let { roots.add(it) }
        if (forceFullScan || (runCatching { windows?.size ?: 0 }.getOrDefault(0) > 1)) {
            runCatching {
                windows?.forEach { w ->
                    val r = w.root
                    if (r != null && r.packageName?.toString() != packageName && r !in roots) {
                        roots.add(r)
                    }
                }
            }
        }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach { queue.addLast(it) }
        var visited = 0

        while (queue.isNotEmpty() && visited < maxNodes && sb.length < 4096) {
            val node = queue.removeFirst()
            visited++
            if (skipPasswords && node.isPassword) continue
            node.text?.let {
                if (it.isNotBlank()) sb.append(it).append(' ')
            }
            node.contentDescription?.let {
                if (it.isNotBlank()) sb.append(it).append(' ')
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                if (visited + queue.size < maxNodes) {
                    queue.addLast(child)
                }
            }
        }
        return sb.toString().trim()
    }

    private fun findTextByViewId(root: AccessibilityNodeInfo?, viewId: String): String? {
        root ?: return null
        val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(viewId) }.getOrNull()
        return nodes?.firstOrNull()?.text?.toString()?.takeIf { it.isNotBlank() }
    }

    private fun isProtectedCorePackage(pkg: String): Boolean {
        if (pkg in DomainRules.PROTECTED_SYSTEM_PACKAGES) return true
        if (pkg == cachedDefaultLauncher || pkg == cachedDefaultSms) return true
        return false
    }

    private fun refreshPackageCaches() {
        cachedDefaultLauncher = runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName.orEmpty()
        }.getOrDefault("")
        cachedDefaultSms = runCatching {
            Telephony.Sms.getDefaultSmsPackage(this).orEmpty()
        }.getOrDefault("")
        cachedImePackages = runCatching {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.mapNotNull { it.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        cachedBrowserPackages = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PackageManager.MATCH_ALL
            } else {
                PackageManager.MATCH_DEFAULT_ONLY
            }
            packageManager.queryIntentActivities(intent, flags)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private fun registerPackageWatcher() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(packageReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(packageReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    private fun appLabel(pkg: String): String = runCatching {
        val ai = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(ai).toString()
    }.getOrDefault(pkg)

    companion object {
        private val QAYD_AR_WORD_REGEX = Regex("""(?<![\p{L}])قيد(?![\p{L}])""")
        private val QAYD_EN_WORD_REGEX = Regex("""(?<![\p{L}])qayd(?![\p{L}])""")
        private val IME_PKG_REGEX = Regex("""inputmethod|honeyboard|swiftkey|latinime|gboard|keyboard""", RegexOption.IGNORE_CASE)

        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var instance: QaydAccessibilityService? = null
            private set
    }
}
