package app.tiho.health

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.*
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

internal class SourceControls(private val a: MainActivity) {
    private val prefs
        get() = SourceSync.prefs(a)

    private val calendar = SourceSync.CALENDAR
    private val health = SourceSync.HEALTH
    private val grant =
        a.registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
            finishHealth()
        }

    fun resume(only: String? = null) {
        if (!SourceSync.enabled(a, health) && !SourceSync.enabled(a, calendar)) return
        a.lifecycleScope.launch { if (SourceSync.refresh(a, only = only)) a.sourcesChanged() }
    }

    private fun status(type: String) =
        with(a) {
            if (!SourceSync.enabled(a, type)) return@with words("Не подключён", "Not connected")
            val time = prefs.getLong(type + "Last", 0)
            val stamp =
                if (time == 0L) ""
                else {
                    val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
                    " · " +
                        date.format(
                            DateTimeFormatter.ofPattern(
                                if (date.toLocalDate() == LocalDate.now()) "HH:mm"
                                else "d MMM, HH:mm",
                                resources.configuration.locales[0],
                            )
                        )
                }
            val n = prefs.getInt(type + "Count", 0)
            val mode =
                if (type == health) {
                    if (SourceSync.scope(a).none { SourceSync.allowed(a, it) }) "denied"
                    else prefs.getString("healthState", null)
                } else {
                    if (!SourceSync.allowed(a, Manifest.permission.READ_CALENDAR)) "denied"
                    else prefs.getString("calendarState", null)
                }
            when (mode) {
                "denied" -> words("Нет доступа · проверить", "Permission needed · review") + stamp
                "missing" ->
                    words("Календарь недоступен · проверить", "Calendar unavailable · review") +
                        stamp
                "unavailable" -> words("Сервис недоступен", "Service unavailable") + stamp
                "later" -> words("Данные задерживаются", "Update delayed") + stamp
                "partial" -> words("Частичный доступ", "Partial access") + stamp
                "review" -> words("Проверьте похожие записи", "Check similar entries") + stamp
                "ready" ->
                    if (type == health)
                        (if (n == 0) words("За 7 дней нет данных", "No data in 7 days")
                        else resources.getQuantityString(R.plurals.health_rows, n, n)) + stamp
                    else
                        (if (n == 0) words("Нет визитов в календаре", "No matching visits")
                        else words("Визитов · $n", "Visits · $n")) + stamp
                else -> words("Обновляем…", "Refreshing…")
            }
        }

    fun rows(parent: LinearLayout, connectedOnly: Boolean = false) =
        with(a) {
            if (connectedOnly && !SourceSync.enabled(a, health) && !SourceSync.enabled(a, calendar))
                return@with
            rule(parent, 12, 7)
            if (connectedOnly) parent.addView(eyebrow(words("Источники", "Sources")))
            if (!connectedOnly || SourceSync.enabled(a, calendar))
                parent.addView(
                    action(
                        words("Календарь", "Calendar") + "\n" + status(calendar),
                        R.drawable.ic_calendar,
                    ) {
                        calendar()
                    }
                )
            if (!connectedOnly && SourceSync.enabled(a,calendar)) {
                if (prefs.getBoolean("visitCheckFailed",false)) parent.addView(
                    text(words("Не удалось проверить новые события. Визит можно выбрать вручную.",
                        "Couldn’t check new events. You can still choose a visit."),14f,Paper.muted))
                parent.addView(action(words("Выбрать визит","Choose a visit"),R.drawable.ic_plus) {
                    CalendarReview.pick(a)
                })
            }
            if (!connectedOnly || SourceSync.enabled(a, health))
                parent.addView(
                    action(
                        "Health Connect\n" + status(health) + absentTypes(),
                        R.drawable.ic_pulse,
                    ) {
                        health()
                    }
                )
            if (!connectedOnly && SourceSync.enabled(a,health) &&
                (prefs.getInt("healthCount",0)==0 || absentTypes().isNotBlank() ||
                    prefs.getString("healthState",null)!="ready")) {
                parent.addView(text(words("Если записей пока нет, проверьте синхронизацию и источники в Health Connect.",
                    "For missing readings, check sync and data sources in Health Connect."),15f,Paper.muted))
                parent.addView(action(words("Проверить в Health Connect","Check in Health Connect"),R.drawable.ic_pulse) {
                    openHealth()
                })
            }
        }

    fun openHealth() {
        runCatching { a.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) }
            .onFailure { a.toast(a.words("Health Connect недоступен","Health Connect is unavailable")) }
    }

    private fun absentTypes() =
        with(a) {
            if (
                !SourceSync.enabled(a, health) ||
                    prefs.getString("healthState", null) != "ready" ||
                    prefs.getInt("healthCount", 0) == 0
            )
                return@with ""
            val scope = SourceSync.scope(a)
            val seen = prefs.getStringSet("healthSeen", null) ?: return@with ""
            val missing = buildList {
                if (HealthImport.steps in scope && "steps" !in seen) add(words("шаги", "steps"))
                if (HealthImport.sleep in scope && "sleep" !in seen) add(words("сон", "sleep"))
                if (HealthImport.exercise in scope && "activity" !in seen)
                    add(words("тренировки", "exercise"))
            }
            if (missing.isEmpty()) ""
            else words("\nНет данных · ", "\nNo data · ") + missing.joinToString()
        }

    private fun panel() = a.column().apply { setPadding(a.dp(21), a.dp(4), a.dp(21), a.dp(8)) }

    private fun check(parent: LinearLayout, title: String, initial: Boolean) =
        CheckBox(a).apply {
            text = title
            isChecked = initial
            textSize = 16f
            setTextColor(Paper.ink)
            minHeight = a.dp(50)
            parent.addView(this)
        }

    private fun form(title: String, type: String, panel: LinearLayout, save: () -> Boolean) =
        with(a) {
            val enabled = SourceSync.enabled(a, type)
            if (enabled)
                panel.addView(
                    text(
                        words(
                            "При отключении копии останутся в «Тихо».",
                            "Disconnecting keeps local copies.",
                        ),
                        14f,
                        Paper.muted,
                    )
                )
            val box =
                AlertDialog.Builder(a)
                    .setTitle(title)
                    .setView(ScrollView(a).apply { addView(panel) })
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(
                        if (enabled) words("Сохранить", "Save") else words("Подключить", "Connect"),
                        null,
                    )
            if (enabled)
                box.setNeutralButton(words("Отключить", "Disconnect")) { _, _ ->
                    SourceSync.disconnect(a, type)
                    refresh()
                }
            val shown = box.show()
            shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (save()) shown.dismiss()
            }
        }

    private fun denied(type: String) =
        with(a) {
            refresh()
            val title =
                if (type == calendar) words("Нет доступа к календарю", "Calendar permission needed")
                else words("Нет доступа к данным", "Health permission needed")
            val box =
                AlertDialog.Builder(a)
                    .setTitle(title)
                    .setMessage(
                        words(
                            "Можно продолжить вручную или изменить доступ в Android.",
                            "Keep using Tiho manually or review access in Android.",
                        )
                    )
                    .setNegativeButton(getString(R.string.ui_close), null)
                    .setPositiveButton(words("Настройки Android", "Android settings")) { _, _ ->
                        val entry =
                            if (type == calendar)
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + packageName),
                                )
                            else Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                        runCatching { startActivity(entry) }.onFailure { toast(title) }
                    }
            if (SourceSync.enabled(a, type))
                box.setNeutralButton(words("Отключить", "Disconnect")) { _, _ ->
                    SourceSync.disconnect(a, type)
                    refresh()
                }
            box.show()
            Unit
        }

    fun calendar() =
        with(a) {
            askPermission(Manifest.permission.READ_CALENDAR, denied = { denied(calendar) }) {
                lifecycleScope.launch {
                    val available =
                        withContext(Dispatchers.IO) {
                            runCatching { CalendarImport.visibleSources(a) }.getOrNull()
                        }
                    if (available == null) {
                        denied(calendar)
                        return@launch
                    }
                    if (available.isEmpty() && !SourceSync.enabled(a, calendar)) {
                        toast(getString(R.string.ui_no_visible_calendars_you_can_add))
                        return@launch
                    }
                    val c = panel()
                    c.addView(
                        text(
                            words(
                                "Тихо обновляет выбранные визиты и видит занятое время. События в календаре не изменятся.",
                                "Tiho refreshes linked visits and reads busy times. Your calendar stays unchanged.",
                            ),
                            15f,
                            Paper.muted,
                        )
                    )
                    val review = if (AgentJobs.enabled(a)) {
                        check(c,words("Находить визиты с OpenAI","Find visits with OpenAI"), CalendarReview.approved(a)).also {
                            c.addView(text(words(
                                "При открытии — названия новых событий из выбранных календарей. Без мест, описаний и участников. До 40 названий и двух платных запросов в день.",
                                "When you open Tiho, send new titles from the selected calendars. No location, description or attendee fields. Up to 40 titles and two paid calls a day."
                            ),14f,Paper.muted))
                        }
                    } else null
                    val selected = SourceSync.calendars(a)
                    val advanced = column().apply { visibility = android.view.View.GONE }
                    val expand = action(words("Календари и уведомления","Calendars and notifications"),R.drawable.ic_calendar) {
                        advanced.visibility = if (advanced.visibility==android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE
                    }
                    c.addView(expand)
                    c.addView(advanced)
                    val sourceChecks =
                        available.associate {
                            it.id to
                                check(
                                    advanced,
                                    it.name,
                                    !prefs.contains("calendarSourceIds") || it.id in selected,
                                )
                        }
                    if (selected.any { it !in sourceChecks })
                        advanced.addView(
                            text(
                                words(
                                    "Один из выбранных календарей недоступен.",
                                    "A selected calendar is unavailable.",
                                ),
                                14f,
                                Paper.error,
                            )
                        )
                    val days =
                        (listOf(7, 30, 90) + prefs.getInt("calendarDays", 30)).distinct().sorted()
                    val window =
                        Spinner(a).apply {
                            adapter =
                                ArrayAdapter(
                                    a,
                                    android.R.layout.simple_spinner_dropdown_item,
                                    days.map { words("На $it дней вперёд", "Next $it days") },
                                )
                            setSelection(days.indexOf(prefs.getInt("calendarDays", 30)))
                            minimumHeight = dp(50)
                            contentDescription = words("Период поиска", "Date range")
                            advanced.addView(this)
                        }
                    val alarms =
                        check(
                            advanced,
                            words("Напоминать о новых визитах", "Remind me about new visits"),
                            prefs.getBoolean("calendarAlarms", false),
                        )
                    form(words("Календарь", "Calendar"), calendar, c) {
                        val chosen =
                            sourceChecks
                                .filterValues { it.isChecked }
                                .keys
                                .map(Long::toString)
                                .toSet()
                        if (chosen.isEmpty()) {
                            toast(getString(R.string.ui_choose_at_least_one_calendar))
                            false
                        } else {
                            val period = days[window.selectedItemPosition]
                            fun connect(alerts: Boolean) {
                                SourceSync.configured(
                                    a,
                                    calendar,
                                    prefs
                                        .edit()
                                        .putStringSet("calendarSourceIds", chosen)
                                        .putString("calendarTitleGrant",
                                            if (review?.isChecked==true) AgentJobs.epoch(a) else null)
                                        .remove("visitCheckFailed")
                                        .putInt("calendarDays", period)
                                        .putBoolean("calendarAlarms", alerts)
                                        .putBoolean("calendarConnected", true),
                                )
                                refresh()
                                resume(calendar)
                            }
                            if (alarms.isChecked)
                                askPermission(
                                    Manifest.permission.POST_NOTIFICATIONS,
                                    denied = {
                                        connect(false)
                                        toast(
                                            words(
                                                "Календарь подключён без напоминаний",
                                                "Calendar connected without reminders",
                                            )
                                        )
                                    },
                                ) {
                                    connect(true)
                                }
                            else connect(false)
                            true
                        }
                    }
                }
            }
        }

    fun health() =
        with(a) {
            if (HealthConnectClient.getSdkStatus(a) != HealthConnectClient.SDK_AVAILABLE) {
                denied(health)
                return@with
            }
            val c = panel()
            c.addView(
                text(
                    words(
                        "Читать последние 7 дней при открытии. Копии останутся на устройстве.",
                        "Read the last 7 days on open. Copies stay on this device.",
                    ),
                    15f,
                    Paper.muted,
                )
            )
            val scope = SourceSync.scope(a).ifEmpty { HealthImport.permissions }
            val types =
                mapOf(
                    HealthImport.sleep to words("Сон", "Sleep"),
                    HealthImport.steps to words("Шаги", "Steps"),
                    HealthImport.exercise to words("Тренировки", "Exercise"),
                )
            val checks = types.mapValues { (name, title) -> check(c, title, name in scope) }
            val background =
                if (HealthImport.supportsBackground(a)) {
                    rule(c)
                    check(
                        c,
                        words("Обновлять и в фоне", "Also refresh in the background"),
                        prefs.getBoolean("healthBackground", false),
                    )
                } else null
            form("Health Connect", health, c) {
                val selected = checks.filterValues { it.isChecked }.keys
                if (selected.isEmpty()) {
                    toast(words("Выберите данные для чтения", "Choose what to read"))
                    false
                } else {
                    val requested =
                        if (background?.isChecked == true) selected + HealthImport.background
                        else selected
                    prefs.edit().putStringSet("pendingHealth", requested).apply()
                    if (requested.all { SourceSync.allowed(a, it) }) finishHealth()
                    else
                        runCatching { grant.launch(requested) }
                            .onFailure {
                                prefs.edit().remove("pendingHealth").apply()
                                denied(health)
                            }
                    true
                }
            }
        }

    private fun finishHealth() =
        with(a) {
            val requested = prefs.getStringSet("pendingHealth", null) ?: return@with
            prefs.edit().remove("pendingHealth").apply()
            val scope =
                requested
                    .intersect(HealthImport.permissions)
                    .filter { SourceSync.allowed(a, it) }
                    .toSet()
            if (scope.isEmpty()) {
                denied(health)
                return@with
            }
            val background =
                HealthImport.background in requested &&
                    SourceSync.allowed(a, HealthImport.background)
            SourceSync.configured(
                a,
                health,
                prefs
                    .edit()
                    .putStringSet("healthScope", scope)
                    .putBoolean("healthBackground", background),
            )
            if (scope != requested.intersect(HealthImport.permissions))
                toast(
                    words("Подключены только разрешённые данные", "Connected only permitted types")
                )
            else if (!background && HealthImport.background in requested)
                toast(words("Обновления при открытии", "Refreshing on open only"))
            refresh()
            resume(health)
        }
}
