package app.tiho.health

import android.app.AlertDialog
import android.graphics.*
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.widget.*
import java.time.LocalDate
import org.json.JSONObject

/** One position per calendar day. A dot is a gap. A short green line is an observed zero. */
internal class DayPlot(private val a: MainActivity, private val series: Series) : View(a) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private val points = (0 until series.days).map { series.start.plusDays(it.toLong()) }
    private val color = Paper.pine

    init {
        contentDescription =
            series.metric.title +
                " · " +
                points.joinToString("; ") { date ->
                    a.dateLabel(date.toString()) +
                        " · " +
                        (series.current[date]?.let { series.metric.readable(it.value) }
                            ?: a.getString(R.string.ui_no_data))
                }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val widthOfDay = width.toFloat() / series.days
        val bottom = height - density * 3
        val usable = bottom - 3 * density
        val scale =
            maxOf(
                if (series.metric.score) 5.0 else 1.0,
                series.current.values.maxOfOrNull { it.value } ?: 0.0,
            )
        val half = minOf(7f * density, widthOfDay * .32f)
        for ((i, date) in points.withIndex()) {
            val x = (i + .5f) * widthOfDay
            val point = series.current[date]
            if (point == null) {
                pen.color = Paper.muted
                canvas.drawCircle(x, bottom - 2 * density, minOf(2.2f * density, half), pen)
                continue
            }
            pen.color = color
            if (point.value == 0.0)
                canvas.drawRoundRect(
                    x - half,
                    bottom - 3 * density,
                    x + half,
                    bottom,
                    density,
                    density,
                    pen,
                )
            else {
                val amount = (point.value / scale * usable).toFloat().coerceAtLeast(2 * density)
                canvas.drawRoundRect(x - half, bottom - amount, x + half, bottom, half, half, pen)
            }
        }
    }
}

object Insights {
    private val muted = Paper.muted
    private val teal = Paper.pine
    private val pale = Paper.faint

    fun summary(rows: List<JSONObject>, days: Int) = DaySeries(rows, days).summary()

    private fun detail(
        a: MainActivity,
        caption: String,
        days: List<LocalDate>,
        series: List<Series>,
    ) =
        with(a) {
            val panel = column().apply { setPadding(dp(18), dp(6), dp(18), dp(12)) }
            val sources = store.records().associateBy { it.getString("id") }
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle(caption)
                    .setView(ScrollView(a).apply { addView(panel) })
                    .setNegativeButton(a.getString(R.string.ui_close), null)
                    .create()
            panel.addView(
                text(
                    a.getString(R.string.ui_days_logged_1_s_tap_a, days.size),
                    14f,
                    muted,
                )
            )
            for (day in days.sortedDescending()) {
                val date = dateLabel(day.toString())
                rule(panel, 10, 4)
                panel.addView(eyebrow(date))
                for (item in series) {
                    val reading = item.current[day] ?: continue
                    if (reading.ids.size > 1)
                        panel.addView(
                            text(
                                a.getString(R.string.ui_1_s_average_2_s_2, item.metric.title,item.metric.readable(reading.value)),
                                15f,
                                muted,
                                true,
                            )
                        )
                    for (id in reading.ids) {
                        val record = sources[id] ?: continue
                        val value = item.metric.readable(record.getDouble("value"))
                        val label =
                            "${item.metric.title} · $value\n" +
                                a.sourceLabel(record).ifBlank { a.getString(R.string.ui_manual_entry) }
                        panel.addView(
                            action(label) {
                                    dialog.dismiss()
                                    a.detail(record)
                                }
                                .apply {
                                    contentDescription = a.getString(R.string.ui_open_entry_for_1_s_2, date,label)
                                    textSize = 16f
                                    setTextColor(Paper.ink)
                                }
                        )
                    }
                }
            }
            dialog.show()
        }

    internal fun openMetric(a: MainActivity, series: Series) {
        if (series.current.isNotEmpty())
            detail(a, series.metric.title, series.current.keys.toList(), listOf(series))
    }

    internal fun tile(a: MainActivity, s: Series, small: Boolean = false) =
        with(a) {
            column().apply {
                setPadding(dp(12), dp(9), dp(12), dp(10))
                background = bg(pale, 16)
                val title = if (small) s.metric.title else s.metric.title + "  ›"
                addView(text(title, 14f, teal, true))
                addView(text(s.metric.readable(s.average()), if (small) 18f else 22f, bold = true))
                addView(DayPlot(a, s), LinearLayout.LayoutParams(-1, dp(if (small) 38 else 55)))
                addView(text(a.getString(R.string.ui_1_s_of_2_s_days, s.current.size,s.days), 12f, muted))
                addView(text(s.caption(), 12f, muted))
                setOnClickListener { openMetric(a, s) }
            }
        }

