package com.qayd.android.core.model

import java.util.Locale

/**
 * Pure-Kotlin detector for in-app browsers — BOTH:
 *   1. Custom Tabs running INSIDE supported browsers (Chrome, Firefox, DuckDuckGo, Brave, Opera,
 *      Vivaldi, Ecosia, Tor, Spin, Free Adblocker Browser, 1DM, Web Video Cast).
 *   2. Embedded WebViews / native in-app browser activities inside third-party apps
 *      (Telegram, Tabby, Instagram/Facebook BrowserLite, X, Reddit, WhatsApp, etc.).
 *
 * Governed by the dedicated `blockInAppBrowsers` setting (separated from `blockUnsupportedBrowsers`
 * and OFF by default). Per user choice: STRICT mode with NO automatic checkout/3DS/OTP/login bypasses.
 */
object InAppBrowserDetector {

    // Standalone tabbed browser activities that MUST NEVER be flagged as Custom Tabs
    private val STANDALONE_BROWSER_ACTIVITY_REGEX = Regex(
        """ChromeTabbedActivity|HomeActivity|MainBrowserActivity|NormalActivity|TabbedActivity|StartupActivity""",
        RegexOption.IGNORE_CASE
    )

    // Custom Tab / external-app browser activities inside supported browsers (Chromium, Gecko, DuckDuckGo)
    private val CUSTOM_TAB_ACTIVITY_REGEX = Regex(
        """CustomTabActivity|TranslucentCustomTabActivity|AuthTabActivity|ExternalAppBrowserActivity|TrustedWebActivity|SameTaskWebApkActivity|WebappActivity|CustomTabMainActivity|customtabs""",
        RegexOption.IGNORE_CASE
    )

    // Explicit embedded in-app browser / WebView activities inside non-browser apps (Meta, Telegram, etc.)
    private val KNOWN_EMBEDDED_BROWSER_ACTIVITY_REGEX = Regex(
        """InAppBrowser|WebViewBrowser|WebBrowserActivity|BrowserActivity|BrowserLite|CustomTabActivity|InternalBrowser|LinkBrowser|TabBrowser|MiniBrowser|WebViewActivity|WebActivity|ArticleViewer|BotWebView|WebAppActivity|ChromeClient""",
        RegexOption.IGNORE_CASE
    )

    // View IDs proving a supported browser window is a Custom Tab toolbar
    val CUSTOM_TAB_TOOLBAR_VIEW_ID_REGEX = Regex(
        """(custom_tab_toolbar|custom_tabs_toolbar|custom_tab_close_button|mozac_browser_toolbar_close_button|cct_toolbar)""",
        RegexOption.IGNORE_CASE
    )

    // Close-button view IDs inside Custom Tabs (paired with absence of standalone tab switcher)
    val CUSTOM_TAB_CLOSE_VIEW_ID_REGEX = Regex(
        """(:id/close_button|:id/custom_tab_close_button|:id/mozac_browser_toolbar_close_button|:id/cct_close_button)$""",
        RegexOption.IGNORE_CASE
    )

    // View IDs proving a supported browser window is a NORMAL standalone tabbed browser (negative guard!)
    val STANDALONE_TAB_SWITCHER_VIEW_ID_REGEX = Regex(
        """(:id/tab_switcher_button|:id/home_button|:id/mozac_browser_toolbar_tab_counter|:id/counter_root|:id/tab_counter|:id/tabsmenu|:id/tabs_menu|:id/tabs_button|:id/tab_button|:id/new_tab_button|:id/toolbar_tab_switcher|:id/fire_icon_menu|:id/fireiconmenu)$""",
        RegexOption.IGNORE_CASE
    )

    // Text cues found in Custom Tab overflow menus / chrome (checked OUTSIDE WebView DOM only)
    private val CUSTOM_TAB_CHROME_CUE_REGEX = Regex(
        """(open\s+in\s+chrome|open\s+in\s+firefox|open\s+in\s+brave|open\s+in\s+duckduckgo|open\s+in\s+opera|open\s+in\s+vivaldi|open\s+in\s+ecosia|open\s+in\s+browser|powered\s+by\s+duckduckgo|running\s+in\s+chrome|فتح\s+في\s+كروم|فتح\s+في\s+chrome|فتح\s+في\s+فايرفوكس|فتح\s+في\s+firefox|فتح\s+في\s+duckduckgo|فتح\s+في\s+المتصفح)""",
        RegexOption.IGNORE_CASE
    )

