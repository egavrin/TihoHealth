package app.tiho.health

import android.app.AlertDialog
import android.content.SharedPreferences
import android.graphics.Color
import android.widget.*
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** Separate from records and exports. Nothing here initiates network activity. */
internal class PersonalMemory(private val a: MainActivity, private val prefs: SharedPreferences) {
    private fun lines(): List<String> {
        val raw = prefs.getString("memories", null)
        if (raw == null)
            return listOfNotNull(prefs.getString("memo", null)?.trim()?.takeIf { it.isNotEmpty() })
        val array = JSONArray(raw)
        return (0 until array.length()).map { array.getString(it) }
    }

    val count
        get() = lines().size

    val include
        get() = prefs.getBoolean("includeMemories", false) && count > 0

    fun context() = lines().joinToString("\n") { "• $it" }

    fun contains(text: String) = lines().any { it.equals(text.trim(), true) }

    private fun save(next: List<String>) {
        val e = prefs.edit().putString("memories", JSONArray(next).toString()).remove("memo")
        if (next.isEmpty()) e.remove("includeMemories")
        e.apply()
    }

    fun remember(text: String): Boolean {
        val value = text.trim()
        if (value.isBlank()) return false
        if (contains(value)) {
            a.toast("Эта подсказка уже есть в памяти")
            return true
        }
        if (value.length > 480 || count >= 20 || context().length + value.length > 3000) {
            a.toast("Сократите подсказку или освободите место в памяти")
            return false
        }
        save(lines() + value)
        a.toast(
            if (include) "Подсказка добавлена для диалогов" else "Подсказка сохранена на телефоне"
        )
        return true
    }

    fun show(changed: () -> Unit) {
        val panel = a.column().apply { setPadding(a.dp(18), a.dp(4), a.dp(18), a.dp(14)) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle("Что учитывать в диалоге")
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton("Готово", null)
                .create()
        var dirty = false
        fun paint() {
            panel.removeAllViews()
            val items = lines()
            val switch =
                Switch(a).apply {
                    text = "Учитывать в запросах к OpenAI"
                    isChecked = include
                    isEnabled = items.isNotEmpty() && context().length <= 3100
                    minHeight = a.dp(48)
                    setOnCheckedChangeListener { _, on ->
                        prefs.edit().putBoolean("includeMemories", on).apply()
                        dirty = true
                        paint()
                    }
                }
            panel.addView(switch)
            panel.addView(
                a.text(
                    if (include)
                        "Для текста и голоса в диалоге. Перед отправкой можно убрать память. К фото и бланкам подсказки не добавляются."
                    else
                        "Только на этом телефоне. Скажите или напишите «Запомни, что я люблю короткие ответы».",
                    14f,
                )
            )
            fun edit(old: String?) {
                val body = a.column().apply { setPadding(a.dp(18), 0, a.dp(18), a.dp(8)) }
                val box = a.input(body, "Подсказка помощнику", old.orEmpty(), true)
                val d =
                    AlertDialog.Builder(a)
                        .setTitle(if (old == null) "Добавить в память" else "Изменить подсказку")
                        .setView(ScrollView(a).apply { addView(body) })
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Сохранить", null)
                if (old != null)
                    d.setNeutralButton("Забыть") { _, _ ->
                        save(lines().filterNot { it == old })
                        dirty = true
                        paint()
                    }
                val shown = d.show()
                shown.getButton(-1).setOnClickListener {
                    val value = box.text.toString().trim()
                    val other = lines().filterNot { it == old }
                    when {
                        value.isBlank() -> box.error = "Напишите подсказку"
                        value.length > 480 || other.sumOf { it.length + 3 } + value.length > 3000 ->
                            box.error = "Сократите текст подсказки"
                        other.any { it.equals(value, true) } ->
                            box.error = "Такая подсказка уже есть"
                        else -> {
                            if (old == null) save(other + value)
                            else save(lines().map { if (it == old) value else it })
                            dirty = true
                            shown.dismiss()
                            paint()
                        }
                    }
                }
            }
            if (items.size < 20) panel.addView(a.button("Добавить подсказку", true) { edit(null) })
            if (items.isNotEmpty())
                panel.addView(a.text("Нажмите на подсказку, чтобы изменить или забыть.", 13f))
            items.forEach { value ->
                panel.addView(
                    a.button(value) { edit(value) }
                        .apply {
                            isAllCaps = false
                            gravity =
                                android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
                            background = a.bg(Color.rgb(230, 239, 228), 14)
                        }
                )
            }
            if (items.isNotEmpty()) {
                panel.addView(
                    a.text(
                        "Удаление подсказки не меняет старые сообщения. Их можно удалить в разделе «Беседы».",
                        12f,
                    )
                )
                panel.addView(
                    a.button("Очистить память") {
                        AlertDialog.Builder(a)
                            .setTitle("Забыть все подсказки?")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Забыть всё") { _, _ ->
                                save(emptyList())
                                dirty = true
                                paint()
                            }
                            .show()
                    }
                )
            }
        }
        dialog.setOnDismissListener { if (dirty) changed() }
        paint()
        dialog.show()
    }
}

