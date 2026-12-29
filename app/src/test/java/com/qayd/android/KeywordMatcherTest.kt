package com.qayd.android

import com.qayd.android.core.model.AppKeywordException
import com.qayd.android.core.model.CompiledKeywordEngine
import com.qayd.android.core.model.DomainKeywordException
import com.qayd.android.core.model.ExceptionMode
import com.qayd.android.core.model.KeywordMatchMode
import com.qayd.android.core.model.KeywordMatcher
import com.qayd.android.core.model.KeywordRule
import com.qayd.android.core.model.KeywordScopeMode
import com.qayd.android.core.model.QaydConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeywordMatcherTest {
    @Test
    fun containsMatchesArabicPrefixesAndObfuscation() {
        val cfg = QaydConfig(
            keywordRules = listOf(
                KeywordRule(keyword = "كوكو", matchMode = KeywordMatchMode.CONTAINS, scopeMode = KeywordScopeMode.EVERYWHERE)
            )
        )
        // Exact user-reported bug: "كوكو" inside "لاكوكو"!
        assertEquals("كوكو", KeywordMatcher.findViolation("لاكوكو", "com.android.chrome", "google.com", cfg))
        assertEquals("كوكو", KeywordMatcher.findViolation("ابحث عن لاكوكو123", "com.android.settings", null, cfg))
        // Diacritics, tatweel, zero-width obfuscation
        assertEquals("كوكو", KeywordMatcher.findViolation("كُـوكُـو", "com.android.chrome", null, cfg))
        assertEquals("كوكو", KeywordMatcher.findViolation("ك\u200Bو\u200Bك\u200Bو", "org.telegram.messenger", null, cfg))
        // Works inside Settings too!
        assertEquals("كوكو", KeywordMatcher.findViolation("اعدادات لاكوكو في النظام", "com.android.settings", null, cfg))
    }

    @Test
    fun arabicLetterUnificationWorks() {
        val cfg = QaydConfig(
            keywordRules = listOf(KeywordRule(keyword = "اباحية", matchMode = KeywordMatchMode.CONTAINS))
        )
        assertEquals("اباحية", KeywordMatcher.findViolation("إباحيه", "com.android.chrome", null, cfg))
        assertEquals("اباحية", KeywordMatcher.findViolation("أباحية", "com.android.settings", null, cfg))
    }

    @Test
    fun wholeWordModePreventsFalsePositivesWhenChosen() {
        val cfg = QaydConfig(
            keywordRules = listOf(
                KeywordRule(keyword = "sex", matchMode = KeywordMatchMode.WHOLE_WORD, scopeMode = KeywordScopeMode.EVERYWHERE)
            )
        )
        assertEquals("sex", KeywordMatcher.findViolation("what is sex ed", "com.android.chrome", null, cfg))
        assertNull(KeywordMatcher.findViolation("county of essex news", "com.android.chrome", null, cfg))
    }

    @Test
    fun onlyInAppsAndPerRuleExemptionsWork() {
        val cfg = QaydConfig(
            keywordRules = listOf(
                KeywordRule(
                    keyword = "private dns",
                    matchMode = KeywordMatchMode.CONTAINS,
                    scopeMode = KeywordScopeMode.ONLY_IN_APPS,
                    targetApps = listOf("com.android.settings")
                ),
                KeywordRule(
                    keyword = "كوكو",
                    matchMode = KeywordMatchMode.CONTAINS,
                    scopeMode = KeywordScopeMode.EVERYWHERE,
                    exemptApps = listOf("com.notes.app"),
                    exemptDomains = listOf("docs.example.org")
                )
            )
        )
        // "private dns" blocked ONLY inside Settings
        assertEquals("private dns", KeywordMatcher.findViolation("open Private DNS now", "com.android.settings", null, cfg))
        assertNull(KeywordMatcher.findViolation("learn about private dns", "com.android.chrome", "cloudflare.com", cfg))

        // "كوكو" blocked everywhere EXCEPT com.notes.app and docs.example.org
        assertEquals("كوكو", KeywordMatcher.findViolation("لاكوكو", "com.android.chrome", "example.com", cfg))
        assertNull(KeywordMatcher.findViolation("لاكوكو", "com.notes.app", null, cfg))
        assertNull(KeywordMatcher.findViolation("لاكوكو", "com.android.chrome", "sub.docs.example.org", cfg))
    }

    @Test
    fun onlyInDomainsAndBulkExceptionsWork() {
        val cfg = QaydConfig(
            keywordRules = listOf(
                KeywordRule(
                    keyword = "shorts",
                    matchMode = KeywordMatchMode.CONTAINS,
                    scopeMode = KeywordScopeMode.ONLY_IN_DOMAINS,
                    targetDomains = listOf("youtube.com")
                ),
                KeywordRule(keyword = "adultword", matchMode = KeywordMatchMode.CONTAINS)
            ),
            domainExceptions = listOf(
                DomainKeywordException("med.edu", ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS, listOf("adultword"))
            ),
            appExceptions = listOf(
                AppKeywordException("org.ide.editor", "Editor", ExceptionMode.EXEMPT_ALL_KEYWORDS)
            )
        )
        assertEquals("shorts", KeywordMatcher.findViolation("watch shorts", "com.android.chrome", "m.youtube.com", cfg))
        assertNull(KeywordMatcher.findViolation("buy shorts", "com.android.chrome", "shop.example.com", cfg))
        assertNull(KeywordMatcher.findViolation("adultword study", "com.android.chrome", "med.edu", cfg))
        assertNull(KeywordMatcher.findViolation("adultword in ide", "org.ide.editor", null, cfg))
    }

    @Test
    fun ahoCorasickScalesFastAcross500Keywords() {
        val rules = (1..500).map { KeywordRule(keyword = "forbiddenword$it", matchMode = KeywordMatchMode.CONTAINS) } +
            KeywordRule(keyword = "كوكو", matchMode = KeywordMatchMode.CONTAINS)
        val cfg = QaydConfig(keywordRules = rules)
        val engine = CompiledKeywordEngine(cfg)
        val longText = "نص عربي عادي طويل جدا للاختبار ".repeat(120) + " لاكوكو"

        val startNs = System.nanoTime()
        val hit = engine.findViolation(longText, "com.android.settings", null)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertEquals("كوكو", hit?.rule?.keyword)
        assertTrue("Expected Aho-Corasick scan under 50ms, took ${elapsedMs}ms", elapsedMs < 50.0)
    }

    @Test
    fun settingsFamilyCoversSettingsIntelligenceAndUrlEncodedArabic() {
        val cfg = QaydConfig(
            keywordRules = listOf(
                KeywordRule(
                    keyword = "onlyset",
                    matchMode = KeywordMatchMode.CONTAINS,
                    scopeMode = KeywordScopeMode.ONLY_IN_APPS,
                    targetApps = listOf("com.android.settings")
                ),
                KeywordRule(
                    keyword = "exemptset",
                    matchMode = KeywordMatchMode.CONTAINS,
                    scopeMode = KeywordScopeMode.EVERYWHERE,
                    exemptApps = listOf("com.android.settings")
                ),
                KeywordRule(keyword = "كوكو", matchMode = KeywordMatchMode.CONTAINS)
            )
        )
        // Android 12–15 Settings Search uses com.google.android.settings.intelligence
        assertEquals("onlyset", KeywordMatcher.findViolation("onlyset", "com.google.android.settings.intelligence", null, cfg))
        assertNull(KeywordMatcher.findViolation("exemptset", "com.google.android.settings.intelligence", null, cfg))
        assertNull(KeywordMatcher.findViolation("onlyset", "com.android.chrome", null, cfg))
        // URL-encoded Arabic "لاكوكو" in Chrome URL bar
        assertEquals("كوكو", KeywordMatcher.findViolation("https://example.com/?q=%D9%84%D8%A7%D9%83%D9%88%D9%83%D9%88", "com.android.chrome", "example.com", cfg))
    }
}
