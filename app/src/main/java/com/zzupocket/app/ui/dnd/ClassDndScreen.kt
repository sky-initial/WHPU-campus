package com.zzupocket.app.ui.dnd

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.dnd.CLASS_REMINDER_LEAD_OPTIONS
import com.zzupocket.app.dnd.ClassDndSettings
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.InlineMessageBanner
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.TintedIconBadge
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassDndScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val controller = AppGraph.classDndController
    val scope = rememberCoroutineScope()
    val prefs by controller.store.flow.collectAsStateWithLifecycle(initialValue = ClassDndSettings())
    val status by controller.status.collectAsStateWithLifecycle()
    var policyAccess by remember { mutableStateOf(controller.hasPolicyAccess()) }
    var exactAccess by remember { mutableStateOf(controller.hasExactAlarmAccess()) }
    var countdownAccess by remember { mutableStateOf(controller.hasCountdownNotifications()) }
    var promotedAccess by remember { mutableStateOf(controller.canPostPromotedNotifications()) }
    var systemFilter by remember { mutableIntStateOf(controller.systemInterruptionFilter()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        countdownAccess = controller.hasCountdownNotifications()
        promotedAccess = controller.canPostPromotedNotifications()
        scope.launch { controller.refresh() }
    }

    DisposableEffect(context, controller) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                systemFilter = controller.systemInterruptionFilter()
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        policyAccess = controller.hasPolicyAccess()
        exactAccess = controller.hasExactAlarmAccess()
        countdownAccess = controller.hasCountdownNotifications()
        promotedAccess = controller.canPostPromotedNotifications()
        systemFilter = controller.systemInterruptionFilter()
        scope.launch { controller.refresh() }
    }

    fun openSettings(action: String, packageUri: Boolean = false) {
        val intent = Intent(action).apply { if (packageUri) data = Uri.parse("package:${context.packageName}") }
        runCatching { context.startActivity(intent) }.onFailure { error = "无法打开此设置，请在系统设置中搜索相应权限。" }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(title = "上课免打扰与提醒", onBack = onBack, centered = true) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionHeader("自动免打扰")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TintedIconBadge(icon = Icons.Rounded.DoNotDisturbOn)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("开启上课免打扰", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "按真实课表与考试自动切换",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = prefs.enabled,
                            enabled = !busy && (prefs.enabled || (policyAccess && exactAccess)),
                            onCheckedChange = { enabled ->
                                busy = true
                                error = null
                                scope.launch {
                                    try {
                                        controller.setEnabled(enabled)
                                    } catch (_: Exception) {
                                        error = "设置未完成，请检查系统权限后重试。"
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                        )
                    }
                    Text(
                        text = "上课及考试期间（含手动添加考试）自动开启免打扰，允许闹钟并沿用系统优先通知；结束后只关闭 WHPU 规则，不影响手动免打扰。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "使用当前课表学期、已确认的第一周日期和北京时间作息；带明确起止时间的考试同步参与调度。演示课表、自定义日程、无具体时间的实践安排不会触发。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    val systemDndOn = systemFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY ||
                        systemFilter == NotificationManager.INTERRUPTION_FILTER_ALARMS ||
                        systemFilter == NotificationManager.INTERRUPTION_FILTER_NONE
                    Text(
                        text = when {
                            systemDndOn -> "系统免打扰：已开启"
                            systemFilter == NotificationManager.INTERRUPTION_FILTER_ALL -> "系统免打扰：已关闭"
                            else -> "系统免打扰：暂时无法读取"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!prefs.enabled && systemDndOn) {
                        InlineMessageBanner(
                            text = "上课自动切换已关闭，系统免打扰仍开启。请在系统设置中查看正在生效的模式或规则。",
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("使用系统闹钟调度", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "如果后台切换延迟可尝试开启，不会播放闹钟铃声。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = prefs.useSystemAlarmClock,
                            enabled = exactAccess || prefs.useSystemAlarmClock,
                            onCheckedChange = { enabled -> scope.launch { controller.setUseSystemAlarmClock(enabled) } },
                        )
                    }
                }
            }

            SectionHeader("实时倒计时与灵动岛")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TintedIconBadge(icon = Icons.Rounded.NotificationsActive)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("开启上课倒计时", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "课前 ${prefs.reminderLeadMinutes} 分钟提醒，支持通知内一键预约免打扰",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = prefs.reminderEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch { controller.setReminderEnabled(enabled) }
                                if (enabled && !countdownAccess && Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                                    android.content.pm.PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                        )
                    }

                    Text("提前提醒时间", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        CLASS_REMINDER_LEAD_OPTIONS.forEachIndexed { index, minutes ->
                            SegmentedButton(
                                selected = prefs.reminderLeadMinutes == minutes,
                                onClick = { scope.launch { controller.setReminderLeadMinutes(minutes) } },
                                shape = SegmentedButtonDefaults.itemShape(index, CLASS_REMINDER_LEAD_OPTIONS.size),
                            ) { Text("${minutes}分") }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= 36) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                    )
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                        )
                                    }.onFailure { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (promotedAccess) "灵动岛 / 实时通知：已授权" else "授予灵动岛 / 实时通知权限")
                        }
                        if (!promotedAccess) {
                            Text(
                                text = "Android 16 设备需在系统通知设置中允许「实时更新 / 流体云」提升，否则倒计时仅显示在通知栏。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { testMessage = controller.showTestCountdown(inClass = false) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) { Text("测试课前灵动岛") }
                        OutlinedButton(
                            onClick = { testMessage = controller.showTestCountdown(inClass = true) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) { Text("测试课中") }
                    }
                    testMessage?.let { msg ->
                        InlineMessageBanner(text = msg)
                        TextButton(onClick = { controller.clearTestCountdown(); testMessage = null }) { Text("清除测试通知") }
                    }
                    if (prefs.reminderEnabled && !countdownAccess) {
                        InlineMessageBanner(text = "请在系统设置中允许 WHPU Pocket 和上课实时提醒通知。", isError = true)
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                    )
                                }.onFailure { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }
                            },
                            shape = RoundedCornerShape(14.dp),
                        ) { Text("打开通知设置") }
                    }
                }
            }

            SectionHeader("权限与系统设置")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TintedIconBadge(icon = Icons.Rounded.Security)
                        Spacer(Modifier.width(12.dp))
                        Text("所需系统权限", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedButton(
                        onClick = { openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (policyAccess) "免打扰访问：已授权" else "授予免打扰访问")
                    }
                    OutlinedButton(
                        onClick = { openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (exactAccess) "准时调度：已授权" else "授予准时调度权限")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(Intent("android.settings.ZEN_MODE_SETTINGS")) }
                                .onFailure { openSettings(Settings.ACTION_SOUND_SETTINGS) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("查看系统免打扰") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }) {
                            Text("应用后台设置")
                        }
                        TextButton(onClick = { openSettings(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS) }) {
                            Text("系统优先通知设置")
                        }
                    }
                    Text(
                        text = "请在系统应用设置中允许后台运行。强行停止后，需要重新打开应用以恢复调度。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            error?.let { InlineMessageBanner(text = it, isError = true) }
        }
    }
}
