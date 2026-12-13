package app.tiho.health

import android.view.Gravity
import android.widget.LinearLayout
import java.time.*
import java.time.format.DateTimeFormatter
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

/** A chronological view of saved records. Only the model can propose a new intention. */
internal class DailyContext(records: List<JSONObject>, today: LocalDate = LocalDate.now()) {
    private val byUpdate = compareByDescending<JSONObject> { it.optString("modifiedAt", it.optString("date")) }
    val waiting = records.filter(CareLinks::waiting).sortedWith(byUpdate)
    val upcoming = records.filter { row ->
        when (row.optString("kind")) {
            "visit" -> row.optString("state") != "done" && !row.optBoolean("calendarMissing") &&
                !VisitTime.past(row, today)
            "task", "routine" -> row.optString("state") == "planned" && !CareLinks.waiting(row)
            else -> false
        }
    }.sortedBy(VisitTime::sortKey)
    val recent = records.asReversed().filter { row ->
        (row.has("originalText") || row.optString("kind") == "labSource" || row.optString("state") == "done") &&
            changedDay(row) in today.minusDays(6).toString()..today.toString()
    }.sortedWith(byUpdate)

    fun changedDay(r: JSONObject) =
        runCatching {
                Instant.parse(r.getString("modifiedAt"))
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                    .toString()
            }
            .getOrElse { r.optString("date") }
}

/** The same sources as the conversation. Opening a date never starts a model job. */
internal fun MainActivity.dayReview() {
    val all = store.records()
    val visible = all.filter { row ->
        (row.has("originalText") || enabled(domain(row))) &&
            (!row.optString("id").startsWith("calendar-") || SourceSync.currentVisit(this,row))
    }
    val daily = DailyContext(visible)
    val week = DaySeries(JournalContext.visibleMetrics(this, visible),7)
    val offer = JournalResults(this,all).currentOffer()
    val brief = if (offer == null) nextSteps.linkedBrief(visible) else null
    choices(words("Сегодня", "Today")) { panel, close ->
        fun section(label: String) {
            rule(panel,10,8)
            panel.addView(text(label,16f,Paper.ink,true).apply { isAccessibilityHeading=true })
        }
        fun item(row: JSONObject, date: String = recordedDate(row)) {
            val label = JournalContext.text(row).ifBlank { row.optString("title") }.ifBlank { kindLabel(row.optString("kind")) }
            val context = listOf(statusText(row), date).filter(String::isNotBlank).joinToString(" · ")
            val summary = if (label.length > 94) label.take(93) + "…" else label
            panel.addView(action(listOf(summary,context).filter(String::isNotBlank).joinToString("\n")) {
                close()
                if (row.has("originalText") || row.optString("kind")=="labSource") showConversation(row.getString("id"))
                else detail(row)
            })
        }
        panel.addView(action(words("Моя цель · ", "My goal · ") + priorities.selected.label, R.drawable.ic_sun) {
            close()
            priorities.pick { refresh() }
        })
        if (offer != null) {
            val decision = offer.optJSONObject("eventView") ?: offer.getJSONObject("agent")
            panel.addView(action(decision.optString("request").ifBlank { decision.optString("label") }, R.drawable.ic_sun) {
                close()
                showConversation()
            })
        } else if (brief != null) {
            panel.addView(action(words("К визиту · ", "For your visit · ") + brief.source.optString("title"),R.drawable.ic_paper) {
                close()
                if (nextSteps.valid(brief)) history.brief(brief.visit, attachment=brief) else staleStep()
            })
        }
        if (daily.upcoming.isNotEmpty()) {
            section(words("По плану", "Planned"))
            daily.upcoming.take(3).forEach { item(it) }
            daily.upcoming.firstOrNull { it.optString("kind") == "visit" }?.let { visit ->
                panel.addView(action(getString(R.string.ui_prepare_visit_brief),R.drawable.ic_calendar) { close(); history.brief(visit) })
            }
        }
        if (daily.waiting.isNotEmpty()) {
            section(words("В ожидании", "Waiting"))
            daily.waiting.take(2).forEach { item(it, "") }
            if (daily.waiting.size > 2) panel.addView(action(getString(R.string.ui_all_waiting_items_1_s,daily.waiting.size)) {
                close()
                links.allWaiting(daily.waiting)
            })
        }
        section(words("Последние 7 дней","Last 7 days"))
        val series = Metric.entries.map { week[it] }.filter { it.current.isNotEmpty() }
        if (series.isEmpty() && daily.recent.isEmpty()) panel.addView(text(
            words("Здесь появятся ваши записи и показания за неделю.", "Your notes and readings from this week will appear here."),16f,Paper.muted))
        for (sample in series) {
            val label = sample.metric.title + " · " + sample.coverage()
            panel.addView(action(label,R.drawable.ic_pulse) { close(); Insights.openMetric(this,sample) })
        }
        daily.recent.take(3).forEach { item(it,dateLabel(daily.changedDay(it))) }
        panel.addView(action(getString(R.string.timeline),R.drawable.ic_search) { close(); goToTimeline() })
        panel.addView(action(words("Неделя и графики","Week and charts"), R.drawable.ic_pulse) {
            close()
            Insights.show(this,7,visibleOnly=true)
        })
    }
}

