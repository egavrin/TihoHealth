package app.tiho.health

import android.app.*
import android.content.*
import androidx.core.app.NotificationCompat
import java.io.File
import java.time.*
import java.util.UUID
import org.json.*

/** UI and scheduled work share one in-process file owner. Mutations run on Main. */
class Store private constructor(val context: Application) {
    companion object {
        private var instance: Store? = null
        @Synchronized fun shared(context: Context): Store =
            instance ?: Store(context.applicationContext as Application).also { instance = it }
    }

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

    internal fun applyHealth(rows: List<JSONObject>): Int {
        val previous = data
        val current = records().associateByTo(linkedMapOf()) { it.getString("id") }
        val deleted = data.optJSONArray("deletedIds")
        val blocked = (0 until (deleted?.length() ?: 0)).map { deleted!!.getString(it) }.toSet()
        val time = Instant.now().toString()
        var changed = 0
        for (row in rows) {
            val id = row.getString("id")
            require(id.startsWith("hc-") && row.optString("kind") in setOf("sleep","activity","steps"))
            val existing = current[id]
            if (id in blocked || existing?.optBoolean("userEdited")==true) continue
            if (existing!=null && existing.optDouble("value")==row.optDouble("value") &&
                existing.optString("source")==row.optString("source") &&
                existing.optString("date")==row.optString("date") &&
                existing.optString("title")==row.optString("title")) continue
            current[id] = row.put("modifiedAt",time)
            changed++
        }
        if (changed>0) {
            data = JSONObject(previous.toString()).put("records", JSONArray(current.values.toList()))
            try {
                save()
            } catch (failure: Exception) {
                data=previous
                throw failure
            }
        }
        return changed
    }

    internal fun applyCalendarChanges(changes: List<JSONObject>) {
        if (changes.isEmpty()) return
        val previous = data
        val items = records().associateByTo(linkedMapOf()) { it.getString("id") }
        val modified = Instant.now().toString()
        for (r in changes) {
            val id = r.getString("id")
            val existing = items[id]
            require(
                r.optString("kind") == "visit" &&
                    id.startsWith("calendar-") &&
                    existing?.optBoolean("userEdited") != true &&
                    existing?.optString("state") != "done"
            )
            items[id] = r.put("modifiedAt", modified)
        }
        data = JSONObject(previous.toString()).put("records", JSONArray(items.values.toList()))
        try {
            save()
        } catch (e: Exception) {
            data = previous
            throw e
        }
        changes.forEach { Reminders.schedule(context, it) }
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
                .put("title", context.getString(R.string.ui_message_to_tiho))
                .put("note", message)
                .put("source", context.getString(R.string.ui_message_or_transcript_only_without_other))
        val task =
            JSONObject()
                .put("kind", "task")
                .put("title", approved.getString("title"))
                .put("note", approved.getString("note"))
                .put("state", "waiting")
                .put("source", context.getString(R.string.ui_from_conversation_reviewed))
        appendNew(listOf(source, task)) { fresh ->
            fresh.last().put("sourceId", fresh.first().getString("id"))
        }
    }

    internal fun saveVisitSource(
        token: String,
        source: JSONObject,
        waiting: String,
    ): List<JSONObject> {
        require(source.getString("kind") == "source" && token.isNotBlank())
        val prior = records().filter { it.optString("captureId") == token }
        if (prior.isNotEmpty()) return prior
        val entries = mutableListOf(source)
        if (waiting.isNotBlank())
            entries.add(
                JSONObject()
                    .put("kind", "task")
                    .put("title", waiting)
                    .put("note", "")
                    .put("state", "waiting")
                    .put("source", context.getString(R.string.ui_after_visit_confirmed))
            )
        return appendNew(entries) { fresh ->
            fresh.forEach { it.put("captureId", token) }
            if (fresh.size > 1) fresh.last().put("sourceId", fresh.first().getString("id"))
        }
    }

