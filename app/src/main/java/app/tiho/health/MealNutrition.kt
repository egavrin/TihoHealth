package app.tiho.health

import java.math.BigDecimal
import java.math.RoundingMode
import org.json.JSONArray
import org.json.JSONObject

/** Only explicitly saved quantities enter the diary. Never extract numbers from old free text. */
internal enum class Nutrient(val key: String, private val ru:String, private val en:String) {
    ENERGY("kcal", "Энергия", "Energy"),
    PROTEIN("protein", "Белки", "Protein"),
    FAT("fat", "Жиры", "Fat"),
    CARBS("carbs", "Углеводы", "Carbs");

    val title get()=localText(ru,en)
    val unit get()=if(this==ENERGY) localText("ккал","kcal") else localText("г","g")
}

internal data class Amount(val low: BigDecimal, val high: BigDecimal) {
    operator fun plus(other: Amount) = Amount(low + other.low, high + other.high)

    fun scaled(percent: Int): Amount {
        val scale = percent.toBigDecimal().movePointLeft(2)
        return Amount(low * scale, high * scale)
    }

    fun text(): String {
        fun pretty(value: BigDecimal) = value.stripTrailingZeros().toPlainString().replace('.', ',')
        return if (low.compareTo(high) == 0) pretty(low) else pretty(low) + "–" + pretty(high)
    }

    fun summary(): String {
        // Keep the bounds of a range visible when rounding for a compact label.
        if (low.compareTo(high) != 0)
            return Amount(
                    low.setScale(1, RoundingMode.FLOOR),
                    high.setScale(1, RoundingMode.CEILING),
                )
                .text()
        if (low.signum() > 0 && low < BigDecimal("0.1")) return "<0,1"
        val rounded = low.setScale(1, RoundingMode.HALF_UP)
        return Amount(rounded, rounded).text()
    }

    fun json(): JSONArray = JSONArray().put(low.toDouble()).put(high.toDouble())

    companion object {
        private val syntax =
            Regex("""(\d{1,6}(?:[.,]\d{1,2})?)(?:\s*[-–—]\s*(\d{1,6}(?:[.,]\d{1,2})?))?""")

        fun parse(raw: String): Amount? {
            val fields = syntax.matchEntire(raw.trim())?.groupValues ?: return null
            val left = fields[1].replace(',', '.').toBigDecimalOrNull() ?: return null
            val right = fields[2].replace(',', '.').toBigDecimalOrNull() ?: left
            return if (left <= right) Amount(left.stripTrailingZeros(), right.stripTrailingZeros())
            else null
        }

        private fun number(value: Any?): BigDecimal? {
            if (value !is Number || !value.toDouble().isFinite()) return null
            return value.toString().toBigDecimalOrNull()?.stripTrailingZeros()?.takeIf {
                it.signum() >= 0 && it <= BigDecimal("999999.99") && it.scale() <= 2
            }
        }

        fun from(value: Any?): Amount? {
            if (value is Number) return number(value)?.let { Amount(it, it) }
            if (value !is JSONArray || value.length() != 2) return null
            val low = number(value.opt(0)) ?: return null
            val high = number(value.opt(1)) ?: return null
            return if (low <= high) Amount(low, high) else null
        }
    }
}

internal data class MealNutrition(
    val base: Map<Nutrient, Amount>,
    val percent: Int = 100,
    val source: String = "manual",
) {
    val portion: String
        get() = portions.getValue(percent)

    val sourceText: String
        get() =
            when (source) {
                "label" -> localText("С этикетки · распознано AI", "Label read by AI")
                "estimate" -> localText("Примерная оценка AI", "AI estimate")
                "adjusted" -> localText("Оценка AI · с вашими правками", "AI estimate · edited by you")
                else -> localText("Введено вручную", "Entered by hand")
            }

    fun portionDescription(): String =
        when (percent) {
            100 -> localText("1 порция", "1 serving")
            200 -> localText("2 порции", "2 servings")
            else -> localText("$portion порции", "$portion serving")
        }

    fun amounts() = base.mapValues { it.value.scaled(percent) }

    fun description(): String {
        val values = amounts()
        return listOfNotNull(
                values[Nutrient.ENERGY]?.let { it.summary() + localText(" ккал", " kcal") },
                Nutrient.entries
                    .drop(1)
                    .mapNotNull { n ->
                        values[n]?.let { n.title.first() + " " + it.summary() + localText(" г", " g") }
                    }
                    .joinToString("  ·  ")
                    .takeIf { it.isNotEmpty() },
            )
            .joinToString("\n")
    }

    fun json(): JSONObject =
        JSONObject().apply {
            put("portionPercent", percent)
            put("source", source)
            base.forEach { (key, value) -> put(key.key, value.json()) }
        }

    companion object {
        val portions = linkedMapOf(25 to "¼", 50 to "½", 100 to "1", 200 to "2")

        fun read(record: JSONObject?, draft: Boolean = false): MealNutrition? {
            if (record?.optString("kind") != "meal") return null
            val data = record.optJSONObject("nutrition") ?: return null
            val values =
                Nutrient.entries
                    .mapNotNull { key -> Amount.from(data.opt(key.key))?.let { key to it } }
                    .toMap()
            if (values.isEmpty()) return null
            val source =
                when {
                    data.optString("source") == "label" -> "label"
                    draft || data.optString("source") == "estimate" -> "estimate"
                    data.optString("source") == "adjusted" -> "adjusted"
                    else -> "manual"
                }
            val share =
                if (draft) 100
                else data.optInt("portionPercent", 100).takeIf { it in portions } ?: 100
            return MealNutrition(values, share, source)
        }

        fun unreviewed(r: JSONObject): Boolean =
            r.optString("kind") == "meal" &&
                (r.optBoolean("photoOnly") ||
                    (!r.has("photoOnly") &&
                        r.optString("source") == "Камера или галерея" &&
                        r.optString("title") == "Фото блюда" &&
                        !r.has("nutrition")))
    }
}

/** A missing nutrient has no contribution and no observation. A measured zero contributes both. */
internal class MealTotals(val entries: List<JSONObject>) {
    val meals = entries.filterNot(MealNutrition::unreviewed)
    val photos = entries.size - meals.size
    private val estimated = meals.mapNotNull { MealNutrition.read(it) }
    val covered = estimated.size
    val uncertain = estimated.any { it.source in setOf("estimate", "adjusted") }
    private val values = estimated.map { it.amounts() }

    fun lines(): Map<Nutrient, String> =
        Nutrient.entries
            .mapNotNull { key ->
                val samples = values.mapNotNull { it[key] }
                val sum = samples.reduceOrNull(Amount::plus) ?: return@mapNotNull null
                val coverage =
                    if (samples.size < covered) localText(" · ${samples.size} из ${meals.size}", " · ${samples.size} of ${meals.size}") else ""
                key to ("${sum.summary()} ${key.unit}" + coverage)
            }
            .toMap()
}
