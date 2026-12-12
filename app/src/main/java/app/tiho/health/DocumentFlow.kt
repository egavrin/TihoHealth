package app.tiho.health

import android.app.AlertDialog
import androidx.core.content.edit
import org.json.JSONObject

/** One document preference. A previous origin allowlist is honored until this choice changes. */
internal class DocumentFlow(private val a: MainActivity) {
    private val prefs
        get() = a.getSharedPreferences("assistant", 0)

    fun settings() =
        with(a) {
            val options =
                arrayOf(
                    words("Только сохранить оригинал", "Save originals only"),
                    words("Читать на телефоне", "Read on this device"),
                    words("Телефон и OpenAI для сканов", "On device, plus OpenAI for scans"),
                )
            val modes = listOf(DocumentQueue.SAVE, DocumentQueue.LOCAL, DocumentQueue.AUTO)
            val legacy =
                !prefs.contains("documentMode") &&
                    !prefs.getStringSet("documentOrigins", emptySet()).isNullOrEmpty()
            val selected = if (legacy) -1 else modes.indexOf(DocumentQueue.mode(a))
            val panel = column().apply { setPadding(dp(22), dp(6), dp(22), dp(10)) }
            if (legacy)
                panel.addView(
                    text(
                        words("Ранее разрешённые источники · ", "Previously allowed sources · ") +
                            prefs
                                .getStringSet("documentOrigins", emptySet())
                                .orEmpty()
                                .joinToString { it.substringBefore('@') },
                        15f,
                    )
                )
            panel.addView(
                text(
                    words(
                        "Для одного нового файла из выбора или известного источника. В OpenAI уходят только страницы без текста, до 8 на файл. Используется ваш платный API. Прежние файлы не отправляются.",
                        "One new file at a time from the picker or an identified sender. Only unread pages go to OpenAI, up to 8 per file. Billed to your API key. Older files are never sent automatically.",
                    ),
                    15f,
                    Paper.muted,
                )
            )
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle(words("Новые документы", "New documents"))
                    .setView(android.widget.ScrollView(a).apply { addView(panel) })
                    .setNegativeButton(R.string.close, null)
                    .create()
            fun choose(index: Int) {
                DocumentQueue.revoke(a)
                prefs.edit {
                    putString("documentMode", modes[index])
                    remove("documentOrigins")
                }
                dialog.dismiss()
                refresh()
            }
            options.forEachIndexed { index, label ->
                panel.addView(
                    android.widget.RadioButton(a).apply {
                        text = label
                        setTextColor(Paper.ink)
                        textSize = 16f
                        minHeight = dp(56)
                        isChecked = index == selected
                        setOnClickListener {
                            isChecked = index == selected
                            if (index == 2) withKey { choose(index) } else choose(index)
                        }
                    }
                )
            }
            dialog.show()
        }

    fun cloud(source: JSONObject) {
        a.withKey { start(source, DocumentQueue.ONCE) }
    }

    fun reread(source: JSONObject) = start(source, DocumentQueue.LOCAL)

    private fun start(source: JSONObject, mode: String) {
        val id = source.getString("id")
        if (a.store.records().none { it.optString("id") == id }) return
        DocumentQueue.start(a, id, mode)
    }

    fun received(batch: DocumentInbox.Batch) =
        with(a) {
            val received = (batch.added + batch.existing).distinctBy { it.optString("id") }
            val notice =
                listOfNotNull(
                        if (batch.existing.isNotEmpty())
                            words(
                                "Уже добавлено · ${batch.existing.size}",
                                "Already saved · ${batch.existing.size}",
                            )
                        else null,
                        batch.errors.distinct().joinToString(". ").takeIf { it.isNotBlank() },
                    )
                    .joinToString("\n")
            if (notice.isNotBlank()) toast(notice)
            if (received.isEmpty()) return@with
            finishWelcome()
            forgetReceipt()
            refresh()
            if (
                received.size == 1 &&
                    (!assistant.hasTextDraft() || batch.origin == "picker") &&
                    !assistant.hasVoiceDraft()
            ) {
                assistant.focusDocument(received.first().getString("id"))
            } else {
                if (received.size == 1)
                    toast(
                        words(
                            "Файл сохранён в документах. Черновик не изменён.",
                            "File saved to Documents. Your draft is unchanged.",
                        )
                    )
                labs.show()
            }
        }
}
