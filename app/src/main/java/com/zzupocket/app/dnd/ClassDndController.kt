package com.zzupocket.app.dnd

import android.app.AlarmManager
import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import com.zzupocket.app.MainActivity
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.WhpuTerm
import com.zzupocket.app.ui.nav.AppRoutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.format.DateTimeFormatter

class ClassDndController(
    private val context: Context,
    val store: ClassDndStore = ClassDndStore(context),
    private val alarmRequestBase: Int = 4300,
    private val loadPlan: suspend () -> ClassDndPlan = { loadLocalClassDndPlan() },
) {
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val countdown = ClassCountdownNotification(context)
    private val mutex = Mutex()
    private val conditionId = Uri.parse("condition://${context.packageName}/class-dnd")
    private val _status = MutableStateFlow("尚未开启")
    val status = _status.asStateFlow()
    @Volatile private var testDndOn = false
    fun hasPolicyAccess() = notifications.isNotificationPolicyAccessGranted
    fun hasExactAlarmAccess() = alarms.canScheduleExactAlarms()
    fun hasCountdownNotifications() = countdown.canPost()
    fun canPostPromotedNotifications() = countdown.canPostPromoted()
    fun systemInterruptionFilter() = notifications.currentInterruptionFilter

    fun observe(scope: CoroutineScope) {
        AppGraph.db.invalidationTracker.addObserver(object : InvalidationTracker.Observer(
            "semesters", "course_sessions", "periods", "kv_cache",
        ) {
            override fun onInvalidated(tables: Set<String>) { scope.launch { refresh() } }
        })
        scope.launch { store.flow.distinctUntilChanged().collect { refresh() } }
        scope.launch { AppGraph.uiPrefsStore.flow.collect { refresh() } }
    }

    suspend fun setEnabled(enabled: Boolean) = mutex.withLock {
        if (!enabled) {
            disableLocked("已关闭")
            reconcileLocked()
        } else {
            check(hasPolicyAccess() && hasExactAlarmAccess()) { "请先授予免打扰访问与准时调度权限。" }
            val old = store.current().ruleId
            if (old != null) notifications.removeAutomaticZenRule(old)
            @Suppress("DEPRECATION")
            val rule = AutomaticZenRule("WHPU 上课免打扰", null,
                ComponentName(context, MainActivity::class.java), conditionId,
                ZenPolicy.Builder().allowAlarms(true).build(), NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
            val id = notifications.addAutomaticZenRule(rule)
            store.save(true, id)
            try { reconcileLocked() } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                disableLocked("开启失败，请检查权限后重试。")
                throw e
            }
        }
    }

    suspend fun setReminderEnabled(enabled: Boolean) {
        store.setReminder(enabled)
        refresh()
    }

    suspend fun setReminderLeadMinutes(minutes: Int) {
        store.setReminderLeadMinutes(minutes)
        refresh()
    }

    suspend fun setUseSystemAlarmClock(enabled: Boolean) {
        store.setUseSystemAlarmClock(enabled)
        refresh()
    }

    suspend fun bookDndForLesson(start: Long) = mutex.withLock {
        if (!hasPolicyAccess() || !hasExactAlarmAccess()) return@withLock
        val settings = store.current()
        if (settings.enabled) {
            if (settings.skippedDndClassStart == start) store.setSkippedDndClassStart(null)
            reconcileLocked()
            return@withLock
        }
        val now = Instant.now()
        val plan = loadPlan()
        val target = plan.nextLesson(now)
        if (target == null || target.start.toEpochMilli() != start) return@withLock
        var id = settings.ruleId
        val existing = id?.let(notifications::getAutomaticZenRule)
        if (existing == null || !existing.isEnabled) {
            if (id != null) notifications.removeAutomaticZenRule(id)
            @Suppress("DEPRECATION")
            val rule = AutomaticZenRule("WHPU 上课免打扰", null,
                ComponentName(context, MainActivity::class.java), conditionId,
                ZenPolicy.Builder().allowAlarms(true).build(), NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
            id = notifications.addAutomaticZenRule(rule)
            store.save(false, id)
        }
        store.setBookedDndClassStart(start)
        reconcileLocked()
    }

    suspend fun cancelBookedDnd(start: Long? = null) = mutex.withLock {
        val settings = store.current()
        if (settings.enabled) {
            if (start != null) store.setSkippedDndClassStart(start)
            reconcileLocked()
            return@withLock
        }
        store.setBookedDndClassStart(null)
        if (settings.ruleId != null && hasPolicyAccess()) {
            notifications.removeAutomaticZenRule(settings.ruleId)
            store.save(false, null)
        }
        reconcileLocked()
    }

    fun showTestCountdown(inClass: Boolean): String {
        if (!countdown.canPost()) return "请先授予通知权限。"
        val now = Instant.now()
        val lead = 15L
        val lesson = if (inClass) {
            val start = now.minusSeconds(15 * 60)
            val end = now.plusSeconds(30 * 60)
            ClassInterval(start, end, courseName = "声乐基础（测试）", location = "金银湖 网上学习13", timeRangeText = "18:15-20:50")
        } else {
            val start = now.plusSeconds(14 * 60)
            val end = start.plusSeconds(90 * 60)
            ClassInterval(start, end, courseName = "声乐基础（测试）", location = "金银湖 网上学习13", timeRangeText = "18:15-20:50")
        }
        val action = when {
            inClass && testDndOn -> CountdownDndAction.TURN_OFF_DND
            inClass -> CountdownDndAction.TURN_ON_DND
            testDndOn -> CountdownDndAction.CANCEL_BOOK
            else -> CountdownDndAction.BOOK
        }
        val result = countdown.show(
            countdown = ClassCountdown(lesson, inClass = inClass, leadMinutes = lead),
            now = now,
            dndAction = action,
            canBookDirectly = true,
            isTest = true,
        )
        return when {
            !result.posted -> "发送失败，请检查系统通知权限。"
            android.os.Build.VERSION.SDK_INT >= 36 && !result.canPostPromoted ->
                "已发送（当前系统未允许实时通知/灵动岛提升，请在上方开启权限后重试）。"
            android.os.Build.VERSION.SDK_INT >= 36 && result.promotableCharacteristics ->
                "已发送，系统已识别为实时通知（退回桌面或切到其他应用可看状态栏流体云胶囊，下拉通知栏可看黑卡）。"
            else -> "已发送测试通知，请在通知栏查看。"
        }
    }

    fun toggleTestDnd(inClass: Boolean) {
        testDndOn = !testDndOn
        showTestCountdown(inClass)
    }

    fun clearTestCountdown() {
        testDndOn = false
        countdown.clearTest()
    }

    suspend fun hideReminder(start: Long) = mutex.withLock {
        val settings = store.current()
        if (settings.reminderEnabled && loadPlan().nextLesson(Instant.now())?.start?.toEpochMilli() == start) {
            store.hideReminder(start)
            countdown.show(null, Instant.now())
        }
    }

    suspend fun refresh() = mutex.withLock {
        try {
            reconcileLocked()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            // A failed schedule read must not leave this app's rule active indefinitely.
            runCatching { store.current().ruleId?.let { if (hasPolicyAccess()) setCondition(it, false) } }
            countdown.show(null, Instant.now())
            _status.value = "自动切换暂不可用，请重新打开本页检查。"
        }
    }

    private suspend fun reconcileLocked() {
        val settings = store.current()
        val plan = loadPlan()
        val now = Instant.now()
        val dndLesson = plan.nextClass(now)
        val displayLesson = plan.nextLesson(now)
        val leadMinutes = settings.reminderLeadMinutes.toLong()
        val bookedLesson = settings.bookedDndClassStart?.let { bookedStart ->
            plan.lessons.firstOrNull { it.start.toEpochMilli() == bookedStart && now < it.end }
        }
        if (!settings.enabled && settings.bookedDndClassStart != null && bookedLesson == null) {
            store.setBookedDndClassStart(null)
            if (settings.ruleId != null && hasPolicyAccess()) {
                notifications.removeAutomaticZenRule(settings.ruleId)
                store.save(false, null)
            }
        }
        val effectiveSettings = if (settings.bookedDndClassStart != null && bookedLesson == null && !settings.enabled) {
            settings.copy(bookedDndClassStart = null, ruleId = null)
        } else settings
        val ruleId = resolveRule(effectiveSettings, hasBookedLesson = bookedLesson != null)
        val showCountdown = effectiveSettings.reminderEnabled && countdown.canPost()
        if (ruleId == null && !showCountdown) {
            scheduleAlarms(null, null, null)
            countdown.show(null, now)
            return
        }
        val activeTarget = if (!effectiveSettings.enabled && bookedLesson != null) bookedLesson else dndLesson
        val hidden = displayLesson != null && displayLesson.start.toEpochMilli() == effectiveSettings.hiddenClassStart
        val reminderStart = displayLesson?.reminderStart(leadMinutes)?.takeIf { showCountdown && !hidden && it > now }
        val nextStart = listOfNotNull(
            activeTarget?.start?.takeIf { it > now },
            displayLesson?.start?.takeIf { showCountdown && !hidden && it > now },
            if (activeTarget == null && effectiveSettings.enabled) plan.nextBoundary?.takeIf { it > now } else null,
        ).minOrNull()
        val nextEnd = listOfNotNull(
            activeTarget?.end?.takeIf { it > now },
            displayLesson?.end?.takeIf { showCountdown && !hidden && it > now },
        ).minOrNull()
        scheduleAlarms(nextStart, nextEnd, reminderStart, effectiveSettings.useSystemAlarmClock)

        val skippedCurrent = displayLesson != null &&
            effectiveSettings.skippedDndClassStart == displayLesson.start.toEpochMilli()
        if (effectiveSettings.skippedDndClassStart != null && !skippedCurrent &&
            plan.lessons.none { it.start.toEpochMilli() == effectiveSettings.skippedDndClassStart && now < it.end }) {
            store.setSkippedDndClassStart(null)
        }

        if (ruleId != null) {
            val active = when {
                skippedCurrent -> false
                !effectiveSettings.enabled && bookedLesson != null ->
                    now >= bookedLesson.start && now < bookedLesson.end
                else -> dndLesson?.let { now >= it.start } ?: plan.active
            }
            setCondition(ruleId, active)
            val boundary = (if (active) activeTarget?.end ?: plan.nextBoundary else nextStart)
                ?.atZone(WhpuCalendar.zone)
                ?.format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
            _status.value = when {
                skippedCurrent -> "本节已临时关闭免打扰，下节课恢复自动调度。"
                !effectiveSettings.enabled && bookedLesson != null && active ->
                    "已按本节预约开启免打扰，预计 $boundary 结束（北京时间）。"
                !effectiveSettings.enabled && bookedLesson != null ->
                    "已预约本节免打扰：$boundary 开始（北京时间）。"
                active && activeTarget?.isExam == true ->
                    "当前为考试时段（${activeTarget.courseName}），预计 $boundary 结束（北京时间）。"
                active -> "当前为上课时段，预计 $boundary 结束（北京时间）。"
                boundary != null && activeTarget?.isExam == true ->
                    "等待下一场考试（${activeTarget.courseName}）：$boundary（北京时间）。"
                boundary != null -> "等待下一次上课：$boundary（北京时间）。"
                else -> "没有可调度的课程或考试，请确认真实课表、第一周日期或考试安排。"
            }
        }
        val activeCountdown = displayLesson?.countdownAt(now, leadMinutes)?.takeIf { showCountdown && !hidden }
        val lessonHasDnd = (effectiveSettings.enabled && !skippedCurrent) ||
            (bookedLesson != null && displayLesson != null && bookedLesson.start == displayLesson.start)
        val dndAction = when {
            activeCountdown == null -> CountdownDndAction.NONE
            activeCountdown.inClass && lessonHasDnd -> CountdownDndAction.TURN_OFF_DND
            activeCountdown.inClass -> CountdownDndAction.TURN_ON_DND
            lessonHasDnd -> CountdownDndAction.CANCEL_BOOK
            else -> CountdownDndAction.BOOK
        }
        countdown.show(
            countdown = activeCountdown,
            now = now,
            dndAction = dndAction,
            canBookDirectly = hasPolicyAccess() && hasExactAlarmAccess(),
        )
    }

    private suspend fun resolveRule(settings: ClassDndSettings, hasBookedLesson: Boolean = false): String? {
        if (!settings.enabled && !hasBookedLesson) {
            if (settings.ruleId != null && hasPolicyAccess()) {
                if (notifications.getAutomaticZenRule(settings.ruleId) == null) store.save(false, null)
                else setCondition(settings.ruleId, false)
            }
            _status.value = "已关闭"
            return null
        }
        if (!hasPolicyAccess() || !hasExactAlarmAccess()) {
            if (hasBookedLesson) store.setBookedDndClassStart(null)
            disableLocked("权限不足，已暂停；授权后请重新开启。")
            return null
        }
        val id = settings.ruleId
        val rule = id?.let(notifications::getAutomaticZenRule)
        if (rule == null || !rule.isEnabled) {
            store.save(false, if (rule == null) null else id)
            if (hasBookedLesson) store.setBookedDndClassStart(null)
            _status.value = "系统中的上课规则已关闭或删除。"
            return null
        }
        return id
    }

    private suspend fun disableLocked(message: String) {
        val id = store.current().ruleId
        store.save(false, id)
        if (id != null && hasPolicyAccess()) {
            // Removing our rule also ends it; API 31 throws when setting a deleted rule's condition.
            notifications.removeAutomaticZenRule(id)
            store.save(false, null)
        }
        _status.value = message
    }

    private fun setCondition(id: String, active: Boolean) {
        notifications.setAutomaticZenRuleState(id, Condition(conditionId, "上课免打扰",
            if (active) Condition.STATE_TRUE else Condition.STATE_FALSE))
    }

    private fun alarm(request: Int): PendingIntent = PendingIntent.getBroadcast(context, request,
        Intent(context, ClassDndReceiver::class.java).setAction("${context.packageName}.CLASS_DND_BOUNDARY"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun scheduleAlarms(start: Instant?, end: Instant?, reminder: Instant?, alarmClock: Boolean = false) {
        val exact = hasExactAlarmAccess()
        scheduleAlarm(0, start, exact, alarmClock)
        scheduleAlarm(1, start?.plusSeconds(60), false)
        // Arm the end before the start broadcast. The inexact alarm survives exact-access revocation.
        scheduleAlarm(2, end, exact, alarmClock)
        scheduleAlarm(3, end?.plusSeconds(60), false)
        scheduleAlarm(4, reminder, exact, alarmClock)
    }

    private fun scheduleAlarm(slot: Int, time: Instant?, exact: Boolean, alarmClock: Boolean = false) {
        val operation = alarm(alarmRequestBase + slot)
        if (time == null) {
            alarms.cancel(operation)
            return
        }
        if (exact) {
            try {
                if (alarmClock) {
                    val show = PendingIntent.getActivity(context, alarmRequestBase, Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(AppRoutes.EXTRA_ROUTE, AppRoutes.CLASS_DND), PendingIntent.FLAG_IMMUTABLE)
                    alarms.setAlarmClock(AlarmManager.AlarmClockInfo(time.toEpochMilli(), show), operation)
                } else {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), operation)
                }
                return
            } catch (_: SecurityException) {
                // Access may have changed since scheduleAlarms checked it.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), operation)
    }
}

internal suspend fun loadLocalClassDndPlan(now: Instant = Instant.now()): ClassDndPlan = AppGraph.db.withTransaction {
    val repo = AppGraph.scheduleRepository
    val semester = repo.currentSemester()
    val exams = semester?.id?.let(WhpuTerm::fromSemesterId)
        ?.let { AppGraph.whpuExamRepository.cached(it)?.exams }
        .orEmpty()
    ClassDndPlanner.plan(
        semesterId = semester?.id,
        settings = semester?.let { AppGraph.uiPrefsStore.weekSettings(it.id) } ?: WeekSettings(),
        sessions = semester?.let { repo.sessionsOfSemester(it.id) }.orEmpty(),
        periods = semester?.let { repo.periodsForSemester(it.id) }.orEmpty(),
        now = now,
        exams = exams,
    )
}
