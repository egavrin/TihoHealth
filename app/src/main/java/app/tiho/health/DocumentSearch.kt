package app.tiho.health

import android.util.LruCache
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject

/** Search queries and offsets live only in the open library. The opt-in page index is separate. */
internal object LocalText {
    private val joinHyphen = Regex("""(?<=\p{L})[-‐][ \t]*[\r\n]+\s*(?=\p{L})""")
    private val blanks = Regex("""[\p{Z}\s\p{Cc}\p{Cf}]+""")
    private val decimal = Regex("""(?<=\d),(?=\d)""")

    fun plain(value: String) =
        blanks.replace(joinHyphen.replace(value.replace("\u00ad", ""), ""), " ").trim()

    /** Mark shortened previews and use a nearby sentence or word boundary when possible. */
    fun opening(value: String, limit: Int): String {
        val clean = plain(value)
        if (clean.length <= limit) return clean
        val lastWord = clean.lastIndexOf(' ', limit)
        val sentence =
            (limit - 1 downTo limit * 2 / 3).firstOrNull {
                clean[it] in ".?!。" && clean[it + 1].isWhitespace()
            }
        val end =
            when {
                sentence != null -> sentence + 1
                lastWord > 0 -> lastWord
                clean[limit - 1].isHighSurrogate() -> limit - 1
                else -> limit
            }
        return clean.take(end).trimEnd() + " …"
    }

    // Keep character offsets identical between the visible excerpt and its searchable form.
    fun fold(text: String): String =
        decimal.replace(
            buildString(text.length) {
                text.forEach { c ->
                    append(
                        when (val lower = c.lowercaseChar()) {
                            'ё' -> 'е'
                            else -> lower
                        }
                    )
                }
            },
            ".",
        )

    fun terms(value: String) = fold(plain(value)).split(' ').filter { it.isNotBlank() }.distinct()

    // Short Cyrillic terms such as «лён» should not find the middle of «вымышленный».
    fun position(value: String, word: String): Int {
        var at = value.indexOf(word)
        if (word.length <= 3 && word.all { it.isLetter() }) {
            while (at > 0 && value[at - 1].isLetter()) at = value.indexOf(word, at + 1)
        }
        return at
    }

    fun excerpt(value: String, words: List<String>): String? {
        val clean = plain(value)
        val normalized = fold(clean)
        val first = words.minOfOrNull { position(normalized, it) } ?: 0
        if (first < 0) return null
        val left = (first - 45).coerceAtLeast(0)
        val start =
            if (left < 22) 0
            else clean.lastIndexOf(' ', left).takeIf { it >= left - 22 }?.plus(1) ?: left
        val limit =
            (start + maxOf(160, first - start + (words.maxOfOrNull { it.length } ?: 0)))
                .coerceAtMost(clean.length)
        val end =
            if (limit == clean.length) limit
            else
                clean.lastIndexOf(' ', limit).takeIf {
                    it >= limit - 20 && it > first + (words.maxOfOrNull { w -> w.length } ?: 0)
                } ?: limit
        return (if (start == 0) "" else "…") +
            clean.substring(start, end).trim() +
            (if (end < clean.length) "…" else "")
    }
}

internal class DocumentSearch(private val a: MainActivity) {
    data class Hit(val record: JSONObject, val page: Int, val pages: Int, val excerpt: String)

    data class Progress(
        val hits: List<Hit>,
        val checked: Int,
        val total: Int,
        val noText: Int,
        val unreadable: Int,
        val partial: Int,
        val clipped: Boolean,
    )

    private val windows =
        object : LruCache<String, PdfInfo>(1_800_000) {
            override fun sizeOf(key: String, value: PdfInfo) =
                128 + value.pages.sumOf { it.length + 32 }
        }

    fun clear() = windows.evictAll()

    /**
     * Each window is at most eight pages. Keep the native parser in the existing isolated service.
     */
    suspend fun find(docs: List<JSONObject>, terms: List<String>, report: (Progress) -> Unit) {
        val matches = mutableListOf<Hit>()
        var noText = 0
        var unreadable = 0
        var partial = 0
        var clipped = false
        var lastReport = 0L
        for ((i, source) in docs.withIndex()) {
            currentCoroutineContext().ensureActive()
            val file = File(a.filesDir, "sources/" + source.getString("photo"))
            var start = 0
            var hasText = false
            var limited = false
            var emptyPage = false
            try {
                val saved =
                    withContext(Dispatchers.IO) { DocumentQueue.pages(a, source.getString("id")) }
                do {
                    val id = source.getString("id") + "#" + start
                    val info =
                        if (saved != null && start < saved.pages.size)
                            PdfInfo(
                                saved.count,
                                saved.pages.subList(start, minOf(start + 8, saved.pages.size)),
                                saved.partial,
                            )
                        else
                            windows.get(id)
                                ?: PdfFiles.read(a, file, start).also { windows.put(id, it) }
                    require(info.pages.isNotEmpty())
                    limited = limited || info.partial || info.count > MAX_PAGES
                    val found =
                        withContext(Dispatchers.Default) {
                            info.pages.mapIndexedNotNull { offset, text ->
                                ensureActive()
                                if (text.isBlank()) {
                                    emptyPage = true
                                    return@mapIndexedNotNull null
                                }
                                hasText = true
                                val excerpt =
                                    LocalText.excerpt(text, terms) ?: return@mapIndexedNotNull null
                                Hit(source, start + offset + 1, info.count, excerpt)
                            }
                        }
                    for (hit in found) {
                        if (matches.size < MAX_RESULTS) matches.add(hit) else clipped = true
                    }
                    start += info.pages.size
                } while (start < minOf(info.count, MAX_PAGES))
                if (!hasText) noText++ else if (limited || emptyPage) partial++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                unreadable++
            }
            currentCoroutineContext().ensureActive()
            val now = android.os.SystemClock.elapsedRealtime()
            if (i == docs.lastIndex || now - lastReport >= 170L) {
                report(
                    Progress(
                        matches.toList(),
                        i + 1,
                        docs.size,
                        noText,
                        unreadable,
                        partial,
                        clipped,
                    )
                )
                lastReport = now
            }
        }
    }

    private companion object {
        const val MAX_PAGES = 128
        const val MAX_RESULTS = 80
    }
}
