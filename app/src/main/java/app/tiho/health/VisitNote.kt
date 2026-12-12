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
        a.runJob(a.getString(R.string.ui_opening_photo_2)) {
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
            denied = { a.toast(a.getString(R.string.ui_microphone_off_you_can_continue_typing)) },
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
                page.recording(voice, a.getString(R.string.ui_recording), { stop(true) }, titleBar = a.getString(R.string.ui_after_a_visit)) {
                    stop(false)
                }
            } catch (_: Exception) {
                voice.stop(false)
                a.toast(
                    a.getString(R.string.ui_recording_unavailable_or_at_the_10)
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
                text(a.getString(R.string.ui_keep_the_exact_words_or_record), 16f, Paper.muted)
            )
            val box = input(left, a.getString(R.string.ui_what_was_said), note, true)
            box.doAfterTextChanged { prefs.edit { putString("text", it.toString()) } }
            if (audio.isFile) {
                left.addView(
                    action(
                        a.getString(R.string.ui_play) + VoiceDraft.stamp(VoiceDraft.duration(audio)),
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
                    button(if (audio.isFile) a.getString(R.string.ui_continue) else a.getString(R.string.ui_record_voice_note)) { record(page) },
                    R.drawable.ic_talk,
                )
            )
            if (audio.isFile)
                controls.addView(
                    action(a.getString(R.string.ui_remove_audio_2), arrow = false) { remove(audio, a.getString(R.string.ui_remove_recording)) }
                )
            left.addView(controls)
            if (audio.isFile)
                left.addView(
                    action(a.getString(R.string.ui_transcribe_with_openai_2)) {
                        consent(
                            a.getString(R.string.ui_only_this_visit_recording_will_go)
                        ) { key, _ ->
                            runJob(a.getString(R.string.ui_transcribing), cancellable = true) {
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
                        contentDescription = a.getString(R.string.ui_photo_of_instructions_in_draft)
                    }
                left.addView(preview, LinearLayout.LayoutParams(-1, -2))
                left.addView(
                    action(a.getString(R.string.ui_remove_photo), arrow = false) {
                        remove(photo, a.getString(R.string.ui_remove_the_photo_of_instructions))
                    }
                )
            } else
                left.addView(
                    action(a.getString(R.string.ui_attach_a_photo_of_instructions), R.drawable.ic_camera) {
                        picker.launch("image/*")
                    }
                )

            rule(right)
            right.addView(heading(a.getString(R.string.ui_what_s_next), 24f))
            val next =
                input(right, a.getString(R.string.ui_waiting_for_optional), step, true).apply {
                    minLines = 2
                    hint = a.getString(R.string.ui_for_example_a_reply_from_the)
                }
            next.doAfterTextChanged { prefs.edit { putString("step", it.toString()) } }
            right.addView(
                text(
                    a.getString(R.string.ui_this_creates_a_waiting_item_linked),
                    14f,
                    Paper.muted,
                )
            )
            right.addView(
                action(a.getString(R.string.ui_draft_with_openai)) {
                    val content = box.text.toString()
                    consent(
                        a.getString(R.string.ui_only_this_text_and_any_photo, content),
                        photo.isFile,
                    ) { key, include ->
                        if (content.isBlank() && !include) {
                            toast(a.getString(R.string.ui_add_text_or_select_a_photo))
                            return@consent
                        }
                        runJob(a.getString(R.string.ui_preparing_a_draft), cancellable = true) {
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
                action(a.getString(R.string.ui_clear_draft), arrow = false) {
                    if (hasDraft)
                        AlertDialog.Builder(a)
                            .setTitle(a.getString(R.string.ui_remove_the_draft_text_and_attachments))
                            .setNegativeButton(a.getString(R.string.ui_cancel), null)
                            .setPositiveButton(a.getString(R.string.ui_clear)) { _, _ ->
                                clear()
                                close()
                            }
                            .show()
                    else close()
                }
            )
            val footer =
                button(a.getString(R.string.ui_save), true) {
                    if (!visible || saving || voice.recorder != null) return@button
                    if (note.isBlank() && !photo.isFile && !audio.isFile) {
                        toast(a.getString(R.string.ui_add_text_voice_or_a_photo))
                        return@button
                    }
                    save()
                }
            page.display(
                a.getString(R.string.ui_after_a_visit),
                AdaptiveColumns(a, left, right, divided = true),
                footer = footer,
            )
        }
    }

    private fun review(box: EditText, words: String, summary: Boolean) =
        with(a) {
            val form = column().apply { setPadding(dp(20), dp(6), dp(20), dp(12)) }
            form.addView(
                text(a.getString(R.string.ui_check_against_the_original_transcription_can), 15f, Paper.muted)
            )
            val edit = input(form, a.getString(R.string.ui_review_text), words, true)
            form.addView(action(a.getString(R.string.ui_read_aloud)) { speakAnswer(edit.text.toString()) })
            AlertDialog.Builder(a)
                .setTitle(if (summary) a.getString(R.string.ui_draft) else a.getString(R.string.ui_transcript))
                .setView(ScrollView(a).apply { addView(form) })
                .setNegativeButton(a.getString(R.string.ui_cancel), null)
                .setPositiveButton(a.getString(R.string.ui_add_to_note)) { _, _ ->
                    val addition = edit.text.toString().trim()
                    if (addition.isNotEmpty()) {
                        if (box.text.isNotBlank()) box.append("\n\n")
                        if (summary) box.append(a.getString(R.string.ui_reviewed_addition_n))
                        box.append(addition)
                    }
                }
                .setOnDismissListener { a.stopSpeech() }
                .show()
        }

    private fun remove(file: File, question: String) {
        AlertDialog.Builder(a)
            .setTitle(question)
            .setMessage(a.getString(R.string.ui_the_rest_of_the_draft_stays))
            .setNegativeButton(a.getString(R.string.ui_cancel), null)
            .setPositiveButton(a.getString(R.string.ui_remove)) { _, _ ->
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
                .put("title", a.getString(R.string.ui_original_after_the_visit))
                .put("note", text)
                .put("source", a.getString(R.string.ui_after_visit_note))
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
                if (rows.size == 1) a.getString(R.string.ui_after_visit_note_saved) else a.getString(R.string.ui_entry_and_waiting_item_saved)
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
            a.toast(a.getString(R.string.ui_could_not_save_your_draft_is))
        } finally {
            saving = false
        }
    }
}
