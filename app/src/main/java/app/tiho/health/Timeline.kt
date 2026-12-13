package app.tiho.health

import android.graphics.Color
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import org.json.JSONObject

/** Keep only view state. Never write a search query to storage or analytics. */
internal class TimelinePosition {
    var query = ""
    private var firstId: String? = null
    private var y = 0
    private var list: ListView? = null

    fun reset() {
        query = ""
        firstId = null
        y = 0
        list = null
    }

    fun toStart() {
        list?.setSelection(0)
    }

    fun capture() {
        list?.let { view ->
            val record = view.getItemAtPosition(view.firstVisiblePosition) as? JSONObject
            firstId = record?.optString("id")
            y = view.getChildAt(0)?.top ?: 0
        }
    }

    fun detach() {
        list = null
    }

    fun bind(view: ListView, rows: List<JSONObject>) {
        list = view
        val index = rows.indexOfFirst { it.optString("id") == firstId }
        if (index >= 0) view.setSelectionFromTop(index, y)
    }

    fun save(out: android.os.Bundle) {
        out.putString("filter", query.take(512))
        out.putString("row", firstId)
        out.putInt("rowY", y)
    }

    fun restore(state: android.os.Bundle) {
        query = state.getString("filter").orEmpty()
        firstId = state.getString("row")
        y = state.getInt("rowY")
    }
}

/**
 * The vertical rule also connects the recycled items. Text, dates and actions stay native views.
 */
internal class RecordTile(private val a: MainActivity) : LinearLayout(a) {
    private val date = a.text("", 13f, Paper.pine, true)
    private val name = a.heading("", 21f).apply {
        isAccessibilityHeading = false
        maxLines = 3
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val note = a.text("", 15f, Paper.ink).apply {
        maxLines = 4
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val origin = a.text("", 13f, Paper.muted)
    private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        background = a.surface(Color.TRANSPARENT, 12)
        setPadding(a.dp(24), a.dp(11), a.dp(6), a.dp(13))
        minimumHeight = a.dp(64)
        isFocusable = true
        addView(date)
        addView(name)
        addView(note)
        addView(origin)
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val x = a.dp(6).toFloat()
        val y = date.top + date.height * .5f
        line.strokeWidth = a.dp(1).toFloat()
        line.color = Paper.line
        canvas.drawLine(x, 0f, x, height.toFloat(), line)
        line.color = Paper.page
        canvas.drawCircle(x, y, a.dp(6).toFloat(), line)
        line.color = Paper.pine
        canvas.drawCircle(x, y, a.dp(3).toFloat(), line)
    }

    fun bind(record: JSONObject): RecordTile {
        val kind = record.optString("kind")
        val type = a.labelFor(record)
        val file = kind=="labSource"
        val summary = if (file) record.optJSONObject("agent") else null
        val storedTitle = record.optString("title")
        // Older rows store just the first 70 UTF-16 units. Let the view fit the original
        // to the available lines instead of displaying a broken word or half an emoji.
        val title = when {
            file -> summary?.optString("title")?.takeIf { it.isNotBlank() } ?: storedTitle
            record.has("originalText") -> JournalContext.text(record).takeIf {
                it.isNotBlank() && it.startsWith(storedTitle)
            } ?: storedTitle
            else -> storedTitle
        }
        date.text = a.recordedDate(record) + "  ·  " + type
        val nutrition = MealNutrition.read(record)
        val amount =
            when {
                kind == "sleep" && record.optDouble("value").isFinite() ->
                    Metric.SLEEP.readable(record.optDouble("value"))
                record.optString("value").isNotBlank() ->
                    "${record.optString("value")} ${record.optString("unit")}".trim()
                else -> ""
            }
        name.text =
            when {
                amount.isBlank() -> title
                title == type -> amount
                else -> "$title · $amount"
            }
        val words = if (file) summary?.optString("detail").orEmpty().ifBlank {
            DocumentQueue.phase(a,record.getString("id")).label(a)
        } else a.visibleNote(record).trim()
        note.text =
            listOfNotNull(
                    nutrition?.description(),
                    words.takeIf { it != title && it.isNotEmpty() &&
                        !(record.has("originalText") && (it.startsWith(title) || title.startsWith(it))) },
                )
                .joinToString("\n")
        note.visibility = if (note.text.isBlank()) GONE else VISIBLE
        val source = when {
            file && summary != null -> record.optString("title")
            nutrition != null -> nutrition.portionDescription()
            record.has("originalText") -> a.getString(R.string.diary)
            record.optString("id").startsWith("hc-") -> "Health Connect"
            record.optString("id").startsWith("calendar-") -> a.words("Календарь","Calendar")
            else -> ""
        }
        val status = a.statusText(record)
        origin.text = listOf(source, status).filter { it.isNotBlank() }.joinToString(" · ")
        origin.visibility = if (origin.text.isBlank()) GONE else VISIBLE
        contentDescription =
            listOf(a.getString(R.string.ui_open_1_s, name.text), date.text, note.text, origin.text)
                .filter { it.isNotBlank() }
                .joinToString(". ")
        setOnClickListener {
            if (record.has("originalText")) a.assistant.revisit(record)
            else a.detail(record)
        }
        return this
    }
}

internal class Timeline(private val a: MainActivity, private val all: List<JSONObject>) :
    BaseAdapter() {
    private var shown = all

    override fun getCount() = shown.size

    override fun getItem(position: Int) = shown[position]

    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup) =
        ((convertView as? RecordTile) ?: RecordTile(a)).bind(getItem(position))

