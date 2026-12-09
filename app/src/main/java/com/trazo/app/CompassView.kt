package com.trazo.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/** Brújula: la aguja apunta al norte del mapa. Pistacho cuando el mapa sigue tu dirección. */
class CompassView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private var north = 0f
    private var active = false
    private val d = resources.displayMetrics.density

    private val northPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D9472B") }
    private val southPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9AA392") }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#93C572"); style = Paint.Style.STROKE; strokeWidth = 3f * d
    }
    private val hub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E2A16"); textAlign = Paint.Align.CENTER
        textSize = 9f * resources.displayMetrics.scaledDensity; isFakeBoldText = true
    }

    /** Ángulo en pantalla (grados, horario desde arriba) donde queda el norte. */
    fun setNorth(deg: Float) {
        if (abs(deg - north) > 0.5f) { north = deg; invalidate() }
    }

    fun setActive(on: Boolean) { active = on; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f; val cy = height / 2f
        val r = min(cx, cy)
        if (active) canvas.drawCircle(cx, cy, r - 2.5f * d, ring)

        canvas.save()
        canvas.rotate(north, cx, cy)
        val tip = r * 0.52f; val half = r * 0.17f
        val n = Path().apply { moveTo(cx, cy - tip); lineTo(cx + half, cy); lineTo(cx - half, cy); close() }
        val s = Path().apply { moveTo(cx, cy + tip); lineTo(cx + half, cy); lineTo(cx - half, cy); close() }
        canvas.drawPath(s, southPaint)
        canvas.drawPath(n, northPaint)
        canvas.drawCircle(cx, cy, 2.2f * d, hub)
        canvas.drawText("N", cx, cy - tip - 2f * d, letter)
        canvas.restore()
    }
}
