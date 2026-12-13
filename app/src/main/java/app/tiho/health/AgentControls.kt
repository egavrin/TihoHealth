package app.tiho.health

import android.app.AlertDialog
import android.widget.LinearLayout
import android.widget.Switch

internal fun MainActivity.agentDisclosure(verify: Boolean = false): String {
    val store = AgentJobs.prefs(this).getBoolean("keepChats", true)
    val usage = if (store) words(
        "После «Отправить» OpenAI получит новое сообщение, приложенные голос или фото. Для продолжения разговора — до двух прошлых реплик с ответами и до четырёх незавершённых планов. Тихо сможет предлагать следующий шаг. До двух платных запросов за сообщение и отдельно расшифровка. Доступ к файлам и показателям настраивается отдельно.",
        "Send shares your new message, attached voice or photo with OpenAI. For follow-ups, Tiho can use two prior exchanges and four open plans and suggest a next step. Up to two paid calls per message, plus transcription. Files and readings have separate controls."
    ) else words("История выключена. Ключ сохранится без автоматической отправки сообщений.",
        "History is off. Saving the key will leave automatic replies off.")
    return if (!verify) usage else usage + "\n\n" + words(
        "Проверка ключа без записей. Для ограниченного ключа возможен платный запрос «Reply OK».",
        "Key verification sends no entries. A restricted key may need a paid “Reply OK” check.")
}

internal fun MainActivity.agentStatus() = action(when {
    AgentJobs.enabled(this) -> words("OpenAI подключён", "OpenAI connected")
    Vault(this).configured() -> words("OpenAI · ключ на телефоне", "OpenAI · key saved")
    else -> getString(R.string.connect_ai)
}, R.drawable.ic_sun) {
    if (Vault(this).configured() && !AgentJobs.enabled(this)) {
        choices(words("Ключ на телефоне","Key on this device")) { menu, close ->
            menu.addView(action(words("Включить ответы OpenAI","Enable OpenAI replies")) { close(); enableReplies() })
            menu.addView(action(words("Изменить или удалить ключ","Change or remove key")) { close(); aiSettings() })
        }
    } else aiSettings()
}

internal fun MainActivity.enableReplies() {
    if (!Vault(this).configured()) return aiSettings()
    if (!AgentJobs.prefs(this).getBoolean("keepChats",true)) {
        toast(words("Сначала включите сохранение истории.", "First turn on conversation history."))
        assistant.preferences()
        return
    }
    AlertDialog.Builder(this)
        .setTitle(words("Ответы в дневнике", "Replies in your journal"))
        .setMessage(agentDisclosure())
        .setPositiveButton(words("Включить", "Enable")) { _, _ ->
            AgentJobs.enable(this)
            refresh()
        }
        .setNegativeButton(R.string.ui_cancel,null)
        .show()
}

/** An earlier original can be used intentionally without opting into subsequent imports. */
internal fun MainActivity.explainThisFile(item: org.json.JSONObject) {
    val id = item.getString("id")
    AlertDialog.Builder(this)
        .setTitle(item.optString("title"))
        .setMessage(words(
            "Для сводки и ваших вопросов OpenAI получит до 16 000 знаков с первых 8 страниц только этого файла. Каждый запрос оплачивается отдельно. Доступ можно отключить здесь.",
            "For this summary and your questions, OpenAI can read up to 16,000 characters from the first 8 pages of this file only. Each call is billed. You can turn this off here."
        ))
        .setPositiveButton(words("Объяснить файл","Explain file")) { _,_ ->
            val row = store.records().singleOrNull { it.optString("id")==id && it.optString("kind")=="labSource" &&
                it.optString("photo")==item.optString("photo") }
            if (row==null || !AgentJobs.allowFile(this,id)) staleStep()
            else AgentJobs.start(this,row,"summary")
        }
        .setNegativeButton(R.string.ui_cancel,null).show()
}

internal fun MainActivity.agentSettings(parent: LinearLayout) {
    val prefs = AgentJobs.prefs(this)
    if (AgentJobs.enabled(this)) {
        parent.addView(text(agentDisclosure(),15f, Paper.muted))
        parent.addView(action(words("Выключить ответы", "Turn off replies"), arrow=false) {
            prefs.edit().putBoolean("repliesDeclined",true).apply()
            AgentJobs.disable(this)
            refresh()
        })
        fun access(key: String, label: String, description: String) {
            parent.addView(Switch(this).apply {
                text = label
                setTextColor(Paper.ink)
                textSize = 17f
                minHeight = dp(52)
                isChecked = prefs.getBoolean(key,false)
                switchPadding = dp(10)
                setOnCheckedChangeListener { _, on ->
                    prefs.edit().putBoolean(key,on).commit()
                    if (!on && key == "agentIdeas") {
                        for (row in store.records()) {
                            val id = row.getString("id")
                            if (AgentJobs.deferred(this@agentSettings,id) ||
                                AgentJobs.scope(this@agentSettings,id) == "event")
                                AgentJobs.stop(this@agentSettings,id,remove=true)
                        }
                    }
                }
            })
            parent.addView(text(description,14f,Paper.muted))
        }
        access("agentIdeas", words("Предлагать следующий шаг","Suggest next steps"),
            words("Учитывать незавершённые планы. Напоминания — только с вашего разрешения.",
                "Use open plans. Only you can set reminders."))
        access("agentFacts",words("Показатели и распорядок","Readings and routine"),
            words("По запросу модели — выбранный приоритет, шаги, сон и самочувствие за семь дней, названия пяти блюд и свободные интервалы в подключённых календарях без названий событий.",
                "The model can request your selected priority, seven days of steps, sleep and check-ins, five recent meal names and gaps in connected calendars without event names."))
        rule(parent)
    } else {
        parent.addView(text(words("Сообщения остаются на телефоне.", "Messages stay on this device."),16f,Paper.muted))
        parent.addView(action(words("Включить ответы OpenAI","Enable OpenAI replies"),R.drawable.ic_sun) { enableReplies() })
        if (Vault(this).configured()) assistant.voiceSettings(parent)
    }
    priorities.settings(parent) { refresh() }
    parent.addView(action(words("Моя память","My memory"),R.drawable.ic_book) { assistant.showMemory() })
    parent.addView(action(words("Новые документы","New documents"),R.drawable.ic_paper) { labs.automaticSettings() })
    parent.addView(action(words("Тихие часы и пауза","Quiet hours and pause"),R.drawable.ic_clock) { nextSteps.preferences() })
    parent.addView(action(words("История и утренняя сводка","History and morning summary")) { assistant.preferences() })
}
