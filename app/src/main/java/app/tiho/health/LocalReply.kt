package app.tiho.health

import android.app.AlertDialog
import android.widget.*
import androidx.core.content.edit
import java.time.LocalDate
import org.json.JSONObject

internal enum class Priority(private val ru: String, val metric: Metric?) {
    OPEN("Без приоритета", null),
    SLEEP("Сон", Metric.SLEEP),
    WALK("Движение", Metric.STEPS),
    ENERGY("Энергия", Metric.ENERGY),
    MOOD("Самочувствие", Metric.MOOD),
    FOOD("Питание", null),
    LUNCH("Готовить обеды · идеи из моих блюд",null),
    CARE("Встречи и результаты", null);

    val label get() = localText(ru, when(this) {
        OPEN -> "No priority"
        SLEEP -> "Sleep"
        WALK -> "Movement"
        ENERGY -> "Energy"
        MOOD -> "Well-being"
        FOOD -> "Food"
        LUNCH -> "Plan lunches from my meals"
        CARE -> "Visits and results"
    })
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

    val paused get()=prefs.getBoolean("mealPaused",false)

    fun pauseForNow() {
        prefs.edit { putBoolean("mealPaused",true) }
    }

    fun undoPause() {
        prefs.edit { remove("mealPaused") }
    }

    fun setSuggestions(on: Boolean) {
        prefs.edit { putBoolean("suggestRepeat", on); putBoolean("mealPaused",false) }
    }

    data class Repeat(val food: JSONObject, val why: String)

    fun repeatFrom(records: List<JSONObject>, memory: PersonalMemory): Repeat? {
        if (!suggest || !scope || selected !in setOf(Priority.FOOD,Priority.LUNCH) || !a.enabled("food") || paused)
            return null
        val meal =
            records
                .asReversed()
                .filter {
                    it.optString("kind") == "meal" &&
                        it.optString("date") in LocalDate.now().minusDays(30).toString()..LocalDate.now().toString() &&
                        it.optString("title").isNotBlank() &&
                        !MealNutrition.unreviewed(it)
                }
                .maxByOrNull { it.optString("date") } ?: return null
        val hint =
            memory.localHints().lastOrNull {
                val line = it.lowercase()
                listOf("порци","готов","завтрак","prep","cook","portion","breakfast").any { it in line }
            } ?: if(selected==Priority.LUNCH) a.words("Блюдо уже есть в дневнике.","This meal is in your journal.") else return null
        if (
            Regex("""(?iu)\b(?:не\b|никогда|хватит|перестал|больше не|отмен|never|no longer|not|don't|skip)""")
                .containsMatchIn(hint)
        )
            return null
        return Repeat(meal, hint)
    }

    fun pick(changed: () -> Unit) {
        AlertDialog.Builder(a)
            .setTitle(a.getString(R.string.ui_what_matters_now))
            .setSingleChoiceItems(
                Priority.entries.map { it.label }.toTypedArray(),
                selected.ordinal,
            ) { dialog, index ->
                prefs.edit { putString("priority", Priority.entries[index].name) }
                if (Priority.entries[index]==Priority.LUNCH) setSuggestions(true)
                dialog.dismiss()
                changed()
            }
            .setNegativeButton(a.getString(R.string.ui_cancel), null)
            .show()
    }