    // Clear embedded browser toolbar cues (outside WebView DOM only)
    private val BROWSER_CHROME_CUE_REGEX = Regex(
        """(open\s+in\s+browser|open\s+in\s+chrome|open\s+in\s+external|open\s+in\s+duckduckgo|open\s+in\s+firefox|copy\s+link|share\s+link|switch\s+to\s+browser|instant\s+view|فتح\s+في\s+المتصفح|فتح\s+في\s+كروم|فتح\s+خارجيا|نسخ\s+الرابط|مشاركه\s+الرابط|متصفح\s+خارجي|اعاده\s+التحميل|reload\s+page|عرض\s+سريع)""",
        RegexOption.IGNORE_CASE
    )

    val URL_BAR_VIEW_ID_REGEX = Regex(
        """(url_bar|address_bar|browser_url|webview_url|omnibar|omnibox|toolbar_url|location_bar|et_url|url_field|url_view|subtitle_url|link_url|text_view_url|ig_browser_chrome_url|iab_url|browser_subtitle)""",
        RegexOption.IGNORE_CASE
    )

    private val WEBVIEW_CLASS_REGEX = Regex(
        """(WebView|XWalkView|GeckoView|SystemWebView)""",
        RegexOption.IGNORE_CASE
    )

    private val NON_WEB_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "heic", "svg", "bmp",
        "mp4", "mkv", "mov", "avi", "webm", "mp3", "wav", "m4a", "ogg", "opus",
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "json", "xml",
        "zip", "rar", "7z", "tar", "gz", "apk", "aab", "exe", "dmg"
    )

    private val REAL_TLD_REGEX = Regex("""^[a-z\p{L}]{2,24}$""", RegexOption.IGNORE_CASE)

    fun isWebViewClass(className: String): Boolean =
        className.isNotEmpty() && WEBVIEW_CLASS_REGEX.containsMatchIn(className)

    fun isLikelyWebHostCandidate(barText: String, hasExplicitUrlBarViewId: Boolean = false): Boolean {
        val trimmed = barText.trim()
        if (trimmed.isEmpty()) return false
        val isExplicitHttpUrl = trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)
        val rawHost = DomainRules.extractHost(trimmed) ?: return false
        if (isExplicitHttpUrl || hasExplicitUrlBarViewId) return rawHost.contains('.')
        val parts = rawHost.split('.')
        if (parts.size < 2) return false
        val tld = parts.last().lowercase(Locale.ROOT)
        if (!REAL_TLD_REGEX.matches(tld)) return false
        if (tld in NON_WEB_EXTENSIONS) return false
        return parts.first().isNotEmpty()
    }

    /**
     * Detects whether a SUPPORTED browser (Chrome, Firefox, DuckDuckGo, Brave, Opera, Vivaldi,
     * Ecosia, Tor, Spin, Free Adblocker, 1DM, Web Video Cast) is currently running as an
     * in-app Custom Tab launched by another app (e.g. Telegram, WhatsApp, X, Tabby).
     */
    fun isCustomTabInSupportedBrowser(
        packageName: String,
        activityClass: String,
        hasCustomTabToolbarViewId: Boolean,
        hasCloseButtonViewId: Boolean,
        hasStandaloneTabSwitcher: Boolean,
        chromeTextNorm: String
    ): Boolean {
        if (packageName !in DomainRules.SUPPORTED_BROWSER_MAP) return false

        val cls = activityClass.trim()
        val isStandaloneClass = cls.isNotEmpty() && STANDALONE_BROWSER_ACTIVITY_REGEX.containsMatchIn(cls)
        if (isStandaloneClass && !hasCustomTabToolbarViewId) {
            return false
        }

        // Case 1: Explicit Custom Tab / ExternalAppBrowser / AuthTab Activity class
        if (cls.isNotEmpty() && CUSTOM_TAB_ACTIVITY_REGEX.containsMatchIn(cls)) {
            return true
        }

        // Case 2: Explicit Custom Tab toolbar/close view ID (Chromium, Gecko, DuckDuckGo)
        if (hasCustomTabToolbarViewId) {
            return true
        }

        // Case 3: Close 'X' button present in toolbar without any standalone tab-switcher/home button
        if (hasCloseButtonViewId && !hasStandaloneTabSwitcher) {
            return true
        }

        // Case 4: Custom Tab chrome text cues (outside WebView DOM) without standalone tab switcher
        if (!hasStandaloneTabSwitcher && chromeTextNorm.isNotEmpty() && CUSTOM_TAB_CHROME_CUE_REGEX.containsMatchIn(chromeTextNorm)) {
            return true
        }

        return false
    }

    /**
     * Strictly detects embedded in-app browsers inside NON-browser apps (Telegram, Tabby,
     * Instagram, Facebook, X, Reddit, WhatsApp, etc.).
     *
     * Per user preference (STRICT mode): NO automatic checkout/3DS/OTP/login exemptions.
     */
    fun isStrictEmbeddedInAppBrowser(
        packageName: String,
        activityClass: String,
        hasVisibleWebView: Boolean,
        hasLargeVisibleWebView: Boolean,
        detectedUrlFromBar: String?,
        chromeTextNorm: String,
        hasExplicitUrlBarViewId: Boolean = false
    ): Boolean {
        if (packageName in DomainRules.SUPPORTED_BROWSER_MAP) return false
        if (packageName in DomainRules.SETTINGS_PACKAGES || packageName in DomainRules.PACKAGE_INSTALLER_PACKAGES) return false

        val cls = activityClass.trim()
        val hasLikelyHost = !detectedUrlFromBar.isNullOrBlank() &&
            isLikelyWebHostCandidate(detectedUrlFromBar, hasExplicitUrlBarViewId)
        val hasBrowserChrome = chromeTextNorm.isNotEmpty() && BROWSER_CHROME_CUE_REGEX.containsMatchIn(chromeTextNorm)

        // Case 1: Explicit embedded browser / WebView / BrowserLite / ArticleViewer / BotWebView activity
        if (cls.isNotEmpty() && KNOWN_EMBEDDED_BROWSER_ACTIVITY_REGEX.containsMatchIn(cls)) {
            return true
        }

        // Case 2: Prominent / full-screen visible WebView inside ANY app (strict — zero auto-exemptions!)
        if (hasLargeVisibleWebView) {
            return true
        }

        // Case 3: Smaller/sheet WebView paired with URL bar, domain host, or browser chrome cues
        if (hasVisibleWebView && (hasExplicitUrlBarViewId || hasLikelyHost || hasBrowserChrome)) {
            return true
        }

        // Case 4: Non-browser app exposing an explicit URL-bar viewId with a real web URL
        if (hasExplicitUrlBarViewId && hasLikelyHost) {
            return true
        }

        return false
    }

    /**
     * Helper to evaluate whether a visible WebView's screen bounds are prominent enough to block.
     * Telegram gets an even lower height threshold (15%) since normal Telegram chats never embed WebViews.
     */
    fun isWebViewProminentOnScreen(
        packageName: String,
        viewWidthPx: Int,
        viewHeightPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): Boolean {
        if (screenWidthPx <= 0 || screenHeightPx <= 0) return false
        if (viewWidthPx <= 0 || viewHeightPx <= 0) return false
        val widthRatio = viewWidthPx.toDouble() / screenWidthPx.toDouble()
        val heightRatio = viewHeightPx.toDouble() / screenHeightPx.toDouble()
        val areaRatio = widthRatio * heightRatio
        val isTelegram = DomainRules.TELEGRAM_REGEX.containsMatchIn(packageName.lowercase(Locale.ROOT))
        if (isTelegram && widthRatio >= 0.45 && heightRatio >= 0.15) {
            return true
        }
        return (widthRatio >= 0.60 && heightRatio >= 0.35) || areaRatio >= 0.25
    }
}
