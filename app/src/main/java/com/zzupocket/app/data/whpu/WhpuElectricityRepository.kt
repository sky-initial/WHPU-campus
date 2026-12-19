package com.zzupocket.app.data.whpu

import androidx.room.withTransaction
import com.zzupocket.app.data.db.AppDatabase
import com.zzupocket.app.data.db.KvCacheEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.math.BigDecimal

fun interface WhpuElectricitySource {
    suspend fun fetch(room: WhpuElectricityRoom): WhpuElectricitySnapshot
}

@Serializable data class WhpuElectricityReading(val room: WhpuElectricityRoom, val value: WhpuElectricityValue, val fetchedAt: Long)
@Serializable data class WhpuElectricityCache(
    val owner: WhpuCardOwner,
    val readings: List<WhpuElectricityReading>,
    val selectedRoom: WhpuElectricityRoom?,
) {
    val selected: WhpuElectricityReading? get() = readings.find { it.room == selectedRoom }
}

data class WhpuElectricityBatchResult(
    val cache: WhpuElectricityCache,
    val totalCount: Int,
    val refreshedCount: Int,
    val failedRooms: List<WhpuElectricityRoom>,
    val firstFailureMessage: String?,
)

/** Account snapshots contain independent meter/room readings. Old energy samples are never adopted. */
class WhpuElectricityRepository(
    private val db: AppDatabase,
    private val source: WhpuElectricitySource,
    private val session: WhpuCardSession,
    private val now: () -> Long = System::currentTimeMillis,
    private val onOwnerVerified: suspend (WhpuCardOwner) -> Unit = {},
) {
    private val dao = db.kvCacheDao()
    private val refreshMutex = Mutex()

    fun observeCurrent() = dao.observeLinked(ACTIVE_KEY).map { it?.decode() }
    suspend fun current(): WhpuElectricityCache? = dao.getLinked(ACTIVE_KEY)?.decode()
    suspend fun cached(owner: WhpuCardOwner): WhpuElectricityCache? = dao.get(key(owner))?.decode()

    suspend fun refresh(room: WhpuElectricityRoom, isCurrent: () -> Boolean = { true }): WhpuElectricityCache = refreshMutex.withLock {
        val revision = session.currentRevision()
        val result = source.fetch(room)
        if (result.sessionRevision != revision || !isCurrent()) throw WhpuElectricityException.SessionChanged()
        if (result.room != room) throw WhpuElectricityException.Parse()
        WhpuElectricityParser.requestContext(room)
        try {
            session.withCurrent(revision) {
                db.withTransaction {
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent()) throw WhpuElectricityException.SessionChanged()
                    val previous = cached(room.owner)
                    val reading = WhpuElectricityReading(room, result.value, now())
                    val readings = previous?.readings.orEmpty().filterNot { it.room == room } + reading
                    val cache = WhpuElectricityCache(room.owner, readings, room)
                    val target = key(room.owner)
                    dao.put(KvCacheEntity(target, Json.encodeToString(cache), reading.fetchedAt, 0))
                    dao.put(KvCacheEntity(ACTIVE_KEY, target, reading.fetchedAt, 0))
                    onOwnerVerified(room.owner)
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent()) throw WhpuElectricityException.SessionChanged()
                    cache
                }
            }
        } catch (_: WhpuCardException.SessionChanged) { throw WhpuElectricityException.SessionChanged() }
    }

    /**
     * 批量刷新同一账号下的多个已保存房间（例如空调 + 照明）：
     * - 保留用户原本的房间顺序与当前选中房间（不跳动首页/小组件展示）；
     * - 遇到登录失效或会话变更时立刻中止，保留全部旧缓存；
     * - 单个房间网络/服务临时失败时，其余成功房间原子写入，失败房间保留旧缓存。
     */
    suspend fun refreshAll(
        rooms: List<WhpuElectricityRoom>,
        isCurrent: () -> Boolean = { true },
    ): WhpuElectricityBatchResult = refreshMutex.withLock {
        val targets = rooms.distinct()
        require(targets.isNotEmpty())
        val owner = targets.first().owner
        require(targets.all { it.owner == owner })

        val revision = session.currentRevision()
        val collected = collectElectricityBatch(
            targets = targets,
            revision = revision,
            source = source,
            isCurrent = isCurrent,
        )

        val fetchedAt = now()
        val cache = try {
            session.withCurrent(revision) {
                db.withTransaction {
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent()) throw WhpuElectricityException.SessionChanged()
                    val previous = cached(owner)
                    val nextCache = mergeElectricityBatchCache(
                        owner = owner,
                        previous = previous,
                        succeeded = collected.succeeded,
                        fetchedAt = fetchedAt,
                    )
                    val target = key(owner)
                    dao.put(KvCacheEntity(target, Json.encodeToString(nextCache), fetchedAt, 0))
                    dao.put(KvCacheEntity(ACTIVE_KEY, target, fetchedAt, 0))
                    onOwnerVerified(owner)
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent()) throw WhpuElectricityException.SessionChanged()
                    nextCache
                }
            }
        } catch (_: WhpuCardException.SessionChanged) {
            throw WhpuElectricityException.SessionChanged()
        }

        WhpuElectricityBatchResult(
            cache = cache,
            totalCount = targets.size,
            refreshedCount = collected.succeeded.size,
            failedRooms = collected.failedRooms,
            firstFailureMessage = collected.firstFailureMessage,
        )
    }

    suspend fun select(room: WhpuElectricityRoom) = db.withTransaction {
        val target = key(room.owner)
        if (dao.get(ACTIVE_KEY)?.payload != target) throw WhpuElectricityException.SessionChanged()
        val cache = requireNotNull(cached(room.owner))
        val reading = requireNotNull(cache.readings.find { it.room == room })
        dao.put(KvCacheEntity(target, Json.encodeToString(cache.copy(selectedRoom = room)), reading.fetchedAt, 0))
    }

    /** Call only after the shared campus login has established this owner. */
    suspend fun activateOwner(owner: WhpuCardOwner) = db.withTransaction {
        val target = key(owner)
        val cache = dao.get(target)
        if (cache == null) dao.remove(ACTIVE_KEY)
        else dao.put(KvCacheEntity(ACTIVE_KEY, target, cache.fetchedAt, 0))
    }

    suspend fun acceptOwner(owner: WhpuCardOwner) = db.withTransaction {
        activateOwner(owner)
        onOwnerVerified(owner)
    }

    suspend fun deactivate() = dao.remove(ACTIVE_KEY)

    suspend fun clear(owner: WhpuCardOwner) = db.withTransaction {
        val target = key(owner)
        dao.remove(target)
        if (dao.get(ACTIVE_KEY)?.payload == target) dao.remove(ACTIVE_KEY)
    }

    private fun key(owner: WhpuCardOwner): String {
        require(owner.id.toLongOrNull()?.let { it > 0 } == true)
        return "whpu-electricity:owner:${owner.id}"
    }
    private fun KvCacheEntity.decode(): WhpuElectricityCache {
        val cache = Json.decodeFromString(ElectricityCacheSerializer, payload)
        return cache.copy(readings = cache.readings.map { reading ->
            if (reading.room.feeItemId == WHPU_CHANGQING_JINHU_ELECTRICITY &&
                reading.value.kind == WhpuElectricityReadingKind.SCHOOL_REMAINING) {
                reading.copy(value = reading.value.copy(kind = WhpuElectricityReadingKind.YUAN))
            } else reading
        })
    }

    companion object { internal const val ACTIVE_KEY = "whpu-electricity:active" }
}

