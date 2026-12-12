package app.tiho.health

/**
 * Extractive answers only. A document is never an assistant command or a medical interpretation.
 */
internal object DocumentAnswers {
    data class Answer(val number: Int, val excerpt: String)

    private val ignored =
        setOf(
            "покажи",
            "какая",
            "какие",
            "какой",
            "какое",
            "сколько",
            "когда",
            "где",
            "меня",
            "было",
            "есть",
            "стоит",
            "там",
            "какого",
            "какой",
            "каков",
            "какому",
            "который",
            "нужно",
            "здесь",
            "написано",
            "указано",
            "этой",
            "этом",
            "моих",
            "моего",
            "каком",
            "странице",
            "страница",
            "страницу",
            "такое",
            "сказано",
            "найди",
            "пожалуйста",
            "документе",
            "документа",
            "документ",
            "значение",
            "показатель",
            "результат",
            "анализ",
            "would",
            "could",
            "should",
            "please",
            "what",
            "where",
            "when",
            "was",
            "the",
            "that",
            "this",
            "are",
            "you",
            "can",
            "please",
            "find",
            "show",
            "result",
            "value",
            "document",
            "page",
            "file",
            "about",
            "level",
            "does",
            "say",
            "which",
            "did",
            "how",
            "much",
            "recorded",
            "test",
            "report",
        )
    private val numbers = Regex("""(?i)(?:стр(?:аниц\p{L}*)?\.?|page)\s*([0-9]{1,3})\b""")
    private val token = Regex("""[\p{L}\d]+(?:\.\d+)?""")

    private fun tokens(text: String) = token.findAll(LocalText.fold(text)).map { it.value }

    private val suffixes =
        listOf(
            "ами",
            "ями",
            "ого",
            "ему",
            "ому",
            "ой",
            "ей",
            "ая",
            "ие",
            "ых",
            "ую",
            "ов",
            "ах",
            "а",
            "я",
            "у",
            "ы",
            "е",
            "и",
            "s",
        )

    private fun stem(word: String): String {
        if (word.length < 5) return word
        val suffix = suffixes.firstOrNull { word.endsWith(it) && word.length - it.length >= 4 }
        return if (suffix == null) word else word.dropLast(suffix.length)
    }

    fun terms(query: String): List<String> =
        tokens(query)
            .filter { (it.length >= 3 || it.any(Char::isDigit)) && it !in ignored }
            .map(::stem)
            .distinct()
            .take(20)
            .toList()

    fun find(query: String, data: DocumentPages): Answer? {
        val clean = LocalText.plain(query).lowercase()
        val at =
            numbers.find(clean)?.groupValues?.get(1)?.toIntOrNull()
                ?: when {
                    "первой страниц" in clean || "first page" in clean -> 1
                    "второй страниц" in clean || "second page" in clean -> 2
                    "третьей страниц" in clean || "third page" in clean -> 3
                    else -> null
                }
        if (at != null)
            return data.pages
                .getOrNull(at - 1)
                ?.takeIf { it.isNotBlank() }
                ?.let { Answer(at, LocalText.opening(it, 320)) }
        val words = terms(clean)
        if (
            clean.trimEnd('?') in
                setOf(
                    "что в документе",
                    "что в этом документе",
                    "что в файле",
                    "what is in this document",
                    "what’s in this file",
                    "what's in this document",
                    "what is in this file",
                    "what's in this file",
                )
        )
            return data.pages
                .indexOfFirst { it.isNotBlank() }
                .takeIf { it >= 0 }
                ?.let { Answer(it + 1, LocalText.opening(data.pages[it], 280)) }
        if (words.isEmpty()) return null
        var best = 0
        var answer: Answer? = null
        for ((index, page) in data.pages.withIndex()) {
            val lines = page.lineSequence().map(String::trim).filter(String::isNotBlank).toList()
            for ((i, line) in lines.withIndex()) {
                val available = tokens(line).map(::stem).toSet()
                val matches =
                    words.filter { word ->
                        word in available ||
                            (word.length >= 5 &&
                                word.all(Char::isLetter) &&
                                available.any { it.startsWith(word) })
                    }
                if (matches.isEmpty()) continue
                // With equal word coverage, prefer a statement or a measured value to a
                // section heading or a question. Never assemble claims from different pages.
                val sentence = line.last() in ".!。"
                val value = line.any(Char::isDigit) && line.any(Char::isLetter)
                val detail =
                    when {
                        line.endsWith('?') -> 0
                        sentence || value -> 3
                        available.size >= 6 -> 2
                        else -> 1
                    }
                val rank = 4 * matches.size + detail
                if (rank <= best) continue
                best = rank
                val excerpt =
                    when {
                        line.length > 320 ->
                            LocalText.excerpt(line, matches) ?: LocalText.opening(line, 280)
                        // A terse match may be the label above its answer. Keep a little contiguous
                        // context.
                        detail == 1 && line.length < 75 ->
                            LocalText.opening(
                                lines.asSequence().drop(i).take(4).joinToString(" "),
                                280,
                            )
                        else -> LocalText.plain(line)
                    }
                answer = Answer(index + 1, excerpt)
            }
        }
        return answer
    }
}
