package app.tiho.health

import android.content.Context
import android.graphics.Canvas
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

/** Fit the page initially. Tap or pinch to read small print without leaving the review. */
internal class PagePicture(context: Context) : ImageView(context) {
    var onPageSwipe: ((Int) -> Unit)? = null
    private var zoom = 1f
    private var xOffset = 0f
    private var yOffset = 0f
    private var tapX = 0f
    private var tapY = 0f

    init {
        contentDescription = context.getString(R.string.ui_original_tap_to_change_zoom)
        isClickable = true
        adjustViewBounds = true
        scaleType = ScaleType.FIT_CENTER
    }

    private fun clamp() {
        xOffset = xOffset.coerceIn(width * (1f - zoom), 0f)
        yOffset = yOffset.coerceIn(height * (1f - zoom), 0f)
        invalidate()
    }

    private fun resize(next: Float, x: Float, y: Float) {
        val scale = next.coerceIn(1f, 5f)
        xOffset = x - (x - xOffset) * scale / zoom
        yOffset = y - (y - yOffset) * scale / zoom
        zoom = scale
        clamp()
    }

    fun reset() = resize(1f, 0f, 0f)

    private val pinch =
        ScaleGestureDetector(
                context,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(d: ScaleGestureDetector): Boolean {
                        resize(zoom * d.scaleFactor, d.focusX, d.focusY)
                        return true
                    }
                },
            )
            .apply { isQuickScaleEnabled = false }
    private val gestures =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    val move = onPageSwipe ?: return false
                    if (e1 == null || pinch.isInProgress || zoom != 1f) return false
                    val dx = e2.x - e1.x
                    if (
                        kotlin.math.abs(dx) < 48 * resources.displayMetrics.density ||
                            kotlin.math.abs(dx) < kotlin.math.abs(e2.y - e1.y) * 1.4f
                    )
                        return false
                    move(if (dx < 0) 1 else -1)
                    return true
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    tapX = e.x
                    tapY = e.y
                    return performClick()
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    tapX = e.x
                    tapY = e.y
                    return performClick()
                }

                override fun onScroll(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    distanceX: Float,
                    distanceY: Float,
                ): Boolean {
                    if (pinch.isInProgress || zoom == 1f) return false
                    xOffset -= distanceX
                    yOffset -= distanceY
                    clamp()
                    return true
                }
            },
        )

    override fun performClick(): Boolean {
        super.performClick()
        resize(
            if (zoom > 1f) 1f else 2.5f,
            if (tapX > 0) tapX else width / 2f,
            if (tapY > 0) tapY else height / 2f,
        )
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.pointerCount > 1 || zoom > 1f) parent?.requestDisallowInterceptTouchEvent(true)
        pinch.onTouchEvent(event)
        gestures.onTouchEvent(event)
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw > 0 && oldh > 0) {
            xOffset *= w.toFloat() / oldw
            yOffset *= h.toFloat() / oldh
            clamp()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val saved = canvas.save()
        canvas.translate(xOffset, yOffset)
        canvas.scale(zoom, zoom)
        super.onDraw(canvas)
        canvas.restoreToCount(saved)
    }
}
