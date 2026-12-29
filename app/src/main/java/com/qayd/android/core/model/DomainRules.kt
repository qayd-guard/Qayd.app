package com.qayd.android.core.model

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import java.net.URI
import java.util.Locale

data class BrowserSpec(
    val packageName: String,
    val displayName: String,
    val urlBarViewIds: List<String>
)

data class SafeSearchParam(
    val paramName: String,
    val enforcedValue: String
)

object DomainRules {
    val SUPPORTED_BROWSERS: List<BrowserSpec> = listOf(
        BrowserSpec("com.android.chrome", "Chrome", listOf("com.android.chrome:id/url_bar")),
        BrowserSpec("com.chrome.beta", "Chrome Beta", listOf("com.chrome.beta:id/url_bar")),
        BrowserSpec("com.chrome.canary", "Chrome Canary", listOf("com.chrome.canary:id/url_bar")),
        BrowserSpec("com.microsoft.emmx", "Microsoft Edge", listOf("com.microsoft.emmx:id/url_bar")),
        BrowserSpec("com.microsoft.emmx.beta", "Edge Beta", listOf("com.microsoft.emmx.beta:id/url_bar")),
        BrowserSpec("com.microsoft.emmx.canary", "Edge Canary", listOf("com.microsoft.emmx.canary:id/url_bar")),
        BrowserSpec("com.microsoft.emmx.dev", "Edge Dev", listOf("com.microsoft.emmx.dev:id/url_bar")),
        BrowserSpec("com.sec.android.app.sbrowser", "Samsung Internet", listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text")),
        BrowserSpec("com.sec.android.app.sbrowser.beta", "Samsung Internet Beta", listOf("com.sec.android.app.sbrowser.beta:id/location_bar_edit_text")),
        BrowserSpec("com.mi.globalbrowser", "Mi Browser", listOf("com.mi.globalbrowser:id/url", "com.mi.globalbrowser:id/search_hint")),
        BrowserSpec("com.yandex.browser", "Yandex Browser", listOf("com.yandex.browser:id/bro_omnibar_address_title_text", "com.yandex.browser:id/suggest_omnibox_field")),
        BrowserSpec("org.mozilla.firefox", "Firefox", listOf("org.mozilla.firefox:id/mozac_browser_toolbar_url_view", "org.mozilla.firefox:id/url_bar_title")),
        BrowserSpec("org.mozilla.rocket", "Firefox Lite", listOf("org.mozilla.rocket:id/url_bar_title")),
        BrowserSpec("com.brave.browser", "Brave", listOf("com.brave.browser:id/url_bar")),
        BrowserSpec("com.opera.browser", "Opera", listOf("com.opera.browser:id/url_field")),
        BrowserSpec("com.opera.mini.native", "Opera Mini", listOf("com.opera.mini.native:id/url_field")),
        BrowserSpec("com.duckduckgo.mobile.android", "DuckDuckGo", listOf("com.duckduckgo.mobile.android:id/omnibarTextInput")),
        BrowserSpec("com.vivaldi.browser", "Vivaldi", listOf("com.vivaldi.browser:id/url_bar")),
        BrowserSpec("org.torproject.torbrowser", "Tor Browser", listOf("org.torproject.torbrowser:id/mozac_browser_toolbar_url_view")),
        BrowserSpec("com.nationaledtech.spinbrowser", "Spin Browser", listOf("com.nationaledtech.spinbrowser:id/mozac_browser_toolbar_url_view")),
        BrowserSpec("com.ecosia.android", "Ecosia", listOf("com.ecosia.android:id/url_bar")),
        BrowserSpec("com.hsv.freeadblockerbrowser", "Free Adblocker Browser", listOf("com.hsv.freeadblockerbrowser:id/url_bar")),
        BrowserSpec("idm.internet.download.manager.plus", "1DM+", listOf("idm.internet.download.manager.plus:id/url_bar")),
        BrowserSpec("com.instantbits.cast.webvideo", "Web Video Cast", listOf("com.instantbits.cast.webvideo:id/url_bar"))
    )

    val DEFAULT_ALLOWED_BROWSER_PACKAGES: List<String> = SUPPORTED_BROWSERS.map { it.packageName }

    val SUPPORTED_BROWSER_MAP: Map<String, BrowserSpec> =
        SUPPORTED_BROWSERS.associateBy { it.packageName }

    val YOUTUBE_PACKAGES: Set<String> = setOf(
        "com.google.android.youtube",
        "com.vanced.android.youtube",
        "app.revanced.android.youtube"
    )

    val TIKTOK_PACKAGES: Set<String> = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.zhiliaoapp.musically.go"
    )

