package com.qayd.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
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
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.ui.InstalledAppItem
import com.qayd.android.ui.components.GlassChip
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidSwitch
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.SegmentedGlass
import com.qayd.android.ui.theme.LocalQaydPalette
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlocksScreen(
    cfg: QaydConfig,
    apps: List<InstalledAppItem>,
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
    onRemoveAppEx: (String) -> Unit
) {
    val p = LocalQaydPalette.current
    var subTab by remember { mutableIntStateOf(0) }
    var dialogKind by remember { mutableStateOf<String?>(null) }
    var editingRule by remember { mutableStateOf<KeywordRule?>(null) }

    fun labelForPkg(pkg: String): String =
        apps.firstOrNull { it.packageName == pkg }?.label ?: if (pkg == "com.android.settings") "الإعدادات" else pkg

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("قواعد الكلمات والحظر الذكي", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("محرك Aho-Corasick فوري يدعم كل التطبيقات والإعدادات، والجزء من الكلمة («كوكو» يحظر «لاكوكو»)، والتخصيص الدقيق.", color = p.textMuted, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            SegmentedGlass(
                items = listOf("قواعد الكلمات", "المواقع", "التطبيقات والمتصفحات"),
                selectedIndex = subTab,
                onSelect = { subTab = it }
            )
        }

        when (subTab) {
            0 -> {
                // Unified KeywordRule cards
                item {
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
                            Text("لا توجد قواعد كلمات بعد. مثال: أضف «كوكو» بنوع «يحتوي» وفي «كل التطبيقات والإعدادات»، أو أضف كلمة في «الإعدادات فقط».", color = p.textMuted, fontSize = 12.5.sp)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                cfg.keywordRules.forEach { rule ->
                                    KeywordRuleCard(
                                        rule = rule,
                                        labelForPkg = ::labelForPkg,
                                        onToggle = { onToggleKeywordRule(rule, it) },
                                        onEdit = {
                                            editingRule = rule
                                            dialogKind = "rule"
                                        },
                                        onDelete = { onDeleteKeywordRule(rule) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Bulk Exemptions (All/multiple keywords on a trusted site or app)
                item {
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
                item {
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
                item {
                    LiquidGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("المواقع المحظورة المخصصة", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text("تُضاف فوق قاعدة المواقع الإباحية التلقائية داخل المتصفحات", color = p.textMuted, fontSize = 11.5.sp)
                            }
                            PillButton("+ موقع", onClick = { dialogKind = "domain" }, compact = true)
                        }
                        Spacer(Modifier.height(10.dp))
                        if (cfg.blockedDomains.isEmpty()) {
                            Text("لا توجد مواقع مخصصة بعد.", color = p.textMuted, fontSize = 12.5.sp)
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                cfg.blockedDomains.forEach { dom ->
                                    GlassChip(label = dom, onRemove = { onRemoveDomain(dom) })
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                item {
                    LiquidGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("التطبيقات المشتّتة المحظورة", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
                                    GlassChip(label = labelForPkg(pkg), onRemove = { onRemoveApp(pkg) })
                                }
                            }
                        }
                    }
                }
                item {
                    LiquidGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("المتصفحات المسموح بها", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text("أي متصفح آخر يُحجب عند تفعيل منع المتصفحات غير المدعومة", color = p.textMuted, fontSize = 11.5.sp)
                            }
                            PillButton("+ متصفح", onClick = { dialogKind = "browser" }, tone = PillTone.SOFT, compact = true)
                        }
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            cfg.allowedBrowsers.forEach { pkg ->
                                val name = DomainRules.SUPPORTED_BROWSER_MAP[pkg]?.displayName ?: pkg
                                GlassChip(label = name, accent = p.accentSky, onRemove = { onRemoveBrowser(pkg) })
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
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
            label = "مثال: reddit.com",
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
    labelForPkg: (String) -> String,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalQaydPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.chipBg)
            .border(1.dp, p.glassBorderSoft, RoundedCornerShape(16.dp))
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
            TextButton(onClick = onEdit) { Text("تعديل", color = p.accentSky, fontSize = 12.sp) }
            TextButton(onClick = onDelete) { Text("حذف", color = p.danger, fontSize = 12.sp) }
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

    val filteredApps = remember(apps, appFilter) {
        val q = appFilter.trim()
        if (q.isEmpty()) apps.take(40)
        else apps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }.take(40)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (p.isDark) Color(0xFF0E172A) else Color(0xFFF6F9FE),
        titleContentColor = p.textPrimary,
        textContentColor = p.textSecondary,
        title = {
            Text(
                if (initial == null) "إضافة قاعدة كلمة ذكية" else "تعديل قاعدة الكلمة",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    label = { Text("الكلمة أو العبارة (مثال: كوكو)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("1) طريقة المطابقة:", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip("يحتوي (يلتقط «لاكوكو»)", matchMode == KeywordMatchMode.CONTAINS, p.accentEmerald) {
                        matchMode = KeywordMatchMode.CONTAINS
                    }
                    ChoiceChip("كلمة كاملة فقط", matchMode == KeywordMatchMode.WHOLE_WORD, p.accentSky) {
                        matchMode = KeywordMatchMode.WHOLE_WORD
                    }
                }

                Text("2) أين تُطبق القاعدة:", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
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
                    Text("اختر التطبيقات التي تُحظر فيها الكلمة فقط:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(value = appFilter, onValueChange = { appFilter = it }, label = { Text("بحث عن تطبيق") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    filteredApps.forEach { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                targetApps = if (app.packageName in targetApps) targetApps - app.packageName else targetApps + app.packageName
                            }
                        ) {
                            Checkbox(
                                checked = app.packageName in targetApps,
                                onCheckedChange = {
                                    targetApps = if (it) targetApps + app.packageName else targetApps - app.packageName
                                }
                            )
                            Text(app.label, fontSize = 12.5.sp)
                        }
                    }
                }

                if (scopeMode == KeywordScopeMode.ONLY_IN_DOMAINS) {
                    OutlinedTextField(
                        value = targetDomainsText,
                        onValueChange = { targetDomainsText = it },
                        label = { Text("النطاقات المستهدفة (مفصولة بفاصلة)") },
                        placeholder = { Text("youtube.com, reddit.com") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (scopeMode != KeywordScopeMode.ONLY_IN_APPS) {
                    Text("3) استثناء تطبيقات من هذه الكلمة (اختياري):", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    OutlinedTextField(value = appFilter, onValueChange = { appFilter = it }, label = { Text("ابحث لاستثناء تطبيق") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    filteredApps.take(12).forEach { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                exemptApps = if (app.packageName in exemptApps) exemptApps - app.packageName else exemptApps + app.packageName
                            }
                        ) {
                            Checkbox(
                                checked = app.packageName in exemptApps,
                                onCheckedChange = {
                                    exemptApps = if (it) exemptApps + app.packageName else exemptApps - app.packageName
                                }
                            )
                            Text(app.label, fontSize = 12.5.sp)
                        }
                    }
                }

                OutlinedTextField(
                    value = exemptDomainsText,
                    onValueChange = { exemptDomainsText = it },
                    label = { Text("استثناء مواقع من هذه الكلمة (اختياري)") },
                    placeholder = { Text("docs.example.com, wikipedia.org") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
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
            }) { Text("حفظ القاعدة", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) color else if (p.isDark) Color(0x26FFFFFF) else Color(0x140F172A))
            .border(1.dp, if (selected) Color.Transparent else if (p.isDark) Color(0x40FFFFFF) else Color(0x260F172A), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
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
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var txt by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = txt,
                onValueChange = { txt = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(txt) }) { Text("إضافة") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun DomainExceptionDialog(
    onDismiss: () -> Unit,
    onConfirm: (DomainKeywordException) -> Unit
) {
    var domain by remember { mutableStateOf("") }
    var exemptAll by remember { mutableStateOf(false) }
    var keywords by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("استثناء شامل لموقع موثوق", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("النطاق (مثال: stackoverflow.com)") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = exemptAll, onCheckedChange = { exemptAll = it })
                    Text("استثناء جميع الكلمات في هذا الموقع", fontSize = 12.5.sp)
                }
                if (!exemptAll) {
                    OutlinedTextField(value = keywords, onValueChange = { keywords = it }, label = { Text("الكلمات المستثناة (مفصولة بفاصلة)") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val norm = DomainRules.normalizeHost(domain)
                if (norm.contains('.')) {
                    val kws = keywords.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() }
                    onConfirm(DomainKeywordException(norm, if (exemptAll) ExceptionMode.EXEMPT_ALL_KEYWORDS else ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS, kws))
                }
            }) { Text("حفظ / طلب إذن") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AppExceptionDialog(
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onConfirm: (AppKeywordException) -> Unit
) {
    var picked by remember { mutableStateOf(apps.firstOrNull()) }
    var exemptAll by remember { mutableStateOf(false) }
    var keywords by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val filtered = remember(apps, search) {
        if (search.isBlank()) apps.take(25)
        else apps.filter { it.label.contains(search, true) || it.packageName.contains(search, true) }.take(25)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("استثناء شامل لتطبيق موثوق", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("ابحث عن التطبيق") }, singleLine = true)
                LazyColumn(modifier = Modifier.heightIn(max = 150.dp)) {
                    items(filtered) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { picked = item }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = picked?.packageName == item.packageName, onCheckedChange = { picked = item })
                            Text(item.label, fontSize = 13.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = exemptAll, onCheckedChange = { exemptAll = it })
                    Text("استثناء جميع الكلمات داخل التطبيق", fontSize = 12.5.sp)
                }
                if (!exemptAll) {
                    OutlinedTextField(value = keywords, onValueChange = { keywords = it }, label = { Text("الكلمات المستثناة (مفصولة بفاصلة)") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                picked?.let { app ->
                    val kws = keywords.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() }
                    onConfirm(AppKeywordException(app.packageName, app.label, if (exemptAll) ExceptionMode.EXEMPT_ALL_KEYWORDS else ExceptionMode.EXEMPT_SPECIFIC_KEYWORDS, kws))
                }
            }) { Text("حفظ / طلب إذن") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AppPickerDialog(
    title: String,
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onPick: (InstalledAppItem) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(apps, search) {
        if (search.isBlank()) apps else apps.filter { it.label.contains(search, true) || it.packageName.contains(search, true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("بحث") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(filtered) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(item) }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(item.label, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}
