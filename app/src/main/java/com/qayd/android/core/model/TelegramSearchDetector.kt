package com.qayd.android.core.model

import java.util.Locale

/**
 * Pure-Kotlin detector for Telegram Global Search (Arabic + English, normalized).
 *
 * Solves all 4 real-world bypasses:
 *  1. Detects global search even when the keyboard is hidden and EditText lost focus.
 *  2. Normalizes Arabic hamza/diacritics/ta-marbuta so "الإتصال" == "الاتصال" etc.
 *  3. Recognizes Telegram's modern tabbed search strip (Chats / Channels / Apps / Posts / Media / Files).
 *  4. Safely allows in-chat message search and Telegram Settings search (unless global results show).
 */
object TelegramSearchDetector {

    // Normalized Arabic & English tokens (already normalized via KeywordMatcher.normalizeText)
    private val GLOBAL_SEARCH_HEADER_TOKENS = listOf(
        "global search",
        "search globally",
        "global results",
        "public posts",
        "chats and contacts",
        "search telegram",
        "بحث عام",
        "البحث العام",
        "بحث عالمي",
        "نتائج البحث العام",
        "منشورات عامه",
        "المنشورات العامه",
        "الدردشات وجهات الاتصال",
        "جهات الاتصال والدردشات",
        "البحث في تيليجرام",
        "بحث في تيليجرام"
    )

    // Telegram horizontal global-search tab bar labels (normalized)
    private val SEARCH_TAB_GROUPS = setOf(
        "chats", "channels", "posts", "apps", "media", "downloads", "links", "files", "music", "voice",
        "الدردشات", "دردشات", "القنوات", "قنوات", "المنشورات", "منشورات", "التطبيقات", "تطبيقات",
        "الوسائط", "وسائط", "التنزيلات", "تنزيلات", "الروابط", "روابط", "الملفات", "ملفات",
        "الموسيقي", "موسيقي", "الصوتيات", "الرسائل الصوتيه"
    )

    private val GLOBAL_ONLY_TABS = setOf(
        "channels", "posts", "apps", "public",
        "القنوات", "قنوات", "المنشورات", "منشورات", "التطبيقات", "تطبيقات", "عام"
    )

    private val RECENT_SECTION_TOKENS = listOf(
        "recent", "clear all", "الاخيره", "المحادثات الاخيره", "مسح الكل", "بحث اخير"
    )

    private val LOCAL_CHAT_SEARCH_HINTS = listOf(
        "search messages", "messages", "in this chat", "search in this chat",
        "بحث في الرسائل", "في الرسائل", "في هذه المحادثه", "بحث في المحادثه"
    )

    private val SINGLE_CHAT_BOTTOM_TOKENS = listOf(
        "message", "broadcast", "mute", "unmute", "join", "leave channel", "start", "restart",
        "رساله", "كتم", "الغاء الكتم", "انضمام", "مغادره القناه", "بدء", "اعاده تشغيل"
    )

    private val SETTINGS_HEADER_TOKENS = listOf(
        "settings", "الاعدادات", "data and storage", "البيانات والتخزين",
        "privacy and security", "الخصوصيه والامان", "chat settings", "اعدادات المحادثات"
    )

    private val SEARCH_HINT_EXACT = setOf(
        "search", "بحث", "البحث", "search chats", "البحث في الدردشات", "بحث في الدردشات", "search telegram"
    )

    val CLEAR_BUTTON_CD_REGEX = Regex(
        """(clear\s*text|clear\s*search|clear\s*query|\bclear\b|مسح\s*النص|مسح\s*البحث|مسح\s*الكل|^مسح$)""",
        RegexOption.IGNORE_CASE
    )

    val BACK_BUTTON_CD_REGEX = Regex(
        """(go\s*back|navigate\s*up|close\s*search|\bback\b|رجوع|الرجوع|العود[ةه]|انتقال\s*ل[أا]عل[ىي]|اغلاق\s*البحث)""",
        RegexOption.IGNORE_CASE
    )

