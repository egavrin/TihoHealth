package app.tiho.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.core.graphics.withRotation

/** Small geometric navigation icons, drawn at a real 24dp touch-label scale. */
internal class NavigationIcon
@JvmOverloads
constructor(context: Context, private val icon: Int = 0, color: Int = Paper.pine) : View(context) {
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
                    canvas.withRotation(i * 45f, 12f, 12f) { drawLine(12f, 2f, 12f, 3f, paint) }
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
