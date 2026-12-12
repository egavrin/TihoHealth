package app.tiho.health

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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
                    sources.add(Source(cursor.getLong(0), cursor.getString(1) ?: "Календарь"))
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

    fun read(
        context: Context,
        ids: List<Long>,
        days: Long,
        today: LocalDate = LocalDate.now(),
    ): List<JSONObject> {
        if (ids.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(days + 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri =
            CalendarContract.Instances.CONTENT_URI.buildUpon()
                .also {
                    ContentUris.appendId(it, start)
                    ContentUris.appendId(it, end)
                }
                .build()
        val records = linkedMapOf<String, JSONObject>()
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
                ),
                "${CalendarContract.Instances.CALENDAR_ID} IN (${ids.joinToString(",") { "?" }})",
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
                    val date = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
                    if (date.isBefore(today) || date.isAfter(today.plusDays(days))) continue
                    val id = "calendar-${cursor.getLong(0)}-$begin"
                    records[id] =
                        JSONObject()
                            .put("id", id)
                            .put("kind", "visit")
                            .put("title", title)
                            .put("date", date.toString())
                            .put("state", "planned")
                            .put("source", "Календарь · ручной импорт")
                }
            }
        return records.values.toList()
    }
}
