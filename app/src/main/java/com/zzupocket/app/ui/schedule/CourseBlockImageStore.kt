package com.zzupocket.app.ui.schedule

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 单门课程格子的背景图本地存储与异步解码缓存（层级 B）。
 *
 * - 图片压缩到最长边 ≤ 480px 后存放在应用私有目录 `filesDir/course_block_bg/`，
 *   单张仅约 25-50 KB，既清晰又不会撑爆内存；
 * - 内存通过 [LruCache] 缓存 24 张小图，翻周滑动零卡顿；
 * - 每次更换图片生成新文件名，避免缓存键冲突，并清理旧文件。
 */
object CourseBlockImageStore {

    private const val DIR_NAME = "course_block_bg"
    private const val MAX_EDGE_PX = 480
    private const val JPEG_QUALITY = 85

    private val memoryCache = object : LruCache<String, ImageBitmap>(24) {}

    private fun dir(context: Context): File = File(context.filesDir, DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    fun file(context: Context, fileName: String): File = File(dir(context), fileName)

    /** 从相册 URI 读取、自动处理 EXIF 方向并等比缩放保存，返回安全文件名。 */
    suspend fun saveFromUri(context: Context, uri: Uri, courseKey: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > MAX_EDGE_PX && longest > 0) {
                        val scale = MAX_EDGE_PX.toFloat() / longest.toFloat()
                        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
                        val targetH = (h * scale).roundToInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
                val safeHash = (courseKey.hashCode() and 0x7fffffff).toString(36)
                val fileName = "cb_${safeHash}_${System.currentTimeMillis()}.jpg"
                val outFile = file(context, fileName)
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                val image = bitmap.asImageBitmap()
                memoryCache.put(fileName, image)
                fileName
            }.getOrNull()
        }

    fun getCached(fileName: String?): ImageBitmap? =
        fileName?.takeIf { it.isNotBlank() }?.let { memoryCache.get(it) }

    fun load(context: Context, fileName: String?): ImageBitmap? {
        val name = fileName?.takeIf { it.isNotBlank() } ?: return null
        memoryCache.get(name)?.let { return it }
        val target = file(context, name)
        if (!target.exists()) return null
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val bitmap = runCatching { BitmapFactory.decodeFile(target.absolutePath, opts) }.getOrNull()
            ?: return null
        val image = bitmap.asImageBitmap()
        memoryCache.put(name, image)
        return image
    }

    fun delete(context: Context, fileName: String?) {
        val name = fileName?.takeIf { it.isNotBlank() } ?: return
        memoryCache.remove(name)
        runCatching { file(context, name).delete() }
    }
}

/** 组合式读取单课背景图：命中内存缓存立即返回（无闪烁），未命中则 IO 线程解码。 */
@SuppressLint("ProduceStateDoesNotAssignValue")
@Composable
fun rememberCourseBlockImage(context: Context, fileName: String?): ImageBitmap? {
    val cached = CourseBlockImageStore.getCached(fileName)
    if (fileName.isNullOrBlank()) return null
    if (cached != null) return cached
    return produceState<ImageBitmap?>(initialValue = null, fileName) {
        value = withContext(Dispatchers.IO) { CourseBlockImageStore.load(context, fileName) }
    }.value
}
