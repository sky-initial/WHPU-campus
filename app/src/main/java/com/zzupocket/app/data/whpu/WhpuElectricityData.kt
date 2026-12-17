package com.zzupocket.app.data.whpu

import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Public fee items with verified result and room-context mappings. */
const val WHPU_GENERAL_ELECTRICITY = "182"
const val WHPU_JINYINHU_LIGHTING = "201"
const val WHPU_CHANGQING_JINHU_ELECTRICITY = "1"

data class WhpuElectricityFeeItem(
    val feeItemId: String,
    val name: String,
    val dynamic: Boolean = false,
)

val DEFAULT_ELECTRICITY_GROUPS = listOf(
    WhpuElectricityFeeItem(WHPU_GENERAL_ELECTRICITY, "其他楼栋", dynamic = false),
    WhpuElectricityFeeItem(WHPU_JINYINHU_LIGHTING, "金银湖 6、7、8 栋照明", dynamic = false),
    WhpuElectricityFeeItem(WHPU_CHANGQING_JINHU_ELECTRICITY, "常青 1 号楼、金湖 10、11 栋", dynamic = false),
)

@Serializable enum class WhpuElectricityReadingKind { YUAN, SCHOOL_REMAINING }
@Serializable data class WhpuElectricityValue(val number: String, val kind: WhpuElectricityReadingKind)

@Serializable data class WhpuElectricityLevel(val code: String, val name: String, val level: Int)
@Serializable data class WhpuElectricityOption(val name: String, val value: String)
@Serializable data class WhpuElectricityStep(val field: WhpuElectricityLevel, val option: WhpuElectricityOption)
@Serializable data class WhpuElectricityRoom(
    val owner: WhpuCardOwner,
    val feeItemId: String,
    val steps: List<WhpuElectricityStep>,
    val discoveredName: String? = null,
) {
    val label: String get() = steps.joinToString(" · ") { it.option.name }
}

data class WhpuElectricityDirectory(
    val levels: List<WhpuElectricityLevel>,
    val options: List<WhpuElectricityOption>,
)
data class WhpuElectricityDirectorySnapshot(
    val sessionRevision: Long,
    val owner: WhpuCardOwner,
    val feeItemId: String,
    val steps: List<WhpuElectricityStep>,
    val directory: WhpuElectricityDirectory,
)
data class WhpuElectricitySnapshot(val sessionRevision: Long, val room: WhpuElectricityRoom, val value: WhpuElectricityValue)

sealed class WhpuElectricityException(message: String) : Exception(message) {
    class SessionExpired : WhpuElectricityException("校园服务登录已失效，请重新登录")
    class SessionChanged : WhpuElectricityException("登录账号已变化，请重新选择房间")
    class Network : WhpuElectricityException("电费网络请求失败，已有缓存保留")
    class Http(val code: Int) : WhpuElectricityException("电费服务暂不可用（HTTP $code）")
    class Business(val code: Int) : WhpuElectricityException("电费查询未成功（$code）")
    class Unavailable : WhpuElectricityException("学校暂未返回该房间查询结果，已有缓存保留")
    class Parse : WhpuElectricityException("电费数据无法完整解析，已有缓存保留")
}

object WhpuElectricityParser {
    private val contextFields = linkedMapOf(
        "campus" to ("area" to "areaName"),
        "building" to ("building" to "buildingName"),
        "floor" to ("floor" to "floorName"),
        "room" to ("room" to "roomName"),
    )
    private val remainingContextFields = linkedMapOf(
        "campus" to ("campusid" to "campus"),
        "building" to ("buildingid" to "building"),
        "room" to ("roomid" to "room"),
    )
    private val numberPattern = Regex("[+-]?\\d+(?:\\.\\d+)?")
    private val dynamicLabeledYuanPattern = Regex("(?:当前房间余额为|当前房间当前剩余金额|当前剩余电量|剩余电量|剩余金额|可用余额|当前余额|余额)[^0-9+-元度]{0,8}([+-]?\\d+(?:\\.\\d+)?)\\s*元")
    private val dynamicYuanFindPattern = Regex("([+-]?\\d+(?:\\.\\d+)?)\\s*元")
    private data class BalanceProfile(val fields: Map<String, Pair<String, String>>, val pattern: Regex)
    private val profiles = mapOf(
        WHPU_GENERAL_ELECTRICITY to BalanceProfile(contextFields,
            Regex("(?:当前房间余额为|剩余电量[:：]\\s*)([+-]?\\d+(?:\\.\\d+)?)元")),
        WHPU_JINYINHU_LIGHTING to BalanceProfile(contextFields.filterKeys { it != "campus" },
            Regex("当前房间当前剩余金额([+-]?\\d+(?:\\.\\d+)?)元")),
    )

