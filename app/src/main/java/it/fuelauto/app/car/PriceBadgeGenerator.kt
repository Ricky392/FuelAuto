package it.fuelauto.app.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import java.util.Locale

/**
 * Generates high-contrast rounded pill markers displaying full 3-decimal Italian prices
 * (e.g., "1,719 €") because PlaceMarker labels are limited to 3 characters.
 */
object PriceBadgeGenerator {

    private val CHEAPEST_BG = Color.parseColor("#10B981")
    private val CHEAPEST_TEXT = Color.parseColor("#06281E")
    private val CHEAPEST_BORDER = Color.parseColor("#047857")

    private val DEFAULT_BG = Color.parseColor("#1E293B")
    private val DEFAULT_TEXT = Color.WHITE
    private val DEFAULT_BORDER = Color.parseColor("#94A3B8")

    fun createPriceBadgeIcon(price: Double, isCheapest: Boolean): CarIcon {
        val label = String.format(Locale.ITALY, "%.3f €", price)
        val bitmap = createPillBitmap(label, isCheapest)
        return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
    }

    fun createPillBitmap(label: String, isCheapest: Boolean): Bitmap {
        val textSizePx = 30f
        val horizontalPadding = 20f
        val verticalPadding = 12f
        val borderStroke = 3f

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isCheapest) CHEAPEST_TEXT else DEFAULT_TEXT
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val textWidth = textPaint.measureText(label)
        val fontMetrics = textPaint.fontMetrics
        val textHeight = fontMetrics.descent - fontMetrics.ascent

        val width = (textWidth + horizontalPadding * 2 + borderStroke * 2).toInt().coerceAtLeast(120)
        val height = (textHeight + verticalPadding * 2 + borderStroke * 2).toInt().coerceAtLeast(56)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val rect = RectF(
            borderStroke,
            borderStroke,
            width - borderStroke,
            height - borderStroke
        )
        val cornerRadius = height / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isCheapest) CHEAPEST_BG else DEFAULT_BG
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderStroke
            color = if (isCheapest) CHEAPEST_BORDER else DEFAULT_BORDER
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)

        val textX = width / 2f
        val textY = height / 2f - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(label, textX, textY, textPaint)

        return bitmap
    }
}
