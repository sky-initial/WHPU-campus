package com.zzupocket.app.dnd

import com.zzupocket.app.core.WeekMath
import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.WhpuExam
import com.zzupocket.app.data.whpu.WhpuExamAgenda
import com.zzupocket.app.data.whpu.WhpuTerm
import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class ClassInterval(
    val start: Instant,
    val end: Instant,
    val courseName: String = "",
    val location: String = "",
    val timeRangeText: String = "",
    val isExam: Boolean = false,
)

data class ClassDndPlan(
    val active: Boolean,
    val nextBoundary: Instant?,
    val intervals: List<ClassInterval>,
    val lessons: List<ClassInterval> = intervals,
)

internal data class ClassCountdown(
    val lesson: ClassInterval,
    val inClass: Boolean,
    val leadMinutes: Long = CLASS_REMINDER_LEAD_MINUTES,
) {
    val deadline: Instant get() = if (inClass) lesson.end else lesson.start

    fun remainingMinutes(now: Instant): Long {
        val seconds = Duration.between(now, deadline).seconds.coerceAtLeast(0)
        return (seconds + 59) / 60
    }

    /** Progress in 0..1000 for Android 16 ProgressStyle. */
    fun progress(now: Instant): Int {
        val windowStart = if (inClass) lesson.start else lesson.reminderStart(leadMinutes)
        val total = Duration.between(windowStart, deadline).toMillis()
        if (total <= 0L) return 1000
        val elapsed = Duration.between(windowStart, now).toMillis().coerceIn(0L, total)
        return ((elapsed * 1000L) / total).toInt().coerceIn(0, 1000)
    }

    fun titleText(): String {
        val range = lesson.timeRangeText.ifBlank {
            val fmt = DateTimeFormatter.ofPattern("HH:mm").withZone(WhpuCalendar.zone)
            "${fmt.format(lesson.start)}-${fmt.format(lesson.end)}"
        }
        return when {
            lesson.location.isNotBlank() -> "$range ${lesson.location}"
            lesson.courseName.isNotBlank() -> "$range ${if (lesson.isExam) "考试·${lesson.courseName}" else lesson.courseName}"
            lesson.isExam -> if (inClass) "距离考试结束" else "距离开考"
            else -> if (inClass) "距离下课" else "距离上课"
        }
    }

    fun subtitleText(now: Instant): String {
        val mins = remainingMinutes(now)
        val status = if (lesson.isExam) {
            if (inClass) {
                if (mins > 0) "${mins}分钟后结束" else "即将结束"
            } else {
                if (mins > 0) "${mins}分钟后开考" else "即将开考"
            }
        } else if (inClass) {
            if (mins > 0) "${mins}分钟后下课" else "即将下课"
        } else {
            if (mins > 0) "${mins}分钟后上课" else "即将上课"
        }
        val label = if (lesson.isExam && lesson.courseName.isNotBlank()) {
            "【考试】${lesson.courseName}"
        } else {
            lesson.courseName
        }
        return if (label.isNotBlank()) "$label · $status" else status
    }

    /** Compact status text for Android 16 / ColorOS Fluid Cloud status bar chip. */
    fun shortChipText(now: Instant): String {
        val mins = remainingMinutes(now)
        return if (lesson.isExam) {
            if (inClass) {
                if (mins > 0) "${mins}分结束" else "将结束"
            } else {
                if (mins > 0) "${mins}分开考" else "将开考"
            }
        } else if (inClass) {
            if (mins > 0) "${mins}分下课" else "将下课"
        } else {
            if (mins > 0) "${mins}分上课" else "将上课"
        }
    }
}

internal const val CLASS_REMINDER_LEAD_MINUTES = 10L
internal val CLASS_REMINDER_LEAD_OPTIONS = listOf(10, 15, 20, 30)

internal fun ClassInterval.reminderStart(leadMinutes: Long = CLASS_REMINDER_LEAD_MINUTES): Instant =
    start.minusSeconds(leadMinutes.coerceAtLeast(1L) * 60)

internal fun ClassDndPlan.nextClass(now: Instant): ClassInterval? =
    intervals.firstOrNull { now < it.end }

internal fun ClassDndPlan.nextLesson(now: Instant): ClassInterval? {
    val upcoming = lessons.filter { now < it.end }
    val activeExam = upcoming.firstOrNull { it.isExam && now >= it.start }
    if (activeExam != null) return activeExam
    val earliest = upcoming.firstOrNull() ?: return null
    return upcoming.firstOrNull { it.isExam && it.start == earliest.start } ?: earliest
}

internal fun ClassInterval.countdownAt(
    now: Instant,
    leadMinutes: Long = CLASS_REMINDER_LEAD_MINUTES,
): ClassCountdown? =
    if (now < reminderStart(leadMinutes) || now >= end) null else ClassCountdown(this, now >= start, leadMinutes)

