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
            if (!r.has("resultIds")) return r
            val remaining = ids(r).filterNot { it in deleted }
            if (remaining.isEmpty()) r.remove("resultIds")
            else r.put("resultIds", JSONArray(remaining))
            return r
        }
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
            a.toast("Записи изменились. Откройте их заново.")
            return
        }
        if (add) latest.put("resultIds", JSONArray((ids(latest) + id).distinct()))
        else without(latest, setOf(id))
        runCatching { a.store.put(latest) }
            .onFailure {
                a.toast("Связь не удалось сохранить")
                return
            }
        a.refresh()
        repaint(latest)
        a.toast(
            if (add) "Документ связан. Задача остаётся в ожидании."
            else "Связь снята. Документ остался в истории."
        )
    }

    private fun choose(title: String, options: List<JSONObject>, choose: (JSONObject) -> Unit) {
        val labels =
            options.map { r -> r.getString("title") + "  ·  " + a.dateLabel(r.optString("date")) }
        AlertDialog.Builder(a)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, i -> choose(options[i]) }
            .setNegativeButton("Отмена", null)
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
                    a.button("Связано · " + task.getString("title")) {
                        if (review) {
                            AlertDialog.Builder(a)
                                .setTitle(task.getString("title"))
                                .setMessage(
                                    "Документ останется в истории. Статус задачи не изменится."
                                )
                                .setPositiveButton("Убрать связь") { _, _ ->
                                    change(task, doc, false) { render() }
                                }
                                .setNegativeButton("Назад", null)
                                .show()
                        } else a.detail(task)
                    }
                )
            }
            if (review && linked.isNotEmpty())
                area.addView(
                    a.text("Связь с оригиналом сохранена. Показатели подтверждаются отдельно.", 13f)
                )
            if (possible.isEmpty()) return
            val only = possible.singleOrNull()
            val label =
                if (only == null) "Связать с ожидающим делом…"
                else "Связать с «${only.getString("title")}»"
            area.addView(
                a.button(label) {
                    fun link(task: JSONObject) = change(task, doc, true) { render() }
                    if (only != null) link(only)
                    else choose("Связать документ с делом", possible, ::link)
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
        if (linked.isNotEmpty())
            parent.addView(a.text("Документы · ${linked.size}", 17f, bold = true))
        linked.forEach { doc ->
            parent.addView(a.button("Открыть · " + doc.getString("title")) { a.labs.preview(doc) })
        }
        if (waiting(task) && other.isNotEmpty())
            parent.addView(
                a.button("Связать с документом") {
                    choose("Какой документ приложить?", other) { change(task, it, true, ::refresh) }
                }
            )
        if (linked.isNotEmpty())
            parent.addView(
                a.button("Убрать связь с документом") {
                    choose("Снять связь, сохранив документ", linked) {
                        change(task, it, false, ::refresh)
                    }
                }
            )
    }

    fun allWaiting(items: List<JSONObject>) {
        val panel = a.column().apply { setPadding(a.dp(18), a.dp(6), a.dp(18), a.dp(12)) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle("В ожидании · ${items.size}")
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton("Закрыть", null)
                .create()
        items.forEach { r ->
            val count = ids(r).size
            val caption =
                if (count == 0) "Добавлено ${a.dateLabel(r.getString("date"))} · без срока"
                else "Документов · $count  /  без срока"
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
