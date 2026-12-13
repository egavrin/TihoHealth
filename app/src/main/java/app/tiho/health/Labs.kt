package app.tiho.health

import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.text.InputType
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Local lab source and value workflow. Source bytes stay in filesDir/sources. */
class Labs(private val a: MainActivity) {
    private val sources
        get() = File(a.filesDir, "sources").apply { mkdirs() }

    private var listDialog: android.app.Dialog? = null

    private fun closeList() {
        listDialog?.dismiss()
        listDialog = null
    }

    fun importDocument() {
        closeList()
        pick.launch(arrayOf("application/pdf", "image/*"))
    }

    private var exportSource: File? = null
    private val pick =
        a.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) a.inbox.importFiles(uris)
        }
    private val documents = DocumentFlow(a)

    internal fun received(batch: DocumentInbox.Batch) {
        closeList()
        a.documentState.batch = null
        documents.received(batch)
    }


    internal fun automaticSettings() = documents.settings()

    internal fun preview(source: JSONObject, page: Int = 1) =
        localPreview(
            File(sources, source.getString("photo")),
            source.getString("mime"),
            page.coerceAtLeast(1),
        )

    private val export =
        a.registerForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            val source = exportSource
            exportSource = null
            if (uri != null && source?.isFile == true)
                a.runJob(a.getString(R.string.ui_saving_copy)) {
                    withContext(Dispatchers.IO) {
                        a.contentResolver.openOutputStream(uri)?.use { out ->
                            source.inputStream().use { it.copyTo(out) }
                        } ?: error(a.getString(R.string.ui_could_not_open_destination))
                    }
                    a.toast(a.getString(R.string.ui_copy_saved))
                }
        }

    private fun labs() = a.store.records().filter { it.optString("kind") == "lab" }

    private fun sourceRecords() = a.store.records().filter { it.optString("kind") == "labSource" }

    private fun label(r: JSONObject): String {
        val date = r.optString("resultDate").ifBlank { a.getString(R.string.ui_date_unknown) }
        val value = r.optString("value").ifBlank { a.getString(R.string.ui_value_unknown) }
        return "${r.optString("title", a.words("Показатель","Reading"))} · $value ${r.optString("unit")} · $date"
    }

    fun show(valuesFirst: Boolean = false, query: String = "") {
        closeList()
        val values =
            labs()
                .sortedWith(
                    compareByDescending<JSONObject> { it.optString("resultDate") }
                        .thenBy { it.optString("title") }
                )
        listDialog =
            DocumentLibrary(
                    a,
                    sourceRecords().asReversed(),
                    values,
                    ::label,
                    addFile = ::importDocument,
                    addMarker = {
                        closeList()
                        edit()
                    },
                    openEntry = {
                        closeList()
                        detail(it)
                    },
                    openPage = ::preview,
                )
                .show(valuesFirst, query)
    }

    fun detail(r: JSONObject) {
        when {
            r.optString("kind") != "labSource" -> markerDetail(r)
            r.has("agent") || AgentJobs.enabled(a) -> a.showConversation(r.getString("id"))
            else -> a.assistant.focusDocument(r.getString("id"))
        }
    }

    internal fun details(r: JSONObject) {
        val file = File(sources, r.optString("photo"))
        val linked = a.store.records().filter { it.optString("sourceId") == r.optString("id") }
        val panel = a.column().apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(8)) }
        panel.addView(a.text(a.resources.getQuantityString(R.plurals.document_links, linked.size, linked.size), 14f))
        lateinit var dialog: AlertDialog
        fun option(title: String, action: () -> Unit) {
            panel.addView(
                a.button(title) {
                    dialog.dismiss()
                    action()
                }
            )
        }
        option(a.getString(R.string.ui_open_original)) { localPreview(file, r.optString("mime")) }
        a.links.fromDocument(panel, r)
        option(a.getString(R.string.ui_add_a_reading_2)) { edit(sourceId = r.optString("id")) }
        option(a.words("Перечитать на телефоне","Read again on this device")) { documents.reread(r) }
        linked.forEach { entry ->
            option(
                if (entry.optString("kind") == "lab") label(entry) else entry.optString("title")
            ) {
                a.detail(entry)
            }
        }
        option(a.getString(R.string.ui_rename)) { renameSource(r) }
        option(a.getString(R.string.ui_open_in_another_app)) { open(file, r.optString("mime")) }
        option(a.getString(R.string.ui_export_original)) {
            exportSource = file
            export.launch(file.name)
        }
        option(a.getString(R.string.ui_delete_original)) { confirmDelete(r, linked) }
        dialog =
            AlertDialog.Builder(a)
                .setTitle(r.optString("title", a.getString(R.string.ui_original)))
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton(a.getString(R.string.ui_close), null)
                .create()
        dialog.show()
    }

    private fun markerDetail(r: JSONObject) {
        val same =
            labs()
                .filter {
                    it.optString("title").trim().equals(r.optString("title").trim(), true) &&
                        it.optString("unit").trim().equals(r.optString("unit").trim(), true)
                }
                .filter { it.optString("resultDate").isNotBlank() }
                .sortedBy { it.optString("resultDate") }
        val comparison =
            same.joinToString("\n") {
                "${it.optString("resultDate")}: ${it.optString("value")} ${it.optString("unit")}"
            }
        val range = r.optString("refText").ifBlank { a.getString(R.string.ui_not_supplied) }
        val questions =
            a.getString(R.string.ui_has_the_reading_changed_given_the)
        val panel = a.column().apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(8)) }
        panel.addView(
            a.text(
                label(r) + a.words("\nРеференс лаборатории · ", "\nLab reference · ") + range +
                    a.words("\n\nТот же показатель и единицы\n", "\n\nSame reading and units\n") +
                    comparison.ifBlank { a.words("Нет датированных записей","No dated results") } +
                    a.words("\n\nВопросы врачу\n","\n\nQuestions for a clinician\n") + questions,
                15f,
            )
        )
        lateinit var dialog: AlertDialog
        fun option(title: String, action: () -> Unit) {
            panel.addView(
                a.button(title) {
                    dialog.dismiss()
                    action()
                }
            )
        }
        option(a.getString(R.string.ui_edit_2)) { edit(r) }
        sourceRecords()
            .find { it.optString("id") == r.optString("sourceId") }
            ?.let { doc ->
                val page = r.optInt("sourcePage")
                if (page > 0 && doc.optString("mime") == "application/pdf")
                    option(a.getString(R.string.ui_check_on_page_1_s, page)) { preview(doc, page) }
                option(a.getString(R.string.ui_open_source)) { details(doc) }
            }
        option(a.getString(R.string.ui_questions_about_my_result_ai)) {
            a.assistant.askAboutLab(
                label(r) +
                    a.getString(R.string.ui_nlab_reference) +
                    range +
                    a.getString(R.string.ui_nhistory) +
                    comparison.takeLast(1200),
                r.getString("id"),
            )
        }
        option(a.getString(R.string.ui_save_questions_to_journal)) {
            a.store.put(
                JSONObject()
                    .put("kind", "journal")
                    .put("title", a.words("Вопросы врачу · ${r.optString("title")}", "Questions for my clinician · ${r.optString("title")}"))
                    .put("labId", r.getString("id"))
                    .put("careQuestion", true)
                    .put("note", "${label(r)}\n$questions")
                    .put("source", a.getString(R.string.ui_test_result_draft_discuss_with_a))
                    .put("userEdited", true)
            )
            a.refresh()
            a.toast(a.getString(R.string.ui_draft_questions_saved))
        }
        option(a.getString(R.string.ui_delete_reading)) { confirmDelete(r, emptyList()) }
        dialog =
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.ui_reading_2))
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton(a.getString(R.string.ui_close), null)
                .create()
        dialog.show()
    }

    private fun field(parent: LinearLayout, hint: String, value: String): EditText =
        a.input(parent, hint, value)

    private fun renameSource(source: JSONObject) {
        val form = a.column().apply { setPadding(a.dp(20), 0, a.dp(20), 0) }
        val title = a.input(form, a.getString(R.string.ui_original_file_name), source.optString("title"))
        AlertDialog.Builder(a)
            .setTitle(a.getString(R.string.ui_original_file_name))
            .setView(form)
            .setPositiveButton(a.getString(R.string.ui_save)) { _, _ ->
                val name = title.text.toString().trim()
                if (name.isNotBlank()) {
                    a.store.put(
                        JSONObject(source.toString()).put("title", name).put("userEdited", true)
                    )
                    a.refresh()
                }
            }
            .setNegativeButton(a.getString(R.string.ui_cancel), null)
            .show()
    }

    private fun edit(existing: JSONObject? = null, sourceId: String = "") {
        val form =
            LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(a.dp(20), 0, a.dp(20), 0)
            }
        val name =
            field(form, a.getString(R.string.ui_reading_such_as_haemoglobin), existing?.optString("title").orEmpty())
        val value = field(form, a.getString(R.string.ui_value_2), existing?.optString("value").orEmpty())
        val unit = field(form, a.getString(R.string.ui_unit_as_printed), existing?.optString("unit").orEmpty())
        val range =
            field(form, a.getString(R.string.ui_lab_reference_as_printed), existing?.optString("refText").orEmpty())
        val date =
            field(
                form,
                a.getString(R.string.ui_test_date_yyyy_mm_dd_optional),
                existing?.optString("resultDate").orEmpty(),
            )
        value.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val holder = ScrollView(a).apply { addView(form) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(if (existing == null) a.getString(R.string.ui_new_reading) else a.getString(R.string.ui_correct_reading))
                .setView(holder)
                .setPositiveButton(a.getString(R.string.ui_save), null)
                .setNegativeButton(a.getString(R.string.ui_cancel), null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = name.text.toString().trim()
                val number = value.text.toString().trim()
                val whenMeasured = date.text.toString().trim()
                if (title.isBlank() || number.isBlank()) {
                    a.toast(a.getString(R.string.ui_add_the_reading_name_and_value))
                    return@setOnClickListener
                }
                if (
                    whenMeasured.isNotBlank() &&
                        runCatching { LocalDate.parse(whenMeasured) }.isFailure
                ) {
                    a.toast(a.getString(R.string.ui_use_yyyy_mm_dd_for_the))
                    return@setOnClickListener
                }
                val r =
                    existing?.let { JSONObject(it.toString()) } ?: JSONObject().put("kind", "lab")
                r.put("title", title)
                    .put("value", number)
                    .put("unit", unit.text.toString().trim())
                    .put("refText", range.text.toString().trim())
                    .put("resultDate", whenMeasured)
                    .put("dateKnown", whenMeasured.isNotBlank())
                    .put("userEdited", true)
                if (sourceId.isNotBlank()) r.put("sourceId", sourceId)
                a.store.put(r)
                dialog.dismiss()
                a.refresh()
            }
        }
        dialog.show()
    }

    private fun confirmDelete(r: JSONObject, linked: List<JSONObject>) {
        AlertDialog.Builder(a)
            .setTitle(a.getString(R.string.ui_delete_entry_2))
            .setMessage(
                if (linked.isEmpty()) a.getString(R.string.ui_the_entry_will_be_removed_from)
                else a.resources.getQuantityString(R.plurals.delete_document_links, linked.size, linked.size)
            )
            .setPositiveButton(a.getString(R.string.ui_delete)) { _, _ ->
                a.store.removeGroup((linked + r).mapTo(mutableSetOf()) { it.getString("id") })
                if (r.optString("kind") == "labSource")
                    File(a.cacheDir, "lab-preview").listFiles()?.forEach { it.delete() }
                a.refresh()
                a.assistant.redrawConversation()
            }
            .setNegativeButton(a.getString(R.string.ui_cancel), null)
            .show()
    }

    private fun open(file: File, mime: String) {
        if (!file.isFile) {
            a.toast(a.getString(R.string.ui_original_not_found))
            return
        }
        runCatching {
                val previewDir = File(a.cacheDir, "lab-preview").apply { mkdirs() }
                previewDir.listFiles()?.forEach { it.delete() }
                val preview = File(previewDir, file.name)
                file.copyTo(preview, overwrite = true)
                val uri = FileProvider.getUriForFile(a, "${a.packageName}.files", preview)
                a.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            }
            .onFailure { localPreview(file, mime) }
    }

    private fun localPreview(file: File, mime: String, pageNumber: Int = 1) {
        if (mime == "application/pdf") {
            PdfViewer(a, file).show(pageNumber)
            return
        }
        runCatching {
                val form = a.column().apply { setPadding(a.dp(12), 0, a.dp(12), a.dp(8)) }
                val image = PagePicture(a)
                form.addView(
                    a.text(a.getString(R.string.ui_tap_or_pinch_to_zoom), 12f)
                )
                form.addView(image)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (
                    bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 2400
                ) sample *= 2
                val bitmap =
                    BitmapFactory.decodeFile(
                        file.path,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    ) ?: error(a.getString(R.string.ui_could_not_read_photo))
                image.reset()
                image.setImageBitmap(bitmap)
                AlertDialog.Builder(a)
                    .setTitle(a.getString(R.string.ui_original_photo))
                    .setView(ScrollView(a).apply { addView(form) })
                    .setPositiveButton(a.getString(R.string.ui_close), null)
                    .create()
                    .also { dialog ->
                        dialog.setOnDismissListener {
                            image.setImageDrawable(null)
                            bitmap.recycle()
                        }
                        dialog.show()
                    }
            }
            .onFailure { a.toast(a.getString(R.string.ui_could_not_open_original)) }
    }
}
