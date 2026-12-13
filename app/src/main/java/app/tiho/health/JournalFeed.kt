package app.tiho.health

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.*
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import org.json.JSONObject

/** The header is independent of the scroller. A fold only changes the available reading width. */
internal fun MainActivity.journalHeader(back: Boolean, welcome: Boolean, searching: Boolean, goBack: () -> Unit): View {
    val top = row()
    top.setPadding(dp(if (back) 4 else 18), dp(4), dp(9), dp(4))
    if (back) top.addView(iconAction(getString(R.string.back), R.drawable.ic_return, goBack))
    if (!searching) top.addView(ImageView(this).apply {
        setImageResource(R.drawable.ic_sun)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(if (back) 25 else 32), dp(30)))
    top.addView(heading(getString(if (searching) R.string.timeline else R.string.app_name), 28f).apply {
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        setPadding(dp(7), 0, 0, 0)
        setAutoSizeTextTypeUniformWithPresetSizes(intArrayOf(15, 17, 19, 21, 23, 25, 28), android.util.TypedValue.COMPLEX_UNIT_SP)
    }, LinearLayout.LayoutParams(0, dp(48), 1f))
    if (welcome && resources.configuration.fontScale <= 1.32f) top.addView(languageRow(compact = true), LinearLayout.LayoutParams(-2, -2))
    else if (searching) top.addView(iconAction(getString(R.string.ui_add_manually), R.drawable.ic_plus) { chooseEntry() })
    else if (!welcome) top.addView(iconAction(words("Поиск по журналу","Search journal"), R.drawable.ic_search) { goToTimeline() })
    top.addView(iconAction(words("Меню", "Menu"), R.drawable.ic_menu) { journalMenu() })
    return top
}

/** Small actions share the same native bottom sheet. The editor behind it remains untouched. */
internal fun MainActivity.choices(title: String, fill: (LinearLayout, () -> Unit) -> Unit) {
    val sheet = Dialog(this)
    sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val list = column().apply {
        setPadding(dp(19), dp(12), dp(19), dp(18))
        background = bg(Paper.page, 22)
    }
    val line = row()
    line.addView(heading(title, 24f), LinearLayout.LayoutParams(0, -2, 1f))
    line.addView(iconAction(getString(R.string.ui_close), R.drawable.ic_close) { sheet.dismiss() })
    list.addView(line)
    fill(list) { sheet.dismiss() }
    sheet.setContentView(ScrollView(this).apply { addView(list) })
    sheet.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    sheet.show()
}

internal fun MainActivity.journalMenu() {
    choices(getString(R.string.app_name)) { menu, close ->
        fun link(label: String, icon: Int, click: () -> Unit) {
            menu.addView(action(label, icon) { close(); click() })
        }
        if (!onConversation) link(getString(R.string.diary), R.drawable.ic_book) { showConversation() }
        link(words("Сегодня", "Today"), R.drawable.ic_sun) { dayReview() }
        link(getString(R.string.documents), R.drawable.ic_paper) { labs.show() }
        link(getString(R.string.care), R.drawable.ic_calendar) { openSection(2) }
        link(words("Неделя и графики", "Week and charts"), R.drawable.ic_pulse) { Insights.show(this, 7, visibleOnly = true) }
        link(words("Самочувствие", "Well-being"), R.drawable.ic_sun) { checkIn() }
        link(words("Мои блюда", "My meals"), R.drawable.ic_diet) { meals() }
        link(getString(R.string.ui_add_manually), R.drawable.ic_plus) { chooseEntry() }
        link(words("Память", "Memory"), R.drawable.ic_book) { assistant.showMemory() }
        link(getString(R.string.settings), R.drawable.ic_dots) { openSection(3) }
        link(words("Ещё возможности", "More tools"), R.drawable.ic_plus) { assistant.skills() }
    }
}

private fun MainActivity.checkIn() {
    choices(words("Как вы сейчас?", "How do you feel?")) { panel, close ->
        panel.addView(text(words("Каждая отметка сохранится со временем. Через полчаса можно добавить ещё одну.",
            "Each check-in keeps its time. You can add another later."), 16f, Paper.muted))
        val options = if (russian) listOf("Тяжело","Не очень","Обычно","Хорошо","Отлично")
            else listOf("Rough","Not great","Okay","Good","Great")
        options.forEachIndexed { index, label ->
            val score = index + 1
            panel.addView(action("$score   ·   $label", arrow = false) {
                close()
                val entry = JSONObject().put("kind", "mood").put("title", label)
                    .put("source", getString(R.string.ui_manual_entry)).put("quickMood", true)
                    .put("sentAt", Instant.now().toString()).put("value", score.toString())
                    .put("unit", "/ 5").put("captureId", java.util.UUID.randomUUID().toString())
                store.put(entry)
                showConversation(entry.getString("id"))
                offerUndo(words("$label · отметка сохранена", "$label · check-in saved")) {
                    store.undoCapture(listOf(entry))
                }
            })
        }
        panel.addView(action(getString(R.string.ui_a_quiet_pause), R.drawable.ic_sleep) { close(); timer() })
    }
}