    val TIKTOK_DOMAINS: Set<String> = setOf(
        "tiktok.com", "tiktokv.com", "tiktokcdn.com", "tiktokcdn-us.com"
    )

    val WHATSAPP_PACKAGES: Set<String> = setOf(
        "com.whatsapp", "com.whatsapp.w4b"
    )

    val INSTAGRAM_PACKAGES: Set<String> = setOf(
        "com.instagram.android", "com.instagram.lite"
    )

    val FACEBOOK_PACKAGES: Set<String> = setOf(
        "com.facebook.katana", "com.facebook.lite"
    )

    val SNAPCHAT_PACKAGES: Set<String> = setOf(
        "com.snapchat.android"
    )

    val TELEGRAM_REGEX: Regex = Regex("telegram|challegram", RegexOption.IGNORE_CASE)

    val SAFE_SEARCH_PARAMS: Map<String, SafeSearchParam> = mapOf(
        "google.com" to SafeSearchParam("safe", "active"),
        "www.google.com" to SafeSearchParam("safe", "active"),
        "bing.com" to SafeSearchParam("adlt", "strict"),
        "www.bing.com" to SafeSearchParam("adlt", "strict"),
        "ecosia.org" to SafeSearchParam("sfs", "true"),
        "www.ecosia.org" to SafeSearchParam("sfs", "true"),
        "qwant.com" to SafeSearchParam("s", "2"),
        "www.qwant.com" to SafeSearchParam("s", "2"),
        "duckduckgo.com" to SafeSearchParam("kp", "1"),
        "www.duckduckgo.com" to SafeSearchParam("kp", "1"),
        "yandex.com" to SafeSearchParam("family", "yes"),
        "search.yahoo.com" to SafeSearchParam("vm", "r"),
        "video.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "images.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "in.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "in.video.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "in.images.search.yahoo.com" to SafeSearchParam("vm", "r")
    )

