package com.qayd.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Text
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
import com.qayd.android.core.model.AppRole
import com.qayd.android.ui.components.AuroraBackdrop
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.liquidClickable
import com.qayd.android.ui.theme.LocalQaydPalette

@Composable
fun RoleSelectionScreen(
    onSelectRole: (AppRole) -> Unit
) {
    val p = LocalQaydPalette.current
    Box(modifier = Modifier.fillMaxSize()) {
        AuroraBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.drawable.qayd_app_icon),
                contentDescription = "قَيد",
                modifier = Modifier
                    .size(78.dp)
                    .clip(RoundedCornerShape(22.dp))
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "أهلاً بك في قَيد",
                color = p.textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "كيف تريد استخدام التطبيق على هذا الهاتف؟",
                color = p.textSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))

            LiquidGlassCard(
                strong = true,
                modifier = Modifier.liquidClickable(pressedScale = 0.965f) { onSelectRole(AppRole.PROTECTED_ONLY) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiquidIconBadge(Icons.Rounded.Shield, p.accentEmerald, size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "حماية هذا الهاتف",
                            color = p.textPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "لتفعيل الحظر والتركيز على جوالك — ويمكنك أيضاً ربط شريك أمان أو مساندة الآخرين.",
                            color = p.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            LiquidGlassCard(
                strong = true,
                modifier = Modifier.liquidClickable(pressedScale = 0.965f) { onSelectRole(AppRole.PARTNER_ONLY) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiquidIconBadge(Icons.Rounded.Groups, p.accentSky, size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "شريك أمان فقط",
                            color = p.textPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "لا يطلب أي أذونات مراقبة أو حظر على جوالك — فقط لاستقبال طلبات أصدقائك أو عائلتك والضغط «سماح» أو «رفض».",
                            color = p.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = "يمكنك تغيير اختيارك لاحقاً في أي وقت.",
                color = p.textMuted,
                fontSize = 11.5.sp
            )
        }
    }
}
