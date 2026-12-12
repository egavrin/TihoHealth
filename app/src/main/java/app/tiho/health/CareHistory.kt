package app.tiho.health

import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

/** A local, source-linked view of care records and an explicitly saved visit note. */
internal class CareHistory(private val a: MainActivity) {
    private val kinds = setOf("visit", "source", "task", "result", "lab", "labSource")
    private val filters = listOf("Всё", "Визиты", "Анализы", "Источники", "Шаги", "Заметки")
    private val muted = Paper.muted

    private fun isQuestion(r: JSONObject) =
        r.optBoolean("careQuestion") ||
            (r.optString("kind") == "journal" && r.optString("title").startsWith("Вопросы врачу"))

    private fun isBrief(r: JSONObject) =
        r.optString("kind") == "journal" &&
            (r.optBoolean("careBrief") ||
                (r.optString("title") == "Заметка к визиту" &&
                    r.optString("source") == "Отредактировано пользователем"))

    private fun isCare(r: JSONObject) =
        r.optString("kind") in kinds ||
            (r.optString("kind") == "journal" &&
                (isBrief(r) || isQuestion(r) || r.optBoolean("documentNote")))

    private fun trueDate(r: JSONObject): String =
        if (r.optString("kind") == "lab") r.optString("resultDate")
        else if (r.optString("kind") == "labSource" || r.optString("kind") == "source") ""
        else VisitTime.day(r)

    private fun date(r: JSONObject): String =
        trueDate(r)
            .takeIf { it.isNotBlank() }
            ?.let {
                runCatching {
                        LocalDate.parse(it)
                            .format(
                                DateTimeFormatter.ofPattern(
                                    "d MMMM yyyy",
                                    Locale.forLanguageTag("ru"),
                                )
                            )
                    }
                    .getOrDefault(it) + VisitTime.label(r)
            } ?: "дата события не указана"

    private fun name(r: JSONObject): String =
        when {
            isBrief(r) -> "Заметка к визиту"
            r.optBoolean("documentNote") -> "По документу"
            isQuestion(r) -> "Вопросы к врачу"
            else -> a.kindLabel(r.optString("kind"))
        }

    private fun summary(r: JSONObject): String =
        when (r.optString("kind")) {
            "lab" ->
                listOf(r.optString("title"), r.optString("value"), r.optString("unit"))
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            else -> r.optString("title").ifBlank { r.optString("note").take(90) }
        }

    private fun category(r: JSONObject): Int =
        when {
            r.optString("kind") == "visit" -> 1
            r.optString("kind") == "lab" -> 2
            r.optString("kind") in setOf("source", "labSource") -> 3
            r.optString("kind") in setOf("task", "result") -> 4
            else -> 5
        }

    private fun relatedLab(parent: LinearLayout, r: JSONObject) {
        val labId = r.optString("labId").takeIf { it.isNotBlank() } ?: return
        parent.addView(
            a.button("Открыть связанный анализ") {
                a.store
                    .records()
                    .find { it.optString("id") == labId && it.optString("kind") == "lab" }
                    ?.let(a::detail) ?: a.toast("Связанный анализ удалён")
            }
        )
    }

