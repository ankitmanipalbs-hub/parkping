package com.parkping.app.qr

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.parkping.app.data.PhoneUtils
import com.parkping.app.data.PlateDisplayMode
import com.parkping.app.data.QrDotStyle
import com.parkping.app.data.QrEmblem
import com.parkping.app.data.QrEyeStyle
import com.parkping.app.data.StickerStyleConfig
import com.parkping.app.data.StickerTemplate
import com.parkping.app.data.VehicleSticker
import com.parkping.app.data.VehicleType
import kotlin.math.min

/**
 * Pure-JVM representation of a QR code matrix (without quiet zone padding around [dataSize]),
 * plus the explicit quiet zone margin (>= 4 modules).
 */
data class QrMatrixData(
    val dataSize: Int,
    val marginModules: Int,
    val modules: Array<BooleanArray>,
    val errorCorrectionLevel: ErrorCorrectionLevel = ErrorCorrectionLevel.H
) {
    val totalModulesWithMargin: Int get() = dataSize + marginModules * 2

    fun isDark(row: Int, col: Int): Boolean {
        if (row !in 0 until dataSize || col !in 0 until dataSize) return false
        return modules[row][col]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QrMatrixData) return false
        return dataSize == other.dataSize &&
            marginModules == other.marginModules &&
            errorCorrectionLevel == other.errorCorrectionLevel &&
            modules.contentDeepEquals(other.modules)
    }

    override fun hashCode(): Int {
        var result = dataSize
        result = 31 * result + marginModules
        result = 31 * result + errorCorrectionLevel.hashCode()
        result = 31 * result + modules.contentDeepHashCode()
        return result
    }
}

data class ModuleBox(val startCol: Int, val startRow: Int, val sideModules: Int)

object StyledQrRenderer {
    const val MIN_QUIET_ZONE_MODULES = 4
    const val MAX_EMBLEM_AREA_RATIO = 0.18
    const val FINDER_SIZE = 7

    /**
     * Resolves the QR payload:
     * - Default (privacy-first): https://<baseUrl>/s/<stickerId> (NO raw phone number!)
     * - Opt-in Offline vCard: vCard 3.0 string
     */
    fun resolveQrPayload(sticker: VehicleSticker, style: StickerStyleConfig, baseUrl: String): String {
        return if (style.useOfflineVCard) {
            PhoneUtils.buildVCard30(
                displayName = sticker.ownerDisplayName?.takeIf { it.isNotBlank() } ?: sticker.displayName,
                phone = sticker.phoneE164,
                plateText = if (style.plateDisplayMode == PlateDisplayMode.HIDDEN) null
                else PhoneUtils.formatPlateForDisplay(sticker.plateText, style.plateDisplayMode),
                note = sticker.note.ifBlank { "ParkPing Vehicle Sticker" }
            )
        } else {
            val url = PhoneUtils.buildPublicStickerUrl(baseUrl, sticker.stickerId)
            if (sticker.stickerId.endsWith("-demo")) "$url?demo=1" else url
        }
    }

    /**
     * Encodes [payload] using ZXing Error Correction Level H and enforces a >= 4-module quiet zone.
     */
    fun generateMatrix(
        payload: String,
        requestedMarginModules: Int = MIN_QUIET_ZONE_MODULES
    ): QrMatrixData {
        val margin = requestedMarginModules.coerceAtLeast(MIN_QUIET_ZONE_MODULES)
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.MARGIN to 0,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val bitMatrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0, hints)
        // ZXing returns tightly cropped matrix when MARGIN = 0, still trim defensively
        val enclosing = bitMatrix.enclosingRectangle
        val left = enclosing?.get(0) ?: 0
        val top = enclosing?.get(1) ?: 0
        val width = enclosing?.get(2) ?: bitMatrix.width
        val height = enclosing?.get(3) ?: bitMatrix.height
        val size = maxOf(width, height)

