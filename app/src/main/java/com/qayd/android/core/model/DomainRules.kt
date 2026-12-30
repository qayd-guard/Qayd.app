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
    /**
     * Exact supported browser list (no Yandex or unlisted browsers).
     * Each entry provides primary + known alternate URL bar resource IDs;
     * QaydAccessibilityService also applies a smart toolbar fallback scanner.
     */
    val SUPPORTED_BROWSERS: List<BrowserSpec> = listOf(
        BrowserSpec(
            "com.android.chrome",
            "Chrome",
            listOf("com.android.chrome:id/url_bar", "com.android.chrome:id/search_box_text")
        ),
        BrowserSpec(
            "org.mozilla.firefox",
            "Firefox",
            listOf(
                "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
                "org.mozilla.firefox:id/url_bar_title",
                "org.mozilla.firefox:id/mozac_browser_toolbar_edit_url_view"
            )
        ),
        BrowserSpec(
            "org.mozilla.rocket",
            "Firefox Lite",
            listOf(
                "org.mozilla.rocket:id/url_bar_title",
                "org.mozilla.rocket:id/display_url",
                "org.mozilla.rocket:id/url_edit_text",
                "org.mozilla.rocket:id/mozac_browser_toolbar_url_view"
            )
        ),
        BrowserSpec(
            "com.brave.browser",
            "Brave",
            listOf("com.brave.browser:id/url_bar", "com.brave.browser:id/search_box_text")
        ),
        BrowserSpec(
            "com.opera.browser",
            "Opera",
            listOf(
                "com.opera.browser:id/url_field",
                "com.opera.browser:id/url_bar_field",
                "com.opera.browser:id/address_bar"
            )
        ),
        BrowserSpec(
            "com.opera.mini.native",
            "Opera Mini",
            listOf(
                "com.opera.mini.native:id/url_field",
                "com.opera.mini.native:id/url_bar_field",
                "com.opera.mini.native:id/address_bar"
            )
        ),
        BrowserSpec(
            "com.duckduckgo.mobile.android",
            "DuckDuckGo",
            listOf(
                "com.duckduckgo.mobile.android:id/omnibarTextInput",
                "com.duckduckgo.mobile.android:id/searchInput"
            )
        ),
        BrowserSpec(
            "com.vivaldi.browser",
            "Vivaldi",
            listOf("com.vivaldi.browser:id/url_bar", "com.vivaldi.browser:id/search_box_text")
        ),
        BrowserSpec(
            "org.torproject.torbrowser",
            "Tor Browser",
            listOf(
                "org.torproject.torbrowser:id/mozac_browser_toolbar_url_view",
                "org.torproject.torbrowser:id/url_bar_title",
                "org.torproject.torbrowser:id/mozac_browser_toolbar_edit_url_view"
            )
        ),
        BrowserSpec(
            "com.nationaledtech.spinbrowser",
            "Spin",
            listOf(
                "com.nationaledtech.spinbrowser:id/mozac_browser_toolbar_url_view",
                "com.nationaledtech.spinbrowser:id/url_bar_title",
                "com.nationaledtech.spinbrowser:id/url_bar",
                "com.nationaledtech.spinbrowser:id/mozac_browser_toolbar_edit_url_view"
            )
        ),
        BrowserSpec(
            "com.ecosia.android",
            "Ecosia",
            listOf("com.ecosia.android:id/url_bar", "com.ecosia.android:id/search_box_text")
        ),
        BrowserSpec(
            "com.hsv.freeadblockerbrowser",
            "Free Adblocker Browser",
            listOf(
                "com.hsv.freeadblockerbrowser:id/url_bar",
                "com.hsv.freeadblockerbrowser:id/search_box_text",
                "com.hsv.freeadblockerbrowser:id/url_bar_title"
            )
        ),
        BrowserSpec(
            "idm.internet.download.manager",
            "1DM",
            listOf(
                "idm.internet.download.manager:id/url_bar",
                "idm.internet.download.manager:id/address_bar",
                "idm.internet.download.manager:id/search_edit_text",
                "idm.internet.download.manager:id/et_url"
            )
        ),
        BrowserSpec(
            "idm.internet.download.manager.plus",
            "\u200E1DM+\u200E",
            listOf(
                "idm.internet.download.manager.plus:id/url_bar",
                "idm.internet.download.manager.plus:id/address_bar",
                "idm.internet.download.manager.plus:id/search_edit_text",
                "idm.internet.download.manager.plus:id/et_url"
            )
        ),
        BrowserSpec(
            "com.instantbits.cast.webvideo",
            "Web Video Cast",
            listOf(
                "com.instantbits.cast.webvideo:id/url_bar",
                "com.instantbits.cast.webvideo:id/url_field",
                "com.instantbits.cast.webvideo:id/address_bar",
                "com.instantbits.cast.webvideo:id/search_src_text"
            )
        )
    )

    val DEFAULT_ALLOWED_BROWSER_PACKAGES: List<String> = SUPPORTED_BROWSERS.map { it.packageName }

    val SUPPORTED_BROWSER_MAP: Map<String, BrowserSpec> =
        SUPPORTED_BROWSERS.associateBy { it.packageName }

    val YOUTUBE_PACKAGES: Set<String> = setOf(
        "com.google.android.youtube",
        "com.vanced.android.youtube",
        "app.revanced.android.youtube",
        "app.rvx.android.youtube"
    )

    val TIKTOK_PACKAGES: Set<String> = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.zhiliaoapp.musically.go",
        "com.zhiliaoapp.musically.lite",
        "com.ss.android.ugc.aweme",
        "com.tiktok.lite.go"
    )

    val TIKTOK_DOMAINS: Set<String> = setOf(
        "tiktok.com", "tiktokv.com", "tiktokcdn.com", "tiktokcdn-us.com", "vm.tiktok.com", "vt.tiktok.com"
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

    val TELEGRAM_REGEX: Regex = Regex(
        "telegram|challegram|nekogram|cherrygram|nicegram|exteragram|ayugram|forkgram|graph\\.messenger",
        RegexOption.IGNORE_CASE
    )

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
        "www.yandex.com" to SafeSearchParam("family", "yes"),
        "yandex.ru" to SafeSearchParam("family", "yes"),
        "search.yahoo.com" to SafeSearchParam("vm", "r"),
        "video.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "images.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "in.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "in.video.search.yahoo.com" to SafeSearchParam("vm", "r"),
        "in.images.search.yahoo.com" to SafeSearchParam("vm", "r")
    )

    private val GOOGLE_REGIONAL_HOST_REGEX = Regex("""^(www\.)?google(\.[a-z]{2,3}){1,2}$""", RegexOption.IGNORE_CASE)
    private val YAHOO_SEARCH_HOST_REGEX = Regex("""^([a-z0-9-]+\.)*search\.yahoo\.[a-z.]{2,6}$""", RegexOption.IGNORE_CASE)
    private val INVISIBLE_URL_CHARS = Regex("""[\u200B-\u200F\u202A-\u202E\u2066-\u2069\uFEFF]""")

    // Unicode-aware boundaries so Arabic words like "صور", "فيديو", "فيديوهات", "فيديوهات قصيرة" match reliably!
    val IMAGE_VIDEO_TAB_REGEX: Regex = Regex(
        """(?<![\p{L}\p{N}])(imghp|images?|videos?|short\s+videos?|footage|imagens|imagenes|imágenes|vidéos?|vídeos?|картинки|видео|صور|الصور|فيديو|الفيديو|فيديوهات|الفيديوهات|فيديوهات\s+قصيره|فيديوهات\s+قصيرة|مقاطع|مقاطع\s+فيديو|مقاطع\s+الفيديو|مرئيات)(?![\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE
    )

    // Dedicated image/video search result page cues (excludes "short videos"/"فيديوهات قصيرة"
    // which also appear as carousels on Google's normal "All" results tab!)
    val IMAGE_VIDEO_RESULT_REGEX: Regex = Regex(
        """(image result for|related image|preview tab|video result for|filter videos|videos for|images for|de recherche d images pour|image associée|any duration|all durations|نتائج صور عن|نتائج الصور عن|صور ذات صلة|معاينة الصورة|تصفية الصور|نتائج فيديو عن|نتائج فيديوهات عن|نتائج الفيديو عن|تصفية الفيديوهات|مصادر الفيديو|نتائج مقاطع|أي مدة|جميع المدد)""",
        RegexOption.IGNORE_CASE
    )

    val SEARCH_TAB_LABELS: Set<String> = setOf(
        "search", "explore", "search and explore", "بحث", "استكشاف", "البحث والاستكشاف", "تصفح",
        "rechercher", "explorer", "buscar", "explorar", "suche", "entdecken", "поиск", "исследовать", "bul", "keşfet"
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

    fun cleanUrlText(raw: String): String {
        var s = INVISIBLE_URL_CHARS.replace(raw, "").trim()
        if (s.startsWith("view-source:", ignoreCase = true)) {
            s = s.substringAfter(':').trim()
        }
        // Handle Google Chrome breadcrumb format such as "example.com › path"
        if (s.contains('›')) {
            s = s.substringBefore('›').trim()
        }
        return s
    }

    fun normalizeHost(raw: String): String {
        var h = cleanUrlText(raw).lowercase(Locale.ROOT)
        if (h.startsWith("http://")) h = h.removePrefix("http://")
        if (h.startsWith("https://")) h = h.removePrefix("https://")
        h = h.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        if (h.startsWith("www.")) h = h.removePrefix("www.")
        return h.trimEnd('.', ' ', ',')
    }

    fun hostMatchesPattern(host: String, pattern: String): Boolean {
        val h = normalizeHost(host)
        val p = normalizeHost(pattern)
        if (h.isEmpty() || p.isEmpty()) return false
        return h == p || h.endsWith(".$p")
    }

    fun extractHost(rawUrlOrText: String): String? {
        val cleaned = cleanUrlText(rawUrlOrText)
        if (cleaned.isEmpty() || !cleaned.contains('.')) return null
        val withoutScheme = cleaned
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("HTTPS://").removePrefix("HTTP://")
        val authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        // Reject plain search phrases containing spaces in the host/authority part,
        // while still allowing spaces inside query/path (e.g. "google.com/search?q=hello world").
        if (authority.isEmpty() || authority.contains(' ') || !authority.contains('.')) return null
        val candidate = if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) {
            cleaned.replace(" ", "%20")
        } else {
            "https://${withoutScheme.replace(" ", "%20")}"
        }
        val parsed = runCatching {
            val uri = URI(candidate)
            uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')?.takeIf { it.contains('.') }
        }.getOrNull()
        if (parsed != null) return parsed

        val hostPart = authority.substringBefore(':').lowercase(Locale.ROOT).trimEnd('.')
        return hostPart.takeIf {
            it.contains('.') && !it.contains(' ') && it.length >= 4 &&
                it.matches(Regex("""^[a-z0-9\p{L}.-]+$"""))
        }
    }

    private fun resolveSafeSearchParam(host: String): SafeSearchParam? {
        SAFE_SEARCH_PARAMS[host]?.let { return it }
        if (GOOGLE_REGIONAL_HOST_REGEX.matches(host)) return SafeSearchParam("safe", "active")
        if (YAHOO_SEARCH_HOST_REGEX.matches(host)) return SafeSearchParam("vm", "r")
        return null
    }

    fun isImageOrVideoSearchUrl(rawUrl: String): Boolean {
        val cleaned = cleanUrlText(rawUrl)
        val host = extractHost(cleaned) ?: return false
        val withoutScheme = cleaned
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("HTTPS://").removePrefix("HTTP://")
        val withScheme = "https://${withoutScheme.replace(" ", "%20")}"
        val lower = withScheme.lowercase(Locale.ROOT)
        val uri = runCatching { URI(withScheme) }.getOrNull()
        val path = uri?.rawPath?.lowercase(Locale.ROOT) ?: lower.substringAfter(host, "").substringBefore('?')
        val query = uri?.rawQuery?.lowercase(Locale.ROOT) ?: lower.substringAfter('?', "")

        val pairs = query.split('&').filter { it.isNotEmpty() }.mapNotNull {
            val eq = it.indexOf('=')
            if (eq <= 0) null else it.substring(0, eq) to it.substring(eq + 1)
        }
        val params = pairs.toMap()

        // Google (all regional domains)
        if (GOOGLE_REGIONAL_HOST_REGEX.matches(host) ||
            host.startsWith("images.google.") ||
            host.startsWith("video.google.") ||
            host.startsWith("videos.google.")
        ) {
            val tbm = params["tbm"]
            val udm = params["udm"]
            if (tbm == "isch" || tbm == "vid" || udm == "2" || udm == "7" || udm == "39") return true
            if (path.startsWith("/imghp") || path.startsWith("/images") || path.startsWith("/videohp") || path.startsWith("/videos")) return true
            if (host.startsWith("images.google.") || host.startsWith("video.google.") || host.startsWith("videos.google.")) return true
        }
        // Bing
        if (host.endsWith("bing.com")) {
            if (path.startsWith("/images") || path.startsWith("/videos")) return true
        }
        // DuckDuckGo
        if (host.endsWith("duckduckgo.com")) {
            val ia = params["ia"]
            val iax = params["iax"]
            if (ia == "images" || ia == "videos" || iax == "images" || iax == "videos") return true
        }
        // Brave Search
        if (host.endsWith("search.brave.com")) {
            if (path.startsWith("/images") || path.startsWith("/videos") || path.startsWith("/video")) return true
        }
        // Ecosia
        if (host.endsWith("ecosia.org")) {
            if (path.startsWith("/images") || path.startsWith("/videos")) return true
        }
        // Qwant
        if (host.endsWith("qwant.com")) {
            val t = params["t"]
            if (t == "images" || t == "videos") return true
            if (path.startsWith("/images") || path.startsWith("/videos")) return true
        }
        // Yahoo Search
        if (YAHOO_SEARCH_HOST_REGEX.matches(host)) {
            if (host.startsWith("images.search.") || host.startsWith("video.search.")) return true
            if (host.contains(".images.search.") || host.contains(".video.search.")) return true
            if (path.startsWith("/images") || path.startsWith("/video")) return true
        }
        // Yandex Search (even when used inside Chrome/Firefox)
        if (host.contains("yandex.")) {
            if (path.startsWith("/images") || path.startsWith("/video")) return true
        }
        return false
    }

    /**
     * Converts an image/video search URL directly back to the "All" web search results
     * URL for the same query (with SafeSearch enforced), preventing any back-button loop!
     */
    fun stripImageVideoSearchUrl(rawUrl: String): String? {
        val cleaned = cleanUrlText(rawUrl)
        if (cleaned.isEmpty() || !isImageOrVideoSearchUrl(cleaned)) return null
        val withoutScheme = cleaned
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("HTTPS://").removePrefix("HTTP://")
        val withScheme = "https://${withoutScheme.replace(" ", "%20")}"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return "https://www.google.com/?safe=active"
        val host = uri.host?.lowercase(Locale.ROOT) ?: return "https://www.google.com/?safe=active"
        val pairs = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }

        fun keepQueryOnly(extraSafe: String? = null, dropKeys: Set<String> = emptySet()): String {
            val kept = pairs.filterNot {
                val k = it.substringBefore('=').lowercase(Locale.ROOT)
                k in dropKeys
            }.toMutableList()
            if (extraSafe != null) {
                val safeKey = extraSafe.substringBefore('=').lowercase(Locale.ROOT)
                kept.removeAll { it.substringBefore('=').equals(safeKey, ignoreCase = true) }
                kept.add(extraSafe)
            }
            return kept.joinToString("&")
        }

        // Google
        if (GOOGLE_REGIONAL_HOST_REGEX.matches(host) ||
            host.startsWith("images.google.") ||
            host.startsWith("video.google.") ||
            host.startsWith("videos.google.")
        ) {
            val targetHost = host.removePrefix("images.").removePrefix("videos.").removePrefix("video.")
            val qStr = keepQueryOnly("safe=active", setOf("tbm", "udm", "tbs", "sclient", "bih", "biw"))
            val hasQ = pairs.any { it.startsWith("q=", ignoreCase = true) }
            return if (hasQ) "https://$targetHost/search?$qStr" else "https://$targetHost/?safe=active"
        }
        // Bing
        if (host.endsWith("bing.com")) {
            val qStr = keepQueryOnly("adlt=strict", setOf("form", "qpvt", "first"))
            val hasQ = pairs.any { it.startsWith("q=", ignoreCase = true) }
            return if (hasQ) "https://www.bing.com/search?$qStr" else "https://www.bing.com/?adlt=strict"
        }
        // DuckDuckGo
        if (host.endsWith("duckduckgo.com")) {
            val qStr = keepQueryOnly("kp=1", setOf("ia", "iax"))
            val hasQ = pairs.any { it.startsWith("q=", ignoreCase = true) }
            return if (hasQ) "https://duckduckgo.com/?$qStr" else "https://duckduckgo.com/?kp=1"
        }
        // Brave Search
        if (host.endsWith("search.brave.com")) {
            val qStr = keepQueryOnly(null, emptySet())
            val hasQ = pairs.any { it.startsWith("q=", ignoreCase = true) }
            return if (hasQ) "https://safe.search.brave.com/search?$qStr" else "https://safe.search.brave.com/"
        }
        // Ecosia
        if (host.endsWith("ecosia.org")) {
            val qStr = keepQueryOnly("sfs=true", emptySet())
            val hasQ = pairs.any { it.startsWith("q=", ignoreCase = true) }
            return if (hasQ) "https://www.ecosia.org/search?$qStr" else "https://www.ecosia.org/?sfs=true"
        }
        // Qwant
        if (host.endsWith("qwant.com")) {
            val qStr = keepQueryOnly("s=2", setOf("t"))
            val hasQ = pairs.any { it.startsWith("q=", ignoreCase = true) }
            return if (hasQ) "https://www.qwant.com/?$qStr" else "https://www.qwant.com/?s=2"
        }
        // Yahoo
        if (YAHOO_SEARCH_HOST_REGEX.matches(host)) {
            val targetHost = host.replace("images.search.", "search.").replace("video.search.", "search.")
            val qStr = keepQueryOnly("vm=r", setOf("fr2", "b"))
            val hasQ = pairs.any { it.startsWith("p=", ignoreCase = true) }
            return if (hasQ) "https://$targetHost/search?$qStr" else "https://$targetHost/?vm=r"
        }
        // Yandex
        if (host.contains("yandex.")) {
            val qStr = keepQueryOnly("family=yes", setOf("rpt", "from", "lr"))
            val hasQ = pairs.any { it.startsWith("text=", ignoreCase = true) }
            return if (hasQ) "https://$host/search/?$qStr" else "https://$host/?family=yes"
        }
        return "https://www.google.com/?safe=active"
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
        val cleaned = cleanUrlText(rawUrl)
        val host = extractHost(cleaned) ?: return null
        val withoutScheme = cleaned
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("HTTPS://").removePrefix("HTTP://")
        val withScheme = "https://${withoutScheme.replace(" ", "%20")}"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null

        if (host == "search.brave.com") {
            val q = uri.rawQuery
            val path = uri.rawPath.orEmpty().ifEmpty { "/search" }
            return if (q.isNullOrEmpty()) "https://safe.search.brave.com$path"
            else "https://safe.search.brave.com$path?$q"
        }

        val rule = resolveSafeSearchParam(host) ?: return null
        val rawQuery = uri.rawQuery ?: return null
        if (rawQuery.isBlank()) return null

        val pairs = rawQuery.split('&').filter { it.isNotEmpty() }
        // Do not rewrite non-search pages without a query parameter (e.g. Google Docs/OAuth)
        val hasSearchQuery = pairs.any {
            val k = it.substringBefore('=').lowercase(Locale.ROOT)
            k == "q" || k == "p" || k == "text"
        }
        if (!hasSearchQuery) return null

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
