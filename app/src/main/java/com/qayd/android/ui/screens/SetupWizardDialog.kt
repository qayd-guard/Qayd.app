package com.qayd.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.R
import com.qayd.android.ui.HealthState
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.theme.LocalQaydPalette

@Composable
fun SetupWizardDialog(
    health: HealthState,
    onRequestAccessibility: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalQaydPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(R.drawable.qayd_app_icon),
                    contentDescription = "قَيد",
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(18.dp))
                )
                Spacer(Modifier.height(10.dp))
                Text("أهلاً بك في قَيد للأندرويد 2.0", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "محرك فوري خفيف بدون VPN وبدون تتبع: حظر كلمات بـ Aho-Corasick في كل التطبيقات والإعدادات، شاشة حظر فورية، و3 أنظمة لشريك الأمان.",
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                    color = p.textSecondary
                )
                SetupStepRow("1. خدمة إمكانية الوصول (المحرك الرئيسي)", health.accessibilityEnabled, onRequestAccessibility)
                SetupStepRow("2. مدير الجهاز (حماية ضد الإلغاء)", health.deviceAdminActive, onRequestDeviceAdmin)
                SetupStepRow("3. استثناء تحسين البطارية", health.batteryIgnored, onRequestBatteryIgnore)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("ابدأ الاستخدام", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SetupStepRow(title: String, done: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 12.sp, modifier = Modifier.weight(1f))
        PillButton(
            text = if (done) "✓ مفعّل" else "تفعيل",
            onClick = onClick,
            tone = if (done) PillTone.EMERALD else PillTone.PRIMARY,
            compact = true
        )
    }
}
