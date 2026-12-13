package app.tiho.health

import android.app.AlertDialog
import android.content.SharedPreferences
import android.widget.*
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** Separate from records and exports. Nothing here initiates network activity. */
internal class PersonalMemory(private val a: MainActivity, private val prefs: SharedPreferences) {
    companion object {
        fun entries(prefs: SharedPreferences): List<String> {
            val raw = prefs.getString("memories", null)
            if (raw == null)
                return listOfNotNull(prefs.getString("memo", null)?.trim()?.takeIf { it.isNotEmpty() })
            return JSONArray(raw).strings()
        }
    }

    private fun lines() = entries(prefs)

    val count
        get() = lines().size

    val include
        get() = prefs.getBoolean("includeMemories", false) && count > 0

    fun localHints() = lines()

    fun context() = lines().joinToString("\n") { "• $it" }

    fun contains(text: String) = lines().any { it.equals(text.trim(), true) }

    private fun save(next: List<String>) {
        val e = prefs.edit().putString("memories", JSONArray(next).toString()).remove("memo")
        if (next.isEmpty()) e.remove("includeMemories")
        e.apply()
    }

    fun record(value: String, previous: String): Boolean {
        if (previous.isBlank()) return remember(value)
        val before = lines()
        if (previous !in before || contains(value) || value.length !in 2..240) return false
        val next = before.map { if (it == previous) value else it }
        if (next.joinToString("\n").length > 3000) return false
        save(next)
        a.toast(a.words("Память обновлена","Memory updated"))
        return true
    }

    fun remember(text: String): Boolean {
        val value = text.trim()
        if (value.isBlank()) return false
        if (contains(value)) {
            a.toast(a.getString(R.string.ui_already_remembered))
            return true
        }
        if (value.length > 480 || count >= 20 || context().length + value.length > 3000) {
            a.toast(a.getString(R.string.ui_shorten_this_preference_or_remove_another))
            return false
        }
        save(lines() + value)
        a.toast(
            if (include) a.getString(R.string.ui_saved_for_conversations) else a.getString(R.string.ui_saved_on_this_device)
        )
        return true
    }

