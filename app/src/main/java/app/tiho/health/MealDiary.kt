package app.tiho.health

import android.app.AlertDialog
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate

/** Meals stay optional. Daily figures refer only to the entries the user has checked. */
internal class MealDiary(private val a: MainActivity) {
    private val teal = Paper.pine
    private val muted = Paper.muted
    private val pale = Paper.faint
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
                    today -> a.getString(R.string.ui_today_3)
                    today.minusDays(1) -> a.getString(R.string.ui_yesterday)
                    else -> dateLabel(day.toString())
                }
            val count = totals.meals.size
            val caption =
                when {
                    count == 0 -> a.getString(R.string.ui_no_servings_logged)
                    totals.covered == 0 -> a.getString(R.string.ui_1_s_logged_no_estimates_yet, count)
                    totals.covered < count -> a.getString(R.string.ui_estimates_for_1_s_of_2, totals.covered,count)
                    else -> a.getString(R.string.ui_entries_with_estimates_1_s, count)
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
                    addView(text(a.getString(R.string.ui_photos_only_1_s_excluded_from, totals.photos), 13f, muted))
                if (data.isNotEmpty() && !week)
                    addView(
                        text(
                            a.getString(R.string.ui_totals_include_only_recorded_values_missing),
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
                    .setTitle(a.getString(R.string.ui_my_meals))
                    .setView(ScrollView(a).apply { addView(panel) })
                    .setNegativeButton(a.getString(R.string.ui_close), null)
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
                    button(a.getString(R.string.ui_last_7_days)) {
                        dialog.dismiss()
                        week()
                    }
                )
            }
            choices.addView(
                pair(
                    button(a.getString(R.string.ui_take_a_photo), true) {
                        dialog.dismiss()
                        assistant.mealCamera()
                    },
                    button(a.getString(R.string.ui_record_a_description)) {
                        dialog.dismiss()
                        assistant.mealVoice()
                    },
                )
            )
            choices.addView(
                pair(
                    button(a.getString(R.string.ui_choose_a_photo)) {
                        dialog.dismiss()
                        assistant.gallery()
                    },
                    button(a.getString(R.string.ui_scan_a_code)) {
                        dialog.dismiss()
                        assistant.scan()
                    },
                )
            )
            choices.addView(
                pair(
                    button(a.getString(R.string.ui_log_a_meal)) {
                        dialog.dismiss()
                        editor("meal")
                    },
                    button(a.getString(R.string.ui_describe_a_meal)) {
                        dialog.dismiss()
                        assistant.open(true)
                    },
                )
            )
            if (top.childCount > 0)
                panel.addView(AdaptiveColumns(a, top, choices), LinearLayout.LayoutParams(-1, -2))
            else panel.addView(choices)
            if (meals.isNotEmpty()) panel.addView(text(a.getString(R.string.ui_have_again_today), 16f, teal, true))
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
                                    ?.let { a.getString(R.string.ui_1_s_kcal, it) }
                                    .orEmpty()
                            "\n" + value.portionDescription() + amount
                        }
                        .orEmpty()
                panel.addView(
                    button(label + portion) {
                            dialog.dismiss()
                            repeatMeal(r)
                            refresh()
                        }
                        .apply { contentDescription = a.getString(R.string.ui_repeat) + r.optString("title") }
                )
            }
            if (meals.size > 8)
                panel.addView(
                    button(a.getString(R.string.ui_all_meals_1_s, meals.size)) {
                        val names = meals.map { it.optString("title") }.toTypedArray()
                        AlertDialog.Builder(a)
                            .setTitle(a.getString(R.string.ui_have_again_today))
                            .setItems(names) { _, i ->
                                dialog.dismiss()
                                repeatMeal(meals[i])
                                refresh()
                            }
                            .setNegativeButton(a.getString(R.string.ui_cancel), null)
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
                    .setTitle(a.getString(R.string.ui_food_for_the_last_7_days))
                    .setView(ScrollView(a).apply { addView(panel) })
                    .setNegativeButton(a.getString(R.string.ui_close), null)
                    .create()
            panel.addView(
                text(
                    a.getString(R.string.ui_open_a_meal_to_adjust_the),
                    14f,
                    muted,
                )
            )
            for (i in 0L..6L) {
                val day = today.minusDays(i)
                val rows = byDay[day.toString()].orEmpty()
                if (rows.isEmpty()) {
                    panel.addView(text(dateLabel(day.toString()) + a.getString(R.string.ui_no_entries), 14f, muted))
                    continue
                }
                totals(panel, day, true)
                rows.forEach { r ->
                    val amounts = MealNutrition.read(r)
                    val line =
                        if (MealNutrition.unreviewed(r)) a.getString(R.string.ui_photo_only)
                        else amounts?.description() ?: a.getString(R.string.ui_no_estimate)
                    panel.addView(
                        button(r.optString("title") + "\n" + line) {
                                dialog.dismiss()
                                detail(r)
                            }
                            .apply { contentDescription = a.getString(R.string.ui_open_2) + r.optString("title") }
                    )
                }
            }
            dialog.show()
        }
}
