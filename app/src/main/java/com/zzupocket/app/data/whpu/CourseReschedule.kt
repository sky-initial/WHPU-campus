package com.zzupocket.app.data.whpu

import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class WholeDayRescheduleMode {
    /** 将某天的全部学校课程整体调至另一天（如国庆/五一调休补课） */
    MOVE,
    /** 将某天的全部学校课程设为放假停课 */
    CANCEL,
}

/**
 * 本地调课/停课记录（持久化在 `kv_cache`，按学期存储）。
 *
 * 采用「原课表不变 + 读取时叠加」的方式：
 * - 不污染教务原始数据，重新同步同一账号课表时调课记录自动保留；
 * - 随时可按单节、按整天批次或一键全部恢复原始课表；
 * - 课表网格、今日页、桌面小组件、上课免打扰/灵动岛倒计时、课表导出全部统一读取仓库，自动生效。
 */
@Serializable
data class CourseReschedule(
    val id: String,
    val targetSessionId: String,
    val courseCode: String,
    val courseName: String,
    val origWeekIndex: Int,
    val origWeekday: Int,
    val origStartUnit: Int,
    val origEndUnit: Int,
    val origRoom: String? = null,
    val cancelled: Boolean = false,
    val newWeekIndex: Int = origWeekIndex,
    val newWeekday: Int = origWeekday,
    val newStartUnit: Int = origStartUnit,
    val newEndUnit: Int = origEndUnit,
    val newRoom: String? = null,
    val note: String? = null,
    val batchId: String? = null,
    val batchLabel: String? = null,
    val updatedAt: Long = 0L,
) {
    /** 还原回原时间/教室且非停课 → 等价于无调课 */
    fun isNoOp(): Boolean = !cancelled &&
        newWeekIndex == origWeekIndex &&
        newWeekday == origWeekday &&
        newStartUnit == origStartUnit &&
        newEndUnit == origEndUnit &&
        newRoom.isNullOrBlank()
}

private data class SessionFallbackKey(
    val courseCode: String,
    val weekIndex: Int,
    val weekday: Int,
    val startUnit: Int,
    val endUnit: Int,
)

object CourseRescheduleEngine {
    const val KEY_PREFIX = "whpu-reschedule:"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun kvKey(semesterId: Int): String = "$KEY_PREFIX$semesterId"

    fun encode(items: List<CourseReschedule>): String = json.encodeToString(items)

