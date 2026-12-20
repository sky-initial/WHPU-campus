package com.zzupocket.app.data.whpu

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * 校园统一支付平台（wssf.whpu.edu.cn）会话持久化接口（只存短期 ASP.NET_SessionId Cookie 与 UA，不存密码）。
 * 实现方须使用设备加密存储（EncryptedSharedPreferences）并排除云备份。
 */
interface WhpuTuitionSessionStore {
    // Not a data class: generated toString/copy must not expose credentials.
    class StoredSession(
        val cookie: String,
        val userAgent: String,
        val origin: String = WHPU_TUITION_ORIGIN,
    )

    fun load(): StoredSession?
    fun save(session: StoredSession)
    fun clear()
}

/** 仅允许 wssf.whpu.edu.cn 精确来源交接会话 Cookie。 */
object WhpuTuitionWebHandoff {
    fun allows(url: String?): Boolean = url?.toHttpUrlOrNull()?.let {
        it.scheme == "https" &&
            it.host.equals(WHPU_TUITION_HOST, ignoreCase = true) &&
            it.port == 443 &&
            it.username.isEmpty() &&
            it.password.isEmpty() &&
            it.encodedPath.startsWith("/wsyh/", ignoreCase = true)
    } == true

    /** 仅当已进入移动端主业务页（排除未登录前的 loginTemp 路由）时允许交接会话。 */
    fun isAuthenticatedPage(url: String?): Boolean {
        if (!allows(url) || url == null) return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.encodedPath.contains("/aAppPage/", ignoreCase = true)) return false
        val fragment = parsed.fragment.orEmpty()
        if (fragment.contains("loginTemp", ignoreCase = true)) return false
        return true
    }

    /** 仅提取安全规范的 Cookie 键值对字符串（去除控制字符与换行）。 */
    fun sanitizeCookie(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        if (trimmed.any { it == '\r' || it == '\n' || it.isISOControl() }) return null
        val pairs = trimmed.split(';')
            .map { it.trim() }
            .filter { it.contains('=') && it.substringBefore('=').isNotBlank() }
        if (pairs.isEmpty()) return null
        return pairs.joinToString("; ")
    }
}

/** Supports optional encrypted persistence via [WhpuTuitionSessionStore]; defaults to in-memory for tests. */
class WhpuTuitionSession(
    private val store: WhpuTuitionSessionStore? = null,
) {
    private val mutex = Mutex()
    private var cookie: String? = null
    private var userAgent: String? = null
    private var origin: String = WHPU_TUITION_ORIGIN
    private var revision = 0L

    init {
        restoreFromStore()
    }

    private fun restoreFromStore() {
        val saved = runCatching { store?.load() }.getOrNull() ?: return
        val cleanCookie = WhpuTuitionWebHandoff.sanitizeCookie(saved.cookie) ?: return
        val ua = saved.userAgent
        if (ua.isBlank() || '\r' in ua || '\n' in ua) return
        val parsedOrigin = saved.origin.toHttpUrlOrNull() ?: return
        if (parsedOrigin.scheme != "https" || !parsedOrigin.host.equals(WHPU_TUITION_HOST, ignoreCase = true)) return
        cookie = cleanCookie
        userAgent = ua
        origin = "${parsedOrigin.scheme}://${parsedOrigin.host}"
    }

    suspend fun accept(
        cookieHeader: String,
        userAgent: String,
        expectedRevision: Long? = null,
        isCurrent: () -> Boolean = { true },
    ) = mutex.withLock {
        val cleanCookie = requireNotNull(WhpuTuitionWebHandoff.sanitizeCookie(cookieHeader)) { "Invalid tuition cookie" }
        require(userAgent.isNotBlank() && '\r' !in userAgent && '\n' !in userAgent)
        if ((expectedRevision != null && revision != expectedRevision) || !isCurrent()) {
            throw WhpuTuitionException.SessionChanged()
        }
        cookie = cleanCookie
        this.userAgent = userAgent
        origin = WHPU_TUITION_ORIGIN
        revision += 1
        runCatching {
            store?.save(WhpuTuitionSessionStore.StoredSession(cleanCookie, userAgent, origin))
        }
    }

    suspend fun acceptIfDifferent(
        cookieHeader: String,
        userAgent: String,
        isCurrent: () -> Boolean = { true },
    ): Boolean = mutex.withLock {
        val cleanCookie = WhpuTuitionWebHandoff.sanitizeCookie(cookieHeader) ?: return@withLock false
        if (userAgent.isBlank() || '\r' in userAgent || '\n' in userAgent) return@withLock false
        if (!isCurrent()) throw WhpuTuitionException.SessionChanged()
        if (cookie == cleanCookie && this.userAgent == userAgent) return@withLock false
        cookie = cleanCookie
        this.userAgent = userAgent
        origin = WHPU_TUITION_ORIGIN
        revision += 1
        runCatching {
            store?.save(WhpuTuitionSessionStore.StoredSession(cleanCookie, userAgent, origin))
        }
        true
    }

    suspend fun clear() = mutex.withLock {
        cookie = null
        userAgent = null
        revision += 1
        runCatching { store?.clear() }
    }

    internal suspend fun currentRevision(): Long = mutex.withLock { revision }

    internal suspend fun clearIfCurrent(expectedRevision: Long) = mutex.withLock {
        if (revision == expectedRevision) {
            cookie = null
            userAgent = null
            revision += 1
            runCatching { store?.clear() }
        }
    }

    internal suspend fun capture(): Lease = mutex.withLock {
        Lease(
            revision = revision,
            cookie = cookie ?: throw WhpuTuitionException.SessionExpired(),
            userAgent = userAgent ?: throw WhpuTuitionException.SessionExpired(),
            origin = origin,
        )
    }

    internal suspend fun <T> withCurrent(expectedRevision: Long, block: suspend () -> T): T = mutex.withLock {
        if (revision != expectedRevision) throw WhpuTuitionException.SessionChanged()
        block()
    }

    internal suspend fun check(lease: Lease) = withCurrent(lease.revision) { }

    // Not a data class: generated toString/copy must not expose credentials.
    internal class Lease(val revision: Long, val cookie: String, val userAgent: String, val origin: String)
}

