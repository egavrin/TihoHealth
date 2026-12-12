package app.tiho.health

import android.app.AlertDialog
import android.content.*
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import kotlinx.coroutines.launch

/** One update sheet. Android owns source permission and any required install confirmation. */
internal class Updater(internal val activity: MainActivity) {
    private val p
        get() = UpdateJobs.prefs(activity)

    private val state
        get() = p.getString("state", "idle")

    private var frame: AlertDialog? = null
    private var row: Button? = null
    private var label: TextView? = null
    private var body: LinearLayout? = null
    private var lastVersion: String? = null
    private var type: Switch? = null
    private var controls: LinearLayout? = null
    private var readyToInstall = false
    var wantsInstall = false
        private set

    private var automaticPermission = false
    private var busy = false

    private val installerPermission =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val granted = activity.packageManager.canRequestPackageInstalls()
            if (automaticPermission) {
                if (granted && p.getBoolean("automatic", false))
                    p.edit().putBoolean("install", true).apply()
            } else if (granted && frame?.isShowing == true) {
                readyToInstall = true
            }
            automaticPermission = false
            if (!granted)
                activity.toast(
                    activity.words(
                        "Разрешение не выдано. APK останется на устройстве.",
                        "Permission off. The APK stays on this device.",
                    )
                )
            paint()
        }
    private val listener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (
                key in
                    setOf(null, "progress", "state", "failure", "version", "install", "automatic")
            )
                paint()
        }

    fun enter() {
        UpdateInstall.enter(this)
        UpdateJobs.initialize(activity)
        p.registerOnSharedPreferenceChangeListener(listener)
        paint()
    }

    fun leave() {
        p.unregisterOnSharedPreferenceChangeListener(listener)
        UpdateInstall.leave(this)
        UpdateJobs.whenIdle(activity)
    }

    fun settings(parent: LinearLayout) =
        with(activity) {
            row =
                action(getString(R.string.ui_check_for_updates)) { open() }
                    .also { parent.addView(it) }
            paint()
        }

    private fun permission(automatic: Boolean) {
        automaticPermission = automatic
        try {
            installerPermission.launch(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.packageName),
                )
            )
        } catch (_: Exception) {
            activity.toast(activity.words("Установка недоступна", "Installation is unavailable"))
        }
    }

    private fun description() =
        with(activity) {
            val version = p.getString("version", "").orEmpty()
            val failure =
                when (p.getString("failure", null)) {
                    "network" ->
                        words(
                            "Загрузка прервалась. Проверьте соединение.",
                            "Download interrupted. Check your connection.",
                        )
                    "untrusted" ->
                        words(
                            "Не удалось проверить источник выпуска.",
                            "The release source could not be verified.",
                        )
                    "digest" -> words("Контрольная сумма не совпадает.", "Checksum mismatch.")
                    "package" -> words("APK от другого приложения.", "Different app package.")
                    "signature" ->
                        words(
                            "Подпись не совпадает. Установка заблокирована.",
                            "Signature mismatch. Installation blocked.",
                        )
                    "old" ->
                        words(
                            "Этот APK не новее установленного.",
                            "This APK is not newer than your app.",
                        )
                    "damage" -> words("Файл повреждён.", "Damaged file.")
                    "sdk" ->
                        words(
                            "Нужна более новая версия Android.",
                            "A newer Android version is required.",
                        )
                    "declined" ->
                        words(
                            "Установка отменена. APK сохранён.",
                            "Installation cancelled. APK retained.",
                        )
                    "installer" ->
                        words(
                            "Android не завершил установку. Попробуйте вручную.",
                            "Android did not complete the installation. Try manually.",
                        )
                    else -> null
                }
            when (state) {
                "checking" -> words("Проверяю GitHub Releases…", "Checking GitHub Releases…")
                "wifi" -> words("Жду Wi-Fi", "Waiting for Wi-Fi")
                "current" -> words("Установлена последняя версия.", "You’re up to date.")
                "available" -> words("Доступна версия $version", "Version $version is available")
                "download" ->
                    words("Загружаю", "Downloading") + " · " + p.getInt("progress", 0) + "%"
                "ready" ->
                    when {
                        UpdateInstall.hasDraft(activity) ->
                            words(
                                "Версия $version загружена. Сначала завершите черновик.",
                                "Version $version downloaded. Finish your draft first.",
                            )
                        failure != null -> failure
                        p.getBoolean("install", false) ->
                            words(
                                "Версия $version проверена. Установлю после выхода, когда нет черновиков.",
                                "Version $version verified. Installation waits until you leave and have no drafts.",
                            )
                        else ->
                            words(
                                "Версия $version проверена и готова.",
                                "Version $version verified and ready.",
                            )
                    }
                "confirm" ->
                    words("Подтвердите установку в Android.", "Confirm installation in Android.")
                "installing" -> words("Установка в Android…", "Installing through Android…")
                "cancelled" -> words("Загрузка отменена.", "Download cancelled.")
                "failed" ->
                    failure ?: words("Не удалось проверить обновление.", "Could not verify update.")
                else -> getString(R.string.ui_check_for_updates)
            }
        }

    private fun open() =
        with(activity) {
            if (frame?.isShowing == true) return@with
            val content = column().apply { setPadding(dp(21), dp(6), dp(21), dp(14)) }
            label = text("", 16f, Paper.pine, true).also { content.addView(it) }
            content.addView(
                text(
                    words("Установлено · ", "Installed · ") + BuildConfig.VERSION_NAME,
                    14f,
                    Paper.muted,
                )
            )
            fun toggle(
                parent: LinearLayout,
                title: String,
                key: String,
                initial: Boolean = false,
                changed: (Boolean) -> Unit,
            ): Switch {
                return Switch(activity).apply {
                    text = title
                    textSize = 16f
                    minHeight = dp(54)
                    setTextColor(Paper.ink)
                    switchPadding = dp(10)
                    isChecked = p.getBoolean(key, initial)
                    setOnClickListener { changed(isChecked) }
                    parent.addView(this)
                }
            }
            rule(content)
            toggle(
                content,
                words("Загружать автоматически", "Download automatically"),
                "automatic",
            ) {
                UpdateJobs.background(activity, it)
                paint()
            }
            val options =
                column().also {
                    controls = it
                    content.addView(it)
                }
            toggle(options, words("Только по Wi-Fi", "Wi-Fi only"), "wifi", true) {
                p.edit().putBoolean("wifi", it).apply()
                UpdateJobs.background(activity, true)
            }
            type =
                toggle(
                    options,
                    words("Устанавливать автоматически", "Install automatically"),
                    "install",
                ) { on ->
                    if (on && !packageManager.canRequestPackageInstalls()) permission(true)
                    else p.edit().putBoolean("install", on).apply()
                    paint()
                }
            options.addView(
                text(
                    words(
                        "Проверка стабильных выпусков на GitHub дважды в день. Android может попросить подтверждение.",
                        "Check GitHub for stable releases twice a day. Android may still need your confirmation.",
                    ),
                    14f,
                    Paper.muted,
                )
            )
            body = column().also { content.addView(it) }
            lastVersion = null
            val dialog =
                AlertDialog.Builder(activity)
                    .setTitle(words("Обновления", "Updates"))
                    .setView(ScrollView(activity).apply { addView(content) })
                    .setNegativeButton(R.string.ui_close, null)
                    .setPositiveButton(R.string.ui_check_for_updates, null)
                    .create()
            frame = dialog
            dialog.setOnDismissListener {
                readyToInstall = false
                wantsInstall = false
                body = null
                label = null
                type = null
                controls = null
                frame = null
            }
            dialog.show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                when (state) {
                    "download",
                    "checking" -> {
                        readyToInstall = false
                        UpdateJobs.cancel(activity)
                    }
                    "ready",
                    "confirm" -> install()
                    "available",
                    "cancelled",
                    "failed" -> {
                        val explicit = state != "failed" || p.getBoolean("userDownload", false)
                        val download = explicit && UpdateJobs.info(activity) != null
                        readyToInstall = download
                        UpdateJobs.request(activity, download = download)
                    }
                    else -> UpdateJobs.request(activity)
                }
            }
            if (state in setOf("idle", "current")) UpdateJobs.request(activity)
            paint()
        }

    private fun paint() =
        with(activity) {
            val version = p.getString("version", null)
            row?.text =
                when (state) {
                    "available",
                    "ready",
                    "confirm",
                    "failed",
                    "download",
                    "wifi" -> words("Обновления", "Updates") + "\n" + description()
                    else -> getString(R.string.ui_check_for_updates)
                }
            val dialog = frame ?: return@with
            if (!dialog.isShowing) return@with
            val auto = p.getBoolean("automatic", false)
            controls?.visibility = if (auto) View.VISIBLE else View.GONE
            type?.isChecked =
                auto && p.getBoolean("install", false) && packageManager.canRequestPackageInstalls()
            label?.text = description()
            label?.setTextColor(if (state == "failed") Paper.error else Paper.pine)
            if (version != lastVersion) {
                lastVersion = version
                body?.let { group ->
                    group.removeAllViews()
                    if (version != null) {
                        rule(group)
                        group.addView(heading(words("Версия $version", "Release $version"), 21f))
                        group.addView(releaseNotes(p.getString("notes", "").orEmpty()))
                    }
                }
            }
            val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positive.text =
                when (state) {
                    "download",
                    "checking" -> getString(R.string.cancel)
                    "ready",
                    "confirm" -> words("Установить", "Install")
                    "installing" -> words("Установка…", "Installing…")
                    "available",
                    "cancelled" ->
                        if (version == null) words("Проверить", "Check")
                        else words("Загрузить APK", "Download APK")
                    "failed" -> getString(R.string.retry)
                    else -> words("Проверить", "Check")
                }
            positive.isEnabled =
                state != "installing" &&
                    !busy &&
                    !(state in setOf("ready", "confirm") && UpdateInstall.hasDraft(activity))
            if (readyToInstall && state == "ready" && !busy) {
                readyToInstall = false
                if (positive.isEnabled)
                    dialog.window?.decorView?.post {
                        if (frame === dialog && state == "ready") install()
                    }
            }
            if (state == "failed") readyToInstall = false
        }

    private fun install() {
        readyToInstall = false
        if (busy || frame?.isShowing != true || UpdateInstall.hasDraft(activity)) return
        if (!activity.packageManager.canRequestPackageInstalls()) {
            permission(false)
            return
        }
        if (state == "confirm") {
            if (UpdateInstall.confirm(activity)) return
            UpdateInstall.abandon(activity)
            p.edit().putString("state", "ready").commit()
        }
        if (state != "ready") return
        busy = true
        wantsInstall = true
        paint()
        activity.lifecycleScope.launch {
            try {
                UpdateInstall.submit(activity.applicationContext, true)
            } finally {
                busy = false
                paint()
            }
        }
    }

    fun showSystemConfirmation() {
        if (!wantsInstall || frame?.isShowing != true || UpdateInstall.hasDraft(activity)) return
        wantsInstall = false
        UpdateInstall.confirm(activity)
    }

    private fun releaseNotes(body: String): TextView =
        with(activity) {
            val notes = text("", 16f)
            val md =
                Markwon.builder(activity)
                    .usePlugin(
                        object : AbstractMarkwonPlugin() {
                            override fun configureConfiguration(
                                builder: MarkwonConfiguration.Builder
                            ) {
                                builder.linkResolver { _, link ->
                                    val repo = StableRelease.REPO
                                    if (
                                        link == repo ||
                                            link.startsWith("$repo/") ||
                                            link.startsWith("$repo#")
                                    ) {
                                        runCatching {
                                                startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(link))
                                                )
                                            }
                                            .onFailure {
                                                toast(
                                                    words(
                                                        "Не удалось открыть ссылку",
                                                        "Cannot open link",
                                                    )
                                                )
                                            }
                                    } else
                                        toast(
                                            words(
                                                "Доступны только ссылки на проект",
                                                "Only Tiho repository links are available",
                                            )
                                        )
                                }
                            }
                        }
                    )
                    .build()
            // A literal dot is regular paragraph text to CommonMark. Use the native list span so
            // wrapped lines start at the text margin and ordinary Markdown lists keep their layout.
            var fence: String? = null
            val bullet = Regex("""^( {0,3})•[\s\u00A0]*(\S.*)$""")
            val source =
                body.lineSequence().joinToString("\n") { line ->
                    val start = line.trimStart()
                    val marker = listOf("```", "~~~").firstOrNull(start::startsWith)
                    if (marker != null) fence = if (fence == marker) null else fence ?: marker
                    if (fence == null)
                        bullet.matchEntire(line)?.let {
                            it.groupValues[1] + "- " + it.groupValues[2]
                        } ?: line
                    else line
                }
            md.setMarkdown(
                notes,
                source.trim().ifBlank { words("Описание отсутствует.", "No release notes.") },
            )
            notes
        }
}
