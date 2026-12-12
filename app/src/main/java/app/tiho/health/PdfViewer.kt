package app.tiho.health

import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import java.io.File
import kotlinx.coroutines.*

/** Keep navigation within thumb reach while displaying the whole page, including after a fold. */
internal class PdfViewer(private val a: MainActivity, private val file: File) {
    private var count = 0
    private var current = 0
    private var shown: Bitmap? = null
    private var job: Job? = null
    private val image = PagePicture(a)
    private val controls = a.row()
    private val back = arrow("‹", "Предыдущая страница", -1)
    private val next = arrow("›", "Следующая страница", 1)
    private val number =
        a.button("") { if (count > 1) jump() }
            .apply {
                setPadding(a.dp(4), 0, a.dp(4), 0)
                stateListAnimator = null
            }
    private lateinit var dialog: AlertDialog
    private val info = a.text("", 13f, Color.rgb(70, 98, 90)).apply { gravity = Gravity.CENTER }

    private fun arrow(label: String, hint: String, delta: Int) =
        a.button(label) { load(current + delta) }
            .apply {
                contentDescription = hint
                textSize = 24f
                minWidth = 0
                setPadding(0, 0, 0, 0)
            }

    fun show(first: Int) =
        with(a) {
            val panel = column().apply { setPadding(dp(14), dp(10), dp(14), dp(6)) }
            image.adjustViewBounds = false
            image.onPageSwipe = { delta -> if (count > 1) load(current + delta) }
            image.setBackgroundColor(Color.rgb(240, 243, 238))
            panel.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
            panel.addView(info)
            controls.addView(back, LinearLayout.LayoutParams(dp(50), dp(48)))
            controls.addView(
                number,
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(8)
                    marginEnd = dp(8)
                },
            )
            controls.addView(next, LinearLayout.LayoutParams(dp(50), dp(48)))
            controls.visibility = View.INVISIBLE
            panel.addView(controls)
            dialog =
                AlertDialog.Builder(a)
                    .setTitle("Оригинал · PDF")
                    .setView(panel)
                    .setNegativeButton("Закрыть", null)
                    .create()
            dialog.setOnDismissListener {
                job?.cancel()
                image.setImageDrawable(null)
                shown?.recycle()
                shown = null
            }
            dialog.show()
            dialog.window?.setLayout(-1, -1)
            load(first.coerceAtLeast(1))
        }

    private fun jump() {
        val form = a.column().apply { setPadding(a.dp(22), 0, a.dp(22), 0) }
        val field = a.input(form, "Номер от 1 до $count", current.toString())
        field.inputType = InputType.TYPE_CLASS_NUMBER
        field.imeOptions = EditorInfo.IME_ACTION_GO
        field.isSingleLine = true
        field.selectAll()
        val errorText =
            a.text("", 14f, Color.rgb(141, 52, 36)).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                visibility = View.GONE
            }
        form.addView(errorText)
        field.doAfterTextChanged { errorText.visibility = View.GONE }
        val picker =
            AlertDialog.Builder(a)
                .setTitle("Перейти к странице")
                .setView(form)
                .setPositiveButton("Перейти", null)
                .setNegativeButton("Отмена", null)
                .show()
        val go = picker.getButton(AlertDialog.BUTTON_POSITIVE)
        go.setOnClickListener {
            val target = field.text.toString().toIntOrNull()
            if (target == null || target !in 1..count) {
                errorText.text = "Введите число от 1 до $count"
                errorText.visibility = View.VISIBLE
            } else {
                picker.dismiss()
                load(target)
            }
        }
        field.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) {
                go.performClick()
                true
            } else false
        }
        field.requestFocus()
        field.post { field.windowInsetsController?.show(android.view.WindowInsets.Type.ime()) }
    }

    private fun load(page: Int) {
        if (page == current || page < 1 || (count > 0 && page > count) || job?.isActive == true)
            return
        info.text = "Открываем страницу…"
        job =
            a.lifecycleScope.launch {
                var target: File? = null
                try {
                    val jpeg = File.createTempFile("page-", ".jpg", a.cacheDir)
                    target = jpeg
                    val meta = PdfFiles.read(a, file, page - 1, jpeg)
                    val bitmap =
                        withContext(Dispatchers.Default) { BitmapFactory.decodeFile(jpeg.path) }
                            ?: error("Страница не читается")
                    if (!dialog.isShowing) {
                        bitmap.recycle()
                        return@launch
                    }
                    current = page
                    count = meta.count
                    image.reset()
                    image.setImageBitmap(bitmap)
                    shown?.recycle()
                    shown = bitmap
                    info.text =
                        if (count == 1) "Коснитесь страницы, чтобы увеличить."
                        else "Листайте вбок. Нажмите номер для перехода."
                    number.text = "Страница $page из $count"
                    number.isEnabled = count > 1
                    back.isEnabled = page > 1
                    next.isEnabled = page < count
                    back.alpha = if (back.isEnabled) 1f else .35f
                    next.alpha = if (next.isEnabled) 1f else .35f
                    controls.visibility = View.VISIBLE
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    info.text =
                        if (current == 0)
                            "Не удалось открыть PDF. Проверьте файл или пароль. Оригинал сохранён."
                        else "Не удалось прочитать страницу $page. Открыта страница $current."
                    if (current == 0) image.visibility = View.GONE
                } finally {
                    target?.delete()
                }
            }
    }
}
