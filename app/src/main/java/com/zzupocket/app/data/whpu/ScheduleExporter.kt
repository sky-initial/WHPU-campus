package com.zzupocket.app.data.whpu

import com.zzupocket.app.core.WeekMath
import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.data.repo.ScheduleRepository
import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class ScheduleExportFormat(
    val label: String,
    val description: String,
    val extension: String,
    val mimeType: String,
) {
    ICS(
        label = "日历文件 (.ics)",
        description = "可导入手机系统日历、Google 日历或 Apple 日历，自动生成提醒",
        extension = "ics",
        mimeType = "text/calendar",
    ),
    JSON(
        label = "结构化备份 (.json)",
        description = "完整导出课表、作息、自定义日程与考试数据，便于备份与二次处理",
        extension = "json",
        mimeType = "application/json",
    ),
    PNG(
        label = "周课表高清图 (.png)",
        description = "将选定教学周的课表渲染为清晰长图，方便保存或分享",
        extension = "png",
        mimeType = "image/png",
    ),
}

data class ScheduleExportOptions(
    val includeCourses: Boolean = true,
    val includeCustom: Boolean = true,
    val includeExams: Boolean = true,
)

data class ScheduleExportBundle(
    val semesterName: String,
    val semesterId: Int,
    val weekSettings: WeekSettings,
    val periods: List<Period>,
    val sessions: List<Session>,
    val exams: List<WhpuExam>,
    val exportedAt: Instant = Instant.now(),
)

data class IcsExportResult(
    val content: String,
    val eventCount: Int,
    val skippedCount: Int,
)

@Serializable
data class ExportedScheduleJson(
    val schema: String = "whpu-pocket-export-v1",
    val exportedAt: String,
    val semesterId: Int,
    val semesterName: String,
    val weekOneStart: String?,
    val periods: List<ExportedPeriodJson>,
    val sessions: List<ExportedSessionJson>,
    val exams: List<WhpuExam>,
)

@Serializable
data class ExportedPeriodJson(
    val indexNo: Int,
    val name: String,
    val startText: String,
    val endText: String,
)

@Serializable
data class ExportedSessionJson(
    val id: String,
    val source: String,
    val courseCode: String,
    val courseName: String,
    val weekIndex: Int,
    val weekday: Int,
    val startUnit: Int,
    val endUnit: Int,
    val date: String?,
    val startTime: String?,
    val endTime: String?,
    val teacherName: String?,
    val roomText: String?,
    val campusText: String?,
)

object ScheduleExporter {
    private val prettyJson = Json { prettyPrint = true; encodeDefaults = true }
    private val icsDateTimeFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val icsUtcFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(java.time.ZoneOffset.UTC)
    private val clockFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun suggestedFileName(semesterName: String, format: ScheduleExportFormat, weekIndex: Int? = null): String {
        val safeSemester = semesterName
            .replace(Regex("""[\\/:*?"<>|\s]+"""), "_")
            .trim('_')
            .ifBlank { "WHPU课表" }
        val suffix = if (format == ScheduleExportFormat.PNG && weekIndex != null) "_第${weekIndex}周" else ""
        return "${safeSemester}${suffix}.${format.extension}"
    }

    fun filterSessions(sessions: List<Session>, options: ScheduleExportOptions): List<Session> =
        sessions.filter { session ->
            val isCustom = session.source == ScheduleRepository.SOURCE_CUSTOM
            (isCustom && options.includeCustom) || (!isCustom && options.includeCourses)
        }

    fun toJson(bundle: ScheduleExportBundle, options: ScheduleExportOptions): String {
        val selectedSessions = filterSessions(bundle.sessions, options)
        val selectedExams = if (options.includeExams) bundle.exams else emptyList()
        val payload = ExportedScheduleJson(
            exportedAt = bundle.exportedAt.atZone(WhpuCalendar.zone).toOffsetDateTime().toString(),
            semesterId = bundle.semesterId,
            semesterName = bundle.semesterName,
            weekOneStart = bundle.weekSettings.weekOneStart?.toString(),
            periods = bundle.periods.sortedBy { it.indexNo }.map {
                ExportedPeriodJson(it.indexNo, it.nameZh, it.startText, it.endText)
            },
            sessions = selectedSessions.map { s ->
                ExportedSessionJson(
                    id = s.id,
                    source = s.source,
                    courseCode = s.courseCode,
                    courseName = s.courseName,
                    weekIndex = s.weekIndex,
                    weekday = s.weekday,
                    startUnit = s.startUnit,
                    endUnit = s.endUnit,
                    date = s.date,
                    startTime = s.startTime,
                    endTime = s.endTime,
                    teacherName = s.teacherName,
                    roomText = s.roomText,
                    campusText = s.campusText,
                )
            },
            exams = selectedExams,
        )
        return prettyJson.encodeToString(payload)
    }

