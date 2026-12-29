package com.qayd.android.core.model

import org.ahocorasick.trie.Trie
import java.util.Locale

data class KeywordMatchHit(
    val rule: KeywordRule,
    val matchedToken: String
)

/**
 * High-speed O(n) multi-keyword matcher powered by robert-bor/aho-corasick (Apache-2.0).
 * Fixes all v1.0.0 flaws:
 * - Default CONTAINS mode catches "كوكو" inside "لاكوكو", "كوكو123", etc.
 * - Full Arabic normalization: removes diacritics (تشكيل), tatweel (ـ), zero-width/bidi chars,
 *   and unifies أ/إ/آ/ٱ→ا, ى→ي, ة→ه, ؤ→و, ئ→ي.
 * - Supports unified scoping per rule: EVERYWHERE, ONLY_IN_APPS, ONLY_IN_DOMAINS,
 *   plus per-rule exemptApps / exemptDomains AND bulk appExceptions / domainExceptions!
 */
class CompiledKeywordEngine(private val cfg: QaydConfig) {
    private val normalizedRuleMap = HashMap<String, MutableList<KeywordRule>>()
    private val containsTrie: Trie?
    private val wholeWordTrie: Trie?
    private val globalWhitelistNorm: List<String>

    init {
        val containsBuilder = Trie.builder()
        val wholeBuilder = Trie.builder()
        var hasContains = false
        var hasWhole = false

        cfg.keywordRules.filter { it.enabled }.forEach { rule ->
            val norm = KeywordMatcher.normalizeText(rule.keyword)
            if (norm.length < 2) return@forEach
            normalizedRuleMap.getOrPut(norm) { mutableListOf() }.add(rule)
            if (rule.matchMode == KeywordMatchMode.CONTAINS) {
                containsBuilder.addKeyword(norm)
                hasContains = true
            } else {
                wholeBuilder.addKeyword(norm)
                hasWhole = true
            }
        }

        containsTrie = if (hasContains) containsBuilder.build() else null
        wholeWordTrie = if (hasWhole) wholeBuilder.build() else null
        globalWhitelistNorm = cfg.whitelistedKeywords
            .map { KeywordMatcher.normalizeText(it) }
            .filter { it.isNotEmpty() }
    }

    fun findViolation(
        rawText: String,
        packageName: String,
        currentDomain: String?
    ): KeywordMatchHit? {
        if (!cfg.protectionEnabled || rawText.length < 2) return null
        if (containsTrie == null && wholeWordTrie == null) return null

        val pkgLower = packageName.lowercase(Locale.ROOT)
        val normDomain = currentDomain?.let { DomainRules.normalizeHost(it) }?.takeIf { it.isNotBlank() }

        // 1. Bulk App-level exemptions
        val bulkExemptKeywords = HashSet<String>()
        for (ex in cfg.appExceptions) {
            if (packageMatches(ex.packageName, pkgLower)) {
                if (ex.mode == ExceptionMode.EXEMPT_ALL_KEYWORDS) return null
                ex.keywords.forEach { kw ->
                    val n = KeywordMatcher.normalizeText(kw)
                    if (n.isNotEmpty()) bulkExemptKeywords.add(n)
                }
            }
        }

        // 2. Bulk Domain-level exemptions
        if (normDomain != null) {
            for (ex in cfg.domainExceptions) {
                if (DomainRules.hostMatchesPattern(normDomain, ex.domain)) {
                    if (ex.mode == ExceptionMode.EXEMPT_ALL_KEYWORDS) return null
                    ex.keywords.forEach { kw ->
                        val n = KeywordMatcher.normalizeText(kw)
                        if (n.isNotEmpty()) bulkExemptKeywords.add(n)
                    }
                }
            }
        }

        val normText = KeywordMatcher.normalizeText(rawText)
        if (normText.length < 2) return null

        // 3. Global phrase whitelist bypass
        if (globalWhitelistNorm.any { normText.contains(it) }) return null

        // 4. Fast single-pass Aho-Corasick scan: CONTAINS rules first (catches "كوكو" inside "لاكوكو"!)
        containsTrie?.parseText(normText)?.forEach { emit ->
            val key = emit.keyword
            if (key in bulkExemptKeywords) return@forEach
            val rules = normalizedRuleMap[key] ?: return@forEach
            for (rule in rules) {
                if (rule.matchMode != KeywordMatchMode.CONTAINS) continue
                if (isRuleActiveHere(rule, pkgLower, normDomain)) {
                    return KeywordMatchHit(rule, emit.keyword)
                }
            }
        }

        // 5. Fast single-pass Aho-Corasick scan: WHOLE_WORD rules with Unicode letter/digit checks
        wholeWordTrie?.parseText(normText)?.forEach { emit ->
            val key = emit.keyword
            if (key in bulkExemptKeywords) return@forEach
            val leftOk = emit.start == 0 || !normText[emit.start - 1].isLetterOrDigit()
            val rightIdx = emit.end + 1
            val rightOk = rightIdx >= normText.length || !normText[rightIdx].isLetterOrDigit()
            if (!leftOk || !rightOk) return@forEach

            val rules = normalizedRuleMap[key] ?: return@forEach
            for (rule in rules) {
                if (rule.matchMode != KeywordMatchMode.WHOLE_WORD) continue
                if (isRuleActiveHere(rule, pkgLower, normDomain)) {
                    return KeywordMatchHit(rule, emit.keyword)
                }
            }
        }

        return null
    }