    private fun relations(a: MainActivity, data: DaySeries) =
        with(a) {
            val panel = column().apply { setPadding(dp(18), 0, dp(18), dp(14)) }
            panel.addView(text(data.period(), 14f, teal, true))
            panel.addView(
                text(
                    a.getString(R.string.ui_we_compare_only_days_with_both),
                    15f,
                )
            )
            val pairs = data.pairs()
            val available = pairs.filter { it.available }
            if (available.isEmpty()) {
                panel.addView(text(a.getString(R.string.ui_a_little_more_variety_will_help), 18f, bold = true))
                panel.addView(
                    text(
                        a.getString(R.string.ui_compare_two_groups_with_at_least),
                        15f,
                    )
                )
            }
            for (pair in available) {
                val card =
                    column().apply {
                        background = bg(pale, 16)
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        addView(text(pair.label, 17f, teal, true))
                        addView(text(pair.group(false) + "\n" + pair.group(true), 15f))
                        addView(text(a.getString(R.string.ui_check_by_date_1_s, pair.dates.size), 13f, teal, true))
                        setOnClickListener {
                            detail(a, pair.label, pair.dates, listOf(pair.input, pair.rating))
                        }
                    }
                panel.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
            val sparse = pairs.filterNot { it.available }
            if (sparse.isNotEmpty()) {
                panel.addView(
                    text(a.getString(R.string.ui_not_enough_data), 15f, bold = true).apply {
                        setPadding(0, dp(12), 0, 0)
                    }
                )
                panel.addView(
                    text(
                        sparse.joinToString("\n") { it.label + " · " + it.dates.size + a.getString(R.string.ui_days_3) },
                        14f,
                        muted,
                    )
                )
            }
            panel.addView(
                text(
                    a.getString(R.string.ui_we_split_days_into_two_groups),
                    13f,
                    muted,
                )
            )
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.ui_personal_patterns))
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton(a.getString(R.string.ui_close), null)
                .show()
        }

    fun show(a: MainActivity, days: Int = 30, visibleOnly: Boolean = false): Unit =
        with(a) {
            val rows = JournalContext.visibleMetrics(a,store.records()).filter {
                !visibleOnly || enabled(domain(it))
            }
            val data = DaySeries(rows, days)
            val today = data.today
            val c = column().apply { setPadding(dp(18), dp(4), dp(18), dp(16)) }
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle(a.getString(R.string.ui_trends_2))
                    .setView(ScrollView(a).apply { addView(c) })
                    .setNegativeButton(a.getString(R.string.ui_close), null)
                    .create()
            val period = row()
            for (n in listOf(7, 30, 90)) period.addView(
                button(if (resources.configuration.fontScale>1.35f) n.toString() else a.getString(R.string.ui_1_s_days, n), days == n) {
                    dialog.dismiss()
                    show(a, n, visibleOnly)
                }.apply { contentDescription = a.getString(R.string.ui_1_s_days,n) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) },
            )
            c.addView(period)
            c.addView(text(a.getString(R.string.ui_averages_for) + data.period(), 15f, muted, true))
            val series = data.populated()
            if (series.isEmpty()) c.addView(text(data.summary()))
            for (entry in series) {
                rule(c,14,8)
                val row = if (days==7) column().apply {
                    addView(weekPlot(entry))
                    if (entry.enough) addView(text(entry.caption(),15f,Paper.muted))
                    addView(action(words("По дням и источникам","Days and sources"), R.drawable.ic_pulse) {
                        openMetric(a,entry)
                    })
                } else tile(a,entry)
                c.addView(row)
            }
            val activity =
                rows
                    .filter {
                        it.optString("kind") == "activity" &&
                            it.optString("date") in data.from.toString()..today.toString()
                    }
                    .map { it.optString("date") }
                    .distinct()
            if (activity.isNotEmpty() && series.isNotEmpty())
                c.addView(text(a.getString(R.string.ui_days_with_activity_1_s, activity.size), 16f, bold = true))
            if (series.isNotEmpty()) {
                if (series.size>1)
                    c.addView(action(a.getString(R.string.ui_personal_patterns_2),R.drawable.ic_book) { relations(a,data) })
                c.addView(action(words("Как читать график","How to read the chart"),R.drawable.ic_dots) {
                    AlertDialog.Builder(a).setTitle(words("Как устроен график","Reading the chart"))
                        .setMessage(a.getString(R.string.ui_tap_a_value_for_dates_and) + "\n\n" +
                            a.getString(R.string.ui_a_comparison_needs_three_recorded_days))
                        .setPositiveButton(R.string.ui_close,null).show()
                })
                rule(c)
            }
            if (!visibleOnly || enabled("mind")) {
                c.addView(text(a.getString(R.string.ui_how_do_you_feel), 19f, bold = true))
                for (kind in listOf("energy", "stress")) {
                    c.addView(text(kindLabel(kind) + a.getString(R.string.ui_from_1_to_5), 14f))
                    val r = row()
                    val last =
                        rows.lastOrNull {
                            it.optString("kind") == kind && it.optString("date") == today.toString()
                        }
                    for (n in 1..5) r.addView(
                        button(n.toString(), last?.optInt("value") == n) {
                                val entry = JSONObject().put("kind",kind).put("title",kindLabel(kind))
                                    .put("value",n).put("unit","/ 5").put("source",a.getString(R.string.ui_self_report))
                                    .put("sentAt",java.time.Instant.now().toString())
                                    .put("captureId",java.util.UUID.randomUUID().toString())
                                store.put(entry)
                                dialog.dismiss()
                                showConversation(entry.getString("id"))
                                offerUndo(kindLabel(kind) + " · $n/5 · " + feedTime(entry)) {
                                    store.undoCapture(listOf(entry))
                                }
                            }
                            .apply { contentDescription = a.getString(R.string.ui_1_s_2_s_out_of, kindLabel(kind),n) },
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) },
                    )
                    c.addView(r)
                }
                c.addView(
                    button(a.getString(R.string.ui_take_a_break)) {
                        dialog.dismiss()
                        timer()
                    }
                )
            }
            dialog.show()
            Unit
        }
}