    /** The user's words are the durable original. Classification and replies never edit them. */
    internal fun sendMessage(
        token: String,
        text: String,
        audio: String?,
        documentId: String?,
        category: String?,
    ): JSONObject {
        require(token.isNotBlank() && (text.isNotBlank() || audio != null))
        val existing = records()
        existing.firstOrNull { it.optString("captureId") == token }?.let { return it }
        require(documentId == null || existing.any { it.optString("kind") == "labSource" && it.optString("id") == documentId })
        val row = JSONObject().put("kind","journal").put("captureId", token)
            .put("originalText", text)
            .put("title", text.lineSequence().first().take(70).ifBlank { context.getString(R.string.saved_audio) })
            .put("note", text).put("source", context.getString(R.string.diary))
            .put("sentAt", Instant.now().toString())
        if (category != null) row.put("category", category)
        if (documentId != null) row.put("sourceId",documentId)
        if (audio != null) row.put("audio",audio)
        return appendNew(listOf(row)).single()
    }

    /**
     * Construct all fields from the selected lines, never from a JSON response or document. A
     * retried review token cannot insert another batch, even across process death.
     */
    internal fun saveCapture(
        token: String,
        notes: List<String>,
        reminder: Pair<String, Instant>?,
        audio: String? = null,
        sourceId: String? = null,
    ): List<JSONObject> {
        require(token.isNotBlank() && notes.size <= 12)
        val prior = records().filter { it.optString("captureId") == token }
        if (prior.isNotEmpty()) return prior
        val entries =
            notes
                .map { line ->
                    JSONObject()
                        .put("kind", "journal")
                        .put("title", line.take(55).ifBlank { context.getString(R.string.ui_voice_note_2) })
                        .put("note", line)
                        .put("source", context.getString(R.string.ui_from_conversation_reviewed_2))
                }
                .toMutableList()
        if (audio != null) entries.single().put("audio", audio)
        if (reminder != null) {
            val (title, at) = reminder
            require(title.isNotBlank() && at.isAfter(Instant.now()))
            entries.add(
                JSONObject()
                    .put("kind", "task")
                    .put("title", title)
                    .put("note", "")
                    .put("state", "planned")
                    .put("remindAt", at.toEpochMilli())
                    .put("source", context.getString(R.string.ui_reminder_from_conversation))
            )
        }
        require(entries.isNotEmpty())
        val fresh =
            appendNew(entries) { created ->
                created.forEach { entry ->
                    entry.put("captureId", token)
                    if (sourceId != null && records().any { it.optString("id") == sourceId })
                        entry.put("sourceId", sourceId)
                }
                if (reminder != null)
                    created
                        .last()
                        .put(
                            "date",
                            reminder.second.atZone(ZoneId.systemDefault()).toLocalDate().toString(),
                        )
            }
        try {
            fresh.filter(Reminders::supported).forEach { Reminders.schedule(context, it) }
        } catch (e: Exception) {
            // An Android refusal must not leave a confirmed-looking reminder behind.
            removeGroup(fresh.map { it.getString("id") }.toSet())
            throw e
        }
        return fresh
    }

    internal fun undoCapture(batch: List<JSONObject>): Boolean {
        val current = records().associateBy { it.getString("id") }
        val ids = batch.map { it.getString("id") }.toSet()
        if (
            batch.isEmpty() ||
                current.any { (id, r) ->
                    id !in ids &&
                        (r.optString("sourceId") in ids || CareLinks.ids(r).any { it in ids })
                } ||
                batch.any { item ->
                    val r = current[item.getString("id")]
                    !item.has("captureId") ||
                        r == null ||
                        r.optString("modifiedAt") != item.optString("modifiedAt")
                }
        )
            return false
        removeGroup(ids)
        return true
    }

    private fun appendNew(
        entries: List<JSONObject>,
        link: (List<JSONObject>) -> Unit = {},
    ): List<JSONObject> {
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
        return fresh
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
        removed.forEach {
            deleted.put(it.getString("id"))
            val key = it.optString("calendarKey")
            if (key.isNotBlank() && key != it.getString("id")) deleted.put(key)
        }
        data.put("deletedIds", deleted)
        try {
            save()
        } catch (e: Exception) {
            data = previous
            throw e
        }
        removed.filter { it.optString("kind") == "labSource" }.forEach {
            DocumentQueue.stop(context, it.getString("id"), delete=true)
        }
        removed.filter(Reminders::supported).forEach { Reminders.cancel(context, it) }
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
        data.put("records", JSONArray(records().filter { it.optString("id") !in ids }.map { CareLinks.without(it,ids) }))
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
        DocumentQueue.clear(context)
        records().forEach { Reminders.cancel(context, it) }
        data = JSONObject().put("records", JSONArray())
        save()
        File(context.filesDir, "sources").deleteRecursively()
        context.cacheDir.deleteRecursively()
    }
}

