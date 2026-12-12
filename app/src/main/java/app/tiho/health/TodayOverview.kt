package app.tiho.health

import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject

/** A small local brief composed only from the sections enabled on Today. */
internal class TodayOverview(private val a: MainActivity, private val records: List<JSONObject>) {
    private val teal = Color.rgb(28, 102, 88)
    private val muted = Color.rgb(79, 102, 93)
    private val ink = Color.rgb(30, 58, 54)
    private val today = LocalDate.now()
    private val week = DaySeries(records, 7, today)
    private val order =
        compareByDescending<JSONObject> { it.optString("modifiedAt", it.optString("date")) }
    private val visits =
        records.filter { it.optString("kind") == "visit" && it.optString("state") != "done" }
    private val past =
        visits
            .filter { it.optString("date") < today.toString() }
            .maxByOrNull { it.optString("date") }
    private val next =
        visits
            .filter { it.optString("date") >= today.toString() }
            .minByOrNull { it.optString("date") }
    private val waiting =
        records
            .filter(CareLinks::waiting)
            .sortedWith(
                compareByDescending<JSONObject> { CareLinks.ids(it).isNotEmpty() }.then(order)
            )
    private val pending = waiting.firstOrNull()
    private val priorityVisit =
        next?.takeIf { it.optString("date") <= today.plusDays(1).toString() }
    private val focusesTask = priorityVisit == null && past == null && pending != null
    private val stillWaiting = if (focusesTask) waiting.drop(1) else waiting

    private data class Step(
        val name: String,
        val why: String,
        val tap: String,
        val perform: () -> Unit,
    )

    private fun step(add: () -> Unit): Step {
        fun appointment(visit: JSONObject) =
            Step(
                "Подготовиться к встрече",
                "${a.dateLabel(visit.getString("date"))} · ${visit.getString("title")}. Соберите вопросы и результаты в одной заметке.",
                "Заметка к визиту  →",
            ) {
                a.history.brief(visit)
            }
        if (priorityVisit != null) return appointment(priorityVisit)
        if (past != null)
            return Step(
                "Вернуться к встрече",
                "${a.dateLabel(past.getString("date"))} · ${past.getString("title")}. Итог ещё не отмечен.",
                "Уточнить итог встречи  →",
            ) {
                a.detail(past)
            }
        if (pending != null) {
            val linked = CareLinks.ids(pending).size
            val why =
                when {
                    linked > 0 ->
                        "Документов по делу · $linked. Можно открыть их и проверить следующий шаг."
                    pending.optString("kind") == "result" ->
                        "Результат пока в ожидании. Если он уже пришёл, поделитесь файлом из почты."
                    else ->
                        "С ${a.dateLabel(pending.getString("date"))} дело остаётся открытым. Можно проверить источник или приложить документ."
                }
            return Step(
                pending.getString("title"),
                why,
                if (linked > 0) "Открыть дело и результат  →" else "Открыть дело  →",
            ) {
                a.detail(pending)
            }
        }
        if (next != null) return appointment(next)
        val old = week.lastDay
        if (old != null && old < week.from)
            return Step(
                "Вернуться к записям",
                "Последняя числовая отметка · ${a.dateLabel(old.toString())}. За семь дней новых значений нет.",
                "Посмотреть месяц  →",
            ) {
                Insights.show(a, 30)
            }
        if (week.populated().any { it.enough })
            return Step(
                "Сравнить две недели",
                "Есть отметки за обе недели. Можно посмотреть, что изменилось, и проверить данные по дням.",
                "Что изменилось  →",
            ) {
                Insights.show(a, 7)
            }
        return Step(
            "Что хочется запомнить?",
            "Запишите мысль или наблюдение. Достаточно одной фразы.",
            "Добавить запись  +",
            add,
        )
    }

    private fun mainCard(parent: LinearLayout, add: () -> Unit) =
        with(a) {
            val step = step(add)
            card(parent, Color.rgb(226, 236, 222)) {
                val heading = row()
                val words = column()
                words.addView(
                    text(
                        if (focusesTask) "В ОЖИДАНИИ  ·  БЕЗ СРОКА" else "СЛЕДУЮЩИЙ ШАГ",
                        11f,
                        teal,
                        true,
                    )
                )
                words.addView(text(step.name, 22f, ink, true))
                heading.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
                heading.addView(CalmLandscape(a), LinearLayout.LayoutParams(dp(80), dp(56)))
                addView(heading)
                addView(text(step.why, 14f, muted))
                addView(button(step.tap, true, step.perform))
            }
            if (stillWaiting.isNotEmpty())
                card(parent) {
                    val label =
                        if (focusesTask) "ЕЩЁ В ОЖИДАНИИ  ·  ${stillWaiting.size}     Все  ›"
                        else if (waiting.size == 1) "В ОЖИДАНИИ  ·  1"
                        else "В ОЖИДАНИИ  ·  ${waiting.size}     Все  ›"
                    addView(text(label, 12f, teal, true))
                    stillWaiting.take(2).forEach { r ->
                        addView(text(r.getString("title"), 16f, ink, true))
                        val extra =
                            if (CareLinks.ids(r).isNotEmpty()) "Есть документ" else "Без срока"
                        addView(
                            text(
                                "$extra · добавлено ${a.dateLabel(r.getString("date"))}",
                                12f,
                                muted,
                            )
                        )
                    }
                    setOnClickListener {
                        if (waiting.size == 1) detail(waiting.first())
                        else links.allWaiting(waiting)
                    }
                }
        }

