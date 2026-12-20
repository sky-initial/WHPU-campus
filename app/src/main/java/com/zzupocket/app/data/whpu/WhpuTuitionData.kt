package com.zzupocket.app.data.whpu

import java.math.BigDecimal
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed class WhpuTuitionException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class SessionExpired : WhpuTuitionException("缴费平台登录已失效，请前往官方缴费页重新登录。")
    class SessionChanged : WhpuTuitionException("登录状态已变化，请重新同步学费信息。")
    class Network(cause: Throwable? = null) : WhpuTuitionException("网络连接失败，请稍后重试。本地缓存保留。", cause)
    class Forbidden : WhpuTuitionException("学校缴费平台拒绝了当前请求，请先在官方页面重新登录后再试。")
    class Http(val statusCode: Int) : WhpuTuitionException("缴费平台返回异常状态（$statusCode），请稍后重试。")
    class Server(val code: String, serverMessage: String) : WhpuTuitionException(
        serverMessage.ifBlank { "缴费平台返回异常（$code），请稍后重试。" },
    )
    class Parse(cause: Throwable? = null, val detailTag: String? = null) : WhpuTuitionException(
        if (detailTag.isNullOrBlank()) "无法解析学费数据，本地缓存保留。" else "无法解析学费数据（$detailTag），本地缓存保留。",
        cause,
    )
}

@Serializable
enum class WhpuTuitionCategory {
    TUITION,
    OTHER,
}

