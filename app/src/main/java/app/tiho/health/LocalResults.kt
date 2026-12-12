package app.tiho.health

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import org.json.JSONObject

/** Conservative machine-readable rows only. No OCR, unit conversion or interpretation. */
internal object LocalResults {
    private val measured =
        Regex(
            """(?iu)\b(?:(?:sample|collection|test)\s+date|date\s+(?:collected|tested)|дата\s+(?:исследования|анализа|измерения|взятия(?:\s+(?:материала|биоматериала|крови))?|выполнения(?:\s+исследования)?))\s*[:–-]?\s*(\d{4}-\d{2}-\d{2}|\d{2}\.\d{2}\.\d{4})\b"""
        )
    private val ruDate =
        DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
    private const val NUM = """[+-]?\d{1,7}(?:[.,]\d{1,6})?"""
    private const val UNIT =
        """(?:%|(?:[мкнпфµμu]*г|[кмµμu]*моль|ммоль|ед|ме|[мк]*ед|[мк]*ме|[munpµμ]*g|[munµμ]*mol|[mµμ]*iu|[mµμ]*u|10[\^⁰¹²³⁴⁵⁶⁷⁸⁹\d]{1,3})\s*/\s*(?:дл|мл|л|ml|dl|l)|мм/ч|сек|фл|пг|fl|pg)"""
    private val row =
        Regex(
            """(?iu)^([\p{L}][\p{L}\p{N} ().,/+%–\-]{1,82}?)\s*[:|]?\s+([<>≤≥]?\s*$NUM)\s*[*↑↓]?\s*([^\s].{0,22}?)\s*(?:[|(]?\s*((?:$NUM\s*[-–—]\s*$NUM)|(?:[<>≤≥]\s*$NUM))\s*\)?)?$"""
        )
    private val unit = Regex("(?iu)^$UNIT$")

    fun parse(pages: List<String>): List<JSONObject> {
        val dates =
            pages
                .flatMap { page -> measured.findAll(page).map { it.groupValues[1] }.toList() }
                .distinct()
        val date =
            dates
                .singleOrNull()
                ?.let { value ->
                    runCatching {
                            LocalDate.parse(
                                    value,
                                    if ('.' in value) ruDate else DateTimeFormatter.ISO_LOCAL_DATE,
                                )
                                .toString()
                        }
                        .getOrNull()
                }
                .orEmpty()
        return pages
            .flatMapIndexed { index, text ->
                text
                    .lineSequence()
                    .mapNotNull { raw ->
                        if (raw.length > 240) return@mapNotNull null
                        val line =
                            raw.replace('\u00a0', ' ')
                                .replace('\u202f', ' ')
                                .trim()
                                .replace(Regex("""\s+"""), " ")
                        val match = row.matchEntire(line) ?: return@mapNotNull null
                        val (name, value, units, range) = match.destructured
                        if (!unit.matches(units) || name.count { it.isLetter() } < 2)
                            return@mapNotNull null
                        JSONObject()
                            .put("title", name.trim())
                            .put("value", value.trim())
                            .put("unit", units)
                            .put("refText", range)
                            .put("resultDate", date)
                            .put("sourcePage", index + 1)
                    }
                    .toList()
            }
            .distinctBy {
                listOf(
                    it.getString("title"),
                    it.getString("value"),
                    it.getString("unit"),
                    it.getString("refText"),
                    it.getString("resultDate"),
                )
            }
    }
}
