package com.qayd.android

import com.qayd.android.ui.PendingSendConfirm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingSendConfirmTest {
    @Test
    fun challengeCriticalityMatchesSensitiveActionsOnly() {
        assertFalse(PendingSendConfirm.Challenge("DISABLE_FLAG", "تعطيل خيار", "{}").isCritical)
        assertFalse(PendingSendConfirm.Challenge("REMOVE_DOMAIN", "إزالة موقع", "{}").isCritical)
        assertTrue(PendingSendConfirm.Challenge("UNINSTALL", "إزالة التطبيق", "{}").isCritical)
        assertTrue(PendingSendConfirm.Challenge("UNLINK_PARTNER", "فك الارتباط", "{}").isCritical)
        assertTrue(PendingSendConfirm.Challenge("SWITCH_ACCOUNTABILITY_MODE", "تحويل الطريقة", "{}").isCritical)
    }

    @Test
    fun partnerInviteFormatsDisplayDetailCleanly() {
        val withName = PendingSendConfirm.PartnerInvite("partner@example.com", "أحمد")
        assertEquals("أحمد (partner@example.com)", withName.detail)
        assertFalse(withName.isCritical)

        val emailOnly = PendingSendConfirm.PartnerInvite("partner@example.com", "")
        assertEquals("partner@example.com", emailOnly.detail)
    }
}
