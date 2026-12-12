package app.tiho.health

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.*
import android.text.InputType
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.isEmpty
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.*
import java.util.zip.*
import kotlinx.coroutines.*
import org.json.*

class MainActivity : ComponentActivity() {
    lateinit var store: Store
    private lateinit var body: LinearLayout
    val labs = Labs(this)
    internal val documentState by viewModels<DocumentState>()
    internal val inbox = DocumentInbox(this)
    internal val history = CareHistory(this)
    internal val links = CareLinks(this)
    internal val priorities by lazy { Focus(this) }
    internal val assistant = CompanionDesk(this)
    private val visitNote = VisitNote(this)

    internal fun stopSpeech() {
        tts?.stop()
    }

    fun speakAnswer(value: String) {
        val engine = tts
        if (
            engine == null ||
                engine.setLanguage(resources.configuration.locales[0]) < 0 ||
                engine.speak(
                    value.take(3900),
                    android.speech.tts.TextToSpeech.QUEUE_FLUSH,
                    null,
                    "assistant",
                ) == android.speech.tts.TextToSpeech.ERROR
        )
            toast(getString(R.string.ui_check_the_voice_in_android_s))
    }

    fun refresh() = render()

    fun withKey(action: (String) -> Unit) {
        val key = Vault(this).read()
        if (key != null) action(key) else aiSettings { Vault(this).read()?.let(action) }
    }

    private var page = 0
    internal fun finishWelcome() {
        if (!prefs.getBoolean("welcomeSeen", false)) prefs.edit().putBoolean("welcomeSeen", true).apply()
    }
    private val welcoming get() = !prefs.getBoolean("welcomeSeen", false)

