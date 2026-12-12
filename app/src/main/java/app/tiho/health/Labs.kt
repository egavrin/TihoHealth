package app.tiho.health

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.InputType
import android.view.View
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

    private var listDialog: AlertDialog? = null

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

    internal fun received(batch: DocumentInbox.Batch) = documents.received(batch)

    internal fun hasAutomatic() = documents.hasAutomatic()

    internal fun automaticSettings() = documents.settings()

    internal fun preview(source: JSONObject) =
        localPreview(File(sources, source.getString("photo")), source.getString("mime"))

    private val export =
        a.registerForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            val source = exportSource
            exportSource = null
            if (uri != null && source?.isFile == true)
                a.runJob("Сохраняем копию…") {
                    withContext(Dispatchers.IO) {
                        a.contentResolver.openOutputStream(uri)?.use { out ->
                            source.inputStream().use { it.copyTo(out) }
                        } ?: error("Не удалось открыть место сохранения")
                    }
                    a.toast("Копия сохранена")
                }
        }

    private fun labs() = a.store.records().filter { it.optString("kind") == "lab" }

    private fun sourceRecords() = a.store.records().filter { it.optString("kind") == "labSource" }

    private fun label(r: JSONObject): String {
        val date = r.optString("resultDate").ifBlank { "Дата не указана" }
        val value = r.optString("value").ifBlank { "значение не указано" }
        return "${r.optString("title", "Показатель")} · $value ${r.optString("unit")} · $date"
    }

    fun show() {
        closeList()
        val panel =
            LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(8))
            }
        panel.addView(
            a.button("Добавить показатель", true) {
                closeList()
                edit()
            }
        )
        panel.addView(
            a.button("Добавить PDF или фото") {
                closeList()
                pick.launch(arrayOf("application/pdf", "image/*"))
            }
        )
        panel.addView(
            a.text(
                "Можно отправить PDF или фото из почты через «Поделиться» → «Тихо». Оригиналы сохраняются на телефоне.",
                14f,
            )
        )
        val scroll = ScrollView(a)
        val list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val values =
            labs()
                .sortedWith(
                    compareByDescending<JSONObject> { it.optString("resultDate") }
                        .thenBy { it.optString("title") }
                )
        if (values.isEmpty()) list.addView(a.text("Показателей пока нет"))
        values.forEach { r ->
            list.addView(
                a.button(label(r)) {
                    closeList()
                    detail(r)
                }
            )
        }
        val originals = sourceRecords().asReversed()
        list.addView(a.text("Оригиналы · ${originals.size}", 19f))
        originals.forEachIndexed { index, r ->
            list.addView(
                a.button(
                    "${index + 1}. ${r.optString("title", "Анализ")} · ${r.optString("mime")}"
                ) {
                    closeList()
                    detail(r)
                }
            )
        }
        scroll.addView(list)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        listDialog =
            AlertDialog.Builder(a)
                .setTitle("Мои анализы")
                .setView(panel)
                .setNegativeButton("Закрыть", null)
                .show()
                .also {
                    // Follow the current window through folds instead of keeping its old pixel
                    // height.
                    it.window?.setLayout(-1, -1)
                }
    }

    fun detail(r: JSONObject) {
        if (r.optString("kind") == "labSource") sourceDetail(r) else markerDetail(r)
    }

    private fun sourceDetail(r: JSONObject) {
        val file = File(sources, r.optString("photo"))
        val linked = a.store.records().filter { it.optString("sourceId") == r.optString("id") }
        val panel = a.column().apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(8)) }
        panel.addView(a.text("Связанных записей · ${linked.size}. Оригинал на телефоне.", 14f))
        lateinit var dialog: AlertDialog
        fun option(title: String, action: () -> Unit) {
            panel.addView(
                a.button(title) {
                    dialog.dismiss()
                    action()
                }
            )
        }
        option("Открыть оригинал") { localPreview(file, r.optString("mime")) }
        a.links.fromDocument(panel, r)
        option("Добавить показатель") { edit(sourceId = r.optString("id")) }
        if (r.optString("mime") == "application/pdf") {
            option("Прочитать на телефоне") { documents.reread(r) }
        }
        option("Распознать с AI") { documents.cloud(r) }
        linked.forEach { entry ->
            option(
                if (entry.optString("kind") == "lab") label(entry) else entry.optString("title")
            ) {
                a.detail(entry)
            }
        }
        option("Переименовать") { renameSource(r) }
        option("Открыть в другом приложении") { open(file, r.optString("mime")) }
        option("Экспортировать оригинал") {
            exportSource = file
            export.launch(file.name)
        }
        option("Удалить оригинал") { confirmDelete(r, linked) }
        dialog =
            AlertDialog.Builder(a)
                .setTitle(r.optString("title", "Оригинал"))
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton("Закрыть", null)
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
        val range = r.optString("refText").ifBlank { "Не указан" }
        val questions =
            "Менялся ли показатель с учётом метода лаборатории? Нужно ли обсудить питание, нагрузку или повторное измерение?"
        val panel = a.column().apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(8)) }
        panel.addView(
            a.text(
                "${label(r)}\nРеференс лаборатории: $range\n\nИстория того же показателя и единицы:\n${comparison.ifBlank { "Нет датированных записей" }}\n\nВопросы врачу: $questions",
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
        option("Изменить") { edit(r) }
        option("Открыть источник") {
            sourceRecords()
                .find { it.optString("id") == r.optString("sourceId") }
                ?.let(::sourceDetail) ?: a.toast("Источник не прикреплён")
        }
        option("Вопросы по моему результату · AI") {
            a.assistant.askAboutLab(
                label(r) +
                    "\nРеференс лаборатории · " +
                    range +
                    "\nИстория · " +
                    comparison.takeLast(1200),
                r.getString("id"),
            )
        }
        option("Сохранить вопросы в дневник") {
            a.store.put(
                JSONObject()
                    .put("kind", "journal")
                    .put("title", "Вопросы врачу · ${r.optString("title")}")
                    .put("labId", r.getString("id"))
                    .put("careQuestion", true)
                    .put("note", "${label(r)}\n$questions")
                    .put("source", "Черновик по анализам; проверить с врачом")
                    .put("userEdited", true)
            )
            a.refresh()
            a.toast("Черновик вопросов сохранён")
        }
        option("Удалить показатель") { confirmDelete(r, emptyList()) }
        dialog =
            AlertDialog.Builder(a)
                .setTitle("Показатель")
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton("Закрыть", null)
                .create()
        dialog.show()
    }

    private fun field(parent: LinearLayout, hint: String, value: String): EditText =
        a.input(parent, hint, value)

    private fun renameSource(source: JSONObject) {
        val form = a.column().apply { setPadding(a.dp(20), 0, a.dp(20), 0) }
        val title = a.input(form, "Название оригинала", source.optString("title"))
        AlertDialog.Builder(a)
            .setTitle("Название оригинала")
            .setView(form)
            .setPositiveButton("Сохранить") { _, _ ->
                val name = title.text.toString().trim()
                if (name.isNotBlank()) {
                    a.store.put(
                        JSONObject(source.toString()).put("title", name).put("userEdited", true)
                    )
                    a.refresh()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun edit(existing: JSONObject? = null, sourceId: String = "") {
        val form =
            LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(a.dp(20), 0, a.dp(20), 0)
            }
        val name =
            field(form, "Показатель, например гемоглобин *", existing?.optString("title").orEmpty())
        val value = field(form, "Значение *", existing?.optString("value").orEmpty())
        val unit = field(form, "Единица, как в бланке", existing?.optString("unit").orEmpty())
        val range =
            field(form, "Референс лаборатории, дословно", existing?.optString("refText").orEmpty())
        val date =
            field(
                form,
                "Дата анализа ГГГГ-ММ-ДД (можно оставить пустой)",
                existing?.optString("resultDate").orEmpty(),
            )
        value.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val holder = ScrollView(a).apply { addView(form) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(if (existing == null) "Новый показатель" else "Исправить показатель")
                .setView(holder)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = name.text.toString().trim()
                val number = value.text.toString().trim()
                val whenMeasured = date.text.toString().trim()
                if (title.isBlank() || number.isBlank()) {
                    a.toast("Укажите показатель и значение")
                    return@setOnClickListener
                }
                if (
                    whenMeasured.isNotBlank() &&
                        runCatching { LocalDate.parse(whenMeasured) }.isFailure
                ) {
                    a.toast("Дата должна быть в формате ГГГГ-ММ-ДД")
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
            .setTitle("Удалить запись?")
            .setMessage(
                if (linked.isEmpty()) "Запись будет удалена с устройства."
                else "Удалить оригинал и связанные записи (${linked.size}) с устройства?"
            )
            .setPositiveButton("Удалить") { _, _ ->
                a.store.removeGroup((linked + r).mapTo(mutableSetOf()) { it.getString("id") })
                if (r.optString("kind") == "labSource")
                    File(a.cacheDir, "lab-preview").listFiles()?.forEach { it.delete() }
                a.refresh()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun open(file: File, mime: String) {
        if (!file.isFile) {
            a.toast("Оригинал не найден")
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

    private fun localPreview(file: File, mime: String) {
        runCatching {
                val form = a.column().apply { setPadding(a.dp(12), 0, a.dp(12), a.dp(8)) }
                val image = PagePicture(a)
                form.addView(
                    a.text("Нажмите на страницу или разведите пальцы, чтобы увеличить.", 12f)
                )
                form.addView(image)
                val status = a.text("", 14f)
                form.addView(status)
                if (mime == "application/pdf") {
                    val buttons = mutableListOf<Button>()
                    var index = 0
                    var count = 0
                    var shown: Bitmap? = null
                    val dialog =
                        AlertDialog.Builder(a)
                            .setTitle("Оригинал · PDF")
                            .setView(ScrollView(a).apply { addView(form) })
                            .setPositiveButton("Закрыть", null)
                            .create()
                    fun renderPage(page: Int) {
                        a.runJob("Открываем страницу…") {
                            val target = File.createTempFile("page-", ".jpg", a.cacheDir)
                            try {
                                val info = PdfFiles.read(a, file, page, target)
                                if (!dialog.isShowing) return@runJob
                                val bitmap =
                                    BitmapFactory.decodeFile(target.path)
                                        ?: error("Страница не читается")
                                index = page
                                count = info.count
                                image.reset()
                                image.setImageBitmap(bitmap)
                                shown?.recycle()
                                shown = bitmap
                                status.text = "Страница ${index+1} из $count"
                                buttons.forEachIndexed { i, b ->
                                    b.visibility = if (count > 1) View.VISIBLE else View.GONE
                                    b.isEnabled = if (i == 0) index > 0 else index + 1 < count
                                }
                            } finally {
                                target.delete()
                            }
                        }
                    }
                    buttons.add(
                        a.button("Предыдущая страница") { if (index > 0) renderPage(index - 1) }
                    )
                    buttons.add(
                        a.button("Следующая страница") {
                            if (index + 1 < count) renderPage(index + 1)
                        }
                    )
                    buttons.forEach {
                        it.visibility = View.GONE
                        form.addView(it)
                    }
                    dialog.setOnDismissListener {
                        image.setImageDrawable(null)
                        shown?.recycle()
                    }
                    dialog.show()
                    renderPage(0)
                } else {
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
                        ) ?: error("Фото не читается")
                    image.reset()
                    image.setImageBitmap(bitmap)
                    AlertDialog.Builder(a)
                        .setTitle("Оригинал · фото")
                        .setView(ScrollView(a).apply { addView(form) })
                        .setPositiveButton("Закрыть", null)
                        .create()
                        .also { dialog ->
                            dialog.setOnDismissListener {
                                image.setImageDrawable(null)
                                bitmap.recycle()
                            }
                            dialog.show()
                        }
                }
            }
            .onFailure { a.toast("Не удалось открыть оригинал") }
    }
}
