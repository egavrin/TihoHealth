package app.tiho.health

import android.graphics.Color
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import java.util.Locale
import org.json.JSONObject

/** A single card design for care lists and recycled rows of the complete diary. */
internal class RecordTile(private val a: MainActivity) : LinearLayout(a) {
    private val teal = Color.rgb(28, 102, 88)
    private val muted = Color.rgb(84, 108, 98)
    private val date = a.text("", 11f, teal, true)
    private val name = a.text("", 20f, bold = true)
    private val amount = a.text("", 20f)
    private val note = a.text("", 14f, muted)
    private val origin = a.text("", 12f, muted)
    private val container =
        a.card(this) {
            addView(date)
            addView(this@RecordTile.name)
            addView(amount)
            addView(this@RecordTile.note)
            addView(this@RecordTile.origin)
        }

    init {
        orientation = VERTICAL
    }

    fun bind(record: JSONObject): RecordTile {
        date.text =
            a.kindLabel(record.optString("kind")).uppercase(Locale.forLanguageTag("ru")) +
                "  ·  " +
                a.recordedDate(record)
        name.text = record.optString("title")
        val value = record.optString("value")
        val nutrition = MealNutrition.read(record)
        amount.text =
            when {
                nutrition != null -> nutrition.description()
                value.isNotBlank() -> "$value ${record.optString("unit")}"
                else -> ""
            }
        amount.textSize = if (nutrition == null) 20f else 16f
        amount.visibility = if (amount.text.isBlank()) GONE else VISIBLE
        note.text = a.visibleNote(record).take(180)
        note.visibility = if (note.text.isBlank()) GONE else VISIBLE
        origin.text =
            (nutrition?.let { it.portionDescription() + " · " + it.sourceText }
                ?: record.optString("source", "Ручная запись")) +
                if (record.has("state")) " · " + a.stateLabel(record.optString("state")) else ""
        container.contentDescription = "Открыть ${name.text}"
        container.setOnClickListener { a.detail(record) }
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
            val search = row()
            val box =
                EditText(a).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    imeOptions =
                        android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or
                            android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    isSingleLine = true
                    hint = "Поиск по записям"
                    contentDescription = hint
                    background = bg(Color.WHITE, 16)
                    textSize = 16f
                    setTextColor(Color.rgb(30, 58, 54))
                    setHintTextColor(Color.rgb(79, 104, 94))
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
                        contentDescription = "Очистить поиск"
                        textSize = 22f
                        visibility = View.GONE
                    }
            search.addView(box, LinearLayout.LayoutParams(0, -2, 1f))
            search.addView(
                clear,
                LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(6) },
            )
            parent.addView(
                search,
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(6)
                    bottomMargin = dp(9)
                },
            )
            val empty =
                text("Ничего не найдено. Попробуйте другое слово.", 16f).apply {
                    visibility = View.GONE
                }
            parent.addView(empty)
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
                val query = text.toString().trim()
                clear.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
                shown =
                    if (query.isBlank()) all
                    else
                        all.filter { r ->
                            queryKeys[r.optString("kind")].orEmpty().contains(query, true) ||
                                terms.any { key -> r.optString(key).contains(query, true) } ||
                                (r.optString("kind") == "visit" &&
                                    (recordedDate(r).contains(query, true) ||
                                        VisitTime.day(r).contains(query)))
                        }
                empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
                notifyDataSetChanged()
                list.setSelection(0)
            }
            parent.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        }
}
