package app.tiho.health

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*

/** The same type scale, marginal rules and touch affordances on every page. */
internal object Paper {
    val page = Color.rgb(251, 248, 241)
    val ink = Color.rgb(32, 40, 34)
    val muted = Color.rgb(83, 94, 86)
    val pine = Color.rgb(9, 92, 75)
    val faint = Color.rgb(233, 239, 230)
    val sand = Color.rgb(242, 237, 227)
    val line = Color.rgb(208, 205, 193)
    val error = Color.rgb(139, 49, 34)
    val serif: Typeface = Typeface.create("serif", Typeface.BOLD)
}

internal fun MainActivity.heading(value: String, size: Float = 26f) =
    text(value, size, Paper.ink, true).apply {
        typeface = Paper.serif
        isAccessibilityHeading = true
        setLineSpacing(0f, 1f)
        letterSpacing = -.018f
        includeFontPadding = false
        setPadding(0, dp(4), 0, dp(5))
    }

internal fun MainActivity.eyebrow(value: String) =
    text(value.uppercase(java.util.Locale.forLanguageTag("ru")), 12f, Paper.muted, true).apply {
        letterSpacing = .085f
        setPadding(0, dp(5), 0, dp(3))
    }

internal fun MainActivity.rule(parent: LinearLayout, before: Int = 10, after: Int = 10) =
    parent.addView(
        View(this).apply {
            setBackgroundColor(Paper.line)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },
        LinearLayout.LayoutParams(-1, maxOf(1, dp(1))).apply {
            topMargin = dp(before)
            bottomMargin = dp(after)
        },
    )

internal fun MainActivity.landscape() =
    ImageView(this).apply {
        setImageResource(R.drawable.lake)
        adjustViewBounds = true
        scaleType = ImageView.ScaleType.FIT_CENTER
        maxHeight = dp(115)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

internal fun MainActivity.icon(id: Int, tint: Int = Paper.pine, size: Int = 22) =
    requireNotNull(getDrawable(id)).mutate().apply {
        setBounds(0, 0, dp(size), dp(size))
        setTint(tint)
    }

internal fun MainActivity.inkButton(
    b: Button,
    start: Int? = null,
    end: Int? = null,
    tint: Int = Paper.pine,
    size: Int = 21,
): Button =
    b.apply {
        setCompoundDrawablesRelative(
            start?.let { icon(it, tint, size) },
            null,
            end?.let { icon(it, tint, size) },
            null,
        )
        compoundDrawablePadding = dp(10)
    }

internal fun MainActivity.surface(fill: Int, radius: Int = 16, stroke: Int? = null) =
    RippleDrawable(
        ColorStateList.valueOf(Color.argb(42, 84, 136, 109)),
        bg(fill, radius).apply { if (stroke != null) setStroke(maxOf(1, dp(1)), stroke) },
        null,
    )

internal fun MainActivity.action(
    label: String,
    start: Int? = null,
    arrow: Boolean = true,
    click: () -> Unit,
) =
    inkButton(
            button(label, false, click),
            start,
            if (arrow) R.drawable.ic_arrow else null,
            size = 20,
        )
        .apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            background = surface(Color.TRANSPARENT, 12)
            minHeight = dp(51)
            textSize = 16f
            setPadding(dp(2), dp(8), dp(3), dp(8))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }

internal fun MainActivity.iconAction(label: String, image: Int, click: () -> Unit) =
    ImageButton(this).apply {
        contentDescription = label
        setImageDrawable(icon(image, Paper.ink, 24))
        background = surface(Color.TRANSPARENT, 24)
        minimumHeight = dp(48)
        minimumWidth = dp(48)
        setOnClickListener { click() }
    }

internal fun MainActivity.applyBars(root: View, imeVisible: (Boolean) -> Unit = {}) {
    root.setOnApplyWindowInsetsListener { v, i ->
        val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val ime = i.getInsets(WindowInsets.Type.ime()).bottom
        v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime))
        imeVisible(ime > bars.bottom)
        i
    }
}