@Serializable
data class WhpuTuitionOwner(
    /** SHA-256 截断摘要（不落明文学号），仅用于多账号缓存分区与去重提示。 */
    val id: String,
) {
    companion object {
        fun fromStudentId(rawStudentId: String): WhpuTuitionOwner {
            val normalized = rawStudentId.trim()
            require(normalized.isNotBlank()) { "Missing student identifier" }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(normalized.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(24)
            return WhpuTuitionOwner(digest)
        }
    }
}

@Serializable
data class WhpuTuitionSummary(
    val totalUnpaid: String,
    val tuitionUnpaid: String,
    val tuitionUnpaidCount: Int,
    val otherUnpaid: String,
    val otherUnpaidCount: Int,
    val paidTotal: String? = null,
    val paymentPaused: Boolean = false,
    val pauseNotice: String? = null,
) {
    val hasUnpaid: Boolean
        get() = isPositiveMoney(totalUnpaid) ||
            isPositiveMoney(tuitionUnpaid) ||
            isPositiveMoney(otherUnpaid) ||
            tuitionUnpaidCount > 0 ||
            otherUnpaidCount > 0

    val totalUnpaidCount: Int
        get() = (tuitionUnpaidCount + otherUnpaidCount).coerceAtLeast(0)

    /** 同一欠费状态生成稳定指纹；缴清时返回 null。 */
    fun unpaidFingerprint(ownerId: String): String? {
        if (!hasUnpaid) return null
        return "$ownerId|${normalizeMoneyString(totalUnpaid)}|$tuitionUnpaidCount|$otherUnpaidCount"
    }
}

@Serializable
data class WhpuTuitionUnpaidItem(
    val category: WhpuTuitionCategory,
    val periodCode: String,
    val itemCode: String,
    val itemName: String,
    val receivableAmount: String,
    val refundAmount: String? = null,
    val reductionAmount: String? = null,
    val deferredAmount: String? = null,
    val paidAmount: String? = null,
    val unpaidAmount: String,
    val payableAmount: String? = null,
) {
    val stableKey: String get() = "${category.name}:$periodCode:$itemCode:$itemName"
}

@Serializable
data class WhpuTuitionOrder(
    val queryId: String,
    val orderNo: String,
    val date: String,
    val time: String,
    val amount: String,
    val bank: String,
    val feeType: String,
    val channel: String,
    val status: String,
) {
    val isSuccess: Boolean
        get() = status.contains("成功") || (!status.contains("失败") && !status.contains("取消"))

    val dateTimeText: String
        get() = listOf(date, time).filter { it.isNotBlank() }.joinToString(" ")
}

@Serializable
data class WhpuTuitionReceipt(
    val kind: WhpuTuitionCategory,
    val receiptNo: String,
    val date: String,
    val week: String = "",
    val amount: String,
    val subtitle: String,
    val categoryParam: String = "",
) {
    val stableKey: String get() = "${kind.name}:$receiptNo:$date:$amount"
}

@Serializable
data class WhpuTuitionDetailLine(
    val name: String,
    val amount: String,
    val extras: List<Pair<String, String>> = emptyList(),
)

@Serializable
data class WhpuTuitionDetailGroup(
    val periodLabel: String,
    val items: List<WhpuTuitionDetailLine>,
)

@Serializable
data class WhpuTuitionRecordDetail(
    val title: String,
    val recordNo: String,
    val amount: String,
    val status: String,
    val timeText: String,
    val bank: String = "",
    val organization: String = "",
    val billAble: Boolean = false,
    val billCreated: Boolean = false,
    val needsApply: Boolean = false,
    val billPid: String = "",
    val billQueryType: String = "",
    val billFeeType: String = "",
    val billNo: String? = null,
    val billApplyUrl: String? = null,
    val groups: List<WhpuTuitionDetailGroup> = emptyList(),
) {
    val canQueryBill: Boolean
        get() = billAble && !needsApply && billPid.isNotBlank() && billQueryType.isNotBlank()
}

@Serializable
data class WhpuTuitionBillItem(
    val name: String,
    val billType: String,
    val imgUrl: String = "",
    val imgData: String = "",
    val downUrl: String = "",
) {
    val isImageHint: Boolean
        get() = billType.equals("BUS", ignoreCase = true) ||
            billType.equals("HBDZP", ignoreCase = true) ||
            imgUrl.substringBefore('?').lowercase().let {
                it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".webp")
            }

    /** 若 ImgUrl / ImgData 本身已是 data URI 或纯 Base64（PDF/PNG/JPG），直接解码返回。 */
    fun decodeInlineAsset(): WhpuTuitionBillDownload? {
        for (raw in listOf(imgUrl, imgData, downUrl)) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            if (trimmed.startsWith("data:", ignoreCase = true)) {
                val comma = trimmed.indexOf(',')
                if (comma > 5 && trimmed.substring(0, comma).contains(";base64", ignoreCase = true)) {
                    val mime = trimmed.substring(5, comma).substringBefore(';').trim().lowercase()
                    val b64 = trimmed.substring(comma + 1)
                    val decoded = decodeBase64Flexible(b64) ?: continue
                    if (decoded.isNotEmpty()) {
                        return WhpuTuitionBillDownload(
                            name = name,
                            mimeType = mime.ifBlank { sniffMime(decoded, isImageHint) },
                            bytes = decoded,
                            sourceUrl = "inline",
                        )
                    }
                }
            }
            if (trimmed.startsWith("JVBERi0") || trimmed.startsWith("iVBORw0KGgo") || trimmed.startsWith("/9j/")) {
                val decoded = decodeBase64Flexible(trimmed) ?: continue
                if (decoded.isNotEmpty()) {
                    return WhpuTuitionBillDownload(
                        name = name,
                        mimeType = sniffMime(decoded, isImageHint),
                        bytes = decoded,
                        sourceUrl = "inline",
                    )
                }
            }
        }
        return null
    }

    /** 解析可在应用内拉取的票据资源完整 HTTPS 地址（支持相对路径、PdfViewer 前缀与 HTTP→HTTPS 升级）。 */
    fun candidateUrls(origin: String = WHPU_TUITION_ORIGIN): List<String> {
        val base = "$origin/wsyh/aAppPage/".toHttpUrlOrNull() ?: return emptyList()
        val rawCandidates = buildList {
            fun addRaw(raw: String, asPdfId: Boolean = false) {
                val cleaned = raw.trim()
                if (cleaned.isBlank() || cleaned.startsWith("data:", ignoreCase = true)) return
                if (cleaned.startsWith("JVBERi0") || cleaned.startsWith("iVBORw0KGgo") || cleaned.startsWith("/9j/")) return
                when {
                    cleaned.startsWith("https://", ignoreCase = true) ||
                        cleaned.startsWith("http://", ignoreCase = true) ||
                        cleaned.startsWith("/") ||
                        cleaned.startsWith("../") ||
                        cleaned.startsWith("./") -> add(cleaned)
                    asPdfId && !cleaned.contains("PdfViewer", ignoreCase = true) && !cleaned.contains('/') ->
                        add("../PdfViewer.aspx?pdfid=$cleaned")
                    else -> add("../$cleaned")
                }
            }
            // 优先直链（ImgUrl / DownUrl），再回退 PdfViewer 包装页
            addRaw(imgUrl)
            addRaw(downUrl)
            addRaw(imgData, asPdfId = true)
        }
        return rawCandidates.mapNotNull { candidate ->
            val resolved = base.resolve(candidate) ?: return@mapNotNull null
            if (resolved.username.isNotEmpty() || resolved.password.isNotEmpty()) return@mapNotNull null
            when (resolved.scheme) {
                "https" -> resolved.toString()
                "http" -> resolved.newBuilder().scheme("https").port(443).build().toString()
                else -> null
            }
        }.distinct()
    }
}

