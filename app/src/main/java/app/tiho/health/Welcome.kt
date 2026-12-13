package app.tiho.health

import android.app.AlertDialog
import android.app.LocaleManager
import android.os.LocaleList
import android.widget.LinearLayout

internal fun MainActivity.languageRow(compact: Boolean = false) =
    with(getSystemService(LocaleManager::class.java)) {
        val choices = arrayOf(getString(R.string.system_language), "English", "Русский")
        val tags = listOf("", "en", "ru")
        val index = tags.indexOf(applicationLocales.get(0)?.language.orEmpty()).coerceAtLeast(0)
        val current = when {
            index != 0 -> choices[index]
            compact -> choices[if (russian) 2 else 1]
            else -> choices[0] + " · " + choices[if (russian) 2 else 1]
        }
        action(getString(R.string.language) + " · " + current) {
            AlertDialog.Builder(this@languageRow)
                .setTitle("Language  ·  Язык")
                .setSingleChoiceItems(choices, index) { dialog, choice ->
                    dialog.dismiss()
                    if (choice != index)
                        applicationLocales = LocaleList.forLanguageTags(tags[choice])
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

internal fun MainActivity.welcome(parent: LinearLayout) {
    val options = column()
    options.addView(heading(words("Что хочется запомнить?", "What’s on your mind?"), 30f))
    options.addView(text(words(
        "Напишите внизу, нажмите на микрофон или прикрепите файл. Здесь останутся записи и ответы.",
        "Type below, tap the microphone or attach a file. Your notes and answers stay together here."
    ), 17f, Paper.muted))
    options.addView(
        button(getString(R.string.welcome_local)) {
            finishWelcome()
            refresh()
        }
    )
    options.addView(
        button(getString(R.string.connect_ai)) {
            aiSettings {
                finishWelcome()
                refresh()
            }
        }
    )
    options.addView(text(words(
        "Без ключа записи остаются на телефоне. ИИ можно подключить позже.",
        "Without a key, notes stay on this phone. You can connect AI later."
    ), 14f, Paper.muted))
    parent.addView(options)
}
