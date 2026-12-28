package com.zzupocket.app.ui.campus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.UiPrefs
import com.zzupocket.app.data.whpu.GradeFilter
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.WhpuExamAgenda
import com.zzupocket.app.data.whpu.WhpuGradeGpaCalculator
import com.zzupocket.app.data.whpu.cardMoney
import com.zzupocket.app.data.whpu.formatTuitionMoney
import com.zzupocket.app.data.whpu.totals
import com.zzupocket.app.dnd.ClassDndSettings
import kotlinx.coroutines.launch
import com.zzupocket.app.ui.components.AmbientAtmosphereLayer
import com.zzupocket.app.ui.components.ElectricityMeterDial
import com.zzupocket.app.ui.components.FlipCountdownDigits
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.GpaPrecisionScale
import com.zzupocket.app.ui.components.MiniPhysicalCampusCard
import com.zzupocket.app.ui.components.SharedKeys
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.components.bouncyClickable
import com.zzupocket.app.ui.components.sharedBoundsIfAvailable
import com.zzupocket.app.ui.nav.DOCK_CLEARANCE
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import java.time.temporal.ChronoUnit

/**
 * 「校园」可视化仪表台（替代旧的纯文字「更多」菜单）：
 * 直接把校园卡、宿舍电费、成绩 GPA、考试倒计时、图书馆做成活数据模块；
 * 随 [LocalVisualStyle] 在硬件原子、流体光感、瑞士极简三种美学间无缝切换。
 */