class WhpuTuitionBillDownload(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
    val sourceUrl: String,
) {
    val isPdf: Boolean
        get() = mimeType.contains("pdf", ignoreCase = true) ||
            (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())
}

class WhpuTuitionSnapshot(
    val sessionRevision: Long,
    val owner: WhpuTuitionOwner,
    val summary: WhpuTuitionSummary,
    val unpaidItems: List<WhpuTuitionUnpaidItem>,
    val orders: List<WhpuTuitionOrder>,
    val receipts: List<WhpuTuitionReceipt>,
)

@Serializable
data class WhpuTuitionCache(
    val owner: WhpuTuitionOwner,
    val summary: WhpuTuitionSummary,
    val unpaidItems: List<WhpuTuitionUnpaidItem>,
    val orders: List<WhpuTuitionOrder>,
    val receipts: List<WhpuTuitionReceipt>,
    val fetchedAt: Long,
) {
    val unpaidFingerprint: String?
        get() = summary.unpaidFingerprint(owner.id)
}

internal fun isPositiveMoney(raw: String?): Boolean {
    val decimal = raw?.trim()?.replace(",", "")?.toBigDecimalOrNull() ?: return false
    return decimal > BigDecimal.ZERO
}

internal fun normalizeMoneyString(raw: String?): String {
    val trimmed = raw?.trim()?.replace(",", "").orEmpty()
    if (trimmed.isBlank()) return "0.00"
    val decimal = trimmed.toBigDecimalOrNull() ?: return trimmed
    return if (decimal.scale() < 2) decimal.setScale(2).toPlainString() else decimal.toPlainString()
}

internal fun formatTuitionMoney(raw: String?): String = "¥ ${normalizeMoneyString(raw)}"

object WhpuTuitionParser {
    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    internal fun <T> parse(block: () -> T): T = try {
        block()
    } catch (e: WhpuTuitionException) {
        throw e
    } catch (e: Exception) {
        throw WhpuTuitionException.Parse(e)
    }

    /** 解包 ASP.NET WebMethod 的 `{"d": "<json string>"}` 外壳，并检查 `code == "2000"` 会话失效。 */
    fun unwrapBaseInfo(rawBody: String): JsonObject = parse {
        val outer = lenientJson.parseToJsonElement(rawBody).jsonObject
        val innerElement = outer["d"] ?: error("Missing BaseInfo envelope 'd'")
        val inner = when (innerElement) {
            is JsonPrimitive -> {
                val content = innerElement.contentOrNull ?: error("Empty BaseInfo 'd'")
                lenientJson.parseToJsonElement(content).jsonObject
            }
            is JsonObject -> innerElement
            else -> error("Unexpected BaseInfo 'd' type")
        }
        val code = inner.str("code")
        if (code == "2000") throw WhpuTuitionException.SessionExpired()
        inner
    }

