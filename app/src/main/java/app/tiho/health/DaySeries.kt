package app.tiho.health

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

internal enum class Metric(val key: String, private val russianTitle: String, private val russianUnit: String) {
    SLEEP("sleep", "Сон", "ч"),
    STEPS("steps", "Шаги", "шагов"),
    MOOD("mood", "Самочувствие", "/ 5"),
    ENERGY("energy", "Энергия", "/ 5"),
    STRESS("stress", "Напряжение", "/ 5");

    val title get() = localText(russianTitle, when(this) {
        SLEEP -> "Sleep"
        STEPS -> "Steps"
        MOOD -> "Well-being"
        ENERGY -> "Energy"
        STRESS -> "Stress"
    })
    val unit get() = localText(russianUnit,when(this) {
        SLEEP -> "h"
        STEPS -> "steps"
        else -> "/ 5"
    })

    val score
        get() = unit == "/ 5"

    fun display(value: Double): String =
        if (this == STEPS) String.format(Locale.ROOT, "%.0f", value)
        else String.format(Locale.getDefault(), "%.1f", value).removeSuffix(",0").removeSuffix(".0")

    fun withUnit(value: Double) = "${display(value)} $unit"
}

internal data class Reading(val value: Double, val source: String, val ids: List<String>)

internal class Series(
    val metric: Metric,
    val samples: Map<LocalDate, Reading>,
    val days: Int,
    val today: LocalDate,
) {
    val start = today.minusDays(days - 1L)
    val current = samples.filterKeys { it in start..today }
    val previous = samples.filterKeys { it >= start.minusDays(days.toLong()) && it < start }
    val last = samples.keys.maxOrNull()
    val enough = current.size >= 3 && previous.size >= 3

    fun average() = current.values.map { it.value }.average()

    fun previousAverage() = previous.values.map { it.value }.average()

    fun line(): String {
        if (current.isEmpty()) return localText("${metric.title} · нет данных", "${metric.title} · no data")
        val comparison =
            when {
                enough -> localText("раньше ${metric.readable(previousAverage())} за ${previous.size} дн.", "previously ${metric.readable(previousAverage())} over ${previous.size} days")
                previous.isEmpty() -> localText("ранее нет данных", "no earlier data")
                else -> localText("мало данных для сравнения", "too few entries to compare")
            }
        return localText("${metric.title} · ${metric.readable(average())}\n${current.size} из $days дн. · $comparison", "${metric.title} · ${metric.readable(average())}\n${current.size} of $days days · $comparison")
    }

    fun caption() =
        when {
            current.isEmpty() -> localText("Нет отметок", "No entries")
            enough -> localText("Было ${metric.readable(previousAverage())} · ${previous.size}/$days дн.", "Previously ${metric.readable(previousAverage())} · ${previous.size}/$days days")
            else -> localText("Сравнения пока нет", "No comparison yet")
        }
}

internal data class Pairing(
    val input: Series,
    val rating: Series,
    val dates: List<LocalDate>,
    val split: Int,
) {
    val available
        get() = split in 3..(dates.size - 3)

    val label
        get() = input.metric.title + localText(" и ", " and ") + rating.metric.title.lowercase()

    fun group(high: Boolean): String {
        val group = if (high) dates.drop(split) else dates.take(split)
        val min = input.current.getValue(group.first()).value
        val max = input.current.getValue(group.last()).value
        val unit = input.metric.unit
        val range =
            if (min == max) input.metric.display(min)
            else input.metric.display(min) + "–" + input.metric.display(max)
        val mean = group.map { rating.current.getValue(it).value }.average()
        return localText("$range $unit  ·  ${rating.metric.withUnit(mean)}  ·  ${group.size} дн.", "$range $unit  ·  ${rating.metric.withUnit(mean)}  ·  ${group.size} days")
    }
}

/** Calendar days in the local zone. No interpolation, source summing or guessed missing days. */
internal class DaySeries(
    rows: List<JSONObject>,
    val days: Int,
    val today: LocalDate = LocalDate.now(),
) {
    val from = today.minusDays(days - 1L)
    private val byKind = rows.groupBy { it.optString("kind") }
    private val cache = mutableMapOf<Metric, Series>()

    operator fun get(metric: Metric) =
        cache.getOrPut(metric) {
            val groups =
                byKind[metric.key]
                    .orEmpty()
                    .mapNotNull { r ->
                        val value = r.optDouble("value")
                        if (!value.isFinite() || value < 0 || (metric.score && value !in 1.0..5.0))
                            return@mapNotNull null
                        val date =
                            runCatching { LocalDate.parse(r.optString("date")) }.getOrNull()
                                ?: return@mapNotNull null
                        if (date > today) return@mapNotNull null
                        date to r
                    }
                    .groupBy({ it.first }, { it.second })
            val samples =
                groups.mapValues { (_, items) ->
                    val manual =
                        items.filter {
                            !it.optString("id").startsWith("hc-") || it.optBoolean("userEdited")
                        }
                    val source = manual.ifEmpty { items }
                    val picked =
                        if (metric.score) source else listOf(source.maxBy { it.optDouble("value") })
                    val value = picked.map { it.optDouble("value") }.average()
                    val names =
                        picked.map { it.optString("source").ifBlank { localText("Ручная запись", "Manual entry") } }.distinct()
                    Reading(value, names.joinToString(" / "), picked.map { it.getString("id") })
                }
            Series(metric, samples, days, today)
        }

    fun populated() = Metric.entries.map { get(it) }.filter { it.current.isNotEmpty() }

    val lastDay
        get() = Metric.entries.mapNotNull { get(it).last }.maxOrNull()

    fun summary(): String {
        val lines = populated().map { it.line() }.toMutableList()
        val active =
            byKind["activity"]
                .orEmpty()
                .map { it.optString("date") }
                .filter { it in from.toString()..today.toString() }
                .distinct()
        if (active.isNotEmpty()) lines.add(localText("Дней с занятиями · ${active.size}", "Days with activity · ${active.size}"))
        return lines.joinToString("\n\n").ifBlank {
            localText("За этот период нет отметок. Пропущенные дни не считаем нулевыми.", "No entries in this period. Missing days never count as zero.")
        }
    }

    /** Closest balanced split on an actual boundary. Equal observations stay in the same group. */
    private fun pair(input: Metric, outcome: Metric): Pairing {
        val a = get(input)
        val b = get(outcome)
        val dates =
            a.current.keys
                .intersect(b.current.keys)
                .sortedWith(compareBy<LocalDate> { a.current.getValue(it).value }.thenBy { it })
        val split =
            (3..(dates.size - 3))
                .filter { i ->
                    val left = a.current.getValue(dates[i - 1]).value
                    val right = a.current.getValue(dates[i]).value
                    a.metric.display(left) != a.metric.display(right)
                }
                .minByOrNull { kotlin.math.abs(dates.size - 2 * it) } ?: -1
        return Pairing(a, b, dates, split)
    }

    fun pairs() =
        listOf(Metric.SLEEP, Metric.STEPS).flatMap { factor ->
            listOf(Metric.MOOD, Metric.ENERGY, Metric.STRESS).map { pair(factor, it) }
        }

    fun period(): String {
        val pattern = if (from.year != today.year) "d MMM yyyy" else "d MMM"
        val fmt = DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
        return from.format(fmt) + " – " + today.format(fmt)
    }
}
