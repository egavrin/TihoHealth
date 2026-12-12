package app.tiho.health

import android.app.AlertDialog
import android.graphics.Color
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate

/** Meals stay optional. Daily figures refer only to the entries the user has checked. */
internal class MealDiary(private val a: MainActivity) {
    private val teal = Color.rgb(28, 102, 88)
    private val muted = Color.rgb(77, 99, 92)
    private val pale = Color.rgb(235, 242, 232)
    private val today = LocalDate.now()
    private val all = a.store.records().asReversed().filter { it.optString("kind") == "meal" }
    private val byDay = all.groupBy { it.optString("date") }

    private fun pair(left: Button, right: Button) =
        a.row().apply {
            addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = a.dp(6) })
            addView(right, LinearLayout.LayoutParams(0, -2, 1f))
            setPadding(0, a.dp(6), 0, a.dp(4))
        }

    private fun totals(parent: LinearLayout, day: LocalDate, week: Boolean = false) =
        with(a) {
            val totals = MealTotals(byDay[day.toString()].orEmpty())
            val data = totals.lines()
            val title =
                when (day) {
                    today -> "Сегодня"
                    today.minusDays(1) -> "Вчера"
                    else -> dateLabel(day.toString())
                }
            val count = totals.meals.size
            val caption =
                when {
                    count == 0 -> "Нет записанных порций"
                    totals.covered == 0 -> "Записей · $count. Без подсчёта"
                    totals.covered < count -> "С оценкой · ${totals.covered} из $count"
                    else -> "Записей с оценкой · $count"
                }
            card(parent, pale) {
                val header = row()
                val copy = column()
                header.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
                if (!week)
                    header.addView(
                        ImageView(a).apply {
                            setImageResource(R.drawable.meal_plate)
                            importantForAccessibility =
                                android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        },
                        LinearLayout.LayoutParams(dp(58), dp(58)).apply { marginStart = dp(6) },
                    )
                copy.addView(text("$title  ·  $caption", 13f, teal, true))
                data[Nutrient.ENERGY]?.let { energy ->
                    copy.addView(
                        text(if (totals.uncertain) "≈ $energy" else energy, 22f, teal, true)
                    )
                }
                addView(header)
                val other =
                    Nutrient.entries.drop(1).mapNotNull { n ->
                        data[n]?.let { n.title + " · " + it }
                    }
                if (other.isNotEmpty()) addView(text(other.joinToString("\n"), 14f))
                if (totals.photos > 0)
                    addView(text("Только фото · ${totals.photos}. В расчёт не входят.", 13f, muted))
                if (data.isNotEmpty() && !week)
                    addView(
                        text(
                            "Только по заполненным данным. Пропуски не считаем нулями.",
                            12f,
                            muted,
                        )
                    )
            }
        }

    fun show() =
        with(a) {
            val panel = column().apply { setPadding(dp(18), dp(8), dp(18), dp(16)) }
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle("Мои блюда")
                    .setView(ScrollView(a).apply { addView(panel) })
                    .setNegativeButton("Закрыть", null)
                    .create()
            val meals =
                all.filterNot(MealNutrition::unreviewed).distinctBy {
                    it.optString("title").trim().lowercase()
                }
            val top = column()
            val choices = column()
            if (!byDay[today.toString()].isNullOrEmpty()) totals(top, today)
            if ((0L..6L).any { today.minusDays(it).toString() in byDay }) {
                top.addView(
                    button("Записи за 7 дней  →") {
                        dialog.dismiss()
                        week()
                    }
                )
            }
            choices.addView(
                pair(
                    button("Снять еду", true) {
                        dialog.dismiss()
                        assistant.mealCamera()
                    },
                    button("Голосом") {
                        dialog.dismiss()
                        assistant.mealVoice()
                    },
                )
            )
            choices.addView(
                pair(
                    button("Выбрать фото еды") {
                        dialog.dismiss()
                        assistant.gallery()
                    },
                    button("Код с упаковки") {
                        dialog.dismiss()
                        assistant.scan()
                    },
                )
            )
            choices.addView(
                pair(
                    button("+ Сохранить блюдо") {
                        dialog.dismiss()
                        editor("meal")
                    },
                    button("Описать блюдо") {
                        dialog.dismiss()
                        assistant.open(true)
                    },
                )
            )
            if (top.childCount > 0)
                panel.addView(AdaptiveColumns(a, top, choices), LinearLayout.LayoutParams(-1, -2))
            else panel.addView(choices)
            if (meals.isNotEmpty()) panel.addView(text("Повторить сегодня", 16f, teal, true))
            meals.take(8).forEach { r ->
                val nutrition = MealNutrition.read(r)
                val label = "＋  " + r.optString("title")
                val portion =
                    nutrition
                        ?.let { value ->
                            val amount =
                                value
                                    .amounts()[Nutrient.ENERGY]
                                    ?.summary()
                                    ?.let { " · $it ккал" }
                                    .orEmpty()
                            "\n${value.portion} " +
                                when (value.percent) {
                                    100 -> "порция"
                                    else -> "порции"
                                } +
                                amount
                        }
                        .orEmpty()
                panel.addView(
                    button(label + portion) {
                            dialog.dismiss()
                            repeatMeal(r)
                            refresh()
                        }
                        .apply { contentDescription = "Повторить " + r.optString("title") }
                )
            }
            if (meals.size > 8)
                panel.addView(
                    button("Все блюда · ${meals.size}") {
                        val names = meals.map { it.optString("title") }.toTypedArray()
                        AlertDialog.Builder(a)
                            .setTitle("Повторить сегодня")
                            .setItems(names) { _, i ->
                                dialog.dismiss()
                                repeatMeal(meals[i])
                                refresh()
                            }
                            .setNegativeButton("Отмена", null)
                            .show()
                    }
                )
            dialog.show()
        }

    private fun week() =
        with(a) {
            val panel = column().apply { setPadding(dp(18), dp(8), dp(18), dp(16)) }
            val dialog =
                AlertDialog.Builder(a)
                    .setTitle("Еда за 7 дней")
                    .setView(ScrollView(a).apply { addView(panel) })
                    .setNegativeButton("Закрыть", null)
                    .create()
            panel.addView(
                text(
                    "Откройте блюдо, чтобы уточнить порцию. Учтены только записанные значения.",
                    14f,
                    muted,
                )
            )
            for (i in 0L..6L) {
                val day = today.minusDays(i)
                val rows = byDay[day.toString()].orEmpty()
                if (rows.isEmpty()) {
                    panel.addView(text(dateLabel(day.toString()) + " · нет записей", 14f, muted))
                    continue
                }
                totals(panel, day, true)
                rows.forEach { r ->
                    val amounts = MealNutrition.read(r)
                    val line =
                        if (MealNutrition.unreviewed(r)) "Только фото"
                        else amounts?.description() ?: "Без подсчёта"
                    panel.addView(
                        button(r.optString("title") + "\n" + line) {
                                dialog.dismiss()
                                detail(r)
                            }
                            .apply { contentDescription = "Открыть " + r.optString("title") }
                    )
                }
            }
            dialog.show()
        }
}
