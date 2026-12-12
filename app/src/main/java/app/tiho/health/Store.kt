package app.tiho.health

import android.app.*
import android.content.*
import androidx.core.app.NotificationCompat
import java.io.File
import java.time.*
import java.util.UUID
import org.json.*

class Store(val context: Context) {
    private val file = File(context.filesDir, "records.json")
    var data =
        if (file.exists()) JSONObject(file.readText()) else JSONObject().put("records", JSONArray())

    fun records(): List<JSONObject> =
        data.getJSONArray("records").let { a ->
            (0 until a.length()).map { JSONObject(a.getJSONObject(it).toString()) }
        }

    fun save() {
        val tmp = File(context.filesDir, "records.tmp")
        tmp.writeText(data.toString(2))
        check(tmp.renameTo(file))
    }

    fun put(record: JSONObject) {
        if (!record.has("id")) record.put("id", UUID.randomUUID().toString())
        if (!record.has("date")) record.put("date", LocalDate.now().toString())
        val id = record.getString("id")
        val deleted = data.optJSONArray("deletedIds") ?: JSONArray()
        if ((0 until deleted.length()).any { deleted.getString(it) == id }) return
        val items = records().toMutableList()
        val index = items.indexOfFirst { it.optString("id") == id }
        val previous = items.getOrNull(index)
        // A later provider import must not silently overwrite a user's manual correction.
        if (previous?.optBoolean("userEdited") == true && !record.optBoolean("userEdited")) return
        fun content(r: JSONObject) =
            r.keys()
                .asSequence()
                .filter { it != "modifiedAt" }
                .sorted()
                .map { it to (r.opt(it)?.toString() ?: "null") }
                .toList()
        if (previous != null && content(previous) == content(record)) return
        record.put("modifiedAt", Instant.now().toString())
        if (index >= 0) items[index] = record else items.add(record)
        data.put("records", JSONArray(items))
        save()
        Reminders.schedule(context, record)
    }

    /** One atomic file replacement for an approved set of new lab values or notes. */
    fun appendReviewed(entries: List<JSONObject>) {
        require(entries.all { !it.has("id") && it.optString("kind") in setOf("lab", "journal") })
        appendNew(entries)
    }

    /**
     * Only a user-approved journal draft can become a waiting task. No model-supplied dates, record
     * IDs, attachments or status are accepted.
     */
    internal fun waitForFollowUp(message: String, approved: JSONObject) {
        require(message.isNotBlank() && approved.getString("kind") == "journal")
        val source =
            JSONObject()
                .put("kind", "source")
                .put("title", "Сообщение помощнику")
                .put("note", message)
                .put("source", "Текст сообщения или расшифровка · без других реплик")
        val task =
            JSONObject()
                .put("kind", "task")
                .put("title", approved.getString("title"))
                .put("note", approved.getString("note"))
                .put("state", "waiting")
                .put("source", "Из диалога · проверено пользователем")
        appendNew(listOf(source, task)) { fresh ->
            fresh.last().put("sourceId", fresh.first().getString("id"))
        }
    }

    private fun appendNew(entries: List<JSONObject>, link: (List<JSONObject>) -> Unit = {}) {
        val previous = data
        val now = Instant.now().toString()
        val today = LocalDate.now().toString()
        val fresh =
            entries.map {
                JSONObject(it.toString())
                    .put("id", UUID.randomUUID().toString())
                    .put("date", today)
                    .put("modifiedAt", now)
            }
        link(fresh)
        data = JSONObject(previous.toString()).put("records", JSONArray(records() + fresh))
        try {
            save()
        } catch (e: Exception) {
            data = previous
            throw e
        }
    }

    fun remove(id: String) = removeGroup(setOf(id))

    fun removeGroup(ids: Set<String>) {
        val before = records()
        val removed = before.filter { it.optString("id") in ids }
        if (removed.isEmpty()) return
        val previous = data
        data =
            JSONObject(previous.toString())
                .put(
                    "records",
                    JSONArray(
                        before
                            .filterNot { it.optString("id") in ids }
                            .map { CareLinks.without(it, ids) }
                    ),
                )
        val deleted = data.optJSONArray("deletedIds") ?: JSONArray()
        removed.forEach { deleted.put(it.getString("id")) }
        data.put("deletedIds", deleted)
        try {
            save()
        } catch (e: Exception) {
            data = previous
            throw e
        }
        removed.filter { it.optString("kind") == "visit" }.forEach { Reminders.cancel(context, it) }
        purgeUnusedMedia()
    }

    // Bulk cleanup of imported copies is reversible by a later explicit import.
    // Individual deletion still records a tombstone in remove().
    fun removeUneditedCalendarImports(): Int {
        val imported =
            records().filter {
                it.optString("id").startsWith("calendar-") &&
                    !it.optBoolean("userEdited") &&
                    it.optString("state") != "done"
            }
        if (imported.isEmpty()) return 0
        imported.forEach { Reminders.cancel(context, it) }
        val ids = imported.map { it.optString("id") }.toSet()
        data.put("records", JSONArray(records().filter { it.optString("id") !in ids }))
        save()
        return imported.size
    }

    fun purgeUnusedMedia() {
        val referenced =
            records().flatMap { listOf(it.optString("photo"), it.optString("audio")) }.toSet()
        File(context.filesDir, "sources")
            .listFiles()
            ?.filter { it.name !in referenced }
            ?.forEach { it.delete() }
    }

    fun clear() {
        records().forEach { Reminders.cancel(context, it) }
        data = JSONObject().put("records", JSONArray())
        save()
        File(context.filesDir, "sources").deleteRecursively()
        context.cacheDir.deleteRecursively()
    }
}

object Reminders {
    private fun pending(c: Context, r: JSONObject): PendingIntent =
        PendingIntent.getBroadcast(
            c,
            r.getString("id").hashCode(),
            Intent(c, ReminderReceiver::class.java).putExtra("id", r.getString("id")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun cancel(c: Context, r: JSONObject) {
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, r))
        c.getSystemService(NotificationManager::class.java).cancel(r.getString("id").hashCode())
    }

    fun schedule(c: Context, r: JSONObject) {
        cancel(c, r)
        if (r.optString("kind") != "visit" || r.optString("state") == "done") return
        val at =
            runCatching {
                    LocalDate.parse(r.getString("date"))
                        .atTime(9, 0)
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                }
                .getOrNull() ?: return
        if (at > System.currentTimeMillis())
            (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                at,
                pending(c, r),
            )
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (c.getSharedPreferences("assistant", 0).getBoolean("daily", false))
            DailyBrief.schedule(c, true)
        Store(c).records().forEach { Reminders.schedule(c, it) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val record =
            Store(c).records().find { it.optString("id") == i.getStringExtra("id") } ?: return
        if (record.optString("state") == "done") return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                "care",
                "Напоминания о заботе",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        val open =
            PendingIntent.getActivity(
                c,
                0,
                Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        try {
            nm.notify(
                record.getString("id").hashCode(),
                NotificationCompat.Builder(c, "care")
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle("Тихо · ваш план")
                    .setContentText("Сегодня запланирована встреча. Откройте приложение.")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        } catch (_: SecurityException) {}
    }
}