object ClassDndPlanner {
    private val clockFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun plan(
        semesterId: Int?,
        settings: WeekSettings,
        sessions: List<Session>,
        periods: List<Period>,
        now: Instant,
        exams: List<WhpuExam> = emptyList(),
    ): ClassDndPlan {
        val firstDay = settings.weekOneStart
        val hasValidTerm = semesterId != null && WhpuTerm.fromSemesterId(semesterId) != null
        val byUnit = periods.associateBy { it.indexNo }
        val classLessons = if (hasValidTerm && settings.confirmed && firstDay != null) {
            sessions.filter { it.semesterId == semesterId && it.source == "whpu" }.mapNotNull { session ->
                val date = if (session.date != null) runCatching { LocalDate.parse(session.date) }.getOrNull()
                else if (session.weekday in 1..7 && session.weekIndex >= 1 &&
                    (settings.totalWeeks == null || session.weekIndex <= settings.totalWeeks)) {
                    WeekMath.dateOf(firstDay, session.weekIndex, session.weekday, settings.startDay)
                } else null
                date ?: return@mapNotNull null
                val start = session.startTime?.let(::parseTime) ?: byUnit[session.startUnit]?.startTime?.let(::hhmm)
                val end = session.endTime?.let(::parseTime) ?: byUnit[session.endUnit]?.endTime?.let(::hhmm)
                if (start == null || end == null || end <= start) return@mapNotNull null
                ClassInterval(
                    start = date.atTime(start).atZone(WhpuCalendar.zone).toInstant(),
                    end = date.atTime(end).atZone(WhpuCalendar.zone).toInstant(),
                    courseName = session.courseName.trim(),
                    location = joinLocation(session.campusText, session.roomText),
                    timeRangeText = "${clockFmt.format(start)}-${clockFmt.format(end)}",
                    isExam = false,
                )
            }
        } else {
            emptyList()
        }

        val examLessons = if (hasValidTerm) {
            exams.mapNotNull { exam ->
                val time = WhpuExamAgenda.parseTime(exam.timeText) ?: return@mapNotNull null
                ClassInterval(
                    start = time.date.atTime(time.start).atZone(WhpuCalendar.zone).toInstant(),
                    end = time.date.atTime(time.end).atZone(WhpuCalendar.zone).toInstant(),
                    courseName = exam.courseName.trim(),
                    location = joinLocation(exam.campus, exam.location),
                    timeRangeText = "${clockFmt.format(time.start)}-${clockFmt.format(time.end)}",
                    isExam = true,
                )
            }
        } else {
            emptyList()
        }

        val rawLessons = (classLessons + examLessons)
            .sortedWith(
                compareBy<ClassInterval> { it.start }
                    .thenBy { !it.isExam }
                    .thenBy { it.end }
                    .thenBy { it.courseName },
            )
        if (rawLessons.isEmpty()) {
            return ClassDndPlan(false, null, emptyList(), emptyList())
        }

        val mergedLessons = mutableListOf<ClassInterval>()
        for (lesson in rawLessons) {
            val previous = mergedLessons.lastOrNull()
            if (previous != null &&
                previous.isExam == lesson.isExam &&
                lesson.start <= previous.end &&
                previous.courseName == lesson.courseName
            ) {
                val mergedEnd = maxOf(previous.end, lesson.end)
                val mergedLocation = previous.location.ifBlank { lesson.location }
                mergedLessons[mergedLessons.lastIndex] = previous.copy(
                    end = mergedEnd,
                    location = mergedLocation,
                    timeRangeText = formatRange(previous.start, mergedEnd),
                )
            } else {
                mergedLessons += lesson
            }
        }

        val merged = mutableListOf<ClassInterval>()
        for (interval in rawLessons) {
            val previous = merged.lastOrNull()
            if (previous != null && interval.start <= previous.end) {
                val mergedEnd = maxOf(previous.end, interval.end)
                val preferNew = interval.isExam && !previous.isExam
                merged[merged.lastIndex] = previous.copy(
                    end = mergedEnd,
                    courseName = if (preferNew) interval.courseName else previous.courseName.ifBlank { interval.courseName },
                    location = if (preferNew) interval.location.ifBlank { previous.location } else previous.location.ifBlank { interval.location },
                    timeRangeText = formatRange(previous.start, mergedEnd),
                    isExam = previous.isExam || interval.isExam,
                )
            } else merged += interval
        }
        val active = merged.firstOrNull { now >= it.start && now < it.end }
        return ClassDndPlan(active != null, active?.end ?: merged.firstOrNull { it.start > now }?.start, merged, mergedLessons)
    }

    private fun joinLocation(campusRaw: String?, roomRaw: String?): String {
        val campus = campusRaw?.trim().orEmpty()
        val room = roomRaw?.trim().orEmpty()
        return when {
            campus.isBlank() -> room
            room.isBlank() -> campus
            room.contains(campus) -> room
            else -> "$campus $room"
        }
    }

    private fun formatRange(start: Instant, end: Instant): String {
        val fmt = clockFmt.withZone(WhpuCalendar.zone)
        return "${fmt.format(start)}-${fmt.format(end)}"
    }

    private fun parseTime(value: String): LocalTime? = runCatching { LocalTime.parse(value) }.getOrNull()
    private fun hhmm(value: Int): LocalTime? = runCatching { LocalTime.of(value / 100, value % 100) }.getOrNull()
}
