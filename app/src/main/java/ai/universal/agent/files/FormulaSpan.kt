package ai.universal.agent.files

import android.graphics.Canvas
import android.graphics.Paint
import android.text.style.ReplacementSpan
import kotlin.math.ceil

/** Boxes have a baseline plus separate ascent and descent, so nested fractions fit the line. */
internal class FormulaSpan(private val expression: Formula) : ReplacementSpan() {
    private class Box(
        val width: Float, val ascent: Float, val descent: Float,
        val draw: (Canvas, Float, Float) -> Unit
    )

    private fun layout(expr: Formula, paint: Paint): Box {
        val em = paint.textSize
        return when (expr) {
            is Formula.Text -> Box(paint.measureText(expr.value), -paint.ascent(), paint.descent()) { c, x, y ->
                c.drawText(expr.value, x, y, paint)
            }
            is Formula.Row -> {
                val boxes = expr.parts.map { layout(it, paint) }
                val width = boxes.fold(0f) { sum, box -> sum + box.width }
                Box(width, boxes.maxOf { it.ascent }, boxes.maxOf { it.descent }) { c, x, y ->
                    var offset = x
                    boxes.forEach { it.draw(c, offset, y); offset += it.width }
                }
            }
            is Formula.Script -> {
                val child = layout(expr.content, Paint(paint).apply { textSize = em * .7f })
                val shift = if (expr.top) -.45f * em else .25f * em
                Box(child.width, child.ascent - shift, child.descent + shift) { c, x, y ->
                    child.draw(c, x, y + shift)
                }
            }
            is Formula.Root -> {
                val child = layout(expr.content, paint)
                val sign = layout(Formula.Text("√"), paint)
                val width = sign.width + child.width
                val height = maxOf(sign.ascent, child.ascent + .08f * em)
                Box(width, height, maxOf(child.descent, sign.descent)) { c, x, y ->
                    sign.draw(c, x, y)
                    child.draw(c, x + sign.width, y)
                    c.drawLine(x + sign.width, y - height, x + width, y - height, paint)
                }
            }
            is Formula.Fraction -> {
                val small = Paint(paint).apply { textSize = em * .8f }
                val num = layout(expr.numerator, small)
                val den = layout(expr.denominator, small)
                val width = maxOf(num.width, den.width) + .25f * em
                val top = num.descent + .36f * em
                val bottom = den.ascent - .14f * em
                Box(width, num.ascent + top, den.descent + bottom) { c, x, y ->
                    num.draw(c, x + (width - num.width) / 2f, y - top)
                    den.draw(c, x + (width - den.width) / 2f, y + bottom)
                    val line = y - .25f * em
                    c.drawLine(x, line, x + width, line, paint)
                }
            }
        }
    }

    private fun box(paint: Paint): Box {
        val p = Paint(paint).apply { strokeWidth = maxOf(1f, textSize * .045f) }
        val result = layout(expression, p)
        val max = 14f * p.textSize
        return if (result.width <= max) result else {
            p.textSize *= max / result.width
            layout(expression, p)
        }
    }

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val box = box(paint)
        if (fm != null) {
            fm.ascent = minOf(fm.ascent, -ceil(box.ascent).toInt())
            fm.descent = maxOf(fm.descent, ceil(box.descent).toInt())
            fm.top = minOf(fm.top, fm.ascent)
            fm.bottom = maxOf(fm.bottom, fm.descent)
        }
        return ceil(box.width).toInt()
    }

    override fun draw(
        canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint
    ) {
        box(paint).draw(canvas, x, y.toFloat())
    }
}
