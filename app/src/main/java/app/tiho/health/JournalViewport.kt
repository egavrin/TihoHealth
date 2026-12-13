package app.tiho.health

import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.doOnPreDraw

/** A scroll offset is only meaningful at one width. Retain the first visible message
 * and its position while Android measures the new rows, chart labels and PDF preview. */
internal class JournalViewport(
    private val scroll: ScrollView,
    private val body: LinearLayout,
    private val margin: Int,
    selected: String?,
    followEnd: Boolean,
    initialOffset: Int,
    private val onFollowChanged: (Boolean) -> Unit,
) {
    private var message = selected
    private var inset = -margin
    private var fallback = initialOffset
    private var follow = followEnd && (selected == null || lastMessage() == selected)
    private var pending = false

    init {
        scroll.setOnScrollChangeListener { _, _, _, _, _ ->
            if (!pending && !scroll.isInLayout && !scroll.isLayoutRequested) remember()
        }
        val changed = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> restore() }
        scroll.addOnLayoutChangeListener(changed)
        body.addOnLayoutChangeListener(changed)
        restore()
    }

    fun reflow(render: (String?) -> Unit) {
        // A single resize can dispatch several configuration changes before drawing.
        // Never replace the bookmark with the coordinates of an unmeasured row.
        restore()
        body.removeAllViews()
        render(if (follow) null else message)
    }

    private fun lastMessage() = body.getChildAt(body.childCount - 1)?.tag as? String

    private fun remember() {
        fallback = scroll.scrollY
        follow = fallback + scroll.height >= body.height - 3 * margin
        val anchor = if (follow) null else (0 until body.childCount).asSequence()
            .map(body::getChildAt)
            .firstOrNull { it.tag is String && it.bottom > fallback + 3 * margin }
        message = anchor?.tag as? String
        inset = fallback - (anchor?.top ?: 0)
        onFollowChanged(follow)
    }

    private fun restore() {
        if (pending) return
        pending = true
        scroll.doOnPreDraw {
            val anchor = message?.let { body.findViewWithTag<View>(it) }
            val target = when {
                follow -> body.height
                anchor != null -> anchor.top + inset.coerceAtMost(anchor.height / 2)
                else -> fallback
            }
            scroll.scrollTo(0, target)
            pending = false
            if (!follow && anchor == null) remember() else onFollowChanged(follow)
        }
    }
}
