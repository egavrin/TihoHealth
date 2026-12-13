package app.tiho.health

import android.content.Context
import androidx.work.*
import java.io.File
import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** One ticket for each delivery. No key, message, path, health value or page in WorkManager. */
internal object AgentJobs {
    val updates = MutableStateFlow(0L)
    private const val TAG = "journal-agent"
    private val busy = setOf("queued","working","transcribing")
    fun prefs(c: Context) = c.getSharedPreferences("assistant", 0)
    private fun jobs(c: Context) = c.getSharedPreferences("journalJobs", 0)
    fun epoch(c: Context) = prefs(c).getString("agentEpoch", "").orEmpty()
    fun enabled(c: Context) = epoch(c).isNotBlank() && Vault(c).configured() &&
        prefs(c).getBoolean("keepChats", true)
    fun ideas(c: Context) = enabled(c) && prefs(c).getBoolean("agentIdeas", false)
    fun priorityAllowed(c: Context, row: JSONObject): Boolean {
        val p = prefs(c)
        return ideas(c) && p.getBoolean("agentFacts",false) &&
            row.optString("priorityRevision") == p.getString("priorityRevision",null) &&
            row.optString("priorityEvent") == p.getString("priority",null) &&
            row.optString("date") == LocalDate.now().toString() &&
            p.getLong("hintsPause",0) <= System.currentTimeMillis() &&
            (!p.getBoolean("quietHints",false) || LocalTime.now().hour in 8..21)
    }
    fun documents(c: Context) = enabled(c) && prefs(c).getBoolean("agentDocuments",false)
    fun fileAllowed(c: Context, id: String?) = !id.isNullOrBlank() && enabled(c) &&
        (documents(c) || jobs(c).getString("$id.file",null)==epoch(c))
    fun allowFile(c: Context, id: String): Boolean =
        enabled(c) && jobs(c).edit().putString("$id.file",epoch(c)).commit()
    fun revokeFile(c: Context, id: String) {
        jobs(c).edit().remove("$id.file").commit()
        val related = Store.shared(c).records().filter {
            it.optString("id")==id || it.optString("sourceId")==id
        }
        for (row in related) {
            val key=row.getString("id")
            if (scope(c,key) in setOf("document","summary")) stop(c,key,remove=true)
        }
    }
    fun stage(c: Context, id: String) = jobs(c).getString("$id.stage","").orEmpty()
    fun running(c: Context, id: String) = stage(c,id) in busy
    fun scope(c: Context, id: String) = jobs(c).getString("$id.scope","conversation").orEmpty()
    private fun work(id: String) = "journal:$id"

    // A later settings change must never expand a turn that is already in the queue.
    private fun grants(c: Context): String {
        val p = prefs(c)
        val s = SourceSync.prefs(c)
        val health = SourceSync.scope(c)
        return listOf(epoch(c),ideas(c),p.getBoolean("agentFacts",false),p.getBoolean("includeMemories",false),
            s.getBoolean("food",true),s.getBoolean("movement",true),s.getBoolean("mind",true),
            s.getLong("calendarRevision",0),s.getLong("healthRevision",0),
            SourceSync.allowed(c,android.Manifest.permission.READ_CALENDAR),
            health.sorted().map { SourceSync.allowed(c,it) }).joinToString("|")
    }

    fun sameAccess(c: Context, id: String) = jobs(c).getString("$id.access",null)==grants(c)

    fun enable(c: Context) {
        if (!prefs(c).getBoolean("keepChats", true)) return
        prefs(c).edit().putString("agentEpoch",UUID.randomUUID().toString())
            .remove("repliesDeclined").putBoolean("agentIdeas",true).commit()
        updates.update { it + 1 }
    }

    /** A previous key's unattended OCR permission does not follow its replacement. */
    fun resetFileAccess(c: Context) {
        DocumentQueue.revoke(c)
        if (DocumentQueue.mode(c) == DocumentQueue.AUTO)
            prefs(c).edit().putString("documentMode",DocumentQueue.LOCAL).commit()
    }

    fun disable(c: Context) {
        CalendarReview.revoke(c)
        if (prefs(c).getBoolean("agentDocuments",false)) {
            DocumentQueue.revoke(c)
            prefs(c).edit().putString("documentMode",DocumentQueue.LOCAL).commit()
        }
        prefs(c).edit().remove("agentEpoch").remove("agentFacts").remove("agentIdeas")
            .remove("agentDocuments").commit()
        jobs(c).edit().clear().commit()
        WorkManager.getInstance(c).cancelAllWorkByTag(TAG)
        updates.update { it + 1 }
    }