        val grid = Array(size) { r ->
            BooleanArray(size) { c ->
                val x = left + c
                val y = top + r
                x < bitMatrix.width && y < bitMatrix.height && bitMatrix.get(x, y)
            }
        }
        return QrMatrixData(
            dataSize = size,
            marginModules = margin,
            modules = grid,
            errorCorrectionLevel = ErrorCorrectionLevel.H
        )
    }

    /** True if (row, col) belongs to any of the 3 corner 7×7 finder eyes (including 1-module separator). */
    fun isInsideFinderPattern(row: Int, col: Int, dataSize: Int): Boolean {
        val topLeft = row < FINDER_SIZE + 1 && col < FINDER_SIZE + 1
        val topRight = row < FINDER_SIZE + 1 && col >= dataSize - (FINDER_SIZE + 1)
        val bottomLeft = row >= dataSize - (FINDER_SIZE + 1) && col < FINDER_SIZE + 1
        return topLeft || topRight || bottomLeft
    }

    /**
     * Computes a safe square center emblem box occupying <= 18% of the QR data area
     * (around 10-13%, safely recoverable by Level H's 30% error correction!).
     */
    fun computeEmblemBox(dataSize: Int, emblem: QrEmblem): ModuleBox? {
        if (emblem == QrEmblem.NONE) return null
        // Target ~34% of side -> ~11.6% of total QR data area (well below 18% cap)
        var side = (dataSize * 0.34).toInt()
        if (side % 2 == 0 && dataSize % 2 == 1) side -= 1
        if (side % 2 == 1 && dataSize % 2 == 0) side -= 1
        side = side.coerceAtLeast(5)
        while (emblemCoverageRatio(side.toDouble(), dataSize.toDouble()) > MAX_EMBLEM_AREA_RATIO && side > 3) {
            side -= 2
        }
        val start = (dataSize - side) / 2
        return ModuleBox(start, start, side)
    }

    fun emblemCoverageRatio(emblemSide: Double, dataSize: Double): Double {
        if (dataSize <= 0.0) return 0.0
        val emblemArea = emblemSide * emblemSide
        val totalArea = dataSize * dataSize
        return emblemArea / totalArea
    }

    private fun isInsideEmblem(row: Int, col: Int, box: ModuleBox?): Boolean {
        if (box == null) return false
        return row in box.startRow until (box.startRow + box.sideModules) &&
            col in box.startCol until (box.startCol + box.sideModules)
    }

    /** Draws styled QR code onto an Android [Canvas] inside [rect]. */
    fun drawStyledQr(
        canvas: Canvas,
        rect: RectF,
        matrix: QrMatrixData,
        style: StickerStyleConfig
    ) {
        val side = min(rect.width(), rect.height())
        val left = rect.left + (rect.width() - side) / 2f
        val top = rect.top + (rect.height() - side) / 2f
        val qrFrame = RectF(left, top, left + side, top + side)

        // Crisp white background with rounded frame (strict quiet zone!)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.style = Paint.Style.FILL
        }
        canvas.drawRoundRect(qrFrame, side * 0.06f, side * 0.06f, bgPaint)

        val margin = matrix.marginModules.coerceAtLeast(MIN_QUIET_ZONE_MODULES)
        val totalModules = matrix.dataSize + margin * 2
        val moduleSize = side / totalModules.toFloat()
        val dataOriginX = left + margin * moduleSize
        val dataOriginY = top + margin * moduleSize

        val fgColor = style.qrColor.argb
        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            this.style = Paint.Style.FILL
        }

        val emblemBox = computeEmblemBox(matrix.dataSize, style.qrEmblem)

        // Draw data modules (excluding 3 corner finders and safe center emblem box)
        for (r in 0 until matrix.dataSize) {
            for (c in 0 until matrix.dataSize) {
                if (!matrix.isDark(r, c)) continue
                if (isInsideFinderPattern(r, c, matrix.dataSize)) continue
                if (isInsideEmblem(r, c, emblemBox)) continue

                val x = dataOriginX + c * moduleSize
                val y = dataOriginY + r * moduleSize
                when (style.qrDotStyle) {
                    QrDotStyle.SQUARE -> {
                        canvas.drawRect(x, y, x + moduleSize + 0.35f, y + moduleSize + 0.35f, fgPaint)
                    }
                    QrDotStyle.ROUNDED -> {
                        val inset = moduleSize * 0.05f
                        val radius = moduleSize * 0.32f
                        canvas.drawRoundRect(
                            x + inset,
                            y + inset,
                            x + moduleSize - inset,
                            y + moduleSize - inset,
                            radius,
                            radius,
                            fgPaint
                        )
                    }
                    QrDotStyle.DOTS -> {
                        val cx = x + moduleSize / 2f
                        val cy = y + moduleSize / 2f
                        canvas.drawCircle(cx, cy, moduleSize * 0.44f, fgPaint)
                    }
                }
            }
        }

        // Draw 3 corner finder eyes with selected eye style
        val eyeOrigins = listOf(
            0 to 0,
            0 to (matrix.dataSize - FINDER_SIZE),
            (matrix.dataSize - FINDER_SIZE) to 0
        )
        for ((er, ec) in eyeOrigins) {
            val ex = dataOriginX + ec * moduleSize
            val ey = dataOriginY + er * moduleSize
            drawFinderEye(canvas, ex, ey, moduleSize * FINDER_SIZE, style.qrEyeStyle, fgColor)
        }

        // Draw optional safe center emblem
        if (emblemBox != null && style.qrEmblem != QrEmblem.NONE) {
            val bx = dataOriginX + emblemBox.startCol * moduleSize
            val by = dataOriginY + emblemBox.startRow * moduleSize
            val bw = emblemBox.sideModules * moduleSize
            val centerRect = RectF(bx, by, bx + bw, by + bw)
            drawEmblemBadge(canvas, centerRect, style.qrEmblem, fgColor, style.template.primaryHex.toInt())
        }
    }

    private fun drawFinderEye(
        canvas: Canvas,
        x: Float,
        y: Float,
        outerSize: Float,
        eyeStyle: QrEyeStyle,
        fgColor: Int
    ) {
        val unit = outerSize / 7f
        val outerRadius = when (eyeStyle) {
            QrEyeStyle.SHARP -> 0f
            QrEyeStyle.ROUNDED -> unit * 1.6f
            QrEyeStyle.PILL -> outerSize * 0.42f
        }
        val innerRadius = when (eyeStyle) {
            QrEyeStyle.SHARP -> 0f
            QrEyeStyle.ROUNDED -> unit * 1.0f
            QrEyeStyle.PILL -> unit * 2.1f
        }
        val pupilRadius = when (eyeStyle) {
            QrEyeStyle.SHARP -> 0f
            QrEyeStyle.ROUNDED -> unit * 0.85f
            QrEyeStyle.PILL -> unit * 1.5f
        }

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.FILL
        }
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        canvas.drawRoundRect(x, y, x + outerSize, y + outerSize, outerRadius, outerRadius, fgPaint)
        canvas.drawRoundRect(
            x + unit,
            y + unit,
            x + outerSize - unit,
            y + outerSize - unit,
            innerRadius,
            innerRadius,
            whitePaint
        )
        canvas.drawRoundRect(
            x + unit * 2f,
            y + unit * 2f,
            x + outerSize - unit * 2f,
            y + outerSize - unit * 2f,
            pupilRadius,
            pupilRadius,
            fgPaint
        )
    }

    private fun drawEmblemBadge(
        canvas: Canvas,
        rect: RectF,
        emblem: QrEmblem,
        fgColor: Int,
        accentColor: Int
    ) {
        val size = min(rect.width(), rect.height())
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, size * 0.28f, size * 0.28f, haloPaint)

        val pad = size * 0.14f
        val inner = RectF(rect.left + pad, rect.top + pad, rect.right - pad, rect.bottom - pad)
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(inner, size * 0.22f, size * 0.22f, badgePaint)

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = size * 0.065f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val cx = inner.centerX()
        val cy = inner.centerY()
        val r = inner.width() * 0.30f

        when (emblem) {
            QrEmblem.CAR -> {
                val carBody = RectF(cx - r, cy - r * 0.15f, cx + r, cy + r * 0.52f)
                canvas.drawRoundRect(carBody, r * 0.25f, r * 0.25f, iconPaint)
                val roof = Path().apply {
                    moveTo(cx - r * 0.7f, cy - r * 0.08f)
                    lineTo(cx - r * 0.42f, cy - r * 0.62f)
                    lineTo(cx + r * 0.42f, cy - r * 0.62f)
                    lineTo(cx + r * 0.7f, cy - r * 0.08f)
                    close()
                }
                canvas.drawPath(roof, iconPaint)
                val wheelDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
                canvas.drawCircle(cx - r * 0.48f, cy + r * 0.22f, r * 0.14f, wheelDot)
                canvas.drawCircle(cx + r * 0.48f, cy + r * 0.22f, r * 0.14f, wheelDot)
            }
            QrEmblem.PHONE_CHAT -> {
                val bubble = RectF(cx - r * 0.92f, cy - r * 0.68f, cx + r * 0.92f, cy + r * 0.45f)
                canvas.drawRoundRect(bubble, r * 0.35f, r * 0.35f, iconPaint)
                val tail = Path().apply {
                    moveTo(cx - r * 0.38f, cy + r * 0.36f)
                    lineTo(cx - r * 0.62f, cy + r * 0.85f)
                    lineTo(cx + r * 0.05f, cy + r * 0.40f)
                    close()
                }
                canvas.drawPath(tail, iconPaint)
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgColor }
                canvas.drawCircle(cx - r * 0.38f, cy - r * 0.12f, r * 0.12f, dotPaint)
                canvas.drawCircle(cx, cy - r * 0.12f, r * 0.12f, dotPaint)
                canvas.drawCircle(cx + r * 0.38f, cy - r * 0.12f, r * 0.12f, dotPaint)
            }
            QrEmblem.SHIELD -> {
                val shield = Path().apply {
                    moveTo(cx, cy - r * 0.88f)
                    lineTo(cx + r * 0.78f, cy - r * 0.52f)
                    quadTo(cx + r * 0.74f, cy + r * 0.32f, cx, cy + r * 0.92f)
                    quadTo(cx - r * 0.74f, cy + r * 0.32f, cx - r * 0.78f, cy - r * 0.52f)
                    close()
                }
                canvas.drawPath(shield, strokePaint)
                val check = Path().apply {
                    moveTo(cx - r * 0.32f, cy + r * 0.02f)
                    lineTo(cx - r * 0.06f, cy + r * 0.28f)
                    lineTo(cx + r * 0.36f, cy - r * 0.24f)
                }
                canvas.drawPath(check, strokePaint)
            }
            QrEmblem.NONE -> Unit
        }
    }

    /**
     * Draws a complete, print-ready styled ParkPing sticker card onto any Android [Canvas].
     * Reused identically by Compose preview, 300 DPI PDF export, PrintManager, and PNG export.
     */
    fun drawStickerCard(
        canvas: Canvas,
        bounds: RectF,
        sticker: VehicleSticker,
        style: StickerStyleConfig,
        baseUrl: String,
        precomputedMatrix: QrMatrixData? = null
    ) {
        val w = bounds.width()
        val h = bounds.height()
        val x0 = bounds.left
        val y0 = bounds.top
        val unit = min(w, h)
        val cornerR = unit * 0.065f
        val tmpl = style.template

        val payload = resolveQrPayload(sticker, style, baseUrl)
        val matrix = precomputedMatrix ?: generateMatrix(payload, MIN_QUIET_ZONE_MODULES)

        // Card background
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tmpl.backgroundHex.toInt()
            this.style = Paint.Style.FILL
        }
        canvas.drawRoundRect(bounds, cornerR, cornerR, cardPaint)

        // Crisp border stroke
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (tmpl == StickerTemplate.CLASSIC_LOW_INK) Color.BLACK else tmpl.primaryHex.toInt()
            strokeWidth = maxOf(2f, unit * 0.012f)
            this.style = Paint.Style.STROKE
            alpha = if (tmpl == StickerTemplate.MIDNIGHT_CARBON) 180 else 255
        }
        val inset = borderPaint.strokeWidth / 2f
        canvas.drawRoundRect(
            x0 + inset,
            y0 + inset,
            x0 + w - inset,
            y0 + h - inset,
            cornerR,
            cornerR,
            borderPaint
        )

        canvas.save()
        val clipPath = Path().apply { addRoundRect(bounds, cornerR, cornerR, Path.Direction.CW) }
        canvas.clipPath(clipPath)

        // Header accent band (light tint for low ink, bold solid for others)
        val isLandscape = w > h * 1.12f
        val headerH = if (isLandscape) h * 0.24f else h * 0.17f
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (tmpl) {
                StickerTemplate.CLASSIC_LOW_INK -> 0xFFF3F4F6.toInt()
                StickerTemplate.MIDNIGHT_CARBON -> 0xFF1E293B.toInt()
                else -> tmpl.primaryHex.toInt()
            }
        }
        canvas.drawRect(x0, y0, x0 + w, y0 + headerH, headerPaint)

        // Subtle accent stripe under header
        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tmpl.accentHex.toInt()
        }
        val stripeH = maxOf(3f, unit * 0.012f)
        canvas.drawRect(x0, y0 + headerH - stripeH, x0 + w, y0 + headerH, stripePaint)

        val headerTextColor = when (tmpl) {
            StickerTemplate.CLASSIC_LOW_INK -> Color.BLACK
            else -> Color.WHITE
        }

        // Brand tag + Vehicle Icon in header
        val padX = w * 0.065f
        val iconSize = headerH * 0.50f
        drawVehicleGlyph(
            canvas = canvas,
            cx = x0 + padX + iconSize * 0.5f,
            cy = y0 + (headerH - stripeH) * 0.5f,
            size = iconSize,
            type = sticker.vehicleType,
            color = headerTextColor
        )

        val headlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = headerTextColor
            textSize = if (isLandscape) headerH * 0.42f else headerH * 0.34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val headline = style.headline.ifBlank { "Need me to move?" }
        val maxHeadW = w - padX * 2f - iconSize * 1.4f
        val fittedHeadline = fitTextSize(headline, headlinePaint, maxHeadW)
        val headlineX = x0 + padX + iconSize * 1.25f
        val headlineBaseline = y0 + (headerH - stripeH) * 0.5f - (headlinePaint.descent() + headlinePaint.ascent()) / 2f
        canvas.drawText(fittedHeadline, headlineX, headlineBaseline, headlinePaint)

        val bodyTop = y0 + headerH + unit * 0.035f
        val footerH = if (style.showCommunityFooter && sticker.communityLabel.isNotBlank()) h * 0.095f else h * 0.068f
        val bodyBottom = y0 + h - footerH - unit * 0.025f

        if (isLandscape) {
            // Landscape dashboard / bike card layout: QR on left, details on right
            val qrSize = min((bodyBottom - bodyTop) * 0.94f, w * 0.46f)
            val qrTop = bodyTop + ((bodyBottom - bodyTop) - qrSize) / 2f
            val qrRect = RectF(x0 + padX, qrTop, x0 + padX + qrSize, qrTop + qrSize)
            drawQrFrame(canvas, qrRect, matrix, style, tmpl)

            val infoLeft = qrRect.right + w * 0.045f
            val infoW = x0 + w - padX - infoLeft
            var cursorY = qrTop + qrSize * 0.18f

            val scanCta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tmpl.textHex.toInt()
                textSize = unit * 0.072f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(fitTextSize("Scan with phone", scanCta, infoW), infoLeft, cursorY, scanCta)
            cursorY += unit * 0.065f

            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tmpl.subtextHex.toInt()
                textSize = unit * 0.046f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val subText = if (style.useOfflineVCard) "Offline contact card QR" else "No app needed • Instant alert"
            canvas.drawText(fitTextSize(subText, subPaint, infoW), infoLeft, cursorY, subPaint)
            cursorY += unit * 0.07f

            val plateDisplay = PhoneUtils.formatPlateForDisplay(sticker.plateText, style.plateDisplayMode)
            if (plateDisplay.isNotBlank()) {
                val pillH = unit * 0.105f
                drawPlatePill(
                    canvas = canvas,
                    rect = RectF(infoLeft, cursorY, infoLeft + infoW * 0.96f, cursorY + pillH),
                    plateText = plateDisplay,
                    isDarkTemplate = tmpl.isDark
                )
                cursorY += pillH + unit * 0.055f
            }

            if (style.showActionRow) {
                val actionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = tmpl.primaryHex.toInt()
                    textSize = unit * 0.042f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                canvas.drawText(
                    fitTextSize("Callback • Chat • WhatsApp", actionPaint, infoW),
                    infoLeft,
                    min(cursorY + unit * 0.02f, bodyBottom - unit * 0.03f),
                    actionPaint
                )
            }
        } else {
            // Portrait sticker layout (4-up A4, 2-up A4, 4x6" photo sticker)
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tmpl.subtextHex.toInt()
                textSize = unit * 0.040f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val subLine = if (style.useOfflineVCard) {
                "SCAN FOR OFFLINE CONTACT CARD"
            } else {
                "SCAN TO REACH OWNER • NO APP NEEDED"
            }
            canvas.drawText(
                fitTextSize(subLine, subPaint, w - padX * 2f),
                x0 + w / 2f,
                bodyTop + unit * 0.036f,
                subPaint
            )

            val plateDisplay = PhoneUtils.formatPlateForDisplay(sticker.plateText, style.plateDisplayMode)
            val reserveBelowQr = (if (plateDisplay.isNotBlank()) unit * 0.115f else 0f) +
                (if (style.showActionRow) unit * 0.082f else unit * 0.02f)

            val availQrH = (bodyBottom - (bodyTop + unit * 0.058f) - reserveBelowQr).coerceAtLeast(unit * 0.30f)
            val qrSize = min(w * 0.72f, availQrH)
            val qrLeft = x0 + (w - qrSize) / 2f
            val qrTop = bodyTop + unit * 0.060f
            val qrRect = RectF(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize)
            drawQrFrame(canvas, qrRect, matrix, style, tmpl)

            var cursorY = qrRect.bottom + unit * 0.032f

            if (plateDisplay.isNotBlank()) {
                val pillW = min(w * 0.68f, unit * 0.66f)
                val pillH = unit * 0.086f
                val pillRect = RectF(
                    x0 + (w - pillW) / 2f,
                    cursorY,
                    x0 + (w + pillW) / 2f,
                    cursorY + pillH
                )
                drawPlatePill(canvas, pillRect, plateDisplay, tmpl.isDark)
                cursorY = pillRect.bottom + unit * 0.026f
            }

            if (style.showActionRow) {
                val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = tmpl.textHex.toInt()
                    textSize = unit * 0.038f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val actionLabel = if (style.useOfflineVCard) {
                    "Phone • Contact Card"
                } else {
                    "● Callback   ● Live Chat   ● WhatsApp"
                }
                val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = tmpl.surfaceHex.toInt()
                }
                val actionPillH = unit * 0.058f
                val actionPill = RectF(x0 + padX, cursorY, x0 + w - padX, cursorY + actionPillH)
                canvas.drawRoundRect(actionPill, actionPillH * 0.45f, actionPillH * 0.45f, pillBg)
                val baseline = actionPill.centerY() - (rowPaint.descent() + rowPaint.ascent()) / 2f
                canvas.drawText(
                    fitTextSize(actionLabel, rowPaint, actionPill.width() - unit * 0.04f),
                    actionPill.centerX(),
                    baseline,
                    rowPaint
                )
            }
        }

        // Footer bar
        val footerTop = y0 + h - footerH
        val footerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tmpl.surfaceHex.toInt()
        }
        canvas.drawRect(x0, footerTop, x0 + w, y0 + h, footerBg)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tmpl.subtextHex.toInt()
            textSize = unit * 0.031f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val footerText = if (style.showCommunityFooter && sticker.communityLabel.isNotBlank()) {
            "${sticker.communityLabel}  •  ParkPing"
        } else {
            "ParkPing  •  Free Privacy-First Vehicle Alert"
        }
        val footerBaseline = footerTop + footerH * 0.5f - (footerPaint.descent() + footerPaint.ascent()) / 2f
        canvas.drawText(
            fitTextSize(footerText, footerPaint, w - padX * 1.4f),
            x0 + w / 2f,
            footerBaseline,
            footerPaint
        )

        canvas.restore()
    }

    private fun drawQrFrame(
        canvas: Canvas,
        qrRect: RectF,
        matrix: QrMatrixData,
        style: StickerStyleConfig,
        tmpl: StickerTemplate
    ) {
        val frameShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (tmpl.isDark) 0x33FFFFFF else 0x140F172A
            this.style = Paint.Style.FILL
        }
        val sPad = qrRect.width() * 0.025f
        val outerFrame = RectF(
            qrRect.left - sPad,
            qrRect.top - sPad,
            qrRect.right + sPad,
            qrRect.bottom + sPad
        )
        canvas.drawRoundRect(outerFrame, outerFrame.width() * 0.08f, outerFrame.width() * 0.08f, frameShadow)

        val borderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (tmpl.isDark) 0xFF334155.toInt() else 0xFFE2E8F0.toInt()
            strokeWidth = maxOf(1.5f, qrRect.width() * 0.008f)
            this.style = Paint.Style.STROKE
        }
        canvas.drawRoundRect(outerFrame, outerFrame.width() * 0.08f, outerFrame.width() * 0.08f, borderStroke)

        drawStyledQr(canvas, qrRect, matrix, style)
    }

    private fun drawPlatePill(
        canvas: Canvas,
        rect: RectF,
        plateText: String,
        isDarkTemplate: Boolean
    ) {
        val r = rect.height() * 0.24f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkTemplate) 0xFFF8FAFC.toInt() else Color.WHITE
        }
        canvas.drawRoundRect(rect, r, r, bg)

        // Subtle blue IND strip on the left
        val stripW = rect.height() * 0.34f
        val stripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1D4ED8.toInt()
        }
        canvas.save()
        val clip = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.clipPath(clip)
        canvas.drawRect(rect.left, rect.top, rect.left + stripW, rect.bottom, stripPaint)
        canvas.restore()

        val indPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = rect.height() * 0.26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val indBase = rect.centerY() - (indPaint.descent() + indPaint.ascent()) / 2f
        canvas.drawText("IND", rect.left + stripW / 2f, indBase, indPaint)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkTemplate) 0xFF94A3B8.toInt() else 0xFF1E293B.toInt()
            strokeWidth = maxOf(1.5f, rect.height() * 0.045f)
            style = Paint.Style.STROKE
        }
        canvas.drawRoundRect(rect, r, r, border)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0F172A.toInt()
            textSize = rect.height() * 0.50f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
        }
        val availW = rect.width() - stripW - rect.height() * 0.22f
        val fitted = fitTextSize(plateText, textPaint, availW)
        val textBase = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(fitted, rect.left + stripW + (rect.width() - stripW) / 2f, textBase, textPaint)
    }

    private fun drawVehicleGlyph(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        type: VehicleType,
        color: Int
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = size * 0.11f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val r = size * 0.45f
        when (type) {
            VehicleType.BIKE -> {
                canvas.drawCircle(cx - r * 0.58f, cy + r * 0.25f, r * 0.30f, stroke)
                canvas.drawCircle(cx + r * 0.58f, cy + r * 0.25f, r * 0.30f, stroke)
                val frame = Path().apply {
                    moveTo(cx - r * 0.58f, cy + r * 0.25f)
                    lineTo(cx - r * 0.10f, cy - r * 0.22f)
                    lineTo(cx + r * 0.38f, cy - r * 0.22f)
                    lineTo(cx + r * 0.58f, cy + r * 0.25f)
                    moveTo(cx + r * 0.28f, cy - r * 0.45f)
                    lineTo(cx + r * 0.48f, cy - r * 0.45f)
                }
                canvas.drawPath(frame, stroke)
            }
            VehicleType.VAN -> {
                val body = RectF(cx - r * 0.92f, cy - r * 0.45f, cx + r * 0.88f, cy + r * 0.38f)
                canvas.drawRoundRect(body, r * 0.22f, r * 0.22f, fill)
                canvas.drawCircle(cx - r * 0.48f, cy + r * 0.42f, r * 0.20f, fill)
                canvas.drawCircle(cx + r * 0.48f, cy + r * 0.42f, r * 0.20f, fill)
            }
            VehicleType.SUV, VehicleType.SEDAN, VehicleType.HATCHBACK, VehicleType.EV -> {
                val roofTop = if (type == VehicleType.SUV) cy - r * 0.56f else cy - r * 0.48f
                val roofPath = Path().apply {
                    moveTo(cx - r * 0.72f, cy - r * 0.05f)
                    lineTo(cx - r * (if (type == VehicleType.SUV) 0.52f else 0.44f), roofTop)
                    lineTo(cx + r * (if (type == VehicleType.HATCHBACK) 0.52f else 0.42f), roofTop)
                    lineTo(cx + r * 0.72f, cy - r * 0.05f)
                    close()
                }
                canvas.drawPath(roofPath, fill)
                val body = RectF(cx - r * 0.95f, cy - r * 0.10f, cx + r * 0.95f, cy + r * 0.38f)
                canvas.drawRoundRect(body, r * 0.20f, r * 0.20f, fill)
                canvas.drawCircle(cx - r * 0.52f, cy + r * 0.42f, r * 0.19f, fill)
                canvas.drawCircle(cx + r * 0.52f, cy + r * 0.42f, r * 0.19f, fill)
                if (type == VehicleType.EV) {
                    val bolt = Path().apply {
                        moveTo(cx + r * 0.08f, cy - r * 0.40f)
                        lineTo(cx - r * 0.14f, cy + r * 0.04f)
                        lineTo(cx + r * 0.04f, cy + r * 0.04f)
                        lineTo(cx - r * 0.08f, cy + r * 0.32f)
                    }
                    val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = 0xFF34D399.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = size * 0.08f
                        strokeCap = Paint.Cap.ROUND
                    }
                    canvas.drawPath(bolt, boltPaint)
                }
            }
        }
    }

    private fun fitTextSize(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f) return text
        while (paint.measureText(text) > maxWidth && paint.textSize > 10f) {
            paint.textSize *= 0.93f
        }
        if (paint.measureText(text) <= maxWidth) return text
        var truncated = text
        while (truncated.length > 3 && paint.measureText("$truncated…") > maxWidth) {
            truncated = truncated.dropLast(1)
        }
        return "$truncated…"
    }
}

/**
 * Live WYSIWYG Compose preview using the exact same Android Canvas renderer as PDF/PNG export.
 */
@Composable
fun StyledStickerPreview(
    sticker: VehicleSticker,
    style: StickerStyleConfig,
    baseUrl: String,
    aspectRatio: Float = 0.72f,
    modifier: Modifier = Modifier
) {
    val payload = remember(
        sticker.stickerId,
        sticker.ownerDisplayName,
        sticker.phoneE164,
        sticker.plateText,
        sticker.note,
        style.useOfflineVCard,
        style.plateDisplayMode,
        baseUrl
    ) {
        StyledQrRenderer.resolveQrPayload(sticker, style, baseUrl)
    }
    val matrix = remember(payload) {
        StyledQrRenderer.generateMatrix(payload, StyledQrRenderer.MIN_QUIET_ZONE_MODULES)
    }

    ComposeCanvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
    ) {
        val rect = RectF(0f, 0f, size.width, size.height)
        StyledQrRenderer.drawStickerCard(
            canvas = drawContext.canvas.nativeCanvas,
            bounds = rect,
            sticker = sticker,
            style = style,
            baseUrl = baseUrl,
            precomputedMatrix = matrix
        )
    }
}
