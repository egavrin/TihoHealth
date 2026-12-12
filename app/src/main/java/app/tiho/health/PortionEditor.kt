package app.tiho.health

import android.graphics.Color
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import org.json.JSONObject

/** Optional, local portion controls shared by meal review and manual editing. */
internal class PortionEditor(
    private val a: MainActivity,
    parent: LinearLayout,
    record: JSONObject?,
    draft: Boolean = false,
) {
    private val original = MealNutrition.read(record, draft)
    private var percent = original?.percent ?: 100
    private val fields = linkedMapOf<Nutrient, EditText>()
    private val choices = linkedMapOf<Int, Button>()
    private val teal = Color.rgb(28, 102, 88)
    private val muted = Color.rgb(77, 99, 92)
    private val surface = Color.rgb(235, 242, 232)
    private val box = a.column()
    private val summary = a.text("", 18f, teal, true)
    private val caption = a.text("", 12f, muted)
    private val edit = a.column().apply { visibility = View.GONE }
    private val toggle = a.button("") { toggleFields() }

    init {
        val pad = a.dp(12)
        box.setPadding(pad, a.dp(8), pad, pad)
        box.background = a.bg(surface, 16)
        box.addView(summary)
        box.addView(caption)
        val picks = a.row()
        MealNutrition.portions.forEach { (value, label) ->
            val choice =
                a.button(label) {
                        percent = value
                        redraw()
                    }
                    .apply {
                        textSize = 17f
                        contentDescription =
                            when (value) {
                                25 -> "Четверть порции"
                                50 -> "Половина порции"
                                200 -> "Две порции"
                                else -> "Одна порция"
                            }
                    }
            choices[value] = choice
            picks.addView(
                choice,
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (value != 25) marginStart = a.dp(5)
                },
            )
        }
        box.addView(picks)
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(6) })
        parent.addView(toggle)
        parent.addView(edit)
        redraw()
    }

    private fun toggleFields() {
        if (fields.isEmpty()) {
            edit.addView(
                a.text(
                    "На одну полную порцию. Введите число или диапазон, например 180–220. Пустое поле пропустим.",
                    13f,
                    muted,
                )
            )
            Nutrient.entries.chunked(2).forEach { pair ->
                val row = a.row()
                pair.forEachIndexed { index, n ->
                    val area = a.column()
                    row.addView(
                        area,
                        LinearLayout.LayoutParams(0, -2, 1f).apply {
                            if (index > 0) marginStart = a.dp(10)
                        },
                    )
                    val field =
                        a.input(
                            area,
                            n.title + " · " + n.unit,
                            original?.base?.get(n)?.text().orEmpty(),
                        )
                    field.inputType =
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    field.isSingleLine = true
                    field.imeOptions =
                        android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    field.setText(original?.base?.get(n)?.text().orEmpty())
                    field.contentDescription = n.title + " · " + n.unit
                    field.hint = "—"
                    fields[n] = field
                }
                edit.addView(row)
            }
            fields.values.forEach { field ->
                val normal = field.textColors
                field.doAfterTextChanged {
                    field.setTextColor(normal)
                    redraw()
                }
            }
            edit.addView(
                a.button("Убрать все числа") {
                    fields.values.forEach { it.text.clear() }
                    percent = 100
                    redraw()
                }
            )
        }
        edit.visibility = if (edit.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        redraw()
    }

    private fun value(validate: Boolean): MealNutrition? {
        val amounts =
            if (fields.isEmpty()) original?.base.orEmpty()
            else
                buildMap {
                    for ((n, field) in fields) {
                        val raw = field.text.toString().trim()
                        if (raw.isEmpty()) continue
                        val amount = Amount.parse(raw)
                        if (amount == null && validate) {
                            edit.visibility = View.VISIBLE
                            val msg = "Проверьте поле «${n.title}». Например, 10 или 10–15"
                            field.setTextColor(Color.rgb(156, 55, 34))
                            field.requestFocus()
                            throw IllegalArgumentException(msg)
                        }
                        if (amount != null) put(n, amount)
                    }
                }
        if (amounts.isEmpty()) return null
        val source =
            when {
                amounts == original?.base -> original.source
                original != null && original.source != "manual" -> "adjusted"
                else -> "manual"
            }
        return MealNutrition(amounts, percent, source)
    }

    private fun redraw() {
        val current = value(false)
        val invalid =
            fields.values.any { it.text.isNotBlank() && Amount.parse(it.text.toString()) == null }
        toggle.text =
            when {
                edit.visibility == View.VISIBLE -> "Скрыть поля"
                invalid -> "Проверить значения"
                current == null -> "＋ Калории и БЖУ по желанию"
                else -> "Исправить значения"
            }
        box.visibility = if (current == null) View.GONE else View.VISIBLE
        if (current == null) return
        summary.text = current.description()
        caption.text =
            current.sourceText +
                " · " +
                if (percent == 200) "2 порции"
                else if (percent == 100) "1 порция" else current.portion + " порции"
        for ((value, button) in choices) {
            val selected = value == percent
            button.isSelected = selected
            button.background = a.bg(if (selected) teal else Color.WHITE, 13)
            button.setTextColor(if (selected) Color.WHITE else teal)
        }
    }

    fun saveTo(record: JSONObject) {
        val result = value(true)
        if (result == null) record.remove("nutrition") else record.put("nutrition", result.json())
        if (record.has("photoOnly") || MealNutrition.unreviewed(record))
            record.put("photoOnly", false)
    }
}
