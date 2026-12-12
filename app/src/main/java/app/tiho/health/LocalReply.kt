package app.tiho.health

import android.app.AlertDialog
import android.widget.*
import androidx.core.content.edit
import java.time.LocalDate
import org.json.JSONObject

internal enum class Priority(val label: String, val metric: Metric?) {
    OPEN("Без приоритета", null),
    SLEEP("Сон", Metric.SLEEP),
    WALK("Движение", Metric.STEPS),
    ENERGY("Энергия", Metric.ENERGY),
    MOOD("Самочувствие", Metric.MOOD),
    FOOD("Питание", null),
    CARE("Встречи и результаты", null),
}

/** Local choices never change which facts the provider receives. */
internal class Focus(private val a: MainActivity) {
    private val prefs by lazy { a.getSharedPreferences("assistant", 0) }
    val selected
        get() =
            Priority.entries.firstOrNull { it.name == prefs.getString("priority", null) }
                ?: Priority.OPEN

    val suggest
        get() = prefs.getBoolean("suggestRepeat", false)

    val scope
        get() = prefs.getBoolean("localRecords", true)

    var paused = false
        private set

    fun pauseForNow() {
        paused = true
    }

    fun setSuggestions(on: Boolean) {
        paused = false
        prefs.edit { putBoolean("suggestRepeat", on) }
    }

    data class Repeat(val food: JSONObject, val why: String)

    fun repeatFrom(records: List<JSONObject>, memory: PersonalMemory): Repeat? {
        if (!suggest || !scope || selected != Priority.FOOD || !a.enabled("food") || paused)
            return null
        val meal =
            records
                .asReversed()
                .filter {
                    it.optString("kind") == "meal" &&
                        it.optString("date") <= LocalDate.now().toString() &&
                        !MealNutrition.unreviewed(it)
                }
                .maxByOrNull { it.optString("date") } ?: return null
        val hint =
            memory.localHints().lastOrNull {
                val line = it.lowercase()
                "порци" in line || "готов" in line || "завтрак" in line
            } ?: return null
        if (
            Regex("""(?iu)\b(?:не\b|никогда|хватит|перестал|больше не|отмен)""")
                .containsMatchIn(hint)
        )
            return null
        return Repeat(meal, hint)
    }

