package com.barq.speedmeter

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.Icon

/**
 * High-contrast monochrome status bar icon renderer.
 * Reuses a single 96x96 ARGB_8888 Bitmap and Canvas to avoid per-second GC allocations.
 */
class SpeedIconRenderer {

    companion object {
        private const val ICON_SIZE = 96
        private const val CENTER_X = ICON_SIZE / 2f
    }

    private val bitmap: Bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
    private val canvas: Canvas = Canvas(bitmap)

    private val boldFace: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = boldFace
        textAlign = Paint.Align.CENTER
        isSubpixelText = true
    }

    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = boldFace
        textAlign = Paint.Align.CENTER
        textSize = 27f
        isSubpixelText = true
    }

    private val dualPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = boldFace
        textAlign = Paint.Align.CENTER
        textSize = 37f
        isSubpixelText = true
    }

    fun renderIcon(
        rxBytesPerSec: Long,
        txBytesPerSec: Long,
        displayMode: Int,
        unitMode: Int
    ): Icon {
        // Clear previous frame to full transparency (Android tints small icons via alpha channel)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        if (displayMode == BarqPrefs.MODE_DUAL) {
            val topLine = SpeedFormatter.formatMiniDualLine("↓", rxBytesPerSec, unitMode)
            val bottomLine = SpeedFormatter.formatMiniDualLine("↑", txBytesPerSec, unitMode)

            dualPaint.textSize = if (topLine.length > 5 || bottomLine.length > 5) 32f else 37f
            canvas.drawText(topLine, CENTER_X, 41f, dualPaint)
            canvas.drawText(bottomLine, CENTER_X, 86f, dualPaint)
        } else {
            val targetSpeed = if (displayMode == BarqPrefs.MODE_DOWNLOAD) {
                rxBytesPerSec
            } else {
                rxBytesPerSec + txBytesPerSec
            }
            val formatted = SpeedFormatter.formatSpeed(targetSpeed, unitMode)

            valuePaint.textSize = when {
                formatted.numberText.length <= 2 -> 56f
                formatted.numberText.length == 3 -> 51f
                else -> 43f
            }

            canvas.drawText(formatted.numberText, CENTER_X, 52f, valuePaint)
            canvas.drawText(formatted.unitText, CENTER_X, 88f, unitPaint)
        }

        return Icon.createWithBitmap(bitmap)
    }
}
