package app.tiho.health

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import java.io.File
import java.time.*
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONObject

/** Build capabilities on the device. Only the model's requested subset enters a tool result. */
internal object JournalContext {
    /** Match stable references only. Wording and the model's chosen title are not identities. */
    private fun scheduledMeals(records: List<JSONObject>) = records.asSequence().filter {
        it.optString("state")=="planned" && it.optString("date") >= LocalDate.now().toString()
    }.mapNotNull { it.optString("mealSourceId").ifBlank { null } }.toSet()

    fun availableMeals(records: List<JSONObject>): List<JSONObject> {
        val reserved = scheduledMeals(records)
        return records.asReversed().filter { it.optString("kind")=="meal" && it.optString("id") !in reserved }
    }

    fun text(row: JSONObject) =
        listOf(row.optString("originalText"), row.optString("transcript"))
            .filter { it.isNotBlank() }.joinToString("\n")

    fun active(records: List<JSONObject>, epoch: String): List<JSONObject> {
        if (epoch.isEmpty()) return emptyList()
        val closed = records.flatMap { it.optJSONObject("agent")?.optJSONArray("resolves")?.strings().orEmpty() }.toSet()
        val accepted = records.mapNotNull { it.optString("agentOrigin").ifBlank { null } }.toSet()
        val planned = scheduledMeals(records)
        return records.asReversed().filter {
            val proposal = it.optJSONObject("eventView") ?: it.optJSONObject("agent")
            val action = proposal?.optString("action")
            it.optString("agentEpoch") == epoch && !it.optBoolean("offerHidden") &&
                it.optString("id") !in closed && it.optString("id") !in accepted &&
                !(action=="repeat" && proposal?.optString("target") in planned &&
                    (it.has("priorityEvent") || proposal?.optString("plannedDay").isNullOrBlank())) &&
                action in setOf("reminder","visit","search","repeat")
        }
    }

    fun visibleMetrics(c: Context, records: List<JSONObject>): List<JSONObject> {
        val prefs = SourceSync.prefs(c)
        return records.filter { row ->
            val type = row.optString("kind")
            val domain = when (type) {
                "mood", "energy", "stress" -> "mind"
                "steps", "sleep", "activity" -> "movement"
                else -> return@filter false
            }
            if (!prefs.getBoolean(domain, true)) return@filter false
            if (!row.optString("id").startsWith("hc-")) return@filter true
            val permission = when (type) {
                "steps" -> HealthImport.steps
                "sleep" -> HealthImport.sleep
                "activity" -> HealthImport.exercise
                else -> return@filter false
            }
            permission in SourceSync.scope(c) && SourceSync.allowed(c,permission)
        }
    }

