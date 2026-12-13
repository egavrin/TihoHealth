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
import androidx.core.view.doOnNextLayout
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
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
    internal val sourceLabel = SourceLabels(this)
    internal val links = CareLinks(this)
    internal val nextSteps = NextSteps(this)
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
    internal val onConversation get() = page == 0
    private val feed = JournalFeed(this)
    private var returnSection = -1
    private var reveal: String? = null
    private var atEnd = true
    private var restoreEditor = false

    internal fun openSection(section: Int) {
        finishWelcome()
        forgetReceipt()
        returnSection = -1
        if (section == 3) settingsPart = ""
        page = section
        render()
    }

    internal fun showConversation(message: String? = null, edit: Boolean = false) {
        if (page != 0) returnSection = page
        finishWelcome()
        page = 0
        reveal = message
        restoreEditor = edit
        atEnd = true
        render()
    }

    private fun backToSection() {
        if (page == 3 && settingsPart.isNotBlank()) {
            chooseSettings("")
            return
        }
        page = if (page == 0 && returnSection > 0) returnSection else 0
        returnSection = -1
        render()
    }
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
                backToSection()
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
    internal val sources = SourceControls(this)
    private val updater=Updater(this)
    internal fun sourcesChanged() {
        if (!isFinishing && !isDestroyed && !assistant.isOpen() && currentFocus !is EditText && !copying) render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPart = savedInstanceState?.getString("settingsPart").orEmpty()
        page = savedInstanceState?.getInt("page") ?: 0
        returnSection = savedInstanceState?.getInt("returnSection", -1) ?: -1
        atEnd = savedInstanceState?.getBoolean("atEnd", true) ?: true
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
            assistant.releaseIdleDocument()
            Reminders.resume(this, store)
            DocumentQueue.reconcile(this)
            AgentJobs.reconcile(this)
            inbox.recover()
        }
        store.purgeUnusedMedia()
        val lightBars =
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        tts = android.speech.tts.TextToSpeech(this) {}
        render()
        // Keep the editor, its selection and the IME alive as background work advances.
        var seen = AgentJobs.updates.value to DocumentQueue.updates.value
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AgentJobs.updates.combine(DocumentQueue.updates) { a, d -> a to d }.conflate().collect { next ->
                    if (seen == next) return@collect
                    seen = next
                    refreshJournal()
                }
            }
        }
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
                    page = 0
                    render()
                }
                inbox.receive(incoming, sender)
                setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
            }
        }
    }

    private var playback: AlertDialog? = null

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("settingsPart",settingsPart)
        outState.putInt("page", page)
        outState.putInt("returnSection", returnSection)
        outState.putBoolean("atEnd", atEnd)
        rememberPosition()
        outState.putIntArray("offsets", offsets)
        timelinePosition.save(outState)
        outState.putBoolean("deskOpen", assistant.isOpen())
        outState.putBoolean("visitOpen", visitNote.visible)
        super.onSaveInstanceState(outState)
    }

    private var renderedZone = ZoneId.systemDefault()
    private var renderedDay = LocalDate.now()

    override fun onStart() {
        super.onStart()
        updater.enter()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // This activity handles folds itself to keep the recorder and keyboard alive.
        refreshJournal()
    }

    /** Reflow only the history. Keep the same entry in view across a fold or worker update. */
    private fun refreshJournal() {
        if (page != 0 || welcoming || !::body.isInitialized) return
        val scroller = pageScroll ?: return
        val follow = atEnd
        val y = scroller.scrollY
        val anchor = if (follow) null else (0 until body.childCount).asSequence()
            .map(body::getChildAt).firstOrNull { it.tag is String && it.bottom > y + dp(24) }
        val id = anchor?.tag as? String
        val delta = y - (anchor?.top ?: 0)
        val content = body
        content.removeAllViews()
        feed.render(content,id)
        content.doOnNextLayout {
            if (scroller === pageScroll) {
                val restored = id?.let { content.findViewWithTag<View>(it) }
                val target = if (restored == null) y else restored.top + delta.coerceAtMost(restored.height/2)
                scroller.scrollTo(0,if (follow) content.height else target)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        sources.resume()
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
        updater.leave()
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
            setOnApplyWindowInsetsListener { v,insets ->
                v.visibility=if(insets.isVisible(WindowInsets.Type.ime())) View.GONE else View.VISIBLE
                insets
            }
            addView(text(r.label, 15f, Paper.ink, true).apply {
                maxLines=2
                ellipsize=android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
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
            item.optBoolean("calendarMissing") -> words("В календаре больше нет этого визита","No longer listed in the calendar")
            !item.has("state") -> ""
            item.optString("state") == "done" -> getString(R.string.ui_done)
            item.optString("kind") == "task" && item.has("remindAt") ->
                if (item.optLong("remindAt") < System.currentTimeMillis()) getString(R.string.ui_overdue)
                else if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    words("Уведомления выключены","Notifications off")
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
        upToToday.isEnabled = page != 0 || returnSection > 0
        renderedZone = ZoneId.systemDefault()
        renderedDay = LocalDate.now()
        val root = column().apply { setBackgroundColor(cream) }
        val controls = JournalDock(this)
        dock = controls
        applyBars(root)
        setContentView(root)
        root.addView(journalHeader(upToToday.isEnabled, page == 0 && welcoming, page == 1, ::backToSection))
        rule(root, 0, 0)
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
        if (page == 0 && !welcoming && scroller != null) {
            val wanted = reveal
            reveal = null
            val content = body
            val follow = atEnd
            scroller.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (atEnd && scroller === pageScroll) scroller.scrollTo(0, content.height)
            }
            scroller.post {
                if (scroller !== pageScroll) return@post
                val item = wanted?.let { content.findViewWithTag<View>(it) }
                scroller.scrollTo(0, when {
                    item != null && item !== content.getChildAt(content.childCount - 1) -> item.top - dp(8)
                    follow -> content.height
                    else -> offset
                })
                fun position() { atEnd = scroller.scrollY + scroller.height >= content.height - dp(24) }
                position()
                scroller.setOnScrollChangeListener { _, _, _, _, _ -> position() }
            }
        } else if (offset > 0 && !(page == 0 && welcoming)) scroller?.post { scroller.scrollTo(0, offset) }
        if (restoreEditor) controls.focusEditor()
        restoreEditor = false
    }

    private fun today() {
        if (welcoming) {
            if (resources.configuration.fontScale > 1.32f) body.addView(languageRow(compact = true))
            welcome(body)
        } else feed.render(body, reveal)
    }

    internal fun goToTimeline() {
        timelinePosition.reset()
        openSection(1)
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

    internal fun chooseEntry() {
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

    internal fun saveProposal(record:JSONObject,step:NextStep?) {
        store.put(record)
        if (step==null) { refresh(); return }
        val id=record.getString("id")
        val saved=record.optString("modifiedAt")
        val message = if (record.optString("kind")=="task" && record.has("remindAt"))
            getString(R.string.ui_reminder_created) else words("Сохранено","Saved")
        offerUndo(message) {
            val all=store.records()
            val row=all.find { it.optString("id")==id }
            if (row==null || row.optString("modifiedAt")!=saved || all.any { it.optString("sourceId")==id }) false
            else { store.remove(id); true }
        }
    }

    private fun requestReminderAccess(record: JSONObject) {
        if (!Reminders.supported(record) || Reminders.time(record)?.isAfter(Instant.now()) != true ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) return
        askPermission(Manifest.permission.POST_NOTIFICATIONS, denied = {
            refresh()
            toast(words("План сохранён. Уведомления выключены.", "Plan saved. Notifications are off."))
        }) {
            refresh()
            toast(getString(R.string.ui_reminders_enabled))
        }
    }

    /** Called only from an explicit Set reminder button with a visible date, time and source. */
    internal fun acceptReminder(plan: JSONObject, step: NextStep.FollowUp) {
        if (!nextSteps.valid(step)) return staleStep()
        val local = LocalDate.parse(plan.getString("date")).atTime(LocalTime.parse(plan.getString("plannedTime")))
        val offset = ZoneId.systemDefault().rules.getValidOffsets(local).singleOrNull()
        val at = offset?.let { local.toInstant(it) }
        if (at == null || !at.isAfter(Instant.now())) {
            toast(getString(if (at==null) R.string.ui_the_clocks_change_at_this_time else R.string.ui_this_time_has_passed_choose_another))
            editor("task",plan,step)
            return
        }
        plan.remove("plannedTime")
        plan.put("kind","task").put("remindAt",at.toEpochMilli())
        saveProposal(plan,step)
        requestReminderAccess(plan)
    }

    internal fun editor(kind: String, existing: JSONObject? = null, step:NextStep?=null) {
        val form = column().apply { setPadding(dp(20), dp(4), dp(20), dp(16)) }
        val reminder = step is NextStep.FollowUp && kind=="task"
        if(step!=null) {
            form.addView(text(if(kind == "routine")
                words("Сохранится план на выбранный день. Приём пищи не добавится.","This saves a plan for the chosen day. No food will be logged.")
                else JournalContext.text(step.source),15f,Paper.muted))
        }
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
                if(step is NextStep.FollowUp) existing?.optString("date").orEmpty()
                else existing?.let(VisitTime::day) ?: LocalDate.now().toString(),
            )
        date.apply {
            isFocusable = false
            isClickable = true
            setOnClickListener {
                val initial = date.text.toString().takeIf { it.isNotBlank() }?.let(LocalDate::parse) ?: LocalDate.now()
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
        if (step is NextStep.FollowUp && date.text.isBlank()) {
            form.addView(row().apply {
                for (d in 0L..1L) {
                    val name=if(d==0L) words("Сегодня","Today") else words("Завтра","Tomorrow")
                    addView(button(name) { date.setText(LocalDate.now().plusDays(d).toString()) }, LinearLayout.LayoutParams(0,-2,1f))
                }
            })
        }
        var upcoming = existing?.optString("upcomingVisitId")?.takeIf { it.isNotBlank() }
        val waiting = kind=="result" || (existing!=null && CareLinks.waiting(existing))
        if(waiting) links.visitPicker(form,upcoming) { upcoming=it }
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
            if (reminder)
                existing?.optString("plannedTime")?.takeIf { it.isNotBlank() }?.let(LocalTime::parse)
            else if (kind == "task")
                existing?.let(VisitTime::instant)?.atZone(ZoneId.systemDefault())?.toLocalTime()
            else null
        if (alertTime!=null || reminder) {
            val initial=alertTime ?: LocalTime.of(9,0)
            val editTime =
                action(
                    if (alertTime!=null) getString(R.string.remind_around, initial.toString()) else words("Выбрать время напоминания","Choose reminder time"),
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
                .setTitle(if (reminder) getString(R.string.ui_reminder) else kindLabel(kind))
                .setView(ScrollView(this).apply { addView(form) })
                .setNegativeButton(getString(R.string.ui_cancel), null)
                .setPositiveButton(getString(R.string.ui_save), null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                if(reminder && date.text.isBlank()) {
                    toast(words("Выберите дату напоминания","Choose a reminder date"))
                    return@setOnClickListener
                }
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
                r.remove("plannedTime")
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
                if(reminder && alertTime==null) {
                    toast(words("Выберите время напоминания","Choose a reminder time"))
                    return@setOnClickListener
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
                if(waiting) {
                    if (upcoming==null) r.remove("upcomingVisitId") else r.put("upcomingVisitId",upcoming)
                }
                fun saveEntry() {
                    if (step!=null && !nextSteps.valid(step)) {
                        dialog.dismiss()
                        staleStep()
                        return
                    }
                    if (waiting && upcoming!=null) nextSteps.visitSelected()
                    saveProposal(r,step)
                    dialog.dismiss()
                    requestReminderAccess(r)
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

    internal fun showPhoto(file: File) {
        val picture = BitmapFactory.decodeFile(file.absolutePath) ?: return toast(getString(R.string.ui_photo_unavailable))
        AlertDialog.Builder(this)
            .setView(ImageView(this).apply {
                setImageBitmap(picture)
                adjustViewBounds = true
                contentDescription = words("Фотография","Photograph")
            })
            .setPositiveButton(R.string.ui_close,null)
            .show()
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
        if (r.optString("id").startsWith("hc-")) {
            content.addView(action(words("Проверить в Health Connect","Check in Health Connect"),R.drawable.ic_pulse) {
                sources.openHealth()
            })
        } else content.addView(text(words("Источник · ", "Source · ") +
            sourceLabel(r).ifBlank { getString(R.string.ui_manual_entry) },14f,muted))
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
                            else showPhoto(f)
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
                .filter { it.optString("visitId") == r.optString("id") || it.optString("upcomingVisitId")==r.optString("id") }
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
            if (!r.has("sourceId")) content.addView(action(words("Изменить категорию", "Change category"),R.drawable.ic_write) {
                d.dismiss()
                changeCategory(r)
            })
            if (r.has("transcript")) {
                content.addView(text(r.getString("transcript"),17f).apply { setTextIsSelectable(true) })
                content.addView(action(words("Исправить текст","Correct transcript"),R.drawable.ic_write) {
                    d.dismiss()
                    correctTranscript(r)
                })
            }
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
        val copy=JSONObject(r.toString()).apply {
            for(key in listOf("id","userEdited","modifiedAt","remindAt","state","sourceId","relatedIds",
                "agent","agentEpoch","eventView","originalText","transcript","sentAt","reply","audio","offerHidden")) remove(key)
            put("captureId",java.util.UUID.randomUUID().toString())
            put("date", LocalDate.now().toString())
            put("source", getString(R.string.ui_repeated_saved_meal))
        }
        store.put(copy)
        offerUndo(getString(R.string.ui_added_for_today) + copy.optString("title")) {
            store.undoCapture(listOf(copy))
        }
    }

    internal fun upcomingVisit(): JSONObject? =
        store
            .records()
            .filter {
                it.optString("kind") == "visit" &&
                    it.optString("state") != "done" && !it.optBoolean("calendarMissing") &&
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
                        it.optString("state") != "done" && !it.optBoolean("calendarMissing") &&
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
            diary.addView(heading(visit.optString("title"), 25f).apply {
                isFocusable=true
                minHeight=dp(48)
                setOnClickListener { detail(visit) }
            })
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
        diary.addView(action(
                if (SourceSync.enabled(this, SourceSync.CALENDAR)) words("Настроить календарь", "Calendar settings")
                else getString(R.string.ui_find_visits_in_calendar),
                R.drawable.ic_calendar,
            ) { sources.calendar() })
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
        documents.addView(action(words("Жду результат","Track a pending result"),R.drawable.ic_plus) { editor("result") })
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

    private var settingsPart = ""
    private fun chooseSettings(part: String) {
        settingsPart = part
        pageScroll?.scrollTo(0,0)
        render()
    }

    private fun settings() {
        val title = when (settingsPart) {
            "sources" -> words("Источники", "Sources")
            "agent" -> words("Что видит Тихо", "What Tiho can use")
            "data" -> words("Данные и приватность", "Data and privacy")
            "about" -> words("О приложении", "About Tiho")
            else -> getString(R.string.settings)
        }
        body.addView(heading(title, 33f))
        val local = body
        val data = body
        if (settingsPart.isBlank()) {
            body.addView(languageRow())
            body.addView(agentStatus())
            rule(body, 12, 10)
            fun part(id: String, label: String, icon: Int) {
                body.addView(action(label,icon) { chooseSettings(id) })
            }
            part("agent",words("Помощник и память","Assistant and memory"), R.drawable.ic_sun)
            part("sources",words("Календарь и Health Connect","Calendar and Health Connect"),R.drawable.ic_calendar)
            part("data",words("Данные и приватность","Data and privacy"), R.drawable.ic_book)
            part("about",words("Обновления и справка","Updates and help"),R.drawable.ic_dots)
            return
        }
        if (settingsPart == "sources") {
            sources.rows(body)
            return
        }
        if (settingsPart == "agent") {
            agentSettings(body)
            return
        }
        if (settingsPart == "data") {
            data.addView(heading(getString(R.string.ui_show_on_today), 23f))
            listOf(
                    "mind" to getString(R.string.ui_well_being),
                    "movement" to getString(R.string.ui_sleep_and_movement),
                    "food" to getString(R.string.ui_food_and_routines),
                    "care" to getString(R.string.ui_care),
                )
                .forEach { (key, label) ->
                    data.addView(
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
            rule(data)
            if (
                store.records().any {
                    it.optString("id").startsWith("calendar-") &&
                        !it.optBoolean("userEdited") &&
                        it.optString("state") != "done"
                }
            )
                data.addView(action(getString(R.string.ui_remove_previous_calendar_imports)) { removeCalendarImports() })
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
                                SourceSync.schedule(this)
                                UpdateJobs.clear(this)
                                render()
                                toast(getString(R.string.ui_local_data_deleted))
                            }
                            .show()
                    }
                    .apply { setTextColor(Paper.error) }
            )
            return
        }
        local.addView(action(getString(R.string.welcome_repeat)) {
            prefs.edit().putBoolean("welcomeSeen",false).apply()
            page = 0
            offsets[0] = 0
            render()
        })
        local.addView(heading(getString(R.string.ui_tiho_1_s, BuildConfig.VERSION_NAME), 22f))
        updater.settings(local)
        local.addView(
            text(
                getString(R.string.ui_open_source_apache_2_0_nthis),
                14f,
                muted,
            )
        )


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
                agentDisclosure(verify = true),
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
                .setPositiveButton(words("Подключить", "Connect"), null)
        if (saved)
            builder.setNeutralButton(getString(R.string.ui_remove_key)) { _, _ ->
                AgentJobs.disable(this)
                AgentJobs.resetFileAccess(this)
                Vault(this).clear()
                getSharedPreferences("assistant", 0)
                    .edit()
                    .remove("fastFood")
                    .remove("transcribeOnStop")
                    .remove("onlineQuestions")
                    .remove("documentOrigins")
                    .remove("includeMemories")
                    .apply()
                render()
            }
        val d = builder.create()
        d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        var verification: Job? = null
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
                verification = lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { Cloud.verify(value) }
                        if (!d.isShowing) return@launch
                        DocumentQueue.revoke(this@MainActivity)
                        AgentJobs.resetFileAccess(this@MainActivity)
                        Vault(this@MainActivity).save(value)
                        AgentJobs.disable(this@MainActivity)
                        AgentJobs.enable(this@MainActivity)
                        if (saved)
                            getSharedPreferences("assistant", 0)
                                .edit()
                                .remove("fastFood")
                                .remove("transcribeOnStop")
                                .remove("onlineQuestions")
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
        d.setOnDismissListener { verification?.cancel();key.setText("") }
        d.show()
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
                resources.getQuantityString(R.plurals.remove_imported_visits, imported.size, imported.size)
            )
            .setNegativeButton(getString(R.string.ui_cancel), null)
            .setPositiveButton(getString(R.string.ui_remove_from_tiho)) { _, _ ->
                SourceSync.disconnect(this,SourceSync.CALENDAR)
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
