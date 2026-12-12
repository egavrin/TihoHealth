package app.tiho.health

import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*
import org.json.JSONObject

class Updater(private val activity: MainActivity) {
    private val scope = activity.lifecycleScope

    private fun version(label: String): List<Int>? {
        val parts = label.removePrefix("v").split(".")
        if (parts.size != 3) return null
        return parts.map { part -> part.toIntOrNull()?.takeIf { it >= 0 } ?: return null }
    }

    fun check() {
        activity.runJob("Проверка GitHub Releases…") {
            val release =
                withContext(Dispatchers.IO) {
                    val c =
                        URL("https://api.github.com/repos/egavrin/TihoHealth/releases/latest")
                            .openConnection() as HttpURLConnection
                    c.connectTimeout = 20000
                    c.readTimeout = 30000
                    c.setRequestProperty("Accept", "application/vnd.github+json")
                    try {
                        check(c.responseCode == 200) { "Релиз пока недоступен. Повторите позже." }
                        JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    } finally {
                        c.disconnect()
                    }
                }
            val offered = version(release.getString("tag_name"))
            val current = version(BuildConfig.VERSION_NAME)
            if (offered != null && current != null) {
                val difference = offered.indices.firstOrNull { offered[it] != current[it] }
                if (difference == null || offered[difference] < current[difference]) {
                    AlertDialog.Builder(activity)
                        .setTitle("Тихо ${BuildConfig.VERSION_NAME}")
                        .setMessage("Установлена актуальная версия.")
                        .setPositiveButton("Закрыть", null)
                        .show()
                    return@runJob
                }
            }
            val assets = release.getJSONArray("assets")
            val apk =
                (0 until assets.length())
                    .map { assets.getJSONObject(it) }
                    .firstOrNull { it.getString("name").endsWith(".apk") }
                    ?: error("В релизе нет APK")
            AlertDialog.Builder(activity)
                .setTitle("Релиз ${release.optString("tag_name")}")
                .setView(releaseNotes(release.optString("body")))
                .setNegativeButton("Закрыть", null)
                .setPositiveButton("Скачать APK") { _, _ ->
                    download(apk.getString("browser_download_url"))
                }
                .show()
        }
    }