    private fun changes(parent: LinearLayout) =
        with(a) {
            val marked = week.populated()
            val last = week.lastDay
            val referenced =
                records.mapNotNull { it.optString("sourceId").takeIf(String::isNotBlank) }.toSet()
            val measures = Metric.entries.map(Metric::key).toSet()
            val changed =
                records
                    .asReversed()
                    .sortedWith(order)
                    .filterNot {
                        it.optString("kind") in measures ||
                            CareLinks.waiting(it) ||
                            (it.optString("kind") == "source" && it.optString("id") in referenced)
                    }
                    .take(2)
            if (marked.isEmpty() && changed.isEmpty() && last == null) return@with
            card(parent) {
                addView(text("ЧТО ИЗМЕНИЛОСЬ", 11f, teal, true))
                if (marked.isNotEmpty()) {
                    addView(text("Среднее за неделю · ${week.period()}", 14f, muted))
                    val pair = row().apply { gravity = Gravity.TOP }
                    val top =
                        marked
                            .sortedByDescending { it.enough }
                            .take(
                                if (
                                    resources.configuration.fontScale > 1.25f ||
                                        resources.configuration.screenWidthDp < 355
                                )
                                    1
                                else 2
                            )
                    top.forEachIndexed { i, s ->
                        pair.addView(
                            Insights.tile(a, s, true),
                            LinearLayout.LayoutParams(0, -2, 1f).apply {
                                if (i > 0) marginStart = dp(8)
                            },
                        )
                    }
                    addView(
                        pair,
                        LinearLayout.LayoutParams(-1, -2).apply {
                            topMargin = dp(4)
                            bottomMargin = dp(6)
                        },
                    )
                    addView(
                        text(
                            "Пропуски не считаем нулями. Нажмите на показатель, чтобы сверить дни.",
                            12f,
                            muted,
                        )
                    )
                } else if (last != null) {
                    addView(text("За неделю нет отметок", 17f, ink, true))
                    addView(
                        text(
                            "Последняя · ${a.dateLabel(last.toString())}. Пропуски не считаем нулями.",
                            13f,
                            muted,
                        )
                    )
                }
                changed.forEach { r ->
                    val changedOn =
                        runCatching {
                                LocalDate.ofInstant(
                                        Instant.parse(r.getString("modifiedAt")),
                                        ZoneId.systemDefault(),
                                    )
                                    .toString()
                            }
                            .getOrElse { r.optString("date") }
                    val line =
                        column().apply {
                            minimumHeight = dp(48)
                            gravity = Gravity.CENTER_VERTICAL
                            val extra =
                                if (r.optString("kind") == "visit")
                                    "Встреча · " + dateLabel(r.optString("date"))
                                else kindLabel(r.optString("kind"))
                            addView(text(r.getString("title"), 15f, ink, true))
                            val caption =
                                if (r.has("modifiedAt"))
                                    "$extra · обновлено ${dateLabel(changedOn)}"
                                else if (r.optString("kind") == "visit") extra
                                else "$extra · ${dateLabel(changedOn)}"
                            addView(text(caption, 12f, muted))
                            setOnClickListener { detail(r) }
                        }
                    addView(line)
                }
            }
        }

    // A fold or freeform resize can change the available width without recreating the Activity.
    private class SummaryLayout(
        private val a: MainActivity,
        val left: LinearLayout,
        val right: LinearLayout,
    ) : LinearLayout(a) {
        private var expanded: Boolean? = null

        init {
            gravity = Gravity.TOP
            addView(left, LayoutParams(-1, -2))
            if (right.childCount > 0) addView(right, LayoutParams(-1, -2))
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val both =
                childCount == 2 &&
                    MeasureSpec.getSize(widthMeasureSpec) >= a.dp(602) &&
                    resources.configuration.fontScale <= 1.35f
            if (expanded != both) {
                expanded = both
                orientation = if (both) HORIZONTAL else VERTICAL
                for (i in 0 until childCount) {
                    val params = getChildAt(i).layoutParams as LayoutParams
                    params.width = if (both) 0 else LayoutParams.MATCH_PARENT
                    params.weight = if (both) 1f else 0f
                    params.marginStart = if (both && i > 0) a.dp(12) else 0
                }
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    fun render(parent: LinearLayout, add: () -> Unit): Boolean =
        with(a) {
            val left = column()
            val right = column()
            mainCard(left, add)
            changes(right)
            parent.addView(SummaryLayout(a, left, right), LinearLayout.LayoutParams(-1, -2))
            // A second add button is redundant when the main action already creates a note.
            pending != null ||
                past != null ||
                next != null ||
                week.lastDay?.let { it < week.from } == true ||
                week.populated().any { it.enough }
        }
}