/** Seven native tick labels when they fit. In narrow panes retain three complete dates. */
internal fun MainActivity.weekPlot(s: Series, inline: Boolean = false): LinearLayout {
    val group = column()
    if (!inline) {
        group.addView(text(getString(R.string.ui_1_s_this_week, s.metric.title),16f,Paper.ink,true))
        group.addView(heading(s.metric.readable(s.average()),29f))
    }
    group.addView(text(s.coverage(),14f,Paper.muted).apply { setPadding(0,dp(7),0,dp(4)) })
    group.addView(DayPlot(this,s),LinearLayout.LayoutParams(-1,dp(if (resources.configuration.screenWidthDp>=600) 120 else 83)))
    if (s.days != 7) return group
    val ticks = row()
    val amounts = row()
    val dates = List(7) { s.start.plusDays(it.toLong()) }
    val full = dates.map { it.format(DateTimeFormatter.ofPattern("d MMM", resources.configuration.locales[0])) }
    val short = dates.map { it.dayOfMonth.toString() }
    val values = dates.map { date ->
        s.current[date]?.let { sample ->
            if (s.metric == Metric.SLEEP) {
                val min = (sample.value * 60).roundToInt()
                "${min/60}:" + (min%60).toString().padStart(2,'0')
            } else s.metric.display(sample.value)
        } ?: "—"
    }
    val number = text("",14f,Paper.ink,true).paint
    val date = text("",13f,Paper.muted).paint
    fun labels(line: LinearLayout, strings: List<String>, bold: Boolean = false) {
        line.removeAllViews()
        strings.forEachIndexed { i, label ->
            line.addView(text(label,if (bold) 14f else 13f,if (bold) Paper.ink else Paper.muted,bold).apply {
                gravity = if (strings.size == 7 || i==1) Gravity.CENTER else if (i==0) Gravity.START else Gravity.END
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(0,-2,1f))
        }
    }
    var lastWidth = -1
    group.addOnLayoutChangeListener { _,left,_,right,_,_,_,_,_ ->
        val width = right-left-group.paddingLeft-group.paddingRight
        if (width > 0 && width != lastWidth) {
            lastWidth = width
            val cell = width / 7f - dp(4)
            val detailed = values.all { number.measureText(it) <= cell }
            if (detailed) labels(amounts,values,true)
            amounts.visibility = if (detailed) android.view.View.VISIBLE else android.view.View.GONE
            labels(ticks, when {
                full.all { date.measureText(it) <= cell } -> full
                short.all { date.measureText(it) <= cell } -> short
                else -> listOf(short.first(),short[3],short.last())
            })
        }
    }
    group.addView(amounts)
    group.addView(ticks)
    return group
}
