package app.tiho.health

import android.text.InputType
import android.widget.LinearLayout
import androidx.core.view.isNotEmpty
import kotlin.math.roundToInt
import org.json.JSONObject

/**
 * Display integer hours and minutes without rounding a provider's stored value on an unrelated
 * edit.
 */
internal class SleepDuration(
    private val a: MainActivity,
    parent: LinearLayout,
    private val previous: JSONObject?,
) {
    private val total =
        previous?.optDouble("value")?.takeIf { it in 0.0..24.0 }?.let { (it * 60).roundToInt() }
    private val row = a.row()

    private fun field(name: String, amount: Int?) =
        with(a) {
            val part = column()
            row.addView(
                part,
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (row.isNotEmpty()) marginStart = dp(9)
                },
            )
            input(part, name, amount?.toString().orEmpty()).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setSelectAllOnFocus(true)
            }
        }

    private val hours = field(a.getString(R.string.ui_hours), total?.div(60))
    private val minutes = field(a.getString(R.string.ui_minutes), total?.rem(60))

    init {
        parent.addView(row)
    }

    fun applyTo(record: JSONObject): Boolean {
        val h = hours.text.toString()
        val m = minutes.text.toString()
        val whole = if (h.isEmpty()) 0 else h.toIntOrNull()
        val rest = if (m.isEmpty()) 0 else m.toIntOrNull()
        if (h.isBlank() && m.isBlank() || whole == null || whole !in 0..24) {
            hours.error = a.getString(R.string.ui_enter_a_sleep_duration_up_to)
            hours.requestFocus()
            return false
        }
        if (rest == null || rest !in 0..59 || whole == 24 && rest != 0) {
            minutes.error =
                if (whole == 24) a.getString(R.string.ui_sleep_duration_is_over_24_hours) else a.getString(R.string.ui_enter_minutes_from_0_to_59)
            minutes.requestFocus()
            return false
        }
        val selected = whole * 60 + rest
        if (total != selected) record.put("value", selected / 60.0).put("unit", "ч")
        return true
    }
}
