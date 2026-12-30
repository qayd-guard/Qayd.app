package com.qayd.android

import com.qayd.android.core.cloud.AuthDeepLinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthDeepLinkParserTest {
    @Test
    fun parsesFragmentTokensFromConfirmLink() {
        val uri = "qayd://auth/confirm#access_token=abc.def.ghi&refresh_token=r123&type=signup"
        val res = AuthDeepLinkParser.parse(uri)
        assertTrue(res.isAuthLink)
        assertEquals("abc.def.ghi", res.accessToken)
        assertEquals("r123", res.refreshToken)
        assertEquals("signup", res.type)
        assertEquals("", res.error)
    }

    @Test
    fun parsesExpiredErrorFromQueryOrFragment() {
        val uri = "qayd://auth/confirm?error=access_denied&error_code=otp_expired&error_description=Email+link+is+invalid+or+has+expired"
        val res = AuthDeepLinkParser.parse(uri)
        assertTrue(res.isAuthLink)
        assertEquals("access_denied", res.error)
        assertEquals("otp_expired", res.errorCode)
        assertEquals("Email link is invalid or has expired", res.errorDescription)
    }

    @Test
    fun rejectsNonAuthSchemes() {
        assertFalse(AuthDeepLinkParser.parse("https://example.com/#access_token=x").isAuthLink)
        assertFalse(AuthDeepLinkParser.parse("qayd://other/path").isAuthLink)
        assertFalse(AuthDeepLinkParser.parse("").isAuthLink)
        assertFalse(AuthDeepLinkParser.parse(null).isAuthLink)
    }
}