    fun stopFiles(c: Context) {
        for ((name,scope) in jobs(c).all) {
            if (name.endsWith(".file")) jobs(c).edit().remove(name).apply()
            if (name.endsWith(".scope") && (scope == "document" || scope == "summary"))
                stop(c,name.removeSuffix(".scope"),remove=true)
        }
    }

    @Synchronized fun stop(c: Context, id: String, remove: Boolean = false) {
        val p = jobs(c)
        if (!p.contains("$id.ticket") && !p.contains("$id.review") && !p.contains("$id.stage") && !p.contains("$id.file")) return
        p.edit().remove("$id.ticket").remove("$id.review").remove("$id.access").apply {
            if (remove) remove("$id.stage").remove("$id.scope")
            else putString("$id.stage","stopped")
        }.commit()
        val wm = WorkManager.getInstance(c)
        wm.cancelUniqueWork(work(id))
        wm.cancelUniqueWork("return:$id")
        updates.update { it + 1 }
    }

    @Synchronized fun start(c: Context, row: JSONObject, scope: String, transcribe: Boolean = false) {
        if (!enabled(c)) return
        val id = row.getString("id")
        if (scope=="priority" && !priorityAllowed(c,row)) return
        if (scope in setOf("document","summary") && !fileAllowed(c,row.optString("sourceId",id))) return
        if (running(c,id)) return
        if (transcribe && !row.optBoolean("pendingSpeech")) {
            row.put("pendingSpeech",true)
            Store.shared(c).put(row)
        }
        val request = OneTimeWorkRequestBuilder<JournalWorker>().addTag(TAG)
            .setInputData(workDataOf("row" to id, "speech" to transcribe)).build()
        val saved = jobs(c).edit().putString("$id.stage","queued").putString("$id.scope",scope)
            .putString("$id.access",if (scope in setOf("conversation","priority")) grants(c) else null)
            .putString("$id.ticket",request.id.toString()).commit()
        if (!saved) return
        WorkManager.getInstance(c).enqueueUniqueWork(work(id), ExistingWorkPolicy.REPLACE, request)
        updates.update { it + 1 }
    }

    fun current(c: Context, id: String, ticket: String) =
        jobs(c).getString("$id.ticket",null)==ticket && enabled(c)

    /** An interrupted enqueue is recoverable. Never guess whether a paid call went through. */
    fun reconcile(c: Context) {
        val wm = WorkManager.getInstance(c)
        for ((name, value) in jobs(c).all) {
            if (!name.endsWith(".ticket") || value !is String) continue
            val id = name.removeSuffix(".ticket")
            if (!running(c,id)) continue
            val uuid = runCatching { UUID.fromString(value) }.getOrNull() ?: continue
            val result = wm.getWorkInfoById(uuid)
            result.addListener({
                val state = runCatching { result.get()?.state }.getOrElse { return@addListener }
                if ((state == null || state.isFinished) && running(c,id))
                    mark(c,id,value,"interrupted")
            },c.mainExecutor)
        }
    }

    @Synchronized fun mark(c: Context,id: String,ticket: String,value: String): Boolean {
        if (!current(c,id,ticket)) return false
        val ok = jobs(c).edit().putString("$id.stage",value).apply {
            if (value=="done") remove("$id.ticket").remove("$id.access")
        }.commit()
        if (ok) updates.update { it + 1 }
        return ok
    }

    fun defer(c: Context, row: JSONObject, day: LocalDate) {
        if (!ideas(c) || !day.isAfter(LocalDate.now())) return
        val delay = Duration.between(Instant.now(),day.atTime(10,0).atZone(ZoneId.systemDefault()).toInstant())
        val id = row.getString("id")
        val request = OneTimeWorkRequestBuilder<ReviewIntention>().addTag(TAG)
            .setInitialDelay(delay.toMillis(),TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("row" to id)).build()
        check(jobs(c).edit().putString("$id.review",request.id.toString()).commit())
        WorkManager.getInstance(c).enqueueUniqueWork("return:$id",ExistingWorkPolicy.REPLACE,request)
        updates.update { it + 1 }
    }

