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
    val steps = HealthPermission.getReadPermission(StepsRecord::class)
    val sleep = HealthPermission.getReadPermission(SleepSessionRecord::class)
    val exercise = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
    val permissions = setOf(sleep,steps,exercise)
    const val background = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    fun supportsBackground(c: Context) = runCatching {
        val features = HealthConnectClient.getOrCreate(c).features
        features.getFeatureStatus(androidx.health.connect.client.HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            androidx.health.connect.client.HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }.getOrDefault(false)

    /** Collect outside Store. A failed page or revoked permission cannot commit half a refresh. */
    suspend fun read(client: HealthConnectClient, scope: Set<String>): List<JSONObject> {
        require(scope.isNotEmpty() && permissions.containsAll(scope))
        val zone = ZoneId.systemDefault()
        val rows = mutableListOf<JSONObject>()
        if (steps in scope) for (i in 6 downTo 0) {
            val date = LocalDate.now().minusDays(i.toLong())
            val start = date.atStartOfDay(zone).toInstant()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant()
            val range = TimeRangeFilter.between(start, end)
            val aggregate =
                client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range))
            aggregate[StepsRecord.COUNT_TOTAL]?.let { value ->
                rows.add(
                    JSONObject()
                        .put("id", "hc-steps-$date")
                        .put("kind", "steps")
                        .put("title", localText("Шаги","Steps"))
                        .put("date", date.toString())
                        .put("value", value)
                        .put("unit", localText("шагов","steps"))
                        .put(
                            "source",
                            "Health Connect · " +
                                aggregate.dataOrigins.map { it.packageName }.sorted().joinToString(),
                        )
                        .put(
                            "note",
                            localText("Итог Health Connect с учётом приоритета источников.","Health Connect total using your source priorities."),
                        )
                )
            }
        }
        val range =
            TimeRangeFilter.between(
                LocalDate.now().minusDays(6).atStartOfDay(zone).toInstant(),
                Instant.now(),
            )
        var token: String? = null
        if (sleep in scope) do {
            val result =
                client.readRecords(
                    ReadRecordsRequest(SleepSessionRecord::class, range, pageToken = token)
                )
            result.records.forEach { r ->
                rows.add(
                    JSONObject()
                        .put("id", "hc-sleep-${r.metadata.id}")
                        .put("kind", "sleep")
                        .put("title", r.title ?: localText("Сон","Sleep"))
                        .put("date", r.endTime.atZone(zone).toLocalDate().toString())
                        .put(
                            "value",
                            Math.round(Duration.between(r.startTime, r.endTime).toMinutes() / 6.0) /
                                10.0,
                        )
                        .put("unit",localText("ч","h"))
                        .put("source", "Health Connect · ${r.metadata.dataOrigin.packageName}")
                        .put("note", localText("Длительность сессии сна, включая пробуждения.","Session duration includes time awake."))
                )
            }
            token = result.pageToken
        } while (token != null)
        token = null
        if (exercise in scope) do {
            val result =
                client.readRecords(
                    ReadRecordsRequest(ExerciseSessionRecord::class, range, pageToken = token)
                )
            result.records.forEach { r ->
                rows.add(
                    JSONObject()
                        .put("id", "hc-exercise-${r.metadata.id}")
                        .put("kind", "activity")
                        .put("title", r.title ?: localText("Тренировка","Exercise"))
                        .put("date", r.startTime.atZone(zone).toLocalDate().toString())
                        .put("value", Duration.between(r.startTime, r.endTime).toMinutes())
                        .put("unit", localText("мин","min"))
                        .put("source", "Health Connect · ${r.metadata.dataOrigin.packageName}")
                )
            }
            token = result.pageToken
        } while (token != null)
        return rows
    }
}
