package app.tiho.health

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.health.connect.client.HealthConnectClient
import androidx.work.*
import java.time.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Background refresh is local. Foreground title review has a separate, explicit grant. */
internal object SourceSync {
    const val CALENDAR = "calendar"
    const val HEALTH = "health"
    private const val WORK = "read-connected-sources"
    private val serial = Mutex()

    fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun Set<String>?.orEmptyScope() = this.orEmpty().intersect(HealthImport.permissions)

    fun scope(c: Context) = prefs(c).getStringSet("healthScope", null).orEmptyScope()

    fun enabled(c: Context, type: String) =
        when (type) {
            CALENDAR -> prefs(c).getBoolean("calendarConnected", false)
            else -> scope(c).isNotEmpty()
        }

    fun allowed(c: Context, name: String) =
        c.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

    fun calendars(c: Context) =
        prefs(c)
            .getStringSet("calendarSourceIds", null)
            .orEmpty()
            .mapNotNull(String::toLongOrNull)
            .toSet()

    private fun mayRun(c: Context, type: String): Boolean =
        enabled(c, type) &&
            if (type == CALENDAR)
                allowed(c, Manifest.permission.READ_CALENDAR) && calendars(c).isNotEmpty()
            else
                prefs(c).getBoolean("healthBackground", false) &&
                    allowed(c, HealthImport.background) &&
                    scope(c).any { allowed(c, it) }

    fun schedule(c: Context) {
        val manager = WorkManager.getInstance(c)
        if (mayRun(c, CALENDAR) || mayRun(c, HEALTH)) {
            manager.enqueueUniquePeriodicWork(
                WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SourceWorker>(3, TimeUnit.HOURS)
                    .setInitialDelay(1, TimeUnit.HOURS)
                    .build(),
            )
        } else manager.cancelUniqueWork(WORK)
    }

    fun configured(c: Context, type: String, editor: SharedPreferences.Editor) {
        editor
            .putLong(type + "Revision", prefs(c).getLong(type + "Revision", 0) + 1)
            .remove(type + "Last")
            .remove(type + "State")
            .remove(type + "Count")
            .remove(type + "Seen")
            .commit()
        schedule(c)
    }

    fun disconnect(c: Context, type: String) {
        val editor = prefs(c).edit()
        if (type == CALENDAR) editor.putBoolean("calendarConnected", false)
            .remove("calendarTitleGrant").remove("reviewedTitles").remove("visitCheckFailed")
        else editor.remove("healthScope").remove("healthBackground")
        configured(c, type, editor)
    }

    /**
     * Imported history stays readable. Only visits from a current, permitted read can trigger
     * advice.
     */
    fun currentVisit(c: Context, r: org.json.JSONObject): Boolean {
        if (r.optBoolean("calendarMissing")) return false
        if (!r.optString("id").startsWith("calendar-")) return true
        val settings = prefs(c)
        return mayRun(c, CALENDAR) &&
            r.optLong("calendarSourceId") in calendars(c) &&
            settings.getString("calendarState", null) == "ready" &&
            System.currentTimeMillis() - settings.getLong("calendarLast", 0) in
                0..Duration.ofHours(8).toMillis() &&
            settings
                .getStringSet("calendarSeen", null)
                .orEmpty()
                .contains(
                    stamp(r.optString("calendarKey"), r.optLong("visitAt"), r.optString("date"))
                )
    }

    private fun stamp(key: String, instant: Long, day: String) =
        "$key@" + (if (instant == 0L) day else instant.toString())