    fun show() {
        fun all() =
            a.store
                .records()
                .filter(::isCare)
                .sortedWith(
                    compareByDescending<JSONObject> { trueDate(it) }
                        .thenByDescending { it.optString("modifiedAt") }
                )
        val page = a.column().apply { setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(12)) }
        page.addView(
            a.text(
                "Визиты, результаты, исходные записи и следующие шаги. Даты анализов — даты измерений.",
                14f,
                muted,
            )
        )
        val search = a.input(page, "Найти в истории")
        val select = Spinner(a)
        select.adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, filters)
        page.addView(select)
        val list = a.column()
        page.addView(list)
        var shown = 0
        fun render() {
            list.removeAllViews()
            val query = search.text.toString().trim()
            val filtered =
                all().filter { r ->
                    (select.selectedItemPosition == 0 ||
                        category(r) == select.selectedItemPosition) &&
                        (query.isBlank() ||
                            listOf(
                                    name(r),
                                    summary(r),
                                    r.optString("note"),
                                    r.optString("source"),
                                    date(r),
                                )
                                .any { it.contains(query, ignoreCase = true) })
                }
            if (filtered.isEmpty()) list.addView(a.text("Записей не найдено", 15f, muted))
            var previous = ""
            filtered.take(shown).forEach { r ->
                val whenText = date(r)
                if (whenText != previous) {
                    list.addView(a.text(whenText, 18f, bold = true))
                    previous = whenText
                }
                val label =
                    listOf(name(r), summary(r))
                        .distinct()
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                list.addView(
                    a.button(label) {
                        a.store
                            .records()
                            .find { it.optString("id") == r.optString("id") }
                            ?.let(a::detail) ?: a.toast("Запись удалена")
                    }
                )
                relatedLab(list, r)
            }
            if (filtered.size > shown)
                list.addView(
                    a.button("Показать ещё (${filtered.size - shown})") {
                        shown += 40
                        render()
                    }
                )
        }
        shown = 40
        search.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    shown = 40
                    render()
                }

                override fun afterTextChanged(s: Editable?) {}
            }
        )
        select.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: android.view.View?,
                    position: Int,
                    id: Long,
                ) {
                    shown = 40
                    render()
                }

                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        render()
        AlertDialog.Builder(a)
            .setTitle("История заботы")
            .setView(ScrollView(a).apply { addView(page) })
            .setPositiveButton("Заметка к визиту") { _, _ -> brief() }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun line(r: JSONObject): String {
        fun short(text: String, limit: Int) =
            text.replace(Regex("\\s+"), " ").trim().let {
                if (it.length > limit) it.take(limit) + "…" else it
            }
        val source = short(r.optString("source").ifBlank { "ручная запись" }, 65)
        val value =
            when (r.optString("kind")) {
                "lab" ->
                    listOf(
                            r.optString("title"),
                            r.optString("value"),
                            r.optString("unit"),
                            r.optString("refText")
                                .takeIf { it.isNotBlank() }
                                ?.let { "референс: $it" } ?: "",
                        )
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                "sleep" ->
                    if (r.optDouble("value").isFinite())
                        "Сон · " + Metric.SLEEP.readable(r.optDouble("value"))
                    else r.optString("title")
                else ->
                    listOf(
                            r.optString("title"),
                            r.optString("value"),
                            r.optString("unit"),
                            if (
                                r.optString("source").startsWith("Health Connect") ||
                                    r.optString("note") == r.optString("title")
                            )
                                ""
                            else r.optString("note"),
                        )
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
            }
        return "• ${date(r)} · ${short(value, 170)} [$source]"
    }

    fun brief(visit: JSONObject? = null, visibleOnly: Boolean = false) {
        val records = a.store.records().filter { !visibleOnly || a.enabled(a.domain(it)) }
        val visitDate =
            visit?.let(VisitTime::day)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        fun recent(r: JSONObject): Boolean {
            val event = runCatching { LocalDate.parse(trueDate(r)) }.getOrNull() ?: return true
            return visitDate == null || !event.isAfter(visitDate)
        }
        fun picked(limit: Int, test: (JSONObject) -> Boolean) =
            records
                .asSequence()
                .filter(test)
                .filter(::recent)
                .sortedWith(
                    compareByDescending<JSONObject> { trueDate(it) }
                        .thenByDescending { it.optString("modifiedAt") }
                )
                .take(limit)
                .toList()
        val labs = picked(8) { it.optString("kind") == "lab" }
        val questions = picked(3, ::isQuestion)
        val actions = picked(3) { CareLinks.waiting(it) }
        val observations =
            picked(3) {
                it.optString("kind") in
                    setOf("mood", "journal", "sleep", "activity", "stress", "energy") &&
                    !isBrief(it) &&
                    !it.optBoolean("documentNote") &&
                    !isQuestion(it) &&
                    !it.optString("source").startsWith("Health Connect")
            }
        val devices = picked(3) { it.optString("source").startsWith("Health Connect") }
        val recaps = picked(3) { it.optString("kind") == "source" }
        val notes = picked(2) { it.optBoolean("documentNote") }
        fun block(title: String, items: List<JSONObject>): String? =
            if (items.isEmpty()) null else "$title\n${items.joinToString("\n",transform=::line)}"
        val content =
            listOfNotNull(
                    visit?.let {
                        "К визиту · ${it.optString("title").ifBlank { "Визит" }} · ${date(it)}"
                    },
                    block("Мои вопросы", questions) ?: "Мои вопросы\n",
                    block("В ожидании", actions),
                    block("Результаты анализов", labs),
                    block("По документам · сверить с оригиналами", notes),
                    block("Мои наблюдения", observations),
                    block("Данные устройств", devices),
                    block("Мои записи после визитов", recaps),
                    "Слова врача · только подтверждённая цитата\n",
                )
                .joinToString("\n\n")
        val form = a.column().apply { setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(16)) }
        form.addView(
            a.text(
                "Можно убрать лишнее или добавить свои вопросы. Заметка останется на телефоне.",
                14f,
                muted,
            )
        )
        val edit = a.input(form, "Заметка к визиту", content, true)
        val sources =
            (labs +
                    questions +
                    actions +
                    observations +
                    devices +
                    recaps +
                    notes +
                    listOfNotNull(visit))
                .distinctBy { it.optString("id") }
        if (sources.isNotEmpty()) {
            val links = a.column().apply { visibility = android.view.View.GONE }
            form.addView(
                a.button("Источники · ${sources.size}") {
                    links.visibility =
                        if (links.visibility == android.view.View.VISIBLE) android.view.View.GONE
                        else android.view.View.VISIBLE
                }
            )
            form.addView(links)
            sources.forEach { r ->
                links.addView(
                    a.button("${name(r)} · ${summary(r).take(60)}") {
                        a.store
                            .records()
                            .find { it.optString("id") == r.optString("id") }
                            ?.let(a::detail) ?: a.toast("Запись удалена")
                    }
                )
                relatedLab(links, r)
            }
        }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle("Заметка к визиту")
                .setView(ScrollView(a).apply { addView(form) })
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (edit.text.toString().isBlank()) {
                    a.toast("Напишите заметку перед сохранением")
                    return@setOnClickListener
                }
                a.store.put(
                    JSONObject()
                        .put("kind", "journal")
                        .put("careBrief", true)
                        .put("relatedIds", org.json.JSONArray(sources.map { it.getString("id") }))
                        .put("title", "Заметка к визиту")
                        .put("note", edit.text.toString())
                        .put("source", "Отредактировано пользователем")
                        .put("userEdited", true)
                        .apply {
                            visit
                                ?.optString("id")
                                ?.takeIf { it.isNotBlank() }
                                ?.let { put("visitId", it) }
                        }
                )
                a.refresh()
                a.toast("Заметка сохранена")
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
