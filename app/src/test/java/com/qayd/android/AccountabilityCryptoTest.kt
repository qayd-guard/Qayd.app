package com.qayd.android

import com.qayd.android.core.security.CryptoPrimitives
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountabilityCryptoTest {
    @Test
    fun unlockCodeIsDeterministicAndScoped() {
        val secret = "0123456789abcdef".toByteArray()
        val c1 = CryptoPrimitives.computeUnlockCode(secret, "DEV1", "REQ1", "REMOVE_KEYWORD", 1700000900L)
        val c2 = CryptoPrimitives.computeUnlockCode(secret, "DEV1", "REQ1", "REMOVE_KEYWORD", 1700000900L)
        val cOtherAction = CryptoPrimitives.computeUnlockCode(secret, "DEV1", "REQ1", "UNINSTALL", 1700000900L)

        assertEquals(8, c1.length)
        assertEquals(c1, c2)
        assertNotEquals(c1, cOtherAction)
    }

    @Test
    fun pbkdf2PinVerificationWorks() {
        val salt = CryptoPrimitives.toHex(CryptoPrimitives.randomBytes(16))
        val hash = CryptoPrimitives.hashPinPbkdf2(salt, "482910")
        assertTrue(CryptoPrimitives.verifyPin(salt, hash, "482910"))
        assertFalse(CryptoPrimitives.verifyPin(salt, hash, "482911"))
    }
}
