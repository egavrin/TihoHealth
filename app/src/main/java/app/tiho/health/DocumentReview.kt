package app.tiho.health

import android.app.AlertDialog
import android.widget.*
import java.time.LocalDate
import org.json.JSONObject

/** Configuration changes must not restart paid requests or lose reviewed edits. */
internal class DocumentState : androidx.lifecycle.ViewModel() {
    var rows: List<DocumentReview.Row> = emptyList()
    var messages: List<String> = emptyList()
    var batch: DocumentInbox.Batch? = null

    fun clearReview() {
        rows = emptyList()
        messages = emptyList()
        batch = null
    }

    fun restore(a: MainActivity) {
        if (rows.isNotEmpty()) DocumentReview(a).show(rows, messages)
        else batch?.let { a.labs.received(it.copy(origin = null)) }
    }
}

/** Draft fields are created only for the row the user wants to change. */
internal class DocumentReview(private val a: MainActivity) {
    data class Row(
        val doc: JSONObject,
        val data: JSONObject,
        val ai: Boolean,
        var include: Boolean = true,
    ) {
        val note
            get() = data.optBoolean("documentNote")

        private fun day() = data.optString("resultDate").ifBlank { "Без даты" }

        fun label(): String =
            when {
                !include -> "Пропустить · ${data.optString("title")}"
                note -> "${data.optString("title")}   ✎\n${data.optString("note").take(800)}"
                else ->
                    "${data.optString("title")}   ${data.optString("value")} ${data.optString("unit")}   ✎\n${day()} · Реф. ${data.optString("refText").ifBlank { "—" }}"
            }

        fun valid() =
            data.optString("title").isNotBlank() &&
                (if (note) data.optString("note").isNotBlank()
                else
                    data.optString("value").isNotBlank() &&
                        (data.optString("resultDate").isBlank() ||
                            runCatching { LocalDate.parse(data.optString("resultDate")) }
                                .isSuccess))

        fun record() =
            JSONObject(data.toString())
                .put("kind", if (note) "journal" else "lab")
                .put("sourceId", doc.getString("id"))
                .put(
                    "source",
                    if (ai) "Сверено с документом · AI" else "Сверено с документом · PDF",
                )
                .put("dateKnown", !note && data.optString("resultDate").isNotBlank())
                .put("userEdited", true)
    }

    private fun edit(row: Row, update: () -> Unit) {
        val form = a.column().apply { setPadding(a.dp(18), 0, a.dp(18), a.dp(12)) }
        val labels =
            if (row.note) listOf("title" to "Название", "note" to "Текст заметки")
            else
                listOf(
                    "title" to "Название",
                    "value" to "Значение",
                    "unit" to "Единица",
                    "refText" to "Референс лаборатории",
                    "resultDate" to "Дата ГГГГ-ММ-ДД или пусто",
                )
        val fields =
            labels.associate { (key, label) ->
                key to a.input(form, label, row.data.optString(key), key == "note")
            }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle("Сверить с документом")
                .setView(ScrollView(a).apply { addView(form) })
                .setPositiveButton("Готово", null)
                .setNegativeButton("Отмена", null)
                .setNeutralButton(if (row.include) "Пропустить" else "Вернуть") { _, _ ->
                    row.include = !row.include
                    update()
                }
                .show()
        dialog.getButton(-1).setOnClickListener {
            val copy = JSONObject(row.data.toString())
            fields.forEach { (k, box) -> copy.put(k, box.text.toString().trim()) }
            if (!row.copy(data = copy).valid()) {
                a.toast("Проверьте название, значение и дату")
                return@setOnClickListener
            }
            fields.keys.forEach { row.data.put(it, copy.getString(it)) }
            row.include = true
            update()
            dialog.dismiss()
        }
    }

    fun show(rows: List<Row>, messages: List<String>, more: (() -> Unit)? = null) {
        val form = a.column().apply { setPadding(a.dp(16), a.dp(4), a.dp(16), a.dp(10)) }
        a.documentState.rows = rows
        a.documentState.messages = messages
        val fromAi = rows.any { it.ai }
        form.addView(
            a.text(
                if (fromAi) "Сверьте с оригиналом. Для правки нажмите на строку."
                else
                    "Прочитано на телефоне без отправки в сеть. Проверьте, все ли строки на месте. Нажмите на строку для правки.",
                14f,
            )
        )
        messages.forEach { form.addView(a.text(it, 14f, bold = true)) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(if (fromAi) "Проверьте черновик AI" else "Показатели из PDF")
                .setView(ScrollView(a).apply { addView(form) })
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить проверенное", null)
                .create()
        dialog.setOnDismissListener {
            if (!a.isChangingConfigurations && !a.isDestroyed && a.documentState.rows === rows)
                a.documentState.clearReview()
        }
        val sources = rows.groupBy { it.doc.getString("id") }
        sources.forEach { (_, group) ->
            val source = group.first().doc
            form.addView(
                a.button(
                    if (sources.size == 1) "Сверить с оригиналом"
                    else "Открыть · ${source.getString("title")}"
                ) {
                    a.labs.preview(
                        source,
                        group.firstNotNullOfOrNull {
                            it.data.optInt("sourcePage").takeIf { page -> page > 0 }
                        } ?: 1,
                    )
                }
            )
            group.forEach { row ->
                lateinit var button: Button
                button = a.button(row.label()) { edit(row) { button.text = row.label() } }
                form.addView(button)
            }
            a.links.fromDocument(form, source, true)
        }
        if (more != null)
            form.addView(
                a.button("Дополнить с OpenAI") {
                    dialog.dismiss()
                    more()
                }
            )
        dialog.show()
        dialog.getButton(-1).setOnClickListener {
            val chosen = rows.filter { it.include }
            if (chosen.isEmpty()) {
                a.toast("Верните хотя бы одну строку или нажмите «Отмена»")
                return@setOnClickListener
            }
            val invalid = chosen.firstOrNull { !it.valid() }
            if (invalid != null) {
                a.toast("Проверьте значение или дату")
                edit(invalid) {
                    dialog.dismiss()
                    show(rows, messages, more)
                }
                return@setOnClickListener
            }
            val existing = a.store.records()
            val originals =
                existing
                    .filter { it.optString("kind") == "labSource" }
                    .map { it.optString("id") }
                    .toSet()
            fun key(r: JSONObject) =
                listOf("sourceId", "kind", "title", "value", "unit", "resultDate", "note").map {
                    r.optString(it).trim()
                }
            val known = existing.mapTo(mutableSetOf(), ::key)
            val entries =
                chosen
                    .map { it.record() }
                    .filter { it.optString("sourceId") in originals && known.add(key(it)) }
            try {
                if (entries.isNotEmpty()) a.store.appendReviewed(entries)
            } catch (_: Exception) {
                a.toast("Сохранить не удалось. Проверьте свободное место.")
                return@setOnClickListener
            }
            dialog.dismiss()
            a.refresh()
            a.toast(
                if (entries.isEmpty()) "Новых строк нет" else "Сохранено записей · ${entries.size}"
            )
            a.labs.show(valuesFirst = true)
        }
    }
}