object Reminders {
    const val OPEN_VISIT = "app.tiho.health.VISIT"

    fun supported(r: JSONObject) =
        r.optString("kind") == "visit" || (r.optString("kind") == "task" && r.has("remindAt"))

    fun time(r: JSONObject): Instant? =
        if (r.optString("kind") == "task" && r.has("remindAt")) {
            if (r.optString("state") == "planned" && !r.optBoolean("reminderOff"))
                Instant.ofEpochMilli(r.getLong("remindAt"))
            else null
        } else VisitTime.reminder(r)

    // Android removes scheduled alarms on force-stop. Re-arm future entries on a fresh launch.
    fun resume(c: Context, store: Store) {
        val now = Instant.now()
        for (r in store.records()) {
            if (supported(r) && runCatching { time(r)?.isAfter(now) == true }.getOrDefault(false))
                schedule(c, r)
        }
        if (c.getSharedPreferences("assistant", 0).getBoolean("daily", false))
            DailyBrief.schedule(c, true)
    }

    private fun pending(c: Context, r: JSONObject, legacy: Boolean = false): PendingIntent {
        val id = r.getString("id")
        val intent = Intent(c, ReminderReceiver::class.java).putExtra("id", id)
        if (!legacy) intent.data = android.net.Uri.fromParts("tiho-visit", id, null)
        return PendingIntent.getBroadcast(
            c,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun cancel(c: Context, r: JSONObject) {
        if (!supported(r)) return
        val alarm = c.getSystemService(AlarmManager::class.java)
        if (r.optString("kind") == "visit") alarm.cancel(pending(c, r, legacy = true))
        alarm.cancel(pending(c, r))
        val notifications = c.getSystemService(NotificationManager::class.java)
        notifications.cancel(r.getString("id").hashCode())
        notifications.cancel(r.getString("id"), 1)
    }

    fun schedule(c: Context, r: JSONObject) {
        if (!supported(r)) return
        cancel(c, r)
        val at = runCatching { time(r)?.toEpochMilli() }.getOrNull() ?: return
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
        if (
            i.action !in
                setOf(
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_TIME_CHANGED,
                )
        )
            return
        if (c.getSharedPreferences("assistant", 0).getBoolean("daily", false))
            DailyBrief.schedule(c, true)
        Store.shared(c).records().forEach { Reminders.schedule(c, it) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val record =
            Store.shared(c).records().find { it.optString("id") == i.getStringExtra("id") } ?: return
        val time = runCatching { Reminders.time(record) }.getOrNull() ?: return
        if (time.isAfter(Instant.now())) return
        val isTask = record.optString("kind") == "task"
        if (
            if (isTask) time.atZone(ZoneId.systemDefault()).toLocalDate() < LocalDate.now()
            else VisitTime.past(record, LocalDate.now())
        )
            return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                "care",
                c.getString(R.string.ui_care_reminders),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        val open =
            PendingIntent.getActivity(
                c,
                0,
                Intent(c, MainActivity::class.java)
                    .setAction(Reminders.OPEN_VISIT)
                    .setIdentifier(record.getString("id"))
                    .putExtra("id", record.getString("id")),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        try {
            nm.notify(
                record.getString("id"),
                1,
                NotificationCompat.Builder(c, "care")
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(c.getString(R.string.ui_tiho_your_plan))
                    .setContentText(
                        if (isTask) c.getString(R.string.ui_you_have_a_reminder_open_tiho)
                        else c.getString(R.string.ui_you_have_an_appointment_open_tiho)
                    )
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        } catch (_: SecurityException) {}
    }
}