/** Chat text stays private on this device, never in the exported diary. */
internal class ChatHistory(private val a: MainActivity, private val prefs: SharedPreferences) {
    private fun recent(): List<JSONObject> {
        val entries = JSONArray(prefs.getString("chatArchive", "[]"))
        return (0 until entries.length()).map { entries.getJSONObject(it) }
    }

    private fun save(items: List<JSONObject>) =
        prefs.edit().putString("chatArchive", JSONArray(items.take(12)).toString()).apply()

    fun archive(thread: String) {
        if (thread.isBlank() || !prefs.getBoolean("keepChats", true)) return
        val row =
            JSONObject().put("body", thread.takeLast(6000)).put("date", LocalDate.now().toString())
        save(listOf(row) + recent().filterNot { it.optString("body") == thread })
    }

    fun show(current: String, resume: (String) -> Unit, reset: () -> Unit) {
        val panel = a.column().apply { setPadding(a.dp(18), a.dp(4), a.dp(18), a.dp(14)) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle("Беседы")
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton("Закрыть", null)
                .create()
        fun paint() {
            panel.removeAllViews()
            val history = recent()
            panel.addView(
                Switch(a).apply {
                    text = "Оставлять недавние беседы"
                    isChecked = prefs.getBoolean("keepChats", true)
                    minHeight = a.dp(48)
                    setOnCheckedChangeListener { _, checked ->
                        prefs.edit().putBoolean("keepChats", checked).apply()
                    }
                }
            )
            panel.addView(
                a.text(
                    "До 12 бесед на телефоне, до 6000 знаков в каждой. Продолжение открывает текст без отправки. Вложения остаются в ленте.",
                    13f,
                )
            )
            if (current.isNotBlank()) {
                panel.addView(a.text("Сейчас", 17f, bold = true))
                panel.addView(a.text(current.trim(), 15f))
                panel.addView(
                    a.button("Удалить текущую беседу") {
                        AlertDialog.Builder(a)
                            .setTitle("Удалить сообщения и ответ?")
                            .setMessage("Записи в дневнике и неотправленный текст останутся.")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Удалить") { _, _ ->
                                dialog.dismiss()
                                reset()
                            }
                            .show()
                    }
                )
            }
            if (history.isEmpty() && current.isBlank())
                panel.addView(a.text("Здесь появятся ваши беседы.", 16f))
            if (history.isNotEmpty()) panel.addView(a.text("Недавно", 17f, bold = true))
            history.forEach { r ->
                val body = r.getString("body")
                val first = body.trim().lineSequence().first().removePrefix("Вы · ").take(70)
                panel.addView(
                    a.button("${a.dateLabel(r.getString("date"))}  ·  $first") {
                        AlertDialog.Builder(a)
                            .setTitle("Сохранённая беседа")
                            .setMessage(body.trim())
                            .setPositiveButton("Продолжить") { _, _ ->
                                save(recent().filterNot { it.optString("body") == body })
                                archive(current)
                                dialog.dismiss()
                                resume(body)
                            }
                            .setNeutralButton("Удалить") { _, _ ->
                                save(recent().filterNot { it.optString("body") == body })
                                paint()
                            }
                            .setNegativeButton("Назад", null)
                            .show()
                    }
                )
            }
            if (history.isNotEmpty())
                panel.addView(
                    a.button("Очистить историю бесед") {
                        AlertDialog.Builder(a)
                            .setTitle("Удалить все беседы?")
                            .setMessage("Сохранённые записи и подсказки останутся на телефоне.")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Удалить") { _, _ ->
                                save(emptyList())
                                dialog.dismiss()
                                reset()
                            }
                            .show()
                    }
                )
        }
        paint()
        dialog.show()
    }
}
