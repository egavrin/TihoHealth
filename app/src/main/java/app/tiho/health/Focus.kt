package app.tiho.health

import android.app.AlertDialog
import android.widget.*
import androidx.core.content.edit
import java.time.LocalDate
import java.util.UUID
import org.json.JSONObject

internal enum class Priority(private val ru: String, val metric: Metric?) {
    OPEN("Без приоритета", null),
    SLEEP("Сон", Metric.SLEEP),
    WALK("Движение", Metric.STEPS),
    ENERGY("Энергия", Metric.ENERGY),
    MOOD("Самочувствие", Metric.MOOD),
    FOOD("Питание", null),
    LUNCH("Готовить обеды · идеи из моих блюд",null),
    CARE("Встречи и результаты", null);

    val label get() = localText(ru, when(this) {
        OPEN -> "No priority"
        SLEEP -> "Sleep"
        WALK -> "Movement"
        ENERGY -> "Energy"
        MOOD -> "Well-being"
        FOOD -> "Food"
        LUNCH -> "Plan lunches from my meals"
        CARE -> "Visits and results"
    })
}

/** A user-set priority. Sharing it also requires permission for routine data. */
internal class Focus(private val a: MainActivity) {
    private val prefs by lazy { a.getSharedPreferences("assistant", 0) }
    val selected
        get() =
            Priority.entries.firstOrNull { it.name == prefs.getString("priority", null) }
                ?: Priority.OPEN

    private fun canOffer() = AgentJobs.ideas(a) && prefs.getBoolean("agentFacts",false) &&
        !a.nextSteps.quiet()

    fun pick(changed: () -> Unit) {
        val list = a.column().apply { setPadding(a.dp(22),a.dp(18),a.dp(22),a.dp(4)) }
        val offering = canOffer()
        list.addView(a.heading(a.getString(R.string.ui_what_matters_now),24f))
        if (offering) list.addView(a.text(a.words(
            "При смене цели OpenAI один раз проверит, есть ли подходящее блюдо или окно в календаре. Без заметок и названий встреч. До двух запросов.",
            "When you change goals, OpenAI can look for a saved meal or a calendar gap once. Up to two requests, without notes or event titles."),14f,Paper.muted))
        AlertDialog.Builder(a)
            .setCustomTitle(list)
            .setSingleChoiceItems(Priority.entries.map { it.label }.toTypedArray(),selected.ordinal) { dialog, index ->
                dialog.dismiss()
                val priority = Priority.entries[index]
                if (priority == selected) return@setSingleChoiceItems
                val revision = UUID.randomUUID().toString()
                prefs.edit { putString("priority",priority.name); putString("priorityRevision",revision) }
                val last = "priorityReview." + priority.name
                val day = LocalDate.now().toString()
                if (priority != Priority.OPEN && offering && canOffer() && prefs.getString(last,null) != day &&
                    (a.enabled("food") && JournalContext.availableMeals(a.store.records()).isNotEmpty() ||
                        SourceSync.enabled(a,SourceSync.CALENDAR) && SourceSync.allowed(a,android.Manifest.permission.READ_CALENDAR))) {
                    val row = JSONObject().put("kind","journal").put("title",priority.label)
                        .put("priorityEvent",priority.name).put("priorityRevision",revision)
                        .put("source",a.getString(R.string.ui_manual_entry))
                    a.store.put(row)
                    prefs.edit { putString(last,day) }
                    AgentJobs.start(a,row,"priority")
                    a.showConversation(row.getString("id"))
                } else changed()
            }
            .setNegativeButton(a.getString(R.string.ui_cancel),null)
            .show()
    }

    fun settings(parent: LinearLayout, reload: () -> Unit) =
        with(a) {
            parent.addView(
                action(a.getString(R.string.ui_current) + selected.label, R.drawable.ic_pulse) { pick(reload) }
            )
        }
}