    fun toIcs(bundle: ScheduleExportBundle, options: ScheduleExportOptions): IcsExportResult {
        val byUnit = bundle.periods.associateBy { it.indexNo }
        val dtStamp = icsUtcFmt.format(bundle.exportedAt)
        val sb = StringBuilder()
        fun line(text: String) {
            sb.append(text).append("\r\n")
        }

        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//WHPU Pocket//Schedule Export//ZH")
        line("CALSCALE:GREGORIAN")
        line("X-WR-CALNAME:${escapeIcs(bundle.semesterName)}")
        line("X-WR-TIMEZONE:Asia/Shanghai")
        line("BEGIN:VTIMEZONE")
        line("TZID:Asia/Shanghai")
        line("BEGIN:STANDARD")
        line("DTSTART:19700101T000000")
        line("TZOFFSETFROM:+0800")
        line("TZOFFSETTO:+0800")
        line("TZNAME:CST")
        line("END:STANDARD")
        line("END:VTIMEZONE")

        var events = 0
        var skipped = 0

        filterSessions(bundle.sessions, options).forEachIndexed { idx, session ->
            val date = resolveDate(session, bundle.weekSettings)
            val start = session.startTime?.let(::parseTime) ?: byUnit[session.startUnit]?.startTime?.let(::hhmm)
            val end = session.endTime?.let(::parseTime) ?: byUnit[session.endUnit]?.endTime?.let(::hhmm)
            if (date == null || start == null || end == null || end <= start) {
                skipped++
                return@forEachIndexed
            }
            val isCustom = session.source == ScheduleRepository.SOURCE_CUSTOM
            val summary = if (isCustom) "[日程] ${session.courseName}" else session.courseName
            val location = listOfNotNull(
                session.campusText?.trim()?.takeIf { it.isNotEmpty() },
                session.roomText?.trim()?.takeIf { it.isNotEmpty() },
            ).distinct().joinToString(" ")
            val descParts = buildList {
                if (session.weekIndex > 0) add("第${session.weekIndex}周")
                if (session.startUnit > 0 && session.endUnit >= session.startUnit) {
                    add("第${session.startUnit}-${session.endUnit}节")
                }
                session.teacherName?.trim()?.takeIf { it.isNotEmpty() }?.let { add("教师：$it") }
            }
            val uid = "whpu-session-${bundle.semesterId}-${session.id.hashCode().toUInt()}-$idx@whpupocket.app"
            line("BEGIN:VEVENT")
            line("UID:$uid")
            line("DTSTAMP:$dtStamp")
            line("DTSTART;TZID=Asia/Shanghai:${icsDateTimeFmt.format(date.atTime(start))}")
            line("DTEND;TZID=Asia/Shanghai:${icsDateTimeFmt.format(date.atTime(end))}")
            line("SUMMARY:${escapeIcs(summary)}")
            if (location.isNotBlank()) line("LOCATION:${escapeIcs(location)}")
            if (descParts.isNotEmpty()) line("DESCRIPTION:${escapeIcs(descParts.joinToString(" · "))}")
            line("END:VEVENT")
            events++
        }

        if (options.includeExams) {
            bundle.exams.forEachIndexed { idx, exam ->
                val time = WhpuExamAgenda.parseTime(exam.timeText)
                if (time == null) {
                    skipped++
                    return@forEachIndexed
                }
                val location = listOfNotNull(
                    exam.campus?.trim()?.takeIf { it.isNotEmpty() },
                    exam.location?.trim()?.takeIf { it.isNotEmpty() },
                ).distinct().joinToString(" ")
                val descParts = buildList {
                    exam.examName?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                    exam.mode?.trim()?.takeIf { it.isNotEmpty() }?.let { add("方式：$it") }
                    exam.remark?.trim()?.takeIf { it.isNotEmpty() }?.let { add("备注：$it") }
                    if (exam.isManual) add("来源：手动添加")
                }
                val uid = "whpu-exam-${bundle.semesterId}-${exam.courseName.hashCode().toUInt()}-$idx@whpupocket.app"
                line("BEGIN:VEVENT")
                line("UID:$uid")
                line("DTSTAMP:$dtStamp")
                line("DTSTART;TZID=Asia/Shanghai:${icsDateTimeFmt.format(time.date.atTime(time.start))}")
                line("DTEND;TZID=Asia/Shanghai:${icsDateTimeFmt.format(time.date.atTime(time.end))}")
                line("SUMMARY:${escapeIcs("[考试] ${exam.courseName}")}")
                if (location.isNotBlank()) line("LOCATION:${escapeIcs(location)}")
                if (descParts.isNotEmpty()) line("DESCRIPTION:${escapeIcs(descParts.joinToString(" · "))}")
                line("END:VEVENT")
                events++
            }
        }

        line("END:VCALENDAR")
        return IcsExportResult(sb.toString(), events, skipped)
    }

    private fun resolveDate(session: Session, settings: WeekSettings): LocalDate? {
        if (session.date != null) {
            return runCatching { LocalDate.parse(session.date) }.getOrNull()
        }
        val firstDay = settings.weekOneStart ?: return null
        if (session.weekday !in 1..7 || session.weekIndex < 1) return null
        if (settings.totalWeeks != null && session.weekIndex > settings.totalWeeks) return null
        return WeekMath.dateOf(firstDay, session.weekIndex, session.weekday, settings.startDay)
    }

    private fun parseTime(value: String): LocalTime? = runCatching { LocalTime.parse(value) }.getOrNull()
    private fun hhmm(value: Int): LocalTime? = runCatching { LocalTime.of(value / 100, value % 100) }.getOrNull()

    internal fun escapeIcs(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
        .replace(",", "\\,")
        .replace(";", "\\;")
}
