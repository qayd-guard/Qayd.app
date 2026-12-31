package com.qayd.android

import com.qayd.android.core.model.InAppBrowserDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppBrowserDetectorTest {

    @Test
    fun blocksTelegramInternalBrowserWithDomainHeader() {
        assertTrue(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.LaunchActivity",
                hasWebView = true,
                detectedUrlFromBar = "example.com",
                chromeTextNorm = "example.com فتح في المتصفح نسخ الرابط",
                hasExplicitUrlBarViewId = false
            )
        )
    }

    @Test
    fun blocksTelegramInternalBrowserEvenWithDomainOnlyOutsideWebView() {
        assertTrue(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.LaunchActivity",
                hasWebView = true,
                detectedUrlFromBar = "news.bbc.co.uk",
                chromeTextNorm = "news.bbc.co.uk",
                hasExplicitUrlBarViewId = false
            )
        )
    }

    @Test
    fun blocksTabbyShoppingBrowserForExternalStore() {
        assertTrue(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "ai.tabby.app",
                activityClass = "ai.tabby.app.MainActivity",
                hasWebView = true,
                detectedUrlFromBar = "https://www.noon.com/saudi-ar/",
                chromeTextNorm = "noon.com",
                hasExplicitUrlBarViewId = false
            )
        )
    }

    @Test
    fun allowsTabbyCheckoutAnd3dsAndOtpScreens() {
        assertFalse(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "ai.tabby.app",
                activityClass = "ai.tabby.app.CheckoutActivity",
                hasWebView = true,
                detectedUrlFromBar = "tabby.sa",
                chromeTextNorm = "tabby.sa اتمام الشراء رقم البطاقة رمز التحقق",
                hasExplicitUrlBarViewId = false
            )
        )
        assertFalse(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "com.some.store",
                activityClass = "com.some.store.MainActivity",
                hasWebView = true,
                detectedUrlFromBar = "https://secure.checkout.com/3ds",
                chromeTextNorm = "3d secure otp verification code",
                hasExplicitUrlBarViewId = true
            )
        )
    }

    @Test
    fun ignoresPricesAndFileNamesInFallbackHostText() {
        assertFalse(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "ai.tabby.app",
                activityClass = "ai.tabby.app.MainActivity",
                hasWebView = true,
                detectedUrlFromBar = "299.00",
                chromeTextNorm = "299.00 tabby.sa",
                hasExplicitUrlBarViewId = false
            )
        )
        assertFalse(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.LaunchActivity",
                hasWebView = true,
                detectedUrlFromBar = "invoice.pdf",
                chromeTextNorm = "invoice.pdf",
                hasExplicitUrlBarViewId = false
            )
        )
    }

    @Test
    fun blocksExplicitInAppBrowserActivityAndChromeOutsideSupportedBrowsers() {
        assertTrue(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "com.instagram.android",
                activityClass = "com.instagram.inappbrowser.BrowserActivity",
                hasWebView = true,
                detectedUrlFromBar = "example.org",
                chromeTextNorm = "example.org open in browser",
                hasExplicitUrlBarViewId = false
            )
        )
        assertTrue(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "com.twitter.android",
                activityClass = "com.twitter.android.MainActivity",
                hasWebView = true,
                detectedUrlFromBar = "wikipedia.org",
                chromeTextNorm = "wikipedia.org open in chrome copy link",
                hasExplicitUrlBarViewId = false
            )
        )
    }

    @Test
    fun ignoresSupportedBrowsersAndPlainEmailWebViews() {
        assertFalse(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "com.android.chrome",
                activityClass = "org.chromium.chrome.browser.customtabs.CustomTabActivity",
                hasWebView = true,
                detectedUrlFromBar = "https://example.com",
                chromeTextNorm = "open in browser",
                hasExplicitUrlBarViewId = true
            )
        )
        assertFalse(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "com.google.android.gm",
                activityClass = "com.google.android.gm.ConversationActivity",
                hasWebView = true,
                detectedUrlFromBar = null,
                chromeTextNorm = "inbox reply forward",
                hasExplicitUrlBarViewId = false
            )
        )
        assertFalse(
            InAppBrowserDetector.isUnsupportedInAppBrowser(
                packageName = "org.telegram.messenger",
                activityClass = "org.telegram.ui.LaunchActivity",
                hasWebView = false,
                detectedUrlFromBar = null,
                chromeTextNorm = "chats contacts search",
                hasExplicitUrlBarViewId = false
            )
        )
    }
}