/**
 * 武汉轻工大学校园统一支付平台只读客户端。
 * 严禁调用下单、改金额、申请开票或任何写接口（缴费与开票申请均在官方网页由用户本人完成）。
 */
class WhpuTuitionProvider(
    private val session: WhpuTuitionSession,
    client: OkHttpClient = OkHttpClient(),
    private val baseOrigin: String = WHPU_TUITION_ORIGIN,
    private val maxOrderPages: Int = 20,
) {
    private val httpClient = client.newBuilder()
        .withWhpuPreferIpv4Dns(client)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val billDownloadClient = client.newBuilder()
        .withWhpuPreferIpv4Dns(client)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun fetchSnapshot(): WhpuTuitionSnapshot {
        val lease = session.capture()
        return try {
            fetchSnapshot(lease)
        } catch (e: WhpuTuitionException.SessionExpired) {
            session.clearIfCurrent(lease.revision)
            throw e
        }
    }

    private suspend fun fetchSnapshot(lease: WhpuTuitionSession.Lease): WhpuTuitionSnapshot {
        val (owner, baseSummary) = WhpuTuitionParser.parseOverview(postBaseInfo(lease, "ht01", ""))

        val tuitionUnpaidResult = WhpuTuitionParser.parseTuitionUnpaid(postBaseInfo(lease, "ht02", ""))
        val otherUnpaid = if (baseSummary.otherUnpaidCount > 0 || isPositiveMoney(baseSummary.otherUnpaid)) {
            runCatching { WhpuTuitionParser.parseOtherUnpaid(postBaseInfo(lease, "ht03", "")) }
                .getOrElse { if (it is WhpuTuitionException.SessionExpired) throw it else emptyList() }
        } else {
            emptyList()
        }

        val orders = fetchOrders(lease)
        val tuitionReceipts = runCatching {
            WhpuTuitionParser.parseTuitionReceipts(
                postBaseInfo(lease, "ht07", "\"startDate\":\"\",\"endDate\":\"\",\"dateType\":\"\""),
            )
        }.getOrElse { if (it is WhpuTuitionException.SessionExpired) throw it else emptyList() }

        val otherReceipts = runCatching {
            WhpuTuitionParser.parseOtherReceipts(
                postBaseInfo(lease, "ht09", "\"startDate\":\"\",\"endDate\":\"\",\"dateType\":\"\",\"sflx\":\"other\""),
            )
        }.getOrElse { if (it is WhpuTuitionException.SessionExpired) throw it else emptyList() }

        val (confirmOwner, _) = WhpuTuitionParser.parseOverview(postBaseInfo(lease, "ht01", ""))
        if (confirmOwner != owner) throw WhpuTuitionException.SessionChanged()
        session.check(lease)

        val mergedSummary = baseSummary.copy(
            paidTotal = tuitionUnpaidResult.paidTotal,
            paymentPaused = tuitionUnpaidResult.paymentPaused,
            pauseNotice = tuitionUnpaidResult.pauseNotice,
        )
        return WhpuTuitionSnapshot(
            sessionRevision = lease.revision,
            owner = owner,
            summary = mergedSummary,
            unpaidItems = tuitionUnpaidResult.items + otherUnpaid,
            orders = orders,
            receipts = tuitionReceipts + otherReceipts,
        )
    }

    private suspend fun fetchOrders(lease: WhpuTuitionSession.Lease): List<WhpuTuitionOrder> {
        val all = mutableListOf<WhpuTuitionOrder>()
        val seen = hashSetOf<String>()
        for (page in 0 until maxOrderPages) {
            val jsonStr = "\"page\":\"$page\",\"startDate\":\"\",\"endDate\":\"\",\"dateType\":\"\",\"isSuccess\":\"all\""
            val rows = WhpuTuitionParser.parseOrdersPage(postBaseInfo(lease, "ht05", jsonStr))
            if (rows.isEmpty()) break
            var added = 0
            for (row in rows) {
                val key = "${row.queryId}|${row.orderNo}"
                if (seen.add(key)) {
                    all += row
                    added += 1
                }
            }
            if (rows.size < 10 || added == 0) break
        }
        return all
    }

    suspend fun fetchOrderDetail(queryId: String): WhpuTuitionRecordDetail {
        val lease = session.capture()
        return try {
            val body = postBaseInfo(lease, "ht06", "\"ddh\":\"${escapeInnerJson(queryId)}\"")
            WhpuTuitionParser.parseOrderDetail(body)
        } catch (e: WhpuTuitionException.SessionExpired) {
            session.clearIfCurrent(lease.revision)
            throw e
        }
    }

    suspend fun fetchReceiptDetail(receipt: WhpuTuitionReceipt): WhpuTuitionRecordDetail {
        val lease = session.capture()
        return try {
            if (receipt.kind == WhpuTuitionCategory.TUITION) {
                val body = postBaseInfo(lease, "ht08", "\"sfpjnm\":\"${escapeInnerJson(receipt.receiptNo)}\"")
                WhpuTuitionParser.parseTuitionReceiptDetail(body, receipt.amount)
            } else {
                val jsonStr = "\"sid\":\"${escapeInnerJson(receipt.receiptNo)}\",\"Category\":\"${escapeInnerJson(receipt.categoryParam)}\""
                val body = postBaseInfo(lease, "ht09s", jsonStr)
                WhpuTuitionParser.parseOtherReceiptDetail(body)
            }
        } catch (e: WhpuTuitionException.SessionExpired) {
            session.clearIfCurrent(lease.revision)
            throw e
        }
    }

    suspend fun fetchBillItems(pid: String, queryType: String, feeType: String): List<WhpuTuitionBillItem> {
        val lease = session.capture()
        return try {
            val payload = buildJsonObject {
                put("pid", pid)
                put("gType", queryType)
                put("sflx", feeType)
            }.toString()
            val body = postJson(lease, "/wsyh/api/user/EbillData/GetBusPicture", payload)
            WhpuTuitionParser.parseBillItems(body)
        } catch (e: WhpuTuitionException.SessionExpired) {
            session.clearIfCurrent(lease.revision)
            throw e
        }
    }

    /** 下载电子票据资源字节（供应用内预览、系统打印及本地保存/分享）。仅在同源时附带会话 Cookie。 */
    suspend fun downloadBillAsset(bill: WhpuTuitionBillItem): WhpuTuitionBillDownload {
        bill.decodeInlineAsset()?.let { return it }
        val lease = session.capture()
        val candidates = bill.candidateUrls(originFor(lease))
        if (candidates.isEmpty()) throw WhpuTuitionException.Parse(detailTag = "bill_no_url")
        var lastError: Throwable? = null
        for (url in candidates) {
            try {
                val parsed = url.toHttpUrl()
                val reqBuilder = Request.Builder()
                    .url(parsed)
                    .get()
                    .header("User-Agent", lease.userAgent)
                    .header("Referer", "${originFor(lease)}/wsyh/aAppPage/index.aspx")
                if (parsed.host.equals(originFor(lease).toHttpUrl().host, ignoreCase = true)) {
                    reqBuilder.header("Cookie", lease.cookie)
                }
                val (mime, bytes) = billDownloadClient.newCall(reqBuilder.build()).awaitBinary(MAX_BILL_BYTES)
                if (bytes.isEmpty()) continue
                val cleanMime = mime.substringBefore(';').trim().lowercase()
                val looksLikeHtml = cleanMime.startsWith("text/html") ||
                    (bytes.size >= 15 && String(bytes, 0, 15, Charsets.UTF_8).trimStart().startsWith("<"))
                if (looksLikeHtml) {
                    val html = String(bytes, Charsets.UTF_8)
                    WhpuTuitionParser.extractAssetFromHtml(html, bill.name, url)?.let { return it }
                    lastError = WhpuTuitionException.Parse(detailTag = "bill_html")
                    continue
                }
                val resolvedMime = when {
                    cleanMime.startsWith("application/pdf") || cleanMime.startsWith("image/") -> cleanMime
                    else -> sniffMime(bytes, bill.isImageHint)
                }
                return WhpuTuitionBillDownload(
                    name = bill.name,
                    mimeType = resolvedMime,
                    bytes = bytes,
                    sourceUrl = url,
                )
            } catch (e: WhpuTuitionException.SessionExpired) {
                session.clearIfCurrent(lease.revision)
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw (lastError as? WhpuTuitionException) ?: WhpuTuitionException.Network(lastError)
    }

    private fun originFor(lease: WhpuTuitionSession.Lease): String =
        if (baseOrigin != WHPU_TUITION_ORIGIN) baseOrigin else lease.origin

    private suspend fun postBaseInfo(
        lease: WhpuTuitionSession.Lease,
        methodName: String,
        jsonStr: String,
    ): String {
        val payload = buildJsonObject {
            put("methodName", methodName)
            put("jsonStr", jsonStr)
        }.toString()
        return postJson(lease, "/wsyh/aAppPage/index.aspx/BaseInfo", payload)
    }

    private suspend fun postJson(
        lease: WhpuTuitionSession.Lease,
        encodedPath: String,
        jsonBody: String,
    ): String {
        session.check(lease)
        val origin = originFor(lease)
        val url = origin.toHttpUrl().newBuilder().encodedPath(encodedPath).build()
        val request = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .header("Cookie", lease.cookie)
            .header("User-Agent", lease.userAgent)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "$origin/wsyh/aAppPage/index.aspx")
            .header("X-Requested-With", "XMLHttpRequest")
            .build()
        val body = httpClient.newCall(request).awaitTuitionText()
        session.check(lease)
        return body
    }

    private fun escapeInnerJson(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
        private const val MAX_BILL_BYTES = 20 * 1024 * 1024
    }
}

private suspend fun Call.awaitTuitionText(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(WhpuTuitionException.Network(e))
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val text = response.use { res ->
                    when {
                        res.code == 401 || res.isRedirect -> throw WhpuTuitionException.SessionExpired()
                        res.code == 403 -> throw WhpuTuitionException.Forbidden()
                        !res.isSuccessful -> throw WhpuTuitionException.Http(res.code)
                    }
                    val body = res.body?.string() ?: throw WhpuTuitionException.Parse()
                    val trimmed = body.trimStart()
                    if (trimmed.startsWith("<")) {
                        if (trimmed.contains("waf拦截", ignoreCase = true)) {
                            throw WhpuTuitionException.Forbidden()
                        }
                        if (trimmed.contains("login", ignoreCase = true) ||
                            trimmed.contains("main.aspx", ignoreCase = true) ||
                            trimmed.contains("cas/login", ignoreCase = true)
                        ) {
                            throw WhpuTuitionException.SessionExpired()
                        }
                        throw WhpuTuitionException.Parse()
                    }
                    body
                }
                if (continuation.isActive) continuation.resume(text)
            } catch (e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(WhpuTuitionException.Network(e))
            } catch (e: WhpuTuitionException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    })
}

private suspend fun Call.awaitBinary(maxBytes: Int): Pair<String, ByteArray> = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(WhpuTuitionException.Network(e))
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val result = response.use { res ->
                    when {
                        res.code == 401 -> throw WhpuTuitionException.SessionExpired()
                        res.code == 403 -> throw WhpuTuitionException.Forbidden()
                        !res.isSuccessful -> throw WhpuTuitionException.Http(res.code)
                    }
                    val len = res.body?.contentLength() ?: -1L
                    if (len > maxBytes) throw WhpuTuitionException.Parse()
                    val bytes = res.body?.bytes() ?: throw WhpuTuitionException.Parse()
                    if (bytes.size > maxBytes) throw WhpuTuitionException.Parse()
                    val mime = res.header("Content-Type").orEmpty()
                    mime to bytes
                }
                if (continuation.isActive) continuation.resume(result)
            } catch (e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(WhpuTuitionException.Network(e))
            } catch (e: WhpuTuitionException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    })
}