    // Unicode-aware boundaries so Arabic words like "صور" and "فيديو" match reliably!
    val IMAGE_VIDEO_TAB_REGEX: Regex = Regex(
        """(?<![\p{L}\p{N}])(imghp|images|videos|footage|imagens|imagenes|imágenes|immagini|vidéos|vídeos|картинки|видео|صور|الصور|فيديو|فيديوهات|مقاطع|مرئيات)(?![\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE
    )

    val IMAGE_VIDEO_RESULT_REGEX: Regex = Regex(
        """(image result for|related image|preview tab|de recherche d images pour|image associée|نتائج صور عن|صور ذات صلة|معاينة الصورة|تصفية الصور)""",
        RegexOption.IGNORE_CASE
    )

    val SEARCH_TAB_LABELS: Set<String> = setOf(
        "search", "explore", "بحث", "استكشاف", "تصفح", "rechercher", "explorer",
        "buscar", "explorar", "suche", "entdecken", "поиск", "исследовать", "bul", "keşfet"
    )

    // Essential OS apps never blocked by Focus/App blockers so calls/SMS/lockscreen always work
    val PROTECTED_SYSTEM_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.phone",
        "com.android.incallui",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.samsung.android.contacts",
        "com.samsung.android.app.contacts",
        "com.android.systemui",
        "com.android.providers.downloads",
        "com.qayd.android"
    )

    // Settings packages (including Android 12–15 Settings Intelligence search!)
    val SETTINGS_PACKAGES: Set<String> = setOf(
        "com.android.settings",
        "com.android.settings.intelligence",
        "com.google.android.settings",
        "com.google.android.settings.intelligence",
        "com.samsung.android.settings",
        "com.samsung.android.app.settings.bixby",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.vivo.permissionmanager",
        "com.huawei.systemmanager",
        "com.oneplus.security",
        "com.transsion.phonemanager"
    )

    // Package installers / uninstallers guarded for instant anti-uninstall interception
    val PACKAGE_INSTALLER_PACKAGES: Set<String> = setOf(
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.oplus.appdetail",
        "com.coloros.appmanager"
    )

    fun isAccessibilityEnabledAccurate(context: Context, serviceClassName: String): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val fromManager = runCatching {
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.any { it.id.contains(context.packageName) && it.id.contains(serviceClassName) } == true
        }.getOrDefault(false)
        if (fromManager) return true

        return runCatching {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            enabled.contains(context.packageName) && enabled.contains(serviceClassName)
        }.getOrDefault(false)
    }

    fun normalizeHost(raw: String): String {
        var h = raw.trim().lowercase(Locale.ROOT)
        if (h.startsWith("http://")) h = h.removePrefix("http://")
        if (h.startsWith("https://")) h = h.removePrefix("https://")
        h = h.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        if (h.startsWith("www.")) h = h.removePrefix("www.")
        return h.trimEnd('.', ' ')
    }

    fun hostMatchesPattern(host: String, pattern: String): Boolean {
        val h = normalizeHost(host)
        val p = normalizeHost(pattern)
        if (h.isEmpty() || p.isEmpty()) return false
        return h == p || h.endsWith(".$p")
    }

    fun extractHost(rawUrlOrText: String): String? {
        val trimmed = rawUrlOrText.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ') || !trimmed.contains('.')) return null
        val candidate = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return runCatching {
            val uri = URI(candidate)
            uri.host?.lowercase(Locale.ROOT)?.takeIf { it.contains('.') }
        }.getOrNull()
    }

    fun isDomainBlocked(
        queryDomain: String,
        adultSet: Set<String>,
        customBlocked: Set<String>,
        blockAdult: Boolean,
        blockTikTok: Boolean
    ): Boolean {
        var cur = normalizeHost(queryDomain)
        while (cur.isNotEmpty()) {
            if (cur in customBlocked) return true
            if (blockAdult && cur in adultSet) return true
            if (blockTikTok && cur in TIKTOK_DOMAINS) return true
            val dot = cur.indexOf('.')
            if (dot == -1) break
            cur = cur.substring(dot + 1)
        }
        return false
    }

    fun enforceSafeSearchUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null

        if (host == "search.brave.com") {
            val q = uri.rawQuery
            val path = uri.rawPath.orEmpty().ifEmpty { "/search" }
            return if (q.isNullOrEmpty()) "https://safe.search.brave.com$path"
            else "https://safe.search.brave.com$path?$q"
        }

        val rule = SAFE_SEARCH_PARAMS[host] ?: return null
        val rawQuery = uri.rawQuery ?: return null
        if (rawQuery.isBlank()) return null

        val pairs = rawQuery.split('&').filter { it.isNotEmpty() }
        val alreadySafe = pairs.any {
            val eq = it.indexOf('=')
            if (eq <= 0) false
            else it.substring(0, eq).equals(rule.paramName, ignoreCase = true) &&
                it.substring(eq + 1).equals(rule.enforcedValue, ignoreCase = true)
        }
        if (alreadySafe) return null

        val filtered = pairs.filterNot {
            val eq = it.indexOf('=')
            eq > 0 && it.substring(0, eq).equals(rule.paramName, ignoreCase = true)
        } + "${rule.paramName}=${rule.enforcedValue}"

        val path = uri.rawPath.orEmpty().ifEmpty { "/search" }
        return "https://$host$path?${filtered.joinToString("&")}"
    }
}