@Composable
fun WhpuCampusHubScreen(
    hasUpdate: Boolean,
    onOpenSettings: () -> Unit,
    onOpenCard: () -> Unit,
    onOpenElectricity: () -> Unit,
    onOpenGrades: () -> Unit,
    onOpenExams: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenTuition: () -> Unit,
    onOpenClassDnd: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val style = LocalVisualStyle.current
    val scope = rememberCoroutineScope()
    val cardFlow = remember { AppGraph.whpuCardRepository.observeCurrent() }
    val cardCache by cardFlow.collectAsStateWithLifecycle(initialValue = null)
    val elecFlow = remember { AppGraph.whpuElectricityRepository.observeCurrent() }
    val elecCache by elecFlow.collectAsStateWithLifecycle(initialValue = null)
    val gradesFlow = remember { AppGraph.whpuGradeRepository.observeAllCached() }
    val allGradeSnapshots by gradesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val examsFlow = remember { AppGraph.whpuExamRepository.observeCurrent() }
    val currentExams by examsFlow.collectAsStateWithLifecycle(initialValue = null)
    val tuitionFlow = remember { AppGraph.whpuTuitionRepository.observeCurrent() }
    val tuitionCache by tuitionFlow.collectAsStateWithLifecycle(initialValue = null)
    val uiPrefsFlow = remember { AppGraph.uiPrefsStore.flow }
    val uiPrefs by uiPrefsFlow.collectAsStateWithLifecycle(initialValue = UiPrefs())
    val dndFlow = remember { AppGraph.classDndController.store.flow }
    val dndSettings by dndFlow.collectAsStateWithLifecycle(initialValue = ClassDndSettings())

    val unpaidFingerprint = tuitionCache?.unpaidFingerprint
    val showUnpaidReminder = unpaidFingerprint != null &&
        unpaidFingerprint != uiPrefs.tuitionUnpaidDismissedFingerprint
    val tuitionStatusText = remember(tuitionCache) {
        val current = tuitionCache ?: return@remember "去查询"
        if (current.summary.hasUnpaid) {
            "待缴 ${formatTuitionMoney(current.summary.totalUnpaid)}"
        } else {
            "已缴清"
        }
    }

    val selectedCard = cardCache?.selectedCard
    val cardTotals = remember(cardCache) { cardCache?.totals() }
    val selectedReading = elecCache?.selected
    val elecYuan = remember(selectedReading) { selectedReading?.value?.number?.toDoubleOrNull() }
    val gpaSummary = remember(allGradeSnapshots) {
        WhpuGradeGpaCalculator.calculate(allGradeSnapshots, GradeFilter.ALL)
    }
    val resolvedMaxGpa = remember(allGradeSnapshots, uiPrefs.gpaScaleOverride) {
        WhpuGradeGpaCalculator.resolveMaxGpa(allGradeSnapshots, uiPrefs.gpaScaleOverride?.toDouble())
    }
    val nextExamInfo = remember(currentExams) {
        val today = WhpuCalendar.today()
        val upcoming = currentExams?.snapshot?.exams.orEmpty()
            .mapNotNull { exam ->
                val parsed = WhpuExamAgenda.parseTime(exam.timeText) ?: return@mapNotNull null
                val days = ChronoUnit.DAYS.between(today, parsed.date).toInt()
                if (days >= 0) Triple(days, exam.courseName, parsed.date) else null
            }
            .sortedBy { it.first }
        upcoming.firstOrNull() to upcoming.size
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AmbientAtmosphereLayer()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = DOCK_CLEARANCE + 18.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "campus_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "校园",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    SettingsTriggerButton(
                        hasUpdate = hasUpdate,
                        onClick = onOpenSettings,
                    )
                }
            }

            if (showUnpaidReminder && tuitionCache != null) {
                val reminderFingerprint = unpaidFingerprint!!
                item(key = "tuition_unpaid_once_banner") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TintedIconBadge(
                                    icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                                    tint = TactileColors.AccentOrange,
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "有待缴学费 ${formatTuitionMoney(tuitionCache!!.summary.totalUnpaid)}",
                                        style = MaterialTheme.typography.titleSmall.tabular(),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "共 ${tuitionCache!!.summary.totalUnpaidCount} 项待缴，此提醒仅显示一次。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            AppGraph.uiPrefsStore.dismissTuitionUnpaidReminder(reminderFingerprint)
                                        }
                                    },
                                ) {
                                    Text("知道了")
                                }
                                Spacer(Modifier.width(6.dp))
                                Button(
                                    onClick = {
                                        scope.launch {
                                            AppGraph.uiPrefsStore.dismissTuitionUnpaidReminder(reminderFingerprint)
                                        }
                                        onOpenTuition()
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text("去查看")
                                }
                            }
                        }
                    }
                }
            }

            if (style == AppVisualStyle.EDITORIAL) {
                // 瑞士极简编辑风：顶部极简双列数值卡 + 建筑细线直显状态行
                item(key = "editorial_balance") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .padding(vertical = 18.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .sharedBoundsIfAvailable(SharedKeys.CAMPUS_CARD)
                                    .bouncyClickable(onClick = onOpenCard)
                                    .padding(horizontal = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("校园卡", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = selectedCard?.let { "¥ ${cardMoney(it.balanceFen)}" } ?: "未同步",
                                    style = MaterialTheme.typography.headlineMedium.tabular(),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = cardTotals?.let { "今日支出 ¥ ${cardMoney(it.todaySpendFen)}" } ?: "点击登录同步",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(0.6.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .sharedBoundsIfAvailable(SharedKeys.ELECTRICITY)
                                    .bouncyClickable(onClick = onOpenElectricity)
                                    .padding(horizontal = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("宿舍电费", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = selectedReading?.value?.formatted ?: "未查询",
                                    style = MaterialTheme.typography.headlineMedium.tabular(),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = selectedReading?.room?.label ?: "点击选择房间",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                item(key = "editorial_index") {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                        EditorialIndexRow(
                            title = "成绩与绩点",
                            value = gpaSummary.gpa?.let { "GPA ${WhpuGradeGpaCalculator.formatGpa(it, 2)}" } ?: "去查询",
                            onClick = onOpenGrades,
                        )
                        EditorialIndexRow(
                            title = "考试安排",
                            value = when {
                                nextExamInfo.first != null -> "${nextExamInfo.second} 场待考 · ${nextExamInfo.first!!.first}天后"
                                else -> "查看全部"
                            },
                            onClick = onOpenExams,
                        )
                        EditorialIndexRow(
                            title = "图书馆",
                            value = "借阅与座位预约",
                            onClick = onOpenLibrary,
                        )
                        EditorialIndexRow(
                            title = "学费缴纳",
                            value = tuitionStatusText,
                            onClick = onOpenTuition,
                        )
                        EditorialIndexRow(
                            title = "上课免打扰",
                            value = if (dndSettings.enabled) "已开启" else "未开启",
                            onClick = onOpenClassDnd,
                        )
                        EditorialIndexRow(
                            title = "教务登录与同步",
                            value = "切换账号 / 刷新课表",
                            onClick = onOpenLogin,
                            showDivider = false,
                        )
                    }
                }
            } else {
                // 硬件原子 & 流体光感：可视化模块仪表台
                item(key = "campus_card_hero") {
                    MiniPhysicalCampusCard(
                        balanceText = selectedCard?.let { "¥ ${cardMoney(it.balanceFen)}" } ?: "未同步",
                        subtitle = cardTotals?.let {
                            "今日支出 ¥ ${cardMoney(it.todaySpendFen)} · 入账 ¥ ${cardMoney(it.todayIncomeFen)}"
                        } ?: "点此登录虚拟校园卡并同步账单",
                        cardTail = selectedCard?.account?.takeIf { it.length >= 4 }?.takeLast(4),
                        onClick = onOpenCard,
                        modifier = Modifier.sharedBoundsIfAvailable(SharedKeys.CAMPUS_CARD),
                    )
                }

                // 2x2 精密功能磁贴第一排：电费表盘 + 学业绩点
                item(key = "hub_row_1") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassCard(
                            onClick = onOpenElectricity,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .sharedBoundsIfAvailable(SharedKeys.ELECTRICITY),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(16.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "宿舍电费",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ElectricityMeterDial(balanceYuan = elecYuan)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = selectedReading?.value?.formatted ?: "未查询",
                                        style = MaterialTheme.typography.headlineSmall.tabular(),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = selectedReading?.room?.label ?: "选择宿舍房间",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        GlassCard(
                            onClick = onOpenGrades,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .sharedBoundsIfAvailable(SharedKeys.GRADES),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(16.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "成绩与绩点",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Column(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = WhpuGradeGpaCalculator.formatGpa(gpaSummary.gpa, 2),
                                        style = MaterialTheme.typography.displaySmall.tabular(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (gpaSummary.countedCourseCount > 0) {
                                            "加权 ${WhpuGradeGpaCalculator.formatScore(gpaSummary.weightedAverageScore)} · ${gpaSummary.countedCourseCount} 门"
                                        } else {
                                            "同步成绩后自动统计"
                                        },
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                GpaPrecisionScale(
                                    gpa = gpaSummary.gpa,
                                    maxGpa = resolvedMaxGpa.maxGpa,
                                )
                            }
                        }
                    }
                }

                // 2x2 第二排：考试翻页倒计时 + 图书馆
                item(key = "hub_row_2") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassCard(
                            onClick = onOpenExams,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .sharedBoundsIfAvailable(SharedKeys.EXAMS),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(16.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "考试倒计时",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Box(modifier = Modifier.padding(vertical = 10.dp)) {
                                    FlipCountdownDigits(daysLeft = nextExamInfo.first?.first)
                                }
                                Text(
                                    text = nextExamInfo.first?.let { (_, name, _) ->
                                        "$name · 共 ${nextExamInfo.second} 场"
                                    } ?: "暂无待考 · 可手动添加",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        GlassCard(
                            onClick = onOpenLibrary,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(16.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "图书馆",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (style == AppVisualStyle.TACTILE) TactileColors.AccentEmerald
                                                else MaterialTheme.colorScheme.primary,
                                            ),
                                    )
                                }
                                Box(modifier = Modifier.padding(vertical = 10.dp)) {
                                    TintedIconBadge(
                                        icon = Icons.Rounded.LocalLibrary,
                                        size = 44.dp,
                                        iconSize = 22.dp,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "座位与借阅",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "超星预约 · 官方 OPAC",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // 快捷工具条：学费缴纳 + 上课免打扰 + 教务同步
                item(key = "hub_quick_tuition") {
                    GlassCard(onClick = onOpenTuition, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TintedIconBadge(
                                icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                                tint = if (tuitionCache?.summary?.hasUnpaid == true) {
                                    TactileColors.AccentOrange
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                size = 36.dp,
                                iconSize = 18.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "学费缴纳",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                )
                                Text(
                                    text = when {
                                        tuitionCache == null -> "待缴查询 · 历史明细 · 电子发票打印"
                                        tuitionCache!!.summary.hasUnpaid ->
                                            "待缴 ${formatTuitionMoney(tuitionCache!!.summary.totalUnpaid)} · ${tuitionCache!!.summary.totalUnpaidCount} 项"
                                        else -> "已缴清 · 查看缴费历史与电子发票"
                                    },
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = if (tuitionCache?.summary?.hasUnpaid == true) {
                                        TactileColors.AccentOrange
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                item(key = "hub_quick_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassCard(onClick = onOpenClassDnd, modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TintedIconBadge(
                                    icon = Icons.Rounded.DoNotDisturbOn,
                                    tint = if (dndSettings.enabled) TactileColors.AccentEmerald else MaterialTheme.colorScheme.primary,
                                    size = 34.dp,
                                    iconSize = 18.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("上课免打扰", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text(
                                        text = if (dndSettings.enabled) "自动切换已开" else "点击配置",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        GlassCard(onClick = onOpenLogin, modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TintedIconBadge(
                                    icon = Icons.Rounded.Sync,
                                    size = 34.dp,
                                    iconSize = 18.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("教务同步", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text(
                                        text = "登录与课表",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialIndexRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    showDivider: Boolean = true,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bouncyClickable(pressedScale = 0.985f, onClick = onClick)
                .padding(vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
            )
        }
    }
}

/** 顶部右上角统一的设置按钮（含更新小红点提示，按风格切换微雕塑圆形/透明样式） */
@Composable
fun SettingsTriggerButton(
    hasUpdate: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    Box(modifier = modifier) {
        if (style == AppVisualStyle.TACTILE) {
            GlassCard(
                onClick = onClick,
                shape = CircleShape,
                modifier = Modifier.size(40.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "设置",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .bouncyClickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "设置",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        if (hasUpdate) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-2).dp, y = 2.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(
                        if (style == AppVisualStyle.TACTILE) TactileColors.AccentOrange
                        else MaterialTheme.colorScheme.error,
                    ),
            )
        }
    }
}
