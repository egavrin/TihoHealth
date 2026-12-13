package app.tiho.health

import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.provider.CalendarContract
import android.widget.LinearLayout
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

/** A timed visit is an instant. A date without a clock always stays on that calendar day. */
internal object VisitTime {
    private val short = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun instant(r: JSONObject): Instant? =
        if (r.optString("kind") == "task" && r.has("remindAt"))
            Instant.ofEpochMilli(r.getLong("remindAt"))
        else if (r.optString("kind") == "visit" && r.has("visitAt"))
            Instant.ofEpochMilli(r.getLong("visitAt"))
        else null

    fun day(r: JSONObject): String =
        instant(r)?.atZone(ZoneId.systemDefault())?.toLocalDate()?.toString() ?: r.optString("date")

    fun clock(r: JSONObject): String =
        instant(r)?.atZone(ZoneId.systemDefault())?.format(short).orEmpty()

    fun label(r: JSONObject): String =
        clock(r).takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()

    fun sortKey(r: JSONObject): String = day(r) + "T" + clock(r).ifEmpty { "24:00" }

    fun past(r: JSONObject, today: LocalDate): Boolean =
        instant(r)?.isBefore(Instant.now()) ?: (day(r) < today.toString())

    fun write(r: JSONObject, instant: Instant?, date: LocalDate) {
        if (instant == null) {
            r.remove("visitAt")
            r.remove("visitTime")
            r.remove("visitZone")
            r.remove("reminderMinutes")
            r.put("date", date.toString())
        } else {
            val local = instant.atZone(ZoneId.systemDefault())
            r.put("visitAt", instant.toEpochMilli())
                .put("visitZone", local.zone.id)
                .put("visitTime", local.format(short))
                .put("date", local.toLocalDate().toString())
        }
    }

    fun reminder(r: JSONObject): Instant? {
        if (
            r.optString("kind") != "visit" ||
                r.optString("state") == "done" ||
                r.optBoolean("reminderOff") || r.optBoolean("calendarMissing")
        )
            return null
        val visit = instant(r)
        return if (visit != null) visit.minusSeconds(lead(r) * 60L)
        else
            LocalDate.parse(r.getString("date"))
                .atTime(9, 0)
                .atZone(ZoneId.systemDefault())
                .toInstant()
    }

    fun lead(r: JSONObject) =
        r.optInt("reminderMinutes", 60).takeIf { it in listOf(15, 30, 60, 120, 1440) } ?: 60

    fun leadText(minutes: Int): String =
        when (minutes) {
            1440 -> localText("за сутки", "one day before")
            120 -> localText("за 2 часа", "2 hours before")
            60 -> localText("за час", "one hour before")
            else -> localText("за $minutes мин", "$minutes min before")
        }

    fun description(r: JSONObject): String {
        val whenText =
            if (instant(r) == null) localText("Время встречи не указано", "Appointment time unknown")
            else localText("Местное время · ${ZoneId.systemDefault().id}", "Local time · ${ZoneId.systemDefault().id}")
        if (r.optString("state") == "done") return whenText
        val reminder = reminder(r) ?: return localText("$whenText\nБез напоминания", "$whenText\nNo reminder")
        if (!reminder.isAfter(Instant.now())) return localText("$whenText\nВремя напоминания уже прошло", "$whenText\nReminder time has passed")
        val local = reminder.atZone(ZoneId.systemDefault())
        val date =
            if (local.toLocalDate().toString() == day(r)) ""
            else local.format(DateTimeFormatter.ofPattern("d MMMM, ", Locale.getDefault()))
        return localText("$whenText\nНапоминание · ${date}около ${local.format(short)}", "$whenText\nReminder · ${date}around ${local.format(short)}")
    }

    fun handoff(r: JSONObject): Intent {
        val whenAt = instant(r)
        val start =
            whenAt ?: LocalDate.parse(r.getString("date")).atStartOfDay(ZoneOffset.UTC).toInstant()
        return Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, r.optString("title"))
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, whenAt == null)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.toEpochMilli())
            .apply {
                if (whenAt == null)
                    putExtra(
                        CalendarContract.EXTRA_EVENT_END_TIME,
                        start.plusSeconds(86400).toEpochMilli(),
                    )
            }
    }
}

