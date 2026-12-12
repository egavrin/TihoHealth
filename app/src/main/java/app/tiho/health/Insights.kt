package app.tiho.health

import android.app.AlertDialog
import android.os.CountDownTimer
import android.view.Gravity
import android.widget.*
import java.time.LocalDate
import java.util.Locale
import org.json.JSONObject

object Insights {
    private val kinds =
        listOf(
            "sleep" to "ч сна",
            "steps" to "шагов",
            "mood" to "самочувствие из 5",
            "energy" to "энергия из 5",
            "stress" to "напряжение из 5",
        )

    private fun daily(rows: List<JSONObject>, kind: String): Map<LocalDate, Double> =
        rows
            .filter { it.optString("kind") == kind && it.optDouble("value").isFinite() }
            .groupBy { LocalDate.parse(it.getString("date")) }
            .mapValues { (_, items) ->
                val manual = items.filterNot { it.optString("id").startsWith("hc-") }
                val chosen = manual.ifEmpty { items }
                if (kind == "sleep" || kind == "steps") chosen.maxOf { it.getDouble("value") }
                else chosen.map { it.getDouble("value") }.average()
            }

    private fun format(x: Double) =
        String.format(Locale.forLanguageTag("ru"), "%.1f", x).removeSuffix(",0")

    fun summary(rows: List<JSONObject>, days: Int): String {
        val today = LocalDate.now()
        val from = today.minusDays(days - 1L)
        val earlier = from.minusDays(days.toLong())
        val lines = mutableListOf<String>()
        for ((kind, label) in kinds) {
            val values = daily(rows, kind)
            val recent = values.filterKeys { it in from..today }.values
            if (recent.isEmpty()) continue
            val past = values.filterKeys { it >= earlier && it < from }.values
            val line = "${format(recent.average())} · $label\n${recent.size} из $days дн."
            lines.add(
                line +
                    if (past.isEmpty()) " · без сравнения"
                    else " · раньше ${format(past.average())} за ${past.size} дн."
            )
        }
        val activities =
            rows.filter {
                it.optString("kind") == "activity" &&
                    it.optString("date") in from.toString()..today.toString()
            }
        if (activities.isNotEmpty())
            lines.add(
                "Дней с занятиями · ${activities.map { it.optString("date") }.distinct().size}"
            )
        return lines.joinToString("\n\n").ifBlank {
            "Пока нет отметок за этот период. Можно начать с самочувствия или загрузить сон и движение."
        }
    }

    fun show(a: MainActivity, days: Int = 30): Unit =
        with(a) {
            val rows = store.records()
            val c = column().apply { setPadding(dp(20), dp(6), dp(20), dp(16)) }
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle("Моя динамика")
                    .setView(ScrollView(a).apply { addView(c) })
                    .setNegativeButton("Закрыть", null)
                    .create()
            val period = row()
            listOf(7, 30, 90).forEach { n ->
                period.addView(
                    button("$n дн.", days == n) {
                        dialog.dismiss()
                        show(a, n)
                    },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) },
                )
            }
            c.addView(period)
            c.addView(text("Средние за период", 19f, bold = true))
            c.addView(text(summary(rows, days)))
            c.addView(
                text(
                    "Сравнение с предыдущим периодом той же длины. Пропуски исключены. Для сна и шагов берём наибольшую запись дня, приоритет у ручных записей.",
                    12f,
                )
            )
            c.addView(text("Сон и самочувствие", 19f, bold = true))
            val sleep = daily(rows, "sleep")
            val mood = daily(rows, "mood")
            val today = LocalDate.now()
            val paired =
                sleep.keys
                    .intersect(mood.keys)
                    .filter { it in today.minusDays(days - 1L)..today }
                    .sorted()
            val threshold =
                paired.map { sleep.getValue(it) }.sorted().let { it.getOrNull(it.size / 2) ?: 0.0 }
            val (low, high) = paired.partition { sleep.getValue(it) < threshold }
            if (low.size >= 3 && high.size >= 3) {
                fun average(dates: List<LocalDate>) =
                    format(dates.map { mood.getValue(it) }.average())
                c.addView(
                    text(
                        "Сон короче ${format(threshold)} ч · ${average(low)}/5 (${low.size} дн.)\nОстальные ночи · ${average(high)}/5 (${high.size} дн.)\nЭто совпадение в записях, причинная связь не установлена."
                    )
                )
                c.addView(
                    button("Проверить по дням") {
                        AlertDialog.Builder(a)
                            .setTitle("Сон · самочувствие")
                            .setMessage(
                                paired.reversed().joinToString("\n") {
                                    "${dateLabel(it.toString())} · ${format(sleep.getValue(it))} ч · ${format(mood.getValue(it))}/5"
                                }
                            )
                            .setPositiveButton("Закрыть", null)
                            .show()
                    }
                )
            } else
                c.addView(
                    text(
                        "Совпадающих дней · ${paired.size}. Чтобы сравнить, отметьте самочувствие в дни с разной длительностью сна. Нужно хотя бы по три дня в каждой группе.",
                        14f,
                    )
                )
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
                            show(a, days)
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
