package app.tiho.health

import java.time.LocalDate
import java.time.LocalTime

/**
 * Only direct text from the composer enters this parser. Never run it on an attachment or model
 * reply.
 */
internal data class LocalIntake(
    val question: Question?,
    val notes: List<String>,
    val reminder: Reminder?,
    val tired: Boolean,
    val changedPlans: Boolean,
    val talkOnly: Boolean,
    val clarification: String? = null,
    val reflecting: Boolean = false,
    val omitFromHistory: Boolean = false,
) {
    // A completed answer has no pending choice. A clarification or partial plan is still a draft.
    val replyOnly: Boolean
        get() = notes.isEmpty() && reminder == null && clarification == null

    enum class Question {
        WEEK,
        PRIORITY,
        SLEEP,
    }

    data class Reminder(val title: String, val date: LocalDate?, val time: LocalTime?)

    val button: String
        get() =
            when {
                clarification != null -> "Уточнить"
                talkOnly -> "Поговорить"
                changedPlans -> "Пересмотреть планы"
                notes.isNotEmpty() || reminder != null -> "Разобрать"
                else -> "Ответить здесь"
            }

    val hint: String
        get() =
            when (question) {
                Question.SLEEP -> "Только записи сна на этом телефоне"
                Question.WEEK -> "По отметкам за неделю на этом телефоне"
                Question.PRIORITY -> "По выбранным разделам на этом телефоне"
                else -> "На телефоне · вы решаете, что сохранить"
            }

    companion object {
        private fun String.clean() =
            lowercase()
                .replace('ё', 'е')
                .trim()
                .trimEnd('.', '?', '!')
                .replace(Regex("""\s+"""), " ")

        private val dayQuestion =
            Regex(
                """^(?:скажи[,\s]+)?(?:как (?:у меня )?прошла (?:эта |моя )?неделя|что (?:у меня )?(?:изменилось|было) за неделю|как я провел[а]? неделю|подведи итоги недели|итоги недели|сводка за неделю)$"""
            )
        private val priority =
            Regex(
                """^(?:а )?что (?:мне |у меня )?(?:сейчас |сегодня )?(?:важнее|важнее всего|самое важное|делать|стоит сделать|сделать сначала|нужно сделать|по плану|в приоритете)(?: сейчас| сегодня)?$"""
            )
        private val sleeping =
            Regex(
                """^(?:а )?(?:когда|сколько|как) .{0,95}(?:спал[аи]?|выспал[аи]?сь|выспался|сон|сна|ночь)(?: .{0,30})?$"""
            )
        private val tiredPhrase =
            Regex("""\b(?:вымотал(?:ся|ась)|устал[аи]?|без сил|нет сил|тяжелый день)\b""")
        private val justTalk =
            Regex(
                """\b(?:просто (?:хотел(?:а)? |хочу |нужно |надо |давай )?(?:поговорить|выговориться|поговорим|поболтать)|только поговорить|ничего не (?:записывай|сохраняй|планируй)|без (?:задач|записей)|не (?:создавай|добавляй) задач)"""
            )
        private val reschedule =
            Regex(
                """^(?:нет[,\s]+)?(?:у меня )?(?:теперь |сегодня )?(?:планы (?:меняются|изменились|поменялись)|я передумал[а]?)(?:[,\s].*)?$"""
            )
        private val breakApart =
            Regex(
                """(?iu)[!?;\n]+|\.+(?=\s|$)|,\s*(?=(?:а )?(?:skipped |(?:and )?remind me |на (?:обед|завтрак|ужин)|обед|завтрак|ужин|не (?:успел|было времени|поел)|пропустил|приш[ёе]л|получил|напомни|плохо спал|сегодня |когда |гулял))|\s+(?:и|and)\s+(?=(?:remind me|приш[ёе]л|получил|напомни|пропустил))"""
            )
        private val request =
            Regex(
                """(?iu)^(?:(?:и\s+)?(?:пожалуйста[, ]+)?напомни(?:те)?(?: мне)?|(?:and )?remind me)[,\s]+(.+)$"""
            )
        private val explicitClock =
            Regex("""(?iu)(?:^|\s)(?:в|at)\s+(\d{1,2})(?:[:.](\d{2}))?(?=\s|$|,)""")
        private val relative =
            Regex("""(?iu)(?:^|\s)(завтра|сегодня|послезавтра|tomorrow|today)(?=[,\s]|$)""")

        private val dayPart =
            Regex(
                """(?iu)(?:в|at)\s+\d{1,2}(?:[.:]\d{2})?\s*(?:вечера|дня|ночи|утра|[ap]\.?m\.?)\b"""
            )
        private val canceled =
            Regex(
                """\b(?:не (?:нужно |надо |стоит )?(?:напоминать|напоминай|напомни|ставить напоминание)|отмени(?:ть)? напоминание|без напоминания)\b"""
            )
        private val noAction =
            Regex(
                """\b(?:не (?:добавляй|создавай|сохраняй|записывай)|не хочу ничего (?:добавлять|создавать|сохранять|записывать))\b"""
            )

        private fun reminder(raw: String, day: LocalDate): Reminder? {
            val line = request.matchEntire(raw)?.groupValues?.get(1)?.trim() ?: return null
            val relativeDate = relative.find(line)?.groupValues?.get(1)?.lowercase()
            val date =
                when (relativeDate) {
                    "сегодня",
                    "today" -> day
                    "завтра",
                    "tomorrow" -> day.plusDays(1)
                    "послезавтра" -> day.plusDays(2)
                    else -> null
                }
            val at = explicitClock.find(line)
            val time =
                at?.let {
                    runCatching {
                            LocalTime.of(
                                it.groupValues[1].toInt(),
                                it.groupValues[2].ifBlank { "0" }.toInt(),
                            )
                        }
                        .getOrNull()
                }
            val title =
                relative
                    .replaceFirst(
                        if (time != null) explicitClock.replaceFirst(line, "") else line,
                        "",
                    )
                    .trim()
                    .trim(',')
                    .trim()
            return Reminder(
                title.removePrefix("to ").replaceFirstChar { it.uppercase() },
                date,
                time,
            )
        }

        fun read(
            raw: String,
            day: LocalDate = LocalDate.now(),
            reflecting: Boolean = false,
        ): LocalIntake? {
            if (raw.isBlank()) return null
            if (raw.length > 5000)
                return if (reflecting)
                    LocalIntake(
                        null,
                        emptyList(),
                        null,
                        false,
                        false,
                        true,
                        reflecting = true,
                        omitFromHistory = true,
                    )
                else null
            val clean = raw.clean()
            val chat =
                clean in setOf("i just wanted to talk", "just talk", "i just want to talk", "do not save this") || reflecting || justTalk.containsMatchIn(clean) || noAction.containsMatchIn(clean)
            val tired = tiredPhrase.containsMatchIn(clean)
            val changed = reschedule.matches(clean) || clean in setOf("my plans changed", "my plans have changed", "i changed my mind")
            if (chat || changed)
                return LocalIntake(
                    null,
                    emptyList(),
                    null,
                    tired,
                    changed && !chat,
                    chat,
                    reflecting = reflecting,
                    omitFromHistory = clean == "do not save this" || noAction.containsMatchIn(clean) || "без записей" in clean,
                )
            fun clarify(reason: String) =
                LocalIntake(null, emptyList(), null, tired, false, false, reason)
            if (canceled.containsMatchIn(clean))
                return clarify(
                    "Напоминание не создано. Чтобы изменить существующее, откройте его в ленте."
                )
            val pieces =
                breakApart
                    .split(raw)
                    .map { it.trim().replace(Regex("""(?iu)^и\s+"""), "") }
                    .filter { it.isNotBlank() }
            if (pieces.size > 12)
                return clarify(
                    "Слишком много отдельных мыслей. Можно оставить одну заметку или сократить текст."
                )
            var question: Question? = null
            var alarm: Reminder? = null
            val notes = mutableListOf<String>()
            for (piece in pieces) {
                val normalized = piece.clean()
                val next = reminder(piece, day)
                when {
                    next != null -> {
                        if (alarm != null)
                            return clarify(
                                "Давайте по одному напоминанию. Оставьте в тексте одну просьбу."
                            )
                        if (
                            relative.findAll(piece).count() > 1 ||
                                explicitClock.findAll(piece).count() > 1
                        )
                            return clarify(
                                "Вижу несколько дат или часов. Оставьте одно время для напоминания."
                            )
                        if (dayPart.containsMatchIn(piece))
                            return clarify(
                                "Уточните время в 24-часовом формате. Например, «завтра в 19:00»."
                            )
                        if (explicitClock.containsMatchIn(piece) && next.time == null)
                            return clarify(
                                "Проверьте время. Можно написать, например, «завтра в 14:30»."
                            )
                        if (next.title.isBlank())
                            return clarify("О чём нужно напомнить? Добавьте это в текст.")
                        alarm = next
                    }
                    sleeping.matches(normalized) || normalized in setOf("when did i last sleep well", "how did i sleep", "when did i last sleep") -> question = Question.SLEEP
                    priority.matches(normalized) || normalized in setOf("what matters now", "what should i do now", "what matters most right now") -> question = Question.PRIORITY
                    dayQuestion.matches(normalized) || normalized in setOf("how was my week", "how was the week", "how did my week go") -> question = Question.WEEK
                    tiredPhrase.matches(normalized.removePrefix("я ")) -> Unit
                    else -> notes += piece.replaceFirstChar { it.uppercase() }
                }
            }
            // A single free-form observation can use the direct journal button. Never split a
            // general question.
            if (question == null && alarm == null && !tired && (notes.size < 2 || '?' in raw))
                return null
            return LocalIntake(question, notes, alarm, tired, false, false)
        }
    }
}
