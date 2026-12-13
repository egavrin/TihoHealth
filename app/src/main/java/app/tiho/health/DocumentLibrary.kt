package app.tiho.health

import android.app.Dialog
import android.graphics.Color
import android.text.*
import android.text.style.BackgroundColorSpan
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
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
    private val green = Paper.pine
    private val muted = Paper.muted
    private val pale = Paper.faint
    private val surface = Paper.sand
    private val search = DocumentSearch(a)
    private val linked =
        a.store
            .records()
            .filter { it.optString("kind") == "lab" || it.optBoolean("documentNote") }
            .groupBy { it.optString("sourceId") }
    private val searchable get() = files.filter {
        it.optString("mime") == "application/pdf" ||
            DocumentQueue.phase(a,it.optString("id")) in setOf(ReviewPhase.READY,ReviewPhase.PARTIAL)
    }
    private val view = ListView(a)
    private val list = Rows()
    private val status = a.text("", 13f, muted)
    private val tabs = a.row()
    private val add = a.button("") { if (showFiles) addFile() else addMarker() }
    private val archive = a.button(a.getString(R.string.ui_documents)) { select(true) }
    private val measures = a.button(a.getString(R.string.ui_readings_3)) { select(false) }
    private var showFiles = true
    private var job: Job? = null
    private var terms = emptyList<String>()
    private val docs get() =
        a.store.records().associateBy { it.getString("id") }.let { current ->
        files.mapNotNull { prior ->
            val r = current[prior.getString("id")] ?: return@mapNotNull null
            val mime =
                when (r.optString("mime")) {
                    "application/pdf" -> "PDF"
                    "image/png" -> "PNG"
                    "image/webp" -> "WebP"
                    else -> a.getString(R.string.ui_photo)
                }
            val related = linked[r.getString("id")].orEmpty()
            val summary =
                related.take(3).joinToString("  ·  ") { it.optString("title") } +
                    if (related.size > 3) "  +" + (related.size - 3) else ""
            val name = r.optString("title").ifBlank { a.getString(R.string.ui_document) }
            Item(
                r,
                a.getString(R.string.ui_1_s_added, mime) + a.dateLabel(r.optString("date")),
                r.optJSONObject("agent")?.optString("title")?.takeIf(String::isNotBlank) ?: name,
                listOf(r.optJSONObject("agent")?.optString("detail").orEmpty().ifBlank {
                    DocumentQueue.phase(a,r.getString("id")).label(a)
                },summary,if (r.has("agent")) name else "").filter { it.isNotBlank() }.joinToString(" · "),
                index = listOf(name, mime, r.optString("date"), a.dateLabel(r.optString("date")),
                    r.optString("source"), a.sourceLabel(r), r.optString("originLabel"),summary,r.optString("reply")).joinToString(" "),
            )
        }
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
                if (date.isBlank()) a.getString(R.string.ui_date_unknown) else a.dateLabel(date),
                "$name · $amount",
                if (extra.isBlank()) "" else a.getString(R.string.ui_reference_1_s, extra),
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
                        a.getString(R.string.ui_document_note) + doc.optString("title"),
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
        add.text = if (showFiles) a.getString(R.string.ui_add_pdf_or_photo_2) else a.getString(R.string.ui_add_a_reading)
        status.text =
            when {
                showFiles && docs.isEmpty() ->
                    a.getString(R.string.ui_open_an_attachment_in_your_email)
                !showFiles && values.isEmpty() ->
                    a.getString(R.string.ui_no_readings_yet_add_one_manually)
                showFiles -> a.getString(R.string.ui_on_this_device_1_s_most, docs.size)
                else -> a.getString(R.string.ui_readings_1_s_by_test_date, values.size)
            }
        list.submit(if (showFiles) docs else values)
        view.setSelection(0)
    }

    private fun query(value: String) {
        job?.cancel()
        val words = if ('?' in value || value.substringBefore(' ').lowercase() in
            setOf("найди","покажи","где","какой","find","show","which","what"))
                DocumentAnswers.terms(value).ifEmpty { LocalText.terms(value) }
            else LocalText.terms(value)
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
        val summary = if (local.isEmpty()) a.getString(R.string.ui_no_matches) else a.getString(R.string.ui_found_1_s, local.size)
        if (!enough || searchable.isEmpty()) {
            status.text =
                if (!enough && searchable.isNotEmpty()) a.getString(R.string.ui_enter_one_more_character_to_search)
                else summary
            return
        }
        status.text = a.getString(R.string.ui_searching_this_device)
        job =
            a.lifecycleScope.launch {
                delay(220)
                search.find(searchable, words) { state ->
                    val pages =
                        state.hits.map { hit ->
                            Item(
                                hit.record,
                                a.getString(R.string.ui_pdf_page_1_s_of_2, hit.page,hit.pages),
                                hit.record.optString("title"),
                                hit.excerpt,
                                hit.page,
                            )
                        }
                    val total = pages.size + local.size
                    val progress =
                        if (state.checked < state.total)
                            a.getString(R.string.ui_checking_files_1_s_of_2, state.checked,state.total)
                        else if (total == 0) a.getString(R.string.ui_no_matches) else a.getString(R.string.ui_found_1_s, total)
                    val coverage =
                        listOfNotNull(
                            if (state.noText > 0) a.getString(R.string.ui_no_text_1_s, state.noText) else null,
                            if (state.partial > 0) a.getString(R.string.ui_partly_read_1_s, state.partial) else null,
                            if (state.unreadable > 0) a.getString(R.string.ui_unreadable_1_s, state.unreadable)
                            else null,
                            if (state.clipped) a.getString(R.string.ui_first_80_matching_pages) else null,
                        )
                    status.text =
                        progress +
                            if (coverage.isEmpty()) ""
                            else "\nPDF  /  " + coverage.joinToString("   ")
                    list.submit(pages + local)
                }
            }
    }

    fun show(valuesFirst: Boolean, initial: String): Dialog =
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
                        contentDescription = a.getString(R.string.ui_clear_search)
                        textSize = 20f
                        visibility = View.GONE
                        minWidth = 0
                        setPadding(0, 0, 0, 0)
                    }
            val entry =
                EditText(a).apply {
                    hint = a.getString(R.string.ui_reading_file_or_text)
                    contentDescription = a.getString(R.string.ui_search_documents_and_results)
                    textSize = 16f
                    setTextColor(Paper.ink)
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
            val dialog = reader(getString(R.string.documents), panel)
            val updates = a.lifecycleScope.launch {
                var last = DocumentQueue.updates.value to AgentJobs.updates.value
                DocumentQueue.updates.combine(AgentJobs.updates) { d, j -> d to j }.collect { version ->
                    if (last != version && entry.text.isBlank() && showFiles) list.submit(docs)
                    last = version
                }
            }
            dialog.setOnDismissListener {
                updates.cancel()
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
