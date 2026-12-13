package app.tiho.health

import android.Manifest
import android.content.Context
import java.security.MessageDigest
import java.time.LocalDate
import org.json.JSONObject

/** Local change detection only. No hashes, record ids or credentials are sent to a model. */
internal object Evidence {
    private fun stamp(values: List<Any?>): String {
        val bytes = org.json.JSONArray(values).toString().toByteArray()
        return android.util.Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(bytes),android.util.Base64.NO_WRAP)
    }

    fun revisions(c: Context, records: List<JSONObject>, names: Set<String>, except: String): Map<String,String> {
        if (names.isEmpty()) return emptyMap()
        val data = SourceSync.prefs(c)
        val prefs = AgentJobs.prefs(c)
        val day = LocalDate.now()
        val readings by lazy { DaySeries(JournalContext.visibleMetrics(c,records),7,day) }
        return names.associateWith { name ->
            when (name) {
                "memory" -> stamp(PersonalMemory.entries(prefs))
                "priority" -> stamp(listOf(prefs.getString("priority","OPEN"),prefs.getString("priorityRevision",null)))
                "meals" -> stamp(listOf(data.getBoolean("food",true)) + records.asReversed()
                    .filter { it.optString("kind")=="meal" && it.optString("id")!=except }
                    .take(5).flatMap { listOf(it.getString("id"),it.optString("modifiedAt")) })
                "calendar" -> stamp(listOf(day.toString(),java.time.ZoneId.systemDefault().id,
                    data.getLong("calendarRevision",0),data.getString("busyRevision",null),
                    data.getString("calendarState",null),SourceSync.calendars(c).sorted()))
                else -> {
                    val metric = Metric.entries.single { it.key==name }
                    stamp(listOf(day.toString()) + readings[metric].current.toSortedMap().flatMap { (date,value) ->
                        listOf(date.toString(),value.value,value.ids.sorted())
                    })
                }
            }
        }
    }

    fun current(c: Context, records: List<JSONObject>, item: JSONObject): Boolean {
        val view = item.optJSONObject("eventView") ?: item.optJSONObject("agent") ?: return false
        val day = view.optString("plannedDay")
        if (day.isNotBlank() && day < LocalDate.now().toString()) return false
        if (view.has("slotAt") && view.optLong("slotAt") <= System.currentTimeMillis()) return false
        if (view.optString("action")=="repeat" && records.none {
                it.optString("id")==view.optString("target") && it.optString("kind")=="meal"
            }) return false
        val names = view.optJSONArray("read")?.strings()?.toSet().orEmpty()
        if (names.isEmpty()) return true
        val prefs = AgentJobs.prefs(c)
        if ("memory" in names && !prefs.getBoolean("includeMemories",false)) return false
        if (names.any { it!="memory" } && !prefs.getBoolean("agentFacts",false)) return false
        if ("calendar" in names && (!SourceSync.enabled(c,SourceSync.CALENDAR) ||
                !SourceSync.allowed(c,Manifest.permission.READ_CALENDAR) ||
                SourceSync.prefs(c).getString("calendarState",null)!="ready")) return false
        val previous = view.optJSONObject("revisions") ?: return false
        if (!names.all { previous.has(it) }) return false
        return revisions(c,records,names,item.getString("id")).all { (key,now) ->
            now == previous.optString(key)
        }
    }
}
