package com.qayd.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.R
import com.qayd.android.ui.PartnerAuthUiState
import com.qayd.android.ui.components.AuroraBackdrop
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydSprings
import com.qayd.android.ui.components.QaydTextField
import com.qayd.android.ui.components.SegmentedGlass
import com.qayd.android.ui.components.liquidClickable
import com.qayd.android.ui.theme.LocalQaydPalette

/**
 * Dedicated full-screen account sign-in, sign-up, password reset, and account confirmation
 * screen for linking Qayd Partner App accountability.
 *
 * Users stay on this screen until their account is confirmed and registered — OR they
 * explicitly press the Cancel ("إلغاء") button in the top bar.
 */
@Composable
fun PartnerAccountAuthScreen(
    authState: PartnerAuthUiState,
    busy: Boolean,
    initialEmail: String = "",
    onLogin: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onResetPassword: (String) -> Unit,
    onResetState: () -> Unit,
    onCancel: () -> Unit,
    onCompleted: () -> Unit
) {
    val p = LocalQaydPalette.current
    var modeTab by remember { mutableIntStateOf(0) } // 0 = login, 1 = signup
    var forgotMode by remember { mutableStateOf(false) }
    var email by remember(initialEmail) { mutableStateOf(initialEmail) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    val handleCancel = {
        if (!busy) onCancel()
    }

    BackHandler(enabled = !busy) {
        if (forgotMode) {
            forgotMode = false
            localValidationError = null
            onResetState()
        } else {
            onCancel()
        }
    }

    val errorMsg = localValidationError ?: (authState as? PartnerAuthUiState.Error)?.message

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* Swallow background taps while auth screen is open */ }
    ) {
        AuroraBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Top bar with explicit Cancel button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.chipBg)
                        .border(1.dp, p.glassBorder, CircleShape)
                        .liquidClickable(enabled = !busy, pressedScale = 0.94f, onClick = handleCancel)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "إلغاء",
                        tint = p.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "إلغاء",
                        color = p.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "حساب شريك الأمان",
                    color = p.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )

                // Symmetry spacer
                Spacer(Modifier.width(68.dp))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.qayd_app_icon),
                    contentDescription = "قَيد",
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(22.dp))
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "ربط حساب تطبيق قَيد",
                    color = p.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "سجّل الدخول أو أنشئ حساباً جديداً وأكّده لإتمام ربط شريك الأمان وتفعيل الطلبات الفورية. يمكنك استخدام نفس البريد على أكثر من جوال أو لابتوب لحمايتها جميعاً، بينما يبقى جهاز شريك واحد فقط معتمداً للموافقة.",
                    color = p.textSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(22.dp))

                AnimatedContent(
                    targetState = authState,
                    transitionSpec = {
                        fadeIn(animationSpec = QaydSprings.SmoothFloat) togetherWith
                            fadeOut(animationSpec = QaydSprings.SmoothFloat)
                    },
                    label = "auth_step",
                    modifier = Modifier.fillMaxWidth()
                ) { state ->
                    when (state) {
                        is PartnerAuthUiState.Verified -> {
                            LiquidGlassCard(strong = true) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(p.accentEmerald.copy(alpha = 0.16f))
                                            .border(1.5.dp, p.accentEmerald.copy(alpha = 0.45f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = p.accentEmerald,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Text(
                                        text = "تم تأكيد الحساب وتسجيل الجهاز ✓",
                                        color = p.textPrimary,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = state.email,
                                        color = p.accentEmerald,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "أصبح حسابك جاهزاً الآن. اضغط «متابعة» للعودة إلى صفحة شريك الأمان وإرسال دعوة الربط.",
                                        color = p.textSecondary,
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 19.sp
                                    )
                                    Spacer(Modifier.height(18.dp))
                                    PillButton(
                                        text = "متابعة إلى شريك الأمان",
                                        onClick = onCompleted,
                                        tone = PillTone.EMERALD,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        is PartnerAuthUiState.EmailConfirmationRequired -> {
                            LiquidGlassCard(strong = true) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(p.accentSky.copy(alpha = 0.16f))
                                            .border(1.5.dp, p.accentSky.copy(alpha = 0.45f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MarkEmailRead,
                                            contentDescription = null,
                                            tint = p.accentSky,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Text(
                                        text = "أكّد بريدك الإلكتروني",
                                        color = p.textPrimary,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = state.email,
                                        color = p.accentSky,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "أرسلنا رسالة تفعيل إلى بريدك الإلكتروني (تحقق من البريد العشوائي أيضاً). افتح الرسالة واضغط رابط التأكيد، ثم عُد هنا لتسجيل الدخول.",
                                        color = p.textSecondary,
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 19.sp
                                    )
                                    Spacer(Modifier.height(18.dp))
                                    PillButton(
                                        text = "لقد أكّدت بريدي — تسجيل الدخول",
                                        onClick = {
                                            email = state.email
                                            modeTab = 0
                                            forgotMode = false
                                            localValidationError = null
                                            onResetState()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        is PartnerAuthUiState.PasswordResetSent -> {
                            LiquidGlassCard(strong = true) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MarkEmailRead,
                                        contentDescription = null,
                                        tint = p.accentEmerald,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = "أرسلنا رابط استعادة كلمة المرور",
                                        color = p.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "تحقق من بريدك (${state.email}) واتبع الرابط لتعيين كلمة مرور جديدة.",
                                        color = p.textSecondary,
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    PillButton(
                                        text = "العودة لتسجيل الدخول",
                                        onClick = {
                                            forgotMode = false
                                            modeTab = 0
                                            onResetState()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        else -> {
                            LiquidGlassCard(strong = true) {
                                if (!forgotMode) {
                                    SegmentedGlass(
                                        items = listOf("تسجيل الدخول", "حساب جديد"),
                                        selectedIndex = modeTab,
                                        onSelect = {
                                            modeTab = it
                                            localValidationError = null
                                            onResetState()
                                        }
                                    )
                                    Spacer(Modifier.height(16.dp))
                                } else {
                                    Text(
                                        text = "استعادة كلمة المرور",
                                        color = p.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "أدخل بريدك الإلكتروني وسنرسل لك رابطاً آمناً لتعيين كلمة مرور جديدة.",
                                        color = p.textMuted,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.height(14.dp))
                                }

                                QaydTextField(
                                    value = email,
                                    onValueChange = {
                                        email = it
                                        localValidationError = null
                                    },
                                    label = "البريد الإلكتروني",
                                    placeholder = "name@example.com",
                                    forceLtr = true,
                                    leadingIcon = Icons.Rounded.AlternateEmail,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    enabled = !busy
                                )

                                if (!forgotMode) {
                                    Spacer(Modifier.height(10.dp))
                                    QaydTextField(
                                        value = password,
                                        onValueChange = {
                                            password = it
                                            localValidationError = null
                                        },
                                        label = if (modeTab == 1) "كلمة المرور (6 خانات فأكثر)" else "كلمة المرور",
                                        isPassword = true,
                                        forceLtr = true,
                                        leadingIcon = Icons.Rounded.Lock,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        enabled = !busy
                                    )

                                    AnimatedVisibility(
                                        visible = modeTab == 1,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        Column {
                                            Spacer(Modifier.height(10.dp))
                                            QaydTextField(
                                                value = confirmPassword,
                                                onValueChange = {
                                                    confirmPassword = it
                                                    localValidationError = null
                                                },
                                                label = "تأكيد كلمة المرور",
                                                isPassword = true,
                                                forceLtr = true,
                                                leadingIcon = Icons.Rounded.Lock,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                                enabled = !busy
                                            )
                                        }
                                    }
                                }

                                AnimatedVisibility(
                                    visible = !errorMsg.isNullOrBlank(),
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(p.danger.copy(alpha = 0.14f))
                                            .border(1.dp, p.danger.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = p.danger,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = errorMsg.orEmpty(),
                                            color = p.danger,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                Spacer(Modifier.height(16.dp))

                                if (busy) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().height(46.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(
                                                color = p.accentSky,
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "جارٍ التحقق...",
                                                color = p.textSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                } else if (forgotMode) {
                                    PillButton(
                                        text = "إرسال رابط الاستعادة",
                                        onClick = {
                                            val clean = email.trim()
                                            if (!clean.contains('@') || !clean.contains('.')) {
                                                localValidationError = "أدخل بريداً إلكترونياً صحيحاً."
                                            } else {
                                                onResetPassword(clean)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else if (modeTab == 0) {
                                    PillButton(
                                        text = "تسجيل الدخول وتأكيد الحساب",
                                        onClick = {
                                            val clean = email.trim()
                                            when {
                                                !clean.contains('@') || !clean.contains('.') ->
                                                    localValidationError = "أدخل بريداً إلكترونياً صحيحاً."
                                                password.length < 6 ->
                                                    localValidationError = "كلمة المرور يجب أن تكون 6 خانات على الأقل."
                                                else -> onLogin(clean, password)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    PillButton(
                                        text = "إنشاء الحساب والمتابعة للتأكيد",
                                        onClick = {
                                            val clean = email.trim()
                                            when {
                                                !clean.contains('@') || !clean.contains('.') ->
                                                    localValidationError = "أدخل بريداً إلكترونياً صحيحاً."
                                                password.length < 6 ->
                                                    localValidationError = "كلمة المرور يجب أن تكون 6 خانات على الأقل."
                                                password != confirmPassword ->
                                                    localValidationError = "كلمتا المرور غير متطابقتين."
                                                else -> onSignUp(clean, password)
                                            }
                                        },
                                        tone = PillTone.EMERALD,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (forgotMode || modeTab == 0) {
                                    Spacer(Modifier.height(6.dp))
                                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        TextButton(
                                            enabled = !busy,
                                            onClick = {
                                                forgotMode = !forgotMode
                                                localValidationError = null
                                                onResetState()
                                            }
                                        ) {
                                            Text(
                                                text = if (forgotMode) "العودة لتسجيل الدخول" else "نسيت كلمة المرور؟",
                                                color = p.accentSky,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "لن تخرج من هذه الصفحة حتى يتم تأكيد الحساب وتسجيل الجهاز، أو يمكنك الضغط على «إلغاء» بالأعلى.",
                    color = p.textMuted,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp
                )
            }
        }
    }
}
