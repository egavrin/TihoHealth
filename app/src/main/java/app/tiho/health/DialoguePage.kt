package app.tiho.health

import android.app.Dialog
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*

/** A single foreground window for recording, review and the existing conversation. */
internal class DialoguePage(private val a: MainActivity, onClose: () -> Unit) :
    Dialog(a, R.style.Tiho) {
    private val root = a.column().apply { setBackgroundColor(Paper.page) }
    private val toolbar = a.row()
    private val foot = a.column()
    private val body =
        ScrollView(a).apply {
            isFillViewport = true
            clipToPadding = false
        }
    private val sheet = a.column().apply { setPadding(a.dp(22), a.dp(8), a.dp(22), a.dp(20)) }
    private var editing: (() -> Unit)? = null
    private var imeShown = false

    init {
        setContentView(root)
        setCanceledOnTouchOutside(false)
        a.applyBars(root) { visible ->
            imeShown = visible
            if (visible) editing?.invoke()
        }
        body.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (imeShown && bottom != oldBottom) editing?.invoke()
        }
        toolbar.setPadding(a.dp(6), a.dp(4), a.dp(12), a.dp(4))
        root.addView(toolbar)
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        body.addView(sheet)
        root.addView(foot)
        setOnDismissListener { onClose() }
    }

    fun display(title: String, content: View, more: (() -> Unit)? = null, footer: View? = null) {
        foot.removeAllViews()
        if (footer != null) {
            a.rule(foot, 1, 9)
            foot.setPadding(a.dp(14), 0, a.dp(14), a.dp(9))
            foot.addView(footer)
        }
        foot.visibility = if (footer != null) View.VISIBLE else View.GONE
        editing = null
        toolbar.removeAllViews()
        toolbar.addView(a.iconAction(a.getString(R.string.back), R.drawable.ic_return) { dismiss() })
        toolbar.addView(a.heading(title, 25f), LinearLayout.LayoutParams(0, -2, 1f))
        if (more != null) toolbar.addView(a.iconAction(a.getString(R.string.skills), R.drawable.ic_dots, more))
        sheet.removeAllViews()
        sheet.addView(content, LinearLayout.LayoutParams(-1, -2, 1f))
        if (!isShowing) {
            show()
            window?.setLayout(-1, -1)
        }
        body.scrollTo(0, 0)
        body.requestApplyInsets()
    }

    /** Scroll just enough to expose both the edited line and its next action above the IME. */
    fun followEditor(box: EditText, buttons: View, hint: View) {
        fun reveal() {
            if (!imeShown || !box.isFocused) return
            body.post {
                if (!box.isAttachedToWindow || !box.isFocused || !imeShown) return@post
                fun bottomOf(view: View): Int {
                    val bounds = android.graphics.Rect()
                    view.getDrawingRect(bounds)
                    body.offsetDescendantRectToMyCoords(view, bounds)
                    return bounds.bottom
                }
                val edge = bottomOf(buttons)
                val caption = bottomOf(hint)
                val target =
                    if (caption - edge + buttons.height + a.dp(100) < body.height) caption else edge
                val offset = target + a.dp(8) - body.height
                if (offset > body.scrollY) body.scrollTo(0, offset)
            }
        }
        editing = ::reveal
        buttons.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, previous ->
            if (bottom != previous) reveal()
        }
        hint.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, previous ->
            if (bottom != previous) reveal()
        }
    }

    fun edit(box: EditText) {
        box.post {
            if (!isShowing || !box.isAttachedToWindow) return@post
            box.requestFocus()
            box.setSelection(box.text.length)
            box.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
        }
    }

    fun recording(
        voice: VoiceDraft,
        title: String,
        stop: () -> Unit,
        titleBar: String = a.getString(R.string.ui_conversation),
        onStopHint: String = a.getString(R.string.ui_only_on_this_device),
        cancel: () -> Unit,
    ) =
        with(a) {
            val recording =
                column().apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(12), 0, dp(10))
                }
            val clock =
                heading("00:00", 64f).apply {
                    typeface = android.graphics.Typeface.SERIF
                    gravity = Gravity.CENTER
                    fontFeatureSettings = "tnum"
                    maxLines = 1
                    setAutoSizeTextTypeUniformWithConfiguration(
                        32,
                        68,
                        2,
                        android.util.TypedValue.COMPLEX_UNIT_SP,
                    )
                }
            val status =
                eyebrow(title).apply {
                    gravity = Gravity.CENTER
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                }
            val primary = column().apply { gravity = Gravity.CENTER }
            primary.addView(status)
            primary.addView(clock, LinearLayout.LayoutParams(-1, dp(112)))
            primary.addView(
                VoiceTrace(a, voice, clock),
                LinearLayout.LayoutParams(-1, dp(106)).apply { topMargin = dp(12) },
            )
            primary.addView(
                text(onStopHint, 16f, Paper.muted).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(18), 0, dp(18))
                }
            )
            val buttons = column().apply { gravity = Gravity.CENTER }
            val finish =
                column().apply {
                    gravity = Gravity.CENTER
                    background = surface(Color.TRANSPARENT, 26)
                    contentDescription = getString(R.string.stop)
                    isFocusable = true
                    setOnClickListener { stop() }
                    setPadding(dp(12), dp(8), dp(12), dp(6))
                    val disc =
                        FrameLayout(a).apply {
                            background = bg(Paper.pine, 46)
                            addView(
                                View(a).apply { background = bg(Color.WHITE, 4) },
                                FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER),
                            )
                        }
                    addView(disc, LinearLayout.LayoutParams(dp(84), dp(84)))
                    addView(
                        heading(getString(R.string.stop), 21f).apply {
                            gravity = Gravity.CENTER
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            isAccessibilityHeading = false
                        }
                    )
                }
            buttons.addView(finish, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            buttons.addView(
                button(getString(R.string.cancel), false, cancel).apply {
                    background = surface(Paper.page, 25, Paper.line)
                    setPadding(dp(30), dp(8), dp(30), dp(8))
                    setTextColor(Paper.ink)
                },
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(22) },
            )
            val panes =
                AdaptiveColumns(a, primary, buttons).apply { gravity = Gravity.CENTER_VERTICAL }
            recording.addView(panes)
            display(titleBar, recording)
            window?.insetsController?.hide(android.view.WindowInsets.Type.ime())
        }
}
