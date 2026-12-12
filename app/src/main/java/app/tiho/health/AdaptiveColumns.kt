package app.tiho.health

import android.view.Gravity
import android.widget.LinearLayout

// Android may resize the current window without recreating the activity.
internal class AdaptiveColumns(
    private val a: MainActivity,
    val left: LinearLayout,
    val right: LinearLayout,
    private val minWidthDp: Int = 602,
    private val maxScale: Float = 1.35f,
    private val firstOnlyWhenCompact: Boolean = false,
) : LinearLayout(a) {
    private var expanded: Boolean? = null

    init {
        gravity = Gravity.TOP
        addView(left, LayoutParams(-1, -2))
        if (right.childCount > 0) addView(right, LayoutParams(-1, -2))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val both =
            childCount == 2 &&
                MeasureSpec.getSize(widthMeasureSpec) >= a.dp(minWidthDp) &&
                resources.configuration.fontScale <= maxScale
        if (expanded != both) {
            expanded = both
            orientation = if (both) HORIZONTAL else VERTICAL
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (i > 0 && firstOnlyWhenCompact) child.visibility = if (both) VISIBLE else GONE
                val params = child.layoutParams as LayoutParams
                params.width = if (both) 0 else LayoutParams.MATCH_PARENT
                params.weight = if (both) 1f else 0f
                params.marginStart = if (both && i > 0) a.dp(12) else 0
                params.topMargin = if (!both && i > 0) a.dp(8) else 0
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
