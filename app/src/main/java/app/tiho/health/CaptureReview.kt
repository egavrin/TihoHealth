package app.tiho.health

import android.Manifest
import android.app.*
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.content.edit
import androidx.core.view.isEmpty
import java.time.*
import java.util.UUID
import org.json.JSONObject

/** A review is private transient state belonging to the existing composer, never a chat turn. */
internal class CaptureReview(
    private val a: MainActivity,
    private val prefs: SharedPreferences,
    private val focus: Focus,
    private val memory: PersonalMemory,
) {
    private val key = "chat.review"
    val active
        get() = prefs.contains(key)

    private var pendingSave = false

    fun clear() {
        prefs.edit { remove(key) }
    }

    fun begin(plan: LocalIntake) {
        val meta =
            JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("day", LocalDate.now().toString())
                .put("notes", (1 shl plan.notes.size) - 1)
                .put("alarm", plan.reminder != null)
                .put("reflection", plan.reflecting)
        plan.reminder?.date?.let { meta.put("date", it.toString()) }
        plan.reminder?.time?.let { meta.put("time", it.toString()) }
        update(meta)
    }

    private fun update(meta: JSONObject) {
        prefs.edit { putString(key, meta.toString()) }
    }

    private fun meta() = runCatching { JSONObject(prefs.getString(key, null)!!) }.getOrNull()

    fun plan(text: String): LocalIntake? {
        val m = meta() ?: return null
        val day = runCatching { LocalDate.parse(m.getString("day")) }.getOrNull() ?: return null
        return LocalIntake.read(text, day, m.optBoolean("reflection"))
    }

    fun token() = meta()?.optString("id")

    private fun notificationsEnabled(): Boolean {
        val manager = a.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel("care")?.importance !=
                NotificationManager.IMPORTANCE_NONE
    }

    /** A single, fully specified typed request can be approved in the composer itself. */
    fun directReminder(plan: LocalIntake?): Pair<String, Instant>? {
        val alarm = plan?.reminder ?: return null
        if (plan.notes.isNotEmpty() || plan.question != null || plan.tired || alarm.title.isBlank())
            return null
        val time = alarm.time ?: return null
        val local = alarm.date?.atTime(time) ?: return null
        val offset =
            ZoneId.systemDefault().rules.getValidOffsets(local).singleOrNull() ?: return null
        val at = local.toInstant(offset)
        if (!at.isAfter(Instant.now()) || !notificationsEnabled()) return null
        return alarm.title to at
    }

    fun content(
        raw: String,
        plan: LocalIntake,
        clip: View?,
        edit: () -> Unit,
        close: () -> Unit,
        another: (Boolean) -> Unit,
        refresh: () -> Unit,
        remember: () -> Unit,
        bottom: (View) -> Unit,
        answered: (String) -> Unit,
        commit: (String, List<String>, Pair<String, Instant>?) -> Unit,
    ): View =
        with(a) {
            val m = requireNotNull(meta())
            val left = column()
            val right = column()
            val proposing = plan.notes.isNotEmpty() || plan.reminder != null
            if (clip != null) left.addView(clip)
            if (proposing) left.addView(heading("Проверить текст", 23f))
            val transcript =
                inkButton(button(raw, false, edit), end = R.drawable.ic_write).apply {
                    textSize = 17f
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    typeface = android.graphics.Typeface.DEFAULT
                    setTextColor(Paper.ink)
                    background = surface(Paper.sand, 17)
                    setPadding(dp(14), dp(13), dp(14), dp(13))
                    contentDescription = "Изменить текст. $raw"
                }
            left.addView(transcript)
            val reply = LocalReply(a, focus, memory)
            reply.write(plan, left, right)
            if (!proposing && plan.question != null && reply.summary.isNotBlank()) {
                answered(reply.summary)
            }
            if (proposing) {
                val choices = if (right.isEmpty()) right else left
                rule(choices, 13, 8)
                choices.addView(heading("Что сохранить?", 24f))
                val commitButton = button("", true) {}
                val message =
                    text("", 14f, Paper.error).apply {
                        visibility = View.GONE
                        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                    }
                val alarm = plan.reminder
                val timeControls = column()
                var pickDate: (() -> Unit)? = null
                var pickTime: (() -> Unit)? = null
                val permissions =
                    action("Настроить уведомления в Android") {
                            val channel =
                                getSystemService(NotificationManager::class.java)
                                    .getNotificationChannel("care")
                            val settings =
                                if (channel?.importance == NotificationManager.IMPORTANCE_NONE)
                                    android.content
                                        .Intent(
                                            android.provider.Settings
                                                .ACTION_CHANNEL_NOTIFICATION_SETTINGS
                                        )
                                        .putExtra(
                                            android.provider.Settings.EXTRA_CHANNEL_ID,
                                            "care",
                                        )
                                else
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                    )
                            startActivity(
                                settings.putExtra(
                                    android.provider.Settings.EXTRA_APP_PACKAGE,
                                    packageName,
                                )
                            )
                        }
                        .apply { visibility = View.GONE }
                fun error(reason: String) {
                    message.text = reason
                    message.visibility = View.VISIBLE
                }
                fun redisplay() {
                    val amount =
                        Integer.bitCount(m.getInt("notes")) + if (m.optBoolean("alarm")) 1 else 0
                    commitButton.text =
                        when {
                            amount == 0 -> "Ничего не выбрано"
                            m.optBoolean("alarm") && !m.has("date") -> "Выбрать дату"
                            m.optBoolean("alarm") && !m.has("time") -> "Выбрать время"
                            m.optBoolean("alarm") && amount == 1 -> "Создать напоминание"
                            m.optBoolean("alarm") -> "Сохранить $amount и напомнить"
                            else -> "Сохранить $amount"
                        }
                    commitButton.isEnabled = amount > 0 && !pendingSave
                    commitButton.alpha = if (commitButton.isEnabled) 1f else .5f
                    timeControls.visibility = if (m.optBoolean("alarm")) View.VISIBLE else View.GONE
                    permissions.visibility = View.GONE
                    message.visibility = View.GONE
                }
                fun selection(name: String, initial: Boolean, write: (Boolean) -> Unit) {
                    if (choices.childCount > 2) rule(choices, 0, 0)
                    val box =
                        CheckBox(a).apply {
                            text = name
                            textSize = 17f
                            setTextColor(Paper.ink)
                            minHeight = dp(55)
                            setPadding(dp(10), dp(8), dp(4), dp(8))
                            isChecked = initial
                            setOnCheckedChangeListener { _, on ->
                                write(on)
                                update(m)
                                redisplay()
                            }
                        }
                    choices.addView(box)
                }
                for ((index, line) in plan.notes.withIndex()) {
                    val mask = 1 shl index
                    selection(line, m.getInt("notes") and mask != 0) { on ->
                        val original = m.getInt("notes")
                        m.put("notes", if (on) (original or mask) else (original and mask.inv()))
                    }
                }
                if (plan.notes.isNotEmpty())
                    choices.addView(
                        text(
                            (if (
                                plan.notes.any {
                                    it.contains("результат", true) || it.contains("бланк", true)
                                }
                            )
                                "В дневник, без привязки к визиту. Ожидания останутся открытыми."
                            else if (plan.notes.size == 1) "Заметка в дневнике."
                            else "Отдельные заметки в дневнике.") +
                                if (clip != null) " Только выбранный текст, без звука." else "",
                            14f,
                            Paper.muted,
                        )
                    )
                if (alarm != null) {
                    if (plan.notes.isNotEmpty()) rule(choices)
                    selection("Напомнить · " + alarm.title, m.getBoolean("alarm")) {
                        m.put("alarm", it)
                    }
                    val date = runCatching { LocalDate.parse(m.getString("date")) }.getOrNull()
                    val time = runCatching { LocalTime.parse(m.getString("time")) }.getOrNull()
                    val dayLabel =
                        when (date) {
                            null -> "Выбрать дату"
                            LocalDate.now() -> "Сегодня, " + dateLabel(date.toString())
                            LocalDate.now().plusDays(1) -> "Завтра, " + dateLabel(date.toString())
                            else -> dateLabel(date.toString())
                        }
                    pickDate = {
                        val day = date ?: LocalDate.now()
                        DatePickerDialog(
                                a,
                                { _, y, month, d ->
                                    m.put("date", LocalDate.of(y, month + 1, d).toString())
                                    update(m)
                                    refresh()
                                },
                                day.year,
                                day.monthValue - 1,
                                day.dayOfMonth,
                            )
                            .apply {
                                datePicker.minDate =
                                    LocalDate.now()
                                        .atStartOfDay(ZoneId.systemDefault())
                                        .toInstant()
                                        .toEpochMilli()
                            }
                            .show()
                    }
                    timeControls.addView(action(dayLabel, R.drawable.ic_calendar, click = pickDate))
                    pickTime = {
                        TimePickerDialog(
                                a,
                                { _, hour, minute ->
                                    m.put("time", LocalTime.of(hour, minute).toString())
                                    update(m)
                                    refresh()
                                },
                                time?.hour ?: 9,
                                time?.minute ?: 0,
                                true,
                            )
                            .show()
                    }
                    timeControls.addView(
                        action(
                            time?.let { "Около $it" } ?: "Во сколько напомнить?",
                            R.drawable.ic_clock,
                            click = pickTime,
                        )
                    )
                    timeControls.addView(
                        text("Android может задержать уведомление.", 13f, Paper.muted)
                    )
                    choices.addView(timeControls)
                }
                choices.addView(message)
                choices.addView(permissions)
                choices.addView(commitButton)
                redisplay()
                commitButton.setOnClickListener {
                    if (pendingSave || token() != m.optString("id")) return@setOnClickListener
                    val notes =
                        plan.notes.filterIndexed { i, _ -> m.getInt("notes") and (1 shl i) != 0 }
                    val request =
                        if (m.optBoolean("alarm") && alarm != null) {
                            if (alarm.title.isBlank()) {
                                error("Поправьте текст и укажите, о чём напомнить.")
                                return@setOnClickListener
                            }
                            if (!m.has("date")) {
                                pickDate?.invoke()
                                return@setOnClickListener
                            }
                            if (!m.has("time")) {
                                pickTime?.invoke()
                                return@setOnClickListener
                            }
                            val local =
                                runCatching {
                                        LocalDate.parse(m.getString("date"))
                                            .atTime(LocalTime.parse(m.getString("time")))
                                    }
                                    .getOrNull()
                            if (local == null) {
                                error(
                                    if (m.has("date")) "Выберите время напоминания."
                                    else "Укажите дату и время."
                                )
                                return@setOnClickListener
                            }
                            val offsets = ZoneId.systemDefault().rules.getValidOffsets(local)
                            if (offsets.size != 1) {
                                error("На это время приходится перевод часов. Выберите другое.")
                                return@setOnClickListener
                            }
                            val at = local.toInstant(offsets.single())
                            if (!at.isAfter(Instant.now())) {
                                error("Это время уже прошло. Выберите другое.")
                                return@setOnClickListener
                            }
                            alarm.title to at
                        } else null
                    if (notes.isEmpty() && request == null) return@setOnClickListener
                    pendingSave = true
                    commitButton.isEnabled = false
                    fun submit() {
                        pendingSave = false
                        commitButton.isEnabled = true
                        if (!commitButton.isAttachedToWindow || token() != m.getString("id")) return
                        if (request != null && !notificationsEnabled()) {
                            permissions.visibility = View.VISIBLE
                            error(
                                "Уведомления выключены. Напоминание не создано. Включите их в Android или снимите выбор."
                            )
                            return
                        }
                        commit(m.getString("id"), notes, request)
                    }
                    if (
                        request != null &&
                            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                PackageManager.PERMISSION_GRANTED
                    )
                        askPermission(
                            Manifest.permission.POST_NOTIFICATIONS,
                            denied = { submit() },
                        ) {
                            submit()
                        }
                    else submit()
                }
                choices.addView(action("Вернуться без сохранения", arrow = false) { close() })
            } else {
                if (plan.question != null || plan.changedPlans) {
                    right.addView(
                        action(
                            if (focus.selected == Priority.OPEN) "Выбрать приоритет"
                            else "Приоритет · " + focus.selected.label
                        ) {
                            focus.pick {
                                a.refresh()
                                if (plan.question == null) refresh()
                            }
                        }
                    )
                }
                if (plan.changedPlans || plan.question == LocalIntake.Question.PRIORITY)
                    right.addView(action("Что в памяти") { remember() })
                val footer =
                    row().apply {
                        val label =
                            when {
                                plan.clarification != null -> "Поправить текст"
                                plan.talkOnly -> "Продолжить разговор"
                                else -> "Другой вопрос"
                            }
                        addView(
                            inkButton(
                                    button(label, false) {
                                        if (plan.clarification != null) edit()
                                        else another(plan.talkOnly)
                                    },
                                    R.drawable.ic_write,
                                )
                                .apply {
                                    background = surface(Paper.page, 26, Paper.pine)
                                    minHeight = dp(52)
                                    textSize = 16f
                                },
                            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) },
                        )
                        if (plan.clarification == null)
                            addView(
                                iconAction(
                                        if (clip != null) "Голосовой черновик" else "Говорить",
                                        R.drawable.ic_talk,
                                    ) {
                                        clear()
                                        a.assistant.nextVoice(plan.talkOnly)
                                    }
                                    .apply { background = surface(Paper.faint, 26) },
                                LinearLayout.LayoutParams(dp(52), dp(52)),
                            )
                    }
                val content = column()
                content.addView(
                    AdaptiveColumns(
                        a,
                        left,
                        right,
                        divided = true,
                        pictureWhenWide = true,
                        followUp = reply.followUp,
                    )
                )
                bottom(footer)
                return@with content
            }
            return@with AdaptiveColumns(a, left, right, divided = true, followUp = reply.followUp)
        }
}