    fun feeItems(body: String): List<WhpuElectricityFeeItem> = parse {
        val root = Json.parseToJsonElement(body).jsonObject
        val codePrimitive = root["code"] as? JsonPrimitive
        if (codePrimitive != null && codePrimitive.contentOrNull?.isNotBlank() == true) {
            val code = codePrimitive.content.trim().toInt()
            if (code == 401) throw WhpuElectricityException.SessionExpired()
            if (code != 200) throw WhpuElectricityException.Business(code)
        }
        val list = (root["list"] as? JsonArray)
            ?: (root["data"] as? JsonArray)
            ?: ((root["map"] as? JsonObject)?.get("list") as? JsonArray)
            ?: ((root["data"] as? JsonObject)?.get("list") as? JsonArray)
            ?: error("Missing feeitem list")
        val all = list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = (obj["feeitemid"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?: (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?: return@mapNotNull null
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?: (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?: return@mapNotNull null
            if (id.toLongOrNull()?.let { it > 0 } == true && name.isNotEmpty() && !isDisabledFeeItemName(name)) {
                WhpuElectricityFeeItem(id, name, dynamic = true)
            } else null
        }.distinctBy { it.feeItemId }
        val electric = all.filter { it.name.contains("电") }
        sortFeeItems(electric.ifEmpty { all })
    }

    internal fun isDisabledFeeItemName(name: String): Boolean =
        name.contains("已停用") || name.contains("停用")

    internal fun sortFeeItems(items: List<WhpuElectricityFeeItem>): List<WhpuElectricityFeeItem> =
        items.filterNot { isDisabledFeeItemName(it.name) }
            .sortedBy { item ->
                if (item.name.contains("其它楼栋") || item.name.contains("其他楼栋")) 0 else 1
            }

    fun directory(body: String): WhpuElectricityDirectory = parse {
        val map = response(body)
        val levels = map.getValue("total").jsonArray.map {
            val row = it.jsonObject
            WhpuElectricityLevel(row.text("code"), row.text("name"), row.text("level").toInt())
        }.sortedBy { it.level }
        require(levels.isNotEmpty() && levels.map { it.level } == (1..levels.size).toList())
        require(levels.map { it.code }.toSet().size == levels.size)
        // These names become form keys. They must not replace the protocol parameters.
        require(levels.all { it.code !in setOf("feeitemid", "type", "level") })
        val options = map.getValue("data").jsonArray.map {
            WhpuElectricityOption(it.jsonObject.text("name"), it.jsonObject.text("value"))
        }
        require(options.map { it.value }.toSet().size == options.size)
        WhpuElectricityDirectory(levels, options)
    }

    fun balance(body: String, room: WhpuElectricityRoom): WhpuElectricityValue = parse {
        if (room.discoveredName != null) return@parse dynamicBalance(body, room)
        val context = requestContext(room)
        val map = response(body)
        if (map["showData"] == null || map["showData"] == JsonNull) {
            if ((map["tipinfo"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true) {
                throw WhpuElectricityException.Unavailable()
            }
            error("Missing room result")
        }
        val data = map.getValue("data").jsonObject
        context.forEach { (key, value) -> require(data.text(key) == value) }
        if (room.feeItemId == WHPU_CHANGQING_JINHU_ELECTRICITY) {
            val reading = map.getValue("showData").jsonObject.getValue("当前剩余电量").jsonPrimitive
            require(reading.isString && numberPattern.matches(reading.content))
            // The school label omits the unit; the user confirmed yuan for fee item 1 on 2026-11-16.
            return@parse WhpuElectricityValue(reading.content, WhpuElectricityReadingKind.YUAN)
        }
        val text = map.getValue("showData").jsonObject.text("信息")
        val amount = requireNotNull(profiles.getValue(room.feeItemId).pattern.matchEntire(text)).groupValues[1]
        val yuan = BigDecimal(amount)
        if (room.feeItemId == WHPU_GENERAL_ELECTRICITY) yuan.movePointRight(2).longValueExact()
        val normalized = yuan.stripTrailingZeros()
        WhpuElectricityValue(normalized.setScale(maxOf(2, normalized.scale())).toPlainString(),
            WhpuElectricityReadingKind.YUAN)
    }

    private val dynamicRoomContextKeys = setOf(
        "room", "roomid", "roomname",
        "building", "buildingid", "buildingname",
        "floor", "floorname",
        "area", "areaname",
        "campus", "campusid",
    )

    internal fun dynamicBalance(body: String, room: WhpuElectricityRoom): WhpuElectricityValue = parse {
        require(room.discoveredName != null && room.feeItemId.toLongOrNull()?.let { it > 0 } == true)
        require(room.steps.isNotEmpty() && room.steps.map { it.field.level } == (1..room.steps.size).toList())
        val map = response(body)
        if (map["showData"] == null || map["showData"] == JsonNull) {
            if ((map["tipinfo"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true) {
                throw WhpuElectricityException.Unavailable()
            }
            error("Missing room result")
        }
        val showData = map.getValue("showData").jsonObject
        val textEntries = showData.entries.mapNotNull { (k, v) ->
            (v as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { k to it }
        }
        val data = map["data"] as? JsonObject
        val roomEchoValues = data?.entries
            ?.filter { (k, _) -> k.lowercase() in dynamicRoomContextKeys }
            ?.mapNotNull { (_, v) -> (v as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }
            .orEmpty()
        if (roomEchoValues.isNotEmpty()) {
            val contextValues = roomEchoValues + textEntries.map { it.second }
            val lastStep = room.steps.last().option
            val lastId = lastStep.value.substringBefore('&').trim()
            val lastName = lastStep.name.trim()
            val matched = contextValues.any { v ->
                v == lastId || v == lastName || v == lastStep.value ||
                    (lastId.length >= 2 && v.length >= 2 && (v.contains(lastId) || lastId.contains(v))) ||
                    (lastName.length >= 2 && v.length >= 2 && (v.contains(lastName) || lastName.contains(v)))
            }
            require(matched) { "Room context mismatch" }
        }
        // 1. Prefer explicitly labeled yuan amount (handles extra prompt text around the balance).
        for ((_, text) in textEntries) {
            if (text.contains("度") || text.contains("kWh", ignoreCase = true) || text.contains("千瓦时")) continue
            val labeled = dynamicLabeledYuanPattern.find(text)
            if (labeled != null) {
                val yuan = BigDecimal(labeled.groupValues[1])
                val normalized = yuan.stripTrailingZeros()
                return@parse WhpuElectricityValue(
                    normalized.setScale(maxOf(2, normalized.scale())).toPlainString(),
                    WhpuElectricityReadingKind.YUAN,
                )
            }
        }
        // 2. Fallback to a single explicit yuan amount in a showData field.
        for ((_, text) in textEntries) {
            if (text.contains("度") || text.contains("kWh", ignoreCase = true) || text.contains("千瓦时")) continue
            val matches = dynamicYuanFindPattern.findAll(text).toList()
            if (matches.size == 1) {
                val yuan = BigDecimal(matches.single().groupValues[1])
                val normalized = yuan.stripTrailingZeros()
                return@parse WhpuElectricityValue(
                    normalized.setScale(maxOf(2, normalized.scale())).toPlainString(),
                    WhpuElectricityReadingKind.YUAN,
                )
            }
        }
        val plainRemaining = textEntries.firstOrNull { (k, v) ->
            (k.contains("剩余电量") || k.contains("余额") || k.contains("剩余金额")) && numberPattern.matches(v)
        }
        if (plainRemaining != null) {
            return@parse WhpuElectricityValue(plainRemaining.second, WhpuElectricityReadingKind.SCHOOL_REMAINING)
        }
        error("Unsupported balance format")
    }

    internal fun requestContext(room: WhpuElectricityRoom): Map<String, String> = parse {
        if (room.discoveredName != null) {
            require(room.feeItemId.toLongOrNull()?.let { it > 0 } == true)
            require(room.steps.isNotEmpty() && room.steps.map { it.field.level } == (1..room.steps.size).toList())
            require(room.steps.map { it.field.code }.toSet().size == room.steps.size)
            require(room.steps.all { it.field.code !in setOf("feeitemid", "type", "level") && it.option.value.isNotBlank() })
            return@parse emptyMap()
        }
        val remaining = room.feeItemId == WHPU_CHANGQING_JINHU_ELECTRICITY
        val fields = if (remaining) remainingContextFields else profiles.getValue(room.feeItemId).fields
        require(room.steps.map { it.field.code } == fields.keys.toList())
        require(room.steps.map { it.field.level } == (1..fields.size).toList())
        buildMap {
            room.steps.forEach { step ->
                val (idKey, nameKey) = fields.getValue(step.field.code)
                if (remaining) {
                    require(step.option.value.matches(Regex("[0-9]+")) && step.option.name.isNotBlank())
                    put(idKey, step.option.value); put(nameKey, step.option.name)
                } else {
                    val parts = step.option.value.split('&', limit = 2)
                    require(parts.size == 2 && parts[0].isNotBlank() && parts[1] == step.option.name)
                    put(idKey, parts[0]); put(nameKey, parts[1])
                }
            }
        }
    }

    private fun response(body: String): JsonObject {
        val root = Json.parseToJsonElement(body).jsonObject
        val code = root.text("code").toInt()
        if (code == 401) throw WhpuElectricityException.SessionExpired()
        if (code != 200) throw WhpuElectricityException.Business(code)
        return root.getValue("map").jsonObject
    }

    private fun JsonObject.text(key: String): String =
        requireNotNull((get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() })

    internal inline fun <T> parse(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) { throw e
    } catch (e: WhpuElectricityException) { throw e
    } catch (_: IllegalArgumentException) { throw WhpuElectricityException.Parse()
    } catch (_: IllegalStateException) { throw WhpuElectricityException.Parse()
    } catch (_: NoSuchElementException) { throw WhpuElectricityException.Parse()
    } catch (_: ArithmeticException) { throw WhpuElectricityException.Parse() }
}
