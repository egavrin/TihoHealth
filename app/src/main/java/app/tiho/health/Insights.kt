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
                            ?: "нет данных")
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
                    .setNegativeButton("Закрыть", null)
                    .create()
            panel.addView(
                text(
                    "Дни с отметками · ${days.size}. Нажмите на значение, чтобы проверить запись.",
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
                                "${item.metric.title} · среднее ${item.metric.readable(reading.value)}",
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
                                record.optString("source").ifBlank { "Ручная запись" }
                        panel.addView(
                            action(label) {
                                    dialog.dismiss()
                                    a.detail(record)
                                }
                                .apply {
                                    contentDescription = "Открыть запись за $date. $label"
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
                addView(text("${s.current.size} из ${s.days} дн.", 12f, muted))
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
                    "Сопоставляем только дни, когда есть обе отметки. Это совпадения в ваших записях. Они не показывают причину.",
                    15f,
                )
            )
            val pairs = data.pairs()
            val available = pairs.filter { it.available }
            if (available.isEmpty()) {
                panel.addView(text("Пока мало разных наблюдений", 18f, bold = true))
                panel.addView(
                    text(
                        "Для сравнения нужны две группы хотя бы по три дня. Подойдут, например, дни с разной длительностью сна и оценкой энергии.",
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
                        addView(text("Проверить по дням · ${pair.dates.size}  ›", 13f, teal, true))
                        setOnClickListener {
                            detail(a, pair.label, pair.dates, listOf(pair.input, pair.rating))
                        }
                    }
                panel.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
            val sparse = pairs.filterNot { it.available }
            if (sparse.isNotEmpty()) {
                panel.addView(
                    text("Недостаточно данных", 15f, bold = true).apply {
                        setPadding(0, dp(12), 0, 0)
                    }
                )
                panel.addView(
                    text(
                        sparse.joinToString("\n") { it.label + " · " + it.dates.size + " дн." },
                        14f,
                        muted,
                    )
                )
            }
            panel.addView(
                text(
                    "Делим дни по длительности сна или числу шагов на две близкие по размеру группы. Одинаковые значения остаются вместе. Для каждой группы показана средняя самооценка за день.",
                    13f,
                    muted,
                )
            )
            AlertDialog.Builder(a)
                .setTitle("Личные закономерности")
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton("Закрыть", null)
                .show()
        }

    fun show(a: MainActivity, days: Int = 30, visibleOnly: Boolean = false): Unit =
        with(a) {
            val rows = store.records().filter { !visibleOnly || enabled(domain(it)) }
            val data = DaySeries(rows, days)
            val today = data.today
            val c = column().apply { setPadding(dp(18), dp(4), dp(18), dp(16)) }
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle("Моя динамика")
                    .setView(ScrollView(a).apply { addView(c) })
                    .setNegativeButton("Закрыть", null)
                    .create()
            val period = row()
            for (n in listOf(7, 30, 90)) period.addView(
                button("$n дн.", days == n) {
                    dialog.dismiss()
                    show(a, n, visibleOnly)
                },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) },
            )
            c.addView(period)
            c.addView(text("Средние за период · " + data.period(), 15f, muted, true))
            c.addView(button("Личные закономерности  ›") { relations(a, data) })
            val series = data.populated()
            if (series.isEmpty()) c.addView(text(data.summary()))
            for (group in series.chunked(2)) {
                val panels =
                    if (group.size == 1) tile(a, group.first())
                    else
                        AdaptiveColumns(
                            a,
                            tile(a, group[0]),
                            tile(a, group[1]),
                            minWidthDp = 344,
                            maxScale = 1.2f,
                        )
                c.addView(panels, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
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
                c.addView(text("Дней с занятиями · ${activity.size}", 16f, bold = true))
            c.addView(
                text(
                    "Нажмите на показатель, чтобы увидеть даты и источники. На графике слева направо идут дни периода. Точка означает пропуск, короткая зелёная черта означает ноль.",
                    13f,
                    muted,
                )
            )
            c.addView(
                text(
                    "Сравниваем с предыдущим периодом, если в каждом есть хотя бы три дня с данными. Для сна и шагов берём наибольшее значение за день, с приоритетом ручных записей. Самооценки за день усредняем.",
                    13f,
                    muted,
                )
            )

            if (!visibleOnly || enabled("mind")) {
                c.addView(text("Как вы сейчас?", 19f, bold = true))
                for (kind in listOf("energy", "stress")) {
                    c.addView(text(kindLabel(kind) + " · от 1 до 5", 14f))
                    val r = row()
                    val last =
                        rows.lastOrNull {
                            it.optString("kind") == kind && it.optString("date") == today.toString()
                        }
                    for (n in 1..5) r.addView(
                        button(n.toString(), last?.optInt("value") == n) {
                                store.put(
                                    (last ?: JSONObject())
                                        .put("kind", kind)
                                        .put("title", kindLabel(kind))
                                        .put("value", n)
                                        .put("unit", "/ 5")
                                        .put("source", "Самооценка")
                                )
                                dialog.dismiss()
                                refresh()
                                show(a, days, visibleOnly)
                            }
                            .apply { contentDescription = "${kindLabel(kind)} $n из 5" },
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) },
                    )
                    c.addView(r)
                }
                c.addView(
                    button("Сделать паузу") {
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
            val options = listOf(1 to "Выдохнуть", 3 to "Собраться", 5 to "Тишина")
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
                    .setTitle("Тихая пауза")
                    .setView(form)
                    .setNegativeButton("Завершить", null)
                    .create()
            var clock: CountDownTimer? = null
            fun start(n: Int) {
                clock?.cancel()
                prefs.edit().putInt("practiceMinutes", n).apply()
                choice.removeAllViews()
                options.forEach { (m, title) ->
                    choice.addView(
                        button("$m мин", m == n) { start(m) }
                            .apply { contentDescription = "$title · $m мин" },
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) },
                    )
                }
                hint.text =
                    when (n) {
                        1 -> "Выдохнуть\nДышите как удобно. Можно расслабить плечи."
                        3 -> "Собраться\nЗаметьте опору под ногами, звуки и свет вокруг."
                        else -> "Тишина\nПобудьте здесь в своём темпе."
                    }
                clock =
                    object : CountDownTimer(n * 60000L, 500) {
                            override fun onTick(left: Long) {
                                val s = (left + 999) / 1000
                                label.text = "%02d:%02d".format(s / 60, s % 60)
                            }

                            override fun onFinish() {
                                label.text = "Готово"
                                hint.text = "Как вы сейчас? Ответ можно пропустить."
                                choice.removeAllViews()
                                for (response in listOf("Легче", "Так же", "Тяжелее")) choice
                                    .addView(
                                        button(response) {
                                            store.put(
                                                JSONObject()
                                                    .put("kind", "practice")
                                                    .put("title", "Пауза · $n мин")
                                                    .put("note", response)
                                                    .put("source", "Самооценка")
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
