package com.barq.speedmeter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import kotlin.math.max

/**
 * Custom zero-dependency real-time dual-line sparkline chart (Download + Upload).
 */
class SpeedGraphView(context: Context) : View(context) {

    private var rxSamples = LongArray(SpeedMonitorService.HISTORY_SIZE)
    private var txSamples = LongArray(SpeedMonitorService.HISTORY_SIZE)
    private var unitMode: Int = BarqPrefs.UNIT_BYTES

    private val density = resources.displayMetrics.density

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E293B")
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }

    private val rxLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        strokeWidth = 2.5f * density
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val txLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FACC15")
        strokeWidth = 2.0f * density
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val rxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textSize = 10.5f * density
    }

    private val rxPath = Path()
    private val rxFillPath = Path()
    private val txPath = Path()

    fun updateSamples(rx: LongArray, tx: LongArray, currentUnitMode: Int) {
        rxSamples = rx
        txSamples = tx
        unitMode = currentUnitMode
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            rxFillPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                Color.parseColor("#4438BDF8"),
                Color.parseColor("#0038BDF8"),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padTop = 18f * density
        val padBottom = 10f * density
        val padHorizontal = 6f * density
        val chartH = (h - padTop - padBottom).coerceAtLeast(10f)
        val chartW = (w - padHorizontal * 2f).coerceAtLeast(10f)

        // Subtle horizontal grid lines
        for (i in 0..2) {
            val gy = padTop + (chartH * i / 2f)
            canvas.drawLine(padHorizontal, gy, w - padHorizontal, gy, gridPaint)
        }

        // Compute dynamic scale ceiling (at least 32 KB/s so idle noise stays flat)
        var maxVal = 32L * 1024L
        for (v in rxSamples) maxVal = max(maxVal, v)
        for (v in txSamples) maxVal = max(maxVal, v)
        val scaleMax = (maxVal * 1.15f).coerceAtLeast(1f)

        val count = rxSamples.size
        if (count < 2) return
        val stepX = chartW / (count - 1).toFloat()

        rxPath.reset()
        rxFillPath.reset()
        txPath.reset()

        for (i in 0 until count) {
            // Draw left-to-right chronological
            val x = padHorizontal + i * stepX
            val rxRatio = (rxSamples[i].toFloat() / scaleMax).coerceIn(0f, 1f)
            val txRatio = (txSamples[i].toFloat() / scaleMax).coerceIn(0f, 1f)

            val ry = padTop + chartH * (1f - rxRatio)
            val ty = padTop + chartH * (1f - txRatio)

            if (i == 0) {
                rxPath.moveTo(x, ry)
                rxFillPath.moveTo(x, padTop + chartH)
                rxFillPath.lineTo(x, ry)
                txPath.moveTo(x, ty)
            } else {
                rxPath.lineTo(x, ry)
                rxFillPath.lineTo(x, ry)
                txPath.lineTo(x, ty)
            }
        }

        rxFillPath.lineTo(padHorizontal + chartW, padTop + chartH)
        rxFillPath.close()

        canvas.drawPath(rxFillPath, rxFillPaint)
        canvas.drawPath(txPath, txLinePaint)
        canvas.drawPath(rxPath, rxLinePaint)

        // Draw ceiling scale label at top-left
        val ceilingText = SpeedFormatter.formatSpeed(maxVal, unitMode).fullText
        canvas.drawText("السقف: $ceilingText", padHorizontal + 4f * density, 13f * density, labelPaint)
    }
}
