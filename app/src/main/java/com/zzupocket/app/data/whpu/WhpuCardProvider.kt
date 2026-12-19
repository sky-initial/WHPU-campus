package com.zzupocket.app.data.whpu

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 校园卡 / 宿舍电费会话令牌持久化接口（只存短期 bearer 令牌与来源，不存密码）。
 * 实现方须使用设备加密存储（EncryptedSharedPreferences）并排除云备份。
 */
interface WhpuCardSessionStore {
    // Not a data class: generated toString/copy must not expose credentials.
    class StoredSession(
        val token: String,
        val userAgent: String,
        val origin: String,
        val observedFeeItems: Map<String, String> = emptyMap(),
    )

    fun load(): StoredSession?
    fun save(session: StoredSession)
    fun saveObservedFeeItems(items: Map<String, String>)
    fun clear()
}

/** Supports optional encrypted persistence via [WhpuCardSessionStore]; defaults to in-memory for tests. */
class WhpuCardSession(
    private val store: WhpuCardSessionStore? = null,
) {
    private val mutex = Mutex()
    private var authorization: String? = null
    private var userAgent: String? = null
    private var origin: String = WhpuCardWebHandoff.DEFAULT_ORIGIN
    private var revision = 0L
    private val observedFeeItems = linkedMapOf<String, String>()

    init {
        restoreFromStore()
    }

    private fun restoreFromStore() {
        val saved = runCatching { store?.load() }.getOrNull() ?: return
        val token = saved.token.trim()
        val ua = saved.userAgent
        val normalizedOrigin = WhpuCardWebHandoff.canonicalOrigin(saved.origin) ?: return
        if (token.isBlank() || token.any { it.isWhitespace() || it.isISOControl() }) return
        if (ua.isBlank() || '\r' in ua || '\n' in ua) return
        authorization = "bearer $token"
        userAgent = ua
        origin = normalizedOrigin
        synchronized(observedFeeItems) {
            saved.observedFeeItems.forEach { (id, label) ->
                if (id.toLongOrNull()?.let { it > 0 } == true) {
                    observedFeeItems[id] = label.trim().ifBlank { "电费分组 #$id" }
                }
            }
        }
    }

    private fun snapshotObservedFeeItems(): Map<String, String> = synchronized(observedFeeItems) {
        LinkedHashMap(observedFeeItems)
    }

    fun recordObservedFeeItem(feeItemId: String, name: String) {
        if (feeItemId.toLongOrNull()?.let { it > 0 } != true) return
        val label = name.trim().ifBlank { "电费分组 #$feeItemId" }
        val snapshot = synchronized(observedFeeItems) {
            if (observedFeeItems[feeItemId] == label) return
            observedFeeItems[feeItemId] = label
            LinkedHashMap(observedFeeItems)
        }
        runCatching { store?.saveObservedFeeItems(snapshot) }
    }

    fun observedFeeItems(): List<WhpuElectricityFeeItem> = synchronized(observedFeeItems) {
        observedFeeItems.entries.map { WhpuElectricityFeeItem(it.key, it.value, dynamic = true) }
    }

    suspend fun accept(token: String, tokenType: String = "bearer", userAgent: String,
        origin: String = WhpuCardWebHandoff.DEFAULT_ORIGIN,
        expectedRevision: Long? = null, isCurrent: () -> Boolean = { true }) = mutex.withLock {
        require(token.isNotBlank() && token.none { it.isWhitespace() || it.isISOControl() })
        require(tokenType.equals("bearer", ignoreCase = true))
        require(userAgent.isNotBlank() && '\r' !in userAgent && '\n' !in userAgent)
        val normalizedOrigin = requireNotNull(WhpuCardWebHandoff.canonicalOrigin(origin)) { "Unsupported card origin" }
        if ((expectedRevision != null && revision != expectedRevision) || !isCurrent()) {
            throw WhpuCardException.SessionChanged()
        }
        authorization = "bearer $token"
        this.userAgent = userAgent
        this.origin = normalizedOrigin
        revision += 1
        val persisted = WhpuCardSessionStore.StoredSession(
            token = token,
            userAgent = userAgent,
            origin = normalizedOrigin,
            observedFeeItems = snapshotObservedFeeItems(),
        )
        runCatching { store?.save(persisted) }
    }

    /**
     * 仅当令牌、来源或 UA 发生变化时更新会话并递增代次；
     * 避免网页停留在同一会话时重复触发无意义的代次递增或写盘。
     */
    suspend fun acceptIfDifferent(
        token: String,
        tokenType: String = "bearer",
        userAgent: String,
        origin: String = WhpuCardWebHandoff.DEFAULT_ORIGIN,
        isCurrent: () -> Boolean = { true },
    ): Boolean = mutex.withLock {
        require(token.isNotBlank() && token.none { it.isWhitespace() || it.isISOControl() })
        require(tokenType.equals("bearer", ignoreCase = true))
        require(userAgent.isNotBlank() && '\r' !in userAgent && '\n' !in userAgent)
        val normalizedOrigin = requireNotNull(WhpuCardWebHandoff.canonicalOrigin(origin)) { "Unsupported card origin" }
        if (!isCurrent()) throw WhpuCardException.SessionChanged()
        val newAuth = "bearer $token"
        if (authorization == newAuth && this.userAgent == userAgent && this.origin == normalizedOrigin) {
            return@withLock false
        }
        authorization = newAuth
        this.userAgent = userAgent
        this.origin = normalizedOrigin
        revision += 1
        val persisted = WhpuCardSessionStore.StoredSession(
            token = token,
            userAgent = userAgent,
            origin = normalizedOrigin,
            observedFeeItems = snapshotObservedFeeItems(),
        )
        runCatching { store?.save(persisted) }
        true
    }

    suspend fun clear() = mutex.withLock {
        authorization = null
        userAgent = null
        origin = WhpuCardWebHandoff.DEFAULT_ORIGIN
        synchronized(observedFeeItems) { observedFeeItems.clear() }
        revision += 1
        runCatching { store?.clear() }
    }

    internal suspend fun currentRevision(): Long = mutex.withLock { revision }

    internal suspend fun clearIfCurrent(expectedRevision: Long) = mutex.withLock {
        if (revision == expectedRevision) {
            authorization = null; userAgent = null; origin = WhpuCardWebHandoff.DEFAULT_ORIGIN; revision += 1
            runCatching { store?.clear() }
        }
    }

    internal suspend fun capture(): Lease = mutex.withLock { Lease(
        revision, authorization ?: throw WhpuCardException.SessionExpired(),
        userAgent ?: throw WhpuCardException.SessionExpired(),
        origin,
    ) }

    internal suspend fun check(expectedRevision: Long) = withCurrent(expectedRevision) { }

    internal suspend fun <T> withCurrent(expectedRevision: Long, block: suspend () -> T): T = mutex.withLock {
        if (revision != expectedRevision) throw WhpuCardException.SessionChanged()
        block()
    }

    internal suspend fun check(lease: Lease) = check(lease.revision)

    // Not a data class: generated toString/copy must not expose credentials.
    internal class Lease(val revision: Long, val authorization: String, val userAgent: String, val origin: String)
}

