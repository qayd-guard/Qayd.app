package com.qayd.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.core.model.AppKeywordException
import com.qayd.android.core.model.DomainKeywordException
import com.qayd.android.core.model.DomainRules
import com.qayd.android.core.model.ExceptionMode
import com.qayd.android.core.model.KeywordMatchMode
import com.qayd.android.core.model.KeywordRule
import com.qayd.android.core.model.KeywordScopeMode
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.ui.InstalledAppItem
import com.qayd.android.ui.PendingMatcher
import com.qayd.android.ui.components.GlassChip
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidSwitch
import com.qayd.android.ui.components.PendingCancelBadge
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydCheckbox
import com.qayd.android.ui.components.QaydGlassDialog
import com.qayd.android.ui.components.QaydTextField
import com.qayd.android.ui.components.SegmentedGlass
import com.qayd.android.ui.components.liquidClickable
import com.qayd.android.ui.components.qaydTabTransition
import com.qayd.android.ui.theme.LocalQaydPalette
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlocksScreen(
    cfg: QaydConfig,
    apps: List<InstalledAppItem>,
    pending: List<PendingChallenge>,
    onSaveKeywordRule: (KeywordRule) -> Unit,
    onToggleKeywordRule: (KeywordRule, Boolean) -> Unit,
    onDeleteKeywordRule: (KeywordRule) -> Unit,
    onAddDomain: (String) -> Unit,
    onRemoveDomain: (String) -> Unit,
    onAddApp: (String) -> Unit,
    onRemoveApp: (String) -> Unit,
    onAddBrowser: (String) -> Unit,
    onRemoveBrowser: (String) -> Unit,
    onAddDomainEx: (DomainKeywordException) -> Unit,
    onRemoveDomainEx: (String) -> Unit,
    onAddAppEx: (AppKeywordException) -> Unit,
    onRemoveAppEx: (String) -> Unit,
    onCancelChallenge: (String) -> Unit
) {
    val p = LocalQaydPalette.current
    var subTab by remember { mutableIntStateOf(0) }
    var prevSubTab by remember { mutableIntStateOf(0) }
    var dialogKind by remember { mutableStateOf<String?>(null) }
    var editingRule by remember { mutableStateOf<KeywordRule?>(null) }

    fun labelForPkg(pkg: String): String =
        apps.firstOrNull { it.packageName == pkg }?.label ?: if (pkg == "com.android.settings") "الإعدادات" else pkg

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("قواعد الكلمات والحظر الذكي", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("محرك Aho-Corasick فوري يدعم كل التطبيقات والإعدادات، والجزء من الكلمة، والتخصيص الدقيق.", color = p.textMuted, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            SegmentedGlass(
                items = listOf("قواعد الكلمات", "المواقع", "التطبيقات والمتصفحات"),
                selectedIndex = subTab,
                onSelect = {
                    prevSubTab = subTab
                    subTab = it
                }
            )
        }

        AnimatedContent(
            targetState = subTab,
            transitionSpec = { qaydTabTransition(targetState >= prevSubTab) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "blocks_subtab"
        ) { activeTab ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        item(key = "rules_card") {
                            LiquidGlassCard(strong = true) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("قواعد الكلمات (${cfg.keywordRules.size})", color = p.textPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                        Text("تشديد القاعدة فوري، وإضعافها/حذفها يطلب إذن الشريك", color = p.textMuted, fontSize = 11.5.sp)
                                    }
                                    PillButton("+ قاعدة", onClick = {
                                        editingRule = null
                                        dialogKind = "rule"
                                    }, compact = true)
                                }
                                Spacer(Modifier.height(10.dp))
                                if (cfg.keywordRules.isEmpty()) {
                                    Text("لا توجد قواعد كلمات بعد. مثال: أضف «كوكو» بنوع «يحتوي» وفي «كل التطبيقات والإعدادات».", color = p.textMuted, fontSize = 12.5.sp)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        cfg.keywordRules.forEach { rule ->
                                            val rulePending = PendingMatcher.findForRule(pending, rule.id)
                                            KeywordRuleCard(
                                                rule = rule,
                                                pendingChallenge = rulePending,
                                                labelForPkg = ::labelForPkg,
                                                onToggle = { onToggleKeywordRule(rule, it) },
                                                onEdit = {
                                                    editingRule = rule
                                                    dialogKind = "rule"
                                                },
                                                onDelete = { onDeleteKeywordRule(rule) },
                                                onCancelPending = { rulePending?.let { onCancelChallenge(it.requestId) } }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "dom_ex_card") {
                            LiquidGlassCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("استثناء شامل لموقع موثوق", color = p.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                        Text("مثال: استثناء كل الكلمات أو كلمات محددة في موقع تعليمي", color = p.textMuted, fontSize = 11.sp)
                                    }
                                    PillButton("+ موقع", onClick = { dialogKind = "dom_ex" }, tone = PillTone.SOFT, compact = true)
                                }
                                Spacer(Modifier.height(8.dp))
                                if (cfg.domainExceptions.isEmpty()) {
                                    Text("لا توجد استثناءات مواقع شاملة.", color = p.textMuted, fontSize = 12.sp)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        cfg.domainExceptions.forEach { ex ->
                                            val desc = if (ex.mode == ExceptionMode.EXEMPT_ALL_KEYWORDS) "استثناء كل الكلمات"
                                            else "كلمات: ${ex.keywords.joinToString("، ")}"
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(p.chipBg)
                                                    .border(1.dp, p.glassBorderSoft, RoundedCornerShape(14.dp))
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(ex.domain, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                    Text(desc, color = p.textMuted, fontSize = 11.5.sp)
                                                }
                                                TextButton(onClick = { onRemoveDomainEx(ex.domain) }) {
                                                    Text("حذف", color = p.danger, fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "app_ex_card") {
                            LiquidGlassCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("استثناء شامل لتطبيق موثوق", color = p.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                        Text("تُعفى كلمات محددة أو كل الكلمات داخل التطبيق", color = p.textMuted, fontSize = 11.sp)
                                    }
                                    PillButton("+ تطبيق", onClick = { dialogKind = "app_ex" }, tone = PillTone.SOFT, compact = true)
                                }
                                Spacer(Modifier.height(8.dp))
                                if (cfg.appExceptions.isEmpty()) {
                                    Text("لا توجد استثناءات تطبيقات شاملة.", color = p.textMuted, fontSize = 12.sp)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        cfg.appExceptions.forEach { ex ->
                                            val desc = if (ex.mode == ExceptionMode.EXEMPT_ALL_KEYWORDS) "استثناء كل الكلمات"
                                            else "كلمات: ${ex.keywords.joinToString("، ")}"
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(p.chipBg)
                                                    .border(1.dp, p.glassBorderSoft, RoundedCornerShape(14.dp))
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(ex.label.ifBlank { ex.packageName }, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                    Text(desc, color = p.textMuted, fontSize = 11.5.sp)
                                                }
                                                TextButton(onClick = { onRemoveAppEx(ex.packageName) }) {
                                                    Text("حذف", color = p.danger, fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        item(key = "blocked_domains") {
                            LiquidGlassCard(strong = true) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("المواقع المحظورة المخصصة (${cfg.blockedDomains.size})", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Text("تُضاف فوق قاعدة المواقع الإباحية التلقائية داخل جميع المتصفحات المدعومة", color = p.textMuted, fontSize = 11.5.sp)
                                    }
                                    PillButton("+ موقع", onClick = { dialogKind = "domain" }, compact = true)
                                }
                                Spacer(Modifier.height(10.dp))
                                if (cfg.blockedDomains.isEmpty()) {
                                    Text("لا توجد مواقع مخصصة بعد.", color = p.textMuted, fontSize = 12.5.sp)
                                } else {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        cfg.blockedDomains.forEach { dom ->
                                            val ch = PendingMatcher.findForDomain(pending, dom)
                                            GlassChip(
                                                label = dom,
                                                pendingLabel = ch?.let { "طلب حذف معلّق" },
                                                onCancelPending = ch?.let { { onCancelChallenge(it.requestId) } },
                                                onRemove = { onRemoveDomain(dom) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        item(key = "blocked_apps") {
                            LiquidGlassCard(strong = true) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("التطبيقات المشتّتة المحظورة (${cfg.blockedApps.size})", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Text("يُمنع فتحها تماماً (وتُضاف التطبيقات الجديدة تلقائياً عند التفعيل)", color = p.textMuted, fontSize = 11.5.sp)
                                    }
                                    PillButton("+ تطبيق", onClick = { dialogKind = "block_app" }, compact = true)
                                }
                                Spacer(Modifier.height(10.dp))
                                if (cfg.blockedApps.isEmpty()) {
                                    Text("لا توجد تطبيقات محظورة بعد.", color = p.textMuted, fontSize = 12.5.sp)
                                } else {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        cfg.blockedApps.forEach { pkg ->
                                            val ch = PendingMatcher.findForApp(pending, pkg)
                                            GlassChip(
                                                label = labelForPkg(pkg),
                                                pendingLabel = ch?.let { "طلب حذف معلّق" },
                                                onCancelPending = ch?.let { { onCancelChallenge(it.requestId) } },
                                                onRemove = { onRemoveApp(pkg) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "allowed_browsers") {
                            LiquidGlassCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("المتصفحات المسموح بها (${cfg.allowedBrowsers.size})", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Text("المتصفحات المدعومة رسمياً فقط — يُحجب أي متصفح آخر عند تفعيل الحماية", color = p.textMuted, fontSize = 11.5.sp)
                                    }
                                    PillButton("+ متصفح", onClick = { dialogKind = "browser" }, tone = PillTone.SOFT, compact = true)
                                }
                                Spacer(Modifier.height(10.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    cfg.allowedBrowsers.forEach { pkg ->
                                        val name = DomainRules.SUPPORTED_BROWSER_MAP[pkg]?.displayName ?: pkg
                                        val ch = PendingMatcher.findForBrowser(pending, pkg)
                                        GlassChip(
                                            label = name,
                                            accent = p.accentSky,
                                            pendingLabel = ch?.let { "طلب حذف معلّق" },
                                            onCancelPending = ch?.let { { onCancelChallenge(it.requestId) } },
                                            onRemove = { onRemoveBrowser(pkg) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "blocks_spacer") { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    when (dialogKind) {
        "rule" -> KeywordRuleEditorDialog(
            initial = editingRule,
            apps = apps,
            onDismiss = { dialogKind = null; editingRule = null },
            onSave = {
                onSaveKeywordRule(it)
                dialogKind = null
                editingRule = null
            }
        )
        "domain" -> SingleInputDialog(
            title = "حظر موقع مخصص",
            label = "اسم النطاق",
            placeholder = "reddit.com",
            onDismiss = { dialogKind = null },
            onConfirm = { onAddDomain(it); dialogKind = null }
        )
        "dom_ex" -> DomainExceptionDialog(
            onDismiss = { dialogKind = null },
            onConfirm = { onAddDomainEx(it); dialogKind = null }
        )
        "app_ex" -> AppExceptionDialog(
            apps = apps,
            onDismiss = { dialogKind = null },
            onConfirm = { onAddAppEx(it); dialogKind = null }
        )
        "block_app" -> AppPickerDialog(
            title = "اختر تطبيقاً لحظره",
            apps = apps.filterNot { it.packageName in cfg.blockedApps || it.packageName in DomainRules.PROTECTED_SYSTEM_PACKAGES },
            onDismiss = { dialogKind = null },
            onPick = { onAddApp(it.packageName); dialogKind = null }
        )
        "browser" -> AppPickerDialog(
            title = "إضافة متصفح مدعوم",
            apps = DomainRules.SUPPORTED_BROWSERS
                .filterNot { it.packageName in cfg.allowedBrowsers }
                .map { InstalledAppItem(it.packageName, it.displayName) },
            onDismiss = { dialogKind = null },
            onPick = { onAddBrowser(it.packageName); dialogKind = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeywordRuleCard(
    rule: KeywordRule,
    pendingChallenge: PendingChallenge?,
    labelForPkg: (String) -> String,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCancelPending: () -> Unit
) {
    val p = LocalQaydPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.chipBg)
            .border(1.dp, if (pendingChallenge != null) p.amber.copy(alpha = 0.45f) else p.glassBorderSoft, RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "«${rule.keyword}»",
                color = p.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            LiquidSwitch(checked = rule.enabled, onCheckedChange = onToggle)
        }
        AnimatedVisibility(
            visible = pendingChallenge != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            pendingChallenge?.let { ch ->
                Box(modifier = Modifier.padding(top = 6.dp)) {
                    PendingCancelBadge(
                        label = PendingMatcher.badgeLabel(ch),
                        onCancel = onCancelPending
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniBadge(
                if (rule.matchMode == KeywordMatchMode.CONTAINS) "يحتوي (جزء من كلمة)" else "كلمة كاملة فقط",
                if (rule.matchMode == KeywordMatchMode.CONTAINS) p.accentEmerald else p.accentSky
            )
            when (rule.scopeMode) {
                KeywordScopeMode.EVERYWHERE -> MiniBadge("في كل التطبيقات والإعدادات", p.accentViolet)
                KeywordScopeMode.ONLY_IN_APPS -> MiniBadge(
                    "فقط في: ${rule.targetApps.joinToString("، ", transform = labelForPkg).ifBlank { "—" }}",
                    p.accentSky
                )
                KeywordScopeMode.ONLY_IN_DOMAINS -> MiniBadge(
                    "فقط في مواقع: ${rule.targetDomains.joinToString("، ").ifBlank { "—" }}",
                    p.accentSky
                )
            }
            if (rule.exemptApps.isNotEmpty()) {
                MiniBadge("عدا تطبيقات: ${rule.exemptApps.joinToString("، ", transform = labelForPkg)}", p.amber)
            }
            if (rule.exemptDomains.isNotEmpty()) {
                MiniBadge("عدا مواقع: ${rule.exemptDomains.joinToString("، ")}", p.amber)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onEdit) { Text("تعديل", color = p.accentSky, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            TextButton(onClick = onDelete) { Text("حذف", color = p.danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.30f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = color, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeywordRuleEditorDialog(
    initial: KeywordRule?,
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onSave: (KeywordRule) -> Unit
) {
    val p = LocalQaydPalette.current
    var keyword by remember { mutableStateOf(initial?.keyword.orEmpty()) }
    var matchMode by remember { mutableStateOf(initial?.matchMode ?: KeywordMatchMode.CONTAINS) }
    var scopeMode by remember { mutableStateOf(initial?.scopeMode ?: KeywordScopeMode.EVERYWHERE) }
    var targetApps by remember { mutableStateOf(initial?.targetApps?.toSet().orEmpty()) }
    var targetDomainsText by remember { mutableStateOf(initial?.targetDomains?.joinToString(", ").orEmpty()) }
    var exemptApps by remember { mutableStateOf(initial?.exemptApps?.toSet().orEmpty()) }
    var exemptDomainsText by remember { mutableStateOf(initial?.exemptDomains?.joinToString(", ").orEmpty()) }
    var appFilter by remember { mutableStateOf("") }

    // ALL matching apps displayed (NO .take(40) cap!), sorted Arabic first!
    val filteredApps = remember(apps, appFilter) {
        val q = appFilter.trim()
        if (q.isEmpty()) apps
        else apps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
    }

    QaydGlassDialog(
        title = if (initial == null) "إضافة قاعدة كلمة ذكية" else "تعديل قاعدة الكلمة",
        onDismiss = onDismiss,
        maxContentHeight = 540.dp,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("إلغاء", onClick = onDismiss, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                PillButton(
                    text = "حفظ القاعدة",
                    onClick = {
                        val tDomains = targetDomainsText.split(',', '،').map { DomainRules.normalizeHost(it) }.filter { it.contains('.') }
                        val eDomains = exemptDomainsText.split(',', '،').map { DomainRules.normalizeHost(it) }.filter { it.contains('.') }
                        onSave(
                            KeywordRule(
                                id = initial?.id ?: UUID.randomUUID().toString(),
                                keyword = keyword.trim(),
                                matchMode = matchMode,
                                scopeMode = scopeMode,
                                targetApps = targetApps.toList(),
                                targetDomains = tDomains,
                                exemptApps = exemptApps.toList(),
                                exemptDomains = eDomains,
                                enabled = initial?.enabled ?: true
                            )
                        )
                    },
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            QaydTextField(
                value = keyword,
                onValueChange = { keyword = it },
                label = "الكلمة أو العبارة (مثال: كوكو)",
                leadingIcon = Icons.Rounded.TextFields
            )

            Text("1) طريقة المطابقة:", color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ChoiceChip("يحتوي (يلتقط «لاكوكو»)", matchMode == KeywordMatchMode.CONTAINS, p.accentEmerald) {
                    matchMode = KeywordMatchMode.CONTAINS
                }
                ChoiceChip("كلمة كاملة فقط", matchMode == KeywordMatchMode.WHOLE_WORD, p.accentSky) {
                    matchMode = KeywordMatchMode.WHOLE_WORD
                }
            }

            Text("2) أين تُطبق القاعدة:", color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ChoiceChip("كل التطبيقات والإعدادات", scopeMode == KeywordScopeMode.EVERYWHERE, p.accentViolet) {
                    scopeMode = KeywordScopeMode.EVERYWHERE
                }
                ChoiceChip("تطبيقات محددة فقط", scopeMode == KeywordScopeMode.ONLY_IN_APPS, p.accentSky) {
                    scopeMode = KeywordScopeMode.ONLY_IN_APPS
                }
                ChoiceChip("مواقع محددة فقط", scopeMode == KeywordScopeMode.ONLY_IN_DOMAINS, p.accentSky) {
                    scopeMode = KeywordScopeMode.ONLY_IN_DOMAINS
                }
            }

            if (scopeMode == KeywordScopeMode.ONLY_IN_APPS) {
                Text("اختر التطبيقات (${targetApps.size} / ${apps.size}):", color = p.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                QaydTextField(value = appFilter, onValueChange = { appFilter = it }, label = "ابحث عن تطبيق", leadingIcon = Icons.Rounded.Search)
                ScrollableAppChecklist(
                    apps = filteredApps,
                    selectedPackages = targetApps,
                    onToggle = { pkg -> targetApps = if (pkg in targetApps) targetApps - pkg else targetApps + pkg }
                )
            }

            if (scopeMode == KeywordScopeMode.ONLY_IN_DOMAINS) {
                QaydTextField(
                    value = targetDomainsText,
                    onValueChange = { targetDomainsText = it },
                    label = "النطاقات المستهدفة (مفصولة بفاصلة)",
                    placeholder = "youtube.com, reddit.com",
                    leadingIcon = Icons.Rounded.Public,
                    singleLine = false
                )
            }

            if (scopeMode != KeywordScopeMode.ONLY_IN_APPS) {
                Text("3) استثناء تطبيقات من هذه الكلمة (اختياري):", color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                QaydTextField(value = appFilter, onValueChange = { appFilter = it }, label = "ابحث لاستثناء تطبيق", leadingIcon = Icons.Rounded.Search)
                ScrollableAppChecklist(
                    apps = filteredApps,
                    selectedPackages = exemptApps,
                    onToggle = { pkg -> exemptApps = if (pkg in exemptApps) exemptApps - pkg else exemptApps + pkg }
                )
            }

            QaydTextField(
                value = exemptDomainsText,
                onValueChange = { exemptDomainsText = it },
                label = "استثناء مواقع من هذه الكلمة (اختياري)",
                placeholder = "docs.example.com, wikipedia.org",
                leadingIcon = Icons.Rounded.Public,
                singleLine = false
            )
        }
    }
}

@Composable
private fun ScrollableAppChecklist(
    apps: List<InstalledAppItem>,
    selectedPackages: Set<String>,
    onToggle: (String) -> Unit
) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 100.dp, max = 200.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (p.isDark) Color(0x44080E1C) else Color(0x77FFFFFF))
            .border(1.dp, p.glassBorderSoft, RoundedCornerShape(16.dp))
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth().height(190.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(apps, key = { it.packageName }) { app ->
                val checked = app.packageName in selectedPackages
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidClickable(pressedScale = 0.985f) { onToggle(app.packageName) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    QaydCheckbox(checked = checked, onCheckedChange = { onToggle(app.packageName) })
                    Spacer(Modifier.width(10.dp))
                    Text(app.label, color = p.textPrimary, fontSize = 12.5.sp, fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) color else if (p.isDark) Color(0x26FFFFFF) else Color(0x140F172A))
            .border(1.dp, if (selected) Color.Transparent else if (p.isDark) Color(0x40FFFFFF) else Color(0x260F172A), CircleShape)
            .liquidClickable(pressedScale = 0.92f, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else p.textPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SingleInputDialog(
    title: String,
    label: String,
    placeholder: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var txt by remember { mutableStateOf("") }
    QaydGlassDialog(
        title = title,
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("إلغاء", onClick = onDismiss, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                PillButton("إضافة", onClick = { onConfirm(txt) }, modifier = Modifier.weight(1.2f))
            }
        }
    ) {
        QaydTextField(
            value = txt,
            onValueChange = { txt = it },
            label = label,
            placeholder = placeholder,
            forceLtr = true,
            leadingIcon = Icons.Rounded.Public
        )
    }
}

@Composable
private fun DomainExceptionDialog(
    onDismiss: () -> Unit,
    onConfirm: (DomainKeywordException) -> Unit
) {
    val p = LocalQaydPalette.current
    var domain by remember { mutableStateOf("") }
    var exemptAll by remember { mutableStateOf(false) }
    var keywords by remember { mutableStateOf("") }
    QaydGlassDialog(
        title = "استثناء شامل لموقع موثوق",
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("إلغاء", onClick = onDismiss, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                PillButton(
                    text = "حفظ / طلب إذن",
                    onClick = {
                        val norm = DomainRules.normalizeHost(domain)
                        if (norm.contains('.')) {
                            val kws = keywords.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() }
                            onConfirm(DomainKeywordException(norm, if (exemptAll) ExceptionMode.EXEMPT_ALL_KEYWORDS else ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS, kws))
                        }
                    },
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QaydTextField(value = domain, onValueChange = { domain = it }, label = "النطاق (مثال: stackoverflow.com)", leadingIcon = Icons.Rounded.Public)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().liquidClickable(pressedScale = 0.985f) { exemptAll = !exemptAll }
            ) {
                QaydCheckbox(checked = exemptAll, onCheckedChange = { exemptAll = it })
                Spacer(Modifier.width(10.dp))
                Text("استثناء جميع الكلمات في هذا الموقع", color = p.textPrimary, fontSize = 12.5.sp)
            }
            AnimatedVisibility(visible = !exemptAll) {
                QaydTextField(value = keywords, onValueChange = { keywords = it }, label = "الكلمات المستثناة (مفصولة بفاصلة)", singleLine = false)
            }
        }
    }
}

@Composable
private fun AppExceptionDialog(
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onConfirm: (AppKeywordException) -> Unit
) {
    val p = LocalQaydPalette.current
    var picked by remember { mutableStateOf(apps.firstOrNull()) }
    var exemptAll by remember { mutableStateOf(false) }
    var keywords by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    // ALL apps shown (NO .take(25) cap!), Arabic first!
    val filtered = remember(apps, search) {
        if (search.isBlank()) apps
        else apps.filter { it.label.contains(search, true) || it.packageName.contains(search, true) }
    }

    QaydGlassDialog(
        title = "استثناء شامل لتطبيق موثوق",
        onDismiss = onDismiss,
        maxContentHeight = 520.dp,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("إلغاء", onClick = onDismiss, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                PillButton(
                    text = "حفظ / طلب إذن",
                    onClick = {
                        picked?.let { app ->
                            val kws = keywords.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() }
                            onConfirm(AppKeywordException(app.packageName, app.label, if (exemptAll) ExceptionMode.EXEMPT_ALL_KEYWORDS else ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS, kws))
                        }
                    },
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QaydTextField(value = search, onValueChange = { search = it }, label = "ابحث بين جميع التطبيقات (${apps.size})", leadingIcon = Icons.Rounded.Search)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (p.isDark) Color(0x44080E1C) else Color(0x77FFFFFF))
                    .border(1.dp, p.glassBorderSoft, RoundedCornerShape(16.dp))
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(filtered, key = { it.packageName }) { item ->
                        val isPicked = picked?.packageName == item.packageName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidClickable(pressedScale = 0.985f) { picked = item }
                                .padding(vertical = 7.dp, horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QaydCheckbox(checked = isPicked, onCheckedChange = { picked = item })
                            Spacer(Modifier.width(10.dp))
                            Text(item.label, color = p.textPrimary, fontSize = 13.sp, fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().liquidClickable(pressedScale = 0.985f) { exemptAll = !exemptAll }
            ) {
                QaydCheckbox(checked = exemptAll, onCheckedChange = { exemptAll = it })
                Spacer(Modifier.width(10.dp))
                Text("استثناء جميع الكلمات داخل التطبيق", color = p.textPrimary, fontSize = 12.5.sp)
            }
            AnimatedVisibility(visible = !exemptAll) {
                QaydTextField(value = keywords, onValueChange = { keywords = it }, label = "الكلمات المستثناة (مفصولة بفاصلة)", singleLine = false)
            }
        }
    }
}

@Composable
private fun AppPickerDialog(
    title: String,
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onPick: (InstalledAppItem) -> Unit
) {
    val p = LocalQaydPalette.current
    var search by remember { mutableStateOf("") }
    val filtered = remember(apps, search) {
        if (search.isBlank()) apps else apps.filter { it.label.contains(search, true) || it.packageName.contains(search, true) }
    }
    QaydGlassDialog(
        title = title,
        onDismiss = onDismiss,
        maxContentHeight = 460.dp,
        footer = {
            PillButton("إغلاق", onClick = onDismiss, tone = PillTone.SOFT, modifier = Modifier.fillMaxWidth())
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QaydTextField(value = search, onValueChange = { search = it }, label = "بحث (${apps.size})", leadingIcon = Icons.Rounded.Search)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (p.isDark) Color(0x44080E1C) else Color(0x77FFFFFF))
                    .border(1.dp, p.glassBorderSoft, RoundedCornerShape(16.dp))
            ) {
                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("لا توجد عناصر متاحة.", color = p.textMuted, fontSize = 12.5.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(filtered, key = { it.packageName }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidClickable(pressedScale = 0.98f) { onPick(item) }
                                    .padding(vertical = 11.dp, horizontal = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(item.label, color = p.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(item.packageName, color = p.textMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