    fun deferred(c: Context, id: String) = jobs(c).contains("$id.review")
    fun takeDue(c: Context,id: String,ticket: String): Boolean {
        val p = jobs(c)
        return p.getString("$id.review",null)==ticket && p.edit().remove("$id.review").commit()
    }
}

/** Only a person-approved return date enqueues this job. Never poll the model. */
class ReviewIntention(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main.immediate) {
        val c = applicationContext
        val key = inputData.getString("row") ?: return@withContext Result.success()
        if (!AgentJobs.takeDue(c,key,id.toString()) || !AgentJobs.ideas(c)) return@withContext Result.success()
        val prefs = AgentJobs.prefs(c)
        if (prefs.getLong("hintsPause",0) > System.currentTimeMillis() ||
            (prefs.getBoolean("quietHints",false) && LocalTime.now().hour !in 8..21)) return@withContext Result.success()
        val records = Store.shared(c).records()
        val row = JournalContext.active(records,AgentJobs.epoch(c))
            .firstOrNull { it.optString("id")==key && Evidence.current(c,records,it) } ?: return@withContext Result.success()
        val due = runCatching { LocalDate.parse(row.getJSONObject("agent").getString("reviewOn")) }.getOrNull()
        if (due == LocalDate.now()) AgentJobs.start(c,row,"event")
        Result.success()
    }
}

class JournalWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    private val c = applicationContext
    private val ticket get() = id.toString()
    private val rowId get() = requireNotNull(inputData.getString("row"))
    private val store get() = Store.shared(c)
    private fun row() = store.records().firstOrNull { it.optString("id") == rowId }
    private fun valid() = AgentJobs.current(c,rowId,ticket) && !isStopped
    private fun mark(stage: String) = AgentJobs.mark(c,rowId,ticket,stage)

    override suspend fun doWork(): Result = serial.withLock {
        if (!valid()) return@withLock Result.success()
        // A process may die after the first byte. Never automatically repeat a paid request.
        if (AgentJobs.stage(c,rowId) != "queued") {
            if (AgentJobs.running(c,rowId)) mark("interrupted")
            return@withLock Result.success()
        }
        try {
            withContext(Dispatchers.IO) { process() }
        } catch (cancel: CancellationException) {
            if (valid()) mark("interrupted")
            throw cancel
        } catch (e: Exception) {
            if (valid()) mark(when(e) {
                is ApiFailure -> if (e.isAccessError) "access:" + e.message else "provider"
                is java.io.IOException -> "network"
                is IllegalArgumentException, is org.json.JSONException, is DateTimeException -> "unverified"
                else -> "failed"
            })
        }
        Result.success()
    }

    private suspend fun process() {
        val scope = AgentJobs.scope(c,rowId)
        val key = Vault(c).read() ?: error("Key no longer available")
        val epoch = AgentJobs.epoch(c)
        val pref = AgentJobs.prefs(c)
        val evidence = pref.getBoolean("agentFacts",false)
        val memory = pref.getBoolean("includeMemories",false)
        val ideas = AgentJobs.ideas(c)
        val sources = SourceSync.scope(c)
        val granted = sources.filter { SourceSync.allowed(c,it) }.toSet()
        val calendars = SourceSync.calendars(c)
        val calendarEnabled = SourceSync.enabled(c,SourceSync.CALENDAR)
        val calendarPermission = SourceSync.allowed(c,android.Manifest.permission.READ_CALENDAR)
        val preferences = if (memory) PersonalMemory.entries(pref) else emptyList()
        val initial = withContext(Dispatchers.Main.immediate) { row() } ?: return
        val file = if (scope=="document" || scope=="summary") initial.optString("sourceId",rowId) else null
        fun allowed() {
            check(valid() && epoch == AgentJobs.epoch(c))
            if (file!=null) check(AgentJobs.fileAllowed(c,file))
            if (scope == "event" || scope == "web") check(AgentJobs.ideas(c))
            if (scope == "priority") check(AgentJobs.priorityAllowed(c,initial))
            if (scope == "conversation" || scope == "priority") {
                check(AgentJobs.sameAccess(c,rowId))
                check(ideas == AgentJobs.ideas(c) && evidence == pref.getBoolean("agentFacts",false))
                check(memory == pref.getBoolean("includeMemories",false))
                if (memory) check(preferences == PersonalMemory.entries(pref))
                if (evidence) {
                    check(sources == SourceSync.scope(c) && calendars == SourceSync.calendars(c))
                    check(granted == sources.filter { SourceSync.allowed(c,it) }.toSet())
                    check(calendarEnabled == SourceSync.enabled(c,SourceSync.CALENDAR))
                    if (calendarEnabled)
                        check(calendarPermission == SourceSync.allowed(c,android.Manifest.permission.READ_CALENDAR))
                }
            }
        }
        allowed()
        if (inputData.getBoolean("speech",false) && !initial.has("transcript")) {
            check(mark("transcribing"))
            val clip = File(c.filesDir,"sources/" + initial.getString("audio"))
            require(clip.isFile && clip.canonicalFile.parentFile == File(c.filesDir,"sources").canonicalFile)
            val speech = Cloud.transcribe(key, clip, ::allowed).trim()
            if (speech.isBlank()) { mark("speech"); return }
            withContext(Dispatchers.Main.immediate) {
                allowed()
                val current = row() ?: return@withContext
                check(current.optString("audio")==initial.optString("audio") && !current.has("transcript"))
                current.put("transcript",speech)
                current.remove("pendingSpeech")
                if (current.optString("originalText").isBlank()) current.put("title",speech.take(70))
                store.put(current)
            }
        }
        check(mark("working"))
        val records = withContext(Dispatchers.Main.immediate) { store.records() }
        val message = records.single { it.optString("id")==rowId }
        val sourceId = if (scope == "document") message.getString("sourceId") else rowId
        val original = records.single { it.getString("id")==sourceId }
        if (scope=="web") {
            val query = message.getString("webQuery")
            val result = JournalSearch.run(key,query,c.russian,::allowed)
            withContext(Dispatchers.Main.immediate) {
                allowed()
                val active = JournalContext.active(store.records(),epoch).single {
                    it.getString("id")==rowId && it.optString("webQuery")==query
                }
                store.put(active.put("web",result).put("offerHidden",true))
                mark("done")
            }
            return
        }
        val turn = JournalContext.build(c, records, message, scope)
        if (scope=="priority" && turn.sources.isEmpty()) {
            mark("done")
            return
        }
        val view = JournalAgent.run(key,turn,::allowed) { names ->
            val latest = withContext(Dispatchers.Main.immediate) { store.records() }
            allowed()
            check(names.all { it in turn.revisions })
            check(Evidence.revisions(c,latest,names,rowId).all { (name,value) -> value==turn.revisions[name] })
        }
        allowed()
        withContext(Dispatchers.Main.immediate) {
            allowed()
            val current = row() ?: return@withContext
            check(JournalContext.text(current)==JournalContext.text(message))
            if (scope=="summary" || scope=="document") {
                val source = store.records().single { it.optString("id")==sourceId }
                check(source.optString("photo")==original.optString("photo"))
                check(DocumentQueue.phase(c,sourceId) in setOf(ReviewPhase.READY,ReviewPhase.PARTIAL))
            }
            if (scope=="event") {
                check(JournalContext.active(store.records(),epoch).any { it.optString("id")==rowId })
                if (view.optString("action") == "none") current.put("offerHidden",true)
                else current.put("eventView",view)
            } else {
                current.put("agentEpoch",epoch).put("agent",view)
                if (!current.optBoolean("userEdited") && !current.has("sourceId") && current.has("originalText"))
                    current.put("category",view.getString("category"))
                val reply = if (view.getString("mode") == "quiet") "" else
                    listOf(view.getString("title"),view.getString("detail")).filter(String::isNotBlank).joinToString("\n")
                current.put("reply",reply)
                if (view.optString("widget")=="meal" && !current.optBoolean("userEdited")) {
                    current.put("kind","meal").put("title",view.getString("mealName")).put("photoOnly",false)
                    if (view.getInt("lower") > 0) current.put("nutrition",JSONObject()
                        .put("source","estimate").put("portionPercent",100)
                        .put("kcal",JSONArray().put(view.getInt("lower")).put(view.getInt("upper"))))
                }
            }
            store.put(current)
            for (resolved in view.optJSONArray("resolves")?.strings().orEmpty()) {
                if (AgentJobs.deferred(c,resolved) || AgentJobs.scope(c,resolved)=="event")
                    AgentJobs.stop(c,resolved,remove=true)
            }
            mark("done")
        }
    }

    companion object { private val serial = Mutex() }
}
