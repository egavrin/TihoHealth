package app.tiho.health

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import org.json.JSONObject

/**
 * Journal exports already contain human-readable provenance in the original app language. Translate
 * only exact app labels at display time. Retain the original for matching and export.
 */
internal class SourceLabels(private val context: Context) {
    private val labels by lazy {
        val ids =
            intArrayOf(
                R.string.diary,
                R.string.ui_original_on_this_device,
                R.string.ui_manual_entry,
                R.string.ui_after_visit_confirmed,
                R.string.ui_after_visit_note,
                R.string.ui_from_conversation_reviewed,
                R.string.ui_from_conversation_reviewed_2,
                R.string.ui_message_or_transcript_only_without_other,
                R.string.ui_reminder_from_conversation,
                R.string.ui_self_report,
                R.string.ui_edited_by_me,
                R.string.ui_ai_draft_check_with_your_clinician,
                R.string.ui_reviewed_ai_draft,
                R.string.ui_test_result_draft_discuss_with_a,
                R.string.ui_camera_or_gallery,
                R.string.ui_repeated_saved_meal,
                R.string.ui_fictional_example,
                R.string.ui_fictional_example_device_a,
                R.string.ui_fictional_example_see_health_connect_for,
                R.string.note_provenance,
                R.string.calendar_provenance,
            )
        val otherLocale = if (context.russian) Locale.ENGLISH else Locale.forLanguageTag("ru")
        val other =
            context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { setLocale(otherLocale) }
            )
        ids.associate { other.getString(it) to context.getString(it) }
    }

    operator fun invoke(row: JSONObject): String {
        if (row.optString("id").startsWith("hc-"))
            return if (row.optBoolean("userEdited")) context.getString(R.string.ui_edited_by_me) + " · Health Connect"
            else "Health Connect"
        return invoke(row.optString("source"))
    }

    operator fun invoke(label: String) = labels[label] ?: label
}
