package app.tiho.health

import android.graphics.ImageDecoder
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.*
import org.json.JSONObject

/** Render only native, allowlisted controls. Model output is never markup for the Android view tree. */
internal class JournalResults(
    private val a: MainActivity,
    private val records: List<JSONObject>,
    private val latestEvidence: String? = null,
) {
    private val byId = records.associateBy { it.getString("id") }
    private val active by lazy {
        if (AgentJobs.ideas(a) && !a.nextSteps.quiet())
            JournalContext.active(records, AgentJobs.epoch(a)).filter {
                !AgentJobs.deferred(a,it.getString("id")) && available(it)
            }
        else emptyList()
    }

    fun currentOffer() = active.firstOrNull()

    private fun available(item: JSONObject) = Evidence.current(a,records,item)

    private fun activeNow(item: JSONObject): Boolean {
        val all = a.store.records()
        return JournalResults(a,all).active.any { it.optString("id")==item.optString("id") &&
            it.optString("modifiedAt")==item.optString("modifiedAt") }
    }

    fun photo(bubble: LinearLayout, item: JSONObject) = with(a) {
        val file = File(filesDir,"sources/" + item.getString("photo"))
        if (!file.isFile) return@with
        val picture = ImageView(a).apply {
            contentDescription = words("Открыть фотографию","Open photograph")
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = bg(Paper.faint,16)
            setOnClickListener { showPhoto(file) }
        }
        val width = minOf(resources.displayMetrics.widthPixels - dp(116), dp(322)).coerceAtLeast(dp(110))
        bubble.addView(picture,LinearLayout.LayoutParams(width,width*2/3))
        picture.doOnAttach {
            val load = lifecycleScope.launch {
                val thumb = withContext(Dispatchers.IO) {
                    runCatching {
                        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info,_ ->
                            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width,info.size.height) / width))
                        }
                    }.getOrNull()
                }
                if (thumb != null) picture.setImageBitmap(thumb)
            }
            picture.doOnDetach { load.cancel() }
        }
    }

    fun status(parent: LinearLayout, item: JSONObject) = with(a) {
        val id = item.getString("id")
        val state = AgentJobs.stage(a,id)
        if (state.isEmpty() || state == "done") return@with
        val busy = AgentJobs.running(a,id)
        val label = when (state) {
            "queued" -> words("В очереди…","Waiting…")
            "transcribing" -> words("Запись сохранена. Расшифровываю…","Recording saved. Transcribing…")
            "working" -> words("Готовлю ответ…","Working on this…")
            "stopped" -> words("Остановлено. Оригинал на телефоне.","Stopped. The original is here.")
            "network" -> words("Связь прервалась. Запись сохранена.","Connection lost. Your entry is safe.")
            "provider" -> words("OpenAI не ответил. Запись сохранена.","OpenAI is unavailable. Your entry is safe.")
            "speech" -> words("Не удалось разобрать речь. Можно прослушать запись.","Couldn’t hear the words. You can replay the recording.")
            "unverified" -> words("Не удалось проверить ответ. Оригинал сохранён.","Couldn’t verify the answer. The original is safe.")
            else -> if (state.startsWith("access:")) state.removePrefix("access:")
                else words("Обработка прервалась. Оригинал на телефоне.","Interrupted. The original is here.")
        }
        val line = row().apply { gravity = Gravity.CENTER_VERTICAL }
        line.addView(text(label,15f,Paper.muted).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        },LinearLayout.LayoutParams(0,-2,1f))
        if (busy) line.addView(iconAction(words("Остановить обработку","Stop processing"),R.drawable.ic_close) {
            AgentJobs.stop(a,id)
        })
        parent.addView(line)
        if (state.startsWith("access:"))
            parent.addView(action(words("Настройки OpenAI","OpenAI settings"), R.drawable.ic_sun) { aiSettings() })
        if (!busy && AgentJobs.enabled(a)) {
            val scope = AgentJobs.scope(a,id)
            if (scope=="priority" && !AgentJobs.priorityAllowed(a,item)) return@with
            if (scope in setOf("summary","document") && !AgentJobs.fileAllowed(a,item.optString("sourceId",id))) return@with
            parent.addView(action(words("Повторить запрос","Retry request"),R.drawable.ic_return,false) {
                val source = store.records().singleOrNull { it.optString("id")==id } ?: return@action
                if (scope=="web") webPreview(source)
                else AgentJobs.start(a,source,scope,transcribe=source.has("audio") && !source.has("transcript") &&
                    source.optBoolean("pendingSpeech"))
            })
        }
    }

    fun answer(container: LinearLayout, item: JSONObject, view: JSONObject) = with(a) {
        val widget = view.optString("widget")
        val file = item.optString("kind")=="labSource"
        val source = if (file) item else byId[item.optString("sourceId")]
        val page = view.optInt("page")
        val wide = resources.configuration.screenWidthDp >= 650 && resources.configuration.fontScale <= 1.45f
        val parent = if (wide && widget=="document" && page>0 && source!=null &&
            item.optString("id")==latestEvidence && source.optString("mime")=="application/pdf") {
            val spread = row().apply { gravity = Gravity.TOP }
            val copy = column()
            spread.addView(copy,LinearLayout.LayoutParams(0,-2,1.27f))
            val original = File(filesDir,"sources/" + source.getString("photo"))
            val preview = pageThumbnail(original,page,view.optInt("pageCount",0)) { labs.preview(source,page) }
            preview.maxHeight=dp(310)
            spread.addView(preview,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(20) })
            container.addView(spread)
            copy
        } else container
        val title = view.optString("title")
        val detail = view.optString("detail")
        if (view.optString("mode") != "quiet") {
            if (title.isNotBlank()) {
                val headline = row().apply { gravity = Gravity.CENTER_VERTICAL }
                headline.addView(heading(title,22f),LinearLayout.LayoutParams(0,-2,1f))
                if (item.optString("reply").isNotBlank()) {
                    headline.addView(iconAction(words("Озвучить","Read aloud"),R.drawable.ic_play) {
                        speakAnswer(item.getString("reply"))
                    })
                }
                parent.addView(headline)
            }
            if (detail.isNotBlank()) parent.addView(assistant.markdownView(detail))
        }
        if (view.optBoolean("partial"))
            parent.addView(text(words("Ответ по доступной части файла","Based on the readable part of the file"),14f,Paper.muted))
        if (widget == "document" && source != null && page > 0) {
            parent.addView(action(words("Оригинал · стр. $page", "Original · page $page"),R.drawable.ic_paper) {
                labs.preview(source,page)
            })
        }
        if (!file && source?.optString("kind")=="labSource") {
            parent.addView(action(words("Ещё вопрос к файлу","Ask another question"),R.drawable.ic_write) {
                assistant.focusDocument(source.getString("id"),true)
            })
        }
        val metric = Metric.entries.firstOrNull { it.key == widget }
        if (metric != null) {
            val date = runCatching { LocalDate.parse(item.optString("date")) }.getOrNull() ?: LocalDate.now()
            val series = DaySeries(JournalContext.visibleMetrics(a,records),7,date)[metric]
            if (series.current.isNotEmpty()) {
                parent.addView(weekPlot(series,inline=true))
                parent.addView(action(words("Показания за неделю","Readings for the week"),R.drawable.ic_pulse) {
                    Insights.openMetric(a,series)
                })
            }
        }
        if (widget=="meal" && item.optString("kind")=="meal") {
            val nutrition = MealNutrition.read(item)
            if (nutrition!=null) {
                parent.addView(heading("≈ " + nutrition.description(),25f))
                parent.addView(text(nutrition.portionDescription() + words(" · оценка по записи", " · estimate"),15f,Paper.muted))
            }
            parent.addView(action(words("Уточнить порцию", "Adjust portion"),R.drawable.ic_diet) { editPortion(item) })
            val code = row().apply { gravity=Gravity.CENTER_VERTICAL }
            code.addView(action(if (item.has("productHash")) words("Код добавлен","Code linked")
                else words("Добавить код с упаковки","Add a package code"),R.drawable.ic_scan,false) {
                assistant.attachCode(item)
            },LinearLayout.LayoutParams(0,-2,1f))
            code.addView(iconAction(words("Выбрать фото кода","Choose code photo"),R.drawable.ic_gallery) {
                assistant.attachCode(item,gallery=true)
            })
            parent.addView(code)
        }
        if (view.optString("action")=="portion") {
            val target = byId[view.optString("target")]
            if (target!=null && MealNutrition.read(target)!=null) {
                val percent = view.getInt("portion")
                val changed = target.optString("portionChange")==item.getString("id")
                if (changed) {
                    parent.addView(action(words("Порция исправлена","Portion updated") + " · " +
                        MealNutrition.read(target)!!.description(),R.drawable.ic_diet) { showConversation(target.getString("id")) })
                } else if (!item.optBoolean("correctionApplied")) {
                    val fraction = MealNutrition.portions[percent]
                    parent.addView(action(words("Изменить на $fraction", "Change to $fraction") + " · " + target.optString("title"),R.drawable.ic_diet) {
                        changePortion(target,percent,item)
                    })
                }
            }
        }
        val preference = view.optString("remember")
        if (preference.isNotBlank()) {
            val prefs = AgentJobs.prefs(a)
            val memory = PersonalMemory(a,prefs)
            val previous = view.optString("replaces")
            if (memory.contains(preference)) {
                parent.addView(action(words("В памяти · ","In memory · ") + preference,R.drawable.ic_book) { assistant.showMemory() })
            } else if (!item.optBoolean("memoryHandled") && (previous.isBlank() || memory.contains(previous))) {
                parent.addView(action((if (previous.isNotBlank()) words("Обновить в памяти","Update memory")
                    else words("Запомнить","Remember")) + " · " + preference,R.drawable.ic_book) {
                    if (memory.record(preference,previous)) {
                        val saved = store.records().singleOrNull { it.optString("id")==item.getString("id") }
                        if (saved!=null) store.put(saved.put("memoryHandled",true))
                        refresh()
                    }
                })
            }
        }
        if (item.has("web")) webResult(parent,item.getJSONObject("web"))
        if (view.optString("action")=="find_file") {
            val query = view.getString("request")
            parent.addView(action(words("Найти в документах · ","Search documents · ") + query,
                R.drawable.ic_search) { labs.show(query=query) })
        }
        if (!view.optJSONArray("read")?.strings().isNullOrEmpty() && metric==null) {
            parent.addView(action(words("Какие данные использованы","What Tiho used"),arrow=false) {
                explain(item,view)
            })
        }
    }

    private fun editPortion(item: JSONObject) = with(a) {
        val meal = MealNutrition.read(item)
        if (meal==null) editor("meal",item)
        else choices(item.optString("title")) { list, close ->
            for ((percent,_) in MealNutrition.portions) {
                val sample = meal.copy(percent=percent)
                list.addView(action(sample.portionDescription() + " · " + sample.description(),arrow=false) {
                    close()
                    changePortion(item,percent,null)
                })
            }
        }
    }

    private fun changePortion(target: JSONObject, percent: Int, from: JSONObject?) = with(a) {
        val id = target.getString("id")
        val before = MealNutrition.read(target) ?: return@with
        val meal = store.records().singleOrNull { it.optString("id")==id &&
            it.optString("modifiedAt")==target.optString("modifiedAt") } ?: return@with staleStep()
        val next = before.copy(percent=percent)
        meal.put("nutrition",next.json()).put("portionChange",from?.getString("id"))
        store.put(meal)
        if (from!=null) store.put(from.put("correctionApplied",true))
        offerUndo(next.portionDescription() + " · " + next.description()) {
            val row = store.records().singleOrNull { it.optString("id")==id &&
                it.optString("modifiedAt")==meal.optString("modifiedAt") }
            if (row==null) false else {
                row.put("nutrition",before.json()).put("portionChange",target.opt("portionChange"))
                store.put(row)
                if (from!=null) store.records().firstOrNull { it.optString("id")==from.optString("id") }?.let {
                    it.remove("correctionApplied")
                    store.put(it)
                }
                true
            }
        }
    }

    private fun explain(item: JSONObject,view: JSONObject) = with(a) {
        choices(words("Почему сейчас","Why now")) { list, close ->
            if (!item.has("priorityEvent")) list.addView(text(JournalContext.text(item),17f))
            if (!item.has("priorityEvent")) list.addView(action(recordedDate(item) + " · " + getString(R.string.diary),R.drawable.ic_book) {
                close()
                detail(item)
            })
            for (source in view.optJSONArray("read")?.strings().orEmpty()) {
                when (source) {
                    "memory" -> list.addView(action(words("Память","Memory")) { close(); assistant.showMemory() })
                    "calendar" -> list.addView(text(words("Свободные интервалы в подключённых календарях. Названия событий не отправлялись.",
                        "Gaps in connected calendars. Event names were not shared."),15f))
                    "priority" -> list.addView(action(words("Приоритет · ","Priority · ") + priorities.selected.label) {
                        close()
                        priorities.pick { refresh() }
                    })
                    "meals" -> {
                        val meal = byId[view.optString("target")]?.takeIf { it.optString("kind") == "meal" }
                        if (meal == null) list.addView(action(words("Недавние блюда","Recent meals")) { close(); meals() })
                        else list.addView(action(meal.optString("title") + " · " + recordedDate(meal), R.drawable.ic_diet) {
                            close()
                            detail(meal)
                        })
                    }
                    else -> Metric.entries.firstOrNull { it.key==source }?.let { metric ->
                        list.addView(action(metric.title,R.drawable.ic_pulse) {
                            close()
                            Insights.openMetric(a,DaySeries(JournalContext.visibleMetrics(a,records),7)[metric])
                        })
                    }
                }
            }
            list.addView(action(words("Пауза до завтра","Pause until tomorrow"),R.drawable.ic_clock) {
                close()
                nextSteps.pause()
            })
        }
    }

    fun next(parent: LinearLayout, last: String?) = with(a) {
        val item = active.firstOrNull()
        if (item == null) {
            nextSteps.linkedBrief(records)?.let { step ->
                rule(parent)
                nextSteps.render(parent,step)
            }
            return@with
        }
        val view = item.optJSONObject("eventView") ?: item.getJSONObject("agent")
        val id = item.getString("id")
        val action = view.optString("action")
        val title = view.optString("request").ifBlank { view.optString("label") }
        if (title.isBlank()) return@with
        rule(parent,14,10)
        val group = column()
        val origin = if (item.has("priorityEvent")) words("По вашей цели · ", "From your goal · ") else words("Из записи · ", "From your note · ")
        group.addView(text(origin + recordedDate(item), 14f, Paper.muted))
        val alreadyVisible = last == id && view.optString("mode")!="quiet" &&
            !item.has("priorityEvent") && !item.has("eventView") && view.optString("title")==title
        if (!alreadyVisible) group.addView(heading(title,23f))
        val day = view.optString("plannedDay")
        val time = view.optString("plannedTime")
        val dateText = listOf(day.takeIf(String::isNotBlank)?.let { dateLabel(it) },time.takeIf(String::isNotBlank))
            .filterNotNull().joinToString(" · ")
        if (dateText.isNotBlank()) group.addView(text(dateText,17f,Paper.pine))
        val date = runCatching { LocalDate.parse(view.getString("reviewOn")) }.getOrNull()
        val direct = action=="reminder" && day.isNotBlank() && time.isNotBlank()
        val label = if (direct) words("Поставить напоминание","Set reminder")
            else view.optString("label").ifBlank { words("Посмотреть", "Review") }
        fun draft() = JSONObject().put("title",title).put("sourceId",id).put("agentOrigin",id)
            .put("source",getString(R.string.note_provenance)).put("state","planned").apply {
                if (day.isNotBlank()) put("date",day)
                if (time.isNotBlank()) put("plannedTime",time)
                if (action=="visit") put("reminderOff",true)
            }
        val step = NextStep.FollowUp(item)
        group.addView(button(label,true) {
            if (!activeNow(item)) return@button staleStep()
            val plan = draft()
            when (action) {
                "reminder" -> if (direct) acceptReminder(plan,step) else editor("task",plan,step)
                "visit" -> editor("visit",plan,step)
                "repeat" -> {
                    val meal = byId[view.optString("target")] ?: return@button staleStep()
                    plan.put("mealSourceId",meal.getString("id")).put("title",meal.optString("title"))
                    editor("routine",plan,step)
                }
                "search" -> webPreview(item)
            }
        })
        if (direct) group.addView(action(words("Изменить напоминание","Edit reminder"),R.drawable.ic_write) {
            if (activeNow(item)) editor("task",draft(),step) else staleStep()
        })
        if (date != null && date.isAfter(LocalDate.now())) {
            group.addView(action(words("Вернуться ${dateLabel(date.toString())}", "Revisit on ${dateLabel(date.toString())}"), R.drawable.ic_clock) {
                if (activeNow(item)) reviewLater(item,date) else staleStep()
            })
        }
        val tools = row()
        tools.addView(action(words("Почему сейчас","Why now"),arrow=false) { explain(item,view) },LinearLayout.LayoutParams(0,-2,1.25f))
        tools.addView(action(words("Скрыть","Dismiss"),arrow=false) {
            if (!activeNow(item)) return@action staleStep()
            item.put("offerHidden",true)
            store.put(item)
            offerUndo(words("Подсказка скрыта","Suggestion dismissed")) {
                val row = store.records().singleOrNull { it.optString("id")==id }
                if (row==null) false else { row.remove("offerHidden"); store.put(row); true }
            }
        },LinearLayout.LayoutParams(0,-2,1f))
        group.addView(tools)
        parent.addView(group)
    }

    private fun reviewLater(item: JSONObject, date: LocalDate) = with(a) {
        android.app.AlertDialog.Builder(a)
            .setTitle(words("Вернуться к плану?","Revisit this plan?"))
            .setMessage(words("${dateLabel(date.toString())} после 10:00 Тихо сможет отправить в OpenAI только эту запись и дату для одной платной проверки. Без напоминаний.",
                "On ${dateLabel(date.toString())} after 10:00, Tiho can send only this note and date to OpenAI for one paid check. No reminder."))
            .setPositiveButton(words("Запланировать","Schedule")) { _,_ ->
                if (activeNow(item)) AgentJobs.defer(a,item,date) else staleStep()
            }.setNegativeButton(R.string.ui_cancel,null).show()
    }
}

