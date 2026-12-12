package app.tiho.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.*
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.*
import org.json.JSONObject

object HealthImport {
    val permissions =
        setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        )

    suspend fun read(c: Context, store: Store): Int {
        val client = HealthConnectClient.getOrCreate(c)
        check(client.permissionController.getGrantedPermissions().containsAll(permissions)) {
            "Доступ отозван. Разрешите чтение снова или используйте ручной ввод."
        }
        val zone = ZoneId.systemDefault()
        var count = 0
        for (i in 6 downTo 0) {
            val date = LocalDate.now().minusDays(i.toLong())
            val start = date.atStartOfDay(zone).toInstant()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant()
            val range = TimeRangeFilter.between(start, end)
            val aggregate =
                client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range))
            aggregate[StepsRecord.COUNT_TOTAL]?.let { value ->
                store.put(
                    JSONObject()
                        .put("id", "hc-steps-$date")
                        .put("kind", "steps")
                        .put("title", "Шаги")
                        .put("date", date.toString())
                        .put("value", value)
                        .put("unit", "шагов")
                        .put(
                            "source",
                            "Health Connect · " +
                                aggregate.dataOrigins.joinToString { it.packageName },
                        )
                        .put(
                            "note",
                            "Агрегат Health Connect: приоритет источников предотвращает двойной подсчёт.",
                        )
                )
                count++
            }
        }
        val range =
            TimeRangeFilter.between(
                LocalDate.now().minusDays(6).atStartOfDay(zone).toInstant(),
                Instant.now(),
            )
        var token: String? = null
        do {
            val result =
                client.readRecords(
                    ReadRecordsRequest(SleepSessionRecord::class, range, pageToken = token)
                )
            result.records.forEach { r ->
                store.put(
                    JSONObject()
                        .put("id", "hc-sleep-${r.metadata.id}")
                        .put("kind", "sleep")
                        .put("title", r.title ?: "Сон")
                        .put("date", r.endTime.atZone(zone).toLocalDate().toString())
                        .put(
                            "value",
                            Math.round(Duration.between(r.startTime, r.endTime).toMinutes() / 6.0) /
                                10.0,
                        )
                        .put("unit", "ч")
                        .put("source", "Health Connect · ${r.metadata.dataOrigin.packageName}")
                        .put("note", "Длительность сессии сна, включая пробуждения.")
                )
                count++
            }
            token = result.pageToken
        } while (token != null)
        token = null
        do {
            val result =
                client.readRecords(
                    ReadRecordsRequest(ExerciseSessionRecord::class, range, pageToken = token)
                )
            result.records.forEach { r ->
                store.put(
                    JSONObject()
                        .put("id", "hc-exercise-${r.metadata.id}")
                        .put("kind", "activity")
                        .put("title", r.title ?: "Тренировка")
                        .put("date", r.startTime.atZone(zone).toLocalDate().toString())
                        .put("value", Duration.between(r.startTime, r.endTime).toMinutes())
                        .put("unit", "мин")
                        .put("source", "Health Connect · ${r.metadata.dataOrigin.packageName}")
                )
                count++
            }
            token = result.pageToken
        } while (token != null)
        return count
    }
}
