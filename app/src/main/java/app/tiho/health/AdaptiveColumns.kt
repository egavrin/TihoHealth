package app.tiho.health

import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.isNotEmpty

// Android may resize the current window without recreating the activity.
internal class AdaptiveColumns(
    private val a: MainActivity,
    val left: LinearLayout,
    val right: LinearLayout,
    private val minWidthDp: Int = 602,
    private val maxScale: Float = 1.35f,
    private val firstOnlyWhenCompact: Boolean = false,
    private val divided: Boolean = false,
    private val pictureWhenWide: Boolean = false,
    private val followUp: View? = null,
    private val wideOnly: View? = null,
) : LinearLayout(a) {
    private var expanded: Boolean? = null
    private val rule =
        Paint().apply {
            color = Paper.line
            strokeWidth = a.dp(1).toFloat()
        }
    private val picture = if (pictureWhenWide && right.isNotEmpty()) a.landscape() else null

    init {
        gravity = Gravity.TOP
        if (picture != null)
            right.addView(picture, 0, LayoutParams(-1, -2).apply { bottomMargin = a.dp(14) })
        addView(left, LayoutParams(-1, -2))
        if (right.isNotEmpty()) addView(right, LayoutParams(-1, -2))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val both =
            childCount == 2 &&
                MeasureSpec.getSize(widthMeasureSpec) >= a.dp(minWidthDp) &&
                resources.configuration.fontScale <= maxScale
        if (expanded != both) {
            expanded = both
            picture?.visibility = if (both) VISIBLE else GONE
            wideOnly?.visibility = if (both) VISIBLE else GONE
            // In a single column the chart and its sources belong immediately after the reply.
            followUp?.let { footer ->
                (footer.parent as? LinearLayout)?.removeView(footer)
                (if (both) left else right).addView(footer)
            }
            orientation = if (both) HORIZONTAL else VERTICAL
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (i > 0 && firstOnlyWhenCompact) child.visibility = if (both) VISIBLE else GONE
                val params = child.layoutParams as LayoutParams
                params.width = if (both) 0 else LayoutParams.MATCH_PARENT
                params.weight = if (both) 1f else 0f
                val gap = if (!both) 0 else a.dp(if (divided) 20 else 7)
                params.leftMargin = if (i == 1) gap else 0
                params.rightMargin = if (i == 0) gap else 0
                params.topMargin = if (!both && i > 0) a.dp(8) else 0
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (divided && expanded == true)
            canvas.drawLine(width / 2f, 0f, width / 2f, height.toFloat(), rule)
    }
}