    fun show(changed: () -> Unit) {
        val panel = a.column().apply { setPadding(a.dp(18), a.dp(4), a.dp(18), a.dp(14)) }
        val dialog =
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.ui_what_to_keep_in_mind))
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton(a.getString(R.string.ui_done_2), null)
                .create()
        var dirty = false
        fun paint() {
            panel.removeAllViews()
            val items = lines()
            val switch =
                Switch(a).apply {
                    text = a.getString(R.string.ui_include_in_openai_requests)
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
                        a.getString(R.string.ui_for_questions_in_the_conversation_turn)
                    else
                        a.getString(R.string.ui_only_on_this_device_try_remember),
                    14f,
                )
            )
            fun edit(old: String?) {
                val body = a.column().apply { setPadding(a.dp(18), 0, a.dp(18), a.dp(8)) }
                val box = a.input(body, a.getString(R.string.ui_preference), old.orEmpty(), true)
                val d =
                    AlertDialog.Builder(a)
                        .setTitle(if (old == null) a.getString(R.string.ui_add_to_memory) else a.getString(R.string.ui_edit_preference))
                        .setView(ScrollView(a).apply { addView(body) })
                        .setNegativeButton(a.getString(R.string.ui_cancel), null)
                        .setPositiveButton(a.getString(R.string.ui_save), null)
                if (old != null)
                    d.setNeutralButton(a.getString(R.string.ui_forget)) { _, _ ->
                        save(lines().filterNot { it == old })
                        dirty = true
                        paint()
                    }
                val shown = d.show()
                shown.getButton(-1).setOnClickListener {
                    val value = box.text.toString().trim()
                    val other = lines().filterNot { it == old }
                    when {
                        value.isBlank() -> box.error = a.getString(R.string.ui_enter_a_preference)
                        value.length > 480 || other.sumOf { it.length + 3 } + value.length > 3000 ->
                            box.error = a.getString(R.string.ui_shorten_the_preference)
                        other.any { it.equals(value, true) } ->
                            box.error = a.getString(R.string.ui_preference_already_exists)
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
            if (items.size < 20) panel.addView(a.button(a.getString(R.string.ui_add_a_preference), true) { edit(null) })
            if (items.isNotEmpty())
                panel.addView(a.text(a.getString(R.string.ui_tap_a_preference_to_change_it), 13f))
            items.forEach { value ->
                panel.addView(
                    a.button(value) { edit(value) }
                        .apply {
                            isAllCaps = false
                            gravity =
                                android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
                            background = a.bg(Paper.faint, 14)
                        }
                )
            }
            if (items.isNotEmpty()) {
                panel.addView(
                    a.text(
                        a.getString(R.string.ui_forgetting_a_preference_does_not_alter),
                        12f,
                    )
                )
                panel.addView(
                    a.button(a.getString(R.string.ui_clear_memory)) {
                        AlertDialog.Builder(a)
                            .setTitle(a.getString(R.string.ui_forget_all_preferences))
                            .setNegativeButton(a.getString(R.string.ui_cancel), null)
                            .setPositiveButton(a.getString(R.string.ui_forget_all)) { _, _ ->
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
                .setTitle(a.getString(R.string.ui_earlier_conversations))
                .setView(ScrollView(a).apply { addView(panel) })
                .setNegativeButton(a.getString(R.string.ui_close), null)
                .create()
        fun paint() {
            panel.removeAllViews()
            val history = recent()
            panel.addView(
                Switch(a).apply {
                    text = a.getString(R.string.ui_keep_recent_conversations)
                    isChecked = prefs.getBoolean("keepChats", true)
                    minHeight = a.dp(48)
                    setOnCheckedChangeListener { _, checked ->
                        prefs.edit().putBoolean("keepChats", checked).apply()
                        if (!checked) AgentJobs.disable(a)
                    }
                }
            )
            panel.addView(
                a.text(
                    a.getString(R.string.ui_up_to_12_earlier_conversations_on),
                    13f,
                )
            )
            if (current.isNotBlank()) {
                panel.addView(a.text(a.getString(R.string.ui_current_2), 17f, bold = true))
                panel.addView(a.text(current.trim(), 15f))
                panel.addView(
                    a.button(a.getString(R.string.ui_delete_current_conversation)) {
                        AlertDialog.Builder(a)
                            .setTitle(a.getString(R.string.ui_remove_the_messages_and_reply))
                            .setMessage(a.getString(R.string.ui_journal_entries_and_unsent_text_will))
                            .setNegativeButton(a.getString(R.string.ui_cancel), null)
                            .setPositiveButton(a.getString(R.string.ui_delete)) { _, _ ->
                                dialog.dismiss()
                                reset()
                            }
                            .show()
                    }
                )
            }
            if (history.isEmpty() && current.isBlank())
                panel.addView(a.text(a.getString(R.string.ui_earlier_conversations_will_appear_here), 16f))
            if (history.isNotEmpty()) panel.addView(a.text(a.getString(R.string.ui_recent), 17f, bold = true))
            history.forEach { r ->
                val body = r.getString("body")
                val first = body.trim().lineSequence().first().removePrefix("Вы · ").take(70)
                panel.addView(
                    a.button("${a.dateLabel(r.getString("date"))}  ·  $first") {
                        AlertDialog.Builder(a)
                            .setTitle(a.getString(R.string.ui_saved_conversation))
                            .setMessage(body.trim())
                            .setPositiveButton(a.getString(R.string.ui_continue)) { _, _ ->
                                save(recent().filterNot { it.optString("body") == body })
                                archive(current)
                                dialog.dismiss()
                                resume(body)
                            }
                            .setNeutralButton(a.getString(R.string.ui_delete)) { _, _ ->
                                save(recent().filterNot { it.optString("body") == body })
                                paint()
                            }
                            .setNegativeButton(a.getString(R.string.ui_back), null)
                            .show()
                    }
                )
            }
            if (history.isNotEmpty())
                panel.addView(
                    a.button(a.getString(R.string.ui_clear_conversation_history)) {
                        AlertDialog.Builder(a)
                            .setTitle(a.getString(R.string.ui_delete_all_conversations))
                            .setMessage(a.getString(R.string.ui_saved_entries_and_preferences_will_stay))
                            .setNegativeButton(a.getString(R.string.ui_cancel), null)
                            .setPositiveButton(a.getString(R.string.ui_delete)) { _, _ ->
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
