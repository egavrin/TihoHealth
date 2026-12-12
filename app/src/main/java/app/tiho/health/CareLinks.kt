package app.tiho.health

import android.app.AlertDialog
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONArray
import org.json.JSONObject

/** A result is separate from the reason for a follow-up. Nothing here changes its state. */
internal class CareLinks(private val a: MainActivity) {
    companion object {
        fun waiting(r: JSONObject) =
            r.optString("kind") in setOf("task", "result") && r.optString("state") == "waiting"

        fun ids(r: JSONObject): List<String> {
            val items = r.optJSONArray("resultIds") ?: return emptyList()
            return (0 until items.length())
                .mapNotNull { items.optString(it).takeIf(String::isNotBlank) }
                .distinct()
        }

        fun without(r: JSONObject, deleted: Set<String>): JSONObject {
            if (r.optString("upcomingVisitId") in deleted) r.remove("upcomingVisitId")
            if (!r.has("resultIds")) return r
            val remaining = ids(r).filterNot { it in deleted }
            if (remaining.isEmpty()) r.remove("resultIds")
            else r.put("resultIds", JSONArray(remaining))
            return r
        }
    }

    /** A future destination is separate from visitId, the past visit where a note was taken. */
    fun visitPicker(parent: LinearLayout, selected: String?, changed: (String?) -> Unit) {
        val today = java.time.LocalDate.now()
        fun upcoming()=a.store.records().filter {
            it.optString("kind")=="visit" && it.optString("state")=="planned" &&
                !it.optBoolean("calendarMissing") && !VisitTime.past(it,today)
        }.sortedBy(VisitTime::sortKey)
        val current=upcoming().firstOrNull { it.optString("id")==selected }
        if (current==null && selected.isNullOrBlank() && upcoming().isEmpty()) return
        fun label(r: JSONObject)=r.optString("title")+" · "+a.recordedDate(r)
        val prompt=a.words("Связать с визитом","Link to a visit")
        val blank=a.words("Без визита","No visit")
        val text=current?.let { a.words("К визиту · ","For visit · ")+label(it) }
            ?: if(selected.isNullOrBlank()) prompt else a.words("Визит недоступен · изменить","Visit unavailable · change")
        val button=a.action(text,R.drawable.ic_calendar) {}
        button.setOnClickListener {
            val choices=upcoming()
            val description=a.text(if(a.nextSteps.preparationAvailable())
                a.words("Накануне визита предложу добавить связанный документ в заметку. Подсказки можно отключить в настройках.",
                    "The day before, Tiho can suggest adding the linked document to a brief. Turn this off in Settings.")
                else a.words("Подсказки к визитам отключены в настройках.","Visit suggestions are off in Settings."),15f,Paper.muted)
            val body=a.column().apply { setPadding(a.dp(21),a.dp(6),a.dp(21),a.dp(7)); addView(description) }
            val box=AlertDialog.Builder(a)
                .setTitle(a.words("К какому визиту?","Which visit?"))
                .setView(ScrollView(a).apply { addView(body) })
                .setNegativeButton(R.string.cancel,null).create()
            (choices + listOf(null)).forEach { visit ->
                body.addView(a.action(if (visit==null) blank else label(visit)) {
                    box.dismiss()
                    button.text=if(visit==null) prompt else a.words("К визиту · ","For visit · ")+label(visit)
                    changed(visit?.getString("id"))
                })
            }
            box.show()
        }
        parent.addView(button)
    }

    private fun change(
        task: JSONObject,
        doc: JSONObject,
        add: Boolean,
        repaint: (JSONObject) -> Unit,
    ) {
        val records = a.store.records()
        val latest = records.firstOrNull { it.optString("id") == task.optString("id") }
        val id = doc.getString("id")
        if (
            latest == null ||
                (add && !waiting(latest)) ||
                records.none { it.optString("id") == id && it.optString("kind") == "labSource" }
        ) {
            a.toast(a.getString(R.string.ui_these_entries_have_changed_open_them))
            return
        }
        if (add) latest.put("resultIds", JSONArray((ids(latest) + id).distinct()))
        else without(latest, setOf(id))
        runCatching { a.store.put(latest) }
            .onFailure {
                a.toast(a.getString(R.string.ui_the_link_could_not_be_saved))
                return
            }
        a.refresh()
        repaint(latest)
        a.toast(
            if (add) a.getString(R.string.ui_document_linked_the_item_is_still)
            else a.getString(R.string.ui_unlinked_the_document_stays_in_your)
        )
    }