    private val ink = Paper.ink
    private val muted = Paper.muted
    private val cream = Paper.page
    private val teal = Paper.pine
    private val pale = Paper.faint
    private var dock: JournalDock? = null
    private var pageScroll: ScrollView? = null
    private var previousPage = -1
    private val offsets = IntArray(4)
    internal val timelinePosition = TimelinePosition()
    private val upToToday =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                page = 0
                render()
            }
        }

    private var progress: TextView? = null
    private var copying = false
    internal fun importing(value: Boolean) {
        copying = value
        progress?.isVisible = value
    }

    internal fun updateDock() = dock?.update()

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var tts: android.speech.tts.TextToSpeech? = null
    private val exportFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri
            ->
            uri?.let {
                runCatching {
                        contentResolver.openOutputStream(it).use { output ->
                            ZipOutputStream(output).use { zip ->
                                zip.putNextEntry(ZipEntry("records.json"))
                                zip.write(store.data.toString(2).toByteArray())
                                zip.closeEntry()
                                File(filesDir, "sources")
                                    .listFiles()
                                    ?.filter { f ->
                                        store.records().any { r ->
                                            r.optString("photo") == f.name ||
                                                r.optString("audio") == f.name
                                        }
                                    }
                                    ?.forEach { f ->
                                        zip.putNextEntry(ZipEntry("sources/${f.name}"))
                                        f.inputStream().use { input -> input.copyTo(zip) }
                                        zip.closeEntry()
                                    }
                            }
                        }
                        toast(getString(R.string.ui_export_saved_without_the_ai_key))
                    }
                    .onFailure { toast(getString(R.string.ui_export_was_not_saved)) }
            }
        }
    private var permissionAction: (() -> Unit)? = null
    private var permissionDenied: (() -> Unit)? = null
    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            val action = if (ok) permissionAction else permissionDenied
            permissionAction = null
            permissionDenied = null
            if (action != null) action()
            else if (!ok) toast(getString(R.string.ui_access_denied_you_can_still_enter))
        }
    val healthPermission =
        registerForActivityResult(
            androidx.health.connect.client.PermissionController
                .createRequestPermissionResultContract()
        ) { granted ->
            if (granted.containsAll(HealthImport.permissions)) importHealth()
            else toast(getString(R.string.ui_some_permissions_are_missing_you_can))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = savedInstanceState?.getInt("page") ?: 0
        onBackPressedDispatcher.addCallback(this, upToToday)
        if (savedInstanceState != null) {
            timelinePosition.restore(savedInstanceState)
            savedInstanceState.getIntArray("offsets")?.copyInto(offsets)
        }
        // Undo belongs to the live receipt. A killed process cannot offer it again.
        assistant.discardUndoAudio()
        store = Store.shared(this)
        if (!prefs.contains("welcomeSeen")) {
            val pkg = packageManager.getPackageInfo(packageName, 0)
            if (pkg.firstInstallTime != pkg.lastUpdateTime || store.records().isNotEmpty() || Vault(this).read() != null)
                finishWelcome()
        }
        if (savedInstanceState == null) {
            Reminders.resume(this, store)
            DocumentQueue.reconcile(this)
            inbox.recover()
        }
        store.purgeUnusedMedia()
        val lightBars =
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        tts = android.speech.tts.TextToSpeech(this) {}
        render()
        window.insetsController?.setSystemBarsAppearance(lightBars, lightBars)
        if (savedInstanceState == null) handleEntry(intent, initialCaller)
        else documentState.restore(this)
        if (savedInstanceState?.getBoolean("deskOpen") == true) assistant.restore()
        if (savedInstanceState?.getBoolean("visitOpen") == true) visitNote.show()
        if (intent.action == "android.intent.action.VIEW_PERMISSION_USAGE")
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.ui_health_connect_privacy))
                .setMessage(
                    getString(R.string.ui_with_your_permission_tiho_reads_sleep)
                )
                .setPositiveButton(getString(R.string.ui_got_it), null)
                .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        assistant.pauseRecording()
        visitNote.pause()
        handleEntry(intent, currentCaller, returning = true)
    }

    private fun handleEntry(incoming: Intent, sender: ComponentCaller, returning: Boolean = false) {
        when (incoming.action) {
            "app.tiho.health.WEEK" -> Insights.show(this, 7)
            Reminders.OPEN_VISIT -> {
                val id = incoming.getStringExtra("id")
                val visit =
                    store.records().find { Reminders.supported(it) && it.optString("id") == id }
                if (visit != null) detail(visit) else toast(getString(R.string.ui_entry_is_no_longer_available))
                setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
            }
            Intent.ACTION_SEND,
            Intent.ACTION_SEND_MULTIPLE -> {
                if (!returning) {
                    page = 2
                    render()
                }
                inbox.receive(incoming, sender)
                setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
            }
        }
    }

    private var playback: AlertDialog? = null

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page", page)
        rememberPosition()
        outState.putIntArray("offsets", offsets)
        timelinePosition.save(outState)
        outState.putBoolean("deskOpen", assistant.isOpen())
        outState.putBoolean("visitOpen", visitNote.visible)
        super.onSaveInstanceState(outState)
    }

    private var renderedZone = ZoneId.systemDefault()
    private var renderedDay = LocalDate.now()

    override fun onResume() {
        super.onResume()
        if (renderedZone != ZoneId.systemDefault() || renderedDay != LocalDate.now()) render()
        assistant.resumeRecordingDraft()
        visitNote.resume()
        documentState.batch?.let { labs.received(it) }
    }

    override fun onStop() {
        assistant.pauseRecording()
        visitNote.pause()
        playback?.dismiss()
        tts?.stop()
        super.onStop()
    }

    internal fun listen(file: File) {
        playback?.dismiss()
        val player = MediaPlayer()
        val dialog =
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.ui_voice_note))
                .setMessage(getString(R.string.ui_playing_on_this_device))
                .setPositiveButton(getString(R.string.ui_stop), null)
                .create()
        playback = dialog
        dialog.setOnDismissListener {
            player.release()
            if (playback === dialog) playback = null
        }
        dialog.show()
        player.setOnCompletionListener { dialog.dismiss() }
        player.setOnErrorListener { _, _, _ ->
            dialog.dismiss()
            toast(getString(R.string.ui_could_not_play_the_recording))
            true
        }
        player.setOnPreparedListener { if (dialog.isShowing) it.start() }
        runCatching {
                player.setDataSource(file.absolutePath)
                player.prepareAsync()
            }
            .onFailure {
                dialog.dismiss()
                toast(getString(R.string.ui_recording_unavailable))
            }
    }

    override fun onDestroy() {
        visitNote.destroy()
        assistant.destroy()
        tts?.shutdown()
        super.onDestroy()
    }

    fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    internal fun bg(color: Int, radius: Int = 24) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    internal fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    internal fun row() =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    internal fun text(value: String, size: Float = 16f, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface =
                if (bold && size >= 20f) Paper.serif
                else Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, dp(3), 0, dp(3))
        }

    internal fun button(label: String, solid: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            minWidth = 0
            minimumWidth = 0
            letterSpacing = 0f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (solid) Color.WHITE else teal)
            stateListAnimator = null
            background = surface(if (solid) teal else pale, 16)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minHeight = dp(48)
            setOnClickListener { action() }
            layoutParams =
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(8)
                    bottomMargin = dp(4)
                }
        }

    internal fun card(
        parent: LinearLayout,
        color: Int = Color.WHITE,
        build: LinearLayout.() -> Unit,
    ): LinearLayout {
        val c =
            column().apply {
                background = bg(color)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            }
        parent.addView(c)
        c.build()
        return c
    }

    fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    }

    fun runJob(message: String, cancellable: Boolean = false, job: suspend () -> Unit) {
        val dialog = AlertDialog.Builder(this).setMessage(message).setCancelable(false).create()
        var task: Job? = null
        if (cancellable)
            dialog.setButton(AlertDialog.BUTTON_NEGATIVE, getString(R.string.ui_cancel)) { _, _ -> task?.cancel() }
        dialog.show()
        task =
            lifecycleScope.launch {
                try {
                    job()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiFailure) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(getString(R.string.ui_request_failed))
                        .setMessage(e.message)
                        .setPositiveButton(getString(R.string.ui_got_it), null)
                        .show()
                } catch (e: Exception) {
                    if (
                        e is java.net.UnknownHostException ||
                            e is java.net.SocketException ||
                            e is java.net.SocketTimeoutException ||
                            e is javax.net.ssl.SSLException
                    ) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle(getString(R.string.ui_request_failed))
                            .setMessage(
                                if (e is java.net.SocketTimeoutException)
                                    getString(R.string.ui_no_answer_in_time_there_will)
                                else
                                    getString(R.string.ui_check_your_internet_connection_and_try)
                            )
                            .setPositiveButton(getString(R.string.ui_got_it), null)
                            .show()
                    } else toast(e.message ?: getString(R.string.ui_could_not_complete_this_action))
                } finally {
                    dialog.dismiss()
                }
            }
    }

    internal fun askPermission(name: String, denied: (() -> Unit)? = null, action: () -> Unit) {
        if (checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED) action()
        else {
            permissionAction = action
            permissionDenied = denied
            permission.launch(name)
        }
    }

    internal fun dateLabel(date: String) =
        runCatching {
                val day = LocalDate.parse(date)
                val pattern = when {
                    russian -> if (day.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy"
                    else -> if (day.year == LocalDate.now().year) "MMMM d" else "MMMM d, yyyy"
                }
                day.format(DateTimeFormatter.ofPattern(pattern, resources.configuration.locales[0]))
            }
            .getOrDefault(date)

    internal fun kindLabel(kind: String) =
        mapOf(
            "mood" to getString(R.string.ui_well_being),
            "journal" to getString(R.string.ui_journal),
            "sleep" to getString(R.string.ui_sleep),
            "steps" to getString(R.string.ui_steps),
            "activity" to getString(R.string.ui_movement),
            "meal" to getString(R.string.ui_food),
            "routine" to getString(R.string.ui_routine),
            "visit" to getString(R.string.ui_appointment),
            "source" to getString(R.string.ui_visit_notes),
            "task" to getString(R.string.ui_next_step),
            "result" to getString(R.string.ui_result),
            "practice" to getString(R.string.ui_practice),
            "stress" to getString(R.string.ui_stress),
            "energy" to getString(R.string.ui_energy),
            "lab" to getString(R.string.ui_test_result),
            "labSource" to getString(R.string.ui_document),
        )[kind] ?: kind

    internal fun visibleNote(r: JSONObject) =
        if (r.optString("id").startsWith("hc-"))
            r.optString("note").substringBefore(" Исходная запись:")
        else r.optString("note")

    internal fun stateLabel(state: String) =
        when (state) {
            "waiting" -> getString(R.string.ui_waiting_no_deadline)
            "done" -> getString(R.string.ui_done)
            else -> getString(R.string.ui_planned)
        }

    internal fun enabled(domain: String) = prefs.getBoolean(domain, true)

    internal fun domain(r: JSONObject) =
        if (
            r.optBoolean("careBrief") ||
                r.optBoolean("careQuestion") ||
                r.optBoolean("documentNote")
        )
            "care"
        else
            when (r.optString("kind")) {
                "mood",
                "journal",
                "energy",
                "stress",
                "practice" -> "mind"
                "sleep",
                "steps",
                "activity" -> "movement"
                "meal",
                "routine" -> "food"
                else -> "care"
            }

    private data class Receipt(val label: String, val discard: () -> Unit, val undo: () -> Boolean)

    private var receipt: Receipt? = null

    internal fun offerUndo(label: String, discard: () -> Unit = {}, undo: () -> Boolean) {
        forgetReceipt()
        receipt = Receipt(label, discard, undo)
        render()
    }

    internal fun forgetReceipt() {
        receipt?.discard?.invoke()
        receipt = null
    }

    internal fun currentReceipt() = receipt?.let { receiptBar(it) }

    private fun receiptBar(r: Receipt) =
        row().apply {
            background = bg(Paper.faint, 16)
            setPadding(dp(12), dp(3), dp(4), dp(3))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            addView(text(r.label, 15f, Paper.ink, true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(
                action(getString(R.string.undo), arrow = false) {
                    if (receipt !== r) return@action
                    receipt = null
                    val ok = runCatching { r.undo() }.getOrDefault(false)
                    r.discard()
                    render()
                    if (assistant.isOpen()) assistant.open()
                    toast(
                        if (ok) getString(R.string.ui_save_undone)
                        else getString(R.string.ui_this_entry_has_changed_open_it)
                    )
                },
                LinearLayout.LayoutParams(-2, -2),
            )
            addView(
                iconAction(getString(R.string.ui_dismiss_message), R.drawable.ic_close) {
                    if (receipt === r) {
                        receipt = null
                        r.discard()
                        render()
                        if (assistant.isOpen()) assistant.open()
                    }
                }
            )
        }

    internal fun statusText(item: JSONObject): String =
        when {
            !item.has("state") -> ""
            item.optString("state") == "done" -> getString(R.string.ui_done)
            item.optString("kind") == "task" && item.has("remindAt") ->
                if (item.optLong("remindAt") < System.currentTimeMillis()) getString(R.string.ui_overdue)
                else getString(R.string.ui_planned)
            else -> stateLabel(item.optString("state"))
        }

    private fun rememberPosition() {
        if (previousPage < 0) return
        pageScroll?.let { offsets[previousPage] = it.scrollY }
        if (previousPage == 1) timelinePosition.capture()
    }

    private fun render() {
        rememberPosition()
        timelinePosition.detach()
        previousPage = page
        upToToday.isEnabled = page != 0
        renderedZone = ZoneId.systemDefault()
        renderedDay = LocalDate.now()
        val root = column().apply { setBackgroundColor(cream) }
        val controls =
            JournalDock(this, page) { destination ->
                if (page == destination) {
                    pageScroll?.smoothScrollTo(0, 0)
                    if (page == 1) timelinePosition.toStart()
                } else {
                    finishWelcome()
                    page = destination
                    render()
                }
            }
        dock = controls
        applyBars(root, controls::ime)
        setContentView(root)
        body = column().apply { setPadding(dp(21), dp(10), dp(21), if (page == 1) 0 else dp(24)) }
        val scroller =
            if (page == 1) null
            else
                ScrollView(this).apply {
                    isFillViewport = true
                    clipToPadding = false
                    addView(body)
                }
        pageScroll = scroller
        root.addView(scroller ?: body, LinearLayout.LayoutParams(-1, 0, 1f))
        when (page) {
            0 -> today()
            1 -> timeline()
            2 -> care()
            else -> settings()
        }
        receipt?.let {
            root.addView(
                receiptBar(it),
                LinearLayout.LayoutParams(-1, -2).apply {
                    marginStart = dp(12)
                    marginEnd = dp(12)
                },
            )
        }
        progress = text(words("Сохраняю файл на телефоне…","Saving file on this device…"),15f,Paper.pine).apply {
            setPadding(dp(20),dp(6),dp(20),dp(6))
            isVisible = copying
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            root.addView(this)
        }
        root.addView(controls)
        val offset = offsets[page]
        if (offset > 0) scroller?.post { scroller.scrollTo(0, offset) }
        assistant.refreshLocalAnswer()
    }

    private fun today() {
        val now = LocalDate.now()
        val records = store.records().filter { enabled(domain(it)) }
        val imprint = row()
        val brand = heading(getString(R.string.app_name), 23f)
        imprint.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        if (welcoming) {
            if (resources.configuration.fontScale <= 1.32f) {
                imprint.addView(languageRow(), LinearLayout.LayoutParams(-2, -2))
                body.addView(imprint)
            } else body.addView(languageRow())
            welcome(body)
            return
        }
        imprint.addView(iconAction(getString(R.string.diary), R.drawable.ic_book) { assistant.open() })
        if (enabled("care")) imprint.addView(iconAction(getString(R.string.documents), R.drawable.ic_paper) { labs.show() })
        if (enabled("food")) {
            imprint.addView(iconAction(words("Мои блюда", "My meals"), R.drawable.ic_diet) { meals() })
            imprint.addView(iconAction(words("Фото еды", "Photograph a meal"), R.drawable.ic_camera) { assistant.mealCamera() })
        }
        body.addView(imprint)
        body.addView(eyebrow(now.format(DateTimeFormatter.ofPattern(
                if (russian) "EEEE, d MMMM" else "EEEE, MMMM d", resources.configuration.locales[0]))))
        val showAdd = TodayOverview(this, records).render(body) { chooseEntry() }
        if (enabled("mind")) {
            val last =
                records.lastOrNull {
                    it.optBoolean("quickMood") &&
                        it.optString("kind") == "mood" &&
                        it.optString("date") == now.toString() &&
                        it.optString("value").isNotBlank()
                }
            val mood = column()
            body.addView(mood)
            mood.apply {
                val heading = if (resources.configuration.fontScale > 1.28f) column() else row()
                heading.addView(
                    heading(getString(R.string.ui_well_being), 22f),
                    if (heading.orientation == LinearLayout.HORIZONTAL)
                        LinearLayout.LayoutParams(0, -2, 1f)
                    else LinearLayout.LayoutParams(-1, -2),
                )
                heading.addView(
                    text(if (last == null) getString(R.string.ui_add_a_note) else getString(R.string.ui_edit), 14f, teal, true)
                        .apply {
                            gravity = Gravity.CENTER
                            minHeight = dp(48)
                            setOnClickListener { editor("mood", last) }
                        }
                )
                addView(heading)
                val scores = row()
                for (score in 1..5) {
                    val selected = last?.optDouble("value") == score.toDouble()
                    scores.addView(
                        button(score.toString(), selected) {
                                val entry =
                                    last
                                        ?: JSONObject()
                                            .put("kind", "mood")
                                            .put("title", getString(R.string.ui_how_i_feel))
                                            .put("source", getString(R.string.ui_manual_entry))
                                            .put("quickMood", true)
                                            .put("unit", "/ 5")
                                store.put(entry.put("value", score.toString()))
                                render()
                                toast(getString(R.string.ui_well_being_1_s_out_of, score))
                            }
                            .apply {
                                contentDescription = getString(R.string.ui_well_being_1_s_out_of_2, score)
                                setPadding(dp(3), dp(5), dp(3), dp(5))
                                background =
                                    surface(
                                        if (selected) teal else cream,
                                        24,
                                        if (selected) teal else Paper.line,
                                    )
                                isSelected = selected
                            },
                        LinearLayout.LayoutParams(0, -2, 1f).apply {
                            if (score != 1) leftMargin = dp(6)
                        },
                    )
                }
                addView(scores)
                val ends = row()
                ends.addView(text(getString(R.string.ui_rough), 12f, muted), LinearLayout.LayoutParams(0, -2, 1f))
                ends.addView(text(getString(R.string.ui_great), 12f, muted))
                addView(ends)
            }
        }
        if (enabled("mind")) {
            rule(body, 12, 3)
            body.addView(action(getString(R.string.ui_a_quiet_pause), R.drawable.ic_sleep) { timer() })
        }
        body.addView(
            action(getString(R.string.ui_trends_and_patterns), R.drawable.ic_pulse) { Insights.show(this) }
        )
        if (showAdd) body.addView(action(getString(R.string.ui_add_manually), R.drawable.ic_plus) { chooseEntry() })
    }

    internal fun goToTimeline() {
        page = 1
        timelinePosition.reset()
        render()
    }

    internal fun labelFor(record: JSONObject): String =
        when {
            record.optString("kind") == "task" && record.has("remindAt") -> getString(R.string.ui_reminder)
            !record.has("originalText") -> kindLabel(record.optString("kind"))
            else -> when (record.optString("category")) {
                "food" -> getString(R.string.ui_food)
                "movement" -> getString(R.string.ui_movement)
                "sleep" -> getString(R.string.ui_sleep)
                "care" -> getString(R.string.care)
                else -> words("Заметка", "Note")
            }
        }

    private fun timeline() {
        val title = row()
        title.addView(heading(getString(R.string.timeline), 35f), LinearLayout.LayoutParams(0, -2, 1f))
        title.addView(
            iconAction(getString(R.string.ui_add_manually), R.drawable.ic_plus) { chooseEntry() }
                .apply { background = surface(Paper.faint, 24) }
        )
        body.addView(title)
        val records =
            store
                .records()
                .asReversed()
                .sortedWith(
                    compareByDescending<JSONObject> { VisitTime.day(it) }
                        .thenByDescending { it.optString("modifiedAt") }
                )
        if (records.isEmpty()) {
            rule(body, 16, 12)
            val empty = column()
            empty.addView(heading(getString(R.string.ui_your_entries_will_appear_here), 24f))
            empty.addView(
                text(
                    getString(R.string.ui_write_a_few_words_about_your),
                    16f,
                    muted,
                )
            )
            empty.addView(action(getString(R.string.ui_add_manually), R.drawable.ic_plus) { chooseEntry() })
            body.addView(
                ScrollView(this).apply { addView(empty) },
                LinearLayout.LayoutParams(-1, 0, 1f),
            )
        } else Timeline(this, records).populate(body)
    }

    internal fun recordedDate(r: JSONObject): String =
        when (r.optString("kind")) {
            "lab" ->
                r.optString("resultDate").takeIf { it.isNotBlank() }?.let { dateLabel(it) }
                    ?: getString(R.string.ui_date_unknown)
            "visit",
            "task" -> dateLabel(VisitTime.day(r)) + VisitTime.label(r)
            "labSource" -> getString(R.string.ui_uploaded) + dateLabel(r.optString("date"))
            else -> dateLabel(r.optString("date"))
        }

    private fun recordCard(parent: LinearLayout, r: JSONObject) {
        parent.addView(RecordTile(this).bind(r))
    }

    private fun chooseEntry() {
        val kinds =
            listOf(
                "mood",
                "journal",
                "sleep",
                "steps",
                "activity",
                "meal",
                "routine",
                "visit",
                "result",
            )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.ui_what_would_you_like_to_add))
            .setItems(kinds.map { kindLabel(it) }.toTypedArray()) { _, i -> editor(kinds[i]) }
            .setNegativeButton(getString(R.string.ui_cancel), null)
            .show()
    }

    internal fun input(
        parent: LinearLayout,
        label: String,
        value: String = "",
        multiline: Boolean = false,
    ): EditText {
        parent.addView(text(label, 13f, muted, true))
        return EditText(this).apply {
            setText(value)
            textSize = 16f
            setTextColor(ink)
            hint = label
            setHintTextColor(muted)
            background = bg(Paper.sand, 12)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minHeight = dp(48)
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            inputType =
                InputType.TYPE_CLASS_TEXT or
                    if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
            minLines = if (multiline) 3 else 1
            parent.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
    }

    internal fun editor(kind: String, existing: JSONObject? = null) {
        val form = column().apply { setPadding(dp(20), dp(4), dp(20), dp(16)) }
        val defaults =
            mapOf(
                "mood" to getString(R.string.ui_how_i_feel),
                "sleep" to getString(R.string.ui_sleep),
                "steps" to getString(R.string.ui_steps),
                "activity" to getString(R.string.ui_walk),
                "routine" to getString(R.string.ui_prepare_groceries),
                "visit" to getString(R.string.ui_visit),
                "result" to getString(R.string.ui_waiting_for_results),
            )
        val title =
            input(form, getString(R.string.ui_title), existing?.optString("title") ?: defaults[kind].orEmpty())
        val date =
            input(
                form,
                getString(R.string.ui_date_tap_to_select),
                existing?.let(VisitTime::day) ?: LocalDate.now().toString(),
            )
        date.apply {
            isFocusable = false
            isClickable = true
            setOnClickListener {
                val initial = LocalDate.parse(date.text.toString())
                DatePickerDialog(
                        this@MainActivity,
                        { _, year, month, day ->
                            date.setText(LocalDate.of(year, month + 1, day).toString())
                        },
                        initial.year,
                        initial.monthValue - 1,
                        initial.dayOfMonth,
                    )
                    .show()
            }
        }
        val duration = if (kind == "sleep") SleepDuration(this, form, existing) else null
        val value =
            if (kind in listOf("steps", "activity", "mood", "energy", "stress"))
                input(
                        form,
                        when (kind) {
                            "steps" -> getString(R.string.ui_steps)
                            "activity" -> getString(R.string.ui_minutes)
                            "mood" -> getString(R.string.ui_well_being_from_1_to_5)
                            else -> getString(R.string.ui_1_s_from_1_to_5, kindLabel(kind))
                        },
                        existing?.optString("value").orEmpty(),
                    )
                    .apply {
                        inputType =
                            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    }
            else null
        val clock = if (kind == "visit") VisitTimeEditor(this, form, existing) else null
        var alertTime =
            if (kind == "task")
                existing?.let(VisitTime::instant)?.atZone(ZoneId.systemDefault())?.toLocalTime()
            else null
        alertTime?.let { initial ->
            val editTime =
                action(
                    getString(R.string.remind_around, initial.toString()),
                    R.drawable.ic_clock,
                ) {}
            editTime.setOnClickListener {
                val chosen = alertTime ?: initial
                TimePickerDialog(
                        this,
                        { _, h, m ->
                            alertTime = LocalTime.of(h, m)
                            editTime.text = getString(R.string.remind_around, alertTime.toString())
                        },
                        chosen.hour,
                        chosen.minute,
                        true,
                    )
                    .show()
            }
            form.addView(editTime)
        }
        val portion = if (kind == "meal") PortionEditor(this, form, existing) else null
        val note = input(form, getString(R.string.ui_private_note), existing?.optString("note").orEmpty(), true)
        val dialog =
            AlertDialog.Builder(this)
                .setTitle(kindLabel(kind))
                .setView(ScrollView(this).apply { addView(form) })
                .setNegativeButton(getString(R.string.ui_cancel), null)
                .setPositiveButton(getString(R.string.ui_save), null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val valid =
                    runCatching {
                            LocalDate.parse(date.text.toString())
                            require(title.text.isNotBlank())
                            if (kind in listOf("steps", "activity", "energy", "stress"))
                                require(value?.text?.isNotBlank() == true)
                            val n =
                                value
                                    ?.text
                                    ?.toString()
                                    ?.takeIf { it.isNotBlank() }
                                    ?.replace(',', '.')
                                    ?.toDouble()
                            if (n != null) {
                                require(n.isFinite() && n >= 0)
                                if (kind in listOf("mood", "energy", "stress"))
                                    require(n in 1.0..5.0)
                            }
                            true
                        }
                        .getOrDefault(false)
                if (!valid) {
                    toast(getString(R.string.ui_check_the_title_date_and_value))
                    return@setOnClickListener
                }
                val r = existing?.let { JSONObject(it.toString()) } ?: JSONObject()
                r.put("kind", kind)
                    .put("title", title.text.toString())
                    .put("date", date.text.toString())
                    .put("note", note.text.toString())
                    .put("source", existing?.optString("source") ?: getString(R.string.ui_manual_entry))
                if (
                    existing != null &&
                        (existing.optString("source").startsWith("Health Connect") ||
                            existing.optString("id").startsWith("hc-") ||
                            existing.optString("id").startsWith("calendar-"))
                ) {
                    r.put("userEdited", true)
                    r.put(
                        "source",
                        getString(R.string.ui_edited_by_hand_originally_from) +
                            existing.optString("originalSource", existing.optString("source")),
                    )
                    r.put(
                        "originalSource",
                        existing.optString("originalSource", existing.optString("source")),
                    )
                }
                if (duration != null && !duration.applyTo(r)) return@setOnClickListener
                value?.let {
                    r.put("value", it.text.toString().replace(',', '.'))
                        .put(
                            "unit",
                            when (kind) {
                                "steps" -> getString(R.string.ui_steps_2)
                                "activity" -> getString(R.string.ui_min)
                                else -> "/ 5"
                            },
                        )
                }
                alertTime?.let { time ->
                    val local = LocalDate.parse(date.text.toString()).atTime(time)
                    val offsets = ZoneId.systemDefault().rules.getValidOffsets(local)
                    if (offsets.size != 1) {
                        toast(getString(R.string.ui_the_clocks_change_at_this_time))
                        return@setOnClickListener
                    }
                    val at = local.toInstant(offsets.single())
                    if (
                        r.optString("state") == "planned" &&
                            at.toEpochMilli() != r.optLong("remindAt") &&
                            !at.isAfter(Instant.now())
                    ) {
                        toast(getString(R.string.ui_this_time_has_passed_choose_another))
                        return@setOnClickListener
                    }
                    r.put("remindAt", at.toEpochMilli())
                }
                if (kind == "visit")
                    r.put("state", existing?.optString("state", "planned") ?: "planned")
                if (kind == "result")
                    r.put("state", existing?.optString("state", "waiting") ?: "waiting")
                fun saveEntry() {
                    store.put(r)
                    dialog.dismiss()
                    render()
                    if (
                        Reminders.supported(r) &&
                            Reminders.time(r)?.isAfter(Instant.now()) == true &&
                            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                android.content.pm.PackageManager.PERMISSION_GRANTED
                    )
                        askPermission(Manifest.permission.POST_NOTIFICATIONS) {
                            toast(getString(R.string.ui_reminders_enabled))
                        }
                }
                if (portion != null) {
                    try {
                        portion.saveTo(r)
                    } catch (e: IllegalArgumentException) {
                        toast(e.message ?: getString(R.string.ui_check_the_values))
                        return@setOnClickListener
                    }
                }
                if (clock != null) clock.apply(r, ::saveEntry) else saveEntry()
            }
        }
        dialog.show()
    }

    fun detail(record: JSONObject) {
        val r =
            store.records().firstOrNull { it.optString("id") == record.optString("id") }
                ?: return toast(getString(R.string.ui_entry_already_deleted))
        if (r.optString("kind") in setOf("lab", "labSource")) return labs.detail(r)
        val content = column().apply { setPadding(dp(20), dp(8), dp(20), dp(20)) }
        content.addView(text("${labelFor(r)} · ${recordedDate(r)}", 13f, muted))
        if (Reminders.supported(r)) {
            if (r.optString("kind") == "visit")
                content.addView(text(VisitTime.description(r), 14f, teal, true))
            val notifications = getSystemService(NotificationManager::class.java)
            if (
                Reminders.time(r)?.isAfter(Instant.now()) == true &&
                    (!notifications.areNotificationsEnabled() ||
                        notifications.getNotificationChannel("care")?.importance ==
                            NotificationManager.IMPORTANCE_NONE)
            ) {
                content.addView(
                    button(getString(R.string.ui_notifications_off_manage)) {
                        val channel = notifications.getNotificationChannel("care")
                        val action =
                            if (channel != null && notifications.areNotificationsEnabled())
                                android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                            else android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                        try {
                            startActivity(
                                Intent(action)
                                    .putExtra(
                                        android.provider.Settings.EXTRA_APP_PACKAGE,
                                        packageName,
                                    )
                                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, "care")
                            )
                        } catch (_: ActivityNotFoundException) {
                            toast(getString(R.string.ui_open_tiho_notification_settings))
                        }
                    }
                )
            }
        }
        if (r.has("visitId")) {
            store
                .records()
                .find { it.optString("id") == r.optString("visitId") }
                ?.let {
                    val schedule =
                        if (it.optString("state") == "done") getString(R.string.ui_visit_complete)
                        else getString(R.string.ui_appointment_in_your_journal)
                    content.addView(text("$schedule · ${recordedDate(it)}", 14f, teal, true))
                    content.addView(text(getString(R.string.ui_text_when_saved), 12f, muted))
                }
        }
        MealNutrition.read(r)?.let { nutrition ->
            card(content, pale) {
                addView(text(nutrition.description(), 19f, teal, true))
                addView(
                    text(nutrition.portionDescription() + " · " + nutrition.sourceText, 13f, muted)
                )
            }
        }
        val metric = Metric.entries.find { it.key == r.optString("kind") }
        val amount = r.optDouble("value")
        if (metric != null && amount.isFinite())
            content.addView(heading(metric.readable(amount), 28f))
        if (visibleNote(r).isNotBlank() || (metric == null && r.optString("kind") != "meal"))
            content.addView(text(visibleNote(r).ifBlank { getString(R.string.ui_no_note) }, 17f))
        content.addView(text(words("Источник · ", "Source · ") + r.optString("source",getString(R.string.ui_manual_entry)), 14f, muted))
        if (r.has("state")) content.addView(text(statusText(r), 14f, teal, true))
        r.optString("sourceId")
            .takeIf { it.isNotBlank() }
            ?.let { id ->
                content.addView(
                    button(getString(R.string.ui_open_source_entry)) {
                        store.records().find { it.optString("id") == id }?.let { detail(it) }
                            ?: toast(getString(R.string.ui_source_removed))
                    }
                )
            }
        listOf("photo" to getString(R.string.ui_open_instruction_photo), "audio" to getString(R.string.ui_play_original_recording))
            .forEach { (key, label) ->
                if (r.optString(key).isNotBlank())
                    content.addView(
                        button(
                            if (key == "photo" && r.optString("kind") == "meal")
                                getString(R.string.ui_open_meal_photo)
                            else label
                        ) {
                            val f = File(filesDir, "sources/${r.getString(key)}")
                            if (key == "audio") listen(f)
                            else {
                                val picture = BitmapFactory.decodeFile(f.absolutePath)
                                if (picture == null) toast(getString(R.string.ui_photo_unavailable))
                                else
                                    AlertDialog.Builder(this)
                                        .setTitle(
                                            if (r.optString("kind") == "meal") getString(R.string.ui_meal_photo)
                                            else getString(R.string.ui_instruction_photo)
                                        )
                                        .setView(
                                            ImageView(this).apply {
                                                setImageBitmap(picture)
                                                adjustViewBounds = true
                                                contentDescription =
                                                    if (r.optString("kind") == "meal")
                                                        getString(R.string.ui_photo_of_the_meal_or_label)
                                                    else getString(R.string.ui_attached_instructions)
                                            }
                                        )
                                        .setPositiveButton(getString(R.string.ui_close), null)
                                        .show()
                            }
                        }
                    )
            }
        val d =
            AlertDialog.Builder(this)
                .setTitle(r.optString("title"))
                .setView(ScrollView(this).apply { addView(content) })
                .setNegativeButton(getString(R.string.ui_close), null)
                .create()
        links.fromTask(content, r) { d.dismiss() }
        if (r.optString("kind") == "visit") {
            content.addView(
                button(getString(R.string.ui_visit_note), true) {
                    d.dismiss()
                    history.brief(r)
                }
            )
            store
                .records()
                .filter { it.optString("visitId") == r.optString("id") }
                .asReversed()
                .take(4)
                .forEach { related ->
                    content.addView(
                        button(
                            words("Открыть · ${related.optString("title")} · ${dateLabel(related.optString("date"))}", "Open · ${related.optString("title")} · ${dateLabel(related.optString("date"))}")
                        ) {
                            d.dismiss()
                            detail(related)
                        }
                    )
                }
        }
        for ((field, label) in listOf("visitId" to getString(R.string.ui_for_the_visit), "labId" to getString(R.string.ui_linked_reading))) {
            r.optString(field)
                .takeIf { it.isNotBlank() }
                ?.let { linked ->
                    content.addView(
                        button(label) {
                            store
                                .records()
                                .find { it.optString("id") == linked }
                                ?.let {
                                    d.dismiss()
                                    detail(it)
                                } ?: toast(getString(R.string.ui_linked_entry_removed))
                        }
                    )
                }
        }
        r.optJSONArray("relatedIds")?.let { refs ->
            val records = store.records().associateBy { it.getString("id") }
            val related =
                (0 until refs.length())
                    .mapNotNull { records[refs.optString(it)] }
                    .filter { it.getString("id") != r.optString("visitId") }
            if (related.isNotEmpty())
                content.addView(
                    button(getString(R.string.ui_source_entries_1_s, related.size)) {
                        AlertDialog.Builder(this)
                            .setTitle(getString(R.string.ui_note_sources))
                            .setItems(
                                related
                                    .map { it.optString("title") + " · " + recordedDate(it) }
                                    .toTypedArray()
                            ) { _, index ->
                                store
                                    .records()
                                    .find { it.getString("id") == related[index].getString("id") }
                                    ?.let {
                                        d.dismiss()
                                        detail(it)
                                    } ?: toast(getString(R.string.ui_source_removed))
                            }
                            .setNegativeButton(getString(R.string.ui_close), null)
                            .show()
                    }
                )
        }
        if (r.optString("kind") in listOf("task", "result", "visit"))
            content.addView(
                button(
                    when {
                        r.optString("state") != "done" -> getString(R.string.ui_mark_done)
                        Reminders.supported(r) -> getString(R.string.ui_move_back_to_planned)
                        else -> getString(R.string.ui_move_back_to_waiting)
                    }
                ) {
                    val reopened = if (Reminders.supported(r)) "planned" else "waiting"
                    r.put("state", if (r.optString("state") == "done") reopened else "done")
                    store.put(r)
                    d.dismiss()
                    render()
                }
            )
        if (MealNutrition.unreviewed(r) && r.optString("photo").isNotBlank()) {
            content.addView(
                button(getString(R.string.ui_estimate_this_photo_with_openai), true) {
                    d.dismiss()
                    assistant.analyzeSavedMeal(r)
                }
            )
        } else if (r.optString("kind") == "meal")
            content.addView(
                button(getString(R.string.ui_repeat_today), true) {
                    repeatMeal(r)
                    d.dismiss()
                    render()
                }
            )
        if (r.has("originalText")) {
            val said = r.optString("originalText")
            if (said.isNotBlank() && said != r.optString("note")) {
                content.addView(eyebrow(words("Исходное сообщение","Original message")))
                content.addView(text(said, 17f).apply { setTextIsSelectable(true) })
            }
            content.addView(action(words("Открыть в диалоге","Open in conversation"), R.drawable.ic_book) {
                d.dismiss()
                assistant.revisit(r)
            })
        }
        content.addView(
            button(if (r.optString("kind") == "meal") getString(R.string.ui_edit_portion_and_ingredients) else getString(R.string.ui_edit_2)) {
                d.dismiss()
                editor(r.optString("kind"), r)
            }
        )
        if (r.optString("kind") == "visit")
            content.addView(
                button(getString(R.string.ui_send_to_calendar)) {
                    try {
                        startActivity(VisitTime.handoff(r))
                    } catch (_: Exception) {
                        toast(getString(R.string.ui_calendar_unavailable_the_appointment_is_saved))
                    }
                }
            )
        content.addView(
            button(getString(R.string.ui_delete_entry)) {
                AlertDialog.Builder(this)
                    .setMessage(
                        getString(R.string.ui_delete_this_entry_linked_tasks_will)
                    )
                    .setNegativeButton(getString(R.string.ui_cancel), null)
                    .setPositiveButton(getString(R.string.ui_delete)) { _, _ ->
                        assistant.forgetPhoto(r.getString("id"))
                        store.remove(r.getString("id"))
                        d.dismiss()
                        render()
                    }
                    .show()
            }
        )
        d.show()
    }

    internal fun repeatMeal(r: JSONObject) {
        store.put(
            JSONObject(r.toString()).apply {
                remove("id")
                put("date", LocalDate.now().toString())
                put("source", getString(R.string.ui_repeated_saved_meal))
            }
        )
        toast(getString(R.string.ui_added_for_today) + r.optString("title"))
    }

    internal fun upcomingVisit(): JSONObject? =
        store
            .records()
            .filter {
                it.optString("kind") == "visit" &&
                    it.optString("state") != "done" &&
                    !VisitTime.past(it, LocalDate.now())
            }
            .minByOrNull(VisitTime::sortKey)

    internal fun meals() = MealDiary(this).show()

    internal fun timer() = QuietPractice(this).show()

    private fun care() {
        val records = store.records().filter { domain(it) == "care" }
        val context = DailyContext(records)
        val planned =
            records
                .filter {
                    it.optString("kind") == "visit" &&
                        it.optString("state") != "done" &&
                        !VisitTime.past(it, LocalDate.now())
                }
                .sortedBy(VisitTime::sortKey)
        body.addView(heading(getString(R.string.ui_care), 37f))
        val diary = column()
        val documents = column()
        val visit = planned.firstOrNull()
        rule(diary, 10, 9)
        if (visit != null) {
            diary.addView(eyebrow(getString(R.string.ui_next_appointment)))
            diary.addView(heading(visit.optString("title"), 25f))
            diary.addView(
                action(recordedDate(visit), R.drawable.ic_calendar) { detail(visit) }
                    .apply { contentDescription = getString(R.string.ui_open_visit) + text }
            )
            diary.addView(
                button(getString(R.string.ui_gather_questions), true) { history.brief(visit) }
                    .apply { background = surface(Paper.pine, 26) }
            )
        } else {
            diary.addView(heading(getString(R.string.ui_for_your_next_visit), 24f))
            diary.addView(text(getString(R.string.ui_collect_questions_and_observations_on_one), 16f, muted))
            diary.addView(
                button(getString(R.string.ui_prepare_visit_brief), true) { history.brief() }
                    .apply { background = surface(Paper.pine, 26) }
            )
        }
        if (planned.size > 1) {
            val later = planned.drop(1)
            val group = column().apply { visibility = View.GONE }
            val show = action(getString(R.string.ui_more_visits_1_s, later.size), R.drawable.ic_calendar) {}
            show.setOnClickListener {
                val expanded = group.isGone
                if (expanded && group.isEmpty()) later.forEach { recordCard(group, it) }
                group.isVisible = expanded
                show.text = if (expanded) getString(R.string.ui_hide_visits) else getString(R.string.ui_more_visits_1_s, later.size)
            }
            diary.addView(show)
            diary.addView(group)
        }
        diary.addView(action(getString(R.string.ui_plan_a_visit), R.drawable.ic_plus) { editor("visit") })
        val sync = prefs.getBoolean("calendarImportConfirmed", false)
        diary.addView(
            action(
                if (sync) getString(R.string.ui_refresh_visits_from_calendar) else getString(R.string.ui_find_visits_in_calendar),
                R.drawable.ic_calendar,
            ) {
                calendarSetup()
            }
        )
        diary.addView(
            action(
                if (visitNote.hasDraft) getString(R.string.ui_continue_after_visit)
                else getString(R.string.ui_after_a_visit_text_voice_photo),
                R.drawable.ic_write,
            ) {
                visitNote.show()
            }
        )
        rule(documents, 10, 9)
        documents.addView(heading(getString(R.string.ui_documents_and_results), 24f))
        val files = records.count { it.optString("kind") == "labSource" }
        if (files == 0)
            documents.addView(
                text(getString(R.string.ui_open_a_file_here_or_use), 15f, muted)
            )
        documents.addView(
            inkButton(button(getString(R.string.ui_pdf_or_photo)) { labs.importDocument() }, R.drawable.ic_paper).apply {
                background = surface(Paper.page, 25, Paper.pine)
                setPadding(dp(18), dp(10), dp(18), dp(10))
            }
        )
        documents.addView(
            action(
                if (files == 0) getString(R.string.ui_my_documents)
                else getString(R.string.ui_my_documents_1_s, files) + countWord(files, getString(R.string.ui_file), getString(R.string.ui_files), getString(R.string.ui_files_2)),
                R.drawable.ic_book,
            ) {
                labs.show()
            }
        )
        if (context.waiting.isNotEmpty()) {
            rule(documents, 8, 7)
            documents.addView(eyebrow(getString(R.string.ui_waiting_no_deadline_2)))
            context.waiting.take(2).forEach { item ->
                documents.addView(
                    action(item.optString("title"), R.drawable.ic_clock) { detail(item) }
                )
            }
            if (context.waiting.size > 2)
                documents.addView(
                    action(getString(R.string.ui_all_waiting_items_1_s, context.waiting.size)) {
                        links.allWaiting(context.waiting)
                    }
                )
        }
        body.addView(AdaptiveColumns(this, diary, documents, divided = true))
        rule(body, 10, 10)
        body.addView(action(getString(R.string.ui_search_care_history), R.drawable.ic_book) { history.show() })
        val shown = (planned + context.waiting).map { it.getString("id") }.toSet()
        val recent =
            records.filterNot { it.getString("id") in shown }.sortedByDescending(VisitTime::sortKey)
        if (recent.isNotEmpty()) body.addView(eyebrow(getString(R.string.ui_latest_entries)))
        recent.take(5).forEach { recordCard(body, it) }
        if (recent.size > 5) body.addView(action(getString(R.string.ui_all_history)) { history.show() })
    }

    internal fun consent(
        message: String,
        hasPhoto: Boolean = false,
        action: (String, Boolean) -> Unit,
    ) {
        val key = Vault(this).read()
        if (key == null) {
            aiSettings { consent(message, hasPhoto, action) }
            return
        }
        val c =
            column().apply {
                setPadding(dp(20), dp(10), dp(20), dp(10))
                addView(text(message, 15f))
            }
        val include =
            CheckBox(this).apply {
                text = getString(R.string.ui_send_attached_photo)
                isChecked = false
            }
        if (hasPhoto) c.addView(include)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.ui_before_sending))
            .setView(ScrollView(this).apply { addView(c) })
            .setNegativeButton(getString(R.string.ui_cancel), null)
            .setPositiveButton(getString(R.string.ui_send)) { _, _ -> action(key, hasPhoto && include.isChecked) }
            .show()
    }

    private fun settings() {
        body.addView(heading(getString(R.string.settings), 35f))
        val local = column()
        val data = column()
        local.addView(languageRow())
        local.addView(action(getString(R.string.welcome_repeat)) {
            prefs.edit().putBoolean("welcomeSeen",false).apply()
            page = 0
            offsets[0] = 0
            render()
        })
        rule(local, 12, 10)
        local.addView(heading(getString(R.string.privacy), 24f))
        val connected = Vault(this).read() != null
        local.addView(action(if (connected) words("Управление ключом OpenAI", "Manage OpenAI key") else getString(R.string.connect_ai)) {
            aiSettings()
        })
        if (connected) {
            assistant.voiceSettings(local)
        }
        local.addView(action(words("Разбор документов", "Document review")) { labs.automaticSettings() })
        local.addView(action(words("Память и сводки", "Memory and summaries"), R.drawable.ic_book) { assistant.preferences() })
        rule(local)
        local.addView(heading(words("Мои приоритеты", "My priorities"), 24f))

        priorities.settings(local) { render() }

        rule(local)
        local.addView(heading(getString(R.string.ui_show_on_today), 23f))
        listOf(
                "mind" to getString(R.string.ui_well_being),
                "movement" to getString(R.string.ui_sleep_and_movement),
                "food" to getString(R.string.ui_food_and_routines),
                "care" to getString(R.string.ui_care),
            )
            .forEach { (key, label) ->
                local.addView(
                    Switch(this).apply {
                        text = label
                        textSize = 16f
                        setTextColor(ink)
                        isChecked = enabled(key)
                        minHeight = dp(51)
                        switchPadding = dp(12)
                        setOnCheckedChangeListener { _, on ->
                            prefs.edit().putBoolean(key, on).apply()
                        }
                    }
                )
            }
        rule(data, 12, 10)
        data.addView(heading(getString(R.string.ui_connections), 24f))
        data.addView(
            text(
                getString(R.string.ui_only_on_request_device_and_calendar),
                15f,
                muted,
            )
        )
        data.addView(
            action(getString(R.string.ui_read_7_days_from_health_connect), R.drawable.ic_pulse) { healthSetup() }
        )
        data.addView(
            action(
                if (prefs.getBoolean("calendarImportConfirmed", false))
                    words("Обновить визиты · ${prefs.getInt("calendarDays",30)} дн.", "Refresh visits · ${prefs.getInt("calendarDays",30)} days")
                else getString(R.string.ui_calendar_find_visits),
                R.drawable.ic_calendar,
            ) {
                calendarSetup()
            }
        )
        data.addView(action(getString(R.string.ui_calendar_search_settings)) { calendarSetup(true) })
        if (
            store.records().any {
                it.optString("id").startsWith("calendar-") &&
                    !it.optBoolean("userEdited") &&
                    it.optString("state") != "done"
            }
        )
            data.addView(action(getString(R.string.ui_remove_previous_calendar_imports)) { removeCalendarImports() })
        rule(data)
        data.addView(heading(getString(R.string.ui_your_data), 23f))
        data.addView(
            text(
                getString(R.string.ui_android_backup_is_off_your_zip),
                15f,
                muted,
            )
        )
        data.addView(
            action(getString(R.string.ui_export_zip), R.drawable.ic_paper) {
                exportFile.launch("tiho-export-${LocalDate.now()}.zip")
            }
        )
        data.addView(
            action(getString(R.string.ui_delete_all_data), arrow = false) {
                    AlertDialog.Builder(this)
                        .setTitle(getString(R.string.ui_delete_everything_on_this_device))
                        .setMessage(
                            getString(R.string.ui_this_removes_entries_attachments_reminders_settings)
                        )
                        .setNegativeButton(getString(R.string.ui_cancel), null)
                        .setPositiveButton(getString(R.string.ui_delete_everything)) { _, _ ->
                            documentState.clearReview()
                            inbox.invalidate()
                            importing(false)
                            assistant.erase()
                            visitNote.clear()
                            store.clear()
                            receipt = null
                            timelinePosition.reset()
                            offsets.fill(0)
                            Vault(this).clear()
                            prefs.edit().clear().commit()
                            render()
                            toast(getString(R.string.ui_local_data_deleted))
                        }
                        .show()
                }
                .apply { setTextColor(Paper.error) }
        )
        rule(local)
        local.addView(heading(getString(R.string.ui_tiho_1_s, BuildConfig.VERSION_NAME), 22f))
        local.addView(action(getString(R.string.ui_check_for_updates)) { Updater(this).check() })
        local.addView(
            text(
                getString(R.string.ui_open_source_apache_2_0_nthis),
                14f,
                muted,
            )
        )
        body.addView(AdaptiveColumns(this, local, data, divided = true))

        if (BuildConfig.DEBUG)
            body.addView(
                button(getString(R.string.ui_add_a_fictional_week)) {
                    AlertDialog.Builder(this)
                        .setMessage(
                            getString(R.string.ui_add_clearly_marked_fictional_entries_your)
                        )
                        .setNegativeButton(getString(R.string.ui_cancel), null)
                        .setPositiveButton(getString(R.string.ui_add)) { _, _ ->
                            fixture()
                            page = 0
                            render()
                        }
                        .show()
                }
            )
    }

    internal fun aiSettings(connected: (() -> Unit)? = null) {
        val form = column().apply { setPadding(dp(20), dp(8), dp(20), dp(12)) }
        val saved = Vault(this).read() != null
        form.addView(action(words("Получить ключ OpenAI  ↗", "Get an OpenAI key  ↗"), arrow = false) {
            try { startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://platform.openai.com/api-keys"))) }
            catch (_: ActivityNotFoundException) { toast("platform.openai.com/api-keys") }
        })
        val key =
            input(form, if (saved) words("Новый ключ OpenAI","New OpenAI key") else words("Вставьте ключ OpenAI","Paste your OpenAI key")).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                setSaveEnabled(false)
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            }
        val feedback = text("", 15f, Paper.error, true).apply { visibility = View.GONE }
        form.addView(feedback)
        form.addView(
            text(
                words("OpenAI API оплачивается отдельно. После подключения новые сканы для разбора отправляются в OpenAI автоматически, до 8 страниц. Это можно выключить. Проверка ключа не отправляет записи. Для ограниченного ключа возможен платный запрос «Reply OK».", "OpenAI API usage is billed separately. Connecting enables automatic review of new scans in OpenAI, up to 8 pages. You can turn it off. Key verification sends no entries. A restricted key may require a paid “Reply OK” check."),
                14f,
                muted,
            )
        )
        form.addView(
            text(
                words("Ключ хранится зашифрованным на телефоне.", "Your key is encrypted on this device."),
                13f,
                muted,
            )
        )
        val builder =
            AlertDialog.Builder(this)
                .setTitle(if (saved) words("Управление ключом","Manage key") else words("Подключить OpenAI","Connect OpenAI"))
                .setView(ScrollView(this).apply { addView(form) })
                .setNegativeButton(getString(R.string.ui_close), null)
                .setPositiveButton(words("Проверить и сохранить", "Verify and save"), null)
        if (saved)
            builder.setNeutralButton(getString(R.string.ui_remove_key)) { _, _ ->
                DocumentQueue.revoke(this)
                Vault(this).clear()
                getSharedPreferences("assistant", 0)
                    .edit()
                    .remove("fastFood")
                    .remove("transcribeOnStop")
                    .remove("documentOrigins")
                    .remove("includeMemories")
                    .apply()
                render()
            }
        val d = builder.create()
        d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        d.setOnShowListener {
            val submit = d.getButton(-1)
            key.setOnEditorActionListener { _, action, _ ->
                if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) false
                else {
                    if (submit.isEnabled) submit.performClick()
                    true
                }
            }
            submit.setOnClickListener {
                val value =
                    key.text
                        .toString()
                        .trim()
                        .removePrefix("OPENAI_API_KEY=")
                        .trim()
                        .removeSurrounding("\"")
                        .removeSurrounding("'")
                        .trim()
                if (value.isEmpty() || value.any { it.code !in 33..126 }) {
                    key.error = getString(R.string.ui_paste_one_key_with_no_spaces)
                    return@setOnClickListener
                }
                submit.isEnabled = false
                submit.text = words("Проверяем…","Checking…")
                feedback.visibility = View.GONE
                key.isEnabled = false
                d.getButton(-3)?.isEnabled = false
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { Cloud.verify(value) }
                        if (!d.isShowing) return@launch
                        DocumentQueue.revoke(this@MainActivity)
                        Vault(this@MainActivity).save(value)
                        val options = getSharedPreferences("assistant",0)
                        if (!options.contains("documentMode") && !options.contains("documentOrigins"))
                            options.edit().putString("documentMode",DocumentQueue.AUTO).apply()
                        if (saved)
                            getSharedPreferences("assistant", 0)
                                .edit()
                                .remove("fastFood")
                                .remove("transcribeOnStop")
                                .remove("documentOrigins")
                                .remove("includeMemories")
                                .apply()
                        d.dismiss()
                        if (connected != null) connected()
                        else {
                            render()
                            toast(getString(R.string.ui_openai_connected))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (!d.isShowing) return@launch
                        feedback.text =
                            when (e) {
                                is ApiFailure -> e.message
                                is java.io.IOException ->
                                    getString(R.string.ui_could_not_reach_openai_check_your)
                                else ->
                                    getString(R.string.ui_could_not_verify_or_save_your)
                            }
                        feedback.visibility = View.VISIBLE
                        submit.isEnabled = true
                        submit.text = getString(R.string.ui_retry)
                        key.isEnabled = true
                        d.getButton(-3)?.isEnabled = true
                    }
                }
            }
        }
        d.setOnDismissListener { key.setText("") }
        d.show()
    }

    private fun healthSetup() {
        val status = androidx.health.connect.client.HealthConnectClient.getSdkStatus(this)
        if (status != androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE) {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.ui_health_connect_unavailable))
                .setMessage(
                    getString(R.string.ui_check_health_connect_in_android_settings)
                )
                .setPositiveButton(getString(R.string.ui_got_it), null)
                .show()
            return
        }
        runJob(getString(R.string.ui_checking_access)) {
            val client =
                androidx.health.connect.client.HealthConnectClient.getOrCreate(this@MainActivity)
            if (
                client.permissionController
                    .getGrantedPermissions()
                    .containsAll(HealthImport.permissions)
            ) {
                importHealth()
            } else healthPermission.launch(HealthImport.permissions)
        }
    }

    private fun importHealth() {
        runJob(getString(R.string.ui_reading_health_connect)) {
            val n = withContext(Dispatchers.IO) { HealthImport.read(this@MainActivity, store) }
            render()
            toast(getString(R.string.ui_imported_1_s_entries_missing_data, n))
        }
    }

    private fun calendarSetup(settingsOnly: Boolean = false) {
        askPermission(Manifest.permission.READ_CALENDAR) {
            runJob(getString(R.string.ui_reading_calendars)) {
                val sources =
                    withContext(Dispatchers.IO) { CalendarImport.visibleSources(this@MainActivity) }
                if (sources.isEmpty())
                    toast(getString(R.string.ui_no_visible_calendars_you_can_add))
                else if (settingsOnly) configureCalendarImport(sources)
                else if (prefs.getBoolean("calendarImportConfirmed", false))
                    importCalendarVisits(calendarIds(sources))
                else confirmCalendarImport(sources)
            }
        }
    }

    private fun calendarIds(sources: List<CalendarImport.Source>): List<Long> {
        val saved = prefs.getStringSet("calendarSourceIds", null)
        return sources.filter { saved == null || it.id.toString() in saved }.map { it.id }
    }

    private fun confirmCalendarImport(sources: List<CalendarImport.Source>) {
        val ids = calendarIds(sources)
        val names = sources.filter { it.id in ids }.map { it.name }
        val summary =
            names.take(3).joinToString() + if (names.size > 3) words(" и ещё ${names.size - 3}", " and ${names.size - 3} more") else ""
        val today = LocalDate.now()
        val days = prefs.getInt("calendarDays", 30)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.ui_find_visits_in_calendar))
            .setMessage(
                getString(R.string.ui_today_and_the_next_1_s, days,dateLabel(today.plusDays(days.toLong()).toString())) +
                    "Календари · ${summary.ifBlank { "не выбраны" }}\n\n" +
                    getString(R.string.ui_we_look_for_appointment_words_such)
            )
            .setNegativeButton(getString(R.string.ui_cancel), null)
            .setNeutralButton(getString(R.string.ui_customise)) { _, _ -> configureCalendarImport(sources) }
            .setPositiveButton(getString(R.string.ui_find_visits)) { _, _ ->
                if (ids.isEmpty()) toast(getString(R.string.ui_choose_at_least_one_calendar))
                else importCalendarVisits(ids)
            }
            .show()
    }

    private fun configureCalendarImport(sources: List<CalendarImport.Source>) {
        val choices = arrayOf(getString(R.string.ui_7_days), getString(R.string.ui_30_days), getString(R.string.ui_90_days))
        val periods = intArrayOf(7, 30, 90)
        val selected = periods.indexOf(prefs.getInt("calendarDays", 30)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.ui_time_range))
            .setSingleChoiceItems(choices, selected) { dialog, index ->
                dialog.dismiss()
                chooseCalendarSources(sources, periods[index])
            }
            .setNegativeButton(getString(R.string.ui_cancel), null)
            .show()
    }

    private fun chooseCalendarSources(sources: List<CalendarImport.Source>, days: Int) {
        val chosen = calendarIds(sources).toMutableSet()
        val checked = BooleanArray(sources.size) { sources[it].id in chosen }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.ui_calendars_to_search))
            .setMultiChoiceItems(sources.map { it.name }.toTypedArray(), checked) { _, i, selected
                ->
                if (selected) chosen.add(sources[i].id) else chosen.remove(sources[i].id)
            }
            .setNegativeButton(getString(R.string.ui_cancel), null)
            .setPositiveButton(getString(R.string.ui_done_2)) { _, _ ->
                if (chosen.isEmpty()) {
                    toast(getString(R.string.ui_no_changes_made_select_at_least))
                    return@setPositiveButton
                }
                prefs
                    .edit()
                    .putStringSet("calendarSourceIds", chosen.map(Long::toString).toSet())
                    .putInt("calendarDays", days)
                    .putBoolean("calendarImportConfirmed", false)
                    .apply()
                render()
                confirmCalendarImport(sources)
            }
            .show()
    }

    private fun importCalendarVisits(ids: List<Long>) {
        if (ids.isEmpty()) {
            toast(getString(R.string.ui_select_a_calendar_in_search_settings))
            return
        }
        runJob(getString(R.string.ui_looking_for_visits)) {
            val first = LocalDate.now()
            val days = prefs.getInt("calendarDays", 30).toLong()
            val visits =
                withContext(Dispatchers.IO) {
                    CalendarImport.read(this@MainActivity, ids, days, first)
                }
            val result =
                CalendarImport.merge(store, visits, ids.toSet(), first, first.plusDays(days))
            val edit = prefs.edit().putBoolean("calendarImportConfirmed", true)
            if (!prefs.contains("calendarSourceIds"))
                edit.putStringSet("calendarSourceIds", ids.map(Long::toString).toSet())
            edit.apply()
            render()
            val summary =
                when {
                    result.added + result.updated > 0 ->
                        getString(R.string.ui_added_1_s_updated_2_s, result.added,result.updated)
                    visits.isEmpty() -> getString(R.string.ui_no_matching_visits_you_can_add)
                    else -> getString(R.string.ui_visits_already_up_to_date)
                }
            if (result.missing.isNotEmpty() || result.conflicts > 0) {
                val panel = column().apply { setPadding(dp(20), dp(8), dp(20), dp(16)) }
                panel.addView(text(summary, 14f, teal, true))
                if (result.conflicts > 0)
                    panel.addView(
                        text(getString(R.string.ui_left_1_s_similar_older_entries, result.conflicts))
                    )
                if (result.missing.isNotEmpty()) {
                    panel.addView(
                        text(
                            getString(R.string.ui_some_appointments_are_no_longer_visible),
                            15f,
                        )
                    )
                    result.missing.sortedBy(VisitTime::sortKey).forEach { r ->
                        panel.addView(
                            button("${r.optString("title")} · ${recordedDate(r)}") { detail(r) }
                        )
                    }
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(getString(R.string.ui_review_changes))
                    .setView(ScrollView(this@MainActivity).apply { addView(panel) })
                    .setNegativeButton(getString(R.string.ui_close), null)
                    .show()
            } else toast(summary)
        }
    }

    private fun removeCalendarImports() {
        val imported =
            store.records().filter {
                it.optString("id").startsWith("calendar-") &&
                    !it.optBoolean("userEdited") &&
                    it.optString("state") != "done"
            }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.ui_remove_imported_visits))
            .setMessage(
                getString(R.string.ui_remove_1_s_unedited_calendar_appointments, imported.size)
            )
            .setNegativeButton(getString(R.string.ui_cancel), null)
            .setPositiveButton(getString(R.string.ui_remove_from_tiho)) { _, _ ->
                store.removeUneditedCalendarImports()
                render()
                toast(getString(R.string.ui_imported_visits_removed))
            }
            .show()
    }

    private fun fixture() {
        for (i in 0..6) {
            val date = LocalDate.now().minusDays((6 - i).toLong()).toString()
            store.put(
                JSONObject()
                    .put("id", "fixture-sleep-$i")
                    .put("kind", "sleep")
                    .put("title", getString(R.string.ui_sleep))
                    .put("date", date)
                    .put("value", listOf(7.2, 6.8, 8.0, 7.5, 6.5, 7.8, 7.4)[i])
                    .put("unit", getString(R.string.ui_h))
                    .put("source", getString(R.string.ui_fictional_example_device_a))
            )
            store.put(
                JSONObject()
                    .put("id", "fixture-steps-$i")
                    .put("kind", "steps")
                    .put("title", getString(R.string.ui_steps))
                    .put("date", date)
                    .put("value", 4200 + i * 350)
                    .put("unit", getString(R.string.ui_steps_2))
                    .put(
                        "source",
                        getString(R.string.ui_fictional_example_see_health_connect_for),
                    )
            )
        }
        store.put(
            JSONObject()
                .put("id", "fixture-meal")
                .put("kind", "meal")
                .put("title", getString(R.string.ui_oatmeal_with_berries))
                .put("note", getString(R.string.ui_prepare_groceries))
                .put("source", getString(R.string.ui_fictional_example))
        )
    }
}
