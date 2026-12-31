package com.qayd.android.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Browser
import android.provider.Telephony
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import com.qayd.android.QaydApplication
import com.qayd.android.core.model.BlockLogEntry
import com.qayd.android.core.model.BrowserSpec
import com.qayd.android.core.model.CompiledKeywordEngine
import com.qayd.android.core.model.DomainRules
import com.qayd.android.core.model.FocusEvaluator
import com.qayd.android.core.model.InAppBrowserDetector
import com.qayd.android.core.model.KeywordMatcher
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.model.TelegramSearchDetector
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.SelfUpdateGuard
import com.qayd.android.receiver.QaydPackageReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.Locale

private sealed class BlockRecovery {
    data class GoHome(val redirectUrl: String? = null) : BlockRecovery()
    data class RedirectBrowserTab(val browserPkg: String, val targetUrl: String) : BlockRecovery()
    data class BackWithLoopGuard(
        val pkg: String,
        val isBrowser: Boolean,
        val fallbackUrl: String?,
        val signature: String,
        val closeViewId: String? = null
    ) : BlockRecovery()
    data class CloseTelegramSearch(val pkg: String) : BlockRecovery()
}

/**
 * Primary Filtering & Anti-Tamper Engine (v2.2.0):
 * - Ultra-fast anti-uninstall / Settings tamper guard using native findAccessibilityNodeInfosByText
 *   BEFORE any BFS traversal (instant 0ms opaque overlay + Back + Home + backup Home).
 * - Rock-solid browser URL extraction across ALL 14 supported browsers (known viewIds + smart
 *   toolbar fallback + split-screen window scan + invisible bidi char cleanup).
 * - Loop-proof block dismissal:
 *     * Image/Video search redirects the browser tab straight back to the "All" web results URL.
 *     * Domains & keywords step back once after hiding the overlay; if the exact same offending
 *       page re-triggers within 3 seconds, the tab is automatically redirected to a safe URL!
 * - Accurate Video & Image search blocking (URL params + paths + tab click/selected + result cues).
 * - Accurate Telegram Global Search blocking (allows local in-chat message search when distinguishable).
 * - Strengthened YouTube Shorts, Instagram Reels & Search, Facebook Reels, TikTok,
 *   Snapchat Stories/Spotlight, and WhatsApp Channels blocking.
 */
class QaydAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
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

    @Volatile
    private var lastConfigRef: QaydConfig? = null

    @Volatile
    private var compiledEngine: CompiledKeywordEngine? = null

    @Volatile
    private var cachedCustomDomains: Set<String> = emptySet()

    private var lastSafeSearchRedirectAt = 0L
    private var lastSafeSearchUrl = ""
    private var lastTabRedirectAt = 0L
    private var lastTabRedirectUrl = ""
    private var lastBlockAt = 0L
    private var lastBlockKey = ""
    private var lastTreeScanAt = 0L
    private var lastInAppBrowserScanAt = 0L
    private var lastTelegramSearchScanAt = 0L
    private var lastActivityPkg: String = ""
    private var lastActivityClass: String = ""
    private var lastBrowserPkg: String? = null
    private var lastBrowserHost: String? = null
    private var lastBrowserUrl: String? = null

    // Loop-prevention state
    private var activeRecovery: BlockRecovery = BlockRecovery.GoHome()
    private var lastDismissedSig: String = ""
    private var lastDismissedAtMs: Long = 0L
    private var sameBlockStreak: Int = 0
    private var ignoreEventsUntilMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        instance = this

        overlay = QaydBlockOverlay(this) {
            executeRecoveryOnDismiss()
        }
        overlay.attach()

        refreshPackageCaches()
        registerPackageWatcher()
    }

    override fun onDestroy() {
        isConnected = false
        if (instance === this) instance = null
        mainHandler.removeCallbacksAndMessages(null)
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

        if (::overlay.isInitialized && overlay.isShowing()) {
            return
        }

        // Brief grace window right after dismissing with Back so the departing frame doesn't re-fire
        // NOTE: NEVER let this grace window skip explicit blocked apps, TikTok, Focus, or tamper guard!
        val nowMs = System.currentTimeMillis()
        val isTamperApp = pkg in DomainRules.SETTINGS_PACKAGES || pkg in DomainRules.PACKAGE_INSTALLER_PACKAGES
        val isHardBlockedApp = !isProtectedCorePackage(pkg) && (
            pkg in cfg.blockedApps ||
                (cfg.blockTikTok && pkg in DomainRules.TIKTOK_PACKAGES) ||
                (cfg.blockUnsupportedBrowsers && pkg !in DomainRules.SUPPORTED_BROWSER_MAP && pkg in cachedBrowserPackages) ||
                (pkg in DomainRules.SUPPORTED_BROWSER_MAP && pkg !in cfg.allowedBrowsers)
            )
        val inGraceWindow = !isTamperApp && !isHardBlockedApp && nowMs < ignoreEventsUntilMs

        // Resolve real foreground app when events originate from an IME keyboard
        val isImeEvent = pkg in cachedImePackages || IME_PKG_REGEX.containsMatchIn(pkg)
        if (isImeEvent) {
            val rootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
            val effectivePkg = rootPkg?.takeIf {
                it.isNotBlank() && it != packageName && it !in cachedImePackages && !IME_PKG_REGEX.containsMatchIn(it)
            } ?: lastForegroundAppPkg
            if (effectivePkg.isBlank() || effectivePkg == packageName || isProtectedCorePackage(effectivePkg)) return
            if (effectivePkg in cfg.blockedApps) {
                triggerBlockInstant(
                    app = app,
                    cfg = cfg,
                    pkg = effectivePkg,
                    category = "تطبيق محظور",
                    detail = "التطبيق (${appLabel(effectivePkg)}) موجود في قائمة التطبيقات المحظورة.",
                    recovery = BlockRecovery.GoHome(),
                    isTamper = false
                )
                return
            }
            if (inGraceWindow || !cfg.blockWhileTyping) return
            if (event.isPassword || event.source?.isPassword == true) return
            val imeText = collectEventOnlyText(event)
            if (imeText.length < 2) return
            val imeEngine = ensureCompiled(cfg)
            val imeHost = if (effectivePkg in DomainRules.SUPPORTED_BROWSER_MAP && effectivePkg == lastBrowserPkg) lastBrowserHost else null
            val imeHit = imeEngine.findViolation(imeText, effectivePkg, imeHost)
            if (imeHit != null) {
                val safeUrl = safeFallbackUrl(cfg)
                triggerBlockInstant(
                    app = app,
                    cfg = cfg,
                    pkg = effectivePkg,
                    category = "كلمة محظورة",
                    detail = if (imeHost != null) "كلمة مطابقة داخل $imeHost: «${imeHit.rule.keyword}»"
                    else "كلمة مطابقة داخل ${appLabel(effectivePkg)}: «${imeHit.rule.keyword}»",
                    recovery = if (effectivePkg in DomainRules.SUPPORTED_BROWSER_MAP) {
                        BlockRecovery.BackWithLoopGuard(effectivePkg, true, safeUrl, "kw|$effectivePkg|${imeHit.rule.id}")
                    } else {
                        BlockRecovery.BackWithLoopGuard(effectivePkg, false, null, "kw|$effectivePkg|${imeHit.rule.id}")
                    },
                    isTamper = false
                )
            }
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != "com.android.systemui") {
            val stateCls = event.className?.toString().orEmpty()
            if (lastForegroundAppPkg != pkg) {
                lastForegroundAppPkg = pkg
                lastActivityPkg = pkg
                lastActivityClass = stateCls
                if (pkg !in DomainRules.SUPPORTED_BROWSER_MAP) {
                    lastBrowserPkg = null
                    lastBrowserHost = null
                    lastBrowserUrl = null
                }
            } else if (stateCls.isNotBlank()) {
                lastActivityPkg = pkg
                lastActivityClass = stateCls
            }
        }

        if (inGraceWindow) return

        // 1. ULTRA-FAST Tamper Guard on Settings / PackageInstaller / DeviceAdminAdd / Launcher uninstall dialog
        //    Runs BEFORE ensureCompiled(cfg) so config rebuilds never add even 1ms of delay!
        val eventCls = event.className?.toString().orEmpty()
        val isLauncherDialog = pkg == cachedDefaultLauncher && (
            eventCls.contains("Dialog", ignoreCase = true) ||
                eventCls.contains("Popup", ignoreCase = true) ||
                eventCls.contains("Alert", ignoreCase = true)
            )
        if (isTamperApp || eventCls.contains("DeviceAdminAdd", ignoreCase = true) || isLauncherDialog) {
            if (handleTamperGuardFast(app, cfg, pkg, event, eventCls, isLauncherDialog)) return
            if (isLauncherDialog) return

            // Fall through so user's KeywordRule rules (e.g. "private dns" / "كوكو") ALSO work in Settings!
            val settingsEngine = ensureCompiled(cfg)
            val tamperText = collectWindowAndEventText(event, maxNodes = 120, skipPasswords = true, forceFullScan = true)
            if (tamperText.length >= 2) {
                val settingsHit = settingsEngine.findViolation(tamperText, pkg, null)
                if (settingsHit != null) {
                    triggerBlockInstant(
                        app = app,
                        cfg = cfg,
                        pkg = pkg,
                        category = "كلمة محظورة (الإعدادات)",
                        detail = "كلمة مطابقة داخل ${appLabel(pkg)}: «${settingsHit.rule.keyword}»",
                        recovery = BlockRecovery.BackWithLoopGuard(pkg, false, null, "kw|$pkg|${settingsHit.rule.id}"),
                        isTamper = false
                    )
                }
            }
            return
        }

        val engine = ensureCompiled(cfg)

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
                recovery = BlockRecovery.GoHome(),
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
                recovery = BlockRecovery.GoHome(),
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
                recovery = BlockRecovery.GoHome(),
                isTamper = false
            )
            return
        }

        // 5. Supported / Unsupported Browser Blocking
        val isSupportedBrowser = pkg in DomainRules.SUPPORTED_BROWSER_MAP
        if (isSupportedBrowser && pkg !in cfg.allowedBrowsers) {
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "متصفح غير مسموح",
                detail = "المتصفح (${appLabel(pkg)}) غير مُدرج في قائمة المتصفحات المسموح بها.",
                recovery = BlockRecovery.GoHome(),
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
                detail = "المتصفح (${appLabel(pkg)}) غير مدعوم. استخدم أحد المتصفحات المدعومة لضمان الحماية.",
                recovery = BlockRecovery.GoHome(),
                isTamper = false
            )
            return
        }

        // 5b. Dedicated Strict In-App Browser Blocking (separated from blockUnsupportedBrowsers!)
        //     Blocks BOTH Custom Tabs inside supported browsers (Chrome, DuckDuckGo, Firefox, etc.)
        //     AND embedded WebViews / native in-app browser activities inside Telegram, Tabby, IG, etc.
        if (cfg.blockInAppBrowsers) {
            if (isSupportedBrowser) {
                if (handleSupportedBrowserCustomTab(app, cfg, event, pkg, eventCls)) return
            } else if (pkg !in cachedBrowserPackages) {
                if (handleEmbeddedInAppBrowser(app, cfg, event, pkg, eventCls)) return
            }
        }

        // 6. Inspect secondary split-screen / floating browser windows so Split-Screen cannot bypass blocking!
        val safeUrl = safeFallbackUrl(cfg)
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        for (w in activeWindows) {
            val wRoot = w.root ?: continue
            val wPkg = wRoot.packageName?.toString() ?: continue
            if (wPkg == packageName || wPkg == pkg) continue
            val wSpec = DomainRules.SUPPORTED_BROWSER_MAP[wPkg] ?: continue
            val wUrl = extractBrowserUrl(wRoot, wSpec, null) ?: continue
            val wHost = DomainRules.extractHost(wUrl)
            if (wHost != null) {
                val adultSet = if (cfg.blockAdultSites) app.blocklistUpdater.getDomains() else emptySet()
                if (DomainRules.isDomainBlocked(wHost, adultSet, cachedCustomDomains, cfg.blockAdultSites, cfg.blockTikTok)) {
                    triggerBlockInstant(
                        app, cfg, wPkg, "موقع محظور (تقسيم شاشة)", "تم حظر النطاق: $wHost",
                        recovery = BlockRecovery.RedirectBrowserTab(wPkg, safeUrl),
                        isTamper = false
                    )
                    return
                }
            }
            if (cfg.blockImageVideoSearch && DomainRules.isImageOrVideoSearchUrl(wUrl)) {
                val allUrl = DomainRules.stripImageVideoSearchUrl(wUrl) ?: safeUrl
                triggerBlockInstant(
                    app, cfg, wPkg, "بحث صور/فيديو", "تم حظر البحث عن الصور والفيديوهات.",
                    recovery = BlockRecovery.RedirectBrowserTab(wPkg, allUrl),
                    isTamper = false
                )
                return
            }
            val wHit = engine.findViolation(wUrl, wPkg, wHost)
            if (wHit != null && cfg.blockWhileTyping) {
                triggerBlockInstant(
                    app, cfg, wPkg, "كلمة محظورة (تقسيم شاشة)", "كلمة مطابقة: «${wHit.rule.keyword}»",
                    recovery = BlockRecovery.RedirectBrowserTab(wPkg, safeUrl),
                    isTamper = false
                )
                return
            }
        }

        // 7. Social-media Section Blockers (including Telegram global search!)
        if (handleSocialSectionBlockers(app, cfg, event, pkg)) return

        // 8. Browser URL Bar Inspection (Adult blocklist + custom domains + Image/Video URLs + SafeSearch rewrite)
        var currentHost: String? = null
        val browserRoot = if (isSupportedBrowser) findRootForPackage(pkg) else null
        if (isSupportedBrowser) {
            val browserSpec = DomainRules.SUPPORTED_BROWSER_MAP[pkg]!!
            val urlText = extractBrowserUrl(browserRoot, browserSpec, event)

            if (!urlText.isNullOrBlank()) {
                val cleanedUrl = DomainRules.cleanUrlText(urlText)
                currentHost = DomainRules.extractHost(cleanedUrl)
                lastBrowserPkg = pkg
                lastBrowserUrl = cleanedUrl
                if (currentHost != null) {
                    lastBrowserHost = currentHost
                }

                // 8a. Domain block check (adult + custom + TikTok domains)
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
                        val normHost = DomainRules.normalizeHost(currentHost)
                        // Redirect directly to a safe URL on domain block so pressing "العودة" NEVER loops
                        // through http->https or m.->www. redirect hops!
                        triggerBlockInstant(
                            app = app,
                            cfg = cfg,
                            pkg = pkg,
                            category = "موقع محظور",
                            detail = "تم حظر النطاق: $normHost",
                            recovery = BlockRecovery.RedirectBrowserTab(pkg, safeUrl),
                            isTamper = false
                        )
                        return
                    }
                }

                // 8b. Image / Video Search URL check (strips back to "All" web results tab immediately!)
                if (cfg.blockImageVideoSearch && DomainRules.isImageOrVideoSearchUrl(cleanedUrl)) {
                    val allResultsUrl = DomainRules.stripImageVideoSearchUrl(cleanedUrl) ?: safeUrl
                    val isVideo = VIDEO_URL_CUE_REGEX.containsMatchIn(cleanedUrl)
                    triggerBlockInstant(
                        app = app,
                        cfg = cfg,
                        pkg = pkg,
                        category = if (isVideo) "بحث فيديو" else "بحث صور/فيديو",
                        detail = if (isVideo) "تم حظر البحث عن الفيديوهات — سيتم إرجاعك لتبويب «الكل»."
                        else "تم حظر البحث عن الصور والفيديوهات — سيتم إرجاعك لتبويب «الكل».",
                        recovery = BlockRecovery.RedirectBrowserTab(pkg, allResultsUrl),
                        isTamper = false
                    )
                    return
                }

                // 8c. Raw URL bar text against KeywordRules (catches "لاكوكو" typed directly into address bar!)
                val urlHit = engine.findViolation(cleanedUrl, pkg, currentHost)
                if (urlHit != null && (cfg.blockWhileTyping || event.source?.isFocused != true)) {
                    val sig = "kw_url|$pkg|${urlHit.rule.id}"
                    triggerBlockInstant(
                        app = app,
                        cfg = cfg,
                        pkg = pkg,
                        category = "كلمة محظورة",
                        detail = "كلمة مطابقة في الرابط/البحث: «${urlHit.rule.keyword}»",
                        recovery = if (isLoopRepeat(sig)) {
                            BlockRecovery.RedirectBrowserTab(pkg, safeUrl)
                        } else {
                            BlockRecovery.BackWithLoopGuard(pkg, isBrowser = true, fallbackUrl = safeUrl, signature = sig)
                        },
                        isTamper = false
                    )
                    return
                }

                // 8d. Social video URLs inside browsers
                val urlLower = cleanedUrl.lowercase(Locale.ROOT)
                if (cfg.blockYouTubeShorts && urlLower.contains("youtube.com/shorts")) {
                    triggerBlockInstant(
                        app, cfg, pkg, "YouTube Shorts", "تم حظر مقاطع YouTube Shorts.",
                        recovery = BlockRecovery.RedirectBrowserTab(pkg, "https://m.youtube.com/"),
                        isTamper = false
                    )
                    return
                }
                if (cfg.blockInstagramReels && (urlLower.contains("instagram.com/reels") || urlLower.contains("instagram.com/reel/"))) {
                    triggerBlockInstant(
                        app, cfg, pkg, "Instagram Reels", "تم حظر مقاطع Instagram Reels.",
                        recovery = BlockRecovery.RedirectBrowserTab(pkg, "https://www.instagram.com/"),
                        isTamper = false
                    )
                    return
                }
                if (cfg.blockInstagramSearch && urlLower.contains("instagram.com/explore")) {
                    triggerBlockInstant(
                        app, cfg, pkg, "بحث Instagram", "تم حظر قسم البحث والاستكشاف في Instagram.",
                        recovery = BlockRecovery.RedirectBrowserTab(pkg, "https://www.instagram.com/"),
                        isTamper = false
                    )
                    return
                }
                if (cfg.blockFacebookReels && (urlLower.contains("facebook.com/reel") || urlLower.contains("facebook.com/reels"))) {
                    triggerBlockInstant(
                        app, cfg, pkg, "Facebook Reels", "تم حظر مقاطع Facebook Reels.",
                        recovery = BlockRecovery.RedirectBrowserTab(pkg, "https://m.facebook.com/"),
                        isTamper = false
                    )
                    return
                }
                if (cfg.blockSnapchatStories && (
                        urlLower.contains("snapchat.com/discover") ||
                            urlLower.contains("snapchat.com/spotlight") ||
                            urlLower.contains("snapchat.com/stories")
                        )
                ) {
                    triggerBlockInstant(
                        app, cfg, pkg, "Snapchat", "تم حظر قصص وأضواء Snapchat.",
                        recovery = BlockRecovery.RedirectBrowserTab(pkg, safeUrl),
                        isTamper = false
                    )
                    return
                }

                // 8e. SafeSearch enforcement (supports regional Google & Yahoo domains too!)
                if (cfg.enforceSafeSearch) {
                    val safeRedirect = DomainRules.enforceSafeSearchUrl(cleanedUrl)
                    if (safeRedirect != null && shouldRedirectSafeSearch(safeRedirect)) {
                        redirectBrowserTab(pkg, safeRedirect)
                    }
                }
            } else {
                // Only reuse cached host if staying inside the exact same browser package
                currentHost = if (lastBrowserPkg == pkg) lastBrowserHost else null
            }
        } else {
            lastBrowserPkg = null
            lastBrowserHost = null
            lastBrowserUrl = null
        }

        // 9. Universal Keyword & Image/Video Search Scanning (ALL apps + EditText typing!)
        val source = event.source
        if (source?.isPassword == true) return
        val isTextChanged = event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        val isFocusedEdit = source != null && source.isFocused &&
            (source.className?.toString()?.contains("EditText", ignoreCase = true) == true)
        if (!cfg.blockWhileTyping && (isTextChanged || isFocusedEdit)) return

        val forceFullScan = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_SELECTED ||
            isTextChanged

        // Image / Video search tab click / selection / focus check BEFORE expensive BFS!
        val isSearchSurface = isSupportedBrowser || pkg == "com.google.android.googlequicksearchbox"
        if (cfg.blockImageVideoSearch && isSearchSurface) {
            val isTabInteract = event.eventType in setOf(
                AccessibilityEvent.TYPE_VIEW_CLICKED,
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
                AccessibilityEvent.TYPE_VIEW_FOCUSED,
                AccessibilityEvent.TYPE_VIEW_SELECTED
            )
            val eventOnlyText = collectEventOnlyText(event).ifBlank {
                if (isTabInteract) collectShallowSourceText(event.source) else ""
            }
            if (isTabInteract && eventOnlyText.length in 2..80 && DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn(eventOnlyText)) {
                val strippedAllUrl = if (isSupportedBrowser && lastBrowserPkg == pkg) {
                    lastBrowserUrl?.let { DomainRules.stripImageVideoSearchUrl(it) }
                } else null
                val recovery = when {
                    strippedAllUrl != null -> BlockRecovery.RedirectBrowserTab(pkg, strippedAllUrl)
                    isSupportedBrowser -> BlockRecovery.BackWithLoopGuard(pkg, true, safeUrl, "imgvid_tab|$pkg|$eventOnlyText")
                    else -> BlockRecovery.BackWithLoopGuard(pkg, false, null, "imgvid_tab|$pkg")
                }
                val isVidLabel = VIDEO_LABEL_REGEX.containsMatchIn(eventOnlyText)
                triggerBlockInstant(
                    app = app,
                    cfg = cfg,
                    pkg = pkg,
                    category = if (isVidLabel) "بحث فيديو" else "بحث صور/فيديو",
                    detail = if (isVidLabel) "تم حظر البحث عن الفيديوهات." else "تم حظر البحث عن الصور والفيديوهات.",
                    recovery = recovery,
                    isTamper = false
                )
                return
            }
        }

        val text = collectWindowAndEventText(
            event = event,
            maxNodes = if (forceFullScan) 160 else 90,
            skipPasswords = true,
            forceFullScan = forceFullScan
        )
        if (text.length < 2) return

        // Image / Video search page content cues
        if (cfg.blockImageVideoSearch && isSearchSurface && DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn(text)) {
            val strippedAllUrl = if (isSupportedBrowser && lastBrowserPkg == pkg) {
                lastBrowserUrl?.let { DomainRules.stripImageVideoSearchUrl(it) }
            } else null
            val sig = "imgvid_res|$pkg"
            val recovery = when {
                strippedAllUrl != null -> BlockRecovery.RedirectBrowserTab(pkg, strippedAllUrl)
                isSupportedBrowser && isLoopRepeat(sig) -> BlockRecovery.RedirectBrowserTab(pkg, safeUrl)
                isSupportedBrowser -> BlockRecovery.BackWithLoopGuard(pkg, true, safeUrl, sig)
                else -> BlockRecovery.BackWithLoopGuard(pkg, false, null, sig)
            }
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "بحث صور/فيديو",
                detail = "تم حظر البحث عن الصور والفيديوهات.",
                recovery = recovery,
                isTamper = false
            )
            return
        }

        // Unified Aho-Corasick Keyword Rules check across ALL apps
        val hit = engine.findViolation(text, pkg, currentHost)
        if (hit != null) {
            val sig = "kw|$pkg|${currentHost.orEmpty()}|${hit.rule.id}"
            val recovery = when {
                isSupportedBrowser && isLoopRepeat(sig) -> BlockRecovery.RedirectBrowserTab(pkg, safeUrl)
                isSupportedBrowser -> BlockRecovery.BackWithLoopGuard(pkg, true, safeUrl, sig)
                else -> BlockRecovery.BackWithLoopGuard(pkg, false, null, sig)
            }
            triggerBlockInstant(
                app = app,
                cfg = cfg,
                pkg = pkg,
                category = "كلمة محظورة",
                detail = if (currentHost != null) "كلمة مطابقة داخل $currentHost: «${hit.rule.keyword}»"
                else "كلمة مطابقة داخل ${appLabel(pkg)}: «${hit.rule.keyword}»",
                recovery = recovery,
                isTamper = false
            )
        }
    }

    /**
     * Sub-20ms single-pass tamper guard optimized for Samsung One UI & Android 14/15:
     * - Eliminates the old 23x3 (=69+) synchronous findAccessibilityNodeInfosByText Binder IPC storm
     *   that delayed blocking by 1.5–4 seconds on Samsung One UI!
     * - Checks event text & class FIRST (0 IPC calls).
     * - Skips ALL danger-cue scans for PackageInstaller & DeviceAdminAdd (except when an active
     *   SelfUpdateGuard window exists during Qayd's own verified self-update).
     * - Uses ONE bounded short-circuiting BFS reading text + contentDescription + paneTitle + stateDescription.
     */
    private fun handleTamperGuardFast(
        app: QaydApplication,
        cfg: QaydConfig,
        pkg: String,
        event: AccessibilityEvent,
        cls: String,
        isLauncherDialog: Boolean = false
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

        val eventTextNorm = KeywordMatcher.normalizeText(collectEventOnlyText(event))
        var targetsQayd = containsQaydIdentity(eventTextNorm)
        var hasDangerCue = hasTamperDangerCue(eventTextNorm)
        val isInstaller = pkg in DomainRules.PACKAGE_INSTALLER_PACKAGES
        val isDeviceAdmin = cls.contains("DeviceAdminAdd", ignoreCase = true)
        val isSettings = pkg in DomainRules.SETTINGS_PACKAGES

        // 0. Launcher uninstall confirmation dialog (e.g. Samsung One UI long-press -> Uninstall)
        if (isLauncherDialog) {
            if (!targetsQayd || !hasDangerCue) {
                val root = rootInActiveWindow
                if (root != null) {
                    val scan = scanTamperSinglePass(
                        roots = listOf(root),
                        initialNorm = eventTextNorm,
                        maxNodes = 40,
                        stopWhenQaydFound = false,
                        stopWhenQaydAndDanger = true
                    )
                    if (!targetsQayd) targetsQayd = scan.targetsQayd
                    if (!hasDangerCue) hasDangerCue = scan.hasDanger
                }
            }
            if (targetsQayd && hasDangerCue) {
                blockTamperInstant(app, cfg, pkg, "تم منع إلغاء تثبيت تطبيق قيد — اطلب إذن شريك الأمان من داخل التطبيق.")
                return true
            }
            return false
        }

        val roots = collectPrimaryTamperRoots(pkg)

        // 1. Package Installer / Uninstaller dialog targeting Qayd (ZERO danger-cue scan unless self-update active!)
        if (isInstaller) {
            val allowCheckNeeded = SelfUpdateGuard.isSelfUpdateWindowActive()
            if (!targetsQayd || allowCheckNeeded) {
                val scan = scanTamperSinglePass(
                    roots = roots,
                    initialNorm = eventTextNorm,
                    maxNodes = 48,
                    stopWhenQaydFound = !allowCheckNeeded,
                    stopWhenQaydAndDanger = false
                )
                if (!targetsQayd) targetsQayd = scan.targetsQayd
                if (targetsQayd && allowCheckNeeded && SelfUpdateGuard.isSelfUpdateDialogAllowed(scan.collectedNorm)) {
                    return false
                }
            }
            if (targetsQayd) {
                blockTamperInstant(app, cfg, pkg, "تم منع إلغاء تثبيت تطبيق قيد — اطلب إذن شريك الأمان من داخل التطبيق.")
                return true
            }
            return false
        }

        // 2. DeviceAdminAdd deactivation screen targeting Qayd -> INSTANT kick!
        if (isDeviceAdmin) {
            if (!targetsQayd) {
                val scan = scanTamperSinglePass(
                    roots = roots,
                    initialNorm = eventTextNorm,
                    maxNodes = 48,
                    stopWhenQaydFound = true,
                    stopWhenQaydAndDanger = false
                )
                targetsQayd = scan.targetsQayd
            }
            if (targetsQayd) {
                blockTamperInstant(app, cfg, pkg, "تم منع تعطيل صلاحية مدير الجهاز لتطبيق قيد.")
                return true
            }
            return false
        }

        // 3. Settings screens (Samsung One UI App Info / SubSettings / SpaActivity / Appear on top / Accessibility / Storage)
        if (isSettings) {
            val isTopLevelHome = cls in TOP_LEVEL_SETTINGS_ACTIVITIES

            if (!isTopLevelHome) {
                val isCriticalSettingsScreen =
                    CRITICAL_SETTINGS_CLASS_REGEX.containsMatchIn(cls)

                val checkUnknownSources = SelfUpdateGuard.isUnknownSourcesWindowActive()

                // Fast immediate trigger when the event itself already identifies Qayd + critical screen/danger!
                if (targetsQayd && (isCriticalSettingsScreen || hasDangerCue) && !checkUnknownSources) {
                    blockTamperInstant(
                        app, cfg, pkg,
                        "الحماية القصوى مفعّلة — استخدم شريك الأمان من داخل قيد لتعديل الحماية أو الحذف."
                    )
                    return true
                }

                // Single bounded BFS pass prioritizing TOP (header/title) & BOTTOM (One UI floating action bar!)
                val scan = scanTamperSinglePass(
                    roots = roots,
                    initialNorm = eventTextNorm,
                    maxNodes = 140,
                    stopWhenQaydFound = isCriticalSettingsScreen && !checkUnknownSources,
                    stopWhenQaydAndDanger = !checkUnknownSources
                )
                if (!targetsQayd) targetsQayd = scan.targetsQayd
                if (!hasDangerCue) hasDangerCue = scan.hasDanger

                if (targetsQayd) {
                    if (checkUnknownSources && SelfUpdateGuard.isUnknownSourcesSettingsAllowed(scan.collectedNorm)) {
                        return false
                    }
                    if (isCriticalSettingsScreen || hasDangerCue) {
                        blockTamperInstant(
                            app, cfg, pkg,
                            "الحماية القصوى مفعّلة — استخدم شريك الأمان من داخل قيد لتعديل الحماية أو الحذف."
                        )
                        return true
                    }
                }

                // 4. Date & Time guard whenever a Time Delay / Uninstall timer is running
                val anyTimer = app.configStore.pending.value.isNotEmpty() || timerActive
                if (anyTimer && (cls.contains("DateTime", ignoreCase = true) ||
                        scan.collectedNorm.contains("تعيين الوقت") ||
                        scan.collectedNorm.contains("set time"))
                ) {
                    blockTamperInstant(app, cfg, pkg, "لا يمكن تعديل الساعة أثناء سريان مؤقت الحماية أو التهدئة.")
                    return true
                }
            }
        }
        return false
    }

    private data class TamperScanResult(
        val targetsQayd: Boolean,
        val hasDanger: Boolean,
        val collectedNorm: String
    )

    private fun collectPrimaryTamperRoots(pkg: String): List<AccessibilityNodeInfo> {
        val list = ArrayList<AccessibilityNodeInfo>(3)
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() != packageName) {
            list.add(active)
        }
        // Include sibling Settings/PackageInstaller windows (e.g. Samsung One UI floating bottom bar / dialogs)
        runCatching {
            val ws = windows
            if (ws != null && ws.size > 1) {
                ws.forEach { w ->
                    val r = w.root ?: return@forEach
                    val rPkg = r.packageName?.toString() ?: return@forEach
                    if (rPkg != packageName && (rPkg == pkg || rPkg in DomainRules.SETTINGS_PACKAGES || rPkg in DomainRules.PACKAGE_INSTALLER_PACKAGES)) {
                        if (r !in list) list.add(r)
                    }
                }
            }
        }
        return list.take(3)
    }

    private fun scanTamperSinglePass(
        roots: List<AccessibilityNodeInfo>,
        initialNorm: String,
        maxNodes: Int,
        stopWhenQaydFound: Boolean,
        stopWhenQaydAndDanger: Boolean
    ): TamperScanResult {
        var foundQayd = containsQaydIdentity(initialNorm)
        var foundDanger = hasTamperDangerCue(initialNorm)
        if ((stopWhenQaydFound && foundQayd) || (stopWhenQaydAndDanger && foundQayd && foundDanger)) {
            return TamperScanResult(foundQayd, foundDanger, initialNorm)
        }

        val sb = StringBuilder(768)
        if (initialNorm.isNotEmpty()) sb.append(initialNorm).append(' ')
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach { queue.addLast(it) }
        var visited = 0

        while (queue.isNotEmpty() && visited < maxNodes && sb.length < 4096) {
            val node = queue.removeFirst()
            visited++
            var nodeChunk = ""
            node.text?.let { if (it.isNotBlank()) nodeChunk += "$it " }
            node.contentDescription?.let { if (it.isNotBlank()) nodeChunk += "$it " }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                node.paneTitle?.let { if (it.isNotBlank()) nodeChunk += "$it " }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                node.stateDescription?.let { if (it.isNotBlank()) nodeChunk += "$it " }
            }
            if (nodeChunk.isNotEmpty()) {
                val normChunk = KeywordMatcher.normalizeText(nodeChunk)
                sb.append(normChunk).append(' ')
                if (!foundQayd) foundQayd = containsQaydIdentity(normChunk)
                if (!foundDanger) foundDanger = hasTamperDangerCue(normChunk)
                if ((stopWhenQaydFound && foundQayd) || (stopWhenQaydAndDanger && foundQayd && foundDanger)) {
                    return TamperScanResult(foundQayd, foundDanger, sb.toString())
                }
            }
            val count = node.childCount
            if (count > 0) {
                // Prioritize FIRST 3 children (top App Info header) & LAST 3 children (One UI floating bottom bar!)
                val order = if (count <= 6) {
                    (0 until count)
                } else {
                    listOf(0, 1, 2, count - 1, count - 2, count - 3) + (3 until (count - 3))
                }
                for (i in order) {
                    val child = node.getChild(i) ?: continue
                    if (visited + queue.size < maxNodes) queue.addLast(child)
                }
            }
        }
        return TamperScanResult(foundQayd, foundDanger, sb.toString())
    }

    private fun blockTamperInstant(app: QaydApplication, cfg: QaydConfig, pkg: String, reason: String) {
        triggerBlockInstant(
            app = app,
            cfg = cfg,
            pkg = pkg,
            category = "حماية ضد العبث",
            detail = reason,
            recovery = BlockRecovery.GoHome(),
            isTamper = true
        )
        // Double backup kick to Home so Samsung One UI transition animations never reveal App Info / Uninstall
        mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 100L)
        mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 260L)
        scope.launch { app.accountabilityManager.sendTamperAlert(reason) }
    }

    private fun collectPackageRootsTopFirst(pkg: String): List<AccessibilityNodeInfo> {
        val list = ArrayList<AccessibilityNodeInfo>(4)
        runCatching {
            val ws = windows
            if (!ws.isNullOrEmpty()) {
                for (i in ws.lastIndex downTo 0) {
                    val r = ws[i].root ?: continue
                    if (r.packageName?.toString() == pkg && r !in list) {
                        list.add(r)
                    }
                }
            }
        }
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == pkg && active !in list) {
            list.add(0, active)
        }
        return list.take(4)
    }

    /**
     * Detects Custom Tabs launched inside SUPPORTED browsers (Chrome, DuckDuckGo, Firefox, Brave,
     * Opera, Vivaldi, Ecosia, Tor, Spin, Free Adblocker Browser, 1DM, Web Video Cast).
     * Never blocks standalone tabbed browsing!
     */
    private fun handleSupportedBrowserCustomTab(
        app: QaydApplication,
        cfg: QaydConfig,
        event: AccessibilityEvent,
        pkg: String,
        eventCls: String
    ): Boolean {
        val evtType = event.eventType
        val isStateOrClick = evtType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            evtType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            evtType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        if (!isStateOrClick && evtType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return false

        val now = System.currentTimeMillis()
        if (!isStateOrClick && now - lastInAppBrowserScanAt < 200L) return false
        lastInAppBrowserScanAt = now

        val effectiveCls = if (evtType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && eventCls.isNotBlank()) {
            eventCls
        } else if (lastActivityPkg == pkg) {
            lastActivityClass
        } else {
            ""
        }

        val roots = collectPackageRootsTopFirst(pkg)
        var hasCustomTabToolbar = false
        var closeViewId: String? = null
        var hasStandaloneSwitcher = false
        val chromeSb = StringBuilder(256)

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach { queue.addLast(it) }
        var visited = 0
        val maxNodes = 110

        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            val cls = node.className?.toString().orEmpty()
            // Skip WebView DOM so our budget inspects 100% of browser chrome/toolbar
            if (InAppBrowserDetector.isWebViewClass(cls)) continue

            val vid = node.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
            if (vid.isNotEmpty()) {
                if (InAppBrowserDetector.CUSTOM_TAB_TOOLBAR_VIEW_ID_REGEX.containsMatchIn(vid)) {
                    hasCustomTabToolbar = true
                }
                if (closeViewId == null && InAppBrowserDetector.CUSTOM_TAB_CLOSE_VIEW_ID_REGEX.containsMatchIn(vid)) {
                    closeViewId = node.viewIdResourceName
                }
                if (InAppBrowserDetector.STANDALONE_TAB_SWITCHER_VIEW_ID_REGEX.containsMatchIn(vid)) {
                    hasStandaloneSwitcher = true
                }
            }
            if (chromeSb.length < 1600) {
                node.text?.let { if (it.isNotBlank() && it.length <= 160) chromeSb.append(it).append(' ') }
                node.contentDescription?.let { if (it.isNotBlank() && it.length <= 120) chromeSb.append(it).append(' ') }
            }

            val count = node.childCount
            if (count > 0) {
                val order = if (count <= 6) {
                    (0 until count)
                } else {
                    listOf(0, 1, 2, count - 1, count - 2, count - 3) + (3 until (count - 3))
                }
                for (i in order) {
                    val child = node.getChild(i) ?: continue
                    if (visited + queue.size < maxNodes) queue.addLast(child)
                }
            }
        }

        val chromeNorm = if (chromeSb.isNotEmpty()) KeywordMatcher.normalizeText(chromeSb.toString()) else ""
        val isCustomTab = InAppBrowserDetector.isCustomTabInSupportedBrowser(
            packageName = pkg,
            activityClass = effectiveCls,
            hasCustomTabToolbarViewId = hasCustomTabToolbar,
            hasCloseButtonViewId = closeViewId != null,
            hasStandaloneTabSwitcher = hasStandaloneSwitcher,
            chromeTextNorm = chromeNorm
        )
        if (!isCustomTab) return false

        triggerBlockInstant(
            app = app,
            cfg = cfg,
            pkg = pkg,
            category = "متصفح داخلي محظور",
            detail = "تم إغلاق المتصفح الداخلي (${appLabel(pkg)}) — افتح الرابط في متصفح مدعوم مستقل.",
            recovery = BlockRecovery.BackWithLoopGuard(
                pkg = pkg,
                isBrowser = false,
                fallbackUrl = null,
                signature = "inapp_cct|$pkg",
                closeViewId = closeViewId
            ),
            isTamper = false
        )
        return true
    }

    /**
     * Strictly detects embedded WebViews / native in-app browser sheets inside apps
     * (Telegram, Tabby, Instagram/Facebook BrowserLite, X, Reddit, WhatsApp, etc.).
     * Uses topmost-window + reverse-child (z-order) traversal so overlaid bottom-sheet
     * WebViews in Telegram are caught in the first few nodes even behind large chat lists!
     */
    private fun handleEmbeddedInAppBrowser(
        app: QaydApplication,
        cfg: QaydConfig,
        event: AccessibilityEvent,
        pkg: String,
        eventCls: String
    ): Boolean {
        val evtType = event.eventType
        val isStateOrClick = evtType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            evtType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            evtType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        if (!isStateOrClick && evtType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return false

        val now = System.currentTimeMillis()
        if (!isStateOrClick && now - lastInAppBrowserScanAt < 200L) return false
        lastInAppBrowserScanAt = now

        val effectiveCls = if (evtType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && eventCls.isNotBlank()) {
            eventCls
        } else if (lastActivityPkg == pkg) {
            lastActivityClass
        } else {
            ""
        }

        val dm = resources.displayMetrics
        val screenW = dm.widthPixels
        val screenH = dm.heightPixels
        val isTelegram = DomainRules.TELEGRAM_REGEX.containsMatchIn(pkg.lowercase(Locale.ROOT))

        val roots = collectPackageRootsTopFirst(pkg)
        var hasVisibleWebView = InAppBrowserDetector.isWebViewClass(eventCls)
        var hasLargeVisibleWebView = hasVisibleWebView && isTelegram
        var explicitBarUrl: String? = null
        var fallbackHostUrl: String? = null
        val chromeSb = StringBuilder(256)
        val rect = Rect()

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach { queue.addLast(it) }
        var visited = 0
        val maxNodes = 180

        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue

            val cls = node.className?.toString().orEmpty()
            if (InAppBrowserDetector.isWebViewClass(cls)) {
                hasVisibleWebView = true
                node.getBoundsInScreen(rect)
                val prominent = InAppBrowserDetector.isWebViewProminentOnScreen(
                    packageName = pkg,
                    viewWidthPx = rect.width(),
                    viewHeightPx = rect.height(),
                    screenWidthPx = screenW,
                    screenHeightPx = screenH
                )
                if (prominent || (isTelegram && (rect.width() <= 0 || rect.height() <= 0))) {
                    hasLargeVisibleWebView = true
                    break
                }
                // Do NOT descend into webpage DOM so our node budget inspects all chrome/overlay siblings!
                continue
            }

            val vid = node.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawCd = node.contentDescription?.toString()?.trim().orEmpty()

            if (rawText.isNotEmpty() && rawText.length <= 280) {
                if (chromeSb.length < 1600) chromeSb.append(rawText).append(' ')
                if (!isPlaceholderHint(rawText, node.hintText?.toString())) {
                    if (explicitBarUrl == null && InAppBrowserDetector.URL_BAR_VIEW_ID_REGEX.containsMatchIn(vid) &&
                        InAppBrowserDetector.isLikelyWebHostCandidate(rawText, hasExplicitUrlBarViewId = true)
                    ) {
                        explicitBarUrl = rawText
                    } else if (fallbackHostUrl == null &&
                        InAppBrowserDetector.isLikelyWebHostCandidate(rawText, hasExplicitUrlBarViewId = false)
                    ) {
                        fallbackHostUrl = rawText
                    }
                }
            }
            if (rawCd.isNotEmpty() && rawCd.length <= 160 && chromeSb.length < 1600) {
                chromeSb.append(rawCd).append(' ')
            }

            val count = node.childCount
            if (count > 0) {
                // Reverse child order (topmost Android z-order FIRST) so overlaid bottom-sheet
                // browsers inside Telegram/Tabby are found immediately behind chat lists!
                for (i in (count - 1) downTo 0) {
                    val child = node.getChild(i) ?: continue
                    if (visited + queue.size < maxNodes) queue.addLast(child)
                }
            }
        }

        val chromeTextNorm = if (chromeSb.isNotEmpty()) KeywordMatcher.normalizeText(chromeSb.toString()) else ""
        val blocked = InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
            packageName = pkg,
            activityClass = effectiveCls,
            hasVisibleWebView = hasVisibleWebView,
            hasLargeVisibleWebView = hasLargeVisibleWebView,
            detectedUrlFromBar = explicitBarUrl ?: fallbackHostUrl,
            chromeTextNorm = chromeTextNorm,
            hasExplicitUrlBarViewId = explicitBarUrl != null
        )
        if (!blocked) return false

        triggerBlockInstant(
            app = app,
            cfg = cfg,
            pkg = pkg,
            category = "متصفح داخلي محظور",
            detail = "تم إغلاق المتصفح الداخلي (${appLabel(pkg)}) — افتح الرابط في متصفح مدعوم مستقل.",
            recovery = BlockRecovery.BackWithLoopGuard(
                pkg = pkg,
                isBrowser = false,
                fallbackUrl = null,
                signature = "inapp_webview|$pkg"
            ),
            isTamper = false
        )
        return true
    }

    private fun handleSocialSectionBlockers(
        app: QaydApplication,
        cfg: QaydConfig,
        event: AccessibilityEvent,
        pkg: String
    ): Boolean {
        val src = event.source
        val viewId = src?.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
        val cls = event.className?.toString().orEmpty()
        val label = collectEventOnlyText(event).trim().lowercase(Locale.ROOT)
        val hint = src?.hintText?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val isInteract = event.eventType in setOf(
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
            AccessibilityEvent.TYPE_VIEW_SELECTED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED
        )
        val inAppBack = { key: String ->
            BlockRecovery.BackWithLoopGuard(pkg, isBrowser = false, fallbackUrl = null, signature = key)
        }

        // YouTube Shorts
        if (cfg.blockYouTubeShorts && pkg in DomainRules.YOUTUBE_PACKAGES) {
            val hitByEvent = viewId.contains("reel_player") ||
                viewId.contains("reel_watch") ||
                viewId.contains("reel_progress") ||
                viewId.contains("shorts_container") ||
                viewId.contains("shorts_pivot") ||
                (isInteract && (label == "shorts" || label == "شورتس"))
            val hitByActiveRoot = !hitByEvent && (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) &&
                hasAnyViewId(
                    rootInActiveWindow,
                    "$pkg:id/reel_player_page_container",
                    "$pkg:id/reel_progress_bar",
                    "$pkg:id/reel_recycler",
                    "$pkg:id/reel_watch_fragment_root"
                )
            if (hitByEvent || hitByActiveRoot) {
                triggerBlockInstant(app, cfg, pkg, "YouTube Shorts", "تم حظر مقاطع YouTube Shorts.", inAppBack("yt_shorts"), false)
                return true
            }
        }

        // Instagram Reels & Search/Explore
        if (pkg in DomainRules.INSTAGRAM_PACKAGES) {
            val root = rootInActiveWindow
            if (cfg.blockInstagramReels) {
                val hitReels = viewId.contains(":id/reel_recycler") ||
                    viewId.contains("clips_tab") ||
                    viewId.contains("clips_viewer") ||
                    viewId.contains("clips_video_container") ||
                    cls.contains("ClipsViewer", ignoreCase = true) ||
                    (isInteract && (label == "reels" || label == "ريلز")) ||
                    (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && hasAnyViewId(
                        root,
                        "$pkg:id/clips_viewer_view_pager",
                        "$pkg:id/clips_video_container"
                    ))
                if (hitReels) {
                    triggerBlockInstant(app, cfg, pkg, "Instagram Reels", "تم حظر مقاطع Instagram Reels.", inAppBack("ig_reels"), false)
                    return true
                }
            }
            if (cfg.blockInstagramSearch) {
                val isDmScreen = viewId.contains("direct_") || cls.contains("Direct", ignoreCase = true) ||
                    hasAnyViewId(root, "$pkg:id/direct_inbox_action_bar", "$pkg:id/direct_thread_header")
                val hitSearch = !isDmScreen && (
                    viewId.contains("search_tab") ||
                        viewId.contains("explore_action_bar") ||
                        viewId.contains("action_bar_search_edit_text") ||
                        viewId.contains("explore_grid") ||
                        cls.contains("Explore", ignoreCase = true) ||
                        (isInteract && label in DomainRules.SEARCH_TAB_LABELS) ||
                        (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && hasAnyViewId(
                            root,
                            "$pkg:id/explore_action_bar",
                            "$pkg:id/action_bar_search_edit_text"
                        ))
                    )
                if (hitSearch) {
                    triggerBlockInstant(app, cfg, pkg, "بحث Instagram", "تم حظر قسم البحث والاستكشاف في Instagram.", inAppBack("ig_search"), false)
                    return true
                }
            }
        }

        // Facebook Reels
        if (cfg.blockFacebookReels && pkg in DomainRules.FACEBOOK_PACKAGES) {
            val hitFbReels = viewId.contains(":id/reel_recycler") ||
                viewId.contains("fb_shorts") ||
                viewId.contains("reels_viewer") ||
                viewId.contains("reels_tab") ||
                viewId.contains("shorts_viewer") ||
                cls.contains("ReelsViewer", ignoreCase = true) ||
                cls.contains("FbShorts", ignoreCase = true) ||
                (isInteract && (label == "reels" || label == "ريلز" || label == "مقاطع ريلز"))
            if (hitFbReels) {
                triggerBlockInstant(app, cfg, pkg, "Facebook Reels", "تم حظر مقاطع Facebook Reels.", inAppBack("fb_reels"), false)
                return true
            }
        }

        // Snapchat Stories & Spotlight
        if (cfg.blockSnapchatStories && pkg in DomainRules.SNAPCHAT_PACKAGES) {
            val hitSnap = viewId.contains("ngs_spotlight_icon_container") ||
                viewId.contains("ngs_community_icon_container") ||
                viewId.contains("spotlight") ||
                viewId.contains("discover_feed") ||
                (isInteract && label in SNAPCHAT_BLOCKED_LABELS)
            if (hitSnap) {
                triggerBlockInstant(app, cfg, pkg, "Snapchat", "تم حظر قصص وأضواء Snapchat.", inAppBack("snap_stories"), false)
                return true
            }
        }

        // WhatsApp Channels (allows Status/Updates tab; blocks Channels directory & channel viewer)
        if (cfg.blockWhatsAppChannels && pkg in DomainRules.WHATSAPP_PACKAGES) {
            val root = rootInActiveWindow
            val hitWaChannel = cls.contains("Newsletter", ignoreCase = true) ||
                viewId.contains("newsletter_directory") ||
                viewId.contains("channels_directory") ||
                viewId.contains("newsletter_row") ||
                (isInteract && label in WA_CHANNEL_LABELS) ||
                (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && root != null &&
                    (nodeMatchesText(root, "All channels") || nodeMatchesText(root, "جميع القنوات") ||
                        nodeMatchesText(root, "Most active") || nodeMatchesText(root, "الأكثر نشاطاً")))
            if (hitWaChannel) {
                triggerBlockInstant(app, cfg, pkg, "قنوات واتساب", "تم حظر قسم قنوات واتساب.", inAppBack("wa_channels"), false)
                return true
            }
        }

        // Telegram Global Search (hardened: detects Arabic/EN tabs & headers even without keyboard/focus,
        // clears query + closes ActionBar search directly, verifies closure with double-Back + Home fallback!)
        if (cfg.blockTelegramSearch && DomainRules.TELEGRAM_REGEX.containsMatchIn(pkg)) {
            val isInstantTgEvent = event.eventType in setOf(
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_VIEW_CLICKED,
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
                AccessibilityEvent.TYPE_VIEW_FOCUSED,
                AccessibilityEvent.TYPE_VIEW_SELECTED,
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            )
            val nowTg = System.currentTimeMillis()
            if (isInstantTgEvent || nowTg - lastTelegramSearchScanAt >= 120L) {
                lastTelegramSearchScanAt = nowTg
                if (isTelegramGlobalSearchDetected(pkg, event, label, hint, isInteract)) {
                    triggerBlockInstant(
                        app = app,
                        cfg = cfg,
                        pkg = pkg,
                        category = "بحث تيليجرام",
                        detail = "تم حظر البحث العام داخل تيليجرام ومسح نتائجه.",
                        recovery = BlockRecovery.CloseTelegramSearch(pkg),
                        isTamper = false
                    )
                    return true
                }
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
        recovery: BlockRecovery,
        isTamper: Boolean
    ) {
        val now = System.currentTimeMillis()
        val key = "$pkg|$category"
        if (!isTamper && key == lastBlockKey && now - lastBlockAt < 500L) return
        lastBlockKey = key
        lastBlockAt = now

        activeRecovery = recovery
        val buttonLabel = when (recovery) {
            is BlockRecovery.GoHome -> "إغلاق"
            is BlockRecovery.RedirectBrowserTab -> "العودة"
            is BlockRecovery.BackWithLoopGuard -> "العودة"
            is BlockRecovery.CloseTelegramSearch -> "العودة"
        }

        // For RedirectBrowserTab (e.g. image/video search -> "All" tab), navigate the tab cleanly
        // immediately so the user lands straight on the safe page the moment they dismiss!
        if (recovery is BlockRecovery.RedirectBrowserTab) {
            redirectBrowserTab(recovery.browserPkg, recovery.targetUrl)
        }
        // For Telegram Global Search, immediately wipe the query & close the search bar behind the
        // overlay so search results can NEVER remain visible when the user returns!
        if (recovery is BlockRecovery.CloseTelegramSearch) {
            scrubAndCloseTelegramSearch(recovery.pkg)
        }

        // 1. Show touch-swallowing opaque overlay FIRST (synchronously on frame 0!)
        if (cfg.showBlockScreen && ::overlay.isInitialized) {
            overlay.show(
                category = category,
                reasonDetail = detail,
                motivationalQuote = cfg.motivationalMessage,
                countdownSeconds = if (isTamper) cfg.blockScreenCountdownSeconds.coerceAtLeast(2) else cfg.blockScreenCountdownSeconds,
                buttonLabel = buttonLabel
            )
        }

        // 2. For tamper / app / focus / silent blocks, act immediately!
        //    For browser BackWithLoopGuard with visible overlay, WAIT until overlay hides so Back isn't swallowed!
        if (isTamper || recovery is BlockRecovery.GoHome) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            performGlobalAction(GLOBAL_ACTION_HOME)
            mainHandler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_HOME)
            }, 120L)
        } else if (!cfg.showBlockScreen) {
            executeRecoveryOnDismiss()
        }

        // 3. Log & optional tamper alert asynchronously (zero UI lag!)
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

    private fun executeRecoveryOnDismiss() {
        val recovery = activeRecovery
        when (recovery) {
            is BlockRecovery.GoHome -> {
                performGlobalAction(GLOBAL_ACTION_HOME)
                if (!recovery.redirectUrl.isNullOrBlank()) {
                    openUrl(recovery.redirectUrl, null)
                }
            }
            is BlockRecovery.RedirectBrowserTab -> {
                // Only re-apply redirect if we didn't just redirect to this exact URL <1.8s ago
                // (avoids hammering Chrome's IntentDispatcher and causing ANRs).
                ignoreEventsUntilMs = System.currentTimeMillis() + 850L
                sameBlockStreak = 0
                lastDismissedSig = ""
                if (recovery.targetUrl != lastTabRedirectUrl || (System.currentTimeMillis() - lastTabRedirectAt) > 1800L) {
                    redirectBrowserTab(recovery.browserPkg, recovery.targetUrl)
                }
            }
            is BlockRecovery.BackWithLoopGuard -> {
                val now = System.currentTimeMillis()
                if (recovery.signature == lastDismissedSig && now - lastDismissedAtMs < 3500L) {
                    sameBlockStreak++
                } else {
                    lastDismissedSig = recovery.signature
                    sameBlockStreak = 1
                }
                lastDismissedAtMs = now
                ignoreEventsUntilMs = now + 480L

                // Wait ~90ms after overlay hides so Android returns input focus to the underlying app/browser
                mainHandler.postDelayed({
                    if (recovery.isBrowser && sameBlockStreak >= 2 && !recovery.fallbackUrl.isNullOrBlank()) {
                        // Infinite-loop breaker: swap the offending tab directly to the safe page!
                        sameBlockStreak = 0
                        lastDismissedSig = ""
                        redirectBrowserTab(recovery.pkg, recovery.fallbackUrl)
                    } else if (!recovery.closeViewId.isNullOrBlank() && tryClickCloseButton(recovery.pkg, recovery.closeViewId)) {
                        // Closed entire Custom Tab directly back to originating app!
                    } else {
                        performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                }, 90L)
            }
            is BlockRecovery.CloseTelegramSearch -> {
                val pkg = recovery.pkg
                ignoreEventsUntilMs = System.currentTimeMillis() + 180L
                scrubAndCloseTelegramSearch(pkg)
                // Escalating closure verification:
                //  120ms -> if still open, wipe + Back (hides keyboard if open)
                //  320ms -> if still open, wipe + 2nd Back (closes search screen)
                //  560ms -> if STILL stuck on global search, kick Home (zero bypass, zero loop!)
                mainHandler.postDelayed({
                    if (!isTelegramGlobalSearchCurrentlyOpen(pkg)) return@postDelayed
                    scrubAndCloseTelegramSearch(pkg)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    mainHandler.postDelayed({
                        if (!isTelegramGlobalSearchCurrentlyOpen(pkg)) return@postDelayed
                        scrubAndCloseTelegramSearch(pkg)
                        performGlobalAction(GLOBAL_ACTION_BACK)
                        mainHandler.postDelayed({
                            if (isTelegramGlobalSearchCurrentlyOpen(pkg)) {
                                performGlobalAction(GLOBAL_ACTION_HOME)
                            }
                        }, 240L)
                    }, 200L)
                }, 120L)
            }
        }
    }

    private fun scanTelegramSearchSignals(
        pkg: String,
        eventLabel: String,
        eventHint: String,
        eventCls: String,
        eventType: Int,
        isInteract: Boolean
    ): TelegramSearchDetector.ScreenSignals {
        val dm = resources.displayMetrics
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val roots = collectPackageRootsTopFirst(pkg)

        val labelNorm = KeywordMatcher.normalizeText(eventLabel)
        val hintNorm = KeywordMatcher.normalizeText(eventHint)
        val screenSb = StringBuilder(512)
        val rect = Rect()

        var hasTopSearchEdit = false
        var topEditFocused = false
        var topEditText = ""
        var topEditHintNorm = ""
        var hasSingleChatComposer = false
        val tabTokens = HashSet<String>(8)
        var hasGlobalOnlyTab = false
        var hasRecentCue = false
        var hasClearAllCue = false
        var hasSettingsHeader = false

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach { queue.addLast(it) }
        var visited = 0
        val maxNodes = 140

        while (queue.isNotEmpty() && visited < maxNodes && screenSb.length < 3072) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue

            val cls = node.className?.toString().orEmpty()
            val vid = node.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawCd = node.contentDescription?.toString()?.trim().orEmpty()
            val nodeHint = node.hintText?.toString()?.trim().orEmpty()
            val normText = if (rawText.isNotEmpty()) KeywordMatcher.normalizeText(rawText) else ""
            val normCd = if (rawCd.isNotEmpty()) KeywordMatcher.normalizeText(rawCd) else ""
            val normHint = if (nodeHint.isNotEmpty()) KeywordMatcher.normalizeText(nodeHint) else ""

            if (normText.isNotEmpty()) screenSb.append(normText).append(' ')
            if (normCd.isNotEmpty()) screenSb.append(normCd).append(' ')

            val checkToken = normText.ifEmpty { normCd }
            if (checkToken.isNotEmpty() && checkToken.length <= 40) {
                if (TelegramSearchDetector.isSearchTabToken(checkToken)) {
                    tabTokens.add(checkToken)
                }
                if (TelegramSearchDetector.isGlobalOnlyTabToken(checkToken)) {
                    hasGlobalOnlyTab = true
                }
                if (TelegramSearchDetector.isRecentCue(checkToken)) {
                    hasRecentCue = true
                    if (checkToken.contains("clear all") || checkToken.contains("مسح الكل")) {
                        hasClearAllCue = true
                    }
                }
                if (TelegramSearchDetector.isSettingsHeaderCue(checkToken)) {
                    hasSettingsHeader = true
                }
            }

            if (cls.contains("EditText", ignoreCase = true)) {
                node.getBoundsInScreen(rect)
                val isComposerHint = normHint.contains("message") || normHint.contains("رساله") ||
                    normHint.contains("broadcast") || normHint.contains("بث") ||
                    normHint.contains("caption") || normHint.contains("تعليق")
                val isTopSearchPos = rect.height() <= 0 || rect.top < (screenH * 0.25f)
                val isSearchBar = !isComposerHint && (
                    TelegramSearchDetector.isSearchHintCue(normHint) ||
                        TelegramSearchDetector.isLocalChatHint(normHint, "") ||
                        vid.contains("search") ||
                        isTopSearchPos
                    )
                if (isSearchBar && !hasTopSearchEdit) {
                    hasTopSearchEdit = true
                    topEditFocused = node.isFocused
                    topEditText = if (rawText.equals(nodeHint, ignoreCase = true)) "" else rawText
                    topEditHintNorm = normHint
                } else if (isComposerHint || rect.bottom > (screenH * 0.65f)) {
                    hasSingleChatComposer = true
                }
            } else if (!hasSingleChatComposer && checkToken.isNotEmpty() && TelegramSearchDetector.isSingleChatBottomCue(checkToken)) {
                node.getBoundsInScreen(rect)
                if (rect.height() > 0 && rect.bottom >= (screenH * 0.80f)) {
                    hasSingleChatComposer = true
                }
            }

            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                if (visited + queue.size < maxNodes) queue.addLast(child)
            }
        }

        val clickedSearchOrGlobalTab = isInteract && (
            TelegramSearchDetector.isGlobalOnlyTabToken(labelNorm) ||
                TelegramSearchDetector.isSearchHintCue(labelNorm)
            )
        val isTypingInSearch = eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED &&
            (eventCls.contains("EditText", ignoreCase = true) || hintNorm.isEmpty() || TelegramSearchDetector.isSearchHintCue(hintNorm))

        return TelegramSearchDetector.ScreenSignals(
            screenNorm = screenSb.toString(),
            hasTopSearchEditText = hasTopSearchEdit,
            topSearchEditTextFocused = topEditFocused,
            topSearchEditTextText = topEditText,
            topSearchEditTextHintNorm = topEditHintNorm,
            hasSingleChatComposer = hasSingleChatComposer,
            hasGlobalSearchTabLabelsCount = tabTokens.size,
            hasGlobalOnlyTabLabel = hasGlobalOnlyTab,
            hasRecentSectionAndClear = hasRecentCue && hasClearAllCue,
            hasSettingsHeader = hasSettingsHeader,
            isLocalChatSearchHint = TelegramSearchDetector.isLocalChatHint(topEditHintNorm.ifEmpty { hintNorm }, labelNorm),
            clickedSearchIconOrGlobalTab = clickedSearchOrGlobalTab,
            eventIsTypingInSearchEdit = isTypingInSearch
        )
    }

    private fun isTelegramGlobalSearchDetected(
        pkg: String,
        event: AccessibilityEvent,
        label: String,
        hint: String,
        isInteract: Boolean
    ): Boolean {
        val signals = scanTelegramSearchSignals(
            pkg = pkg,
            eventLabel = label,
            eventHint = hint,
            eventCls = event.className?.toString().orEmpty(),
            eventType = event.eventType,
            isInteract = isInteract
        )
        return TelegramSearchDetector.isGlobalSearchActive(signals)
    }

    private fun isTelegramGlobalSearchCurrentlyOpen(pkg: String): Boolean {
        val activePkg = rootInActiveWindow?.packageName?.toString()
        if (activePkg != null && activePkg != packageName && activePkg != pkg) return false
        val signals = scanTelegramSearchSignals(
            pkg = pkg,
            eventLabel = "",
            eventHint = "",
            eventCls = "",
            eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            isInteract = false
        )
        return TelegramSearchDetector.isGlobalSearchActive(signals)
    }

    /**
     * Immediately clears Telegram's top global-search query text (so search results disappear
     * even before animations settle) and clicks Telegram's ActionBar Back button to close
     * the search field + soft keyboard in one clean shot!
     */
    private fun scrubAndCloseTelegramSearch(pkg: String) {
        val dm = resources.displayMetrics
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val roots = collectPackageRootsTopFirst(pkg)
        val rect = Rect()

        var clearedEdit = false
        var clearBtnNode: AccessibilityNodeInfo? = null
        var backBtnNode: AccessibilityNodeInfo? = null

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach { queue.addLast(it) }
        var visited = 0
        val maxNodes = 90

        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            node.getBoundsInScreen(rect)
            val inTopToolbar = rect.height() <= 0 || rect.top < (screenH * 0.24f)
            if (inTopToolbar) {
                val cls = node.className?.toString().orEmpty()
                val cd = node.contentDescription?.toString()?.trim().orEmpty()
                val hint = node.hintText?.toString()?.trim().orEmpty()
                val hintNorm = KeywordMatcher.normalizeText(hint)

                if (cls.contains("EditText", ignoreCase = true)) {
                    val isComposer = hintNorm.contains("message") || hintNorm.contains("رساله") ||
                        hintNorm.contains("broadcast") || hintNorm.contains("بث")
                    val isLocalSearch = TelegramSearchDetector.isLocalChatHint(hintNorm, "")
                    if (!isComposer && !isLocalSearch && !node.text.isNullOrEmpty() && !node.text.toString().equals(hint, ignoreCase = true)) {
                        val args = Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                        }
                        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                            clearedEdit = true
                        }
                    }
                } else if (cd.isNotEmpty()) {
                    val cdNorm = KeywordMatcher.normalizeText(cd)
                    if (clearBtnNode == null && TelegramSearchDetector.CLEAR_BUTTON_CD_REGEX.containsMatchIn(cdNorm)) {
                        clearBtnNode = node
                    } else if (backBtnNode == null && TelegramSearchDetector.BACK_BUTTON_CD_REGEX.containsMatchIn(cdNorm)) {
                        backBtnNode = node
                    }
                }
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                if (visited + queue.size < maxNodes) queue.addLast(child)
            }
        }

        if (!clearedEdit) {
            clearBtnNode?.let { btn ->
                val ok = btn.isClickable && btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (!ok) btn.parent?.let { if (it.isClickable) it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            }
        }
        backBtnNode?.let { btn ->
            val ok = btn.isClickable && btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (!ok) btn.parent?.let { if (it.isClickable) it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        }
    }

    private fun tryClickCloseButton(pkg: String, viewId: String): Boolean {
        val roots = collectPackageRootsTopFirst(pkg)
        for (root in roots) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(viewId) }.getOrNull() ?: continue
            for (n in nodes) {
                if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                val parent = n.parent
                if (parent != null && parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
        }
        return false
    }

    private fun isLoopRepeat(signature: String): Boolean {
        return signature == lastDismissedSig && (System.currentTimeMillis() - lastDismissedAtMs) < 3500L
    }

    private fun safeFallbackUrl(cfg: QaydConfig): String {
        val custom = cfg.redirectUrlOnBlock.trim()
        return if (custom.startsWith("https://", true) || custom.startsWith("http://", true)) {
            custom
        } else {
            "https://www.google.com/?safe=active"
        }
    }

    private fun redirectBrowserTab(browserPkg: String, targetUrl: String) {
        if (targetUrl.isBlank()) return
        val now = System.currentTimeMillis()
        if (targetUrl == lastTabRedirectUrl && now - lastTabRedirectAt < 1200L) return
        lastTabRedirectUrl = targetUrl
        lastTabRedirectAt = now
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                setPackage(browserPkg)
                putExtra(Browser.EXTRA_APPLICATION_ID, browserPkg)
                // Omit FLAG_ACTIVITY_CLEAR_TOP so Chrome reuses the tab smoothly without ANR spikes
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun openUrl(targetUrl: String, pkg: String?) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                if (!pkg.isNullOrBlank()) setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun shouldRedirectSafeSearch(url: String): Boolean {
        val now = System.currentTimeMillis()
        if (url == lastSafeSearchUrl && now - lastSafeSearchRedirectAt < 3500L) return false
        lastSafeSearchUrl = url
        lastSafeSearchRedirectAt = now
        return true
    }

    private fun findRootForPackage(pkg: String): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == pkg) return active
        return runCatching {
            windows?.firstOrNull { it.root?.packageName?.toString() == pkg }?.root
        }.getOrNull() ?: active
    }

    private fun collectCandidateRoots(pkg: String): List<AccessibilityNodeInfo> {
        val list = ArrayList<AccessibilityNodeInfo>(3)
        rootInActiveWindow?.let { if (it.packageName?.toString() != packageName) list.add(it) }
        runCatching {
            windows?.forEach { w ->
                val r = w.root ?: return@forEach
                val rPkg = r.packageName?.toString() ?: return@forEach
                if (rPkg != packageName && (rPkg == pkg || rPkg in DomainRules.SETTINGS_PACKAGES || rPkg in DomainRules.PACKAGE_INSTALLER_PACKAGES)) {
                    if (r !in list) list.add(r)
                }
            }
        }
        return list
    }

    /**
     * Extracts the current URL/query from any of the 14 supported browsers:
     * 1. Known viewIds (checking text first, then contentDescription)
     * 2. Smart top-toolbar fallback for updated/custom browser layouts (e.g. 1DM, Spin, Web Video Cast, Firefox Lite)
     * 3. Event source if its viewId looks like an address bar
     */
    private fun extractBrowserUrl(
        root: AccessibilityNodeInfo?,
        spec: BrowserSpec,
        event: AccessibilityEvent?
    ): String? {
        if (root != null) {
            for (id in spec.urlBarViewIds) {
                val found = findTextByViewId(root, id)
                if (!found.isNullOrBlank()) return found
            }
            // Smart fallback: inspect top toolbar nodes (bounded & fast)
            val fallback = findUrlInToolbarFallback(root)
            if (!fallback.isNullOrBlank()) return fallback
        }

        val src = event?.source
        if (src != null) {
            val vid = src.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
            if (URL_VIEW_ID_HINT.containsMatchIn(vid)) {
                val t = src.text?.toString()?.takeIf { it.isNotBlank() }
                if (t != null && !isPlaceholderHint(t, src.hintText?.toString())) return t
            }
        }
        return null
    }

    private fun findUrlInToolbarFallback(root: AccessibilityNodeInfo): String? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 64) {
            val node = queue.removeFirst()
            visited++
            val cls = node.className?.toString().orEmpty()
            // Skip WebView content subtrees so our BFS budget always reaches bottom/top browser toolbars!
            if (cls.contains("WebView", ignoreCase = true)) continue
            val vid = node.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
            val text = node.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty() && text.length <= 512 && !isPlaceholderHint(text, node.hintText?.toString())) {
                if (URL_VIEW_ID_HINT.containsMatchIn(vid)) {
                    return text
                }
                if (cls.contains("EditText", ignoreCase = true) && DomainRules.extractHost(text) != null) {
                    return text
                }
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                if (visited + queue.size < 64) queue.addLast(child)
            }
        }
        return null
    }

    private fun collectShallowSourceText(src: AccessibilityNodeInfo?): String {
        src ?: return ""
        val sb = StringBuilder()
        src.text?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
        src.contentDescription?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
        for (i in 0 until src.childCount.coerceAtMost(4)) {
            val c = src.getChild(i) ?: continue
            c.text?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
            c.contentDescription?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
        }
        return sb.toString().trim()
    }

    private fun isPlaceholderHint(text: String, hint: String?): Boolean {
        val t = text.trim().lowercase(Locale.ROOT)
        if (!hint.isNullOrBlank() && t == hint.trim().lowercase(Locale.ROOT)) return true
        return t in PLACEHOLDER_URL_TEXTS
    }

    private fun containsQaydIdentity(norm: String): Boolean {
        if (norm.contains("com.qayd.android") || QAYD_EN_WORD_REGEX.containsMatchIn(norm)) return true
        return QAYD_AR_APP_REGEX.containsMatchIn(norm)
    }

    private fun nodeMatchesQaydArabic(root: AccessibilityNodeInfo): Boolean {
        val hits = runCatching { root.findAccessibilityNodeInfosByText("قيد") }.getOrNull().orEmpty()
        for (n in hits) {
            val raw = n.text?.toString().orEmpty()
            if (raw.contains("قَيد")) return true
            val norm = KeywordMatcher.normalizeText(raw)
            if (QAYD_AR_APP_REGEX.containsMatchIn(norm)) return true
        }
        return false
    }

    private fun nodeMatchesText(root: AccessibilityNodeInfo, needle: String): Boolean =
        runCatching { root.findAccessibilityNodeInfosByText(needle)?.isNotEmpty() == true }.getOrDefault(false)

    private fun hasAnyViewId(root: AccessibilityNodeInfo?, vararg viewIds: String): Boolean {
        root ?: return false
        return viewIds.any { id ->
            runCatching { root.findAccessibilityNodeInfosByViewId(id)?.isNotEmpty() == true }.getOrDefault(false)
        }
    }

    private fun hasFocusedEditText(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 64) {
            val n = queue.removeFirst()
            visited++
            val cls = n.className?.toString().orEmpty()
            if (cls.contains("EditText", ignoreCase = true) && (n.isFocused || !n.text.isNullOrBlank())) {
                return true
            }
            for (i in 0 until n.childCount) {
                val c = n.getChild(i) ?: continue
                if (visited + queue.size < 64) queue.addLast(c)
            }
        }
        return false
    }

    private fun hasTamperDangerCue(norm: String): Boolean {
        if (norm.isBlank()) return false
        return TAMPER_NORM_TOKENS.any { norm.contains(it) }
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
        if (!forceFullScan && now - lastTreeScanAt < 50L) {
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
        val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(viewId) }.getOrNull() ?: return null
        for (node in nodes) {
            val txt = node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
            if (txt != null && !isPlaceholderHint(txt, node.hintText?.toString())) return txt
            val cd = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
            if (cd != null && DomainRules.extractHost(cd) != null) return cd
        }
        return null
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
        // Matches standalone "قيد" for Qayd app, excluding Arabic OS status phrases like "قيد التشغيل"
        private val QAYD_AR_APP_REGEX = Regex(
            """(?<![\p{L}])قيد(?![\p{L}])(?!\s+(?:التشغيل|التثبيت|التحديث|التطوير|التقدم|التجهيز|الاستخدام|الانتظار|التحميل|العمل|الفحص|المعالجه|الايقاف|المراجعه|الارسال))"""
        )
        private val QAYD_EN_WORD_REGEX = Regex("""(?<![\p{L}])qayd(?![\p{L}])""")
        private val IME_PKG_REGEX = Regex("""inputmethod|honeyboard|swiftkey|latinime|gboard|keyboard""", RegexOption.IGNORE_CASE)
        private val URL_VIEW_ID_HINT = Regex(
            """url_bar|url_field|url_view|url_bar_title|url_edit_text|display_url|omnibar|omnibox|address_bar|location_bar|et_url|search_box_text|search_src_text|search_edit_text|searchinput""",
            RegexOption.IGNORE_CASE
        )
        private val VIDEO_URL_CUE_REGEX = Regex("""tbm=vid|udm=7|udm=39|ia=videos|iax=videos|/videos?|video\.search\.|video\.google\.|t=videos""", RegexOption.IGNORE_CASE)
        private val VIDEO_LABEL_REGEX = Regex("""video|vidéo|vídeo|видео|فيديو|مقاطع|مرئيات""", RegexOption.IGNORE_CASE)

        private val PLACEHOLDER_URL_TEXTS = setOf(
            "search or type url",
            "search or type web address",
            "search or enter address",
            "search or enter web address",
            "enter search or web address",
            "ابحث أو اكتب عنوان url",
            "ابحث أو اكتب عنوان الويب",
            "البحث أو كتابة عنوان ويب",
            "البحث أو إدخال عنوان",
            "بحث"
        )

        private val TOP_LEVEL_SETTINGS_ACTIVITIES = setOf(
            "com.android.settings.Settings",
            "com.android.settings.homepage.SettingsHomepageActivity",
            "com.samsung.android.settings.Settings",
            "com.samsung.android.settings.homepage.SettingsHomepageActivity"
        )

        private val CRITICAL_SETTINGS_CLASS_REGEX = Regex(
            """InstalledAppDetails|AppInfo|AppDetails|ApplicationDetails|AppStorageSettings|DrawOverlay|OverlaySettings|AppDrawOverlay|AppearOnTop|SystemAlertWindow|ToggleAccessibilityService|AccessibilityService|DeviceAdmin|AppNotification|ManageSpace|SpecialAccess|UsageAccess""",
            RegexOption.IGNORE_CASE
        )

        private val TAMPER_NORM_TOKENS = listOf(
            "الغاء التثبيت", "الغاء تثبيت", "uninstall", "archive", "ارشفه",
            "ايقاف اجباري", "فرض الايقاف", "force stop",
            "مسح البيانات", "clear data", "clear storage", "مسح التخزين", "محو البيانات",
            "تعطيل", "disable", "حذف", "delete", "ازاله", "remove",
            "امكانيه الوصول", "تسهيل الاستخدام", "accessibility",
            "معلومات التطبيق", "app info", "الضبط كالتطبيق الافتراضي",
            "الظهور في الاعلي", "الظهور فوق", "appear on top", "display over other apps", "السماح بالظهور",
            "استخدام قيد", "use qayd", "turn off", "ايقاف التشغيل",
            "اداره التطبيق في حال عدم استخدامه", "manage app if unused",
            "عدم السماح", "don t allow"
        )

        private val SNAPCHAT_BLOCKED_LABELS = setOf(
            "spotlight", "discover", "stories", "الأضواء", "اضواء", "الاضواء", "اكتشف", "القصص", "قصص"
        )

        private val WA_CHANNEL_LABELS = setOf(
            "find channels", "استكشاف القنوات", "تصفح القنوات", "البحث عن قنوات", "channels", "القنوات"
        )

        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var instance: QaydAccessibilityService? = null
    }
}