/** Classification is separate from the user's words and the immutable audio/image source. */
internal fun MainActivity.changeCategory(row: JSONObject) {
    val keys = listOf("journal","food","sleep","movement","care")
    choices(words("Категория записи","Entry category")) { list, close ->
        for (key in keys) {
            val demo = JSONObject().put("originalText","").put("category",key)
            val selected = key==row.optString("category","journal")
            list.addView(action(labelFor(demo) + if (selected) "  ✓" else "",arrow=false) {
                close()
                if (selected) return@action
                val current = store.records().singleOrNull { it.optString("id")==row.getString("id") &&
                    it.optString("modifiedAt")==row.optString("modifiedAt") } ?: return@action staleStep()
                if (current.optString("kind")=="meal" && key!="food") {
                    current.put("kind","journal").put("title",JournalContext.text(current).take(70).ifBlank { words("Фотография","Photograph") })
                    current.remove("nutrition")
                    current.remove("photoOnly")
                    current.remove("productHash")
                    current.remove("reply")
                    current.remove("agent")
                }
                current.put("category",key).put("userEdited",true).put("offerHidden",true)
                store.put(current)
                offerUndo(words("Категория изменена","Category changed")) {
                    if (store.records().none { it.optString("id")==current.optString("id") &&
                        it.optString("modifiedAt")==current.optString("modifiedAt") }) false
                    else {
                        store.put(JSONObject(row.toString()).put("userEdited",true))
                        true
                    }
                }
            })
        }
    }
}
