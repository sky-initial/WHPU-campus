package com.zzupocket.app.data.whpu

import androidx.room.withTransaction
import com.zzupocket.app.data.db.AppDatabase
import com.zzupocket.app.data.db.KvCacheEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun interface WhpuTuitionSource {
    suspend fun fetch(): WhpuTuitionSnapshot
}

/**
 * 学费离线快照仓库：复用 Room `kv_cache`，按账号哈希分区并单事务切换指针；
 * 网络、解析或会话异常时完整保留旧缓存。
 */
class WhpuTuitionRepository(
    private val db: AppDatabase,
    private val source: WhpuTuitionSource,
    private val session: WhpuTuitionSession,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.kvCacheDao()
    private val refreshMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun observeCurrent() = dao.observeLinked(ACTIVE_KEY).map { it?.decode() }
    suspend fun current(): WhpuTuitionCache? = dao.getLinked(ACTIVE_KEY)?.decode()
    suspend fun cached(owner: WhpuTuitionOwner): WhpuTuitionCache? = dao.get(key(owner))?.decode()

    suspend fun refresh(isCurrent: () -> Boolean = { true }): WhpuTuitionCache = refreshMutex.withLock {
        val revision = session.currentRevision()
        val result = source.fetch()
        if (result.sessionRevision != revision || !isCurrent()) {
            throw WhpuTuitionException.SessionChanged()
        }
        val target = key(result.owner)
        session.withCurrent(revision) {
            db.withTransaction {
                currentCoroutineContext().ensureActive()
                if (!isCurrent()) throw WhpuTuitionException.SessionChanged()
                val cache = WhpuTuitionCache(
                    owner = result.owner,
                    summary = result.summary,
                    unpaidItems = result.unpaidItems,
                    orders = result.orders,
                    receipts = result.receipts,
                    fetchedAt = now(),
                )
                dao.put(KvCacheEntity(target, json.encodeToString(cache), cache.fetchedAt, 0))
                dao.put(KvCacheEntity(ACTIVE_KEY, target, cache.fetchedAt, 0))
                currentCoroutineContext().ensureActive()
                if (!isCurrent()) throw WhpuTuitionException.SessionChanged()
                cache
            }
        }
    }

    suspend fun clear(owner: WhpuTuitionOwner) = db.withTransaction {
        val target = key(owner)
        dao.remove(target)
        if (dao.get(ACTIVE_KEY)?.payload == target) dao.remove(ACTIVE_KEY)
    }

    private fun KvCacheEntity.decode(): WhpuTuitionCache? =
        runCatching { json.decodeFromString<WhpuTuitionCache>(payload) }.getOrNull()

    private fun key(owner: WhpuTuitionOwner): String {
        require(owner.id.isNotBlank() && owner.id.all { it.isLetterOrDigit() })
        return "whpu-tuition:owner:${owner.id}"
    }

    companion object {
        internal const val ACTIVE_KEY = "whpu-tuition:active"
    }
}
