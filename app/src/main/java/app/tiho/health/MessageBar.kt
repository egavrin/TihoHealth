package app.tiho.health

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import androidx.core.widget.doAfterTextChanged

internal val Context.russian
    get() = resources.configuration.locales[0].language == "ru"

internal fun Context.words(ru: String, en: String) = if (russian) ru else en

/** Value types without a Context follow the Android app locale, including a runtime change. */
internal fun localText(ru: String, en: String) =
    if (java.util.Locale.getDefault().language == "ru") ru else en

/** The same draft and actions belong to the journal dock and the open conversation. */
internal class MessageBar(
    private val a: MainActivity,
    private val inConversation: Boolean = false,
) : LinearLayout(a) {
    private val desk = a.assistant
    private val actions = a.row()
    private val attachLayout = LayoutParams(a.dp(48), a.dp(48))
    private val inlineEditor = LayoutParams(0, -2, 1f)
    private val stackedEditor = LayoutParams(-1, -2)
    private val attach =
        a.iconAction(a.getString(R.string.attach), R.drawable.ic_attach) { desk.attachDocument() }
    private val voice =
        a.iconAction(a.getString(R.string.talk), R.drawable.ic_talk) { desk.startVoice() }
    private val send =
        a.iconAction(a.getString(R.string.send), R.drawable.ic_send) {
            if (isAttachedToWindow && (editor.text.isNotBlank() || desk.hasVoiceDraft())) {
                val approved = questionChoice.visibility == VISIBLE && questionChoice.isChecked
                desk.submit(editor.text.toString(), online = approved)
            }
        }
    val linkedFile =
        a.inkButton(
                a.button("") { desk.detachDocument() },
                R.drawable.ic_paper,
                R.drawable.ic_close,
            )
            .apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                visibility = GONE
            }

    val questionChoice =
        Switch(a).apply {
            visibility = GONE
            minHeight = a.dp(48)
            setPadding(a.dp(11), 0, a.dp(10), 0)
            switchPadding = a.dp(8)
            setTextColor(Paper.pine)
            textSize = 15f
            setOnCheckedChangeListener { _, checked ->
                if (isAttachedToWindow && visibility == VISIBLE) desk.onlineQuestions = checked
            }
        }

    private var binding = false
    private var reviewingVoice = false
    val editor: EditText =
        EditText(a).apply {
            hint = a.getString(R.string.write)
            textSize = 16f
            setTextColor(Paper.ink)
            setHintTextColor(Paper.muted)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            minHeight = a.dp(50)
            maxLines = if (inConversation) 5 else 3
            background = null
            setPadding(a.dp(5), a.dp(8), a.dp(5), a.dp(8))
            inputType =
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions =
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
            doAfterTextChanged {
                if (!binding && isAttachedToWindow) desk.editDraft(it.toString())
                updateButtons()
            }
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4))
        background = a.surface(Color.WHITE, 27, Paper.line)
        addView(attach, attachLayout)
        addView(editor, inlineEditor)
        actions.addView(voice, LayoutParams(a.dp(48), a.dp(48)))
        actions.addView(send, LayoutParams(a.dp(48), a.dp(48)))
        addView(actions, LayoutParams(-2, -2))
        refresh()
    }

    fun refresh() {
        val file = desk.attachmentTitle()
        linkedFile.apply {
            visibility = if (file == null) GONE else VISIBLE
            text = file
            contentDescription =
                a.words("Отвязать документ от вопроса", "Remove document from question") +
                    " · " +
                    file.orEmpty()
        }
        val value = desk.draftText()
        if (editor.text.toString() != value) {
            binding = true
            editor.setText(value)
            editor.setSelection(value.length)
            binding = false
        }
        updateButtons()
    }

    private var painted: Pair<Boolean, Boolean>? = null

    private fun updateButtons() {
        val audio = desk.hasVoiceDraft()
        val scope = desk.questionScope(editor.text.toString())
        questionChoice.apply {
            if (scope == null) visibility = GONE
            else {
                text = scope
                isChecked = desk.onlineQuestions
                visibility = VISIBLE
            }
        }
        val ready = audio || editor.text.isNotBlank()
        if (painted == (ready to audio)) return
        painted = ready to audio
        voice.contentDescription = a.getString(if (audio) R.string.voice_draft else R.string.talk)
        voice.setImageDrawable(
            a.icon(
                if (audio) R.drawable.ic_play else R.drawable.ic_talk,
                if (ready) Paper.pine else Color.WHITE,
                23,
            )
        )
        voice.background = a.surface(if (ready) Color.TRANSPARENT else Paper.pine, 24)
        send.background = a.surface(if (ready) Paper.pine else Color.TRANSPARENT, 24)
        send.setImageDrawable(
            a.icon(R.drawable.ic_send, if (ready) Color.WHITE else Paper.muted, 24)
        )
        send.isEnabled = ready
        send.alpha = if (ready) 1f else .55f
    }

    fun showTranscript(parent: LinearLayout, close: () -> Unit) {
        reviewingVoice = true
        removeAllViews()
        background = null
        setPadding(0, 0, 0, 0)
        editor.hint = a.words("Можно добавить текст", "Add text if you like")
        editor.setPadding(a.dp(15), a.dp(12), a.dp(15), a.dp(12))
        editor.background = a.surface(Paper.sand, 17, Paper.line)
        editor.textSize = 19f
        editor.minLines = 3
        editor.maxLines = 6
        editor.gravity = Gravity.TOP or Gravity.START
        parent.addView(editor, LayoutParams(-1, -2))
        val line = ButtonLine(a)
        line.addView(
            a.button(a.words("В черновики", "Keep draft"), false, close),
            LayoutParams(0, -2, 1f),
        )
        line.addView(
            a.inkButton(
                a.button(a.getString(R.string.send), true) { send.performClick() },
                R.drawable.ic_send,
            ),
            LayoutParams(0, -2, 1f),
        )
        addView(line, LayoutParams(-1, -2))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (reviewingVoice) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val large = width < a.dp(328) || resources.configuration.fontScale > 1.32f
        val target = if (large) VERTICAL else HORIZONTAL
        if (orientation != target) {
            orientation = target
            gravity = if (large) Gravity.END else Gravity.CENTER_VERTICAL
            removeView(attach)
            actions.removeView(attach)
            if (large) {
                actions.addView(attach, 0, attachLayout)
                editor.layoutParams = stackedEditor
                editor.setPadding(a.dp(12), a.dp(5), a.dp(12), a.dp(3))
                editor.maxLines = 2
            } else {
                addView(attach, 0, attachLayout)
                editor.layoutParams = inlineEditor
                editor.setPadding(a.dp(5), a.dp(8), a.dp(5), a.dp(8))
                editor.maxLines = if (inConversation) 5 else 3
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
