package app.tiho.health

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.time.*
import org.json.JSONObject

/**
 * A projection of current evidence. Never store inferred records or schedule a model to evaluate
 * it.
 */
internal sealed class NextStep(val source: JSONObject, vararg identity: String) {
    val id =
        MessageDigest.getInstance("SHA-256")
            .digest(
                (identity.toList() + source.getString("id")).joinToString("\u0000").toByteArray()
            )
            .joinToString("") { "%02x".format(it) }

    class Brief(val visit: JSONObject, val waiting: JSONObject, document: JSONObject) :
        NextStep(
            document,
            "brief",
            visit.getString("id"),
            VisitTime.sortKey(visit),
            waiting.getString("id"),
        )

    class FollowUp(message: JSONObject) : NextStep(message, "follow-up")
}

internal class NextSteps(internal val a: MainActivity) {
    internal val prefs
        get() = a.getSharedPreferences("assistant", Context.MODE_PRIVATE)

    internal val paused
        get() = (prefs.getLong("hintsPause", 0) > System.currentTimeMillis())

    fun preparationAvailable() = prefs.getBoolean("visitHints", true)

    /** The local association is the opt-in. Never override a prior explicit opt-out. */
    fun visitSelected() {
        if (!prefs.contains("visitHints")) prefs.edit().putBoolean("visitHints", true).apply()
    }

    fun quiet(): Boolean {
        val hour = LocalTime.now().hour
        return paused || prefs.getBoolean("quietHints", false) && (hour >= 22 || hour < 8)
    }

    private fun hidden(step: NextStep) =
        step.id in prefs.getStringSet("hiddenHints", emptySet()).orEmpty()

    fun hide(step: NextStep) {
        val hidden = prefs.getStringSet("hiddenHints", emptySet()).orEmpty()
        prefs.edit().putStringSet("hiddenHints", hidden + step.id).apply()
        a.offerUndo(a.words("Подсказка скрыта", "Suggestion dismissed")) {
            prefs
                .edit()
                .putStringSet(
                    "hiddenHints",
                    prefs.getStringSet("hiddenHints", null).orEmpty() - step.id,
                )
                .commit()
        }
    }

    fun pause() {
        val tomorrow = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
        prefs.edit().putLong("hintsPause", tomorrow.toInstant().toEpochMilli()).apply()
        a.offerUndo(a.words("Пауза до завтра", "Paused until tomorrow")) {
            prefs.edit().remove("hintsPause").commit()
        }
    }

    private fun proposals(records: List<JSONObject>) = sequence {
        if (quiet()) return@sequence
        val today = LocalDate.now()
        if (a.enabled("care") && prefs.getBoolean("visitHints", false)) {
            val tomorrow = today.plusDays(1).toString()
            val byId = records.associateBy { it.getString("id") }
            for (task in records.asReversed().filter(CareLinks::waiting)) {
                val visit = byId[task.optString("upcomingVisitId")] ?: continue
                if (
                    visit.optString("kind") != "visit" ||
                        visit.optString("state") != "planned" ||
                        VisitTime.day(visit) != tomorrow ||
                        !SourceSync.currentVisit(a, visit)
                )
                    continue
                for (id in CareLinks.ids(task).asReversed()) {
                    val doc = byId[id] ?: continue
                    if (
                        doc.optString("kind") != "labSource" ||
                            !File(File(a.filesDir, "sources"), doc.optString("photo")).isFile
                    )
                        continue
                    yield(NextStep.Brief(visit, task, doc))
                }
            }
        }
    }

    /** This list reflects an explicit document-to-visit link, never inferred from its text. */
    fun linkedBrief(records: List<JSONObject>) = current(records) as? NextStep.Brief

    private fun current(records: List<JSONObject>): NextStep? {
        val accepted =
            records.mapNotNull { it.optString("nextStepId").takeIf(String::isNotBlank) }.toSet()
        return proposals(records).firstOrNull { it.id !in accepted && !hidden(it) }
    }

    fun valid(value: NextStep): Boolean {
        val records = a.store.records()
        if (records.any { it.optString("nextStepId") == value.id } || hidden(value)) return false
        if (value is NextStep.FollowUp) {
            return AgentJobs.ideas(a) && !quiet() && JournalContext.active(records, AgentJobs.epoch(a)).any {
                it.optString("id") == value.source.getString("id") &&
                    it.optString("modifiedAt") == value.source.optString("modifiedAt") &&
                    Evidence.current(a,records,it)
            }
        }
        return proposals(records).any {
            it.id == value.id &&
                it.source.optString("modifiedAt") == value.source.optString("modifiedAt")
        }
    }
}