    fun settings(parent: LinearLayout, reload: () -> Unit) =
        with(a) {
            parent.addView(
                action(a.getString(R.string.ui_current) + selected.label, R.drawable.ic_pulse) { pick(reload) }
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
            toggle(a.getString(R.string.ui_use_today_entries_for_answers), scope) {
                prefs.edit { putBoolean("localRecords", it) }
            }
            parent.addView(
                text(
                    a.getString(R.string.ui_on_your_device_only_when_you),
                    14f,
                    Paper.muted,
                )
            )
            toggle(a.getString(R.string.ui_suggest_familiar_meals), suggest && !paused) { setSuggestions(it) }
            parent.addView(
                text(
                    words("Для цели об обедах или питании. Можно изменить цель в любой момент.","For lunch planning or a food priority. Change your goal at any time."),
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
                say(a.getString(R.string.ui_your_entries_were_not_used_you))
                return@with
            }
            if (lastOnly) {
                val sleep = d.week[Metric.SLEEP]
                val date = sleep.last
                if (date == null) {
                    say(
                        a.getString(R.string.ui_there_is_no_sleep_duration_here)
                    )
                    context.addView(action(a.getString(R.string.ui_log_sleep), R.drawable.ic_sleep) { editor("sleep") })
                    return@with
                }
                val r = sleep.samples.getValue(date)
                say(
                    a.getString(R.string.ui_latest_record_1_s_2_s, dateLabel(date.toString()),Metric.SLEEP.readable(r.value))
                )
                val source = d.records.find { it.optString("id") in r.ids }
                if (source != null)
                    context.addView(
                        action("${dateLabel(date.toString())} · ${a.sourceLabel(r.source)}", R.drawable.ic_book) {
                            detail(source)
                        }
                    )
            }
            if (series == null || series.current.isEmpty()) {
                if (!lastOnly) {
                    if (metric != null)
                        say(
                            a.getString(R.string.ui_no_readings_for_1_s_this, metric.title)
                        )
                    else if (d.changed.isNotEmpty()) {
                        say(a.getString(R.string.ui_there_are_entries_this_week_but))
                        d.recentGroups.keys.take(2).forEach { r ->
                            context.addView(
                                action("${dateLabel(d.changedDay(r))} · ${r.optString("title")}") {
                                    detail(r)
                                }
                            )
                        }
                    } else say(a.getString(R.string.ui_no_readings_this_week_missing_days))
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
                        series.enough -> a.getString(R.string.ui_1_s_average_2_s, m.title,m.readable(series.average()))
                        values.size == 1 ->
                            a.getString(R.string.ui_1_s_just_one_reading_so, m.title)
                        min == max -> a.getString(R.string.ui_1_s_was_2_s_on, m.title.lowercase(),max)
                        m == Metric.SLEEP -> a.getString(R.string.ui_recorded_sleep_ranged_from_1_s, min,max)
                        else -> a.getString(R.string.ui_1_s_between_2_s_and, m.title,min,max)
                    }
                val comparison =
                    when {
                        series.enough ->
                            a.getString(R.string.ui_last_week_averaged_1_s_2, m.readable(series.previousAverage()),series.previous.size)
                        values.size == 1 -> ""
                        else -> a.getString(R.string.ui_too_little_data_to_compare_with)
                    }
                say(lead + comparison)
                val visit = d.next
                if (visit != null && VisitTime.day(visit) <= d.today.plusDays(7).toString()) {
                    val next = column()
                    followUp = next
                    rule(next, 15, 8)
                    next.addView(eyebrow(a.getString(R.string.ui_for_your_visit)))
                    next.addView(
                        action(
                            recordedDate(visit) + " · " + visit.optString("title"),
                            R.drawable.ic_calendar,
                        ) {
                            detail(visit)
                        }
                    )
                    next.addView(
                        button(a.getString(R.string.ui_gather_questions), true) { history.brief(visit, visibleOnly = true) }
                    )
                }
            }
            context.addView(eyebrow(d.week.period()))
            context.addView(weekPlot(series))
            if (missing > 0)
                context.addView(
                    text(
                        a.getString(R.string.ui_no_data_for_1_s, missing) +
                            if (series.metric == Metric.SLEEP)
                                countWord(missing, a.getString(R.string.ui_night), a.getString(R.string.ui_nights), a.getString(R.string.ui_nights_2))
                            else countWord(missing, a.getString(R.string.ui_day), a.getString(R.string.ui_days), a.getString(R.string.ui_days_2)),
                        14f,
                        Paper.muted,
                    )
                )
            context.addView(
                action(a.getString(R.string.ui_open_entries), R.drawable.ic_book) { Insights.openMetric(a, series) }
            )
            if (!lastOnly)
                context.addView(
                    action(a.getString(R.string.ui_compare_periods)) { Insights.show(a, 7, visibleOnly = true) }
                )
        }

    private fun priority(d: DailyContext, answer: LinearLayout, context: LinearLayout) =
        with(a) {
            val lead = d.lead
            val goal = focus.selected
            val waiting = d.waiting.firstOrNull()
            if (!focus.scope) {
                answer.addView(
                    replyLine(a.getString(R.string.ui_answers_from_records_are_off_we), 18f)
                )
                return@with
            }
            val step = nextSteps.forDay(d)
            when {
                step != null -> {
                    val intro=when(step) {
                        is NextStep.Brief -> words("Можно подготовиться к завтрашнему визиту.","You could prepare for tomorrow’s visit.")
                        is NextStep.Lunch -> words("Можно заранее решить, что взять на обед.","You could decide what to take for lunch.")
                        is NextStep.FollowUp -> words("По этой записи пока нет связанного напоминания.","There’s no reminder linked to this note yet.")
                    }
                    answer.addView(replyLine(intro,18f))
                    nextSteps.render(context,step)
                }
                lead != null &&
                    (goal == Priority.CARE ||
                        VisitTime.day(lead) <= d.today.plusDays(1).toString() ||
                        goal == Priority.OPEN) -> {
                    val task = lead.optString("kind") == "task"
                    val past = lead === d.past
                    val message =
                        when {
                            task -> a.words("Есть напоминание «${lead.optString("title")}».", "You have a reminder for “${lead.optString("title")}”.")
                            past ->
                                a.getString(R.string.ui_there_are_no_notes_for_this)
                            else ->
                                a.getString(R.string.ui_your_next_appointment_is_1_s, recordedDate(lead))
                        }
                    answer.addView(replyLine(message, 18f))
                    if (!task && !past)
                        answer.addView(
                            button(a.getString(R.string.ui_gather_questions), true) {
                                history.brief(lead, visibleOnly = true)
                            }
                        )
                    context.addView(eyebrow(if (task) a.getString(R.string.ui_reminder) else a.getString(R.string.ui_from_appointments)))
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
                    answer.addView(replyLine(a.getString(R.string.ui_your_priority_is_1_s, goal.label), 15f, Paper.muted))
                    showWeek(d, answer, context, false)
                }
                goal==Priority.FOOD || goal==Priority.LUNCH -> {
                        val copy =
                            when {
                                !enabled("food") ->
                                    a.getString(R.string.ui_you_hid_food_so_i_m)
                                !focus.suggest ->
                                    a.getString(R.string.ui_food_is_your_current_priority_you)
                                focus.paused ->
                                    a.getString(R.string.ui_let_s_set_the_old_plan)
                                d.records.none { it.optString("kind") == "meal" } ->
                                    a.getString(R.string.ui_no_saved_meals_yet_add_one)
                                else ->
                                    a.getString(R.string.ui_you_can_choose_a_meal_from)
                            }
                        answer.addView(replyLine(copy, 17f))
                        if (focus.suggest && focus.paused)
                            answer.addView(
                                button(a.getString(R.string.ui_stop_suggesting_meals_2)) {
                                    focus.setSuggestions(false)
                                    assistant.open()
                                }
                            )
                        if (enabled("food"))
                            context.addView(action(a.getString(R.string.ui_my_meals), R.drawable.ic_diet) { meals() })
                }
                waiting != null -> {
                    answer.addView(
                        replyLine(
                            a.getString(R.string.ui_still_waiting_for_a_reply_there),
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
                            a.getString(R.string.ui_nothing_urgent_in_the_selected_entries),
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
                        a.getString(R.string.ui_that_sounds_tiring_you_don_t),
                        18f,
                    )
                )
            when {
                plan.clarification != null -> answer.addView(replyLine(plan.clarification, 18f))
                plan.changedPlans -> {
                    answer.addView(
                        replyLine(
                            if (focus.suggest)
                                a.getString(R.string.ui_i_ll_pause_meal_suggestions_what)
                            else
                                a.getString(R.string.ui_what_suits_you_now_you_can),
                            18f,
                        )
                    )
                    if (focus.suggest)
                        answer.addView(
                            button(a.getString(R.string.ui_stop_suggesting_meals_2)) {
                                focus.setSuggestions(false)
                                assistant.open()
                            }
                        )
                }
                plan.reflecting ->
                    answer.addView(
                        replyLine(
                            if (plan.tired) a.getString(R.string.ui_what_might_make_this_evening_a)
                            else
                                a.getString(R.string.ui_what_would_you_like_to_talk),
                            18f,
                        )
                    )
                plan.talkOnly ->
                    answer.addView(
                        replyLine(
                            a.getString(R.string.ui_what_s_on_your_mind_i),
                            18f,
                        )
                    )
                plan.question == LocalIntake.Question.SLEEP -> showWeek(day, answer, context, true)
                plan.question == LocalIntake.Question.WEEK -> showWeek(day, answer, context, false)
                plan.question == LocalIntake.Question.PRIORITY -> priority(day, answer, context)
            }
        }
}