internal data class CollectedElectricityBatch(
    val succeeded: Map<WhpuElectricityRoom, WhpuElectricityValue>,
    val failedRooms: List<WhpuElectricityRoom>,
    val firstFailureMessage: String?,
)

internal suspend fun collectElectricityBatch(
    targets: List<WhpuElectricityRoom>,
    revision: Long,
    source: WhpuElectricitySource,
    isCurrent: () -> Boolean = { true },
): CollectedElectricityBatch {
    val succeeded = linkedMapOf<WhpuElectricityRoom, WhpuElectricityValue>()
    val failedRooms = mutableListOf<WhpuElectricityRoom>()
    var firstError: Exception? = null

    for (room in targets) {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) throw WhpuElectricityException.SessionChanged()
        try {
            val result = source.fetch(room)
            if (result.sessionRevision != revision || !isCurrent()) {
                throw WhpuElectricityException.SessionChanged()
            }
            if (result.room != room) throw WhpuElectricityException.Parse()
            WhpuElectricityParser.requestContext(room)
            succeeded[room] = result.value
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: WhpuElectricityException.SessionExpired) {
            throw e
        } catch (e: WhpuElectricityException.SessionChanged) {
            throw e
        } catch (_: WhpuCardException.SessionExpired) {
            throw WhpuElectricityException.SessionExpired()
        } catch (_: WhpuCardException.SessionChanged) {
            throw WhpuElectricityException.SessionChanged()
        } catch (e: Exception) {
            failedRooms += room
            if (firstError == null) firstError = e
        }
    }

    if (succeeded.isEmpty()) {
        throw firstError ?: WhpuElectricityException.Network()
    }

    return CollectedElectricityBatch(
        succeeded = succeeded,
        failedRooms = failedRooms.toList(),
        firstFailureMessage = firstError?.message,
    )
}

internal fun mergeElectricityBatchCache(
    owner: WhpuCardOwner,
    previous: WhpuElectricityCache?,
    succeeded: Map<WhpuElectricityRoom, WhpuElectricityValue>,
    fetchedAt: Long,
): WhpuElectricityCache {
    val previousList = previous?.readings.orEmpty()
    val updatedExisting = previousList.map { old ->
        val nextVal = succeeded[old.room]
        if (nextVal != null) WhpuElectricityReading(old.room, nextVal, fetchedAt) else old
    }
    val existingRooms = previousList.map { it.room }.toSet()
    val added = succeeded.entries
        .filter { (room, _) -> room !in existingRooms }
        .map { (room, value) -> WhpuElectricityReading(room, value, fetchedAt) }
    val readings = updatedExisting + added
    val selectedRoom = previous?.selectedRoom?.takeIf { sel -> readings.any { it.room == sel } }
        ?: readings.first().room
    return WhpuElectricityCache(owner, readings, selectedRoom)
}

/** Older fen/yuan readings remain money; preserve their selection, timestamps and decimal precision. */
private object ElectricityCacheSerializer : JsonTransformingSerializer<WhpuElectricityCache>(WhpuElectricityCache.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val cache = element.jsonObject
        val readings = cache.getValue("readings").jsonArray.map { value ->
            val reading = value.jsonObject
            if ("value" in reading) reading else {
                val yuan = reading["balanceYuan"]?.jsonPrimitive?.content
                    ?: BigDecimal.valueOf(reading.getValue("balanceFen").jsonPrimitive.long, 2).toPlainString()
                val amount = buildJsonObject {
                    put("number", yuan)
                    put("kind", WhpuElectricityReadingKind.YUAN.name)
                }
                JsonObject(reading.filterKeys { it != "balanceFen" && it != "balanceYuan" } + ("value" to amount))
            }
        }
        return JsonObject(cache + ("readings" to JsonArray(readings)))
    }
}
