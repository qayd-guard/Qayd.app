package com.qayd.android

import com.qayd.android.core.security.PartnerCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class PartnerSigningKeyTest {
    @Test
    fun derToP1363ProducesExact64BytesAndVerifiesCanonicalPayload() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()

        val pubHex = PartnerCrypto.publicKeyToXYHex(kp.public)
        assertEquals(128, pubHex.length)

        val targetHash = PartnerCrypto.sha256HexLower("{\"field\":\"blockTikTok\"}")
        val payload = PartnerCrypto.buildCanonicalDecisionPayload(
            requestCode = "A7F3C219",
            deviceCode = "0123456789ABCDEF",
            actionType = "DISABLE_SETTING",
            targetSha256 = targetHash,
            decision = "approved",
            decidedAtEpochSec = 1798541234L
        )

        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(kp.private)
        signer.update(payload.toByteArray(StandardCharsets.UTF_8))
        val p1363 = PartnerCrypto.derToP1363(signer.sign())
        assertEquals(64, p1363.size)

        val sigB64 = Base64.getEncoder().encodeToString(p1363)
        assertTrue(PartnerCrypto.verifyP1363WithXYHex(payload, sigB64, pubHex))

        // Tampered decision ("denied" instead of "approved") MUST fail verification!
        val tampered = PartnerCrypto.buildCanonicalDecisionPayload(
            requestCode = "A7F3C219",
            deviceCode = "0123456789ABCDEF",
            actionType = "DISABLE_SETTING",
            targetSha256 = targetHash,
            decision = "denied",
            decidedAtEpochSec = 1798541234L
        )
        assertFalse(PartnerCrypto.verifyP1363WithXYHex(tampered, sigB64, pubHex))
    }
}
