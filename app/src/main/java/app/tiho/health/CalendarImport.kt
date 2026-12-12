package app.tiho.health

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.json.JSONObject

internal object CalendarImport {
    data class Source(val id: Long, val name: String)

    fun visibleSources(context: Context): List<Source> {
        val sources = mutableListOf<Source>()
        context.contentResolver
            .query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                ),
                "${CalendarContract.Calendars.VISIBLE}=1",
                null,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            )
            ?.use { cursor ->
                while (cursor.moveToNext()) {
                    sources.add(Source(cursor.getLong(0), cursor.getString(1) ?: context.words("Календарь","Calendar")))
                }
            }
        return sources
    }

    // Deliberately narrow: the app cannot determine a medical visit from an arbitrary event.
    private val visitWords =
        Regex(
            "(?iu)(?<![\\p{L}])(?:врач\\p{L}*|доктор\\p{L}*|стоматолог\\p{L}*|дантист\\p{L}*|клиник\\p{L}*|поликлиник\\p{L}*|" +
                "медцентр|медицинский осмотр|при[её]м\\s+у\\s+врача|" +
                "терапевт\\p{L}*|педиатр\\p{L}*|гинеколог\\p{L}*|кардиолог\\p{L}*|невролог\\p{L}*|эндокринолог\\p{L}*|" +
                "дерматолог\\p{L}*|офтальмолог\\p{L}*|лор[ау]?|узи|мрт|кт|анализы|" +
                "doctor|dentist|clinic|hospital|physician|therapist|pediatrician|" +
                "cardiologist|dermatologist|radiology|ultrasound|mri)(?![\\p{L}])"
        )

    data class Visit(
        val key: String,
        val sourceId: Long,
        val eventId: Long,
        val begin: Long,
        val day: LocalDate,
        val title: String,
        val allDay: Boolean,
        val occurrence: Long?,
        val series: Long,
    ) {
        fun record(id: String): JSONObject {
            val r =
                JSONObject()
                    .put("id", id)
                    .put("kind", "visit")
                    .put("title", title)
                    .put("state", "planned")
                    .put("calendarKey", key)
                    .put("calendarSourceId", sourceId)
                    .put("source", localText("Календарь","Calendar"))
            VisitTime.write(r, if (allDay) null else Instant.ofEpochMilli(begin), day)
            return r
        }
    }

    data class Changes(
        val added: Int,
        val updated: Int,
        val missing: List<JSONObject>,
        val conflicts: Int,
    )

    fun read(
        context: Context,
        ids: List<Long>,
        days: Long,
        today: LocalDate = LocalDate.now(),
    ): List<Visit> {
        if (ids.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()
        val last = today.plusDays(days)
        // Instances uses UTC midnight for all-day entries, even if it is the previous local day.
        val start =
            minOf(
                today.atStartOfDay(zone).toInstant(),
                today.atStartOfDay(ZoneOffset.UTC).toInstant(),
            )
        val tomorrow = last.plusDays(1)
        val end =
            maxOf(
                tomorrow.atStartOfDay(zone).toInstant(),
                tomorrow.atStartOfDay(ZoneOffset.UTC).toInstant(),
            )
        val uri =
            CalendarContract.Instances.CONTENT_URI.buildUpon()
                .also {
                    ContentUris.appendId(it, start.toEpochMilli())
                    ContentUris.appendId(it, end.toEpochMilli())
                }
                .build()
        val records = linkedMapOf<String, Visit>()
        context.contentResolver
            .query(
                uri,
                arrayOf(
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.CALENDAR_ID,
                    CalendarContract.Events.STATUS,
                    CalendarContract.Events.SELF_ATTENDEE_STATUS,
                    CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Events.RRULE,
                    CalendarContract.Events.RDATE,
                    CalendarContract.Events.ORIGINAL_ID,
                    CalendarContract.Events.ORIGINAL_INSTANCE_TIME,
                ),
                "${CalendarContract.Instances.CALENDAR_ID} IN (${ids.joinToString(",") { "?" }}) AND ${CalendarContract.Instances.VISIBLE}=1",
                ids.map(Long::toString).toTypedArray(),
                null,
            )
            ?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (
                        cursor.getInt(4) == CalendarContract.Events.STATUS_CANCELED ||
                            cursor.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED
                    )
                        continue
                    val title = cursor.getString(1)?.trim().orEmpty()
                    if (!visitWords.containsMatchIn(title)) continue
                    val begin = cursor.getLong(2)
                    val allDay = cursor.getInt(6) != 0
                    val date =
                        Instant.ofEpochMilli(begin)
                            .atZone(if (allDay) ZoneOffset.UTC else zone)
                            .toLocalDate()
                    if (date.isBefore(today) || date.isAfter(last)) continue
                    val sourceId = cursor.getLong(3)
                    val eventId = cursor.getLong(0)
                    val exception = !cursor.isNull(9) && !cursor.isNull(10)
                    val series = if (exception) cursor.getLong(9) else eventId
                    val occurrence =
                        when {
                            exception -> cursor.getLong(10)
                            !cursor.getString(7).isNullOrBlank() ||
                                !cursor.getString(8).isNullOrBlank() -> begin
                            else -> null
                        }
                    // The start of an ordinary visit can move. A series needs a separate identity
                    // per instance.
                    val key = "calendar-v2-$sourceId-$series" + (occurrence?.let { "-$it" } ?: "")
                    if (exception || key !in records)
                        records[key] =
                            Visit(
                                key,
                                sourceId,
                                eventId,
                                begin,
                                date,
                                title,
                                allDay,
                                occurrence,
                                series,
                            )
                }
            } ?: error("Календарь недоступен")
        return records.values.toList()
    }

    private val oldId = Regex("""calendar-(\d+)-(-?\d+)""")

    /** Reconcile the requested slice only, keeping local ids used by notes and alarms. */
    fun merge(
        store: Store,
        visits: List<Visit>,
        sources: Set<Long>,
        first: LocalDate,
        last: LocalDate,
        alarms: Boolean = false,
    ): Changes {
        val stored =
            store.records().filter {
                it.optString("kind") == "visit" && it.optString("id").startsWith("calendar-")
            }
        val byKey = stored.associateBy { it.optString("calendarKey", it.optString("id")) }
        val legacy = stored.filterNot { it.has("calendarKey") }.associateBy { it.getString("id") }
        val oldByEvent = legacy.keys.groupBy { oldId.matchEntire(it)?.groupValues?.get(1) }
        val removed = store.data.optJSONArray("deletedIds")
        val blocked = (0 until (removed?.length() ?: 0)).map { removed!!.getString(it) }.toSet()
        val removedLegacy =
            blocked.mapNotNull { oldId.matchEntire(it)?.groupValues?.get(1) }.toSet()
        val updates = mutableListOf<JSONObject>()
        var added = 0
        var conflicts = 0
        for (v in visits) {
            val old = "calendar-${v.eventId}-${v.begin}"
            val occurrence = v.occurrence?.let { "calendar-${v.series}-$it" }
            val singles =
                if (v.occurrence == null) oldByEvent[v.eventId.toString()].orEmpty()
                else emptyList()
            val original =
                byKey[v.key]
                    ?: legacy[old]
                    ?: occurrence?.let { legacy[it] }
                    ?: singles.singleOrNull()?.let { legacy[it] }
            if (original == null && singles.size > 1) {
                conflicts++
                continue
            }
            if (
                original == null &&
                    (v.key in blocked ||
                        old in blocked ||
                        occurrence in blocked ||
                        (v.occurrence == null && v.eventId.toString() in removedLegacy))
            )
                continue
            if (
                original?.optBoolean("userEdited") == true || original?.optString("state") == "done"
            )
                continue
            if (
                original != null && !original.optBoolean("calendarMissing") &&
                    original.optString("calendarKey") == v.key &&
                    original.optString("title") == v.title &&
                    (if (v.allDay)
                        !original.has("visitAt") && original.optString("date") == v.day.toString()
                    else original.optLong("visitAt") == v.begin)
            )
                continue
            if (original == null) added++
            val changed = original ?: v.record(v.key)
            if (original != null) {
                changed.remove("calendarMissing")
                changed.put("calendarKey",v.key).put("calendarSourceId",v.sourceId).put("title",v.title)
                VisitTime.write(changed, if(v.allDay) null else Instant.ofEpochMilli(v.begin), v.day)
            } else if (!alarms) changed.put("reminderOff",true)
            updates.add(changed)
        }
        val seen = visits.map { it.key }.toSet()
        val missing =
            stored.filter {
                it.has("calendarKey") &&
                    it.optString("calendarKey") !in seen &&
                    it.optLong("calendarSourceId") in sources &&
                    !it.optBoolean("userEdited") &&
                    it.optString("state") != "done" &&
                    VisitTime.day(it) in first.toString()..last.toString()
            }
        val updated = updates.size - added
        missing.filterNot { it.optBoolean("calendarMissing") }.forEach {
            updates.add(it.put("calendarMissing",true))
        }
        store.applyCalendarChanges(updates)
        return Changes(added, updated, missing, conflicts)
    }
}
