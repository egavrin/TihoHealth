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
    options.addView(heading(getString(R.string.welcome_title), 26f))
    options.addView(text(getString(R.string.welcome_body), 16f, Paper.muted))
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
    // Keep the choices above the dock. On a cover the question is the heading.
    if (resources.configuration.fontScale > 1.32f) {
        parent.addView(options)
    } else {
        val day = heading(getString(R.string.today), 38f)
        val intro = column().apply {
            addView(day)
            addView(landscape())
        }
        parent.addView(AdaptiveColumns(this, intro, options, divided = true, wideOnly = day))
    }
}