    /** `ht01`：获取账号归属与待缴总览。 */
    fun parseOverview(rawBody: String): Pair<WhpuTuitionOwner, WhpuTuitionSummary> = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code != "0000") {
            throw WhpuTuitionException.Server(code, obj.str("msg"))
        }
        val exData = obj["ExData"] as? JsonObject ?: error("Missing ExData")
        val studentId = exData.str("xh").ifBlank { error("Missing ExData.xh") }
        val owner = WhpuTuitionOwner.fromStudentId(studentId)
        val first = (obj["context"] as? JsonArray)?.firstOrNull() as? JsonObject
        val summary = WhpuTuitionSummary(
            totalUnpaid = normalizeMoneyString(first?.str("qfzje")),
            tuitionUnpaid = normalizeMoneyString(first?.str("SqlQfZje")),
            tuitionUnpaidCount = first?.intVal("SqlQfNums") ?: 0,
            otherUnpaid = normalizeMoneyString(first?.str("OracleQfZje")),
            otherUnpaidCount = first?.intVal("OracelQfNums") ?: first?.intVal("OracleQfNums") ?: 0,
        )
        owner to summary
    }

    data class UnpaidTuitionResult(
        val items: List<WhpuTuitionUnpaidItem>,
        val totalUnpaid: String?,
        val paidTotal: String?,
        val paymentPaused: Boolean,
        val pauseNotice: String?,
    )

    /** `ht02`：学费欠费明细。无欠费时服务端返回非 0000（如 0001/1000），按空列表处理。 */
    fun parseTuitionUnpaid(rawBody: String): UnpaidTuitionResult = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code != "0000") {
            return@parse UnpaidTuitionResult(
                items = emptyList(),
                totalUnpaid = null,
                paidTotal = null,
                paymentPaused = false,
                pauseNotice = null,
            )
        }
        val paused = obj.str("istzjf").contains('0')
        val pauseNotice = obj.str("tzjfts").takeIf { it.isNotBlank() }
        val items = buildList {
            val groups = obj["context"] as? JsonArray ?: JsonArray(emptyList())
            for (groupEl in groups) {
                val group = groupEl as? JsonObject ?: continue
                val period = group.str("sfqjdm")
                val details = (group["detil"] ?: group["detail"]) as? JsonArray ?: continue
                for (itemEl in details) {
                    val item = itemEl as? JsonObject ?: continue
                    val name = item.str("sfxmmc")
                    if (name.isBlank()) continue
                    val hjAble = item.boolVal("HjAble")
                    add(
                        WhpuTuitionUnpaidItem(
                            category = WhpuTuitionCategory.TUITION,
                            periodCode = period,
                            itemCode = item.str("sfxmdm"),
                            itemName = name,
                            receivableAmount = normalizeMoneyString(item.str("ysje")),
                            refundAmount = item.str("tfje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
                            reductionAmount = item.str("jmje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
                            deferredAmount = if (hjAble) item.str("hjje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString) else null,
                            paidAmount = item.str("sjje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
                            unpaidAmount = normalizeMoneyString(item.str("qfje")),
                            payableAmount = item.str("yjje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
                        ),
                    )
                }
            }
        }
        UnpaidTuitionResult(
            items = items,
            totalUnpaid = obj.str("zje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
            paidTotal = obj.str("sjzje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
            paymentPaused = paused,
            pauseNotice = pauseNotice,
        )
    }

    /** `ht03`：其他费用待缴明细。 */
    fun parseOtherUnpaid(rawBody: String): List<WhpuTuitionUnpaidItem> = parse {
        val obj = unwrapBaseInfo(rawBody)
        if (obj.str("code") != "0000") return@parse emptyList()
        buildList {
            val groups = obj["context"] as? JsonArray ?: JsonArray(emptyList())
            for (groupEl in groups) {
                val group = groupEl as? JsonObject ?: continue
                val batch = group.str("sfpch")
                val details = (group["detil"] ?: group["detail"]) as? JsonArray ?: continue
                for (itemEl in details) {
                    val item = itemEl as? JsonObject ?: continue
                    val name = item.str("sfxmmc")
                    if (name.isBlank()) continue
                    add(
                        WhpuTuitionUnpaidItem(
                            category = WhpuTuitionCategory.OTHER,
                            periodCode = batch,
                            itemCode = item.str("sfxmdm"),
                            itemName = name,
                            receivableAmount = normalizeMoneyString(item.str("sfbz").ifBlank { item.str("ysje") }),
                            paidAmount = item.str("sjje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
                            unpaidAmount = normalizeMoneyString(item.str("qfje")),
                            payableAmount = item.str("yjje").takeIf { it.isNotBlank() }?.let(::normalizeMoneyString),
                        ),
                    )
                }
            }
        }
    }

    /** `ht05`：大平台缴费历史订单单页。`code == "0001"` 表示无更多数据。 */
    fun parseOrdersPage(rawBody: String): List<WhpuTuitionOrder> = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code == "0001") return@parse emptyList()
        if (code != "0000") throw WhpuTuitionException.Server(code, obj.str("msg"))
        val rows = obj["context"] as? JsonArray ?: return@parse emptyList()
        rows.mapNotNull { el ->
            val row = el as? JsonObject ?: return@mapNotNull null
            val queryId = row.str("CxId").ifBlank { row.str("ddh") }
            val orderNo = row.str("ddh").ifBlank { queryId }
            if (orderNo.isBlank()) return@mapNotNull null
            WhpuTuitionOrder(
                queryId = queryId,
                orderNo = orderNo,
                date = row.str("ddrq"),
                time = row.str("ddsj"),
                amount = normalizeMoneyString(row.str("ddje")),
                bank = row.str("jyyh"),
                feeType = row.str("sflx"),
                channel = row.str("jfqd"),
                status = row.str("jyzt"),
            )
        }
    }

    /** `ht06`：大平台单笔订单明细与电子票据状态。 */
    fun parseOrderDetail(rawBody: String): WhpuTuitionRecordDetail = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code != "0000") throw WhpuTuitionException.Server(code, obj.str("msg"))
        val scontext = obj["scontext"] as? JsonObject ?: error("Missing scontext")
        val order = scontext["Order"] as? JsonObject ?: error("Missing Order")
        val details = scontext["Details"] as? JsonArray ?: JsonArray(emptyList())
        val groups = details.mapNotNull { groupEl ->
            val group = groupEl as? JsonObject ?: return@mapNotNull null
            val period = group.str("sfqjdm")
            val ctx = group["context"] as? JsonArray ?: JsonArray(emptyList())
            val lines = ctx.mapNotNull { itemEl ->
                val item = itemEl as? JsonObject ?: return@mapNotNull null
                val name = item.str("sfxmmc").ifBlank { return@mapNotNull null }
                val extras = (item["CDetail"] as? JsonArray).orEmpty().mapNotNull { extraEl ->
                    val extra = extraEl as? JsonObject ?: return@mapNotNull null
                    val k = extra.str("TNM")
                    val v = extra.str("BMXX")
                    if (k.isBlank() && v.isBlank()) null else k to v
                }
                WhpuTuitionDetailLine(
                    name = name,
                    amount = normalizeMoneyString(item.str("ddje")),
                    extras = extras,
                )
            }
            if (lines.isEmpty()) null else WhpuTuitionDetailGroup(period, lines)
        }
        val billAble = scontext.boolVal("BillAble") && order.str("jyzt") == "支付成功"
        val billCreated = scontext.boolVal("BillCreated")
        val isSq = scontext.boolVal("IsSq")
        val pid = scontext.str("Pid")
        val sflx = order.str("sflx")
        val applyUrl = if (billAble && isSq && pid.isNotBlank()) {
            "$WHPU_TUITION_ORIGIN/wsyh/aAppPage/BillApply.aspx?id=$pid&type=pt&sflx=$sflx"
        } else null
        WhpuTuitionRecordDetail(
            title = "缴费订单明细",
            recordNo = order.str("ddh"),
            amount = normalizeMoneyString(order.str("ddje")),
            status = order.str("jyzt"),
            timeText = order.str("ddsj"),
            bank = order.str("jyyh"),
            organization = scontext.str("Dwmc"),
            billAble = billAble,
            billCreated = billCreated,
            needsApply = isSq,
            billPid = pid,
            billQueryType = "pt",
            billFeeType = sflx,
            billNo = scontext.str("EbillNo").takeIf { it.isNotBlank() },
            billApplyUrl = applyUrl,
            groups = groups,
        )
    }

    /** `ht07`：学费收费单列表。 */
    fun parseTuitionReceipts(rawBody: String): List<WhpuTuitionReceipt> = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code == "0001") return@parse emptyList()
        if (code != "0000") throw WhpuTuitionException.Server(code, obj.str("msg"))
        val rows = obj["context"] as? JsonArray ?: return@parse emptyList()
        rows.mapNotNull { el ->
            val row = el as? JsonObject ?: return@mapNotNull null
            val receiptNo = row.str("sfdh")
            if (receiptNo.isBlank()) return@mapNotNull null
            WhpuTuitionReceipt(
                kind = WhpuTuitionCategory.TUITION,
                receiptNo = receiptNo,
                date = row.str("sfrq"),
                week = row.str("week"),
                amount = normalizeMoneyString(row.str("zje")),
                subtitle = "学费收费单",
            )
        }
    }

    /** `ht09`：其他收费单列表。 */
    fun parseOtherReceipts(rawBody: String): List<WhpuTuitionReceipt> = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code == "0001") return@parse emptyList()
        if (code != "0000") throw WhpuTuitionException.Server(code, obj.str("msg"))
        val rows = obj["context"] as? JsonArray ?: return@parse emptyList()
        rows.mapNotNull { el ->
            val row = el as? JsonObject ?: return@mapNotNull null
            val sid = row.str("sid")
            if (sid.isBlank()) return@mapNotNull null
            WhpuTuitionReceipt(
                kind = WhpuTuitionCategory.OTHER,
                receiptNo = sid,
                date = row.str("sfrq"),
                week = row.str("week"),
                amount = normalizeMoneyString(row.str("sjje")),
                subtitle = row.str("jyyh").ifBlank { "其他缴费收费单" },
                categoryParam = row.str("Category"),
            )
        }
    }

    /** `ht08`：学费收费单明细与电子票据状态。 */
    fun parseTuitionReceiptDetail(rawBody: String, totalAmountFallback: String): WhpuTuitionRecordDetail = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code != "0000") throw WhpuTuitionException.Server(code, obj.str("msg"))
        val scontext = obj["scontext"] as? JsonObject ?: error("Missing scontext")
        val content = scontext["Content"] as? JsonArray ?: JsonArray(emptyList())
        val groups = content.mapNotNull { groupEl ->
            val group = groupEl as? JsonObject ?: return@mapNotNull null
            val period = group.str("sfqjdm")
            val list = group["sfdList"] as? JsonArray ?: JsonArray(emptyList())
            val lines = list.mapNotNull { itemEl ->
                val item = itemEl as? JsonObject ?: return@mapNotNull null
                val name = item.str("sfxmmc").ifBlank { return@mapNotNull null }
                WhpuTuitionDetailLine(
                    name = name,
                    amount = normalizeMoneyString(item.str("jyje")),
                )
            }
            if (lines.isEmpty()) null else WhpuTuitionDetailGroup(period, lines)
        }
        val billAble = scontext.boolVal("BillAble")
        val billCreated = scontext.boolVal("BillCreated")
        val isSq = scontext.boolVal("IsSq")
        val pid = scontext.str("Pid")
        val applyUrl = if (billAble && isSq && pid.isNotBlank()) {
            "$WHPU_TUITION_ORIGIN/wsyh/aAppPage/BillApply.aspx?id=$pid&type=sf&sflx=xf"
        } else null
        WhpuTuitionRecordDetail(
            title = "学费收费单明细",
            recordNo = scontext.str("Sfdh"),
            amount = normalizeMoneyString(totalAmountFallback),
            status = "交易完成",
            timeText = scontext.str("Sfrq"),
            billAble = billAble,
            billCreated = billCreated,
            needsApply = isSq,
            billPid = pid,
            billQueryType = "sf",
            billFeeType = "xf",
            billNo = scontext.str("EbillNo").takeIf { it.isNotBlank() },
            billApplyUrl = applyUrl,
            groups = groups,
        )
    }

    /** `ht09s`：其他收费单明细与电子票据状态。 */
    fun parseOtherReceiptDetail(rawBody: String): WhpuTuitionRecordDetail = parse {
        val obj = unwrapBaseInfo(rawBody)
        val code = obj.str("code")
        if (code != "0000") throw WhpuTuitionException.Server(code, obj.str("msg"))
        val scontext = obj["scontext"] as? JsonObject ?: error("Missing scontext")
        val extras = (scontext["CDetail"] as? JsonArray).orEmpty().mapNotNull { extraEl ->
            val extra = extraEl as? JsonObject ?: return@mapNotNull null
            val k = extra.str("TNM")
            val v = extra.str("BMXX")
            if (k.isBlank() && v.isBlank()) null else k to v
        }
        val itemName = scontext.str("sfxmmc")
        val amount = normalizeMoneyString(scontext.str("sjje"))
        val groups = if (itemName.isNotBlank()) {
            listOf(
                WhpuTuitionDetailGroup(
                    periodLabel = scontext.str("sfpch").ifBlank { "缴费明细" },
                    items = listOf(WhpuTuitionDetailLine(itemName, amount, extras)),
                ),
            )
        } else emptyList()
        val billAble = scontext.boolVal("BillAble")
        val billCreated = scontext.boolVal("BillCreated")
        val isSq = scontext.boolVal("IsSq")
        val pid = scontext.str("Pid")
        val sflx = scontext.str("sflx")
        val applyUrl = if (billAble && isSq && pid.isNotBlank()) {
            "$WHPU_TUITION_ORIGIN/wsyh/aAppPage/BillApply.aspx?id=$pid&type=zfpt&sflx=$sflx"
        } else null
        WhpuTuitionRecordDetail(
            title = "其他收费单明细",
            recordNo = scontext.str("yhddh").ifBlank { scontext.str("sid") },
            amount = amount,
            status = scontext.str("Clzt").ifBlank { scontext.str("Czzt").ifBlank { "交易完成" } },
            timeText = scontext.str("jysj"),
            bank = scontext.str("jyyh"),
            organization = scontext.str("dwmc"),
            billAble = billAble,
            billCreated = billCreated,
            needsApply = isSq,
            billPid = pid,
            billQueryType = "zfpt",
            billFeeType = sflx,
            billNo = scontext.str("EbillNo").takeIf { it.isNotBlank() },
            billApplyUrl = applyUrl,
            groups = groups,
        )
    }

    /** `POST /wsyh/api/user/EbillData/GetBusPicture`：解析电子发票列表。 */
    fun parseBillItems(rawBody: String): List<WhpuTuitionBillItem> = try {
        val outer = lenientJson.parseToJsonElement(rawBody).jsonObject
        val obj = when (val d = outer["d"]) {
            is JsonObject -> d
            is JsonPrimitive -> d.contentOrNull?.let { lenientJson.parseToJsonElement(it).jsonObject } ?: outer
            else -> outer
        }
        val retCode = obj.strAny("RetCode", "retCode", "code")
        if (retCode == "N" || retCode == "2000") throw WhpuTuitionException.SessionExpired()
        if (retCode != "T" && retCode != "0000") {
            throw WhpuTuitionException.Server(retCode, obj.strAny("RetMsg", "retMsg", "msg"))
        }
        val contentEl = obj["Content"] ?: obj["content"] ?: return emptyList()
        val contentArray: JsonArray = when (contentEl) {
            is JsonArray -> contentEl
            is JsonObject -> JsonArray(listOf(contentEl))
            is JsonPrimitive -> {
                val raw = contentEl.contentOrNull?.trim().orEmpty()
                if (raw.isBlank()) JsonArray(emptyList())
                else when (val parsed = lenientJson.parseToJsonElement(raw)) {
                    is JsonArray -> parsed
                    is JsonObject -> JsonArray(listOf(parsed))
                    else -> JsonArray(emptyList())
                }
            }
            else -> JsonArray(emptyList())
        }
        contentArray.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val bill = WhpuTuitionBillItem(
                name = item.strAny("Name", "name", "BillName", "billName").ifBlank { "电子票据" },
                billType = item.strAny("BillType", "billType"),
                imgUrl = item.strAny("ImgUrl", "imgUrl", "Url", "url", "PictureUrl"),
                imgData = item.strAny("ImgData", "imgData", "PdfData", "pdfData"),
                downUrl = item.strAny("DownUrl", "downUrl", "PdfUrl", "pdfUrl"),
            )
            if (bill.imgUrl.isBlank() && bill.imgData.isBlank() && bill.downUrl.isBlank()) null else bill
        }
    } catch (e: WhpuTuitionException) {
        throw e
    } catch (e: Exception) {
        throw WhpuTuitionException.Parse(e, detailTag = "bill_json")
    }

    /** 从 PdfViewer.aspx 等 HTML 页面中提取 `setData('<base64 pdf>')` 或内联 data URI 图片。 */
    fun extractAssetFromHtml(html: String, billName: String, sourceUrl: String): WhpuTuitionBillDownload? {
        val setDataMatch = PDF_SET_DATA_REGEX.find(html)
        if (setDataMatch != null) {
            val decoded = decodeBase64Flexible(setDataMatch.groupValues[1])
            if (decoded != null && decoded.isNotEmpty()) {
                return WhpuTuitionBillDownload(
                    name = billName,
                    mimeType = sniffMime(decoded, preferImage = false),
                    bytes = decoded,
                    sourceUrl = sourceUrl,
                )
            }
        }
        val dataImgMatch = HTML_DATA_URI_REGEX.find(html)
        if (dataImgMatch != null) {
            val mime = dataImgMatch.groupValues[1].lowercase()
            val decoded = decodeBase64Flexible(dataImgMatch.groupValues[2])
            if (decoded != null && decoded.isNotEmpty()) {
                return WhpuTuitionBillDownload(
                    name = billName,
                    mimeType = mime,
                    bytes = decoded,
                    sourceUrl = sourceUrl,
                )
            }
        }
        return null
    }

    private val PDF_SET_DATA_REGEX = Regex("""setData\s*\(\s*['"]([A-Za-z0-9+/=\s_-]+)['"]\s*\)""")
    private val HTML_DATA_URI_REGEX = Regex("""data:(image/[a-zA-Z0-9.+-]+|application/pdf);base64,([A-Za-z0-9+/=\s]+)""")
}