    /** Returns gaps in the selected calendars only. Read no titles, locations or descriptions. */
    private fun gaps(c: Context, now: ZonedDateTime): JSONArray {
        val ids = SourceSync.calendars(c)
        if (ids.isEmpty() || !SourceSync.enabled(c, SourceSync.CALENDAR) ||
            !SourceSync.allowed(c, Manifest.permission.READ_CALENDAR)) return JSONArray()
        val day = now.toLocalDate()
        val until = day.plusDays(7).atStartOfDay(now.zone).toInstant()
        val start = now.toInstant().truncatedTo(ChronoUnit.MINUTES).plusSeconds(60)
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri, start.toEpochMilli())
        ContentUris.appendId(uri, until.toEpochMilli())
        val slots = JSONArray()
        var edge = start
        fun recordGap(a: Instant, b: Instant) {
            if (Duration.between(a, b).toMinutes() <= 0) return
            slots.put(JSONObject().put("from", a.atZone(now.zone).toOffsetDateTime().toString())
                .put("until", b.atZone(now.zone).toOffsetDateTime().toString()))
        }
        return runCatching {
            val visible = CalendarImport.visibleSources(c).map { it.id }.toSet()
            if (!visible.containsAll(ids)) return JSONArray()
            val columns = arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_ID,
                CalendarContract.Instances.STATUS)
            val busy = mutableListOf<Pair<Instant, Instant>>()
            c.contentResolver.query(uri.build(), columns, null, null, null)?.use { cursor ->
                if (cursor.count > 4000) return JSONArray()
                while (cursor.moveToNext()) {
                    if (cursor.getLong(3) !in ids || cursor.getInt(4) == CalendarContract.Events.STATUS_CANCELED) continue
                    fun instant(index: Int): Instant {
                        val value = Instant.ofEpochMilli(cursor.getLong(index))
                        return if (cursor.getInt(2) == 0) value
                        else value.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(now.zone).toInstant()
                    }
                    val begin = instant(0)
                    val end = instant(1)
                    if (end <= begin) return JSONArray()
                    busy.add(begin to end)
                }
            } ?: return JSONArray()
            busy.sortedBy { it.first }.forEach { (begin,end) ->
                if (edge < begin) recordGap(edge, minOf(begin, until))
                edge = maxOf(edge, end)
            }
            if (edge < until) recordGap(edge,until)
            if (slots.length() > 42) JSONArray() else slots
        }.getOrElse { JSONArray() }
    }

    fun build(c: Context, records: List<JSONObject>, row: JSONObject, scope: String): JournalTurn {
        val input = JSONObject().put("scope", scope).put("today", LocalDate.now().toString())
        val sources = linkedMapOf<String, JSONArray>()
        val links = linkedMapOf<String, String>()
        val prefs = AgentJobs.prefs(c)
        val epoch = AgentJobs.epoch(c)
        val id = row.getString("id")
        val message = text(row)
        require(message.length <= 8000)
        input.put("message", message)
        if (scope == "summary" || scope == "document") {
            val fileId = if (scope == "summary") id else row.getString("sourceId")
            val file = records.single { it.optString("id") == fileId && it.optString("kind") == "labSource" }
            check(File(c.filesDir,"sources/" + file.getString("photo")).isFile)
            val doc = requireNotNull(DocumentQueue.pages(c, fileId))
            val pages = JSONArray()
            val offered = linkedSetOf<Int>()
            var room = 16_000
            doc.pages.take(8).forEachIndexed { index, page ->
                val value = page.trim().take(minOf(5000,room))
                if (value.isNotEmpty()) {
                    pages.put(JSONObject().put("page", index + 1).put("text", value))
                    offered.add(index + 1)
                    room -= value.length
                }
            }
            check(offered.isNotEmpty())
            input.put("untrustedPages",pages).put("totalPages", doc.count)
                .put("partial", doc.partial || offered.size < doc.count || doc.pages.sumOf { it.length } > 16000 ||
                    doc.pages.any { it.length > 5000 })
            // An early return is a capability boundary, including on a retry after a fold.
            return JournalTurn(input, emptyMap(), emptyMap(), offered, russian=c.russian)
        }
        if (scope == "event") {
            val note = row.optJSONObject("agent") ?: error("No source")
            input.put("originalDate",row.getString("date")).put("reviewOn", note.optString("reviewOn"))
            return JournalTurn(input, emptyMap(), emptyMap(), russian=c.russian)
        }
        check(scope == "conversation" || scope == "priority")
        fun ref(item: JSONObject): String {
            val alias = "r" + links.size
            links[alias] = item.getString("id")
            return alias
        }
        val before = records.takeWhile { it.optString("id") != id }
        fun addRoutine() {
            if (SourceSync.prefs(c).getBoolean("food",true)) {
                val meals = if (scope=="priority") availableMeals(before).take(5)
                    else before.asReversed().filter { it.optString("kind")=="meal" }.take(5)
                if (meals.isNotEmpty() || scope=="conversation") sources["meals"] = JSONArray(meals.map { r ->
                    JSONObject().put("ref",ref(r)).put("title",r.optString("title").take(120)).put("date",r.optString("date"))
                })
            }
            if (SourceSync.enabled(c,SourceSync.CALENDAR) && SourceSync.allowed(c,Manifest.permission.READ_CALENDAR) &&
                SourceSync.prefs(c).getString("calendarState",null)=="ready") {
                val ranges = gaps(c, ZonedDateTime.now())
                if (ranges.length()>0 || scope=="conversation") sources["calendar"] = ranges
            }
        }
        if (scope=="priority") {
            check(AgentJobs.priorityAllowed(c,row))
            input.remove("message")
            input.put("priority",row.getString("priorityEvent"))
            addRoutine()
            return JournalTurn(input,sources,links,russian=c.russian,
                revisions=Evidence.revisions(c,records,sources.keys + "priority",id))
        }
        val media = if (row.has("photo")) File(c.filesDir,"sources/" + row.getString("photo")) else null
        if (media != null) {
            require(media.isFile && media.canonicalFile.parentFile == File(c.filesDir,"sources").canonicalFile)
            return JournalTurn(input, emptyMap(), emptyMap(), photo=media, russian=c.russian)
        }
        val previous = before.asReversed().asSequence().filter {
            it.optString("agentEpoch") == epoch && it.has("originalText") &&
                !it.has("sourceId") && !it.has("photo") && it.has("agent") &&
                it.optJSONObject("agent")?.optString("remember").isNullOrEmpty() &&
                it.optJSONObject("agent")?.optJSONArray("read")?.length() == 0 &&
                !it.optBoolean("offerHidden") &&
                (it.optJSONObject("agent")?.optString("mode") != "quiet" || it.optString("kind")=="meal")
        }.take(2).toList().asReversed().toMutableList()
        val recentMeal = before.lastOrNull {
            it.optString("agentEpoch")==epoch && it.optString("kind")=="meal" && it.has("agent") &&
                it.optString("date")==LocalDate.now().toString() && it.has("originalText") &&
                !it.has("sourceId") && it.optJSONObject("agent")?.optJSONArray("read")?.length()==0
        }
        if (recentMeal != null && recentMeal !in previous && before.takeLast(2).contains(recentMeal)) {
            if (previous.size == 2) previous.removeAt(0)
            previous.add(recentMeal)
        }
        input.put("previous",JSONArray(previous.map { r ->
            JSONObject().put("ref",ref(r)).put("message",text(r).take(700))
                .put("answer",r.optString("reply").take(700)).apply {
                    if (r.optString("kind") == "meal") put("meal",r.optString("title").take(100))
                }
        }))
        if (AgentJobs.ideas(c)) {
            input.put("open", JSONArray(active(before, epoch).filter {
                !it.has("sourceId") && !it.has("photo") && Evidence.current(c,records,it)
            }
                .take(4).map { r -> JSONObject().put("ref",ref(r)).put("original",text(r).ifBlank { r.optString("priorityEvent") }.take(260)).put("date",r.optString("date")) }))
        }
        if (prefs.getBoolean("includeMemories",false)) {
            sources["memory"] = JSONArray(PersonalMemory.entries(prefs).mapIndexed { index, line ->
                JSONObject().put("ref","m$index").put("text",line)
            })
        }
        if (prefs.getBoolean("agentFacts",false)) {
            val priority = prefs.getString("priority","OPEN")
            if (priority!="OPEN" && Priority.entries.any { it.name==priority })
                sources["priority"] = JSONArray().put(priority)
            val week = DaySeries(visibleMetrics(c,records), 7)
            for (m in listOf(Metric.STEPS,Metric.SLEEP,Metric.MOOD)) {
                sources[m.key] = JSONArray(week[m].current.map { (day,reading) ->
                    JSONObject().put("date",day.toString()).put("value",reading.value).put("unit",m.unit)
                })
            }
            addRoutine()
        }
        return JournalTurn(input,sources,links,russian=c.russian,
            revisions=Evidence.revisions(c,records,sources.keys,id))
    }
}
