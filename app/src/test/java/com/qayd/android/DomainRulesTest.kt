package com.qayd.android

import com.qayd.android.core.model.DomainRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainRulesTest {
    @Test
    fun normalizeAndMatchSubdomains() {
        assertEquals("example.com", DomainRules.normalizeHost("https://www.Example.COM/path?q=1"))
        assertTrue(DomainRules.hostMatchesPattern("sub.example.com", "example.com"))
        assertFalse(DomainRules.hostMatchesPattern("notexample.com", "example.com"))
    }

    @Test
    fun blockAdultCustomAndTikTok() {
        val adult = setOf("badsite.com")
        val custom = setOf("distract.org")
        assertTrue(DomainRules.isDomainBlocked("m.badsite.com", adult, custom, blockAdult = true, blockTikTok = false))
        assertTrue(DomainRules.isDomainBlocked("www.tiktok.com", adult, custom, blockAdult = false, blockTikTok = true))
        assertTrue(DomainRules.isDomainBlocked("sub.distract.org", adult, custom, blockAdult = false, blockTikTok = false))
        assertFalse(DomainRules.isDomainBlocked("wikipedia.org", adult, custom, blockAdult = true, blockTikTok = true))
    }

    @Test
    fun safeSearchUrlRewriting() {
        assertEquals(
            "https://www.google.com/search?q=cats&safe=active",
            DomainRules.enforceSafeSearchUrl("https://www.google.com/search?q=cats")
        )
        assertNull(DomainRules.enforceSafeSearchUrl("https://www.google.com/search?q=cats&safe=active"))
        assertEquals(
            "https://safe.search.brave.com/search?q=books",
            DomainRules.enforceSafeSearchUrl("https://search.brave.com/search?q=books")
        )
        assertEquals(
            "https://duckduckgo.com/?q=news&kp=1",
            DomainRules.enforceSafeSearchUrl("https://duckduckgo.com/?q=news&kp=-2")
        )
    }

    @Test
    fun arabicImageVideoSearchRegexMatches() {
        assertTrue(DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn("صور"))
        assertTrue(DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn("فيديو"))
        assertTrue(DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn("Images"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("نتائج صور عن"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("preview tab"))
    }
}
