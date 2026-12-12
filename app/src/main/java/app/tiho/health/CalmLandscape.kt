package app.tiho.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Original procedural artwork: a quiet sun, layered hills and one small tree. */
class CalmLandscape(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.scale(width / 120f, height / 78f)
        paint.color = Color.rgb(222, 168, 121)
        canvas.drawCircle(87f, 20f, 13f, paint)
        paint.color = Color.rgb(179, 204, 176)
        canvas.drawPath(
            Path().apply {
                moveTo(0f, 57f)
                cubicTo(25f, 18f, 46f, 35f, 74f, 46f)
                cubicTo(94f, 53f, 106f, 33f, 120f, 40f)
                lineTo(120f, 78f)
                lineTo(0f, 78f)
                close()
            },
            paint,
        )
        paint.color = Color.rgb(85, 142, 121)
        canvas.drawPath(
            Path().apply {
                moveTo(0f, 70f)
                cubicTo(37f, 40f, 60f, 77f, 120f, 55f)
                lineTo(120f, 78f)
                lineTo(0f, 78f)
                close()
            },
            paint,
        )
        paint.color = Color.rgb(28, 102, 88)
        canvas.drawOval(22f, 24f, 36f, 55f, paint)
        paint.strokeWidth = 2f
        canvas.drawLine(29f, 42f, 29f, 66f, paint)
        canvas.restore()
    }
}

/** Small geometric navigation icons, drawn at a real 24dp touch-label scale. */
class NavigationIcon(context: Context, private val icon: Int, color: Int) : View(context) {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(width / 24f, height / 24f)
        when (icon) {
            0 -> {
                canvas.drawCircle(12f, 12f, 6f, paint)
                for (i in 0..7) {
                    canvas.save()
                    canvas.rotate(i * 45f, 12f, 12f)
                    canvas.drawLine(12f, 2f, 12f, 3f, paint)
                    canvas.restore()
                }
            }
            1 ->
                for (y in listOf(6f, 12f, 18f)) {
                    canvas.drawCircle(4f, y, 1f, paint)
                    canvas.drawLine(9f, y, 20f, y, paint)
                }
            2 -> {
                canvas.drawRoundRect(4f, 5f, 20f, 21f, 3f, 3f, paint)
                canvas.drawLine(8f, 3f, 8f, 7f, paint)
                canvas.drawLine(16f, 3f, 16f, 7f, paint)
                canvas.drawLine(4f, 10f, 20f, 10f, paint)
            }
            else -> {
                canvas.drawLine(3f, 7f, 21f, 7f, paint)
                canvas.drawLine(3f, 17f, 21f, 17f, paint)
                canvas.drawCircle(8f, 7f, 3f, paint)
                canvas.drawCircle(16f, 17f, 3f, paint)
            }
        }
        canvas.restore()
    }
}