    fun pick(changed: () -> Unit) {
        AlertDialog.Builder(a)
            .setTitle("Что сейчас важнее?")
            .setSingleChoiceItems(
                Priority.entries.map { it.label }.toTypedArray(),
                selected.ordinal,
            ) { dialog, index ->
                prefs.edit { putString("priority", Priority.entries[index].name) }
                dialog.dismiss()
                changed()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    fun settings(parent: LinearLayout, reload: () -> Unit) =
        with(a) {
            parent.addView(
                action("Сейчас · " + selected.label, R.drawable.ic_pulse) { pick(reload) }
            )
            fun toggle(name: String, on: Boolean, change: (Boolean) -> Unit) {
                parent.addView(
                    Switch(a).apply {
                        text = name
                        textSize = 16f
                        setTextColor(Paper.ink)
                        minHeight = dp(56)
                        switchPadding = dp(10)
                        isChecked = on
                        setOnCheckedChangeListener { _, value -> change(value) }
                    }
                )
            }
            toggle("Ответы по разделам «Сегодня»", scope) {
                prefs.edit { putBoolean("localRecords", it) }
            }
            parent.addView(
                text(
                    "Только на телефоне, когда вы спрашиваете. Скрытые разделы пропускаем.",
                    14f,
                    Paper.muted,
                )
            )
            toggle("Предлагать знакомые блюда", suggest) { setSuggestions(it) }
            parent.addView(
                text(
                    "На «Сегодня» и в диалоге, когда выбрано питание. Учитываем блюда и ваши подсказки о готовке.",
                    14f,
                    Paper.muted,
                )
            )
        }

    fun series(week: DaySeries): Series? {
        val chosen = selected.metric
        if (chosen != null) return week[chosen].takeIf { it.current.isNotEmpty() }
        return week.populated().firstOrNull()
    }
}

/** An explicit local question is answered from the same daily series used by Today. */
internal class LocalReply(
    private val a: MainActivity,
    private val focus: Focus,
    private val memory: PersonalMemory,
) {
    private val lines = mutableListOf<String>()
    val summary
        get() = lines.joinToString("\n")

    private fun replyLine(value: String, size: Float, color: Int = Paper.ink): TextView {
        lines.add(value)
        return a.text(value, size, color)
    }

    var followUp: LinearLayout? = null
        private set

    private fun showWeek(
        d: DailyContext,
        answer: LinearLayout,
        context: LinearLayout,
        lastOnly: Boolean,
    ) =
        with(a) {
            val metric = if (lastOnly) Metric.SLEEP else focus.selected.metric
            val series = if (lastOnly) d.week[Metric.SLEEP] else focus.series(d.week)
            fun say(s: String) {
                answer.addView(replyLine(s, 18f))
            }
            if (
                !focus.scope ||
                    (metric != null && !enabled(if (metric.score) "mind" else "movement"))
            ) {
                say("Записи не использованы. Это можно изменить в настройках.")
                return@with
            }
            if (lastOnly) {
                val sleep = d.week[Metric.SLEEP]
                val date = sleep.last
                if (date == null) {
                    say(
                        "Пока нет ни одной записи о длительности сна. Не могу сказать, когда вы выспались."
                    )
                    context.addView(action("Отметить сон", R.drawable.ic_sleep) { editor("sleep") })
                    return@with
                }
                val r = sleep.samples.getValue(date)
                say(
                    "Последняя запись · ${dateLabel(date.toString())}, ${Metric.SLEEP.readable(r.value)}. По часам не определить, выспались ли вы."
                )
                val source = d.records.find { it.optString("id") in r.ids }
                if (source != null)
                    context.addView(
                        action("${dateLabel(date.toString())} · ${r.source}", R.drawable.ic_book) {
                            detail(source)
                        }
                    )
            }
            if (series == null || series.current.isEmpty()) {
                if (!lastOnly) {
                    if (metric != null)
                        say(
                            "За неделю нет отметок по теме «${metric.title}». Сравнивать пока нечего."
                        )
                    else if (d.changed.isNotEmpty()) {
                        say("За неделю есть записи, а числовых отметок для сравнения пока нет.")
                        d.changed.take(2).forEach { r ->
                            context.addView(
                                action("${dateLabel(d.changedDay(r))} · ${r.optString("title")}") {
                                    detail(r)
                                }
                            )
                        }
                    } else say("За неделю нет отметок. Пропущенные дни не считаю нулевыми.")
                }
                return@with
            }
            val missing = series.days - series.current.size
            if (!lastOnly) {
                val m = series.metric
                val values = series.current.values.map { it.value }
                val min = m.readable(values.min())
                val max = m.readable(values.max())
                val lead =
                    when {
                        series.enough -> "${m.title} · в среднем ${m.readable(series.average())}."
                        values.size == 1 ->
                            "${m.title} · пока одна отметка. По ней нельзя судить о неделе."
                        min == max -> "Во все отмеченные дни ${m.title.lowercase()} — $max."
                        m == Metric.SLEEP -> "По записям сон длился от $min до $max."
                        else -> "${m.title} · от $min до $max."
                    }
                val comparison =
                    when {
                        series.enough ->
                            " За предыдущую неделю — ${m.readable(series.previousAverage())} (${series.previous.size} из 7)."
                        values.size == 1 -> ""
                        else -> " Для сравнения с прошлой неделей пока мало данных."
                    }
                say(lead + comparison)
                val visit = d.next
                if (visit != null && VisitTime.day(visit) <= d.today.plusDays(7).toString()) {
                    val next = column()
                    followUp = next
                    rule(next, 15, 8)
                    next.addView(eyebrow("К визиту"))
                    next.addView(
                        action(
                            recordedDate(visit) + " · " + visit.optString("title"),
                            R.drawable.ic_calendar,
                        ) {
                            detail(visit)
                        }
                    )
                    next.addView(
                        button("Собрать вопросы", true) { history.brief(visit, visibleOnly = true) }
                    )
                }
            }
            context.addView(eyebrow(d.week.period()))
            context.addView(weekPlot(series))
            if (missing > 0)
                context.addView(
                    text(
                        "Нет данных за $missing " +
                            if (series.metric == Metric.SLEEP)
                                countWord(missing, "ночь", "ночи", "ночей")
                            else countWord(missing, "день", "дня", "дней"),
                        14f,
                        Paper.muted,
                    )
                )
            context.addView(
                action("Открыть записи", R.drawable.ic_book) { Insights.openMetric(a, series) }
            )
            if (!lastOnly)
                context.addView(
                    action("Сравнить периоды") { Insights.show(a, 7, visibleOnly = true) }
                )
        }

    private fun priority(d: DailyContext, answer: LinearLayout, context: LinearLayout) =
        with(a) {
            val lead = d.lead
            val goal = focus.selected
            val waiting = d.waiting.firstOrNull()
            if (!focus.scope) {
                answer.addView(
                    replyLine("Ответы по записям выключены. Можем просто обсудить планы.", 18f)
                )
                return@with
            }
            when {
                lead != null &&
                    (goal == Priority.CARE ||
                        VisitTime.day(lead) <= d.today.plusDays(1).toString() ||
                        goal == Priority.OPEN) -> {
                    val task = lead.optString("kind") == "task"
                    val past = lead === d.past
                    val message =
                        when {
                            task -> "Есть напоминание «${lead.optString("title")}»."
                            past ->
                                "У встречи пока нет итога. Можно добавить его, если это пригодится."
                            else ->
                                "Ближайшая встреча · ${recordedDate(lead)}. Можно заранее собрать вопросы."
                        }
                    answer.addView(replyLine(message, 18f))
                    if (!task && !past)
                        answer.addView(
                            button("Собрать вопросы", true) {
                                history.brief(lead, visibleOnly = true)
                            }
                        )
                    context.addView(eyebrow(if (task) "Напоминание" else "Из встреч"))
                    context.addView(
                        action(
                            lead.optString("title") + " · " + recordedDate(lead),
                            R.drawable.ic_calendar,
                        ) {
                            detail(lead)
                        }
                    )
                }
                goal.metric != null -> {
                    answer.addView(replyLine("Вы выбрали «${goal.label}».", 15f, Paper.muted))
                    showWeek(d, answer, context, false)
                }
                goal == Priority.FOOD -> {
                    val idea = focus.repeatFrom(d.records, memory)
                    if (idea != null) {
                        val meal = idea.food
                        answer.addView(
                            replyLine(
                                "Можно повторить знакомое блюдо «${meal.optString("title")}», если оно всё ещё подходит.",
                                18f,
                            )
                        )
                        context.addView(eyebrow("Из памяти"))
                        context.addView(text(idea.why, 16f))
                        context.addView(
                            action("Открыть блюдо · " + recordedDate(meal), R.drawable.ic_diet) {
                                detail(meal)
                            }
                        )
                        context.addView(
                            action("Планы изменились", arrow = false) {
                                focus.pauseForNow()
                                a.assistant.open()
                            }
                        )
                    } else {
                        val copy =
                            when {
                                !enabled("food") ->
                                    "Вы скрыли раздел еды. Не использую записи из него."
                                !focus.suggest ->
                                    "Вы выбрали питание. Подсказки о повторе появятся только по вашему желанию."
                                focus.paused ->
                                    "Отложим прежние планы. В этом сеансе не буду предлагать знакомое блюдо."
                                d.records.none { it.optString("kind") == "meal" } ->
                                    "В дневнике пока нет сохранённых блюд. Можно добавить первое."
                                else ->
                                    "Можно выбрать блюдо из дневника или добавить в память, как вы любите готовить."
                            }
                        answer.addView(replyLine(copy, 17f))
                        if (focus.suggest && focus.paused)
                            answer.addView(
                                button("Отключить предложения блюд") {
                                    focus.setSuggestions(false)
                                    assistant.open()
                                }
                            )
                        if (enabled("food"))
                            context.addView(action("Мои блюда", R.drawable.ic_diet) { meals() })
                    }
                }
                waiting != null -> {
                    answer.addView(
                        replyLine(
                            "Пока ждёте ответ. У этого дела нет срока, его можно оставить как есть.",
                            18f,
                        )
                    )
                    context.addView(
                        action(waiting.optString("title"), R.drawable.ic_clock) { detail(waiting) }
                    )
                }
                else ->
                    answer.addView(
                        replyLine(
                            "Срочных дел по выбранным записям нет. Что хочется оставить на сегодня?",
                            18f,
                        )
                    )
            }
        }

    fun write(plan: LocalIntake, answer: LinearLayout, context: LinearLayout) =
        with(a) {
            val rows =
                if (focus.scope && plan.question != null)
                    store.records().filter { enabled(domain(it)) }
                else emptyList()
            val day = DailyContext(rows)
            if (plan.tired)
                answer.addView(
                    replyLine(
                        "Похоже, день отнял много сил. Не обязательно разбираться со всем сразу.",
                        18f,
                    )
                )
            when {
                plan.clarification != null -> answer.addView(replyLine(plan.clarification, 18f))
                plan.changedPlans -> {
                    answer.addView(
                        replyLine(
                            if (focus.suggest)
                                "В этом сеансе не буду предлагать знакомое блюдо. Что сейчас подходит лучше?"
                            else
                                "Что теперь подходит лучше? Можно сменить приоритет или поправить подсказку в памяти.",
                            18f,
                        )
                    )
                    if (focus.suggest)
                        answer.addView(
                            button("Отключить предложения блюд") {
                                focus.setSuggestions(false)
                                assistant.open()
                            }
                        )
                }
                plan.reflecting ->
                    answer.addView(
                        replyLine(
                            if (plan.tired) "Что могло бы немного облегчить этот вечер?"
                            else
                                "Что из этого сейчас хочется обсудить? Можно просто рассказать ещё. Решать что-то сразу не обязательно.",
                            18f,
                        )
                    )
                plan.talkOnly ->
                    answer.addView(
                        replyLine(
                            "Я слушаю. Что хочется рассказать? Ничего не добавлю в дневник или планы.",
                            18f,
                        )
                    )
                plan.question == LocalIntake.Question.SLEEP -> showWeek(day, answer, context, true)
                plan.question == LocalIntake.Question.WEEK -> showWeek(day, answer, context, false)
                plan.question == LocalIntake.Question.PRIORITY -> priority(day, answer, context)
            }
        }
}
