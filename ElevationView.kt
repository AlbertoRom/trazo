package com.rutapistacho.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/** Perfil de altitud con la posición actual marcada. */
class ElevationView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private var xs = DoubleArray(0)
    private var ys = DoubleArray(0)
    private var pos = -1.0
    private val d = resources.displayMetrics.density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6693C572"); style = Paint.Style.FILL
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4F7A2A"); style = Paint.Style.STROKE
        strokeWidth = 2f * d; strokeJoin = Paint.Join.ROUND
    }
    private val cursor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E2A16"); strokeWidth = 1.5f * d
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6B7563"); textSize = 11f * resources.displayMetrics.scaledDensity
    }

    fun setData(dist: DoubleArray, ele: DoubleArray) {
        val px = ArrayList<Double>(); val py = ArrayList<Double>()
        for (i in dist.indices) if (!ele[i].isNaN()) { px.add(dist[i]); py.add(ele[i]) }
        xs = px.toDoubleArray(); ys = py.toDoubleArray(); pos = -1.0
        invalidate()
    }

    fun setPos(meters: Double) { pos = meters; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (xs.size < 2) return
        val padL = 12f * d; val padR = 12f * d; val padT = 18f * d; val padB = 10f * d
        val w = width - padL - padR; val h = height - padT - padB
        val minY = ys.min(); val maxY = ys.max()
        val range = max(maxY - minY, 20.0)
        val maxX = max(xs.last(), 1.0)
        fun sx(x: Double) = (padL + x / maxX * w).toFloat()
        fun sy(y: Double) = (padT + h - (y - minY) / range * h).toFloat()

        val p = Path(); p.moveTo(sx(xs[0]), sy(ys[0]))
        for (i in 1 until xs.size) p.lineTo(sx(xs[i]), sy(ys[i]))
        val area = Path(p)
        area.lineTo(sx(xs.last()), padT + h); area.lineTo(sx(xs[0]), padT + h); area.close()
        canvas.drawPath(area, fill)
        canvas.drawPath(p, line)

        canvas.drawText("${maxY.toInt()} m", padL, 13f * d, label)
        val minTxt = "mín ${minY.toInt()} m"
        canvas.drawText(minTxt, width - padR - label.measureText(minTxt), 13f * d, label)

        if (pos >= 0) {
            var i = 0
            while (i < xs.size - 1 && xs[i + 1] < pos) i++
            val x = sx(pos)
            canvas.drawLine(x, padT - 4f * d, x, padT + h, cursor)
            canvas.drawCircle(x, sy(ys[i]), 4.5f * d, cursor)
        }
    }
}