    private fun releaseNotes(body: String): ScrollView {
        val inset = (24 * activity.resources.displayMetrics.density).toInt()
        fun label(value: String) =
            TextView(activity).apply {
                text = value
                textSize = 14f
                setPadding(inset, inset / 2, inset, inset / 2)
            }
        val notes =
            label("").apply {
                textSize = 16f
                setLineSpacing(0f, 1.12f)
            }
        val markdown =
            Markwon.builder(activity)
                .usePlugin(
                    object : AbstractMarkwonPlugin() {
                        override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                            builder.linkResolver { _, link ->
                                // Links in release notes cannot launch arbitrary intent schemes.
                                val repo = "https://github.com/egavrin/TihoHealth"
                                if (
                                    link == repo ||
                                        link.startsWith("$repo/") ||
                                        link.startsWith("$repo#")
                                ) {
                                    try {
                                        activity.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(link))
                                        )
                                    } catch (_: ActivityNotFoundException) {
                                        activity.toast("Нет приложения для открытия ссылки")
                                    }
                                } else activity.toast("Доступны только ссылки на проект Тихо")
                            }
                        }
                    }
                )
                .build()
        markdown.setMarkdown(notes, body.take(12000).trim().ifBlank { "Описание отсутствует." })
        val content =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label("Установлено · ${BuildConfig.VERSION_NAME}"))
                addView(notes)
                addView(label("Перед установкой проверяются пакет, подпись и увеличение версии."))
            }
        return ScrollView(activity).apply { addView(content) }
    }

    private fun download(url: String) {
        val progress =
            ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
            }
        val dialog =
            AlertDialog.Builder(activity)
                .setTitle("Загрузка обновления")
                .setView(progress)
                .setCancelable(false)
                .create()
        dialog.show()
        scope.launch {
            try {
                val file =
                    withContext(Dispatchers.IO) {
                        require(
                            url.startsWith(
                                "https://github.com/egavrin/TihoHealth/releases/download/"
                            )
                        ) {
                            "Неожиданный источник обновления"
                        }
                        val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
                        val f = File(dir, "tiho.apk")
                        val c = URL(url).openConnection() as HttpURLConnection
                        c.connectTimeout = 20000
                        c.readTimeout = 30000
                        try {
                            check(c.responseCode in 200..299) {
                                "Загрузка не удалась: HTTP ${c.responseCode}"
                            }
                            val length = c.contentLengthLong
                            var total = 0L
                            c.inputStream.use { input ->
                                f.outputStream().use { output ->
                                    val buffer = ByteArray(65536)
                                    while (true) {
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        total += n
                                        check(total < 150_000_000) {
                                            "APK превышает допустимый размер"
                                        }
                                        output.write(buffer, 0, n)
                                        if (length > 0)
                                            withContext(Dispatchers.Main) {
                                                progress.progress = (total * 100 / length).toInt()
                                            }
                                    }
                                }
                            }
                            f
                        } finally {
                            c.disconnect()
                        }
                    }
                verify(file)
                dialog.dismiss()
                install(file)
            } catch (e: CancellationException) {
                dialog.dismiss()
                throw e
            } catch (e: Exception) {
                dialog.dismiss()
                AlertDialog.Builder(activity)
                    .setTitle("Обновление не установлено")
                    .setMessage(e.message ?: "Ошибка загрузки")
                    .setNegativeButton("Закрыть", null)
                    .setPositiveButton("Повторить") { _, _ -> download(url) }
                    .show()
            }
        }
    }

    private fun verify(file: File) {
        val pm = activity.packageManager
        val candidate =
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                ?: error("Повреждённый APK")
        val installed =
            pm.getPackageInfo(activity.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        check(candidate.packageName == activity.packageName) { "Другой пакет приложения" }
        check(
            (candidate.applicationInfo?.minSdkVersion ?: Int.MAX_VALUE) <=
                android.os.Build.VERSION.SDK_INT
        ) {
            "Для этого выпуска нужна более новая версия Android."
        }
        check(candidate.longVersionCode > installed.longVersionCode) {
            "Установлена эта или более новая версия"
        }
        val installedSigners =
            installed.signingInfo?.apkContentsSigners?.map { it.toByteArray().toList() }?.toSet()
        val candidateSigners =
            candidate.signingInfo?.apkContentsSigners?.map { it.toByteArray().toList() }?.toSet()
        check(!installedSigners.isNullOrEmpty() && installedSigners == candidateSigners) {
            "Подпись APK не совпадает с установленным приложением"
        }
    }

    private fun install(file: File) {
        if (!activity.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(activity)
                .setTitle("Разрешение на установку")
                .setMessage(
                    "Android требует разрешить установку из Тихо. После возврата нажмите «Установить» в следующем окне."
                )
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Открыть настройки") { _, _ ->
                    activity.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}"),
                        )
                    )
                    confirmInstall(file)
                }
                .show()
        } else confirmInstall(file)
    }

    private fun confirmInstall(file: File) {
        AlertDialog.Builder(activity)
            .setTitle("APK проверен")
            .setMessage(
                "Пакет и подпись совпадают, версия новее. Android запросит подтверждение установки. Записи и напоминания сохраняются."
            )
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Установить") { _, _ ->
                try {
                    verify(file)
                    activity.startActivity(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(
                                FileProvider.getUriForFile(
                                    activity,
                                    "${activity.packageName}.files",
                                    file,
                                ),
                                "application/vnd.android.package-archive",
                            )
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                } catch (e: Exception) {
                    activity.toast(e.message ?: "Установка недоступна")
                }
            }
            .show()
    }
}
