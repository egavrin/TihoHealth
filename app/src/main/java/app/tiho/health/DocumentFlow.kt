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
                    words("Разобрать и объяснить в OpenAI", "Read and explain in OpenAI"),
                )
            val modes = listOf(DocumentQueue.SAVE, DocumentQueue.LOCAL, DocumentQueue.AUTO, DocumentQueue.AUTO)
            val legacy =
                !prefs.contains("documentMode") &&
                    !prefs.getStringSet("documentOrigins", emptySet()).isNullOrEmpty()
            val selected = if (legacy) -1 else if (AgentJobs.documents(a)) 3 else modes.indexOf(DocumentQueue.mode(a))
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
                        "Для нового файла из выбора или известного источника. Для сканов OpenAI получит до 8 страниц без текста. Для объяснения и вопросов — до 16 000 знаков с первых 8 страниц этого документа. Каждый запрос оплачивается отдельно. Старые файлы сами не отправятся.",
                        "One new file from the picker or an identified sender. For scans, OpenAI can read up to 8 unreadable pages. For summaries and questions, up to 16,000 characters from the first 8 pages of just this document. Each API call is billed separately. No automatic uploads of older files.",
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
                    putBoolean("agentDocuments", index == 3)
                    remove("documentOrigins")
                }
                if (index != 3) AgentJobs.stopFiles(a)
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
                            when {
                                index == 3 && !AgentJobs.enabled(a) -> {
                                    dialog.dismiss()
                                    enableReplies()
                                }
                                index == 2 -> withKey { choose(index) }
                                else -> choose(index)
                            }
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
            if (AgentJobs.documents(a) && received.size==1) {
                showConversation(received.single().getString("id"))
                return@with
            }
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