    fun decode(raw: String?): List<CourseReschedule> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CourseReschedule>>(raw) }
            .getOrDefault(emptyList())
    }

    /**
     * 将调课记录叠加到原始课程列表上。
     * 优先按 `targetSessionId` 精确匹配；若重导课表后 `kbList` 顺序变化导致 id 变动，
     * 则兜底按 `(courseCode, origWeekIndex, origWeekday, origStartUnit, origEndUnit)` 匹配。
     */
    fun apply(
        sessions: List<Session>,
        reschedules: List<CourseReschedule>,
        periods: List<Period> = emptyList(),
    ): List<Session> {
        if (reschedules.isEmpty()) return sessions
        val sessionIds = sessions.mapTo(HashSet()) { it.id }
        val byId = HashMap<String, CourseReschedule>()
        val byFallback = HashMap<SessionFallbackKey, CourseReschedule>()
        for (rule in reschedules) {
            if (rule.targetSessionId in sessionIds) {
                byId[rule.targetSessionId] = rule
            } else {
                byFallback[
                    SessionFallbackKey(
                        courseCode = rule.courseCode,
                        weekIndex = rule.origWeekIndex,
                        weekday = rule.origWeekday,
                        startUnit = rule.origStartUnit,
                        endUnit = rule.origEndUnit,
                    ),
                ] = rule
            }
        }
        val periodMap = periods.associateBy { it.indexNo }
        val usedFallbackKeys = HashSet<SessionFallbackKey>()

        return sessions.mapNotNull { session ->
            val rule = byId[session.id] ?: run {
                val key = SessionFallbackKey(
                    courseCode = session.courseCode,
                    weekIndex = session.weekIndex,
                    weekday = session.weekday,
                    startUnit = session.startUnit,
                    endUnit = session.endUnit,
                )
                val fallback = byFallback[key]
                if (fallback != null && usedFallbackKeys.add(key)) fallback else null
            } ?: return@mapNotNull session

            if (rule.cancelled) return@mapNotNull null

            session.copy(
                weekIndex = rule.newWeekIndex,
                weekday = rule.newWeekday,
                startUnit = rule.newStartUnit,
                endUnit = rule.newEndUnit,
                // 调课后解除旧日期绑定，由新教学周+星期动态对应到新日期
                date = null,
                startTime = periodMap[rule.newStartUnit]?.startText ?: session.startTime,
                endTime = periodMap[rule.newEndUnit]?.endText ?: session.endTime,
                roomText = rule.newRoom?.trim()?.takeIf { it.isNotEmpty() } ?: session.roomText,
            )
        }
    }

    /**
     * 新增或更新单节调课记录。
     * 若对同一节课二次调课，保留其最早的教务原始时间/教室；
     * 若改回原时间且未改教室且非停课，则自动移除该条记录。
     */
    fun upsertSingle(
        existing: List<CourseReschedule>,
        incoming: CourseReschedule,
    ): List<CourseReschedule> {
        val prev = existing.firstOrNull { it.targetSessionId == incoming.targetSessionId }
        val normalized = if (prev != null) {
            incoming.copy(
                id = prev.id,
                origWeekIndex = prev.origWeekIndex,
                origWeekday = prev.origWeekday,
                origStartUnit = prev.origStartUnit,
                origEndUnit = prev.origEndUnit,
                origRoom = prev.origRoom,
                newRoom = incoming.newRoom?.trim()?.takeIf { it.isNotEmpty() && it != prev.origRoom },
                note = incoming.note?.trim()?.takeIf { it.isNotEmpty() },
            )
        } else {
            incoming.copy(
                newRoom = incoming.newRoom?.trim()?.takeIf { it.isNotEmpty() && it != incoming.origRoom },
                note = incoming.note?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
        val without = existing.filterNot { it.targetSessionId == incoming.targetSessionId }
        return if (normalized.isNoOp()) without else without + normalized
    }

    /**
     * 按天批量调休 / 全天放假停课。
     * 仅作用于学校课程（跳过 `source == "custom"` 的自定义日程）。
     *
     * @return `(更新后的全部调课记录, 本次受影响的节数)`
     */
    fun buildWholeDayAdjustment(
        rawSessions: List<Session>,
        existing: List<CourseReschedule>,
        fromWeek: Int,
        fromWeekday: Int,
        toWeek: Int,
        toWeekday: Int,
        mode: WholeDayRescheduleMode,
        note: String? = null,
        now: Long = System.currentTimeMillis(),
    ): Pair<List<CourseReschedule>, Int> {
        if (mode == WholeDayRescheduleMode.MOVE && fromWeek == toWeek && fromWeekday == toWeekday) {
            return existing to 0
        }
        val active = apply(rawSessions, existing)
        val targets = active.filter {
            it.source != "custom" && it.weekIndex == fromWeek && it.weekday == fromWeekday
        }
        if (targets.isEmpty()) return existing to 0

        val rawById = rawSessions.associateBy { it.id }
        val batchId = "day_$now"
        val fromLabel = "第${fromWeek}周周${weekdayZh(fromWeekday)}"
        val batchLabel = when (mode) {
            WholeDayRescheduleMode.MOVE -> "$fromLabel → 第${toWeek}周周${weekdayZh(toWeekday)}"
            WholeDayRescheduleMode.CANCEL -> "$fromLabel 全天停课"
        }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }

        var list = existing
        targets.forEachIndexed { idx, currentSession ->
            val raw = rawById[currentSession.id] ?: currentSession
            val incoming = CourseReschedule(
                id = "${batchId}_$idx",
                targetSessionId = currentSession.id,
                courseCode = currentSession.courseCode,
                courseName = currentSession.courseName,
                origWeekIndex = raw.weekIndex,
                origWeekday = raw.weekday,
                origStartUnit = raw.startUnit,
                origEndUnit = raw.endUnit,
                origRoom = raw.roomText,
                cancelled = mode == WholeDayRescheduleMode.CANCEL,
                newWeekIndex = if (mode == WholeDayRescheduleMode.MOVE) toWeek else currentSession.weekIndex,
                newWeekday = if (mode == WholeDayRescheduleMode.MOVE) toWeekday else currentSession.weekday,
                newStartUnit = currentSession.startUnit,
                newEndUnit = currentSession.endUnit,
                newRoom = currentSession.roomText?.takeIf { it != raw.roomText },
                note = cleanNote,
                batchId = batchId,
                batchLabel = batchLabel,
                updatedAt = now,
            )
            list = upsertSingle(list, incoming)
        }
        return list to targets.size
    }

    fun removeById(existing: List<CourseReschedule>, id: String): List<CourseReschedule> =
        existing.filterNot { it.id == id }

    fun removeByBatch(existing: List<CourseReschedule>, batchId: String): List<CourseReschedule> =
        existing.filterNot { it.batchId == batchId }

    /** 查找目标时段已有的其他课程（用于软冲突提醒，不阻断保存） */
    fun findConflicts(
        activeSessions: List<Session>,
        excludeSessionId: String?,
        weekIndex: Int,
        weekday: Int,
        startUnit: Int,
        endUnit: Int,
    ): List<Session> = activeSessions
        .filter {
            it.id != excludeSessionId &&
                it.weekIndex == weekIndex &&
                it.weekday == weekday &&
                it.startUnit <= endUnit &&
                startUnit <= it.endUnit
        }
        .sortedBy { it.startUnit }

    /** 为指定课程查找生效中的调课记录 */
    fun findForSession(
        reschedules: List<CourseReschedule>,
        session: Session,
    ): CourseReschedule? = reschedules.firstOrNull { it.targetSessionId == session.id }

    fun weekdayZh(weekday: Int): String = when (weekday) {
        1 -> "一"
        2 -> "二"
        3 -> "三"
        4 -> "四"
        5 -> "五"
        6 -> "六"
        else -> "日"
    }
}
