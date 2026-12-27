package com.parkping.app.qr

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.parkping.app.data.StickerPrintLayout
import com.parkping.app.data.StickerStyleConfig
import com.parkping.app.data.VehicleSticker
import java.io.File
import java.io.FileOutputStream

/** Pure-JVM rectangle model for unit testing print geometry without Android runtime. */
data class SlotRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

data class PrintPageSpec(
    val layout: StickerPrintLayout,
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val dpi: Int,
    val slotRects: List<SlotRect>,
    val drawCutLines: Boolean,
    val drawCropMarks: Boolean
) {
    val pageWidthPx: Int get() = (pageWidthPt * dpi / 72f).toInt()
    val pageHeightPx: Int get() = (pageHeightPt * dpi / 72f).toInt()
}

object StickerPdfExporter {
    // Standard PostScript point sizes (72 pt = 1 inch)
    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842
    private const val PHOTO_4X6_WIDTH_PT = 288   // 4" * 72
    private const val PHOTO_4X6_HEIGHT_PT = 432  // 6" * 72
    private const val DASH_CARD_WIDTH_PT = 252   // 3.5" * 72
    private const val DASH_CARD_HEIGHT_PT = 180  // 2.5" * 72

    /**
     * Pure-JVM print layout geometry calculator (used by PDF export, PrintManager, and tests).
     */
    fun computePageLayout(layout: StickerPrintLayout, dpi: Int = 300): PrintPageSpec {
        return when (layout) {
            StickerPrintLayout.A4_FOUR_UP -> {
                val margin = 28f
                val gap = 20f
                val cellW = (A4_WIDTH_PT - margin * 2f - gap) / 2f
                val cellH = (A4_HEIGHT_PT - margin * 2f - gap) / 2f
                val slots = buildList {
                    for (r in 0 until 2) {
                        for (c in 0 until 2) {
                            val l = margin + c * (cellW + gap)
                            val t = margin + r * (cellH + gap)
                            add(SlotRect(l, t, l + cellW, t + cellH))
                        }
                    }
                }
                PrintPageSpec(layout, A4_WIDTH_PT, A4_HEIGHT_PT, dpi, slots, drawCutLines = true, drawCropMarks = true)
            }
            StickerPrintLayout.A4_TWO_UP -> {
                val marginX = 56f
                val marginY = 30f
                val gapY = 26f
                val cellW = A4_WIDTH_PT - marginX * 2f
                val cellH = (A4_HEIGHT_PT - marginY * 2f - gapY) / 2f
                val slots = listOf(
                    SlotRect(marginX, marginY, marginX + cellW, marginY + cellH),
                    SlotRect(marginX, marginY + cellH + gapY, marginX + cellW, marginY + cellH * 2f + gapY)
                )
                PrintPageSpec(layout, A4_WIDTH_PT, A4_HEIGHT_PT, dpi, slots, drawCutLines = true, drawCropMarks = true)
            }
            StickerPrintLayout.PHOTO_4X6 -> {
                val margin = 14f
                val slot = SlotRect(margin, margin, PHOTO_4X6_WIDTH_PT - margin, PHOTO_4X6_HEIGHT_PT - margin)
                PrintPageSpec(layout, PHOTO_4X6_WIDTH_PT, PHOTO_4X6_HEIGHT_PT, dpi, listOf(slot), drawCutLines = false, drawCropMarks = true)
            }
            StickerPrintLayout.DASH_CARD_35X25 -> {
                val margin = 8f
                val slot = SlotRect(margin, margin, DASH_CARD_WIDTH_PT - margin, DASH_CARD_HEIGHT_PT - margin)
                PrintPageSpec(layout, DASH_CARD_WIDTH_PT, DASH_CARD_HEIGHT_PT, dpi, listOf(slot), drawCutLines = false, drawCropMarks = true)
            }
        }
    }

    /** Generates a crisp 300 DPI PDF into app cache and returns a shareable [FileProvider] URI. */
    fun exportPdf(
        context: Context,
        sticker: VehicleSticker,
        style: StickerStyleConfig,
        baseUrl: String,
        layout: StickerPrintLayout
    ): Uri {
        val spec = computePageLayout(layout, dpi = 300)
        val dir = File(context.cacheDir, "stickers").apply { mkdirs() }
        val safeName = sticker.stickerId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "parkping_${safeName}_${layout.name.lowercase()}.pdf")

