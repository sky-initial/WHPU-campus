package com.zzupocket.app.data.whpu

import com.zzupocket.app.core.WeekMath
import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

data class WhpuExamTime(val date: LocalDate, val start: LocalTime, val end: LocalTime) {
    fun status(now: Instant): String {
        val current = now.atZone(WhpuCalendar.zone).toLocalDateTime()
        return when {
            current < date.atTime(start) -> "未开始"
            current < date.atTime(end) -> "进行中"
            else -> "已结束"
        }
    }
}

data class TimedWhpuExam(val exam: WhpuExam, val time: WhpuExamTime)

/** 当前课表学期的缓存；null 快照与学校返回空列表分别表示未同步和暂无安排。 */
data class CurrentWhpuExams(val term: WhpuTerm?, val snapshot: WhpuExamsSnapshot?) {
    fun on(date: LocalDate): List<TimedWhpuExam> = snapshot?.exams.orEmpty()
        .mapNotNull { exam -> WhpuExamAgenda.parseTime(exam.timeText)?.let { TimedWhpuExam(exam, it) } }
        .filter { it.time.date == date }
        .sortedBy { it.time.start }

    val unplacedCount: Int get() = snapshot?.exams.orEmpty().count { WhpuExamAgenda.parseTime(it.timeText) == null }
}

object WhpuExamAgenda {
    /** 课表网格中考试块的 source 标记（不落库 course_sessions，读取/展示时由考试缓存动态合成） */
    const val SOURCE_EXAM = "whpu-exam"

    // 学校已核对的 kssj 格式；无法识别的原文仍保留在考试列表，不推测日期或时长。
    private val pattern = Regex("""(\d{4}-\d{2}-\d{2})\s*[(（]\s*(\d{2}):(\d{2})\s*-\s*(\d{2}):(\d{2})\s*[)）]""")

    fun parseTime(text: String?): WhpuExamTime? {
        val match = pattern.matchEntire(text?.trim().orEmpty()) ?: return null
        return try {
            val date = LocalDate.parse(match.groupValues[1])
            val start = LocalTime.of(match.groupValues[2].toInt(), match.groupValues[3].toInt())
            val end = LocalTime.of(match.groupValues[4].toInt(), match.groupValues[5].toInt())
            if (end <= start) null else WhpuExamTime(date, start, end)
        } catch (_: DateTimeException) { null }
    }

    fun formatTime(date: LocalDate, start: LocalTime, end: LocalTime): String {
        require(end > start) { "结束时间必须晚于开始时间" }
        return "%04d-%02d-%02d(%02d:%02d-%02d:%02d)".format(
            date.year, date.monthValue, date.dayOfMonth,
            start.hour, start.minute, end.hour, end.minute,
        )
    }

    /**
     * 将考试列表（教务同步 + 手动添加）映射为可叠加在周课表网格中的 [Session]。
     * 需要已确定学期第一周起始日，才可准确换算教学周。
     */
    fun toTimetableSessions(
        semesterId: Int,
        exams: List<WhpuExam>,
        weekSettings: WeekSettings,
        periods: List<Period>,
        maxUnit: Int = 10,
    ): List<Session> {
        val weekOneStart = weekSettings.weekOneStart ?: return emptyList()
        val effectivePeriods = periods
            .filter { it.indexNo in 1..maxUnit }
            .sortedBy { it.indexNo }
            .ifEmpty { WhpuCalendar.periods().filter { it.indexNo in 1..maxUnit } }

        return exams.mapNotNull { exam ->
            val time = parseTime(exam.timeText) ?: return@mapNotNull null
            val weekIndex = WeekMath.weekIndexAt(weekOneStart, time.date)
            if (weekIndex < 1) return@mapNotNull null
            val (startUnit, endUnit) = mapTimeToUnits(time.start, time.end, effectivePeriods, maxUnit)
            val startText = "%02d:%02d".format(time.start.hour, time.start.minute)
            val endText = "%02d:%02d".format(time.end.hour, time.end.minute)
            val stableKey = examStableKey(exam)
            Session(
                id = "$SOURCE_EXAM:$semesterId:$stableKey",
                semesterId = semesterId,
                source = SOURCE_EXAM,
                courseCode = stableKey,
                courseName = exam.courseName.trim(),
                weekIndex = weekIndex,
                weekday = time.date.dayOfWeek.value,
                startUnit = startUnit,
                endUnit = endUnit,
                date = time.date.toString(),
                startTime = startText,
                endTime = endText,
                teacherName = exam.remark?.trim()?.takeIf { it.isNotEmpty() },
                roomText = exam.location?.trim()?.takeIf { it.isNotEmpty() },
                campusText = exam.campus?.trim()?.takeIf { it.isNotEmpty() },
                color = null,
                experiment = false,
            )
        }
    }

    fun findExamForSession(exams: List<WhpuExam>, session: Session): WhpuExam? {
        if (session.source != SOURCE_EXAM) return null
        return exams.firstOrNull { examStableKey(it) == session.courseCode }
    }

    internal fun examStableKey(exam: WhpuExam): String =
        exam.manualId?.let { "manual:$it" } ?: "school:${exam.courseName}|${exam.timeText.orEmpty()}"

    /** 将考试起止时刻映射到最贴合的课表节次区间 `1..maxUnit` */
    internal fun mapTimeToUnits(
        start: LocalTime,
        end: LocalTime,
        periods: List<Period>,
        maxUnit: Int = 10,
    ): Pair<Int, Int> {
        val startMin = start.hour * 60 + start.minute
        val endMin = end.hour * 60 + end.minute
        val valid = periods.filter { it.indexNo in 1..maxUnit }.sortedBy { it.indexNo }
        if (valid.isEmpty()) return 1 to minOf(2, maxUnit)

        val overlapping = valid.filter { p ->
            val pStart = hhmmToMin(p.startTime)
            val pEnd = hhmmToMin(p.endTime)
            pStart < endMin && startMin < pEnd
        }
        if (overlapping.isNotEmpty()) {
            return overlapping.first().indexNo to overlapping.last().indexNo
        }

        // 考试落在课间/午休/晚间节次外：就近吸附到最接近的节次，并按时长推算占格数
        val anchor = valid.firstOrNull { hhmmToMin(it.startTime) >= startMin } ?: valid.last()
        val durationMin = (endMin - startMin).coerceAtLeast(1)
        val span = ((durationMin + 25) / 50).coerceIn(1, maxUnit - anchor.indexNo + 1)
        return anchor.indexNo to (anchor.indexNo + span - 1).coerceIn(anchor.indexNo, maxUnit)
    }

    private fun hhmmToMin(hhmm: Int): Int = (hhmm / 100) * 60 + (hhmm % 100)
}
