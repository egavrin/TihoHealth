package app.tiho.health

import android.app.ComponentCaller
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Only a URI actually granted to the sender at launch can become an attachment. */
internal class DocumentInbox(private val a: MainActivity) {
    data class Batch(
        val added: List<JSONObject>,
        val existing: List<JSONObject>,
        val errors: List<String>,
        val origin: String?,
    )

    private val lock = Mutex()
    private val sources
        get() = File(a.filesDir, "sources").apply { mkdirs() }

    private val resolver
        get() = a.contentResolver

    private val shareMode = Intent.FLAG_GRANT_READ_URI_PERMISSION

    fun receive(intent: Intent, caller: ComponentCaller) {
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE)
            return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        val supplied =
            runCatching {
                    val list =
                        when (intent.action) {
                            Intent.ACTION_SEND ->
                                listOfNotNull(
                                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                                )
                            else ->
                                intent
                                    .getParcelableArrayListExtra(
                                        Intent.EXTRA_STREAM,
                                        Uri::class.java,
                                    )
                                    .orEmpty()
                        }
                    val clips = intent.clipData
                    val raw =
                        if (list.isEmpty() && clips != null)
                            (0 until minOf(clips.itemCount, 13)).mapNotNull {
                                clips.getItemAt(it).uri
                            }
                        else list
                    raw.distinct().take(if (intent.action == Intent.ACTION_SEND) 1 else 13)
                }
                .getOrDefault(emptyList())
        val allowed =
            supplied.filter { uri ->
                valid(uri) &&
                    runCatching {
                            caller.checkContentUriPermission(uri, shareMode) ==
                                PackageManager.PERMISSION_GRANTED
                        }
                        .getOrDefault(false)
            }
        if (allowed.isEmpty()) {
            a.toast("Не удалось получить файл. Поделитесь самим PDF или фото, а не ссылкой.")
            return
        }
        // A sender-supplied name, referrer or MIME type is never an identity.
        val origin =
            runCatching {
                    val pkg = caller.`package` ?: return@runCatching null
                    val uid = caller.uid
                    val provider =
                        a.packageManager.resolveContentProvider(allowed.single().authority!!, 0)
                    if (
                        uid < 10000 ||
                            provider?.packageName != pkg ||
                            provider.applicationInfo.uid != uid
                    )
                        null
                    else "$pkg@$uid"
                }
                .getOrNull()
        importFiles(allowed, origin, supplied.size - allowed.size)
    }

    private fun valid(uri: Uri) =
        uri.scheme == "content" &&
            !uri.authority.isNullOrBlank() &&
            uri.authority?.substringAfterLast('@') != a.packageName + ".files"

    fun importFiles(uris: List<Uri>, origin: String? = "picker", denied: Int = 0) {
        if (uris.isEmpty()) return
        a.runJob("Сохраняем документы на телефоне…") {
            val result =
                lock.withLock {
                    val known = a.store.records().filter { it.optString("kind") == "labSource" }
                    val rows = mutableListOf<JSONObject>()
                    val repeats = mutableListOf<JSONObject>()
                    val errors = mutableListOf<String>()
                    if (uris.size > 12)
                        errors +=
                            "За раз можно добавить до 12 файлов. Остальные отправьте отдельно."
                    if (denied > 0) errors += "Нет доступа к части вложений"
                    for (uri in uris.take(12)) {
                        try {
                            val original = withContext(Dispatchers.IO) { copy(uri, known + rows) }
                            if (original.has("id")) {
                                if (rows.none { it.optString("id") == original.optString("id") })
                                    repeats.add(original)
                            } else {
                                a.store.put(original)
                                rows.add(original)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Rejected) {
                            errors.add(e.message.orEmpty())
                        } catch (_: Exception) {
                            errors.add("Не удалось прочитать вложение")
                        }
                    }
                    Batch(rows, repeats.distinctBy { it.getString("id") }, errors, origin)
                }
            a.refresh()
            a.labs.received(result)
        }
    }

    private class Rejected(message: String) : Exception(message)

    private fun hash(input: java.io.InputStream, output: java.io.OutputStream? = null): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val buffer = ByteArray(32768)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0) throw Rejected("Файл не читается")
            total += n
            if (total > 25_000_000L) throw Rejected("Файл больше 25 МБ")
            digest.update(buffer, 0, n)
            output?.write(buffer, 0, n)
        }
        if (total == 0L) throw Rejected("Пустой файл")
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copy(uri: Uri, known: List<JSONObject>): JSONObject {
        if (!valid(uri)) throw Rejected("Нет доступа к файлу")
        val tmp = File.createTempFile("inbox-", ".part", a.cacheDir)
        try {
            val digest =
                resolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { hash(input, it) }
                } ?: throw Rejected("Вложение недоступно")
            val header = tmp.inputStream().use { it.readNBytes(16) }
            fun starts(vararg bytes: Int) =
                bytes.indices.all { i -> i < header.size && header[i].toInt() and 255 == bytes[i] }
            val ascii = header.toString(Charsets.ISO_8859_1)
            val (mime, ext) =
                when {
                    ascii.startsWith("%PDF-") -> "application/pdf" to "pdf"
                    starts(0xff, 0xd8, 0xff) -> "image/jpeg" to "jpg"
                    starts(137, 80, 78, 71, 13, 10, 26, 10) -> "image/png" to "png"
                    ascii.startsWith("RIFF") && ascii.drop(8).startsWith("WEBP") ->
                        "image/webp" to "webp"
                    else -> throw Rejected("Поддерживаются PDF, JPEG, PNG и WebP")
                }
            known
                .firstOrNull { row ->
                    val file = File(sources, row.optString("photo"))
                    file.isFile &&
                        file.length() == tmp.length() &&
                        (row.optString("sha256").ifBlank { file.inputStream().use { hash(it) } } ==
                            digest)
                }
                ?.let {
                    return it
                }
            val name =
                runCatching {
                        resolver
                            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }
                    .getOrNull()
                    .orEmpty()
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .replace(Regex("[\\p{Cc}\\p{Cf}]"), "")
                    .trim()
                    .take(100)
                    .ifBlank { if (ext == "pdf") "Документ PDF" else "Фотография документа" }
            val destination = File(sources, "${UUID.randomUUID()}.$ext")
            check(tmp.renameTo(destination))
            return JSONObject()
                .put("kind", "labSource")
                .put("title", name)
                .put("photo", destination.name)
                .put("mime", mime)
                .put("sha256", digest)
                .put("source", "Оригинал на телефоне")
                .put("dateKnown", false)
                .put("userEdited", true)
        } finally {
            tmp.delete()
        }
    }
}
