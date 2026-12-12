package app.tiho.health

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.*
import android.text.InputType
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
    internal val assistant = CompanionDesk(this)

    fun speakAnswer(value: String) {
        val engine = tts
        if (
            engine == null ||
                engine.setLanguage(Locale.forLanguageTag("ru-RU")) < 0 ||
                engine.speak(
                    value.take(3900),
                    android.speech.tts.TextToSpeech.QUEUE_FLUSH,
                    null,
                    "assistant",
                ) == android.speech.tts.TextToSpeech.ERROR
        )
            toast("Проверьте русский голос в настройках синтеза речи Android.")
    }

    fun refresh() = render()

    fun withKey(action: (String) -> Unit) {
        val key = Vault(this).read()
        if (key != null) action(key) else aiSettings { Vault(this).read()?.let(action) }
    }

    private var page = 0
    private val ink = Color.rgb(30, 58, 54)
    private val muted = Color.rgb(102, 119, 112)
    private val cream = Color.rgb(247, 247, 239)
    private val teal = Color.rgb(28, 102, 88)
    private val pale = Color.rgb(226, 236, 222)
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var currentPhoto: File? = null
    private var currentAudio: File? = null
    private var recorder: MediaRecorder? = null
    private var tts: android.speech.tts.TextToSpeech? = null
    private val pickPhoto =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                runCatching {
                        val dir = File(filesDir, "sources").apply { mkdirs() }
                        val f = File(dir, "${UUID.randomUUID()}.jpg")
                        contentResolver.openInputStream(it).use { input ->
                            requireNotNull(input)
                            val bitmap =
                                BitmapFactory.decodeStream(input)
                                    ?: error("Не удалось открыть изображение")
                            val scale = minOf(1f, 1800f / maxOf(bitmap.width, bitmap.height))
                            val resized =
                                Bitmap.createScaledBitmap(
                                    bitmap,
                                    (bitmap.width * scale).toInt(),
                                    (bitmap.height * scale).toInt(),
                                    true,
                                )
                            f.outputStream().use { output ->
                                resized.compress(Bitmap.CompressFormat.JPEG, 85, output)
                            }
                        }
                        currentPhoto
                            ?.takeIf { old ->
                                store.records().none { r -> r.optString("photo") == old.name }
                            }
                            ?.delete()
                        currentPhoto = f
                        toast("Фото прикреплено. После сохранения в записи останется копия.")
                    }
                    .onFailure { toast("Не удалось прочитать фото") }
            }
        }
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
                        toast("Экспорт сохранён. Ключ AI не включён")
                    }
                    .onFailure { toast("Экспорт не сохранён") }
            }
        }
    private var permissionAction: (() -> Unit)? = null
    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) permissionAction?.invoke()
            else toast("Доступ не разрешён. Ручной ввод доступен")
            permissionAction = null
        }
    val healthPermission =
        registerForActivityResult(
            androidx.health.connect.client.PermissionController
                .createRequestPermissionResultContract()
        ) { granted ->
            if (granted.containsAll(HealthImport.permissions)) importHealth()
            else toast("Доступ неполный. Вы можете вводить записи вручную")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = savedInstanceState?.getInt("page") ?: 0
        store = Store(this)
        if (savedInstanceState == null) Reminders.resume(this, store)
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
        if (intent.action == "android.intent.action.VIEW_PERMISSION_USAGE")
            AlertDialog.Builder(this)
                .setTitle("Конфиденциальность Health Connect")
                .setMessage(
                    "Тихо читает сон, шаги и тренировки только при вашем импорте. Данные сохраняются локально, не передаются AI без отдельного согласия и не используются для рекламы. Разрешения можно отозвать в Health Connect; импортированные копии удаляются в Настройках → Удалить все данные."
                )
                .setPositiveButton("Понятно", null)
                .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleEntry(intent, currentCaller)
    }

    private fun handleEntry(incoming: Intent, sender: ComponentCaller) {
        when (incoming.action) {
            "app.tiho.health.WEEK" -> Insights.show(this, 7)
            Reminders.OPEN_VISIT -> {
                val id = incoming.getStringExtra("id")
                val visit =
                    store.records().find {
                        it.optString("kind") == "visit" && it.optString("id") == id
                    }
                if (visit != null) detail(visit) else toast("Встреча больше не найдена")
                setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
            }
            Intent.ACTION_SEND,
            Intent.ACTION_SEND_MULTIPLE -> {
                page = 2
                render()
                inbox.receive(incoming, sender)
                setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
            }
        }
    }

    private var playback: AlertDialog? = null

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page", page)
        outState.putBoolean("deskOpen", assistant.isOpen())
        super.onSaveInstanceState(outState)
    }

    private var renderedZone = ZoneId.systemDefault()
    private var renderedDay = LocalDate.now()

    override fun onResume() {
        super.onResume()
        if (renderedZone != ZoneId.systemDefault() || renderedDay != LocalDate.now()) render()
        assistant.resumeRecordingDraft()
    }

    override fun onStop() {
        assistant.pauseRecording()
        playback?.dismiss()
        tts?.stop()
        super.onStop()
    }

    internal fun listen(file: File) {
        playback?.dismiss()
        val player = MediaPlayer()
        val dialog =
            AlertDialog.Builder(this)
                .setTitle("Голосовая запись")
                .setMessage("Воспроизведение на устройстве")
                .setPositiveButton("Остановить", null)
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
            toast("Не удалось воспроизвести запись")
            true
        }
        player.setOnPreparedListener { if (dialog.isShowing) it.start() }
        runCatching {
                player.setDataSource(file.absolutePath)
                player.prepareAsync()
            }
            .onFailure {
                dialog.dismiss()
                toast("Запись недоступна")
            }
    }

    override fun onDestroy() {
        recorder?.runCatching {
            stop()
            release()
        }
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
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, dp(3), 0, dp(3))
        }

    internal fun button(label: String, solid: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(if (solid) Color.WHITE else teal)
            background = bg(if (solid) teal else pale, 16)
            setPadding(dp(12), dp(5), dp(12), dp(5))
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

    private fun section(parent: LinearLayout, title: String, subtitle: String? = null) {
        parent.addView(text(title, 23f, ink, true).apply { setPadding(0, dp(12), 0, dp(8)) })
        subtitle?.let { parent.addView(text(it, 14f, muted)) }
    }

    fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    }

    fun runJob(message: String, cancellable: Boolean = false, job: suspend () -> Unit) {
        val dialog = AlertDialog.Builder(this).setMessage(message).setCancelable(false).create()
        var task: Job? = null
        if (cancellable)
            dialog.setButton(AlertDialog.BUTTON_NEGATIVE, "Отмена") { _, _ -> task?.cancel() }
        dialog.show()
        task =
            lifecycleScope.launch {
                try {
                    job()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiFailure) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Запрос не выполнен")
                        .setMessage(e.message)
                        .setPositiveButton("Понятно", null)
                        .show()
                } catch (e: Exception) {
                    if (
                        e is java.net.UnknownHostException ||
                            e is java.net.SocketException ||
                            e is java.net.SocketTimeoutException ||
                            e is javax.net.ssl.SSLException
                    ) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Запрос не выполнен")
                            .setMessage(
                                if (e is java.net.SocketTimeoutException)
                                    "Ответ не пришёл вовремя. Автоматического повтора не будет."
                                else
                                    "Проверьте подключение к интернету. Повторите запрос, когда связь восстановится."
                            )
                            .setPositiveButton("Понятно", null)
                            .show()
                    } else toast(e.message ?: "Не удалось выполнить действие")
                } finally {
                    dialog.dismiss()
                }
            }
    }

    internal fun askPermission(name: String, action: () -> Unit) {
        if (checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED) action()
        else {
            permissionAction = action
            permission.launch(name)
        }
    }

    internal fun dateLabel(date: String) =
        runCatching {
                LocalDate.parse(date)
                    .format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")))
            }
            .getOrDefault(date)

    internal fun kindLabel(kind: String) =
        mapOf(
            "mood" to "Самочувствие",
            "journal" to "Дневник",
            "sleep" to "Сон",
            "steps" to "Шаги",
            "activity" to "Движение",
            "meal" to "Еда",
            "routine" to "Ритуал",
            "visit" to "Встреча",
            "source" to "Итоги визита",
            "task" to "Следующий шаг",
            "result" to "Результат",
            "practice" to "Практика",
            "stress" to "Напряжение",
            "energy" to "Энергия",
            "lab" to "Анализ",
            "labSource" to "Документ",
        )[kind] ?: kind

    internal fun visibleNote(r: JSONObject) =
        if (r.optString("id").startsWith("hc-"))
            r.optString("note").substringBefore(" Исходная запись:")
        else r.optString("note")

    internal fun stateLabel(state: String) =
        when (state) {
            "waiting" -> "Ожидание · без срока"
            "done" -> "Завершено"
            else -> "Запланировано"
        }

    private fun enabled(domain: String) = prefs.getBoolean(domain, true)

    private fun domain(r: JSONObject) =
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

    private fun render() {
        renderedZone = ZoneId.systemDefault()
        renderedDay = LocalDate.now()
        val root = column().apply { setBackgroundColor(cream) }
        root.setOnApplyWindowInsetsListener { v, i ->
            val bars =
                i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(
                bars.left,
                bars.top,
                bars.right,
                maxOf(bars.bottom, i.getInsets(WindowInsets.Type.ime()).bottom),
            )
            i
        }
        setContentView(root)
        val top = row().apply { setPadding(dp(24), dp(12), dp(24), dp(4)) }
        top.addView(text("тихо", 28f, teal, true), LinearLayout.LayoutParams(0, -2, 1f))
        if (page == 0 && enabled("food")) {
            val meals =
                button("Мои блюда") { meals() }
                    .apply {
                        val icon = getDrawable(R.drawable.meal_plate)?.mutate()
                        icon?.setBounds(0, 0, dp(27), dp(27))
                        setCompoundDrawablesRelative(icon, null, null, null)
                        compoundDrawablePadding = dp(6)
                        background = bg(Color.WHITE, 20)
                        stateListAnimator = null
                        setPadding(dp(9), dp(4), dp(13), dp(4))
                    }
            top.addView(meals, LinearLayout.LayoutParams(-2, -2))
        } else top.addView(text("ЛИЧНОЕ ПРОСТРАНСТВО", 10f, muted, true))
        root.addView(top)
        body = column().apply { setPadding(dp(24), dp(8), dp(24), if (page == 1) 0 else dp(24)) }
        val pane =
            if (page == 1) body
            else
                ScrollView(this).apply {
                    isFillViewport = true
                    clipToPadding = false
                    addView(body)
                }
        root.addView(pane, LinearLayout.LayoutParams(-1, 0, 1f))
        when (page) {
            0 -> today()
            1 -> timeline()
            2 -> care()
            else -> settings()
        }
        val nav =
            row().apply {
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setBackgroundColor(cream)
            }
        listOf("Сегодня", "Лента", "Забота", "Настройки").forEachIndexed { i, label ->
            val item =
                column().apply {
                    gravity = Gravity.CENTER
                    background = if (i == page) bg(pale, 16) else null
                    contentDescription = label
                    setOnClickListener {
                        page = i
                        render()
                    }
                }
            item.addView(
                NavigationIcon(this, i, if (i == page) teal else muted),
                LinearLayout.LayoutParams(dp(24), dp(24)),
            )
            item.addView(
                text(label, 11f, if (i == page) teal else muted).apply { gravity = Gravity.CENTER }
            )
            nav.addView(
                item,
                LinearLayout.LayoutParams(0, dp(60), 1f).apply {
                    leftMargin = dp(3)
                    rightMargin = dp(3)
                },
            )
        }
        root.addView(nav)
    }

    private fun today() {
        val now = LocalDate.now()
        val records = store.records().filter { enabled(domain(it)) }
        body.addView(
            text(
                now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru")))
                    .uppercase(Locale.forLanguageTag("ru")),
                11f,
                muted,
                true,
            )
        )
        assistant.shortcuts(body, enabled("food"))
        val showAdd = TodayOverview(this, records).render(body) { chooseEntry() }
        if (enabled("mind")) {
            val last =
                records.lastOrNull {
                    it.optBoolean("quickMood") &&
                        it.optString("kind") == "mood" &&
                        it.optString("date") == now.toString() &&
                        it.optString("value").isNotBlank()
                }
            card(body) {
                val heading = row()
                heading.addView(
                    text("Самочувствие", 18f, ink, true),
                    LinearLayout.LayoutParams(0, -2, 1f),
                )
                heading.addView(
                    text(if (last == null) "С заметкой  ＋" else "Изменить  ›", 14f, teal, true)
                        .apply {
                            gravity = Gravity.CENTER
                            minHeight = dp(44)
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
                                            .put("title", "Как я сейчас")
                                            .put("source", "Ручная запись")
                                            .put("quickMood", true)
                                            .put("unit", "/ 5")
                                store.put(entry.put("value", score.toString()))
                                render()
                                toast("Самочувствие · $score из 5")
                            }
                            .apply {
                                contentDescription = "Самочувствие $score из 5"
                                isSelected = selected
                            },
                        LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                            if (score != 1) leftMargin = dp(6)
                        },
                    )
                }
                addView(scores)
                val ends = row()
                ends.addView(text("Тяжело", 12f, muted), LinearLayout.LayoutParams(0, -2, 1f))
                ends.addView(text("Отлично", 12f, muted))
                addView(ends)
            }
        }
        val links = row().apply { setPadding(0, 0, 0, dp(6)) }
        if (enabled("mind"))
            links.addView(
                button("Тихая пауза") { timer() },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) },
            )
        links.addView(
            button("Динамика и закономерности") { Insights.show(this) },
            LinearLayout.LayoutParams(0, -2, 1.35f),
        )
        body.addView(links)
        if (showAdd) body.addView(button("+  Добавить запись", true) { chooseEntry() })
        body.addView(
            text("Наблюдения помогают помнить, но не объясняют причины самочувствия.", 11f, muted)
        )
    }

    private fun timeline() {
        section(body, "Ваша лента", "Наблюдения, источники и решения — вместе")
        body.addView(button("+  Добавить запись", true) { chooseEntry() })
        val records =
            store
                .records()
                .asReversed()
                .sortedWith(
                    compareByDescending<JSONObject> { VisitTime.day(it) }
                        .thenByDescending { it.optString("modifiedAt") }
                )
        if (records.isEmpty())
            card(body) {
                addView(text("История начнётся с малого", 23f, ink, true))
                addView(text("Запишите сон, настроение или то, что хотите сохранить.", 15f, muted))
            }
        else Timeline(this, records).populate(body)
    }

    internal fun recordedDate(r: JSONObject): String =
        when (r.optString("kind")) {
            "lab" ->
                r.optString("resultDate").takeIf { it.isNotBlank() }?.let { dateLabel(it) }
                    ?: "Дата не указана"
            "visit" -> dateLabel(VisitTime.day(r)) + VisitTime.label(r)
            "labSource" -> "Загружено " + dateLabel(r.optString("date"))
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
            .setTitle("Что сохранить?")
            .setItems(kinds.map { kindLabel(it) }.toTypedArray()) { _, i -> editor(kinds[i]) }
            .setNegativeButton("Отмена", null)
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
                "mood" to "Как я сейчас",
                "sleep" to "Сон",
                "steps" to "Шаги",
                "activity" to "Прогулка",
                "routine" to "Подготовить продукты",
                "visit" to "Визит",
                "result" to "Ожидание результата",
            )
        val title =
            input(form, "Название", existing?.optString("title") ?: defaults[kind].orEmpty())
        val date =
            input(
                form,
                "Дата · нажмите, чтобы выбрать",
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
        val value =
            if (kind in listOf("sleep", "steps", "activity", "mood"))
                input(
                        form,
                        when (kind) {
                            "sleep" -> "Часы сна"
                            "steps" -> "Шаги"
                            "activity" -> "Минуты"
                            else -> "Самочувствие от 1 до 5 · необязательно"
                        },
                        existing?.optString("value").orEmpty(),
                    )
                    .apply {
                        inputType =
                            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    }
            else null
        val clock = if (kind == "visit") VisitTimeEditor(this, form, existing) else null
        val portion = if (kind == "meal") PortionEditor(this, form, existing) else null
        val note = input(form, "Личная заметка", existing?.optString("note").orEmpty(), true)
        val dialog =
            AlertDialog.Builder(this)
                .setTitle(kindLabel(kind))
                .setView(ScrollView(this).apply { addView(form) })
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val valid =
                    runCatching {
                            LocalDate.parse(date.text.toString())
                            require(title.text.isNotBlank())
                            if (kind in listOf("sleep", "steps", "activity"))
                                require(value?.text?.isNotBlank() == true)
                            val n =
                                value
                                    ?.text
                                    ?.toString()
                                    ?.takeIf { it.isNotBlank() }
                                    ?.replace(',', '.')
                                    ?.toDouble()
                            if (n != null) {
                                require(n >= 0)
                                if (kind == "sleep") require(n <= 24)
                                if (kind == "mood") require(n in 1.0..5.0)
                            }
                            true
                        }
                        .getOrDefault(false)
                if (!valid) {
                    toast("Проверьте название, дату и значение")
                    return@setOnClickListener
                }
                val r = existing?.let { JSONObject(it.toString()) } ?: JSONObject()
                r.put("kind", kind)
                    .put("title", title.text.toString())
                    .put("date", date.text.toString())
                    .put("note", note.text.toString())
                    .put("source", existing?.optString("source") ?: "Ручная запись")
                if (
                    existing != null &&
                        (existing.optString("source").startsWith("Health Connect") ||
                            existing.optString("id").startsWith("hc-") ||
                            existing.optString("id").startsWith("calendar-"))
                ) {
                    r.put("userEdited", true)
                    r.put(
                        "source",
                        "Ручная правка · исходный источник: " +
                            existing.optString("originalSource", existing.optString("source")),
                    )
                    r.put(
                        "originalSource",
                        existing.optString("originalSource", existing.optString("source")),
                    )
                }
                value?.let {
                    r.put("value", it.text.toString().replace(',', '.'))
                        .put(
                            "unit",
                            when (kind) {
                                "sleep" -> "ч"
                                "steps" -> "шагов"
                                "activity" -> "мин"
                                else -> "/ 5"
                            },
                        )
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
                        kind == "visit" &&
                            VisitTime.reminder(r)?.isAfter(Instant.now()) == true &&
                            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                android.content.pm.PackageManager.PERMISSION_GRANTED
                    )
                        askPermission(Manifest.permission.POST_NOTIFICATIONS) {
                            toast("Напоминания разрешены")
                        }
                }
                if (portion != null) {
                    try {
                        portion.saveTo(r)
                    } catch (e: IllegalArgumentException) {
                        toast(e.message ?: "Проверьте значения")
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
                ?: return toast("Эта запись уже удалена")
        if (r.optString("kind") in setOf("lab", "labSource")) return labs.detail(r)
        val content = column().apply { setPadding(dp(20), dp(8), dp(20), dp(20)) }
        content.addView(text("${kindLabel(r.optString("kind"))} · ${recordedDate(r)}", 13f, muted))
        if (r.optString("kind") == "visit") {
            content.addView(text(VisitTime.description(r), 14f, teal, true))
            val notifications = getSystemService(NotificationManager::class.java)
            if (
                VisitTime.reminder(r)?.isAfter(Instant.now()) == true &&
                    (!notifications.areNotificationsEnabled() ||
                        notifications.getNotificationChannel("care")?.importance ==
                            NotificationManager.IMPORTANCE_NONE)
            ) {
                content.addView(
                    button("Уведомления выключены · настроить") {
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
                            toast("Откройте настройки уведомлений для Тихо")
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
                        if (it.optString("state") == "done") "Визит завершён"
                        else "Встреча в дневнике"
                    content.addView(text("$schedule · ${recordedDate(it)}", 14f, teal, true))
                    content.addView(text("Текст на момент сохранения", 12f, muted))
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
        if (visibleNote(r).isNotBlank() || r.optString("kind") != "meal")
            content.addView(text(visibleNote(r).ifBlank { "Без заметки" }, 17f))
        content.addView(text("Источник: ${r.optString("source","Ручная запись")}", 12f, muted))
        if (r.has("state")) content.addView(text(stateLabel(r.optString("state")), 14f, teal, true))
        r.optString("sourceId")
            .takeIf { it.isNotBlank() }
            ?.let { id ->
                content.addView(
                    button("Перейти к исходной записи") {
                        store.records().find { it.optString("id") == id }?.let { detail(it) }
                            ?: toast("Источник удалён")
                    }
                )
            }
        listOf("photo" to "Открыть фото инструкции", "audio" to "Прослушать голосовой источник")
            .forEach { (key, label) ->
                if (r.optString(key).isNotBlank())
                    content.addView(
                        button(
                            if (key == "photo" && r.optString("kind") == "meal")
                                "Открыть фото блюда"
                            else label
                        ) {
                            val f = File(filesDir, "sources/${r.getString(key)}")
                            if (key == "audio") listen(f)
                            else {
                                val picture = BitmapFactory.decodeFile(f.absolutePath)
                                if (picture == null) toast("Фото недоступно")
                                else
                                    AlertDialog.Builder(this)
                                        .setTitle(
                                            if (r.optString("kind") == "meal") "Фото блюда"
                                            else "Фото инструкции"
                                        )
                                        .setView(
                                            ImageView(this).apply {
                                                setImageBitmap(picture)
                                                adjustViewBounds = true
                                                contentDescription =
                                                    if (r.optString("kind") == "meal")
                                                        "Снимок блюда или этикетки"
                                                    else "Прикреплённая инструкция"
                                            }
                                        )
                                        .setPositiveButton("Закрыть", null)
                                        .show()
                            }
                        }
                    )
            }
        val d =
            AlertDialog.Builder(this)
                .setTitle(r.optString("title"))
                .setView(ScrollView(this).apply { addView(content) })
                .setNegativeButton("Закрыть", null)
                .create()
        links.fromTask(content, r) { d.dismiss() }
        if (r.optString("kind") == "visit") {
            content.addView(
                button("Заметка к визиту", true) {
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
                            "Открыть · ${related.optString("title")} · ${dateLabel(related.optString("date"))}"
                        ) {
                            d.dismiss()
                            detail(related)
                        }
                    )
                }
        }
        for ((field, label) in listOf("visitId" to "К визиту", "labId" to "Связанный показатель")) {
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
                                } ?: toast("Связанная запись удалена")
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
                    button("Исходные записи · ${related.size}") {
                        AlertDialog.Builder(this)
                            .setTitle("Источники заметки")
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
                                    } ?: toast("Источник удалён")
                            }
                            .setNegativeButton("Закрыть", null)
                            .show()
                    }
                )
        }
        if (r.optString("kind") in listOf("task", "result", "visit"))
            content.addView(
                button(
                    when {
                        r.optString("state") != "done" -> "Отметить завершённым"
                        r.optString("kind") == "visit" -> "Вернуть в план"
                        else -> "Вернуть в ожидание"
                    }
                ) {
                    val reopened = if (r.optString("kind") == "visit") "planned" else "waiting"
                    r.put("state", if (r.optString("state") == "done") reopened else "done")
                    store.put(r)
                    d.dismiss()
                    render()
                }
            )
        if (MealNutrition.unreviewed(r) && r.optString("photo").isNotBlank()) {
            content.addView(
                button("Оценить это фото в OpenAI", true) {
                    d.dismiss()
                    assistant.analyzeSavedMeal(r)
                }
            )
        } else if (r.optString("kind") == "meal")
            content.addView(
                button("Повторить сегодня", true) {
                    repeatMeal(r)
                    d.dismiss()
                    render()
                }
            )
        content.addView(
            button(if (r.optString("kind") == "meal") "Изменить порцию и состав" else "Изменить") {
                d.dismiss()
                editor(r.optString("kind"), r)
            }
        )
        if (r.optString("kind") == "visit")
            content.addView(
                button("Передать в календарь") {
                    try {
                        startActivity(VisitTime.handoff(r))
                    } catch (_: Exception) {
                        toast("Календарь недоступен. Встреча сохранена здесь")
                    }
                }
            )
        content.addView(
            button("Удалить запись") {
                AlertDialog.Builder(this)
                    .setMessage(
                        "Удалить запись? Связанные задачи сохранятся с пометкой об удалённом источнике."
                    )
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Удалить") { _, _ ->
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
                put("source", "Повтор сохранённого блюда")
            }
        )
        toast("Добавлено на сегодня · " + r.optString("title"))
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
        section(body, "Забота без спешки", "Встречи, источники и следующие шаги")
        val records = store.records().filter { domain(it) == "care" }
        val planned =
            records
                .filter {
                    it.optString("kind") == "visit" &&
                        it.optString("state") != "done" &&
                        !VisitTime.past(it, LocalDate.now())
                }
                .sortedBy(VisitTime::sortKey)
        val first = planned.firstOrNull()
        fun pair(left: Button, right: Button) =
            row().apply {
                addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
                addView(right, LinearLayout.LayoutParams(0, -2, 1f))
            }
        val files =
            column().apply {
                addView(
                    pair(
                        button("PDF или фото", true) { labs.importDocument() },
                        button("Мои анализы") { labs.show() },
                    )
                )
                addView(button("История заботы · поиск") { history.show() })
                addView(button("После визита · текст, голос, фото") { recap() })
                setPadding(0, 0, 0, dp(8))
            }
        val calendar = column()
        card(calendar, pale) {
            if (first == null) {
                addView(text("Подготовиться к визиту", 21f, ink, true))
                addView(text("Соберите наблюдения и вопросы на одной странице.", 15f, muted))
                addView(button("Подготовить краткую заметку", true) { history.brief() })
            } else {
                addView(text("БЛИЖАЙШАЯ ВСТРЕЧА", 11f, teal, true))
                addView(text(first.getString("title"), 21f, ink, true))
                addView(text(recordedDate(first), 18f, teal, true))
                addView(
                    pair(
                        button("К визиту", true) { history.brief(first) },
                        button("Открыть визит") { detail(first) },
                    )
                )
            }
            addView(
                pair(
                        button("+ Запланировать визит") { editor("visit") },
                        button(
                                if (prefs.getBoolean("calendarImportConfirmed", false))
                                    "Обновить визиты"
                                else "Из календаря"
                            ) {
                                calendarSetup()
                            }
                            .apply {
                                contentDescription =
                                    if (prefs.getBoolean("calendarImportConfirmed", false))
                                        "Обновить визиты из календаря"
                                    else "Найти визиты в календаре"
                            },
                    )
                    .apply { setPadding(0, dp(7), 0, 0) }
            )
        }
        body.addView(AdaptiveColumns(this, files, calendar), LinearLayout.LayoutParams(-1, -2))
        if (planned.size > 1) {
            val later = planned.drop(1)
            val group = column()
            var expanded = false
            val show = button("Следующие встречи · ${later.size}  ↓") {}
            show.setOnClickListener {
                expanded = !expanded
                show.text =
                    if (expanded) "Скрыть встречи  ↑" else "Следующие встречи · ${later.size}  ↓"
                if (expanded && group.childCount == 0) later.forEach { recordCard(group, it) }
                group.visibility = if (expanded) View.VISIBLE else View.GONE
            }
            body.addView(show)
            body.addView(group)
        }
        val upcomingIds = planned.map { it.getString("id") }.toSet()
        val historyRows =
            records
                .filterNot { it.getString("id") in upcomingIds }
                .sortedByDescending(VisitTime::sortKey)
        if (historyRows.isNotEmpty()) section(body, "Последние записи")
        historyRows.forEach { recordCard(body, it) }
    }

    private fun recap() {
        store.purgeUnusedMedia()
        currentPhoto = null
        currentAudio = null
        val form = column().apply { setPadding(dp(20), dp(8), dp(20), dp(16)) }
        form.addView(
            text(
                "Сохраните точные слова. Неясные даты и назначения оставьте без догадок.",
                14f,
                muted,
            )
        )
        val note = input(form, "Что было сказано?", "", true)
        var recapDialog: AlertDialog? = null
        val recordButton = button("● Записать голос по-русски") {}
        recordButton.setOnClickListener {
            if (recorder == null)
                askPermission(Manifest.permission.RECORD_AUDIO) {
                    val dir = File(filesDir, "sources").apply { mkdirs() }
                    currentAudio
                        ?.takeIf { old ->
                            store.records().none { r -> r.optString("audio") == old.name }
                        }
                        ?.delete()
                    currentAudio = File(dir, "${UUID.randomUUID()}.m4a")
                    try {
                        recorder = MediaRecorder(this)
                        recorder!!.apply {
                            setAudioSource(MediaRecorder.AudioSource.MIC)
                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            setAudioChannels(1)
                            setAudioSamplingRate(48000)
                            setAudioEncodingBitRate(96000)
                            setOutputFile(currentAudio!!.absolutePath)
                            prepare()
                            start()
                        }
                        recordButton.text = "■ Остановить запись"
                    } catch (_: Exception) {
                        recorder?.release()
                        recorder = null
                        currentAudio?.delete()
                        currentAudio = null
                        toast("Микрофон недоступен. Введите текст")
                    }
                }
            else {
                val stopped = runCatching { recorder?.stop() }.isSuccess
                recorder?.release()
                recorder = null
                recordButton.text = "● Записать заново"
                if (!stopped || (currentAudio?.length() ?: 0L) == 0L) {
                    currentAudio?.delete()
                    currentAudio = null
                    toast("Запись слишком короткая. Попробуйте ещё раз.")
                } else toast("Аудио готово. Сохраните источник, чтобы оставить запись.")
            }
        }
        form.addView(recordButton)
        form.addView(
            button("Прослушать запись") {
                val audio = currentAudio
                if (audio == null || recorder != null) toast("Сначала завершите запись")
                else listen(audio)
            }
        )
        form.addView(
            button("Расшифровать голос · OpenAI") {
                val f = currentAudio
                if (f == null || recorder != null) toast("Сначала завершите запись")
                else
                    consent(
                        "Аудиозапись будет отправлена OpenAI. Другие записи не отправляются."
                    ) { key, _ ->
                        runJob("Расшифровка…") {
                            val answer = withContext(Dispatchers.IO) { Cloud.transcribe(key, f) }
                            val review =
                                column().apply { setPadding(dp(20), dp(8), dp(20), dp(12)) }
                            review.addView(button("Слушать оригинал") { listen(f) })
                            val transcript = input(review, "Сверьте слова с записью", answer, true)
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Проверить расшифровку")
                                .setView(ScrollView(this@MainActivity).apply { addView(review) })
                                .setNegativeButton("Отмена", null)
                                .setPositiveButton("Добавить к заметке") { _, _ ->
                                    val words = transcript.text.toString().trim()
                                    if (words.isNotEmpty()) {
                                        if (note.text.isNotBlank()) note.append("\n")
                                        note.append(words)
                                    }
                                }
                                .show()
                        }
                    }
            }
        )
        form.addView(button("Прикрепить фото инструкции") { pickPhoto.launch("image/*") })
        form.addView(
            button("Предложить черновик · OpenAI") {
                if (recorder != null) {
                    toast("Сначала завершите запись")
                    return@button
                }
                val content = note.text.toString()
                val photo = currentPhoto
                consent(
                    "Будет отправлен только текст ниже и выбранное фото (если разрешите). Остальная история не отправляется.\n\n$content",
                    photo != null,
                ) { key, includePhoto ->
                    if (content.isBlank() && !includePhoto) {
                        toast("Добавьте текст или выберите фото для отправки")
                        return@consent
                    }
                    runJob("Подготовка черновика…") {
                        val answer =
                            withContext(Dispatchers.IO) {
                                Cloud.draft(key, content, if (includePhoto) photo else null)
                            }
                        draftReview(
                            answer,
                            content,
                            photo,
                            currentAudio,
                            onApproved = { recapDialog?.dismiss() },
                        )
                    }
                }
            }
        )
        form.addView(
            text(
                "AI предлагает, вы утверждаете. Ключ и интернет не нужны для сохранения источника.",
                12f,
                muted,
            )
        )
        val dialog =
            AlertDialog.Builder(this)
                .setTitle("После визита")
                .setView(ScrollView(this).apply { addView(form) })
                .setNegativeButton("Закрыть", null)
                .setPositiveButton("Сохранить источник", null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                if (recorder != null) {
                    toast("Сначала остановите запись")
                    return@setOnClickListener
                }
                if (note.text.isBlank() && currentPhoto == null && currentAudio == null) {
                    toast("Добавьте текст, голос или фото")
                    return@setOnClickListener
                }
                val r = sourceRecord(note.text.toString(), currentPhoto, currentAudio)
                store.put(r)
                dialog.dismiss()
                render()
                draftReview("", note.text.toString(), currentPhoto, currentAudio, r.getString("id"))
            }
        }
        recapDialog = dialog
        dialog.setOnDismissListener {
            runCatching { recorder?.stop() }
            recorder?.release()
            recorder = null
            store.purgeUnusedMedia()
            currentPhoto = null
            currentAudio = null
        }
        dialog.show()
    }

    private fun sourceRecord(note: String, photo: File?, audio: File?) =
        JSONObject()
            .put("kind", "source")
            .put("title", "Источник после визита")
            .put("note", note)
            .put("source", "Слова пользователя / инструкция врача — без интерпретации")
            .apply {
                photo?.takeIf { it.exists() }?.let { put("photo", it.name) }
                audio?.takeIf { it.exists() }?.let { put("audio", it.name) }
            }

    private fun draftReview(
        draft: String,
        original: String,
        photo: File?,
        audio: File?,
        sourceId: String? = null,
        onApproved: (() -> Unit)? = null,
    ) {
        val form = column().apply { setPadding(dp(20), dp(8), dp(20), dp(16)) }
        form.addView(text("НЕПРОВЕРЕННЫЙ ЧЕРНОВИК · НЕ СОХРАНЁН", 11f, teal, true))
        form.addView(
            text(
                "Проверьте каждое утверждение по источнику. Неразборчивая дата, срок или доза — НЕЯСНО: уточнить у врача. AI может ошибаться; даты задач автоматически не назначаются.",
                13f,
                Color.rgb(140, 83, 40),
            )
        )
        val edit = input(form, "Подтвердите или исправьте текст", draft, true)
        val title = input(form, "Следующий шаг (необязательно)")
        form.addView(
            text(
                "Новая задача будет в ожидании, без даты. Добавляйте дату только по подтверждённому источнику.",
                13f,
                muted,
            )
        )
        form.addView(
            button("Прочитать черновик вслух") {
                val engine = tts
                if (engine == null || engine.setLanguage(Locale.forLanguageTag("ru")) < 0) {
                    toast("Русский голос недоступен. Проверьте синтез речи в Android.")
                    return@button
                }
                engine.speak(
                    edit.text.toString(),
                    android.speech.tts.TextToSpeech.QUEUE_FLUSH,
                    null,
                    "draft",
                )
            }
        )
        AlertDialog.Builder(this)
            .setTitle("Проверить и утвердить")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Отменить", null)
            .setPositiveButton("Утвердить") { _, _ ->
                var id = sourceId
                if (id == null) {
                    val source = sourceRecord(original, photo, audio)
                    store.put(source)
                    id = source.getString("id")
                }
                if (edit.text.isNotBlank() || title.text.isNotBlank())
                    store.put(
                        JSONObject()
                            .put("kind", "task")
                            .put(
                                "title",
                                title.text.toString().ifBlank { "Уточнить следующий шаг" },
                            )
                            .put("note", edit.text.toString())
                            .put("state", "waiting")
                            .put("sourceId", id)
                            .put("source", "Утверждено пользователем · срок не указан")
                    )
                onApproved?.invoke()
                render()
            }
            .create()
            .apply {
                setOnDismissListener {
                    tts?.stop()
                    if (sourceId != null) store.purgeUnusedMedia()
                }
                show()
            }
    }

    private fun consent(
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
                text = "Отправить прикреплённое фото"
                isChecked = false
            }
        if (hasPhoto) c.addView(include)
        AlertDialog.Builder(this)
            .setTitle("Перед отправкой")
            .setView(ScrollView(this).apply { addView(c) })
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Отправить") { _, _ -> action(key, hasPhoto && include.isChecked) }
            .show()
    }

    private fun settings() {
        section(body, "Ваше пространство", "Всё дополнительное — по вашему выбору")
        body.addView(button("Память и сводки помощника") { assistant.preferences() })
        if (labs.hasAutomatic())
            body.addView(button("Автораспознавание документов") { labs.automaticSettings() })
        card(body) {
            addView(text("Подключения", 20f, ink, true))
            addView(
                text(
                    "Сон, шаги и тренировки загружаются по нажатию. Только чтение, без передачи в AI.",
                    14f,
                    muted,
                )
            )
            addView(button("Загрузить из Health Connect · 7 дней") { healthSetup() })
            addView(
                button(
                    if (prefs.getBoolean("calendarImportConfirmed", false))
                        "Обновить визиты · ${prefs.getInt("calendarDays",30)} дн."
                    else "Календарь · найти визиты"
                ) {
                    calendarSetup()
                }
            )
            addView(button("Календарь · настройки поиска") { calendarSetup(true) })
            if (
                store.records().any {
                    it.optString("id").startsWith("calendar-") &&
                        !it.optBoolean("userEdited") &&
                        it.optString("state") != "done"
                }
            )
                addView(button("Убрать прежний импорт календаря") { removeCalendarImports() })
        }
        card(body) {
            addView(text("AI · свой ключ OpenAI", 20f, ink, true))
            addView(
                text(
                    if (Vault(this@MainActivity).read() != null) "Ключ сохранён в Android Keystore"
                    else "Не подключён · основные функции работают офлайн",
                    14f,
                    muted,
                )
            )
            addView(button("Настроить AI") { aiSettings() })
        }
        card(body) {
            addView(text("Что показывать сегодня", 20f, ink, true))
            listOf(
                    "mind" to "Самочувствие",
                    "movement" to "Сон и движение",
                    "food" to "Еда и ритуалы",
                    "care" to "Забота",
                )
                .forEach { (key, label) ->
                    addView(
                        Switch(this@MainActivity).apply {
                            text = label
                            textSize = 16f
                            isChecked = enabled(key)
                            setPadding(0, dp(10), 0, dp(10))
                            setOnCheckedChangeListener { _, b ->
                                prefs.edit().putBoolean(key, b).apply()
                            }
                        }
                    )
                }
        }
        card(body) {
            addView(text("Ваши данные", 20f, ink, true))
            addView(
                text(
                    "Локальное хранение, резервное копирование Android отключено. Экспорт содержит личные данные и вложения: выбирайте безопасное место.",
                    14f,
                    muted,
                )
            )
            addView(
                button("Экспортировать ZIP") {
                    exportFile.launch("tiho-export-${LocalDate.now()}.zip")
                }
            )
            addView(
                button("Удалить все данные") {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Удалить всё с устройства?")
                        .setMessage(
                            "Записи, вложения, напоминания, настройки и ключ будут удалены. Ранее сделанные экспорты останутся у вас."
                        )
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Удалить всё") { _, _ ->
                            documentState.clearReview()
                            assistant.erase()
                            store.clear()
                            Vault(this@MainActivity).clear()
                            prefs.edit().clear().commit()
                            render()
                            toast("Локальные данные удалены")
                        }
                        .show()
                }
            )
        }
        card(body) {
            addView(text("Тихо ${BuildConfig.VERSION_NAME}", 20f, ink, true))
            addView(button("Проверить обновление") { Updater(this@MainActivity).check() })
            addView(
                text(
                    "Открытый проект · Apache-2.0\nНе медицинское устройство и не замена специалисту.",
                    12f,
                    muted,
                )
            )
        }
        if (BuildConfig.DEBUG)
            body.addView(
                button("Тестовая вымышленная неделя") {
                    AlertDialog.Builder(this)
                        .setMessage(
                            "Добавить явно помеченные вымышленные записи? Ваши записи сохранятся."
                        )
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Добавить") { _, _ ->
                            fixture()
                            page = 0
                            render()
                        }
                        .show()
                }
            )
    }

    private fun aiSettings(connected: (() -> Unit)? = null) {
        val form = column().apply { setPadding(dp(20), dp(8), dp(20), dp(12)) }
        val saved = Vault(this).read() != null
        val key =
            input(form, if (saved) "Новый ключ OpenAI" else "Вставьте ключ OpenAI").apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                setSaveEnabled(false)
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            }
        val feedback = text("", 15f, Color.rgb(152, 55, 35), true).apply { visibility = View.GONE }
        form.addView(feedback)
        form.addView(
            text(
                "Записи отправляются в OpenAI только с вашего согласия. Проверка не передаёт личные данные. Если список моделей закрыт для ключа, возможен короткий платный запрос «Reply OK».",
                14f,
                muted,
            )
        )
        form.addView(
            text(
                "Ключ зашифрован на телефоне. При взломе устройства им могут воспользоваться.",
                13f,
                muted,
            )
        )
        val builder =
            AlertDialog.Builder(this)
                .setTitle(if (saved) "Управление ключом" else "Подключить OpenAI")
                .setView(ScrollView(this).apply { addView(form) })
                .setNegativeButton("Закрыть", null)
                .setPositiveButton("Проверить и сохранить", null)
        if (saved)
            builder.setNeutralButton("Удалить ключ") { _, _ ->
                Vault(this).clear()
                getSharedPreferences("assistant", 0)
                    .edit()
                    .remove("fastFood")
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
                    key.error = "Вставьте один ключ без пробелов"
                    return@setOnClickListener
                }
                submit.isEnabled = false
                submit.text = "Проверяем…"
                feedback.visibility = View.GONE
                key.isEnabled = false
                d.getButton(-3)?.isEnabled = false
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { Cloud.verify(value) }
                        if (!d.isShowing) return@launch
                        Vault(this@MainActivity).save(value)
                        if (saved)
                            getSharedPreferences("assistant", 0)
                                .edit()
                                .remove("fastFood")
                                .remove("documentOrigins")
                                .remove("includeMemories")
                                .apply()
                        d.dismiss()
                        if (connected != null) connected()
                        else {
                            render()
                            toast("OpenAI подключён")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (!d.isShowing) return@launch
                        feedback.text =
                            when (e) {
                                is ApiFailure -> e.message
                                is java.io.IOException ->
                                    "Не удалось связаться с OpenAI. Проверьте интернет и повторите."
                                else ->
                                    "Не удалось проверить или сохранить ключ. Попробуйте ещё раз."
                            }
                        feedback.visibility = View.VISIBLE
                        submit.isEnabled = true
                        submit.text = "Повторить"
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
                .setTitle("Health Connect недоступен")
                .setMessage(
                    "Проверьте Health Connect в настройках Android и обновления системы. Сон, шаги и движение можно записать вручную. Наличие WHOOP и других данных зависит от того, что исходное приложение действительно передаёт."
                )
                .setPositiveButton("Понятно", null)
                .show()
            return
        }
        runJob("Проверяем доступ…") {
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
        runJob("Импорт Health Connect…") {
            val n = withContext(Dispatchers.IO) { HealthImport.read(this@MainActivity, store) }
            render()
            toast("Импортировано записей: $n. Отсутствие данных не означает ноль")
        }
    }

    private fun calendarSetup(settingsOnly: Boolean = false) {
        askPermission(Manifest.permission.READ_CALENDAR) {
            runJob("Читаем список календарей…") {
                val sources =
                    withContext(Dispatchers.IO) { CalendarImport.visibleSources(this@MainActivity) }
                if (sources.isEmpty())
                    toast("Видимые календари не найдены. Встречу можно добавить вручную")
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
            names.take(3).joinToString() + if (names.size > 3) " и ещё ${names.size - 3}" else ""
        val today = LocalDate.now()
        val days = prefs.getInt("calendarDays", 30)
        AlertDialog.Builder(this)
            .setTitle("Найти визиты в календаре")
            .setMessage(
                "Сегодня и ещё $days дн. · до ${dateLabel(today.plusDays(days.toLong()).toString())}\n" +
                    "Календари · ${summary.ifBlank { "не выбраны" }}\n\n" +
                    "Ищем визиты по словам в названии, например «стоматолог» или «УЗИ». Без AI и фоновой синхронизации."
            )
            .setNegativeButton("Отмена", null)
            .setNeutralButton("Настроить") { _, _ -> configureCalendarImport(sources) }
            .setPositiveButton("Найти визиты") { _, _ ->
                if (ids.isEmpty()) toast("Выберите хотя бы один календарь")
                else importCalendarVisits(ids)
            }
            .show()
    }

    private fun configureCalendarImport(sources: List<CalendarImport.Source>) {
        val choices = arrayOf("7 дней", "30 дней", "90 дней")
        val periods = intArrayOf(7, 30, 90)
        val selected = periods.indexOf(prefs.getInt("calendarDays", 30)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Период поиска")
            .setSingleChoiceItems(choices, selected) { dialog, index ->
                dialog.dismiss()
                chooseCalendarSources(sources, periods[index])
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun chooseCalendarSources(sources: List<CalendarImport.Source>, days: Int) {
        val chosen = calendarIds(sources).toMutableSet()
        val checked = BooleanArray(sources.size) { sources[it].id in chosen }
        AlertDialog.Builder(this)
            .setTitle("Календари для поиска")
            .setMultiChoiceItems(sources.map { it.name }.toTypedArray(), checked) { _, i, selected
                ->
                if (selected) chosen.add(sources[i].id) else chosen.remove(sources[i].id)
            }
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Готово") { _, _ ->
                if (chosen.isEmpty()) {
                    toast("Выбор не изменён. Нужен хотя бы один календарь")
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
            toast("Выберите хотя бы один календарь в настройках поиска")
            return
        }
        runJob("Ищем визиты в календаре…") {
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
                        "Добавлено · ${result.added}    Обновлено · ${result.updated}"
                    visits.isEmpty() -> "Подходящих визитов нет. Можно добавить встречу вручную"
                    else -> "Встречи уже обновлены"
                }
            if (result.missing.isNotEmpty() || result.conflicts > 0) {
                val panel = column().apply { setPadding(dp(20), dp(8), dp(20), dp(16)) }
                panel.addView(text(summary, 14f, teal, true))
                if (result.conflicts > 0)
                    panel.addView(
                        text("Похожие старые записи оставлены без изменений · ${result.conflicts}")
                    )
                if (result.missing.isNotEmpty()) {
                    panel.addView(
                        text(
                            "Некоторые встречи больше не видны в выбранных календарях за этот период. Записи и напоминания сохранены. Откройте встречу, чтобы проверить её.",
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
                    .setTitle("Проверьте изменения")
                    .setView(ScrollView(this@MainActivity).apply { addView(panel) })
                    .setNegativeButton("Закрыть", null)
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
            .setTitle("Убрать импортированные встречи?")
            .setMessage(
                "Удалим ${imported.size} неизменённых встреч, ранее импортированных из календаря, только из Тихо. Ручные и отредактированные встречи, а также события в календаре останутся."
            )
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Убрать из Тихо") { _, _ ->
                store.removeUneditedCalendarImports()
                render()
                toast("Импортированные встречи удалены")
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
                    .put("title", "Сон")
                    .put("date", date)
                    .put("value", listOf(7.2, 6.8, 8.0, 7.5, 6.5, 7.8, 7.4)[i])
                    .put("unit", "ч")
                    .put("source", "Вымышленный пример · устройство A")
            )
            store.put(
                JSONObject()
                    .put("id", "fixture-steps-$i")
                    .put("kind", "steps")
                    .put("title", "Шаги")
                    .put("date", date)
                    .put("value", 4200 + i * 350)
                    .put("unit", "шагов")
                    .put(
                        "source",
                        "Вымышленный пример · дедупликация демонстрируется отдельно через Health Connect",
                    )
            )
        }
        store.put(
            JSONObject()
                .put("id", "fixture-meal")
                .put("kind", "meal")
                .put("title", "Овсянка с ягодами")
                .put("note", "Подготовить продукты")
                .put("source", "Вымышленный пример")
        )
    }
}
