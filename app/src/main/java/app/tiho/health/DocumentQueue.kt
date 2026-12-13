package app.tiho.health

import android.content.Context
import android.util.AtomicFile
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** Rebuildable, unconfirmed page text. Originals and user-confirmed records stay in Store. */
internal data class DocumentPages(
    val count: Int,
    val pages: List<String>,
    val scanned: Set<Int> = emptySet(),
    val partial: Boolean = false,
) {
    fun encode() =
        JSONObject()
            .put("count", count)
            .put("pages", JSONArray(pages))
            .put("scanned", JSONArray(scanned.toList()))
            .put("partial", partial)
            .toString()
            .toByteArray()

    val hasText
        get() = pages.any { it.isNotBlank() }

    fun drafts(source: JSONObject): List<DocumentReview.Row> =
        LocalResults.parse(pages).take(100).map { item ->
            DocumentReview.Row(source, item, item.optInt("sourcePage") in scanned)
        }

    companion object {
        fun decode(data: ByteArray): DocumentPages {
            val json = JSONObject(String(data, Charsets.UTF_8))
            val pages = json.getJSONArray("pages")
            val scans = json.getJSONArray("scanned")
            return DocumentPages(
                json.getInt("count"),
                List(pages.length()) { pages.getString(it) },
                List(scans.length()) { scans.getInt(it) }.toSet(),
                json.optBoolean("partial"),
            )
        }
    }
}

internal enum class ReviewPhase {
    SAVED,
    QUEUED,
    READING,
    CLOUD,
    READY,
    PARTIAL,
    NEEDS_CLOUD,
    OFFLINE,
    INTERRUPTED,
    UNREADABLE,
    CANCELLED,
    FAILED;

    val running
        get() = this == QUEUED || this == READING || this == CLOUD

    fun label(c: Context) =
        with(c) {
            when (this@ReviewPhase) {
                SAVED -> words("Сохранено на телефоне", "Saved on this device")
                QUEUED -> words("Сохранено · в очереди", "Saved · queued")
                READING -> words("Сохранено · читаю на телефоне", "Saved · reading on this device")
                CLOUD -> words("Читаю скан в OpenAI…", "Reading scan with OpenAI…")
                READY -> words("Разбор готов", "Review ready")
                PARTIAL -> words("Прочитано частично", "Partly read")
                NEEDS_CLOUD ->
                    words("Скан сохранён · текст не распознан", "Scan saved · no readable text")
                OFFLINE -> words("Нет ответа · оригинал сохранён", "No response · original saved")
                INTERRUPTED ->
                    words(
                        "Разбор прерван · без автоматического повтора",
                        "Review interrupted · no automatic retry",
                    )
                UNREADABLE ->
                    words(
                        "PDF не читается или защищён паролем",
                        "Unreadable or password-protected PDF",
                    )
                CANCELLED ->
                    words("Разбор остановлен · файл у вас", "Review stopped · original kept")
                FAILED ->
                    words("Не удалось разобрать · файл у вас", "Could not review · original kept")
            }
        }
}

/**
 * One generation per document. Only opaque ids go to WorkManager. The paid-call marker is committed
 * before transmission so a stopped or redelivered worker never resends a page.
 */
internal object DocumentQueue {
    const val AUTO = "auto"
    const val LOCAL = "local"
    const val SAVE = "save"
    const val ONCE = "once"
    const val LEGACY = "previous"
    val updates = MutableStateFlow(0L)
    private val lock = Any()

    private fun jobs(c: Context) = c.getSharedPreferences("documentJobs", 0)

    private fun settings(c: Context) = c.getSharedPreferences("assistant", 0)

    private fun key(id: String) = "tiho.document.$id"

