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
                    "Только в приложении. Проверяю связи на устройстве. Без уведомлений и запросов к ИИ.",
                    "Only inside Tiho. These checks run on your device, with no notifications or AI calls.",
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
        toggle(words("Напоминания по моим планам", "Reminder ideas from my plans"), "followHints")
        content.addView(
            text(
                words(
                    "Если вы пишете о записи к врачу или назначенном тесте. Время и создание напоминания всегда за вами.",
                    "For messages about booking a visit or a test a clinician requested. You choose the time and approve the reminder.",
                ),
                14f,
                Paper.muted,
            )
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

private fun NextSteps.explain(step: NextStep) =
    with(a) {
        if (!valid(step)) {
            staleStep()
            return@with
        }
        val c = column().apply { setPadding(dp(21), dp(6), dp(21), dp(10)) }
        fun row(r: JSONObject) {
            c.addView(action(r.optString("title") + " · " + recordedDate(r)) { detail(r) })
        }
        val message =
            when (step) {
                is NextStep.Brief ->
                    words(
                        "Завтра визит. Вы связали с ним это ожидание и приложили документ. В заметку войдут только эти три источника. Ожидание останется открытым.",
                        "The visit is tomorrow. You linked this waiting item to it and attached a file. Only these three sources go into the brief. The item stays open.",
                    )
                is NextStep.Lunch ->
                    words(
                        "Вы выбрали цель «${priorities.selected.label}». ${step.reason} Сохранится только план.",
                        "Your priority is “${priorities.selected.label}”. ${step.reason} Only a plan will be saved.",
                    )
                is NextStep.FollowUp ->
                    words(
                        "В этой записи есть план. Связанного напоминания в «Тихо» нет. Возможно, вы уже всё сделали.",
                        "You mentioned a plan. There’s no reminder linked to this note in Tiho. You may already have done it.",
                    )
            }
        c.addView(text(message))
        if (step is NextStep.Brief) {
            row(step.visit)
            row(step.waiting)
            c.addView(
                action(step.source.optString("title"), R.drawable.ic_paper) {
                    labs.preview(step.source)
                }
            )
        } else {
            if (
                step is NextStep.FollowUp &&
                    step.source.optString("originalText") != step.source.optString("title")
            )
                c.addView(text(step.source.optString("originalText"), 16f, Paper.muted))
            row(step.source)
        }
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

private fun NextSteps.preview(step: NextStep) =
    with(a) {
        if (!valid(step)) {
            staleStep()
            return@with
        }
        if (step is NextStep.Brief) {
            history.brief(step.visit, attachment = step)
            return@with
        }
        val plan =
            JSONObject()
                .put("sourceId", step.source.getString("id"))
                .put("nextStepId", step.id)
                .put("state", "planned")
                .put("date", LocalDate.now().plusDays(1).toString())
                .put("source", getString(R.string.note_provenance))
        if (step is NextStep.Lunch) {
            plan.put("title", words("Обед · ", "Lunch · ") + step.source.optString("title"))
            editor("routine", plan, step)
        } else if (step is NextStep.FollowUp) {
            plan.put(
                "title",
                if (step.booking) words("Записаться на приём", "Book an appointment")
                else words("Вернуться к назначению врача", "Follow up on the clinician’s request"),
            )
            editor("task", plan, step)
        }
    }

internal fun NextSteps.render(parent: LinearLayout, step: NextStep) =
    with(a) {
        val title: String
        val actionLabel: String
        val context: String
        when (step) {
            is NextStep.Brief -> {
                context =
                    words("Завтра", "Tomorrow") +
                        VisitTime.label(step.visit) +
                        " · " +
                        step.visit.optString("title")
                title =
                    words(
                        "Добавить документ в заметку к визиту?",
                        "Add the document to your visit brief?",
                    )
                actionLabel = words("Подготовить заметку", "Preview brief")
            }
            is NextStep.Lunch -> {
                context = words("К обеду · из моих блюд", "For lunch · from my meals")
                title = words("Запланировать на завтра?", "Plan it for tomorrow?")
                actionLabel = words("Составить план", "Preview plan")
            }
            is NextStep.FollowUp -> {
                context = words("Из записи · ", "From your note · ") + recordedDate(step.source)
                title =
                    if (step.booking)
                        words("Напомнить записаться на приём?", "A reminder to book the visit?")
                    else words("Напомнить о назначении врача?", "A reminder to follow up?")
                actionLabel = words("Выбрать время", "Choose a time")
            }
        }
        parent.addView(text(context, 15f, Paper.pine, true))
        parent.addView(heading(title, 25f))
        parent.addView(
            action(
                step.source.optString("title"),
                when (step) {
                    is NextStep.Brief -> R.drawable.ic_paper
                    is NextStep.Lunch -> R.drawable.ic_diet
                    else -> R.drawable.ic_book
                },
            ) {
                if (!valid(step)) staleStep()
                else if (step is NextStep.Brief) labs.preview(step.source) else detail(step.source)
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
