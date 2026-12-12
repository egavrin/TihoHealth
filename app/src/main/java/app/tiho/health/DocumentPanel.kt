package app.tiho.health

import android.view.View
import android.widget.LinearLayout
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The same conversation gets a source column. Background changes never re-create its editor. */
internal class DocumentPanel(private val a: MainActivity, private val source: JSONObject) {
    private val id = source.getString("id")
    private val documentTitle = source.optString("title")
    private val queue = DocumentQueue
    private val flow = DocumentFlow(a)

    fun render(
        left: LinearLayout,
        side: LinearLayout,
        selectedId: String?,
        temporary: String?,
        focus: () -> Unit,
    ) =
        with(a) {
            val header = column()
            val context = column()
            val content = column()
            val state =
                text("", 16f, Paper.pine, true).apply {
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                }
            header.addView(state)
            header.addView(heading(documentTitle, 25f))
            val info = text("", 14f, Paper.muted)
            header.addView(info)
            left.addView(header)
            val messages =
                store.records().filter { it.has("originalText") && it.optString("sourceId") == id }
            val message =
                when {
                    temporary != null -> JSONObject().put("originalText", temporary)
                    selectedId == null -> messages.lastOrNull()
                    else -> messages.find { it.optString("id") == selectedId }
                }
            val query = message?.optString("originalText").orEmpty()
            val question = LocalIntake.asksForInformation(query)
            if (message != null) {
                left.addView(
                    text(
                            message.optString("originalText").ifBlank {
                                getString(R.string.saved_audio)
                            },
                            18f,
                        )
                        .apply {
                            setTextIsSelectable(true)
                            setPadding(0, dp(10), 0, dp(6))
                        }
                )
                if (message.optString("audio").isNotBlank()) {
                    left.addView(
                        action(words("Прослушать", "Play recording"), R.drawable.ic_play) {
                            listen(java.io.File(filesDir, "sources/" + message.getString("audio")))
                        }
                    )
                }
            }
            left.addView(content)
            left.addView(
                action(
                    if (message == null) getString(R.string.ask_file)
                    else words("Задать ещё вопрос", "Ask another question"),
                    R.drawable.ic_write,
                    false,
                    focus,
                )
            )
            val preview = column()
            side.addView(preview)
            side.addView(context)
            if (store.records().any { CareLinks.waiting(it) || id in CareLinks.ids(it) }) {
                links.fromDocument(side, source)
            }
            side.addView(
                action(words("Действия с файлом", "File options"), R.drawable.ic_dots) {
                    labs.details(source)
                }
            )
            side.addView(
                action(words("Все документы", "All documents"), R.drawable.ic_paper) { labs.show() }
            )

            fun original(page: Int = 1, count: Int = 1) =
                action(
                    if (count > 1)
                        words("Оригинал · стр. $page из $count", "Original · page $page of $count")
                    else getString(R.string.open_original),
                    R.drawable.ic_paper,
                ) {
                    labs.preview(source, page)
                }

            fun draw(
                phase: ReviewPhase,
                pages: DocumentPages?,
                rows: List<DocumentReview.Row>,
                answer: DocumentAnswers.Answer?,
            ) {
                state.text = phase.label(a)
                val pageCount = pages?.count ?: 1
                val count = pages?.pages?.count { it.isNotBlank() } ?: 0
                val medium =
                    if (source.optString("mime") == "application/pdf") "PDF"
                    else words("Фото", "Photo")
                val read =
                    if (pages == null) ""
                    else
                        words(
                            " · прочитано $count из $pageCount стр.",
                            " · read $count of $pageCount pages",
                        )
                val origin = if (pages?.scanned.isNullOrEmpty()) "" else " · OpenAI"
                info.text = "$medium · " + dateLabel(source.optString("date")) + read + origin
                content.removeAllViews()
                context.removeAllViews()
                preview.removeAllViews()
                when {
                    question && answer != null -> {
                        content.addView(eyebrow(words("Из текста документа", "From this document")))
                        content.addView(
                            text(answer.excerpt, 18f).apply { setTextIsSelectable(true) }
                        )
                        content.addView(original(answer.number, pageCount))
                        if (source.optString("mime") == "application/pdf") {
                            val page = answer.number
                            val file =
                                java.io.File(filesDir, "sources/" + source.getString("photo"))
                            preview.addView(
                                pageThumbnail(file, page, pageCount) { labs.preview(source, page) }
                            )
                        }
                    }
                    question && !phase.running -> {
                        content.addView(
                            text(
                                words(
                                    "В прочитанной части совпадения нет. Попробуйте слово с бланка.",
                                    "No match in the text I could read. Try a word from the page.",
                                ),
                                16f,
                            )
                        )
                    }
                    !question && message != null ->
                        content.addView(
                            text(
                                words(
                                    "Заметка связана с оригиналом.",
                                    "This note is linked to the original.",
                                ),
                                15f,
                                Paper.muted,
                            )
                        )
                }
                if (phase.running) {
                    context.addView(
                        text(
                            words(
                                "Можно закрыть приложение. Результат останется у документа.",
                                "You can leave. The review stays with this file.",
                            ),
                            16f,
                            Paper.muted,
                        )
                    )
                    context.addView(
                        action(words("Остановить разбор", "Stop review"), arrow = false) {
                            queue.stop(a, id)
                        }
                    )
                }
                var originalPage = 1
                if (rows.isNotEmpty()) {
                    context.addView(
                        eyebrow(words("Для сверки · ${rows.size}", "For review · ${rows.size}"))
                    )
                    for (row in rows.take(3)) {
                        val v = row.data
                        val page = v.optInt("sourcePage", 1)
                        val line =
                            listOf(v.optString("title"), v.optString("value"), v.optString("unit"))
                                .joinToString(" ")
                        context.addView(
                            action(
                                line + words(" · стр. $page", " · p. $page"),
                                R.drawable.ic_paper,
                            ) {
                                labs.preview(source, page)
                            }
                        )
                    }
                    context.addView(
                        text(
                            words(
                                "Пока только черновик. Сверьте с оригиналом.",
                                "Draft only. Check against the original.",
                            ),
                            14f,
                            Paper.muted,
                        )
                    )
                    context.addView(
                        action(
                            words("Сверить и добавить показатели", "Check and add results"),
                            R.drawable.ic_plus,
                        ) {
                            DocumentReview(a).show(rows, emptyList())
                        }
                    )
                } else if (pages?.hasText == true && !question) {
                    val index = pages.pages.indexOfFirst { it.isNotBlank() }
                    originalPage = index + 1
                    context.addView(
                        eyebrow(words("Фрагмент · стр. ${index+1}", "Excerpt · page ${index+1}"))
                    )
                    context.addView(
                        text(LocalText.opening(pages.pages[index], 255), 16f).apply {
                            setTextIsSelectable(true)
                        }
                    )
                }
                if (answer == null || !question) context.addView(original(originalPage, pageCount))
                if (
                    phase == ReviewPhase.SAVED ||
                        phase == ReviewPhase.CANCELLED ||
                        phase == ReviewPhase.INTERRUPTED ||
                        phase == ReviewPhase.UNREADABLE ||
                        phase == ReviewPhase.FAILED ||
                        phase == ReviewPhase.OFFLINE
                )
                    context.addView(
                        action(words("Прочитать на телефоне", "Read on this device")) {
                            flow.reread(source)
                        }
                    )
                val unread = pages != null && pages.pages.any { it.isBlank() }
                if (!phase.running && unread && pageCount <= DocumentReader.CLOUD_LIMIT) {
                    val missing = pages!!.pages.count { it.isBlank() }
                    context.addView(
                        action(
                            words(
                                "Прочитать в OpenAI · $missing стр.",
                                "Read with OpenAI · $missing " +
                                    if (missing == 1) "page" else "pages",
                            )
                        ) {
                            flow.cloud(source)
                        }
                    )
                    context.addView(
                        text(
                            words(
                                "Только непрочитанные страницы. Запрос оплачивается по вашему ключу.",
                                "Only unread pages. Billed to your API key.",
                            ),
                            14f,
                            Paper.muted,
                        )
                    )
                } else if (unread && pageCount > DocumentReader.CLOUD_LIMIT) {
                    context.addView(
                        text(
                            words(
                                "Часть страниц без текста. Разбор сканов доступен для файлов до 8 страниц.",
                                "Some pages have no text. Cloud scan review supports files up to 8 pages.",
                            ),
                            15f,
                            Paper.muted,
                        )
                    )
                }
                if (phase == ReviewPhase.UNREADABLE)
                    context.addView(
                        text(
                            words(
                                "Попросите копию без пароля. Можно оставить заметку к оригиналу.",
                                "Ask for an unlocked copy. You can still add a note to this file.",
                            ),
                            15f,
                        )
                    )
            }

            state.text = queue.phase(a, id).label(a)
            header.doOnAttach {
                val observe =
                    lifecycleScope.launch {
                        var shown: ReviewPhase? = null
                        queue.updates.collectLatest {
                            val next = queue.phase(a, id)
                            if (shown == next && !next.running) return@collectLatest
                            val (pages, rows, answer) =
                                withContext(Dispatchers.IO) {
                                    val data = queue.pages(a, id)
                                    Triple(
                                        data,
                                        data?.drafts(source).orEmpty(),
                                        if (question && data != null)
                                            DocumentAnswers.find(query, data)
                                        else null,
                                    )
                                }
                            if (header.isAttachedToWindow) {
                                draw(next, pages, rows, answer)
                                shown = next
                            }
                        }
                    }
                header.doOnDetach { observe.cancel() }
            }
            preview
        }
}
