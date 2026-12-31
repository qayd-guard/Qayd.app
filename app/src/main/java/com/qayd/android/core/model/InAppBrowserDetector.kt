package com.qayd.android.core.model

import java.util.Locale

/**
 * Pure-Kotlin detector for embedded in-app browsers (Telegram, Tabby, Instagram, X, etc.)
 * governed by the "blockUnsupportedBrowsers" setting.
 *
 * Per user preference: blocks in-app browsers ONLY when a clear URL bar / browser chrome
 * OR an explicit browser Activity is open — avoiding breaking legitimate payment checkouts,
 * 3DS banking verification, OTP, or login screens inside apps!
 */
object InAppBrowserDetector {
    private val KNOWN_BROWSER_ACTIVITY_REGEX = Regex(
        """InAppBrowser|WebViewBrowser|WebBrowserActivity|BrowserActivity|CustomTabActivity|InternalBrowser|LinkBrowser|TabBrowser|MiniBrowser|WebViewActivity|WebActivity""",
        RegexOption.IGNORE_CASE
    )

    // Explicit non-browser / checkout / auth screens that MUST NOT be blocked as unsupported browsers
    private val SAFE_ACTIVITY_CLASS_REGEX = Regex(
        """checkout|payment|billing|invoice|3ds|otp|verify|login|signin|sign_in|signup|oauth|auth|captcha|terms|privacy|policy|help|faq|support|license|about""",
        RegexOption.IGNORE_CASE
    )

    private val SAFE_TEXT_CUE_REGEX = Regex(
        """(checkout|payment\s+method|card\s+number|cvv|expiry|3d\s*secure|one[-\s]?time\s+password|otp|verification\s+code|sign\s+in\s+with|oauth|privacy\s+policy|terms\s+of\s+service|اتمام\s+الشراء|طريقه\s+الدفع|رقم\s+البطاقه|رمز\s+التحقق|كلمه\s+مرور\s+لمره\s+واحده|تاريخ\s+الانتهاء|تاكيد\s+الدفع|سياسه\s+الخصوصيه|شروط\s+الاستخدام)""",
        RegexOption.IGNORE_CASE
    )

    // Clear in-app browser toolbar cues (copy link / open in Chrome / share link / browser controls)
    private val BROWSER_CHROME_CUE_REGEX = Regex(
        """(open\s+in\s+browser|open\s+in\s+chrome|open\s+in\s+external|copy\s+link|share\s+link|switch\s+to\s+browser|فتح\s+في\s+المتصفح|فتح\s+في\s+كروم|فتح\s+خارجيا|نسخ\s+الرابط|مشاركه\s+الرابط|متصفح\s+خارجي|اعاده\s+التحميل|reload\s+page)""",
        RegexOption.IGNORE_CASE
    )

    val URL_BAR_VIEW_ID_REGEX = Regex(
        """(url_bar|address_bar|browser_url|webview_url|omnibar|omnibox|toolbar_url|location_bar|et_url|url_field|url_view|subtitle_url|link_url)""",
        RegexOption.IGNORE_CASE
    )

    private val SAFE_PAYMENT_HOSTS = setOf(
        "tabby.ai", "tabby.sa", "tamara.co", "checkout.com", "stripe.com",
        "moyasar.com", "hyperpay.com", "paytabs.com", "tap.company",
        "apple.com", "google.com", "paypal.com", "visa.com", "mastercard.com",
        "mada.com.sa", "accounts.google.com", "login.microsoftonline.com"
    )

