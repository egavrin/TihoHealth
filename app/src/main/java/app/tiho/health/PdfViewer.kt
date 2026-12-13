package app.tiho.health

import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.view.doOnDetach
import androidx.core.view.doOnLayout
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
    private val back = arrow("‹", a.getString(R.string.ui_previous_page), -1)
    private val next = arrow("›", a.getString(R.string.ui_next_page), 1)
    private val number =
        a.button("") { if (count > 1) jump() }
            .apply {
                setPadding(a.dp(4), 0, a.dp(4), 0)
                stateListAnimator = null
            }
    private lateinit var dialog: android.app.Dialog
    private val info = a.text("", 13f, Paper.muted).apply { gravity = Gravity.CENTER }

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
            image.setBackgroundColor(Paper.sand)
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
            dialog = reader(words("Оригинал · PDF","Original · PDF"),panel)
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
        val field = a.input(form, a.getString(R.string.ui_enter_a_number_from_1_to, count), current.toString())
        field.inputType = InputType.TYPE_CLASS_NUMBER
        field.imeOptions = EditorInfo.IME_ACTION_GO
        field.isSingleLine = true
        field.selectAll()
        val errorText =
            a.text("", 14f, Paper.error).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                visibility = View.GONE
            }
        form.addView(errorText)
        field.doAfterTextChanged { errorText.visibility = View.GONE }
        val picker =
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.ui_go_to_page))
                .setView(form)
                .setPositiveButton(a.getString(R.string.ui_go), null)
                .setNegativeButton(a.getString(R.string.ui_cancel), null)
                .show()
        val go = picker.getButton(AlertDialog.BUTTON_POSITIVE)
        go.setOnClickListener {
            val target = field.text.toString().toIntOrNull()
            if (target == null || target !in 1..count) {
                errorText.text = a.getString(R.string.ui_enter_a_number_from_1_to_2, count)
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
        info.text = a.getString(R.string.ui_opening_page)
        job =
            a.lifecycleScope.launch {
                var target: File? = null
                try {
                    val jpeg = File.createTempFile("page-", ".jpg", a.cacheDir)
                    target = jpeg
                    val meta = PdfFiles.read(a, file, page - 1, jpeg)
                    val bitmap =
                        withContext(Dispatchers.Default) { BitmapFactory.decodeFile(jpeg.path) }
                            ?: error(a.getString(R.string.ui_could_not_read_this_page))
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
                        if (count == 1) a.getString(R.string.ui_tap_the_page_to_zoom)
                        else a.getString(R.string.ui_swipe_sideways_tap_the_number_to)
                    number.text = a.getString(R.string.pdf_page, page, count)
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
                            a.getString(R.string.ui_could_not_open_this_pdf_check)
                        else a.getString(R.string.ui_could_not_open_page_1_s, page,current)
                    if (current == 0) image.visibility = View.GONE
                } finally {
                    target?.delete()
                }
            }
    }
}

/** Only the expanded source column lays this out. Reuse the viewer's isolated PDF reader. */
internal fun MainActivity.pageThumbnail(file: File, page: Int, count: Int, enlarge: () -> Unit) =
    ImageView(this).apply {
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        adjustViewBounds = true
        maxHeight = dp(392)
        minimumHeight = dp(96)
        setPadding(dp(6), dp(6), dp(6), dp(6))
        background = surface(Paper.sand, 6, Paper.line)
        doOnLayout {
            val loading = lifecycleScope.launch {
                var temp: File? = null
                try {
                    val target = File.createTempFile("page-", ".jpg", cacheDir)
                    temp = target
                    PdfFiles.read(this@pageThumbnail, file, page - 1, target)
                    val preview = withContext(Dispatchers.IO) {
                        BitmapFactory.decodeFile(
                            target.path, BitmapFactory.Options().apply { inSampleSize = 2 }
                        )
                    } ?: error("Missing thumbnail")
                    if (!isAttachedToWindow) return@launch
                    setImageBitmap(preview)
                    contentDescription = words(
                        "Увеличить оригинал · стр. $page" + if (count>0) " из $count" else "",
                        "Enlarge original · page $page" + if (count>0) " of $count" else "",
                    )
                    isFocusable = true
                    setOnClickListener { enlarge() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The quote and its explicit original link remain available.
                    visibility = View.GONE
                } finally {
                    temp?.delete()
                }
            }
            doOnDetach {
                loading.cancel()
                setImageDrawable(null)
            }
        }
    }
