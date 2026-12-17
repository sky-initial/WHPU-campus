package com.zzupocket.app.data.whpu

import androidx.room.invalidationTrackerFlow
import androidx.room.withTransaction
import com.zzupocket.app.data.db.AppDatabase
import com.zzupocket.app.data.db.KvCacheEntity
import com.zzupocket.app.data.repo.ScheduleRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

fun interface WhpuExamSource {
    suspend fun fetch(term: WhpuTerm): WhpuExams
}

class WhpuExamRepository(
    private val db: AppDatabase,
    private val scheduleRepository: ScheduleRepository,
    private val source: WhpuExamSource,
    private val session: WhpuSessionManager,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeCurrent() = db.invalidationTrackerFlow("semesters", "kv_cache").map { cachedCurrent() }

    suspend fun cachedCurrent(): CurrentWhpuExams = db.withTransaction {
        val term = scheduleRepository.currentSemester()?.id?.let(WhpuTerm::fromSemesterId)
        CurrentWhpuExams(term, term?.let { cached(it) })
    }

    fun observe(term: WhpuTerm) = db.invalidationTrackerFlow("kv_cache").map { cached(term) }

    suspend fun cached(term: WhpuTerm): WhpuExamsSnapshot? = db.withTransaction {
        val schoolEntry = db.kvCacheDao().get(key(term))
        val manualEntry = db.kvCacheDao().get(manualKey(term))
        if (schoolEntry == null && manualEntry == null) return@withTransaction null
        val schoolExams = schoolEntry?.let { json.decodeFromString<List<WhpuExam>>(it.payload) }.orEmpty()
        val manualExams = manualEntry?.let { json.decodeFromString<List<WhpuExam>>(it.payload) }.orEmpty()
        if (schoolEntry == null && manualExams.isEmpty()) return@withTransaction null
        val fetchedAt = schoolEntry?.fetchedAt ?: manualEntry!!.fetchedAt
        WhpuExamsSnapshot(term, schoolExams + manualExams, fetchedAt)
    }

    suspend fun hasSchoolSnapshot(term: WhpuTerm): Boolean = db.kvCacheDao().get(key(term)) != null

    suspend fun cachedManualExams(term: WhpuTerm): List<WhpuExam> =
        db.kvCacheDao().get(manualKey(term))?.let { json.decodeFromString<List<WhpuExam>>(it.payload) }.orEmpty()

    suspend fun addManualExam(
        term: WhpuTerm,
        courseName: String,
        date: LocalDate,
        startTime: LocalTime,
        endTime: LocalTime,
        location: String? = null,
        campus: String? = null,
        remark: String? = null,
    ): WhpuExam {
        val cleanName = courseName.trim()
        require(cleanName.isNotEmpty()) { "请输入考试名称" }
        val exam = WhpuExam(
            courseName = cleanName,
            courseCode = null,
            timeText = WhpuExamAgenda.formatTime(date, startTime, endTime),
            location = location?.trim()?.takeIf { it.isNotEmpty() },
            campus = campus?.trim()?.takeIf { it.isNotEmpty() },
            examName = "手动添加",
            remark = remark?.trim()?.takeIf { it.isNotEmpty() },
            retake = null,
            assessment = null,
            mode = null,
            manualId = UUID.randomUUID().toString(),
        )
        db.withTransaction {
            val current = cachedManualExams(term)
            saveManualExamsLocked(term, current + exam)
        }
        return exam
    }

    suspend fun updateManualExam(
        term: WhpuTerm,
        manualId: String,
        courseName: String,
        date: LocalDate,
        startTime: LocalTime,
        endTime: LocalTime,
        location: String? = null,
        campus: String? = null,
        remark: String? = null,
    ): WhpuExam {
        val cleanName = courseName.trim()
        require(cleanName.isNotEmpty()) { "请输入考试名称" }
        val updated = WhpuExam(
            courseName = cleanName,
            courseCode = null,
            timeText = WhpuExamAgenda.formatTime(date, startTime, endTime),
            location = location?.trim()?.takeIf { it.isNotEmpty() },
            campus = campus?.trim()?.takeIf { it.isNotEmpty() },
            examName = "手动添加",
            remark = remark?.trim()?.takeIf { it.isNotEmpty() },
            retake = null,
            assessment = null,
            mode = null,
            manualId = manualId,
        )
        db.withTransaction {
            val current = cachedManualExams(term)
            val next = if (current.any { it.manualId == manualId }) {
                current.map { if (it.manualId == manualId) updated else it }
            } else {
                current + updated
            }
            saveManualExamsLocked(term, next)
        }
        return updated
    }

    suspend fun deleteManualExam(term: WhpuTerm, manualId: String) {
        db.withTransaction {
            val next = cachedManualExams(term).filterNot { it.manualId == manualId }
            saveManualExamsLocked(term, next)
        }
    }

    private suspend fun saveManualExamsLocked(term: WhpuTerm, exams: List<WhpuExam>) {
        if (exams.isEmpty()) {
            db.kvCacheDao().remove(manualKey(term))
        } else {
            db.kvCacheDao().put(
                KvCacheEntity(manualKey(term), json.encodeToString(exams), System.currentTimeMillis(), 0),
            )
        }
    }

    suspend fun refresh(term: WhpuTerm, replaceAccount: Boolean = false, legacyAccount: WhpuAccountId? = null): WhpuExamsSnapshot {
        require(term.year in 2000..2199 && term.code in setOf("3", "12"))
        val revision = session.revision
        val context = currentCoroutineContext()
        val current = { context.ensureActive(); session.revision == revision }
        try {
            val result = source.fetch(term)
            if (!current()) throw WhpuAcademicException.SessionChanged()
            require(result.term == term) { "Exam term mismatch" }
            val fetchedAt = System.currentTimeMillis()
            scheduleRepository.withWhpuAccount(result.account, replaceAccount, current, legacyAccount) {
                db.kvCacheDao().put(KvCacheEntity(key(term), json.encodeToString(result.exams), fetchedAt, 0))
            }
            val manual = cachedManualExams(term)
            return WhpuExamsSnapshot(term, result.exams + manual, fetchedAt)
        } catch (e: WhpuAcademicException.SessionExpired) {
            if (session.revision == revision) session.clear()
            throw e
        }
    }

    private fun key(term: WhpuTerm) = "whpu-exams:${term.year}:${term.code}"
    private fun manualKey(term: WhpuTerm) = "whpu-manual-exams:${term.year}:${term.code}"
}