    private val NON_WEB_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "heic", "svg", "bmp",
        "mp4", "mkv", "mov", "avi", "webm", "mp3", "wav", "m4a", "ogg", "opus",
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "json", "xml",
        "zip", "rar", "7z", "tar", "gz", "apk", "aab", "exe", "dmg"
    )

    private val REAL_TLD_REGEX = Regex("""^[a-z\p{L}]{2,24}$""", RegexOption.IGNORE_CASE)

    fun isLikelyWebHostCandidate(barText: String, hasExplicitUrlBarViewId: Boolean = false): Boolean {
        val trimmed = barText.trim()
        if (trimmed.isEmpty()) return false
        val isExplicitHttpUrl = trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)
        val rawHost = DomainRules.extractHost(trimmed) ?: return false
        return isLikelyWebDomain(rawHost, isExplicitHttpUrl, hasExplicitUrlBarViewId)
    }

    private fun isLikelyWebDomain(host: String, isExplicitHttpUrl: Boolean, hasExplicitUrlBarViewId: Boolean): Boolean {
        if (isExplicitHttpUrl || hasExplicitUrlBarViewId) return host.contains('.')
        val parts = host.split('.')
        if (parts.size < 2) return false
        val tld = parts.last().lowercase(Locale.ROOT)
        // Reject prices ("299.00"), version numbers ("v2.1"), and common file extensions ("photo.jpg")
        if (!REAL_TLD_REGEX.matches(tld)) return false
        if (tld in NON_WEB_EXTENSIONS) return false
        return parts.first().isNotEmpty()
    }

    // Domains commonly embedded directly by host apps for internal pages (ignore when checking Tabby checkout etc.)
    private fun isSafeCheckoutOrAuthHost(host: String): Boolean {
        val norm = DomainRules.normalizeHost(host)
        return SAFE_PAYMENT_HOSTS.any { norm == it || norm.endsWith(".$it") }
    }

    /**
     * Evaluates whether a non-supported app screen is currently showing an embedded in-app browser.
     *
     * @param packageName foreground app package (must NOT be in SUPPORTED_BROWSER_MAP)
     * @param activityClass class name from AccessibilityEvent (when available)
     * @param hasWebView true if a visible android.webkit.WebView node was detected
     * @param detectedUrlFromBar text extracted from a URL-bar-like node OUTSIDE the WebView
     * @param chromeTextNorm normalized text from toolbar/menu nodes OUTSIDE the WebView
     * @param hasExplicitUrlBarViewId true if the URL bar node matched URL_BAR_VIEW_ID_REGEX
     */
    fun isUnsupportedInAppBrowser(
        packageName: String,
        activityClass: String,
        hasWebView: Boolean,
        detectedUrlFromBar: String?,
        chromeTextNorm: String,
        hasExplicitUrlBarViewId: Boolean = false
    ): Boolean {
        if (packageName in DomainRules.SUPPORTED_BROWSER_MAP) return false
        if (packageName in DomainRules.SETTINGS_PACKAGES || packageName in DomainRules.PACKAGE_INSTALLER_PACKAGES) return false

        val cls = activityClass.trim()
        val barText = detectedUrlFromBar?.trim().orEmpty()
        val isExplicitHttpUrl = barText.startsWith("http://", true) || barText.startsWith("https://", true)
        val rawHost = if (barText.isNotEmpty()) DomainRules.extractHost(barText) else null
        val extractedHost = rawHost?.takeIf { isLikelyWebDomain(it, isExplicitHttpUrl, hasExplicitUrlBarViewId) }
        val isSafeCls = cls.isNotEmpty() && SAFE_ACTIVITY_CLASS_REGEX.containsMatchIn(cls)
        val isSafeText = chromeTextNorm.isNotEmpty() && SAFE_TEXT_CUE_REGEX.containsMatchIn(chromeTextNorm)
        val hasBrowserChrome = chromeTextNorm.isNotEmpty() && BROWSER_CHROME_CUE_REGEX.containsMatchIn(chromeTextNorm)

        // Never break explicit checkout / 3DS / OTP / OAuth / terms screens unless full browser chrome says "open in browser"
        if ((isSafeCls || isSafeText) && !hasBrowserChrome) {
            return false
        }

        // Case 1: Explicit in-app browser Activity (e.g. CustomTabActivity inside non-supported browser/app, InAppBrowserActivity)
        if (cls.isNotEmpty() && KNOWN_BROWSER_ACTIVITY_REGEX.containsMatchIn(cls)) {
            if (extractedHost != null && isSafeCheckoutOrAuthHost(extractedHost) && !hasBrowserChrome) {
                return false
            }
            return true
        }

        // Case 2: Clear URL bar OUTSIDE WebView paired with a visible WebView (catches Telegram, Tabby shopping browser, Instagram, X, etc.!)
        if (hasWebView && extractedHost != null) {
            // Ignore host app's own payment/OAuth domain inside checkout/auth flows
            if (isSafeCheckoutOrAuthHost(extractedHost) && !hasBrowserChrome && !hasExplicitUrlBarViewId) {
                return false
            }
            if (hasExplicitUrlBarViewId || hasBrowserChrome || isExplicitHttpUrl) {
                return true
            }
            // Also block Telegram / Tabby shopping browser when domain bar sits outside WebView alongside close/share/back controls
            val lowerPkg = packageName.lowercase(Locale.ROOT)
            if (DomainRules.TELEGRAM_REGEX.containsMatchIn(lowerPkg) || lowerPkg.contains("tabby") || lowerPkg.contains("tamara")) {
                return true
            }
        }

        // Case 3: Non-supported app explicitly displaying a URL-bar viewId with a real web URL
        if (hasExplicitUrlBarViewId && extractedHost != null) {
            if (isSafeCheckoutOrAuthHost(extractedHost) && !hasBrowserChrome) return false
            return true
        }

        return false
    }
}
