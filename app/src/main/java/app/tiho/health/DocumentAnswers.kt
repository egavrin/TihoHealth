package app.tiho.health

/** Extractive answers only. A document is never an assistant command or a medical interpretation. */
internal object DocumentAnswers {
    data class Answer(val number: Int, val excerpt: String)

    private val ignored = setOf(
        "покажи","какая","какие","какой","какое","сколько","когда","где","меня","было","есть","стоит","там",
        "здесь","написано","указано","этой","этом","моих","моего","каком","странице","страница","страницу",
        "такое","сказано","найди","пожалуйста","документе","документа","документ","значение","показатель","результат","анализ",
        "what","where","when","was","the","that","this","are","you","can","please","find","show","result","value",
        "document","page","file","about","level","does","say","which","did","how","much","recorded","test","report"
    )
    private val numbers = Regex("""(?i)(?:стр(?:аниц\p{L}*)?\.?|page)\s*([0-9]{1,3})\b""")
    private val token = Regex("""[\p{L}\d]+(?:\.\d+)?""")
    private fun tokens(text: String) = token.findAll(LocalText.fold(text)).map { it.value }
    private fun stem(word: String): String {
        if (word.length < 5) return word
        val suffix = listOf("ами","ями","ого","ему","ому","ой","ая","ие","ая","ых","ую","ов","ах","ки","а","я","у","ы","е","и","s")
            .firstOrNull { word.endsWith(it) && word.length-it.length>=4 }
        return if (suffix == null) word else word.dropLast(suffix.length)
    }
    fun terms(query: String): List<String> =
        tokens(query).filter { (it.length >= 3 || it.any(Char::isDigit)) && it !in ignored }
            .map(::stem).distinct().take(20).toList()

    fun find(query: String, data: DocumentPages): Answer? {
        val clean = LocalText.plain(query).lowercase()
        val at = numbers.find(clean)?.groupValues?.get(1)?.toIntOrNull() ?: when {
            "первой страниц" in clean || "first page" in clean -> 1
            "второй страниц" in clean || "second page" in clean -> 2
            "третьей страниц" in clean || "third page" in clean -> 3
            else -> null
        }
        if (at != null) return data.pages.getOrNull(at-1)?.takeIf { it.isNotBlank() }?.let { Answer(at,LocalText.plain(it).take(320)) }
        val words = terms(clean)
        if (words.isEmpty() || clean.trimEnd('?') in setOf("что в документе", "what is in this document", "what’s in this file"))
            return data.pages.indexOfFirst { it.isNotBlank() }.takeIf { it>=0 }?.let { Answer(it+1, LocalText.plain(data.pages[it]).take(280)) }
        var best = 0
        var answer: Answer? = null
        for ((index,page) in data.pages.withIndex()) {
            for (line in page.lineSequence()) {
                if (line.isBlank()) continue
                val available = tokens(line).map(::stem).toSet()
                val matches = words.filter { word -> available.any { it == word || (word.length>=5 && it.startsWith(word)) } }
                if (matches.size > best) {
                    best = matches.size
                    val excerpt = if (line.length < 320) LocalText.plain(line)
                        else LocalText.excerpt(line,matches) ?: LocalText.plain(line).take(280)
                    answer = Answer(index+1,excerpt)
                }
            }
        }
        return answer
    }
}