/** Only the verified, read-only WHPU campus-card endpoints are used. No old CAS client. */
class WhpuCardProvider(
    private val session: WhpuCardSession,
    client: OkHttpClient = OkHttpClient(),
    private val maxPages: Int = 500,
) {
    private val client = client.newBuilder()
        .withWhpuPreferIpv4Dns(client)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true).build()

    suspend fun fetch(): WhpuCardSnapshot {
        val lease = session.capture()
        return try { fetch(lease) } catch (e: WhpuCardException.SessionExpired) {
            session.clearIfCurrent(lease.revision)
            throw e
        }
    }

    private suspend fun fetch(lease: WhpuCardSession.Lease): WhpuCardSnapshot {
        val owner = WhpuCardParser.owner(get(lease, "/berserker-base/user"))
        val type = WhpuCardParser.balanceType(get(lease, "/berserker-app/frontInfo"))
        val cards = WhpuCardParser.cards(get(lease, "/berserker-app/ykt/tsm/queryCard"), type)
        val transactions = if (cards.isEmpty()) emptyList() else collectWhpuCardPages(maxPages) { page ->
            WhpuCardParser.page(get(lease, "/berserker-search/search/personal/turnover",
                mapOf("size" to "8", "current" to page.toString())), cards.map { it.account }.toSet()).also {
                if (it.size != 8) throw WhpuCardException.Parse()
            }
        }
        if (owner != WhpuCardParser.owner(get(lease, "/berserker-base/user"))) {
            throw WhpuCardException.SessionChanged()
        }
        session.check(lease)
        return WhpuCardSnapshot(lease.revision, owner, cards, transactions)
    }

    private suspend fun get(lease: WhpuCardSession.Lease, path: String,
        query: Map<String, String> = emptyMap()): String {
        session.check(lease)
        val url = lease.origin.toHttpUrl().newBuilder().encodedPath(path)
            .addQueryParameter("synAccessSource", "h5")
        query.forEach { (key, value) -> url.addQueryParameter(key, value) }
        val request = Request.Builder().url(url.build()).get()
            .header("synjones-auth", lease.authorization)
            .header("User-Agent", lease.userAgent)
            .header("Accept", "application/json").build()
        val body = client.newCall(request).awaitCardBody()
        session.check(lease)
        return body
    }
}

private suspend fun Call.awaitCardBody(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(WhpuCardException.Network())
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val body = response.use {
                    if (it.code == 401 || it.isRedirect) throw WhpuCardException.SessionExpired()
                    if (!it.isSuccessful) throw WhpuCardException.Http(it.code)
                    it.body?.string() ?: throw WhpuCardException.Parse()
                }
                if (continuation.isActive) continuation.resume(body)
            } catch (_: IOException) {
                if (continuation.isActive) continuation.resumeWithException(WhpuCardException.Network())
            } catch (e: WhpuCardException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    })
}