        val doc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(spec.pageWidthPt, spec.pageHeightPt, 1).create()
            val page = doc.startPage(pageInfo)
            renderPrintPage(page.canvas, spec, sticker, style, baseUrl)
            doc.finishPage(page)
            FileOutputStream(file).use { out -> doc.writeTo(out) }
        } finally {
            doc.close()
        }

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /** Renders a high-resolution PNG sticker (default 1200 px wide) and returns a [FileProvider] URI. */
    fun exportPng(
        context: Context,
        sticker: VehicleSticker,
        style: StickerStyleConfig,
        baseUrl: String,
        widthPx: Int = 1200,
        landscape: Boolean = false
    ): Uri {
        val heightPx = if (landscape) (widthPx * 2.5f / 3.5f).toInt() else (widthPx / 0.72f).toInt()
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val margin = widthPx * 0.03f
        val bounds = RectF(margin, margin, widthPx - margin, heightPx - margin)
        StyledQrRenderer.drawStickerCard(canvas, bounds, sticker, style, baseUrl)

        val dir = File(context.cacheDir, "stickers").apply { mkdirs() }
        val safeName = sticker.stickerId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val filename = "parkping_${safeName}.png"
        val file = File(dir, filename)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        // Also save a copy to Gallery/Pictures on Android 10+ for easy WhatsApp/print shop sharing
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ParkPing")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            }
        }
        bitmap.recycle()

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /** Opens Android's native Print / Save-as-PDF dialog using PrintManager. */
    fun printSticker(
        context: Context,
        sticker: VehicleSticker,
        style: StickerStyleConfig,
        baseUrl: String,
        layout: StickerPrintLayout
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "ParkPing_${sticker.displayName.replace(" ", "_")}_${layout.label}"

        val adapter = object : PrintDocumentAdapter() {
            private var spec: PrintPageSpec = computePageLayout(layout, 300)

            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                spec = computePageLayout(layout, 300)
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("No destination file")
                    return
                }
                val doc = PdfDocument()
                try {
                    val pageInfo = PdfDocument.PageInfo.Builder(spec.pageWidthPt, spec.pageHeightPt, 1).create()
                    val page = doc.startPage(pageInfo)
                    renderPrintPage(page.canvas, spec, sticker, style, baseUrl)
                    doc.finishPage(page)
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        doc.writeTo(out)
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                } finally {
                    doc.close()
                }
            }
        }

        val mediaSize = when (layout) {
            StickerPrintLayout.A4_FOUR_UP, StickerPrintLayout.A4_TWO_UP -> PrintAttributes.MediaSize.ISO_A4
            StickerPrintLayout.PHOTO_4X6 -> PrintAttributes.MediaSize.NA_INDEX_4X6
            StickerPrintLayout.DASH_CARD_35X25 -> PrintAttributes.MediaSize.NA_INDEX_3X5.asLandscape()
        }
        val attrs = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()
        printManager.print(jobName, adapter, attrs)
    }

    fun shareUri(context: Context, uri: Uri, mimeType: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    private fun renderPrintPage(
        canvas: Canvas,
        spec: PrintPageSpec,
        sticker: VehicleSticker,
        style: StickerStyleConfig,
        baseUrl: String
    ) {
        canvas.drawColor(Color.WHITE)

        val payload = StyledQrRenderer.resolveQrPayload(sticker, style, baseUrl)
        val matrix = StyledQrRenderer.generateMatrix(payload, StyledQrRenderer.MIN_QUIET_ZONE_MODULES)

        // Draw every sticker slot identically using the shared vector renderer
        for (slot in spec.slotRects) {
            StyledQrRenderer.drawStickerCard(
                canvas = canvas,
                bounds = RectF(slot.left, slot.top, slot.right, slot.bottom),
                sticker = sticker,
                style = style,
                baseUrl = baseUrl,
                precomputedMatrix = matrix
            )
            if (spec.drawCropMarks) {
                drawCropMarks(canvas, slot)
            }
        }

        // Dashed cut lines for multi-up community print sheets
        if (spec.drawCutLines && spec.slotRects.size > 1) {
            val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF94A3B8.toInt()
                strokeWidth = 0.8f
                this.style = Paint.Style.STROKE
                pathEffect = DashPathEffect(floatArrayOf(6f, 5f), 0f)
            }
            if (spec.layout == StickerPrintLayout.A4_FOUR_UP) {
                val midX = spec.pageWidthPt / 2f
                val midY = spec.pageHeightPt / 2f
                canvas.drawLine(midX, 10f, midX, spec.pageHeightPt - 10f, cutPaint)
                canvas.drawLine(10f, midY, spec.pageWidthPt - 10f, midY, cutPaint)
            } else if (spec.layout == StickerPrintLayout.A4_TWO_UP) {
                val midY = spec.pageHeightPt / 2f
                canvas.drawLine(16f, midY, spec.pageWidthPt - 16f, midY, cutPaint)
            }
        }

        // Helpful tiny print tip at bottom of A4 sheet
        if (spec.layout == StickerPrintLayout.A4_FOUR_UP || spec.layout == StickerPrintLayout.A4_TWO_UP) {
            val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF64748B.toInt()
                textSize = 7.5f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(
                "ParkPing Print Sheet • Print at 100% scale • Matte lamination recommended to reduce windshield glare",
                spec.pageWidthPt / 2f,
                spec.pageHeightPt - 10f,
                tipPaint
            )
        }
    }

    private fun drawCropMarks(canvas: Canvas, slot: SlotRect) {
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF475569.toInt()
            strokeWidth = 0.6f
            style = Paint.Style.STROKE
        }
        val gap = 3f
        val len = 8f
        // Top-left
        canvas.drawLine(slot.left - gap - len, slot.top, slot.left - gap, slot.top, markPaint)
        canvas.drawLine(slot.left, slot.top - gap - len, slot.left, slot.top - gap, markPaint)
        // Top-right
        canvas.drawLine(slot.right + gap, slot.top, slot.right + gap + len, slot.top, markPaint)
        canvas.drawLine(slot.right, slot.top - gap - len, slot.right, slot.top - gap, markPaint)
        // Bottom-left
        canvas.drawLine(slot.left - gap - len, slot.bottom, slot.left - gap, slot.bottom, markPaint)
        canvas.drawLine(slot.left, slot.bottom + gap, slot.left, slot.bottom + gap + len, markPaint)
        // Bottom-right
        canvas.drawLine(slot.right + gap, slot.bottom, slot.right + gap + len, slot.bottom, markPaint)
        canvas.drawLine(slot.right, slot.bottom + gap, slot.right, slot.bottom + gap + len, markPaint)
    }
}