internal fun MainActivity.feedTime(record: JSONObject): String =
    runCatching {
        Instant.parse(record.optString("sentAt", record.optString("modifiedAt")))
            .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrDefault("")

/** 0.11 stored a separate, editable review. Recover it without replaying or classifying the message. */
private fun MainActivity.previousDraft(body: LinearLayout) {
    val prefs = AgentJobs.prefs(this)
    val raw = prefs.getString("chat.review",null) ?: return
    val old = runCatching { JSONObject(raw) }.getOrNull() ?: return
    val value = old.optString("text")
    if (value.isBlank()) return
    val original = store.records().firstOrNull { it.optString("id")==old.optString("source") } ?: return
    val label = words("Черновик из прошлой версии","Draft from the previous version")
    body.addView(action(label,R.drawable.ic_write) {
        choices(label) { panel,close ->
            panel.addView(text(value,17f).apply { setTextIsSelectable(true) })
            val date = listOf(old.optString("date"),old.optString("time")).filter(String::isNotBlank).joinToString(" · ")
            if (date.isNotBlank()) panel.addView(text(date,15f,Paper.muted))
            panel.addView(text(words("Всё осталось на телефоне. Новых напоминаний нет.",
                "Kept on this device. No new reminder was set."),15f,Paper.muted))
            panel.addView(action(words("Исходное сообщение","Original message")) {
                close()
                showConversation(original.getString("id"))
            })
            if (original.optString("originalText") != value && assistant.draftText() in setOf("",value) &&
                !assistant.hasVoiceDraft() && !assistant.hasPhotoDraft() && !prefs.contains("documentContext")) {
                panel.addView(button(words("Продолжить в чате","Continue in the conversation"),true) {
                    close()
                    assistant.editDraft(value)
                    prefs.edit().remove("chat.review").apply()
                    showConversation(edit=true)
                })
            }
            panel.addView(action(words("Закрыть черновик","Dismiss draft"),arrow=false) {
                close()
                prefs.edit().remove("chat.review").apply()
                offerUndo(words("Черновик закрыт","Draft dismissed")) {
                    prefs.edit().putString("chat.review",raw).commit()
                }
            })
        }
    })
}

internal class JournalFeed(private val a: MainActivity) {
    private var limit = 28
    private var openPageFor: String? = null

    fun render(body: LinearLayout, selected: String?) = with(a) {
        val all = store.records()
        val records = all.filter { enabled(domain(it)) || it.has("originalText") ||
            it.has("priorityEvent") || it.optString("id")==selected }
        val dated = records.filter {
            it.optString("kind") !in setOf("source", "lab") &&
                !it.optBoolean("calendarMissing") &&
                !it.optString("id").startsWith("hc-") &&
                !it.optString("id").startsWith("calendar-")
        }.sortedBy { it.optString("sentAt", it.optString("addedAt", it.optString("modifiedAt", it.optString("date")))) }
        val today = LocalDate.now()
        val target = dated.indexOfLast { it.optString("id") == selected }
        val start = maxOf(0, minOf(dated.size - limit, if (target >= 0) target else dated.size))
        if (start > 0) body.addView(action(words("Раньше", "Earlier entries"), R.drawable.ic_clock, false) {
            limit += 24
            showConversation(dated[start - 1].getString("id"))
        })
        val visible = dated.drop(start)
        val evidence = visible.filter { it.optJSONObject("agent")?.optString("widget") == "document" }
        if (selected==null) openPageFor=null
        val latestEvidence = evidence.firstOrNull { it.optString("id")==selected }
            ?: evidence.firstOrNull { it.optString("id")==openPageFor } ?: evidence.lastOrNull()
        openPageFor = latestEvidence?.optString("id")
        val results = JournalResults(a, all, latestEvidence?.optString("id"))
        var day = ""
        fun divider(date: String) {
            if (day == date) return
            day = date
            val caption = if (date == today.toString()) words("Сегодня, ", "Today, ") + dateLabel(date) else dateLabel(date)
            val isToday = date == today.toString()
            body.addView(text(if (isToday) "$caption  ›" else caption, 14f, if (isToday) Paper.pine else Paper.muted).apply {
                if (isToday) {
                    minHeight = dp(48)
                    isFocusable = true
                    contentDescription = words("Итоги дня · ", "Day review · ") + caption
                    setOnClickListener { dayReview() }
                }
                gravity = Gravity.CENTER
                isAccessibilityHeading = true
                setPadding(0, dp(14), 0, dp(14))
            })
        }
        if (dated.isEmpty()) {
            divider(today.toString())
            body.addView(heading(words("С чего начнём?", "What’s on your mind?"), 30f))
            body.addView(text(words("Оставьте мысль, запишите голос или добавьте файл. Всё будет здесь.",
                "Write a thought, record your voice or attach a file. Come back to it here."), 17f, Paper.muted))
            body.addView(action(words("Отметить самочувствие", "Check in"), R.drawable.ic_sun) { checkIn() })
            if (!Vault(a).configured()) body.addView(action(getString(R.string.connect_ai)) { aiSettings() })
            else if (!AgentJobs.enabled(a)) body.addView(action(words("Включить ответы OpenAI","Enable OpenAI replies")) { enableReplies() })
        }
        if (dated.isNotEmpty() && Vault(a).configured() && !AgentJobs.enabled(a) &&
            !AgentJobs.prefs(a).getBoolean("repliesDeclined",false)) {
            body.addView(action(words("Включить ответы OpenAI","Enable OpenAI replies"), R.drawable.ic_sun) {
                enableReplies()
            })
        }
        var statusShown = false
        fun todayStatus() {
            if (statusShown) return
            statusShown = true
            val status = column()
            sourcesToday(status,records,today)
            if (status.childCount>0) {
                divider(today.toString())
                body.addView(status)
            }
        }
        for (record in visible) {
            val id = record.getString("id")
            val kind = record.optString("kind")
            val event = Reminders.supported(record) || kind == "routine" && record.has("state")
            val daySent = if (event) runCatching {
                Instant.parse(record.getString("modifiedAt")).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            }.getOrNull() else null
            val entryDay = daySent ?: record.optString("date")
            if (entryDay==today.toString()) todayStatus()
            divider(entryDay)
            val group = column().apply { tag = id; setPadding(0, dp(4), 0, dp(8)) }
            when {
                record.has("priorityEvent") -> {
                    val current = AgentJobs.prefs(a).getString("priorityRevision",null) == record.optString("priorityRevision")
                    group.addView(action(words("Моя цель · ", "My goal · ") + record.optString("title"),R.drawable.ic_sun) {
                        if (current) priorities.pick { refresh() } else detail(record)
                    })
                    if (current) results.status(group,record)
                }
                record.has("originalText") -> message(group, record, results)
                kind == "labSource" -> document(group, record, results)
                else -> {
                    val value = if (record.has("value")) " · " + record.optString("value") + " " + record.optString("unit") else ""
                    val time = if (event) recordedDate(record) else feedTime(record)
                    val label = listOf(record.optString("title").ifBlank { kindLabel(kind) } + value, statusText(record), time)
                        .filter { it.isNotBlank() }.joinToString("  ·  ")
                    group.addView(action(label, if (kind == "mood") R.drawable.ic_sun else R.drawable.ic_book) { detail(record) })
                }
            }
            body.addView(group)
        }
        todayStatus()
        previousDraft(body)
        results.next(body,visible.lastOrNull()?.optString("id"))
    }

    private fun sourcesToday(body: LinearLayout, records: List<JSONObject>, today: LocalDate) = with(a) {
        val linked = records.filter { it.optString("id").startsWith("calendar-") && SourceSync.currentVisit(a,it) &&
            it.optString("state") == "planned" && VisitTime.day(it) >= today.toString() }.minByOrNull(VisitTime::sortKey)
        if (linked != null) {
            body.addView(action(linked.optString("title") + " · " + recordedDate(linked), R.drawable.ic_calendar) { detail(linked) })
        }
        val readings = JournalContext.visibleMetrics(a,records).filter { it.optString("id").startsWith("hc-") }
        if (readings.isNotEmpty()) {
            val week = DaySeries(readings, 7)
            val current = listOf(Metric.STEPS, Metric.SLEEP).map { week[it] }.filter { it.current.isNotEmpty() }
            if (current.isNotEmpty()) {
                body.addView(action(current.joinToString("  ·  ") {
                    val sample = it.current.maxBy { point -> point.key }
                    it.metric.title + " " + it.metric.readable(sample.value.value) +
                        if (sample.key==today) "" else " · " + dateLabel(sample.key.toString())
                }, R.drawable.ic_pulse) { Insights.show(a, 7, visibleOnly = true) })
            }
        }
    }

    private fun message(parent: LinearLayout, item: JSONObject, results: JournalResults) = with(a) {
        val bubble = column().apply {
            val corner = dp(21).toFloat()
            val tail = dp(5).toFloat()
            background = GradientDrawable().apply {
                setColor(Paper.faint)
                cornerRadii = floatArrayOf(corner,corner,corner,corner,tail,tail,corner,corner)
            }
            setPadding(dp(15), dp(8), dp(13), dp(6))
            setOnClickListener { detail(item) }
            isFocusable = true
        }
        val original = item.optString("originalText")
        if (item.has("photo")) results.photo(bubble,item)
        if (item.has("audio")) {
            val clip = File(filesDir, "sources/" + item.getString("audio"))
            if (clip.isFile) bubble.addView(action(words("Прослушать", "Play recording"), R.drawable.ic_play, false) { listen(clip) })
        }
        if (original.isNotBlank()) bubble.addView(text(original, 17f))
        if (item.optString("transcript").isNotBlank()) {
            bubble.addView(text(item.getString("transcript"),17f))
            bubble.addView(action(words("Исправить текст","Correct transcript"),R.drawable.ic_write,false) {
                correctTranscript(item)
            })
        }
        bubble.addView(text(feedTime(item), 12f, Paper.muted).apply { gravity = Gravity.END })
        parent.addView(bubble, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; marginStart = dp(29) })
        if (item.has("sourceId") && !item.has("agent")) {
            val source = store.records().firstOrNull { it.optString("id") == item.optString("sourceId") && it.optString("kind") == "labSource" }
            if (source != null) parent.addView(action(source.optString("title"), R.drawable.ic_paper) { assistant.revisit(item) })
        }
        results.status(parent,item)
        if (AgentJobs.deferred(a,item.getString("id"))) {
            val date = item.getJSONObject("agent").getString("reviewOn")
            parent.addView(action(words("Отменить проверку · ", "Cancel check · ") + dateLabel(date),R.drawable.ic_clock,false) {
                AgentJobs.stop(a,item.getString("id"),remove=true)
            })
        }
        val reply = item.optString("reply")
        val view = item.optJSONObject("agent")
        if (view != null) {
            if (view.optString("mode")!="quiet" || view.optString("remember").isNotBlank() ||
                view.optString("action") in setOf("portion","find_file") || view.optString("widget")=="meal" || item.has("web"))
                results.answer(replyColumn(parent),item,view)
        } else if (reply.isNotBlank()) {
            val output = replyColumn(parent)
            output.addView(assistant.markdownView(reply))
            output.addView(action(words("Озвучить", "Read aloud"), R.drawable.ic_play, false) { speakAnswer(reply) })
        }
    }

    private fun document(parent: LinearLayout, item: JSONObject, results: JournalResults) = with(a) {
        val id = item.getString("id")
        val section = replyColumn(parent)
        val view = item.optJSONObject("agent")
        if (view != null && item.optString("reply").isNotBlank()) {
            results.answer(section,item,view)
            section.addView(action(item.optString("title"),R.drawable.ic_dots) { labs.details(item) })
        } else {
            section.addView(heading(item.optString("title"), 21f))
            section.addView(text(DocumentQueue.phase(a, id).label(a), 15f, Paper.muted))
            section.addView(action(words("Открыть оригинал", "Open original"),R.drawable.ic_paper) { labs.preview(item) })
            section.addView(action(words("Действия с файлом","File options"),R.drawable.ic_dots) { labs.details(item) })
        }
        results.status(section,item)
        val phase = DocumentQueue.phase(a,id)
        val readable = phase in setOf(ReviewPhase.READY,ReviewPhase.PARTIAL)
        if (readable && view == null && AgentJobs.stage(a,id).isBlank() && AgentJobs.enabled(a))
            section.addView(action(words("Коротко о файле","Summarize this file"),R.drawable.ic_sun) {
                if (AgentJobs.fileAllowed(a,id)) AgentJobs.start(a,item,"summary")
                else explainThisFile(item)
            })
        section.addView(action(getString(R.string.ask_file), R.drawable.ic_write) { assistant.focusDocument(id, true) })
        if (AgentJobs.fileAllowed(a,id) && !AgentJobs.documents(a))
            section.addView(action(words("Отключить OpenAI для файла","Turn off OpenAI for this file"),arrow=false) {
                AgentJobs.revokeFile(a,id)
                refresh()
            })
    }

    private fun replyColumn(parent: LinearLayout): LinearLayout = with(a) {
        val row = row().apply { gravity = Gravity.TOP; setPadding(0, dp(12), 0, dp(4)) }
        row.addView(ImageView(a).apply {
            setImageResource(R.drawable.ic_sun)
            setColorFilter(Color.rgb(148, 83, 34))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(22), dp(28)))
        val content = column()
        row.addView(content, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(9) })
        parent.addView(row)
        content
    }
}