    private fun choose(title: String, options: List<JSONObject>, choose: (JSONObject) -> Unit) {
        val labels =
            options.map { r -> r.getString("title") + "  ·  " + a.dateLabel(r.optString("date")) }
        AlertDialog.Builder(a)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, i -> choose(options[i]) }
            .setNegativeButton(a.getString(R.string.ui_cancel), null)
            .show()
    }

    /** Available from an original or immediately below the extracted rows during share. */
    fun fromDocument(parent: LinearLayout, doc: JSONObject, review: Boolean = false) {
        val area = a.column()
        parent.addView(area)
        val id = doc.getString("id")
        fun render() {
            area.removeAllViews()
            val tasks =
                a.store
                    .records()
                    .filter { it.optString("kind") in setOf("task", "result") }
                    .sortedByDescending { it.optString("modifiedAt", it.optString("date")) }
            val linked = tasks.filter { id in ids(it) }
            val possible = tasks.filter { waiting(it) && id !in ids(it) }
            linked.forEach { task ->
                area.addView(
                    a.button(a.getString(R.string.ui_linked) + task.getString("title")) {
                        if (review) {
                            AlertDialog.Builder(a)
                                .setTitle(task.getString("title"))
                                .setMessage(
                                    a.getString(R.string.ui_the_document_will_remain_in_your)
                                )
                                .setPositiveButton(a.getString(R.string.ui_unlink)) { _, _ ->
                                    change(task, doc, false) { render() }
                                }
                                .setNegativeButton(a.getString(R.string.ui_back), null)
                                .show()
                        } else a.detail(task)
                    }
                )
            }
            if (review && linked.isNotEmpty())
                area.addView(
                    a.text(a.getString(R.string.ui_the_original_is_linked_review_readings), 13f)
                )
            if (possible.isEmpty()) return
            val only = possible.singleOrNull()
            val label =
                if (only == null) a.getString(R.string.ui_link_to_a_waiting_item)
                else a.words("Связать с «${only.getString("title")}»", "Link to “${only.getString("title")}”")
            area.addView(
                a.button(label) {
                    fun link(task: JSONObject) = change(task, doc, true) { render() }
                    if (only != null) link(only)
                    else choose(a.getString(R.string.ui_link_document_to_an_item), possible, ::link)
                }
            )
        }
        render()
    }

    fun fromTask(parent: LinearLayout, task: JSONObject, close: () -> Unit) {
        if (task.optString("kind") !in setOf("task", "result")) return
        val docs =
            a.store
                .records()
                .filter { it.optString("kind") == "labSource" }
                .asReversed()
                .sortedByDescending { it.optString("date") }
        val linked = docs.filter { it.getString("id") in ids(task) }
        val other = docs - linked.toSet()
        fun refresh(latest: JSONObject) {
            close()
            a.detail(latest)
        }
        if (waiting(task)) visitPicker(parent,task.optString("upcomingVisitId")) { id ->
            val latest=a.store.records().find { it.optString("id")==task.optString("id") && waiting(it) }
            if(latest!=null) {
                if (id==null) latest.remove("upcomingVisitId") else latest.put("upcomingVisitId",id)
                a.store.put(latest)
                if (id!=null) a.nextSteps.visitSelected()
                a.refresh()
                refresh(latest)
            }
        }
        if (linked.isNotEmpty())
            parent.addView(a.text(a.getString(R.string.ui_documents_1_s, linked.size), 17f, bold = true))
        linked.forEach { doc ->
            parent.addView(a.button(a.getString(R.string.ui_open) + doc.getString("title")) { a.labs.preview(doc) })
        }
        if (waiting(task) && other.isNotEmpty())
            parent.addView(
                a.button(a.getString(R.string.ui_link_a_document)) {
                    choose(a.getString(R.string.ui_which_document), other) { change(task, it, true, ::refresh) }
                }
            )
        if (linked.isNotEmpty())
            parent.addView(
                a.button(a.getString(R.string.ui_unlink_a_document)) {
                    choose(a.getString(R.string.ui_unlink_and_keep_the_document), linked) {
                        change(task, it, false, ::refresh)
                    }
                }
            )
    }

    fun allWaiting(items: List<JSONObject>) {
        val panel = a.column().apply { setPadding(a.dp(18), a.dp(6), a.dp(18), a.dp(12)) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.ui_waiting_1_s, items.size))
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton(a.getString(R.string.ui_close), null)
                .create()
        items.forEach { r ->
            val count = ids(r).size
            val caption =
                if (count == 0) a.words("Добавлено ${a.dateLabel(r.getString("date"))} · без срока", "Added ${a.dateLabel(r.getString("date"))} · no deadline")
                else a.getString(R.string.ui_documents_1_s_no_deadline, count)
            panel.addView(
                a.button(r.getString("title") + "\n" + caption) {
                    dialog.dismiss()
                    a.detail(r)
                }
            )
        }
        dialog.show()
    }
}
