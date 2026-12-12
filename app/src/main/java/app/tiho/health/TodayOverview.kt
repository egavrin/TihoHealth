package app.tiho.health

import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import org.json.JSONObject

internal fun countWord(n: Int, one: String, few: String, many: String): String =
    when {
        java.util.Locale.getDefault().language != "ru" -> if (n == 1) one else many
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }

internal fun Metric.readable(value: Double): String {
    if (this != Metric.SLEEP) return withUnit(value)
    val minutes = (value * 60).roundToInt()
    return if (minutes % 60 == 0) localText("${minutes/60} ч", "${minutes/60} h") else localText("${minutes/60} ч ${minutes%60} мин", "${minutes/60} h ${minutes%60} min")
}

internal fun Series.coverage(): String {
    val n = current.size
    val unit =
        if (metric == Metric.SLEEP) countWord(n, localText("ночь", "night"), localText("ночи", "nights"), localText("ночей", "nights"))
        else countWord(n, localText("день", "day"), localText("дня", "days"), localText("дней", "days"))
    return localText("$n $unit из $days", "$n $unit out of $days")
}

/** One prioritisation rule for the page and a direct question. Waiting has no due date. */
internal class DailyContext(val records: List<JSONObject>, val today: LocalDate = LocalDate.now()) {
    val week = DaySeries(records, 7, today)
    private val byUpdate =
        compareByDescending<JSONObject> { it.optString("modifiedAt", it.optString("date")) }
    private val visits =
        records.filter { it.optString("kind") == "visit" && it.optString("state") != "done" && !it.optBoolean("calendarMissing") }
    val next = visits.filterNot { VisitTime.past(it, today) }.minByOrNull(VisitTime::sortKey)
    val past = visits.filter { VisitTime.past(it, today) }.maxByOrNull(VisitTime::sortKey)
    val waiting =
        records
            .filter(CareLinks::waiting)
            .sortedWith(
                compareByDescending<JSONObject> { CareLinks.ids(it).isNotEmpty() }.then(byUpdate)
            )
    val scheduled =
        records
            .filter {
                it.optString("kind") == "task" &&
                    it.has("remindAt") &&
                    it.optString("state") == "planned"
            }
            .sortedBy { it.optLong("remindAt") }
    val lead: JSONObject? = run {
        val soon = next?.takeIf { VisitTime.day(it) <= today.plusDays(1).toString() }
        val due =
            scheduled.firstOrNull()?.takeIf { VisitTime.day(it) <= today.plusDays(1).toString() }
        listOfNotNull(soon, due).minByOrNull(VisitTime::sortKey)
            ?: next?.takeIf { VisitTime.day(it) <= today.plusDays(7).toString() }
            ?: past
            ?: scheduled.firstOrNull()
            ?: next
    }
    val changed: List<JSONObject> by lazy {
        val sources =
            records.mapNotNull { it.optString("sourceId").takeIf(String::isNotBlank) }.toSet()
        val metrics = Metric.entries.map { it.key }.toSet()
        records.asReversed().sortedWith(byUpdate).filter { r ->
            val date = changedDay(r)
            r != lead &&
                !CareLinks.waiting(r) &&
                r.optString("kind") !in metrics &&
                r.optString("id") !in sources &&
                date >= week.from.toString() &&
                date <= today.toString()
        }
    }
    /** Several results from one attachment are a single change, linked to the original. */
    val recentGroups by lazy {
        val files =
            records
                .filter { it.optString("kind") == "labSource" }
                .associateBy { it.getString("id") }
        changed.groupBy { r ->
            if (r.optString("kind") == "lab") files[r.optString("sourceId")] ?: r else r
        }
    }

    fun changedDay(r: JSONObject) =
        runCatching {
                Instant.parse(r.getString("modifiedAt"))
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                    .toString()
            }
            .getOrElse { r.optString("date") }
}

