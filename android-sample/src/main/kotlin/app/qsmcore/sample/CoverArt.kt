package app.qsmcore.sample

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/** Three prints drawn at display resolution, shared by the player and the queue thumbnails. */
class CoverArt(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val bounds = RectF()
    private val palettes = listOf(
        intArrayOf(0xFFFFDBA0.toInt(), 0xFFF35D32.toInt(), 0xFF225144.toInt(), 0xFF13352D.toInt()),
        intArrayOf(0xFFA7DCD8.toInt(), 0xFFFFF5C9.toInt(), 0xFF2D7291.toInt(), 0xFF143857.toInt()),
        intArrayOf(0xFF39305A.toInt(), 0xFFFFD6AE.toInt(), 0xFF965872.toInt(), 0xFF221D3E.toInt()),
    )
    var piece = 0
        set(value) {
            if (value != field) {
                field = value
                invalidate()
            }
        }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val colors = palettes[piece % palettes.size]
        val radius = minOf(16 * resources.displayMetrics.density, h * .14f)
        bounds.set(0f, 0f, w, h)
        path.reset()
        path.addRoundRect(bounds, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)
        canvas.drawColor(colors[0])
        pen.style = Paint.Style.FILL
        pen.color = colors[1]
        val x = if (piece == 1) .33f else .66f
        canvas.drawCircle(x * w, h * .39f, h * if (piece == 2) .18f else .305f, pen)

        // Contour lines follow the shape of each ridge.
        for (layer in 0..1) {
            val count = if (layer == 0) 12 else 10
            for (line in 0..count) {
                val depth = line.toDouble() / count
                path.reset()
                for (step in 0..100) {
                    val t = step / 100.0
                    val phase = (t * 2 + piece * .31 + layer * .74 + depth * .1) * PI
                    val wave = sin(phase) * .12 + sin(phase * 2.1 + 2) * .035
                    val y = (.53 + layer * .20 + depth * .36 - wave) * h
                    if (step == 0) path.moveTo(0f, y.toFloat()) else path.lineTo((w * t).toFloat(), y.toFloat())
                }
                if (line == 0) {
                    path.lineTo(w, h)
                    path.lineTo(0f, h)
                    path.close()
                    pen.style = Paint.Style.FILL
                    pen.color = colors[layer + 2]
                } else {
                    pen.style = Paint.Style.STROKE
                    pen.color = colors[0]
                    pen.alpha = if (layer == 0) 139 else 86
                    pen.strokeWidth = maxOf(1f, h * .0038f)
                }
                canvas.drawPath(path, pen)
            }
        }
        canvas.restore()
    }
}
