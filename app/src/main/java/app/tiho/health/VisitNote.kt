package app.tiho.health

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.widget.doAfterTextChanged
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * A visit source has its own private draft. No provider, date or visit is picked from its contents.
 */
internal class VisitNote(private val a: MainActivity) {
    private val prefs by lazy { a.getSharedPreferences("visitDraft", Context.MODE_PRIVATE) }
    private val voice by lazy { VoiceDraft(a, "visit") }
    private val audio
        get() = File(a.filesDir, "visit-voice.m4a")

    private val photo
        get() = File(a.filesDir, "visit-photo.jpg")

    private var dialog: DialoguePage? = null
    private var wasRecording = false
    private var saving = false
    private val picker =
        a.registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) readPhoto(uri)
        }

    val visible
        get() = dialog?.isShowing == true

    val hasDraft
        get() = note.isNotBlank() || step.isNotBlank() || photo.isFile || audio.isFile

    private val note
        get() = prefs.getString("text", null).orEmpty()

    private val step
        get() = prefs.getString("step", null).orEmpty()

    private fun readPhoto(uri: Uri) {
        a.runJob("Открываем фото…") {
            withContext(Dispatchers.IO) {
                val temp = File.createTempFile("visit-", ".jpg", a.cacheDir)
                try {
                    val decoder = ImageDecoder.createSource(a.contentResolver, uri)
                    val image =
                        ImageDecoder.decodeBitmap(decoder) { d, info, _ ->
                            val size = info.size
                            val scale = minOf(1f, 1800f / maxOf(size.width, size.height))
                            d.setTargetSize(
                                maxOf(1, (size.width * scale).toInt()),
                                maxOf(1, (size.height * scale).toInt()),
                            )
                            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    try {
                        temp.outputStream().use {
                            check(image.compress(Bitmap.CompressFormat.JPEG, 85, it))
                        }
                    } finally {
                        image.recycle()
                    }
                    check(temp.renameTo(photo))
                } finally {
                    temp.delete()
                }
            }
            if (visible) show() else a.refresh()
        }
    }

    fun clear() {
        voice.clear()
        audio.delete()
        photo.delete()
        prefs.edit { clear() }
    }

    fun pause() {
        if (voice.recorder != null) {
            voice.stop(true)
            wasRecording = true
        }
    }

    fun resume() {
        if (!wasRecording) return
        wasRecording = false
        if (visible) show()
    }

    fun destroy() {
        pause()
        dialog?.dismiss()
        dialog = null
    }

    private fun close() {
        dialog?.dismiss()
        dialog = null
    }

    private fun record(page: DialoguePage) {
        a.askPermission(
            Manifest.permission.RECORD_AUDIO,
            denied = { a.toast("Микрофон выключен. Можно продолжить текстом.") },
        ) {
            if (!visible || dialog !== page || voice.recorder != null) return@askPermission
            fun stop(keep: Boolean) {
                voice.stop(keep)
                if (visible) show()
            }
            try {
                voice.start(
                    audio,
                    if (audio.isFile) VoiceDraft.Take.APPEND else VoiceDraft.Take.NEW,
                ) {
                    stop(true)
                }
                page.recording(voice, "Идёт запись", { stop(true) }, titleBar = "После визита") {
                    stop(false)
                }
            } catch (_: Exception) {
                voice.stop(false)
                a.toast(
                    "Запись недоступна или достигнут предел в 10 минут. Текст и прежний звук сохранены."
                )
            }
        }
    }

    fun show() {
        if (a.isFinishing || a.isDestroyed || voice.recorder != null) return
        val page =
            dialog
                ?: DialoguePage(a) {
                        if (voice.recorder != null) voice.stop(true)
                        dialog = null
                        if (!a.isFinishing && !a.isDestroyed && !saving) a.refresh()
                    }
                    .also { dialog = it }
        with(a) {
            val left = column()
            val right = column()
            left.addView(
                text("Сохраните точные слова или оставьте голосовую заметку.", 16f, Paper.muted)
            )
            val box = input(left, "Что было сказано?", note, true)
            box.doAfterTextChanged { prefs.edit { putString("text", it.toString()) } }
            if (audio.isFile) {
                left.addView(
                    action(
                        "Прослушать · " + VoiceDraft.stamp(VoiceDraft.duration(audio)),
                        R.drawable.ic_play,
                        false,
                    ) {
                        listen(audio)
                    }
                )
            }
            val controls = ButtonLine(a)
            controls.addView(
                inkButton(
                    button(if (audio.isFile) "Продолжить" else "Записать голос") { record(page) },
                    R.drawable.ic_talk,
                )
            )
            if (audio.isFile)
                controls.addView(
                    action("Убрать звук", arrow = false) { remove(audio, "Убрать аудиозапись?") }
                )
            left.addView(controls)
            if (audio.isFile)
                left.addView(
                    action("Расшифровать голос в OpenAI") {
                        consent(
                            "В OpenAI уйдёт вся аудиозапись этого визита. Без текста и других записей."
                        ) { key, _ ->
                            runJob("Распознаём голос…", cancellable = true) {
                                val answer =
                                    withContext(Dispatchers.IO) { Cloud.transcribe(key, audio) }
                                if (dialog === page && visible) review(box, answer, false)
                            }
                        }
                    }
                )
            if (photo.isFile) {
                val preview =
                    ImageView(a).apply {
                        setImageBitmap(
                            BitmapFactory.decodeFile(
                                photo.path,
                                BitmapFactory.Options().apply { inSampleSize = 3 },
                            )
                        )
                        adjustViewBounds = true
                        maxHeight = dp(140)
                        contentDescription = "Фото инструкции из черновика"
                    }
                left.addView(preview, LinearLayout.LayoutParams(-1, -2))
                left.addView(
                    action("Убрать фото", arrow = false) {
                        remove(photo, "Убрать фото инструкции?")
                    }
                )
            } else
                left.addView(
                    action("Прикрепить фото инструкции", R.drawable.ic_camera) {
                        picker.launch("image/*")
                    }
                )

            rule(right)
            right.addView(heading("Что дальше?", 24f))
            val next =
                input(right, "Чего ждёте · по желанию", step, true).apply {
                    minLines = 2
                    hint = "Например, ответа из лаборатории"
                }
            next.doAfterTextChanged { prefs.edit { putString("step", it.toString()) } }
            right.addView(
                text(
                    "Если заполнить, появится ожидание со ссылкой на эту запись. Без срока и напоминания.",
                    14f,
                    Paper.muted,
                )
            )
            right.addView(
                action("Подготовить черновик в OpenAI") {
                    val content = box.text.toString()
                    consent(
                        "Только этот текст и фото, если выберете. Без аудио и других записей.\n\n$content",
                        photo.isFile,
                    ) { key, include ->
                        if (content.isBlank() && !include) {
                            toast("Добавьте текст или выберите фото")
                            return@consent
                        }
                        runJob("Готовим черновик…", cancellable = true) {
                            val words =
                                withContext(Dispatchers.IO) {
                                    Cloud.draft(key, content, if (include) photo else null)
                                }
                            if (dialog === page && visible) review(box, words, true)
                        }
                    }
                }
            )
            right.addView(
                action("Очистить черновик", arrow = false) {
                    if (hasDraft)
                        AlertDialog.Builder(a)
                            .setTitle("Убрать текст и вложения из черновика?")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Очистить") { _, _ ->
                                clear()
                                close()
                            }
                            .show()
                    else close()
                }
            )
            val footer =
                button("Сохранить", true) {
                    if (!visible || saving || voice.recorder != null) return@button
                    if (note.isBlank() && !photo.isFile && !audio.isFile) {
                        toast("Добавьте текст, голос или фото")
                        return@button
                    }
                    save()
                }
            page.display(
                "После визита",
                AdaptiveColumns(a, left, right, divided = true),
                footer = footer,
            )
        }
    }

    private fun review(box: EditText, words: String, summary: Boolean) =
        with(a) {
            val form = column().apply { setPadding(dp(20), dp(6), dp(20), dp(12)) }
            form.addView(
                text("Сверьте текст с оригиналом. Распознавание может ошибаться.", 15f, Paper.muted)
            )
            val edit = input(form, "Проверить текст", words, true)
            form.addView(action("Прочитать вслух") { speakAnswer(edit.text.toString()) })
            AlertDialog.Builder(a)
                .setTitle(if (summary) "Черновик" else "Расшифровка")
                .setView(ScrollView(a).apply { addView(form) })
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Добавить к заметке") { _, _ ->
                    val addition = edit.text.toString().trim()
                    if (addition.isNotEmpty()) {
                        if (box.text.isNotBlank()) box.append("\n\n")
                        if (summary) box.append("Проверенное дополнение\n")
                        box.append(addition)
                    }
                }
                .setOnDismissListener { a.stopSpeech() }
                .show()
        }

    private fun remove(file: File, question: String) {
        AlertDialog.Builder(a)
            .setTitle(question)
            .setMessage("Остальной черновик останется на телефоне.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Убрать") { _, _ ->
                file.delete()
                show()
            }
            .show()
    }

    private fun save() {
        val text = note
        val waiting = step
        val source =
            JSONObject()
                .put("kind", "source")
                .put("title", "Источник после визита")
                .put("note", text)
                .put("source", "Запись после визита")
        val files = File(a.filesDir, "sources").apply { mkdirs() }
        val attachments = listOf("photo" to photo, "audio" to audio).filter { it.second.isFile }
        val token =
            prefs.getString("id", null)
                ?: UUID.randomUUID().toString().also { prefs.edit { putString("id", it) } }
        saving = true
        try {
            for ((key, file) in attachments) {
                val target = File(files, "$token.${file.extension}")
                if (!target.exists()) file.copyTo(target)
                source.put(key, target.name)
            }
            val rows = a.store.saveVisitSource(token, source, waiting.trim())
            clear()
            close()
            a.offerUndo(
                if (rows.size == 1) "Сохранено · после визита" else "Сохранено · запись и ожидание"
            ) {
                // Restore media before the orphan sweep. Never overwrite a newer draft on undo.
                val restore = !hasDraft
                var removed = false
                try {
                    if (restore) {
                        for ((key, file) in attachments) File(files, source.getString(key))
                            .copyTo(file)
                    }
                    removed = a.store.undoCapture(rows)
                    if (removed && restore) {
                        prefs.edit {
                            putString("text", text)
                            putString("step", waiting)
                        }
                    }
                    removed
                } finally {
                    if (restore && !removed) attachments.forEach { it.second.delete() }
                }
            }
        } catch (_: Exception) {
            a.store.purgeUnusedMedia()
            a.toast("Не удалось сохранить. Черновик остался на телефоне.")
        } finally {
            saving = false
        }
    }
}
