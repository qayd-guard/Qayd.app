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
        assertTrue(DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn("فيديوهات قصيرة"))
        assertTrue(DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn("Images"))
        assertTrue(DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn("Videos"))
        assertTrue(DomainRules.IMAGE_VIDEO_TAB_REGEX.containsMatchIn("Short videos"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("نتائج صور عن"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("نتائج فيديو عن"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("preview tab"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("video result for"))
    }

    @Test
    fun extractHostHandlesInvisibleBidiCharsAndBreadcrumbs() {
        assertEquals("example.com", DomainRules.extractHost("\u200Eexample.com\u200F/page"))
        assertEquals("blocked.org", DomainRules.extractHost("https://blocked.org › section › article"))
        assertEquals("sub.test.com", DomainRules.extractHost("view-source:https://sub.test.com:443/foo"))
    }

    @Test
    fun imageAndVideoSearchUrlsDetectAndStripToAllTab() {
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.google.com/search?q=cats&tbm=isch"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.google.com.sa/search?q=cars&udm=2"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.google.com/search?q=soccer&tbm=vid"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.google.com/search?q=soccer&udm=7"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.google.com/search?q=soccer&udm=39"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.bing.com/videos/search?q=cats"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://duckduckgo.com/?q=cats&iax=videos&ia=videos"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://search.brave.com/videos?q=cats"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.ecosia.org/images?q=nature"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.qwant.com/?q=news&t=videos"))
        assertFalse(DomainRules.isImageOrVideoSearchUrl("https://www.google.com/search?q=cats&safe=active"))

        assertEquals(
            "https://www.google.com/search?q=soccer&safe=active",
            DomainRules.stripImageVideoSearchUrl("https://www.google.com/search?q=soccer&tbm=vid")
        )
        assertEquals(
            "https://www.google.com.sa/search?q=cars&safe=active",
            DomainRules.stripImageVideoSearchUrl("https://www.google.com.sa/search?q=cars&udm=2")
        )
        assertEquals(
            "https://www.bing.com/search?q=cats&adlt=strict",
            DomainRules.stripImageVideoSearchUrl("https://www.bing.com/videos/search?q=cats")
        )
        assertEquals(
            "https://duckduckgo.com/?q=cats&kp=1",
            DomainRules.stripImageVideoSearchUrl("https://duckduckgo.com/?q=cats&iax=images&ia=images")
        )
    }

    @Test
    fun safeSearchEnforcesOnRegionalGoogleAndSkipsNonSearchUrls() {
        assertEquals(
            "https://www.google.com.sa/search?q=books&safe=active",
            DomainRules.enforceSafeSearchUrl("https://www.google.com.sa/search?q=books")
        )
        assertEquals(
            "https://www.google.ae/search?q=news&safe=active",
            DomainRules.enforceSafeSearchUrl("https://www.google.ae/search?q=news")
        )
        assertNull(DomainRules.enforceSafeSearchUrl("https://www.google.com/accounts?flow=oauth"))
    }

    @Test
    fun spacesInQueryStillExtractHostAndBlockVideoSearchWithoutAllTabFalsePositive() {
        assertEquals(
            "www.google.com",
            DomainRules.extractHost("https://www.google.com/search?q=hello world&udm=7")
        )
        assertNull(DomainRules.extractHost("hello world.com tutorial"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://www.google.com/search?q=funny cats&udm=7"))
        assertTrue(DomainRules.isImageOrVideoSearchUrl("https://videos.google.com/search?q=cats"))
        assertEquals(
            "https://www.google.com/search?q=funny%20cats&safe=active",
            DomainRules.stripImageVideoSearchUrl("https://www.google.com/search?q=funny cats&udm=7")
        )
        // Normal Google "All" web tab carousels MUST NOT false-positive into infinite blocking!
        assertFalse(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("Short videos"))
        assertFalse(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("فيديوهات قصيرة"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("تصفية الفيديوهات"))
        assertTrue(DomainRules.IMAGE_VIDEO_RESULT_REGEX.containsMatchIn("Any duration"))
    }
}
