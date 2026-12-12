package app.tiho.health

import android.view.Gravity
import android.widget.LinearLayout

// Android may resize the current window without recreating the activity.
internal class AdaptiveColumns(
    private val a: MainActivity,
    val left: LinearLayout,
    val right: LinearLayout,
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
                MeasureSpec.getSize(widthMeasureSpec) >= a.dp(602) &&
                resources.configuration.fontScale <= 1.35f
        if (expanded != both) {
            expanded = both
            orientation = if (both) HORIZONTAL else VERTICAL
            for (i in 0 until childCount) {
                val params = getChildAt(i).layoutParams as LayoutParams
                params.width = if (both) 0 else LayoutParams.MATCH_PARENT
                params.weight = if (both) 1f else 0f
                params.marginStart = if (both && i > 0) a.dp(12) else 0
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
