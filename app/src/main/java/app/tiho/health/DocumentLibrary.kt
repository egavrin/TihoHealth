package app.tiho.health

import android.app.AlertDialog
import android.graphics.Color
import android.text.*
import android.text.style.BackgroundColorSpan
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONObject

/** Files, measurements and their source pages share one local search field. */
internal class DocumentLibrary(
    private val a: MainActivity,
    private val files: List<JSONObject>,
    private val markers: List<JSONObject>,
    private val markerLabel: (JSONObject) -> String,
    private val addFile: () -> Unit,
    private val addMarker: () -> Unit,
    private val openEntry: (JSONObject) -> Unit,
    private val openPage: (JSONObject, Int) -> Unit,
) {
    private val green = Color.rgb(28, 102, 88)
    private val muted = Color.rgb(78, 103, 94)
    private val pale = Color.rgb(229, 239, 229)
    private val surface = Color.rgb(244, 247, 241)
    private val search = DocumentSearch(a)
    private val linked =
        a.store
            .records()
            .filter { it.optString("kind") == "lab" || it.optBoolean("documentNote") }
            .groupBy { it.optString("sourceId") }
    private val pdfs = files.filter { it.optString("mime") == "application/pdf" }
    private val view = ListView(a)
    private val list = Rows()
    private val status = a.text("", 13f, muted)
    private val tabs = a.row()
    private val add = a.button("") { if (showFiles) addFile() else addMarker() }
    private val archive = a.button("Документы") { select(true) }
    private val measures = a.button("Показатели") { select(false) }
    private var showFiles = true
    private var job: Job? = null
    private var terms = emptyList<String>()
    private val docs =
        files.map { r ->
            val mime =
                when (r.optString("mime")) {
                    "application/pdf" -> "PDF"
                    "image/png" -> "PNG"
                    "image/webp" -> "WebP"
                    else -> "Фото"
                }
            val related = linked[r.getString("id")].orEmpty()
            val summary =
                related.take(3).joinToString("  ·  ") { it.optString("title") } +
                    if (related.size > 3) "  +" + (related.size - 3) else ""
            val name = r.optString("title").ifBlank { "Документ" }
            Item(
                r,
                "$mime   ·   Добавлен " + a.dateLabel(r.optString("date")),
                name,
                summary,
                index = listOf(name, mime, r.optString("date")).joinToString(" "),
            )
        }
    private val values =
        markers.map { r ->
            val date = r.optString("resultDate")
            val name = r.optString("title")
            val amount =
                listOf(r.optString("value"), r.optString("unit"))
                    .filter(String::isNotBlank)
                    .joinToString(" ")
            val extra = r.optString("refText").trim()
            Item(
                r,
                if (date.isBlank()) "Дата не указана" else a.dateLabel(date),
                "$name · $amount",
                if (extra.isBlank()) "" else "Референс · $extra",
                index = markerLabel(r) + " " + extra,
            )
        }
    private val notes =
        files.flatMap { doc ->
            linked[doc.getString("id")]
                .orEmpty()
                .filter { it.optBoolean("documentNote") }
                .map { row ->
                    val title = row.optString("title")
                    Item(
                        doc,
                        "Заметка к документу · " + doc.optString("title"),
                        title,
                        row.optString("note").take(150),
                        index = title + " " + row.optString("note"),
                    )
                }
        }

    private data class Item(
        val record: JSONObject,
        val tag: String,
        val title: String,
        val excerpt: String,
        val page: Int = 0,
        val index: String = "",
    ) {
        val folded = LocalText.fold(LocalText.plain(index))
    }

    private inner class Tile : LinearLayout(a) {
        val tagLine = a.text("", 12f, green, true)
        val titleView = a.text("", 17f, bold = true)
        val excerptView = a.text("", 14f, muted)

        init {
            orientation = VERTICAL
            isFocusable = false
            setPadding(a.dp(14), a.dp(9), a.dp(12), a.dp(10))
            titleView.maxLines = 3
            titleView.ellipsize = TextUtils.TruncateAt.END
            addView(tagLine)
            addView(titleView)
            addView(excerptView)
        }

        fun bind(item: Item): Tile {
            background = a.bg(if (item.page == 0) surface else pale, 15)
            tagLine.text = item.tag + "   ›"
            titleView.text = mark(item.title)
            excerptView.visibility = if (item.excerpt.isBlank()) GONE else VISIBLE
            excerptView.text = mark(item.excerpt)
            return this
        }
    }

    private inner class Rows : BaseAdapter() {
        var data: List<Item> = emptyList()

        override fun getCount() = data.size

        override fun getItem(index: Int) = data[index]

        override fun getItemId(index: Int) = index.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            ((convertView as? Tile) ?: Tile()).bind(data[position])

        fun submit(next: List<Item>) {
            data = next
            notifyDataSetChanged()
        }
    }

    private fun mark(visible: String): CharSequence {
        if (terms.isEmpty()) return visible
        val value = LocalText.fold(visible)
        val result = SpannableString(visible)
        for (word in terms) {
            val pos = LocalText.position(value, word)
            if (pos >= 0)
                result.setSpan(
                    BackgroundColorSpan(Color.rgb(255, 227, 160)),
                    pos,
                    pos + word.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
        }
        return result
    }

    private fun select(filesTab: Boolean) {
        showFiles = filesTab
        fun color(b: Button, chosen: Boolean) {
            b.isSelected = chosen
            b.background = a.bg(if (chosen) green else pale, 14)
            b.setTextColor(if (chosen) Color.WHITE else green)
        }
        color(archive, showFiles)
        color(measures, !showFiles)
        add.text = if (showFiles) "＋  Добавить PDF или фото" else "＋  Добавить показатель"
        status.text =
            when {
                showFiles && docs.isEmpty() ->
                    "Откройте вложение в почте и нажмите «Поделиться» → «Тихо»."
                !showFiles && values.isEmpty() ->
                    "Показателей пока нет. Можно добавить их вручную или из документа."
                showFiles -> "На телефоне · ${docs.size}     Сначала новые"
                else -> "Показателей · ${values.size}     По дате исследования"
            }
        list.submit(if (showFiles) docs else values)
        view.setSelection(0)
    }

    private fun query(value: String) {
        job?.cancel()
        val words = LocalText.terms(value)
        terms = words
        tabs.visibility = if (words.isEmpty()) View.VISIBLE else View.GONE
        add.visibility = tabs.visibility
        if (words.isEmpty()) {
            select(showFiles)
            return
        }
        val local =
            (values + docs + notes).filter { item ->
                words.all { LocalText.position(item.folded, it) >= 0 }
            }
        list.submit(local)
        view.setSelection(0)
        val enough = words.sumOf { it.length } >= 2
        val summary = if (local.isEmpty()) "Нет совпадений" else "Найдено · ${local.size}"
        if (!enough || pdfs.isEmpty()) {
            status.text =
                if (!enough && pdfs.isNotEmpty()) "Для поиска внутри PDF введите ещё один символ"
                else summary
            return
        }
        status.text = "Ищем на телефоне…"
        job =
            a.lifecycleScope.launch {
                delay(220)
                search.find(pdfs, words) { state ->
                    val pages =
                        state.hits.map { hit ->
                            Item(
                                hit.record,
                                "PDF   ·   Страница ${hit.page} из ${hit.pages}",
                                hit.record.optString("title"),
                                hit.excerpt,
                                hit.page,
                            )
                        }
                    val total = pages.size + local.size
                    val progress =
                        if (state.checked < state.total)
                            "Ищем в PDF · ${state.checked} из ${state.total}"
                        else if (total == 0) "Нет совпадений" else "Найдено · $total"
                    val coverage =
                        listOfNotNull(
                            if (state.noText > 0) "без текста · ${state.noText}" else null,
                            if (state.partial > 0) "частично · ${state.partial}" else null,
                            if (state.unreadable > 0) "не прочитано · ${state.unreadable}"
                            else null,
                            if (state.clipped) "первые 80 страниц с совпадениями" else null,
                        )
                    status.text =
                        progress +
                            if (coverage.isEmpty()) ""
                            else "\nPDF  /  " + coverage.joinToString("   ")
                    list.submit(pages + local)
                }
            }
    }

    fun show(valuesFirst: Boolean, initial: String): AlertDialog =
        with(a) {
            val panel = column().apply { setPadding(dp(18), dp(10), dp(18), dp(4)) }
            val field =
                row().apply {
                    setPadding(dp(10), 0, dp(4), 0)
                    background = bg(surface, 16)
                }
            val clear =
                button("×") {}
                    .apply {
                        contentDescription = "Очистить поиск"
                        textSize = 20f
                        visibility = View.GONE
                        minWidth = 0
                        setPadding(0, 0, 0, 0)
                    }
            val entry =
                EditText(a).apply {
                    hint = "Показатель, файл или текст PDF"
                    contentDescription = "Поиск по документам и показателям"
                    textSize = 16f
                    setTextColor(Color.rgb(30, 58, 54))
                    setHintTextColor(muted)
                    background = null
                    setPadding(dp(4), 0, dp(2), 0)
                    isSingleLine = true
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    imeOptions =
                        EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                    isSaveEnabled = false
                    minHeight = dp(52)
                    filters = arrayOf(InputFilter.LengthFilter(400))
                    doAfterTextChanged { current ->
                        clear.visibility = if (current.isNullOrEmpty()) View.GONE else View.VISIBLE
                        query(current?.toString().orEmpty())
                    }
                }
            clear.setOnClickListener { entry.text.clear() }
            field.addView(entry, LinearLayout.LayoutParams(0, -2, 1f))
            entry.setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) {
                    entry.windowInsetsController?.hide(WindowInsets.Type.ime())
                    true
                } else false
            }
            field.addView(clear, LinearLayout.LayoutParams(dp(48), dp(48)))
            panel.addView(field)
            tabs.addView(archive, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            tabs.addView(measures, LinearLayout.LayoutParams(0, -2, 1f))
            tabs.setPadding(0, dp(10), 0, dp(4))
            panel.addView(tabs)
            panel.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            view.adapter = list
            view.divider = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            view.dividerHeight = dp(7)
            view.setOnItemClickListener { _, _, index, _ ->
                val row = list.data.getOrNull(index) ?: return@setOnItemClickListener
                entry.windowInsetsController?.hide(WindowInsets.Type.ime())
                if (row.page > 0) openPage(row.record, row.page) else openEntry(row.record)
            }
            panel.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
            panel.addView(add)
            select(!valuesFirst && (docs.isNotEmpty() || values.isEmpty()))
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle("Мои анализы")
                    .setView(panel)
                    .setNegativeButton("Закрыть", null)
                    .create()
            dialog.setOnDismissListener {
                job?.cancel()
                search.clear()
            }
            if (initial.isNotBlank()) {
                entry.setText(initial)
                entry.setSelection(entry.text.length)
            }
            dialog.show()
            dialog.window?.apply {
                setLayout(-1, -1)
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            }
            dialog
        }
}
