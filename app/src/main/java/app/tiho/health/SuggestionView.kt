package app.tiho.health

import android.app.AlertDialog
import android.widget.*
import java.time.LocalDate
import org.json.JSONObject

internal fun NextSteps.preferences() =
    with(a) {
        val content = column().apply { setPadding(dp(21), dp(6), dp(21), dp(10)) }
        content.addView(
            text(
                words(
                    "Пауза скрывает подсказки. Записи и ответы на ваши вопросы по-прежнему доступны.",
                    "Pausing hides suggestions. Your notes and answers are still available.",
                ),
                15f,
                Paper.muted,
            )
        )
        fun toggle(label: String, key: String) {
            content.addView(
                Switch(a).apply {
                    text = label
                    isChecked = this@preferences.prefs.getBoolean(key, false)
                    textSize = 16f
                    setTextColor(Paper.ink)
                    minHeight = dp(58)
                    switchPadding = dp(12)
                    setOnCheckedChangeListener { _, on ->
                        this@preferences.prefs.edit().putBoolean(key, on).apply()
                        refresh()
                    }
                }
            )
        }
        toggle(
            words("Документ к завтрашнему визиту", "Documents for tomorrow’s visit"),
            "visitHints",
        )
        toggle(
            words("Без подсказок с 22:00 до 08:00", "Hide suggestions from 22:00 to 08:00"),
            "quietHints",
        )
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(words("Подсказки на сегодня", "Today suggestions"))
                .setView(ScrollView(a).apply { addView(content) })
                .setPositiveButton(R.string.ui_close, null)
                .create()
        content.addView(
            action(
                if (paused) words("Снять паузу", "Resume suggestions")
                else words("Пауза до завтра", "Pause until tomorrow")
            ) {
                dialog.dismiss()
                if (paused) {
                    this@preferences.prefs.edit().remove("hintsPause").apply()
                    refresh()
                } else pause()
            }
        )
        dialog.show()
        Unit
    }

internal fun MainActivity.staleStep() {
    refresh()
    toast(words("Сведения изменились. Проверьте «Сегодня».", "Things have changed. Check Today."))
}

private fun NextSteps.explain(step: NextStep.Brief) =
    with(a) {
        if (!valid(step)) {
            staleStep()
            return@with
        }
        val c = column().apply { setPadding(dp(21), dp(6), dp(21), dp(10)) }
        fun row(r: JSONObject) {
            c.addView(action(r.optString("title") + " · " + recordedDate(r)) { detail(r) })
        }
        c.addView(text(words(
            "Завтра визит. Вы связали с ним это ожидание и приложили документ. В заметку войдут только эти три источника. Ожидание останется открытым.",
            "The visit is tomorrow. You linked this waiting item to it and attached a file. Only these three sources go into the brief. The item stays open."
        )))
        row(step.visit)
        row(step.waiting)
        c.addView(action(step.source.optString("title"), R.drawable.ic_paper) { labs.preview(step.source) })
        val box =
            AlertDialog.Builder(a)
                .setTitle(words("Почему сейчас", "Why now"))
                .setView(ScrollView(a).apply { addView(c) })
                .setNegativeButton(R.string.ui_close, null)
                .create()
        c.addView(
            action(words("Настроить подсказки", "Manage suggestions")) {
                box.dismiss()
                preferences()
            }
        )
        box.show()
    }

private fun NextSteps.preview(step: NextStep.Brief) =
    with(a) {
        if (!valid(step)) {
            staleStep()
            return@with
        }
        history.brief(step.visit, attachment = step)
    }

internal fun NextSteps.render(parent: LinearLayout, step: NextStep.Brief) =
    with(a) {
        val context = words("Завтра", "Tomorrow") + VisitTime.label(step.visit) + " · " + step.visit.optString("title")
        val title = words("Добавить документ в заметку к визиту?", "Add the document to your visit brief?")
        val actionLabel = words("Подготовить заметку", "Preview brief")
        parent.addView(text(context, 15f, Paper.pine, true))
        parent.addView(heading(title, 25f))
        parent.addView(
            action(
                step.source.optString("title"),
                R.drawable.ic_paper,
            ) {
                if (!valid(step)) staleStep()
                else labs.preview(step.source)
            }
        )
        parent.addView(
            button(actionLabel, true) { preview(step) }
                .apply { background = surface(Paper.pine, 26) }
        )
        val tools = row()
        val why = action(words("Почему сейчас", "Why now"), arrow = false) { explain(step) }
        val dismiss = action(words("Скрыть", "Dismiss"), arrow = false) { hide(step) }
        val pause =
            iconAction(words("Пауза до завтра", "Pause until tomorrow"), R.drawable.ic_clock) {
                pause()
            }
        tools.addView(why, LinearLayout.LayoutParams(0, -2, 1.25f))
        tools.addView(dismiss, LinearLayout.LayoutParams(0, -2, 1f))
        tools.addView(pause, LinearLayout.LayoutParams(dp(48), dp(48)))
        parent.addView(tools)
    }