    private fun file(c: Context, id: String): AtomicFile {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,96}")))
        return AtomicFile(File(c.noBackupFilesDir, "pages/$id.json"))
    }

    fun mode(c: Context) = settings(c).getString("documentMode", LOCAL) ?: LOCAL

    fun phase(c: Context, id: String): ReviewPhase =
        runCatching { ReviewPhase.valueOf(jobs(c).getString("$id.phase", null)!!) }
            .getOrDefault(ReviewPhase.SAVED)

    fun pages(c: Context, id: String): DocumentPages? =
        runCatching {
                val bytes = synchronized(lock) { file(c, id).readFully() }
                DocumentPages.decode(bytes)
            }
            .getOrNull()

    fun remember(c: Context, id: String, ticket: String, result: DocumentPages) {
        val data = result.encode()
        synchronized(lock) {
            if (!current(c, id, ticket)) return
            val atomic = file(c, id)
            val stream = atomic.startWrite()
            try {
                stream.write(data)
                atomic.finishWrite(stream)
            } catch (error: Exception) {
                atomic.failWrite(stream)
                throw error
            }
        }
    }

    fun current(c: Context, id: String, ticket: String) =
        jobs(c).getString("$id.token", null) == ticket && phase(c, id).running

    fun status(c: Context, id: String, ticket: String, next: ReviewPhase): Boolean {
        synchronized(lock) {
            if (!current(c, id, ticket)) return false
            check(jobs(c).edit().putString("$id.phase", next.name).commit())
        }
        updates.update { it + 1 }
        return true
    }

    fun allowsSummary(c: Context, id: String, ticket: String): Boolean {
        val p = jobs(c)
        return AgentJobs.documents(c) && mode(c) == AUTO &&
            p.getString("$id.token",null) == ticket &&
            p.getString("$id.summary",null) == AgentJobs.epoch(c)
    }

    fun start(c: Context, id: String, policy: String, summary: Boolean = false) {
        if (policy == SAVE) return
        if (phase(c, id).running) return
        val task =
            OneTimeWorkRequestBuilder<DocumentReader>()
                .setInputData(Data.Builder().putString("document", id).build())
                .addTag("document-review")
                .build()
        synchronized(lock) {
            check(
                jobs(c)
                    .edit()
                    .putString("$id.token", task.id.toString())
                    .putString("$id.phase", ReviewPhase.QUEUED.name)
                    .putString("$id.policy", policy)
                    .putString("$id.summary", if (summary) AgentJobs.epoch(c) else null)
                    .remove("$id.paid")
                    .commit()
            )
        }
        WorkManager.getInstance(c).enqueueUniqueWork(key(id), ExistingWorkPolicy.REPLACE, task)
        updates.update { it + 1 }
    }

    fun markPaid(c: Context, id: String, ticket: String): Boolean =
        synchronized(lock) {
            current(c, id, ticket) &&
                permits(c, id) &&
                jobs(c).edit().putBoolean("$id.paid", true).commit()
        }

    fun wasPaid(c: Context, id: String) = jobs(c).getBoolean("$id.paid", false)

    fun permits(c: Context, id: String) =
        when (jobs(c).getString("$id.policy", LOCAL)) {
            ONCE -> true
            AUTO -> mode(c) == AUTO
            LEGACY -> !settings(c).getStringSet("documentOrigins", emptySet()).isNullOrEmpty()
            else -> false
        }

    fun onImport(c: Context, id: String, origin: String?, single: Boolean) {
        val prefs = settings(c)
        val allowed = origin != null && single
        val chosen =
            when {
                mode(c) == SAVE -> SAVE
                !allowed -> LOCAL
                mode(c) == AUTO -> AUTO
                !prefs.contains("documentMode") &&
                    origin in prefs.getStringSet("documentOrigins", emptySet()).orEmpty() -> LEGACY
                else -> LOCAL
            }
        start(c, id, chosen,summary = chosen == AUTO && AgentJobs.documents(c))
    }

    fun stop(c: Context, id: String, delete: Boolean = false) {
        synchronized(lock) {
            if (!delete && !phase(c, id).running) return
            val edit = jobs(c).edit().remove("$id.summary").remove("$id.token").remove("$id.paid").remove("$id.policy")
            if (delete) {
                edit.remove("$id.phase")
                runCatching { file(c, id).delete() }
            } else edit.putString("$id.phase", ReviewPhase.CANCELLED.name)
            check(edit.commit())
        }
        WorkManager.getInstance(c).cancelUniqueWork(key(id))
        updates.update { it + 1 }
    }

    fun revoke(c: Context) {
        for (name in jobs(c).all.keys.filter { it.endsWith(".policy") }) {
            val id = name.removeSuffix(".policy")
            if (jobs(c).getString(name, LOCAL) != LOCAL) stop(c, id)
        }
    }

    fun clear(c: Context) {
        synchronized(lock) {
            check(jobs(c).edit().clear().commit())
            File(c.noBackupFilesDir, "pages").listFiles()?.forEach { it.delete() }
        }
        WorkManager.getInstance(c).cancelAllWorkByTag("document-review")
        updates.update { it + 1 }
    }

    /** Reconcile queue metadata if Android ended the process between saving and enqueueing. */
    fun reconcile(c: Context) {
        val manager = WorkManager.getInstance(c)
        for (name in jobs(c).all.keys.filter { it.endsWith(".token") }) {
            val id = name.removeSuffix(".token")
            val ticket = jobs(c).getString(name, null) ?: continue
            if (!phase(c, id).running) continue
            val uuid = runCatching { UUID.fromString(ticket) }.getOrNull() ?: continue
            val result = manager.getWorkInfoById(uuid)
            result.addListener(
                {
                    val info = runCatching { result.get() }.getOrNull()
                    if (info == null || info.state.isFinished)
                        status(c, id, ticket, ReviewPhase.INTERRUPTED)
                },
                c.mainExecutor,
            )
        }
    }
}
