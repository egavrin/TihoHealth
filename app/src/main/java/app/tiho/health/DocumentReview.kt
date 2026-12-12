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

        private fun day() = data.optString("resultDate").ifBlank { localText("Без даты", "No date") }

        fun label(): String =
            when {
                !include -> localText("Пропустить · ${data.optString("title")}", "Skip · ${data.optString("title")}")
                note -> "${data.optString("title")}   ✎\n${data.optString("note").take(800)}"
                else ->
                    localText("${data.optString("title")}   ${data.optString("value")} ${data.optString("unit")}   ✎\n${day()} · Реф. ${data.optString("refText").ifBlank { "—" }}", "${data.optString("title")}   ${data.optString("value")} ${data.optString("unit")}   ✎\n${day()} · Ref. ${data.optString("refText").ifBlank { "—" }}")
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
                    if (ai) localText("Сверено с документом · AI", "Checked against original · AI") else localText("Сверено с документом · PDF", "Checked against original · PDF"),
                )
                .put("dateKnown", !note && data.optString("resultDate").isNotBlank())
                .put("userEdited", true)
    }

    private fun edit(row: Row, update: () -> Unit) {
        val form = a.column().apply { setPadding(a.dp(18), 0, a.dp(18), a.dp(12)) }
        val labels =
            if (row.note) listOf("title" to a.getString(R.string.ui_title), "note" to a.getString(R.string.ui_note_text))
            else
                listOf(
                    "title" to a.getString(R.string.ui_title),
                    "value" to a.getString(R.string.ui_value),
                    "unit" to a.getString(R.string.ui_unit),
                    "refText" to a.getString(R.string.ui_lab_reference),
                    "resultDate" to a.getString(R.string.ui_date_yyyy_mm_dd_or_blank),
                )
        val fields =
            labels.associate { (key, label) ->
                key to a.input(form, label, row.data.optString(key), key == "note")
            }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.ui_check_against_document))
                .setView(ScrollView(a).apply { addView(form) })
                .setPositiveButton(a.getString(R.string.ui_done_2), null)
                .setNegativeButton(a.getString(R.string.ui_cancel), null)
                .setNeutralButton(if (row.include) a.getString(R.string.ui_skip_2) else a.getString(R.string.ui_restore)) { _, _ ->
                    row.include = !row.include
                    update()
                }
                .show()
        dialog.getButton(-1).setOnClickListener {
            val copy = JSONObject(row.data.toString())
            fields.forEach { (k, box) -> copy.put(k, box.text.toString().trim()) }
            if (!row.copy(data = copy).valid()) {
                a.toast(a.getString(R.string.ui_check_title_value_and_date))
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
                if (fromAi) a.getString(R.string.ui_check_the_original_tap_a_row)
                else
                    a.getString(R.string.ui_read_locally_check_for_missing_rows),
                14f,
            )
        )
        messages.forEach { form.addView(a.text(it, 14f, bold = true)) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(if (fromAi) a.getString(R.string.ui_check_ai_draft) else a.getString(R.string.ui_readings_from_pdf))
                .setView(ScrollView(a).apply { addView(form) })
                .setNegativeButton(a.getString(R.string.ui_cancel), null)
                .setPositiveButton(a.getString(R.string.ui_save_checked_results), null)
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
                    if (sources.size == 1) a.getString(R.string.ui_compare_with_original)
                    else a.words("Открыть · ${source.getString("title")}", "Open · ${source.getString("title")}")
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
                a.button(a.getString(R.string.ui_add_with_openai)) {
                    dialog.dismiss()
                    more()
                }
            )
        dialog.show()
        dialog.getButton(-1).setOnClickListener {
            val chosen = rows.filter { it.include }
            if (chosen.isEmpty()) {
                a.toast(a.getString(R.string.ui_restore_a_row_or_tap_cancel))
                return@setOnClickListener
            }
            val invalid = chosen.firstOrNull { !it.valid() }
            if (invalid != null) {
                a.toast(a.getString(R.string.ui_check_value_or_date))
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
                a.toast(a.getString(R.string.ui_could_not_save_check_available_storage))
                return@setOnClickListener
            }
            dialog.dismiss()
            a.refresh()
            a.toast(
                if (entries.isEmpty()) a.getString(R.string.ui_no_new_rows) else a.getString(R.string.ui_saved_entries_1_s, entries.size)
            )
            a.labs.show(valuesFirst = true)
        }
    }
}
