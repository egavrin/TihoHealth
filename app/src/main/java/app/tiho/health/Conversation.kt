package app.tiho.health

import android.content.SharedPreferences
import androidx.core.content.edit
import java.io.File
import org.json.JSONObject

/** Keep an interrupted meal and an interrupted chat independent, including audio. */
internal class Conversation(private val a: MainActivity, private val prefs: SharedPreferences) {
    init {
        if (!prefs.getBoolean("splitDesk", false)) {
            val meal = prefs.getBoolean("answerFood", false)
            val edit = prefs.edit()
            // Legacy typed text was shared. Leave it in the private diary, never under a new photo.
            for (name in listOf("draft", "answer", "thread")) {
                val value = prefs.getString(name, null) ?: continue
                edit.putString(key(meal && name != "draft", name), value).remove(name)
            }
            edit.remove("answerFood").putBoolean("splitDesk", true).apply()
        }
    }

    private fun key(food: Boolean, name: String) = (if (food) "meal." else "chat.") + name

    fun read(food: Boolean, name: String) = prefs.getString(key(food, name), "").orEmpty()

    fun draft(food: Boolean, value: String) {
        val edit = prefs.edit().putString(key(food, "draft"), value)
        if (!food && read(false, "draft") != value) edit.remove("draftToken")
        edit.apply()
    }

    // Store the id before the file commit. A restart after committing reuses that exact id.
    fun sendingToken(): String = prefs.getString("draftToken", null) ?: java.util.UUID.randomUUID().toString().also {
        check(prefs.edit().putString("draftToken", it).commit())
    }

    fun committed() {
        prefs.edit().remove("draftToken").remove("chat.draft").remove("chat.transcribed")
            .remove("chat.transcribed.skip").remove("documentContext").remove("chat.answer")
            .putBoolean("chat.withHistory", false).apply()
    }

    fun audio(food: Boolean) = File(a.filesDir, if (food) "food-voice.m4a" else "voice-draft.m4a")

    fun reset(food: Boolean) {
        prefs
            .edit()
            .remove(key(food, "answer"))
            .remove(key(food, "thread"))
            .remove(key(food, "sourceMessage"))
            .apply()
    }

    fun resume(text: String) {
        prefs
            .edit()
            .remove(key(false, "answer"))
            .remove(key(false, "sourceMessage"))
            .putString(key(false, "thread"), text)
            .apply()
    }

    fun rememberTurn(
        food: Boolean,
        query: String,
        answer: JSONObject,
        continueThread: Boolean,
        original: String?,
    ) {
        val previous = if (continueThread) read(food, "thread") else ""
        val reply = answer.optString("answer")
        val notes =
            answer
                .optJSONArray("records")
                ?.let { records ->
                    (0 until minOf(records.length(), 10))
                        .mapNotNull {
                            val record = records.optJSONObject(it) ?: return@mapNotNull null
                            listOfNotNull(
                                    record.optString("note").takeIf(String::isNotBlank),
                                    MealNutrition.read(record, true)?.description(),
                                )
                                .joinToString(" · ")
                                .takeIf(String::isNotBlank)
                        }
                        .joinToString("\n")
                }
                .orEmpty()
        val text =
            listOf(previous, a.getString(R.string.ui_you) + query.ifBlank { a.getString(R.string.ui_meal_photo) }, a.getString(R.string.ui_tiho_1_s_2, reply), notes)
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .takeLast(6000)
        val edit =
            prefs
                .edit()
                .putString(key(food, "sourceMessage"), original)
                .putString(key(food, "answer"), answer.toString())
                .putString(key(food, "thread"), text)
        if (query.isNotEmpty() && read(food, "draft").trim() == query.trim())
            edit.remove(key(food, "draft"))
        edit.apply()
    }
}

internal enum class LocalSkill(private val ru: String) {
    WEEK("Моя неделя"),
    HISTORY("История здоровья"),
    LABS("Мои документы"),
    VISIT("Подготовиться к визиту"),
    PAUSE("Тихая пауза"),
    FOOD("Мои блюда"),
    MEMORY("Что ты помнишь?");

    val label get() = localText(ru,when(this) {
        WEEK -> "My week"
        HISTORY -> "Care history"
        LABS -> "My documents"
        VISIT -> "Prepare for my visit"
        PAUSE -> "A quiet pause"
        FOOD -> "My meals"
        MEMORY -> "What do you remember?"
    })
}
