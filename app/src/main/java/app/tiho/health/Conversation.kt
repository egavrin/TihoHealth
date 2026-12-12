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

internal enum class LocalSkill(private val ru: String, val phrases: Set<String>) {
    WEEK(
        "Моя неделя",
        setOf(
            "покажи неделю",
            "моя неделя",
            "итоги недели",
            "что изменилось за неделю",
            "сводка за неделю",
            "подведи итоги недели",
        ),
    ),
    HISTORY(
        "История заботы",
        setOf(
            "история здоровья",
            "моя история здоровья",
            "покажи историю здоровья",
            "моя медкарта",
            "медкарта",
        ),
    ),
    LABS(
        "Мои анализы",
        setOf(
            "покажи анализы",
            "мои анализы",
            "покажи мои анализы",
            "открой анализы",
            "покажи документы",
            "мои документы",
            "найди в документах",
            "найди в анализах",
            "открой документы",
        ),
    ),
    VISIT(
        "Подготовиться к визиту",
        setOf(
            "подготовь меня к визиту",
            "хочу подготовиться к визиту",
            "заметка к визиту",
            "подготовь заметку к визиту",
            "подготовиться к визиту",
        ),
    ),
    PAUSE(
        "Тихая пауза",
        setOf(
            "давай помедитируем",
            "медитация",
            "сделать паузу",
            "хочу помедитировать",
            "тихая пауза",
        ),
    ),
    FOOD("Мои блюда", setOf("мои блюда", "покажи мои блюда", "повторить блюдо", "что я ел")),
    MEMORY(
        "Что ты помнишь?",
        setOf(
            "что ты обо мне помнишь",
            "что ты помнишь",
            "покажи память",
            "моя память",
            "управление памятью",
        ),
    );

    val label get() = localText(ru,when(this) {
        WEEK -> "My week"
        HISTORY -> "Care history"
        LABS -> "My documents"
        VISIT -> "Prepare for my visit"
        PAUSE -> "A quiet pause"
        FOOD -> "My meals"
        MEMORY -> "What do you remember?"
    })

    companion object {
        fun match(text: String): LocalSkill? {
            val clean =
                text.trim().lowercase().trimEnd('.', '?', '!').replace(Regex("""\s+"""), " ")
            return when(clean) {
                "my week","show my week" -> WEEK
                "my health history","care history" -> HISTORY
                "my documents","my test results","show documents" -> LABS
                "prepare for my visit","visit brief" -> VISIT
                "a quiet pause","meditation","take a break" -> PAUSE
                "my meals","show my meals" -> FOOD
                "memory","what do you remember","what do you remember about me" -> MEMORY
                else -> entries.firstOrNull { clean in it.phrases }
            }
        }

        private const val ARCHIVE = """в\s+(?:моих\s+)?(?:анализах|документах|бланках|pdf|пдф)"""
        private val documentRequest =
            Regex(
                """(?iu)^(?:пожалуйста[,\s]+)?(?:найди|найти|поищи|покажи|поиск)\s+(?:$ARCHIVE(?:\s*[,.:—-]\s*|\s+)(.+)|(.+?)\s+$ARCHIVE)$"""
            )

        fun documentQuery(text: String): String? {
            if (text.length > 400) return null
            Regex("""(?i)^(?:find|search for|show) (.+?) in (?:my )?(?:documents|files|pdfs)[?.!]*$""")
                .matchEntire(text.trim())?.let { return it.groupValues[1].trim() }
            val match =
                documentRequest.matchEntire(text.trim().trimEnd('.', '?', '!')) ?: return null
            return match.groupValues
                .drop(1)
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.trim('«', '»', '"')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }

        private val command =
            Regex(
                """(?isu)^\s*(?:запомни(?:\s*,?\s*пожалуйста)?|remember(?:\s+that)?)(?:\s*[,.:—-]\s*|\s+)(?:что\s+)?(.{2,})$"""
            )

        fun memoryText(text: String) =
            command.matchEntire(text.trim())?.groupValues?.get(1)?.trim()?.takeIf {
                it.isNotBlank()
            }
    }
}