    data class ScreenSignals(
        val screenNorm: String,
        val hasTopSearchEditText: Boolean,
        val topSearchEditTextFocused: Boolean,
        val topSearchEditTextText: String,
        val topSearchEditTextHintNorm: String,
        val hasSingleChatComposer: Boolean,
        val hasGlobalSearchTabLabelsCount: Int,
        val hasGlobalOnlyTabLabel: Boolean,
        val hasRecentSectionAndClear: Boolean,
        val hasSettingsHeader: Boolean,
        val isLocalChatSearchHint: Boolean,
        val clickedSearchIconOrGlobalTab: Boolean,
        val eventIsTypingInSearchEdit: Boolean
    )

    fun isLocalChatHint(hintNorm: String, labelNorm: String): Boolean {
        if (hintNorm.isNotEmpty() && LOCAL_CHAT_SEARCH_HINTS.any { hintNorm.contains(it) }) return true
        if (labelNorm.isNotEmpty() && (labelNorm.contains("search messages") || labelNorm.contains("بحث في الرسائل"))) return true
        return false
    }

    fun isSearchTabToken(norm: String): Boolean = norm.trim() in SEARCH_TAB_GROUPS

    fun isGlobalOnlyTabToken(norm: String): Boolean = norm.trim() in GLOBAL_ONLY_TABS

    fun isSingleChatBottomCue(norm: String): Boolean = norm.trim() in SINGLE_CHAT_BOTTOM_TOKENS

    fun isSettingsHeaderCue(norm: String): Boolean = norm.trim() in SETTINGS_HEADER_TOKENS

    fun isSearchHintCue(norm: String): Boolean = norm.trim() in SEARCH_HINT_EXACT

    fun isRecentCue(norm: String): Boolean {
        val t = norm.trim()
        return t.isNotEmpty() && RECENT_SECTION_TOKENS.any { t == it || t.contains(it) }
    }

    fun hasGlobalHeaderToken(screenNorm: String): Boolean =
        screenNorm.isNotEmpty() && GLOBAL_SEARCH_HEADER_TOKENS.any { screenNorm.contains(it) }

    fun isGlobalSearchActive(signals: ScreenSignals): Boolean {
        val hasGlobalHeader = hasGlobalHeaderToken(signals.screenNorm)

        // Never mistake clear in-chat message search for global search unless global headers/tabs appear
        if (signals.isLocalChatSearchHint && !hasGlobalHeader && !signals.hasGlobalOnlyTabLabel) {
            return false
        }

        // 1. Unmistakable Global Search section header ("Global search" / "البحث العام" / "Chats and contacts" / "Public posts")
        //    Works even when keyboard is CLOSED and EditText lost focus!
        if (hasGlobalHeader) {
            return true
        }

        // 2. Allow searching inside Telegram Settings (e.g. disabling in-app browser) when no global headers/tabs exist
        if (signals.hasSettingsHeader && !signals.hasGlobalOnlyTabLabel && !signals.hasRecentSectionAndClear) {
            return false
        }

        // 3. Modern Telegram search screen WITH horizontal global tabs (Chats + Channels/Posts/Apps/Media...)
        if (signals.hasGlobalOnlyTabLabel && (signals.hasTopSearchEditText || signals.hasGlobalSearchTabLabelsCount >= 2)) {
            return true
        }

        // 4. Global search OPEN before typing ("Recent" + "Clear all" alongside top search EditText)
        if (signals.hasTopSearchEditText && signals.hasRecentSectionAndClear && !signals.hasSingleChatComposer) {
            return true
        }

        // 5. Top search EditText with non-empty text OR focused/typing outside a single chat
        if (signals.hasTopSearchEditText && !signals.hasSingleChatComposer) {
            val isGenericSearchHint = signals.topSearchEditTextHintNorm.isEmpty() ||
                signals.topSearchEditTextHintNorm in SEARCH_HINT_EXACT
            if (isGenericSearchHint && (
                    signals.eventIsTypingInSearchEdit ||
                        signals.topSearchEditTextFocused ||
                        signals.topSearchEditTextText.trim().isNotEmpty()
                    )
            ) {
                return true
            }
        }

        // 6. User clicked Global Search magnifying glass / global tab directly outside a single chat
        if (signals.clickedSearchIconOrGlobalTab && !signals.hasSingleChatComposer && !signals.hasSettingsHeader) {
            return true
        }

        return false
    }
}