/**
 * Time and reminder are optional. Never turn the clock picker's initial position into saved data.
 */
internal class VisitTimeEditor(
    private val a: MainActivity,
    form: LinearLayout,
    existing: JSONObject?,
) {
    private val original = existing?.let(VisitTime::instant)
    private var time =
        original?.atZone(ZoneId.systemDefault())?.toLocalTime()?.withSecond(0)?.withNano(0)
            ?: existing?.optString("plannedTime")?.takeIf { it.isNotBlank() }?.let(LocalTime::parse)
    private var lead = existing?.let(VisitTime::lead) ?: 60
    private var off = existing?.optBoolean("reminderOff") == true
    private val region = a.column()

    init {
        form.addView(region)
        renderPicker()
    }

    private fun renderPicker(): Unit =
        with(a) {
            region.removeAllViews()
            val buttons = row()
            val current = time
            buttons.addView(
                button(if (current == null) localText("＋ Указать время", "＋ Set a time") else localText("$current  ·  изменить", "$current  ·  change")) {
                    val initial = time ?: LocalTime.now()
                    TimePickerDialog(
                            a,
                            { _, h, m ->
                                time = LocalTime.of(h, m)
                                renderPicker()
                            },
                            initial.hour,
                            initial.minute,
                            true,
                        )
                        .show()
                },
                LinearLayout.LayoutParams(0, -2, 1f),
            )
            if (current != null)
                buttons.addView(
                    button(localText("Убрать время", "Remove time")) {
                        time = null
                        renderPicker()
                    },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) },
                )
            region.addView(buttons)
            val options = if (current == null) listOf(0, -1) else listOf(15, 30, 60, 120, 1440, -1)
            fun label(value: Int) =
                when (value) {
                    -1 -> localText("Без напоминания", "No reminder")
                    0 -> localText("Напомнить около 09:00", "Remind me around 09:00")
                    else -> localText("Напомнить ", "Remind me ") + VisitTime.leadText(value)
                }
            val value = if (off) -1 else if (current == null) 0 else lead
            region.addView(
                button(label(value) + "  ›") {
                    AlertDialog.Builder(a)
                        .setTitle(localText("Напоминание", "Reminder"))
                        .setSingleChoiceItems(
                            options.map(::label).toTypedArray(),
                            options.indexOf(value),
                        ) { dialog, i ->
                            val picked = options[i]
                            off = picked == -1
                            if (picked > 0) lead = picked
                            dialog.dismiss()
                            renderPicker()
                        }
                        .setNegativeButton(localText("Отмена", "Cancel"), null)
                        .show()
                }
            )
            if (!off) region.addView(text(localText("Android может задержать уведомление.", "Android may delay the notification."), 12f))
        }

    fun apply(r: JSONObject, save: () -> Unit) {
        val date = LocalDate.parse(r.getString("date"))
        val local = time?.let { date.atTime(it) }
        fun finish(at: Instant?) {
            VisitTime.write(r, at, date)
            if (off) r.put("reminderOff", true) else r.remove("reminderOff")
            if (at != null && !off && lead != 60) r.put("reminderMinutes", lead)
            else r.remove("reminderMinutes")
            save()
        }
        if (local == null) return finish(null)
        val zone = ZoneId.systemDefault()
        if (original?.atZone(zone)?.toLocalDateTime()?.withSecond(0)?.withNano(0) == local)
            return finish(original)
        val offsets = zone.rules.getValidOffsets(local)
        when (offsets.size) {
            0 -> a.toast(localText("В этот день часы переводятся. Выберите существующее время", "The clock changes that day. Choose a valid time."))
            1 -> finish(local.toInstant(offsets.first()))
            else ->
                AlertDialog.Builder(a)
                    .setTitle(localText("В этот день время повторяется", "That time occurs twice on this day"))
                    .setItems(offsets.map { "$time  ·  UTC$it" }.toTypedArray()) { _, i ->
                        finish(local.toInstant(offsets[i]))
                    }
                    .setNegativeButton(localText("Отмена", "Cancel"), null)
                    .show()
        }
    }
}