/** A chart is always accompanied by a spoken description and an actual source list. */
internal fun MainActivity.weekPlot(
    s: Series,
    compact: Boolean = false,
    click: (() -> Unit)? = null,
): LinearLayout {
    val group = column()
    val facts = column()
    facts.addView(text(getString(R.string.ui_1_s_this_week, s.metric.title), 16f, Paper.ink, true))
    facts.addView(heading(s.metric.readable(s.average()), if (compact) 24f else 29f))
    facts.addView(text(s.coverage(), 14f, Paper.muted))
    val chart = column()
    chart.addView(DayPlot(this, s), LinearLayout.LayoutParams(-1, dp(if (compact) 62 else 88)))
    val ticks = row()
    val showSleepTimes =
        !compact && s.metric == Metric.SLEEP && resources.configuration.fontScale <= 1.12f
    for (i in 0 until s.days) {
        val date = s.start.plusDays(i.toLong())
        val label =
            date.format(
                DateTimeFormatter.ofPattern(if (compact) "EE" else "d", resources.configuration.locales[0])
            )
        val value =
            s.current[date]?.let { reading ->
                val minutes = (reading.value * 60).roundToInt()
                "${minutes/60}:" + (minutes % 60).toString().padStart(2, '0')
            } ?: "—"
        val tick = if (showSleepTimes) "$value\n$label" else label
        ticks.addView(
            text(tick, 12f, Paper.muted).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
    }
    if (s.days == 7) chart.addView(ticks)
    if (compact) group.addView(AdaptiveColumns(this, facts, chart, 295, 1.18f))
    else {
        group.addView(facts)
        group.addView(chart, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }
    if (click != null) {
        group.background = surface(Color.TRANSPARENT, 12)
        group.isFocusable = true
        group.setOnClickListener { click() }
    }
    return group
}

internal class TodayOverview(private val a: MainActivity, private val records: List<JSONObject>) {
    private val day = DailyContext(records)

    private fun highlight(parent: LinearLayout, add: () -> Unit): Boolean =
        with(a) {
            parent.addView(heading(getString(R.string.today), 38f))
            parent.addView(landscape(), LinearLayout.LayoutParams(-1, -2))
            rule(parent, 8, 10)
            val lead = day.lead
            val waiting = day.waiting
            val empty = records.isEmpty()
            val repeat =
                if (lead == null && waiting.isEmpty())
                    assistant.mealIdea(records)?.takeIf {
                        it.food.optString("date") < day.today.toString()
                    }
                else null
            when {
                lead?.optString("kind") == "task" -> {
                    val past = lead.optLong("remindAt") < System.currentTimeMillis()
                    parent.addView(eyebrow(if (past) a.getString(R.string.ui_overdue) else a.getString(R.string.ui_reminder)))
                    parent.addView(heading(lead.optString("title")))
                    parent.addView(text(recordedDate(lead), 15f, Paper.muted))
                    parent.addView(button(a.getString(R.string.ui_open_reminder), true) { detail(lead) })
                }
                lead != null -> {
                    val past = lead === day.past
                    val date = LocalDate.parse(VisitTime.day(lead))
                    val whenWord =
                        when (date) {
                            day.today -> a.getString(R.string.ui_today)
                            day.today.plusDays(1) -> a.getString(R.string.ui_tomorrow)
                            else ->
                                if (date <= day.today.plusDays(6))
                                    listOf(
                                        a.getString(R.string.ui_on_monday),
                                        a.getString(R.string.ui_on_tuesday),
                                        a.getString(R.string.ui_on_wednesday),
                                        a.getString(R.string.ui_on_thursday),
                                        a.getString(R.string.ui_on_friday),
                                        a.getString(R.string.ui_on_saturday),
                                        a.getString(R.string.ui_on_sunday),
                                    )[date.dayOfWeek.value - 1]
                                else dateLabel(date.toString())
                        }
                    parent.addView(
                        heading(if (past) a.getString(R.string.ui_how_did_your_visit_go) else a.getString(R.string.ui_visit_1_s, whenWord), 27f)
                    )
                    parent.addView(
                        action(
                                recordedDate(lead) + " · " + lead.optString("title"),
                                R.drawable.ic_calendar,
                            ) {
                                detail(lead)
                            }
                            .apply {
                                textSize = 15f
                                setTextColor(Paper.muted)
                                contentDescription = a.getString(R.string.ui_open_visit) + text
                            }
                    )
                    parent.addView(
                        button(if (past) a.getString(R.string.ui_add_visit_notes) else a.getString(R.string.ui_prepare_questions), true) {
                                if (past) detail(lead) else history.brief(lead, visibleOnly = true)
                            }
                            .apply {
                                background = surface(Paper.pine, 25)
                                textSize = 16f
                                setPadding(dp(22), dp(10), dp(22), dp(10))
                            },
                        LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6) },
                    )
                }
                empty -> {
                    parent.addView(heading(getString(R.string.welcome_title), 25f))
                    parent.addView(
                        text(
                            words("Напишите внизу или нажмите микрофон. Отправленная заметка появится в ленте.", "Type below or tap the microphone. Sent notes appear in your timeline."),
                            16f,
                            Paper.muted,
                        )
                    )
                    parent.addView(action(a.getString(R.string.ui_add_manually), R.drawable.ic_plus) { add() })
                }
                repeat != null -> {
                    val meal = repeat.food
                    parent.addView(eyebrow(a.getString(R.string.ui_food_from_memory)))
                    parent.addView(heading(a.getString(R.string.ui_repeat_a_familiar_meal), 24f))
                    parent.addView(text(repeat.why, 15f, Paper.muted))
                    parent.addView(
                        action(
                            meal.optString("title") + " · " + recordedDate(meal),
                            R.drawable.ic_diet,
                        ) {
                            detail(meal)
                        }
                    )
                    parent.addView(
                        action(a.getString(R.string.ui_stop_suggesting_meals), arrow = false) {
                            priorities.setSuggestions(false)
                            refresh()
                        }
                    )
                }
                waiting.isNotEmpty() -> {
                    parent.addView(heading(a.getString(R.string.ui_still_waiting_for_a_reply), 25f))
                    parent.addView(
                        text(
                            a.getString(R.string.ui_there_is_no_due_date_when),
                            15f,
                            Paper.muted,
                        )
                    )
                }
                else -> {
                    parent.addView(
                        heading(
                            if (a.enabled("care")) a.getString(R.string.ui_nothing_needs_action_right_now) else a.getString(R.string.ui_today_in_your_journal),
                            25f,
                        )
                    )
                    if (day.week.populated().isEmpty())
                        parent.addView(
                            text(
                                a.getString(R.string.ui_you_can_leave_a_note_or),
                                16f,
                                Paper.muted,
                            )
                        )
                }
            }
            if (waiting.isNotEmpty()) {
                val first = waiting.first()
                val count = waiting.size
                val detail = if (CareLinks.ids(first).isNotEmpty()) a.getString(R.string.ui_document_attached) else a.getString(R.string.ui_no_deadline)
                val label =
                    if (count == 1) a.getString(R.string.ui_waiting_no_deadline_n) + first.optString("title")
                    else a.getString(R.string.ui_waiting_1_s, count)
                parent.addView(
                    action(label, R.drawable.ic_clock) {
                            if (count == 1) a.detail(first) else links.allWaiting(waiting)
                        }
                        .apply {
                            setTextColor(Paper.ink)
                            contentDescription = a.getString(R.string.ui_1_s_2_s_open, label,detail)
                        }
                )
            }
            !empty
        }

    private fun context(parent: LinearLayout) =
        with(a) {
            val week = day.week
            val series = priorities.series(week) ?: week.populated().firstOrNull()
            if (series != null) {
                rule(parent, 7, 9)
                parent.addView(weekPlot(series, true) { Insights.openMetric(a, series) })
            } else if (week.lastDay != null) {
                rule(parent, 7, 9)
                parent.addView(heading(a.getString(R.string.ui_no_readings_this_week), 21f))
                parent.addView(
                    action(
                        a.getString(R.string.ui_latest) + dateLabel(week.lastDay.toString()),
                        R.drawable.ic_book,
                    ) {
                        Insights.show(a, 30, visibleOnly = true)
                    }
                )
            }
            val changes = day.recentGroups
            if (changes.isNotEmpty()) {
                rule(parent, 11, 8)
                parent.addView(eyebrow(a.getString(R.string.ui_changes_in_the_last_7_days, changes.size)))
                fun label(record: JSONObject, items: List<JSONObject>): String {
                    val kind = record.optString("kind")
                    val dates =
                        items
                            .filter { it.optString("kind") == "lab" }
                            .map { recordedDate(it) }
                            .distinct()
                    val name = record.optString("title")
                    val added = dateLabel(day.changedDay(items.first()))
                    if (dates.isNotEmpty() && kind == "labSource") {
                        val n = items.size
                        val period = dates.singleOrNull()?.let { " · $it" }.orEmpty()
                        return "$name\n$n " +
                            countWord(n, a.getString(R.string.ui_reading), a.getString(R.string.ui_readings), a.getString(R.string.ui_readings_2)) +
                            period +
                            a.getString(R.string.ui_nupdated_1_s, added)
                    }
                    val source = recordedDate(record)
                    val type = kindLabel(kind)
                    val whenLabel =
                        if (added == source || kind == "labSource") "$type · $source"
                        else a.getString(R.string.ui_1_s_2_s_changed_3, type,source,added)
                    val closed = if (record.optString("state") == "done") a.getString(R.string.ui_done_3) else ""
                    return "$name\n$whenLabel$closed"
                }
                for ((record, items) in changes.entries.take(2)) {
                    parent.addView(
                        action(label(record, items)) { detail(record) }
                            .apply {
                                setTextColor(Paper.ink)
                                textSize = 15f
                            }
                    )
                }
                if (changes.size > 2)
                    parent.addView(
                        action(a.getString(R.string.ui_all_changes_1_s, changes.size)) {
                            val all = changes.entries.toList()
                            android.app.AlertDialog.Builder(a)
                                .setTitle(a.getString(R.string.ui_changes_in_the_last_7_days_2))
                                .setItems(all.map { label(it.key, it.value) }.toTypedArray()) { _, i
                                    ->
                                    detail(all[i].key)
                                }
                                .setNegativeButton(a.getString(R.string.ui_close), null)
                                .show()
                        }
                    )
            }
        }

    fun render(parent: LinearLayout, add: () -> Unit): Boolean =
        with(a) {
            val left = column()
            val right = column()
            val offer = highlight(left, add)
            context(right)
            sources.rows(right,connectedOnly=true)
            parent.addView(AdaptiveColumns(a, left, right, divided = true))
            rule(parent, 12, 11)
            offer
        }
}