internal fun decodeBase64Flexible(raw: String): ByteArray? {
    val cleaned = raw.filterNot { it.isWhitespace() }
    if (cleaned.isBlank()) return null
    return runCatching { java.util.Base64.getDecoder().decode(cleaned) }
        .recoverCatching { java.util.Base64.getUrlDecoder().decode(cleaned) }
        .getOrNull()
}

internal fun sniffMime(bytes: ByteArray, preferImage: Boolean): String = when {
    bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
        bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte() -> "application/pdf"
    bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
        bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte() -> "image/png"
    bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
        bytes[2] == 0xFF.toByte() -> "image/jpeg"
    preferImage -> "image/png"
    else -> "application/pdf"
}

private fun JsonObject.strAny(vararg keys: String): String {
    for (k in keys) {
        val v = str(k)
        if (v.isNotBlank()) return v
    }
    return ""
}

private fun JsonObject.str(key: String): String {
    val el = this[key] ?: return ""
    if (el is JsonNull) return ""
    return (el as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
}

private fun JsonObject.intVal(key: String): Int? = str(key).toIntOrNull()

private fun JsonObject.boolVal(key: String): Boolean {
    val el = this[key] as? JsonPrimitive ?: return false
    el.booleanOrNull?.let { return it }
    return el.contentOrNull.equals("true", ignoreCase = true) || el.contentOrNull == "1"
}

const val WHPU_TUITION_HOST = "wssf.whpu.edu.cn"
const val WHPU_TUITION_ORIGIN = "https://$WHPU_TUITION_HOST"
const val WHPU_TUITION_ENTRY =
    "https://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx?type=1&ReferUrl=https://cas.whpu.edu.cn/authserver/#/homeMain/MainPageQfShow"