    suspend fun refresh(c: Context, background: Boolean = false, only: String? = null): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val app = c.applicationContext
            serial.withLock {
                val cfg = prefs(app)
                var ran = false
                for (type in listOf(CALENDAR, HEALTH)) {
                    if (only != null && only != type || !enabled(app, type)) continue
                    if (background && !mayRun(app, type)) continue
                    val revision = cfg.getLong(type + "Revision", 0)
                    fun valid() =
                        enabled(app, type) &&
                            cfg.getLong(type + "Revision", 0) == revision &&
                            (!background || mayRun(app, type))
                    fun report(state: String, count: Int? = null, seen: Set<String>? = null) {
                        if (!valid()) return
                        val e = cfg.edit().putString(type + "State", state)
                        if (count != null)
                            e.putLong(type + "Last", System.currentTimeMillis())
                                .putInt(type + "Count", count)
                        if (seen != null) e.putStringSet(type + "Seen", seen)
                        e.apply()
                        ran = true
                    }
                    try {
                        val store = Store.shared(app)
                        if (type == CALENDAR) {
                            if (!allowed(app, Manifest.permission.READ_CALENDAR)) {
                                report("denied")
                                continue
                            }
                            val selected = calendars(app)
                            val day = LocalDate.now()
                            val days = cfg.getInt("calendarDays", 30).coerceIn(1, 365).toLong()
                            val events =
                                withContext(Dispatchers.IO) {
                                    val visible =
                                        CalendarImport.visibleSources(app).map { it.id }.toSet()
                                    if (selected.isEmpty() || !visible.containsAll(selected)) null
                                    else CalendarImport.read(app, selected.toList(), days, day)
                                }
                            ensureActive()
                            if (!valid()) continue
                            if (!allowed(app, Manifest.permission.READ_CALENDAR)) report("denied")
                            else if (events == null) report("missing")
                            else {
                                val visits = CalendarReview.select(app,events,store.records(),!background,::valid)
                                ensureActive()
                                if (!valid() || !allowed(app,Manifest.permission.READ_CALENDAR)) continue
                                // Local-only change token for suggestions based on calendar gaps.
                                val digest = java.security.MessageDigest.getInstance("SHA-256")
                                events.sortedBy { it.key }.forEach { event ->
                                    digest.update("${event.key}/${event.begin}/${event.end}/${event.allDay}\n".toByteArray())
                                }
                                cfg.edit().putString("busyRevision",android.util.Base64.encodeToString(
                                    digest.digest(),android.util.Base64.NO_WRAP)).apply()
                                val result =
                                    CalendarImport.merge(
                                        store,
                                        visits,
                                        selected,
                                        day,
                                        day.plusDays(days),
                                        alarms = cfg.getBoolean("calendarAlarms", false),
                                    )
                                val known =
                                    visits
                                        .map {
                                            stamp(
                                                it.key,
                                                if (it.allDay) 0 else it.begin,
                                                it.day.toString(),
                                            )
                                        }
                                        .toSet()
                                report(
                                    if (result.conflicts > 0) "review" else "ready",
                                    visits.size,
                                    known,
                                )
                            }
                        } else {
                            if (
                                HealthConnectClient.getSdkStatus(app) !=
                                    HealthConnectClient.SDK_AVAILABLE
                            ) {
                                report("unavailable")
                                continue
                            }
                            val client = HealthConnectClient.getOrCreate(app)
                            val scope = scope(app)
                            suspend fun granted() =
                                client.permissionController.getGrantedPermissions().intersect(scope)
                            val safe = granted()
                            if (safe.isEmpty()) {
                                report("denied")
                                continue
                            }
                            val rows =
                                withContext(Dispatchers.IO) { HealthImport.read(client, safe) }
                            val again = granted()
                            ensureActive()
                            if (!valid()) continue
                            if (!again.containsAll(safe)) report("denied")
                            else {
                                store.applyHealth(rows)
                                report(
                                    if (safe == scope) "ready" else "partial",
                                    rows.size,
                                    rows.map { it.getString("kind") }.toSet(),
                                )
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: SecurityException) {
                        report("denied")
                    } catch (_: Exception) {
                        report("later")
                    }
                }
                if (!background) schedule(app)
                ran
            }
        }
}

class SourceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        SourceSync.refresh(applicationContext, background = true)
        return Result.success()
    }
}