    private fun packageMatches(entry: String, pkgLower: String): Boolean {
        val e = entry.lowercase(Locale.ROOT)
        if (e == pkgLower) return true
        // Treat Settings + Settings Intelligence search as one unified Settings family on Android 12–15
        if (e in DomainRules.SETTINGS_PACKAGES && pkgLower in DomainRules.SETTINGS_PACKAGES) return true
        return false
    }

    private fun isRuleActiveHere(
        rule: KeywordRule,
        pkgLower: String,
        normDomain: String?
    ): Boolean {
        // Per-rule exemptions take precedence
        if (rule.exemptApps.any { packageMatches(it, pkgLower) }) return false
        if (normDomain != null && rule.exemptDomains.any { DomainRules.hostMatchesPattern(normDomain, it) }) {
            return false
        }

        return when (rule.scopeMode) {
            KeywordScopeMode.EVERYWHERE -> true
            KeywordScopeMode.ONLY_IN_APPS ->
                rule.targetApps.any { packageMatches(it, pkgLower) }
            KeywordScopeMode.ONLY_IN_DOMAINS ->
                normDomain != null && rule.targetDomains.any { DomainRules.hostMatchesPattern(normDomain, it) }
        }
    }
}

object KeywordRuleGuard {
    /**
     * Returns true if updating [old] -> [updated] weakens protection in ANY way
     * (disabling, changing normalized keyword text, narrowing scope, swapping scope type,
     * removing targets, adding exemptions, or switching CONTAINS -> WHOLE_WORD).
     */
    fun isLoosening(old: KeywordRule, updated: KeywordRule): Boolean {
        if (old.enabled && !updated.enabled) return true
        if (KeywordMatcher.normalizeText(old.keyword) != KeywordMatcher.normalizeText(updated.keyword)) return true
        if (old.matchMode == KeywordMatchMode.CONTAINS && updated.matchMode == KeywordMatchMode.WHOLE_WORD) return true
        if (old.scopeMode != updated.scopeMode && updated.scopeMode != KeywordScopeMode.EVERYWHERE) return true
        if (updated.exemptApps.any { it !in old.exemptApps }) return true
        if (updated.exemptDomains.any { it !in old.exemptDomains }) return true
        if (old.scopeMode == updated.scopeMode) {
            if (old.targetApps.any { it !in updated.targetApps }) return true
            if (old.targetDomains.any { it !in updated.targetDomains }) return true
        }
        return false
    }
}

object KeywordMatcher {
    private val PUNCT_KEEP_PLUS = Regex("""[="\[\]\$%\-\\,_~`’';:!?/|^<>›&{}()]""")
    private val PUNCT_DROP_PLUS = Regex("""[+="\[\]\$%\-\\,_~`’';:!?/|^<>›&{}()]""")
    private val AGE_18_PLUS = Regex("""18\s*\+|\+18""")
    private val MULTI_SPACE = Regex("""\s+""")
    // Arabic tashkeel, superscript alef, Quranic marks, tatweel (ـ), zero-width & bidi invisibles
    private val INVISIBLE_AND_DIACRITICS = Regex("""[\u064B-\u065F\u0670\u06D6-\u06ED\u0640\u200B-\u200F\u202A-\u202E\u2066-\u2069\uFEFF]""")

    fun normalizeText(raw: String): String {
        if (raw.isBlank()) return ""
        val decoded = if (raw.contains('%')) {
            val safe = raw.replace("+", "%2B")
            runCatching { java.net.URLDecoder.decode(safe, "UTF-8") }.getOrElse {
                raw.replace("%20", " ").replace("%23", "#").replace("%2B", "+").replace("%2b", "+")
            }
        } else {
            raw
        }
        val noMarks = INVISIBLE_AND_DIACRITICS.replace(decoded, "")
        val unified = buildString(noMarks.length) {
            for (ch in noMarks) {
                when (ch) {
                    'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                    'ى' -> append('ي')
                    'ة' -> append('ه')
                    'ؤ' -> append('و')
                    'ئ' -> append('ي')
                    else -> append(ch)
                }
            }
        }
        val stripped = if (AGE_18_PLUS.containsMatchIn(unified)) {
            PUNCT_KEEP_PLUS.replace(unified, " ")
        } else {
            PUNCT_DROP_PLUS.replace(unified, " ")
        }
        return MULTI_SPACE.replace(stripped, " ").trim().lowercase(Locale.ROOT)
    }

    /** Convenience helper for one-off checks and unit tests */
    fun findViolation(
        rawText: String,
        packageName: String,
        currentDomain: String?,
        cfg: QaydConfig
    ): String? = CompiledKeywordEngine(cfg).findViolation(rawText, packageName, currentDomain)?.rule?.keyword
}
