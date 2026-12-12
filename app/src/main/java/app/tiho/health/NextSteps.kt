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

    class Lunch(meal: JSONObject, val reason: String) : NextStep(meal, "lunch")

    class FollowUp(message: JSONObject, val booking: Boolean) : NextStep(message, "follow-up")
}

/** Restrict follow-through to a recent, direct statement of intent. No imported or quoted text. */
private object FollowThrough {
    private const val VISIT_RU =
        """(?:к |на )(?:врач|терапевт|стоматолог|педиатр|кардиолог|офтальмолог|осмотр|прием|плановый прием|профосмотр|диспансеризац)"""
    private const val VISIT_EN =
        """(?:(?:a|an|the|my) )?(?:(?:routine|dental|doctor's|medical) )?(?:appointment|check[ -]?up|visit)\b"""
    private const val TEST_EN =
        """(?:(?:a|an|the|my|those|some|another|follow[- ]up) )?(?:blood work|bloodwork|(?:blood |urine |lab )?tests?|scan|x-ray)\b"""
    private const val WITHDRAW_EN =
        """i (?:no longer (?:plan|need|want) to|(?:don't|do not) (?:plan|need|want) to|decided not to|won't|will not) """
    private const val WITHDRAW_RU =
        """(?:(?:я|мне) )?(?:передумал[а]?|решил[а]? не|(?:(?:больше|уже) )?не (?:буду|планирую|хочу|надо|нужно)) """
    private val appointment =
        Regex(
            """^(?:(?:я )?(?:хочу|планирую|надо|нужно|мне нужно|мне надо) записаться $VISIT_RU|i (?:want|need|plan) to (?:schedule|book|arrange) $VISIT_EN)"""
        )
    private val test =
        Regex(
            """^(?:(?:мой |моя )?(?:врач|доктор|терапевт|педиатр|стоматолог|кардиолог) (?:попросил[а]?|сказал[а]?|назначил[а]?|рекомендовал[а]?|порекомендовал[а]?) (?:мне )?(?:(?:сдать|пересдать|сделать|пройти) )?(?:анализ|тест|обследован|кровь|узи|мрт|экг)|(?:my |the |a )?(?:doctor|clinician|physician) (?:asked me to (?:get|take|book|do|schedule)|requested|ordered) $TEST_EN)"""
        )
    private val negative =
        Regex(
            """(?:^|\s)(?:не|нет|уже|никогда|передумал[а]?|отмен[а-я]*|без задач|просто поговорить|not|never|no|already|cancelled|just talk|don't|do not|won't)\b"""
        )
    private val quotedOrQuestion = Regex("""[?«»"“”]""")
    private val withdrewBooking =
        Regex(
            """^(?:${WITHDRAW_RU}запис(?:аться|ываться)(?:[.!…]*$| $VISIT_RU)|${WITHDRAW_EN}(?:book|schedule|arrange) $VISIT_EN)"""
        )
    private val withdrewTest =
        Regex(
            """^(?:${WITHDRAW_RU}(?:(?:пере)?сда(?:ть|вать)|проходить|пройти|делать|сделать) (?:анализ|кровь|обследован|тест|узи|мрт|экг)|${WITHDRAW_EN}(?:get|take|book|do|schedule|have) $TEST_EN)"""
        )
    private val booked =
        Regex(
            """^(?:(?:я )?(?:уже )?(?:записал(?:ся|ась)(?:[.!…]*$| $VISIT_RU)|был[а]? у врача)|i (?:have )?(?:already )?(?:booked|scheduled) $VISIT_EN|appointment booked)"""
        )
    private val tested =
        Regex(
            """^(?:(?:я )?(?:уже )?(?:сдал[а]? (?:анализ|кровь|тест)|прош[её]л (?:тест|обследование))|i (?:already )?(?:had|took|did) (?:the |my |a )?(?:blood )?test\b)"""
        )

    private val spaces = Regex("""\s+""")

    fun candidates(records: List<JSONObject>, today: LocalDate) = sequence {
        var skipBooking = false
        var skipTest = false
        val cutoff = today.minusDays(6).toString()
        for (r in records.asReversed()) {
            if (
                !r.has("originalText") ||
                    r.has("sourceId") ||
                    r.optString("kind") != "journal" ||
                    r.optString("date") !in cutoff..today.toString()
            )
                continue
            val line =
                r.optString("originalText")
                    .trim()
                    .lowercase()
                    .replace('ё', 'е')
                    .replace('’', '\'')
                    .replace(spaces, " ")
            if (line.length !in 8..300 || quotedOrQuestion.containsMatchIn(line)) continue
            // A withdrawal only retires older offers of the same kind. It never changes an alarm.
            if (withdrewBooking.containsMatchIn(line)) skipBooking = true
            if (withdrewTest.containsMatchIn(line)) skipTest = true
            if (
                booked.containsMatchIn(line) &&
                    !negative.containsMatchIn(line.replace("уже ", "").replace("already ", ""))
            )
                skipBooking = true
            if (
                tested.containsMatchIn(line) &&
                    !negative.containsMatchIn(line.replace("уже ", "").replace("already ", ""))
            )
                skipTest = true
            if (negative.containsMatchIn(line)) continue
            val book = appointment.containsMatchIn(line)
            if (if (book) skipBooking else skipTest || !test.containsMatchIn(line)) continue
            if (book) skipBooking = true else skipTest = true
            if (
                records.any {
                    it.optString("sourceId") == r.getString("id") &&
                        it.optString("kind") in setOf("task", "visit", "result")
                }
            )
                continue
            yield(NextStep.FollowUp(r, book))
        }
    }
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
        if (!a.priorities.scope) return@sequence
        if (prefs.getBoolean("followHints", false) && a.enabled("mind") && a.enabled("care"))
            yieldAll(FollowThrough.candidates(records, today))
        a.assistant.mealIdea(records)?.let {
            if (it.food.optString("date") >= today.minusDays(30).toString())
                yield(NextStep.Lunch(it.food, it.why))
        }
    }

    fun forDay(day: DailyContext): NextStep? {
        val lead = day.lead
        if (lead != null && lead !== day.past && VisitTime.day(lead) <= day.today.toString())
            return null
        return current(day.records)
    }

    private fun current(records: List<JSONObject>): NextStep? {
        val accepted =
            records.mapNotNull { it.optString("nextStepId").takeIf(String::isNotBlank) }.toSet()
        return proposals(records).firstOrNull { it.id !in accepted && !hidden(it) }
    }

    fun valid(value: NextStep): Boolean {
        val records = a.store.records()
        if (records.any { it.optString("nextStepId") == value.id } || hidden(value)) return false
        return proposals(records).any {
            it.id == value.id &&
                it.source.optString("modifiedAt") == value.source.optString("modifiedAt")
        }
    }

    fun explainFirstFollowUp(row: JSONObject): Boolean =
        !prefs.contains("followHints") &&
            a.enabled("care") &&
            a.enabled("mind") &&
            a.priorities.scope &&
            !quiet() &&
            FollowThrough.candidates(a.store.records(), LocalDate.now())
                .firstOrNull()
                ?.source
                ?.optString("id") == row.getString("id")
}