internal class JournalDock(
    private val a: MainActivity,
    private val page: Int,
    private val navigate: (Int) -> Unit,
) : LinearLayout(a) {
    private val names = resources.getStringArray(R.array.destinations)
    private val capture = a.row()
    private val nav = a.row()
    private val talk = a.button(a.getString(R.string.talk), true) { a.assistant.startVoice() }
    private val write = a.button(a.getString(R.string.write)) { a.assistant.write() }
    private val inputs = arrayOf(write, talk)

    init {
        orientation = VERTICAL
        setBackgroundColor(Paper.page)
        with(a) {
            setPadding(dp(12), dp(6), dp(12), dp(2))
            capture.gravity = Gravity.CENTER
            for ((i, b) in inputs.withIndex()) {
                val isMic = i == 1
                if (!isMic) b.background = surface(Paper.page, 28, Paper.pine)
                else b.background = surface(Paper.pine, 28)
                b.textSize = 16f
                b.minHeight = dp(54)
                b.setPadding(dp(15), dp(8), dp(15), dp(8))
                inkButton(
                    b,
                    if (isMic) R.drawable.ic_talk else R.drawable.ic_write,
                    tint = if (isMic) Color.WHITE else Paper.pine,
                    size = 22,
                )
                capture.addView(
                    b,
                    LayoutParams(0, -2, 1f).apply {
                        marginStart = dp(5)
                        marginEnd = dp(5)
                    },
                )
            }
            addView(capture, LayoutParams(-1, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            rule(this@JournalDock, 10, 3)
            for ((i, name) in names.withIndex()) {
                val tint = if (i == page) Paper.pine else Paper.muted
                val item =
                    column().apply {
                        gravity = Gravity.CENTER
                        contentDescription = name
                        isSelected = page == i
                        minimumHeight = dp(56)
                        background = surface(Color.TRANSPARENT)
                        setOnClickListener { navigate(i) }
                        isFocusable = true
                        addView(NavigationIcon(a, i, tint), LayoutParams(dp(24), dp(24)))
                        addView(
                            text(name, 12f, tint, i == page).apply {
                                gravity = Gravity.CENTER
                                setPadding(0, dp(2), 0, 0)
                                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                            }
                        )
                    }
                nav.addView(item, LayoutParams(0, -2, 1f))
            }
            addView(nav, LayoutParams(-1, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
        }
        update()
    }

    fun update() {
        val clip = a.assistant.hasVoiceDraft()
        talk.setText(if (clip) R.string.draft else R.string.talk)
        talk.contentDescription = a.getString(if (clip) R.string.voice_draft else R.string.talk)
        write.setText(
            if (!clip && a.assistant.hasTextDraft()) R.string.finish_writing else R.string.write
        )
    }

    fun ime(visible: Boolean) {
        nav.visibility = if (visible) GONE else VISIBLE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val scale = resources.configuration.fontScale
        val labels = w >= a.dp(311) * scale
        val iconAndLabel = w >= a.dp(319) * scale
        for (i in 0 until nav.childCount) {
            val item = nav.getChildAt(i) as LinearLayout
            item.getChildAt(1).visibility = if (labels) VISIBLE else GONE
        }
        for ((i, b) in inputs.withIndex()) {
            val iconId = if (i == 0) R.drawable.ic_write else R.drawable.ic_talk
            val size = if (iconAndLabel) 22 else 0
            val current = b.compoundDrawablesRelative[0]?.bounds?.width() ?: 0
            if (current != a.dp(size)) {
                a.inkButton(
                    b,
                    if (iconAndLabel) iconId else null,
                    tint = if (i == 0) Paper.pine else Color.WHITE,
                    size = size,
                )
            }
            val inset = a.dp(if (iconAndLabel) 15 else 5)
            if (b.paddingLeft != inset) b.setPadding(inset, a.dp(8), inset, a.dp(8))
        }
        fun widthFor(limit: Int) =
            if (w > a.dp(limit + 24)) a.dp(limit) else LayoutParams.MATCH_PARENT
        capture.layoutParams.width = widthFor(518)
        nav.layoutParams.width = widthFor(620)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

/** Let full words decide when a row becomes a list, including non-linear Android font scaling. */
internal class ButtonLine(private val a: MainActivity, private val gap: Int = 4) : LinearLayout(a) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val visible = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != GONE }
        val space =
            (width - paddingLeft - paddingRight - a.dp(gap) * (visible.size - 1)) /
                maxOf(1, visible.size)
        val stack =
            visible.size > 1 &&
                visible.filterIsInstance<TextView>().any { child ->
                    val longest =
                        child.text.split(" ", "\n").maxOfOrNull { child.paint.measureText(it) }
                            ?: 0f
                    longest + child.compoundPaddingLeft + child.compoundPaddingRight > space
                }
        val next = if (stack) VERTICAL else HORIZONTAL
        if (orientation != next) orientation = next
        gravity = Gravity.CENTER_VERTICAL
        for ((index, child) in visible.withIndex()) {
            val params = child.layoutParams as LayoutParams
            params.weight = if (stack) 0f else 1f
            params.width = if (stack) LayoutParams.MATCH_PARENT else 0
            params.height = LayoutParams.WRAP_CONTENT
            params.rightMargin = if (!stack && index != visible.lastIndex) a.dp(gap) else 0
            params.bottomMargin = if (stack && index != visible.lastIndex) a.dp(gap) else 0
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