    private val terms =
        listOf("title", "note", "value", "unit", "date", "resultDate", "source", "visitTime")

    fun populate(parent: LinearLayout) =
        with(a) {
            val entries = column()
            val search = row()
            val box =
                EditText(a).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    imeOptions =
                        android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or
                            android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    isSingleLine = true
                    hint = a.getString(R.string.ui_search_entries)
                    contentDescription = hint
                    background = bg(Paper.sand, 16)
                    textSize = 16f
                    setTextColor(Paper.ink)
                    setHintTextColor(Paper.muted)
                    setPadding(dp(14), dp(6), dp(14), dp(6))
                    minHeight = dp(48)
                }
            val clear =
                button("×") {
                        box.text.clear()
                        box.clearFocus()
                        box.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
                    }
                    .apply {
                        contentDescription = a.getString(R.string.ui_clear_search)
                        textSize = 22f
                        visibility = View.GONE
                    }
            search.addView(box, LinearLayout.LayoutParams(0, -2, 1f))
            search.addView(
                clear,
                LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(6) },
            )
            entries.addView(
                search,
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(6)
                    bottomMargin = dp(9)
                },
            )
            val empty =
                text(a.getString(R.string.ui_no_results_try_another_word), 16f).apply {
                    visibility = View.GONE
                }
            entries.addView(empty)
            val list =
                ListView(a).apply {
                    divider = null
                    dividerHeight = 0
                    clipToPadding = false
                    setPadding(0, 0, 0, dp(20))
                    setSelector(android.R.color.transparent)
                    adapter = this@Timeline
                }
            box.setOnEditorActionListener { _, action, _ ->
                if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                    box.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
                    box.clearFocus()
                    true
                } else false
            }
            val queryKeys =
                all.map { it.optString("kind") }.distinct().associateWith { kindLabel(it) }
            box.doAfterTextChanged { text ->
                timelinePosition.query = text.toString()
                val query = text.toString().trim()
                clear.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
                shown =
                    if (query.isBlank()) all
                    else
                        all.filter { r ->
                            queryKeys[r.optString("kind")].orEmpty().contains(query, true) ||
                                a.labelFor(r).contains(query,true) ||
                                r.optString("originalText").contains(query,true) ||
                                r.optString("transcript").contains(query,true) ||
                                r.optString("reply").contains(query,true) ||
                                a.sourceLabel(r).contains(query,true) ||
                                terms.any { key -> r.optString(key).contains(query, true) } ||
                                (r.optString("kind") == "visit" &&
                                    (recordedDate(r).contains(query, true) ||
                                        VisitTime.day(r).contains(query)))
                        }
                empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
                notifyDataSetChanged()
                list.setSelection(0)
            }
            if (timelinePosition.query.isNotEmpty()) box.setText(timelinePosition.query)
            timelinePosition.bind(list, shown)
            entries.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
            val context =
                column().apply {
                    addView(eyebrow(a.getString(R.string.ui_quick_search)))
                    for (label in listOf(a.getString(R.string.ui_sleep), a.getString(R.string.ui_food), a.getString(R.string.ui_appointment), a.getString(R.string.ui_document), a.getString(R.string.ui_next_step))) {
                        addView(
                            action(label) {
                                box.setText(label)
                                box.setSelection(label.length)
                                box.clearFocus()
                                box.windowInsetsController?.hide(
                                    android.view.WindowInsets.Type.ime()
                                )
                            }
                        )
                    }
                    rule(this)
                    addView(action(a.getString(R.string.ui_my_documents), R.drawable.ic_paper) { labs.show() })
                    addView(action(a.getString(R.string.ui_trends), R.drawable.ic_pulse) { Insights.show(a, 7) })
                }
            val secondary = ScrollView(a).apply { addView(context) }
            val panes =
                object : LinearLayout(a) {
                    init {
                        orientation = HORIZONTAL
                        addView(entries, LayoutParams(0, -1, 1.65f))
                        addView(secondary, LayoutParams(0, -1, 1f).apply { leftMargin = dp(30) })
                    }

                    override fun onMeasure(width: Int, height: Int) {
                        secondary.visibility =
                            if (
                                MeasureSpec.getSize(width) >= dp(618) &&
                                    resources.configuration.fontScale <= 1.35f
                            )
                                VISIBLE
                            else GONE
                        super.onMeasure(width, height)
                    }
                }
            parent.addView(panes, LinearLayout.LayoutParams(-1, 0, 1f))
        }
}
