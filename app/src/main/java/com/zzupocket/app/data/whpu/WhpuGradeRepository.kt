package com.zzupocket.app.data.whpu

import androidx.room.invalidationTrackerFlow
import com.zzupocket.app.data.db.AppDatabase
import com.zzupocket.app.data.db.KvCacheEntity
import com.zzupocket.app.data.repo.ScheduleRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun interface WhpuGradeSource {
    suspend fun fetch(term: WhpuTerm): WhpuGrades
}

class WhpuGradeRepository(
    private val db: AppDatabase,
    private val scheduleRepository: ScheduleRepository,
    private val source: WhpuGradeSource,
    private val session: WhpuSessionManager,
) {
    fun observe(term: WhpuTerm) = db.kvCacheDao().observe(key(term)).map { entry ->
        entry?.let { WhpuGradesSnapshot(term, Json.decodeFromString<List<WhpuGrade>>(it.payload), it.fetchedAt) }
    }

    suspend fun cached(term: WhpuTerm): WhpuGradesSnapshot? = db.kvCacheDao().get(key(term))?.let {
        WhpuGradesSnapshot(term, Json.decodeFromString<List<WhpuGrade>>(it.payload), it.fetchedAt)
    }

    fun observeAllCached() = db.invalidationTrackerFlow("kv_cache").map { allCached() }

    suspend fun allCached(): List<WhpuGradesSnapshot> = db.kvCacheDao().whpuGradeEntries()
        .mapNotNull { entry ->
            val term = parseTermKey(entry.key) ?: return@mapNotNull null
            val list = runCatching { Json.decodeFromString<List<WhpuGrade>>(entry.payload) }.getOrNull()
                ?: return@mapNotNull null
            WhpuGradesSnapshot(term, list, entry.fetchedAt)
        }
        .sortedWith(compareBy<WhpuGradesSnapshot> { it.term.year }.thenBy { if (it.term.code == "3") 1 else 2 })

    suspend fun refresh(term: WhpuTerm, replaceAccount: Boolean = false, legacyAccount: WhpuAccountId? = null): WhpuGradesSnapshot {
        require(term.year in 2000..2199 && term.code in setOf("3", "12"))
        val revision = session.revision
        val context = currentCoroutineContext()
        val current = { context.ensureActive(); session.revision == revision }
        try {
            val result = source.fetch(term)
            if (!current()) throw WhpuAcademicException.SessionChanged()
            require(result.term == term) { "Grade term mismatch" }
            val snapshot = WhpuGradesSnapshot(term, result.grades, System.currentTimeMillis())
            scheduleRepository.withWhpuAccount(result.account, replaceAccount, current, legacyAccount) {
                db.kvCacheDao().put(KvCacheEntity(key(term), Json.encodeToString(result.grades), snapshot.fetchedAt, 0))
            }
            return snapshot
        } catch (e: WhpuAcademicException.SessionExpired) {
            if (session.revision == revision) session.clear()
            throw e
        }
    }

    private fun key(term: WhpuTerm) = "whpu-grades:${term.year}:${term.code}"

    private fun parseTermKey(key: String): WhpuTerm? {
        val parts = key.removePrefix("whpu-grades:").split(":")
        if (parts.size != 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val code = parts[1]
        if (year !in 2000..2199 || code !in setOf("3", "12")) return null
        return WhpuTerm(year, code)
    }
}
