package com.qayd.android

import com.qayd.android.core.model.InAppBrowserDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppBrowserDetectorTest {

    // ---------- 1. Custom Tabs inside SUPPORTED browsers ----------

    @Test
    fun blocksChromeCustomTabByActivityOrToolbarWithoutBlockingStandaloneChrome() {
        assertTrue(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.android.chrome",
                activityClass = "org.chromium.chrome.browser.customtabs.CustomTabActivity",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = false,
                hasStandaloneTabSwitcher = false,
                chromeTextNorm = ""
            )
        )
        assertTrue(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.android.chrome",
                activityClass = "org.chromium.chrome.browser.customtabs.TranslucentCustomTabActivity",
                hasCustomTabToolbarViewId = true,
                hasCloseButtonViewId = true,
                hasStandaloneTabSwitcher = false,
                chromeTextNorm = "open in chrome"
            )
        )
        // Normal standalone Chrome MUST remain allowed!
        assertFalse(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.android.chrome",
                activityClass = "org.chromium.chrome.browser.ChromeTabbedActivity",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = false,
                hasStandaloneTabSwitcher = true,
                chromeTextNorm = ""
            )
        )
    }

    @Test
    fun blocksDuckDuckGoAndFirefoxCustomTabsWhileAllowingStandalone() {
        // DuckDuckGo Custom Tab (activity class & chrome cue)
        assertTrue(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.duckduckgo.mobile.android",
                activityClass = "com.duckduckgo.customtabs.impl.CustomTabActivity",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = true,
                hasStandaloneTabSwitcher = false,
                chromeTextNorm = "powered by duckduckgo open in duckduckgo"
            )
        )
        assertTrue(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.duckduckgo.mobile.android",
                activityClass = "",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = true,
                hasStandaloneTabSwitcher = false,
                chromeTextNorm = ""
            )
        )
        // Standalone DuckDuckGo BrowserActivity with tabs switcher MUST remain allowed!
        assertFalse(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.duckduckgo.mobile.android",
                activityClass = "com.duckduckgo.app.browser.BrowserActivity",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = false,
                hasStandaloneTabSwitcher = true,
                chromeTextNorm = ""
            )
        )
        // Firefox ExternalAppBrowserActivity
        assertTrue(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "org.mozilla.firefox",
                activityClass = "org.mozilla.fenix.customtabs.ExternalAppBrowserActivity",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = true,
                hasStandaloneTabSwitcher = false,
                chromeTextNorm = ""
            )
        )
        // Standalone Firefox HomeActivity MUST remain allowed!
        assertFalse(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "org.mozilla.firefox",
                activityClass = "org.mozilla.fenix.HomeActivity",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = false,
                hasStandaloneTabSwitcher = true,
                chromeTextNorm = ""
            )
        )
    }

    @Test
    fun blocksBraveCustomTabByCueOnlyWhenNoTabSwitcher() {
        assertTrue(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.brave.browser",
                activityClass = "",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = false,
                hasStandaloneTabSwitcher = false,
                chromeTextNorm = "open in brave"
            )
        )
        assertFalse(
            InAppBrowserDetector.isCustomTabInSupportedBrowser(
                packageName = "com.brave.browser",
                activityClass = "org.chromium.chrome.browser.ChromeTabbedActivity",
                hasCustomTabToolbarViewId = false,
                hasCloseButtonViewId = false,
                hasStandaloneTabSwitcher = true,
                chromeTextNorm = "open in brave"
            )
        )
    }

    // ---------- 2. Strict embedded WebViews / native in-app browsers ----------

    @Test
    fun blocksTelegramWebViewInstantViewAndBotWebViewEvenWithoutUrlBar() {
        assertTrue(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.LaunchActivity",
                hasVisibleWebView = true,
                hasLargeVisibleWebView = true,
                detectedUrlFromBar = null,
                chromeTextNorm = "google"
            )
        )
        assertTrue(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.ArticleViewer",
                hasVisibleWebView = false,
                hasLargeVisibleWebView = false,
                detectedUrlFromBar = null,
                chromeTextNorm = ""
            )
        )
        assertTrue(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.WebviewActivity",
                hasVisibleWebView = true,
                hasLargeVisibleWebView = false,
                detectedUrlFromBar = null,
                chromeTextNorm = ""
            )
        )
        // Normal Telegram chat list (no WebView, LaunchActivity) stays allowed!
        assertFalse(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.LaunchActivity",
                hasVisibleWebView = false,
                hasLargeVisibleWebView = false,
                detectedUrlFromBar = null,
                chromeTextNorm = "chats contacts search"
            )
        )
    }

    @Test
    fun blocksInstagramBrowserLiteAndFullScreenWebViewsStrictlyWithoutAutoExemptions() {
        assertTrue(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "com.instagram.android",
                activityClass = "com.instagram.inappbrowser.BrowserLiteInMainProcessActivity",
                hasVisibleWebView = true,
                hasLargeVisibleWebView = true,
                detectedUrlFromBar = null,
                chromeTextNorm = ""
            )
        )
        // Strict mode: full-screen WebView inside Tabby/shopping/auth screen IS blocked per user choice
        assertTrue(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "ai.tabby.app",
                activityClass = "ai.tabby.app.CheckoutActivity",
                hasVisibleWebView = true,
                hasLargeVisibleWebView = true,
                detectedUrlFromBar = "tabby.sa",
                chromeTextNorm = "اتمام الشراء رمز التحقق"
            )
        )
    }

    @Test
    fun evaluatesProminentWebViewBoundsProperly() {
        // Full-screen WebView (1080x1900 on 1080x2400) -> true
        assertTrue(InAppBrowserDetector.isWebViewProminentOnScreen("ai.tabby.app", 1080, 1900, 1080, 2400))
        // Telegram half-sheet/bottom WebView (1080x500 = 20.8% height) -> true
        assertTrue(InAppBrowserDetector.isWebViewProminentOnScreen("org.telegram.messenger", 1080, 500, 1080, 2400))
        // Tiny inline ad/banner WebView (1080x120 = 5% height) -> false
        assertFalse(InAppBrowserDetector.isWebViewProminentOnScreen("com.some.app", 1080, 120, 1080, 2400))
        // Invalid/zero bounds -> false
        assertFalse(InAppBrowserDetector.isWebViewProminentOnScreen("com.some.app", 0, 0, 1080, 2400))
    }

    @Test
    fun ignoresPricesAndFilesWhenCheckingFallbackHostAndNeverMatchesSettings() {
        assertFalse(InAppBrowserDetector.isLikelyWebHostCandidate("299.00", hasExplicitUrlBarViewId = false))
        assertFalse(InAppBrowserDetector.isLikelyWebHostCandidate("invoice.pdf", hasExplicitUrlBarViewId = false))
        assertTrue(InAppBrowserDetector.isLikelyWebHostCandidate("noon.com", hasExplicitUrlBarViewId = false))
        assertTrue(InAppBrowserDetector.isLikelyWebHostCandidate("https://example.com/a", hasExplicitUrlBarViewId = false))
        assertFalse(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "com.android.settings",
                activityClass = "com.android.settings.SubSettings",
                hasVisibleWebView = true,
                hasLargeVisibleWebView = true,
                detectedUrlFromBar = "example.com",
                chromeTextNorm = ""
            )
        )
        assertFalse(
            InAppBrowserDetector.isStrictEmbeddedInAppBrowser(
                packageName = "com.android.chrome",
                activityClass = "org.chromium.chrome.browser.customtabs.CustomTabActivity",
                hasVisibleWebView = true,
                hasLargeVisibleWebView = true,
                detectedUrlFromBar = "example.com",
                chromeTextNorm = ""
            )
        )
    }
}
