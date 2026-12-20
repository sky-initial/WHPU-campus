package com.zzupocket.app.ui.campus

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.zzupocket.app.data.whpu.WhpuTuitionBillDownload
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class RenderedInvoicePages(
    val pages: List<Bitmap>,
    val cachedFile: File,
    val suggestedFileName: String,
    val mimeType: String,
)

internal object WhpuTuitionInvoiceSupport {

    suspend fun renderForPreview(
        context: Context,
        download: WhpuTuitionBillDownload,
    ): RenderedInvoicePages = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        // 清理 24 小时前的临时票据缓存
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.forEach { old -> if (old.lastModified() < cutoff) old.delete() }

        val ext = when {
            download.isPdf -> "pdf"
            download.mimeType.contains("jpeg") || download.mimeType.contains("jpg") -> "jpg"
            download.mimeType.contains("webp") -> "webp"
            else -> "png"
        }
        val safeBase = download.name
            .replace(Regex("""[\\/:*?"<>|\r\n]+"""), "_")
            .trim()
            .ifBlank { "电子票据" }
            .removeSuffix(".$ext")
            .take(48)
        val fileName = "$safeBase.$ext"
        val outFile = File(dir, "bill_${System.currentTimeMillis()}.$ext")
        outFile.writeBytes(download.bytes)

        val pages = if (download.isPdf) {
            renderPdfPages(outFile)
        } else {
            val bmp = BitmapFactory.decodeByteArray(download.bytes, 0, download.bytes.size)
                ?: throw IllegalStateException("无法解码票据图片")
            listOf(bmp)
        }
        if (pages.isEmpty()) throw IllegalStateException("票据内容为空")
        val mime = if (download.isPdf) "application/pdf" else download.mimeType.ifBlank { "image/$ext" }
        RenderedInvoicePages(
            pages = pages,
            cachedFile = outFile,
            suggestedFileName = fileName,
            mimeType = mime,
        )
    }

    private fun renderPdfPages(pdfFile: File): List<Bitmap> {
        val result = mutableListOf<Bitmap>()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount.coerceAtMost(20)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val targetWidth = 1440
                        val scale = (targetWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(1f, 3f)
                        val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                        val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        result += bmp
                    }
                }
            }
        }
        return result
    }

    fun printInvoice(context: Context, rendered: RenderedInvoicePages): String? {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: return "当前设备不支持系统打印服务。"
        val jobName = rendered.suggestedFileName.substringBeforeLast('.')
        val adapter = if (rendered.mimeType.contains("pdf", ignoreCase = true)) {
            PdfFilePrintAdapter(rendered.cachedFile, rendered.suggestedFileName)
        } else {
            BitmapPagesPrintAdapter(rendered.pages, rendered.suggestedFileName)
        }
        val first = rendered.pages.firstOrNull()
        val mediaSize = if (first != null && first.width > first.height) {
            PrintAttributes.MediaSize.ISO_A4.asLandscape()
        } else {
            PrintAttributes.MediaSize.ISO_A4.asPortrait()
        }
        val attributes = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        return runCatching {
            manager.print(jobName, adapter, attributes)
            null
        }.getOrElse { "无法拉起系统打印，可改用保存或分享。" }
    }

    fun shareInvoice(context: Context, rendered: RenderedInvoicePages): String? = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            rendered.cachedFile,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = rendered.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, rendered.suggestedFileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享电子发票"))
        null
    }.getOrElse { "无法打开系统分享，请尝试另存文件。" }
}

private class PdfFilePrintAdapter(
    private val file: File,
    private val fileName: String,
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(fileName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        try {
            FileInputStream(file).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    input.copyTo(output)
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        }
    }
}

private class BitmapPagesPrintAdapter(
    private val bitmaps: List<Bitmap>,
    private val fileName: String,
) : PrintDocumentAdapter() {
    private var printAttributes: PrintAttributes = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .build()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        printAttributes = newAttributes
        val info = PrintDocumentInfo.Builder(fileName.substringBeforeLast('.') + ".pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(bitmaps.size.coerceAtLeast(1))
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val media = printAttributes.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
        val pageWidthPt = (media.widthMils * 72f / 1000f).roundToInt().coerceAtLeast(200)
        val pageHeightPt = (media.heightMils * 72f / 1000f).roundToInt().coerceAtLeast(200)
        val marginPt = 24f
        val doc = PdfDocument()
        try {
            bitmaps.forEachIndexed { idx, bmp ->
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, idx + 1).create()
                val page = doc.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val availW = pageWidthPt - marginPt * 2f
                val availH = pageHeightPt - marginPt * 2f
                val scale = min(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val left = (pageWidthPt - drawW) / 2f
                val top = (pageHeightPt - drawH) / 2f
                canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), null)
                doc.finishPage(page)
            }
            FileOutputStream(destination.fileDescriptor).use { out -> doc.writeTo(out) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally {
            doc.close()
        }
    }
}