class QuietPractice(private val a: MainActivity) {
    fun show() =
        with(a) {
            val prefs = getSharedPreferences("settings", 0)
            val options = listOf(1 to a.getString(R.string.ui_exhale), 3 to a.getString(R.string.ui_focus), 5 to a.getString(R.string.ui_stillness))
            val form = column().apply { setPadding(dp(18), dp(8), dp(18), dp(18)) }
            val label = text("", 43f, bold = true).apply { gravity = Gravity.CENTER }
            val hint =
                text("", 16f).apply {
                    gravity = Gravity.CENTER
                    minLines = 3
                }
            val choice = row()
            form.addView(choice)
            form.addView(label)
            form.addView(hint)
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle(a.getString(R.string.ui_a_quiet_pause))
                    .setView(form)
                    .setNegativeButton(a.getString(R.string.ui_finish), null)
                    .create()
            var clock: CountDownTimer? = null
            fun start(n: Int) {
                clock?.cancel()
                prefs.edit().putInt("practiceMinutes", n).apply()
                choice.removeAllViews()
                options.forEach { (m, title) ->
                    choice.addView(
                        button(a.getString(R.string.ui_1_s_min, m), m == n) { start(m) }
                            .apply { contentDescription = a.getString(R.string.ui_1_s_2_s_min, title,m) },
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) },
                    )
                }
                hint.text =
                    when (n) {
                        1 -> a.getString(R.string.ui_exhale_nbreathe_at_your_own_pace)
                        3 -> a.getString(R.string.ui_focus_nnotice_the_ground_underfoot_the)
                        else -> a.getString(R.string.ui_stillness_nstay_here_for_a_moment)
                    }
                clock =
                    object : CountDownTimer(n * 60000L, 500) {
                            override fun onTick(left: Long) {
                                val s = (left + 999) / 1000
                                label.text = "%02d:%02d".format(s / 60, s % 60)
                            }

                            override fun onFinish() {
                                label.text = a.getString(R.string.ui_done_2)
                                hint.text = a.getString(R.string.ui_how_do_you_feel_now_you)
                                choice.removeAllViews()
                                for (response in listOf(a.getString(R.string.ui_better), a.getString(R.string.ui_the_same), a.getString(R.string.ui_worse))) choice
                                    .addView(
                                        button(response) {
                                            store.put(
                                                JSONObject()
                                                    .put("kind", "practice")
                                                    .put("title", a.getString(R.string.ui_pause_1_s_min, n))
                                                    .put("note", response)
                                                    .put("source", a.getString(R.string.ui_self_report))
                                            )
                                            dialog.dismiss()
                                            refresh()
                                        },
                                        LinearLayout.LayoutParams(0, -2, 1f),
                                    )
                            }
                        }
                        .start()
            }
            dialog.setOnDismissListener { clock?.cancel() }
            dialog.show()
            start(prefs.getInt("practiceMinutes", 1))
        }
}
