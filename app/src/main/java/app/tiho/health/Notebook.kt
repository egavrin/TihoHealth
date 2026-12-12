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
    private val capture = MessageBar(a)
    private val nav = a.row()
    private val labels=mutableListOf<TextView>()
    private val needed=IntArray(names.size)
    private val normalSize=android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_SP,12f,resources.displayMetrics)

    init {
        orientation = VERTICAL
        setBackgroundColor(Paper.page)
        with(a) {
            setPadding(dp(13), dp(6), dp(13), dp(2))
            addView(capture.linkedFile,LayoutParams(-1,-2))
            addView(capture.questionChoice,LayoutParams(-1,-2))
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
                                labels.add(this)
                                needed[i]=maxOf(dp(48),kotlin.math.ceil(paint.measureText(name)).toInt()+dp(8))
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

    fun update() = capture.refresh()

    fun ime(visible: Boolean) {
        nav.visibility = if (visible) GONE else VISIBLE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        // Keep destination names visible. At large font sizes give longer words more space
        // before fitting type. The four touch targets retain at least 48 dp on supported widths.
        val available=minOf(w-paddingLeft-paddingRight,a.dp(620))
        val uniform=needed.max()*names.size<=available
        val fit=(available.toFloat()/needed.sum()).coerceIn(0f,1f)
        val size=(normalSize*fit).coerceAtLeast(a.dp(12).toFloat())
        for (i in labels.indices) {
            val item=nav.getChildAt(i)
            item.layoutParams.width=if(uniform) 0 else (needed[i]*fit).toInt()
            if(labels[i].textSize!=size) labels[i].setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size)
        }
        fun widthFor(limit: Int) =
            if (w > a.dp(limit + 24)) a.dp(limit) else LayoutParams.MATCH_PARENT
        for (control in listOf(capture,capture.linkedFile,capture.questionChoice)) {
            (control.layoutParams as LayoutParams).apply {
                width = widthFor(710)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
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

/** Full-height, keyboard-aware reading surface for documents and original pages. */
internal fun MainActivity.reader(title: String, content: View): android.app.Dialog {
    val page = android.app.Dialog(this, R.style.Tiho)
    val root = column().apply { setBackgroundColor(Paper.page) }
    val top = row().apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6),dp(4),dp(16),dp(6))
        addView(iconAction(getString(R.string.back), R.drawable.ic_return) { page.dismiss() })
        addView(heading(title,26f),LinearLayout.LayoutParams(0,-2,1f))
    }
    root.addView(top)
    root.addView(content,LinearLayout.LayoutParams(-1,0,1f))
    applyBars(root)
    page.setContentView(root)
    page.setCanceledOnTouchOutside(false)
    return page
}
