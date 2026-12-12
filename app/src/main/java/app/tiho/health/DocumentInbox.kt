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

    private companion object {
        // A grant is transient. Finish the bounded private copy while it is valid even if the
        // foreground activity folds or stops. Decoding is separately restartable in WorkManager.
        val lock = Mutex()
        val copies = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var epoch = 0L
    }
    fun invalidate() { epoch++ }
    private val copyState get() = a.getSharedPreferences("documentCopies",0)
    fun recover() {
        val active = copyState.getBoolean("active",false)
        if (active && !lock.isLocked) {
            copyState.edit().remove("active").apply()
            a.toast(a.words("Копирование прервано. Проверьте документы и поделитесь файлом снова.",
                "Copy interrupted. Check Documents and share again if needed."))
        }
    }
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
            a.toast(a.getString(R.string.ui_no_file_received_share_the_pdf))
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
        val started = epoch
        a.importing(true)
        copies.launch {
            val result =
                lock.withLock {
                    if (started != epoch) return@launch
                    copyState.edit().putBoolean("active",true).apply()
                    val known = a.store.records().filter { it.optString("kind") == "labSource" }
                    val rows = mutableListOf<JSONObject>()
                    val repeats = mutableListOf<JSONObject>()
                    val errors = mutableListOf<String>()
                    if (uris.size > 12)
                        errors +=
                            a.getString(R.string.ui_add_up_to_12_files_at)
                    if (denied > 0) errors += a.getString(R.string.ui_cannot_access_some_attachments)
                    for (uri in uris.take(12)) {
                        try {
                            val original = withContext(Dispatchers.IO) { copy(uri, known + rows) }
                            if (epoch != started) {
                                if (!original.has("id")) File(sources,original.getString("photo")).delete()
                                return@launch
                            }
                            if (original.has("id")) {
                                if (rows.none { it.optString("id") == original.optString("id") })
                                    repeats.add(original)
                            } else {
                                original.put("originLabel",when(origin) {
                                    "picker" -> a.words("Файлы","Files")
                                    null -> "Android Share"
                                    else -> "Android Share · " + origin.substringBefore('@')
                                })
                                a.store.put(original)
                                rows.add(original)
                                DocumentQueue.onImport(a, original.getString("id"),origin,uris.size == 1 && denied == 0)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Rejected) {
                            errors.add(e.message.orEmpty())
                        } catch (_: Exception) {
                            errors.add(a.getString(R.string.ui_could_not_read_the_attachment))
                        }
                    }
                    copyState.edit().remove("active").apply()
                    Batch(rows, repeats.distinctBy { it.getString("id") }, errors, origin)
                }
            if (!a.isDestroyed && !a.isFinishing) {
                a.importing(false)
                if (a.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) a.labs.received(result)
                else a.documentState.batch = result
            }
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
            if (n == 0) throw Rejected(a.getString(R.string.ui_unreadable_file))
            total += n
            if (total > 25_000_000L) throw Rejected(a.getString(R.string.ui_file_exceeds_25_mb))
            digest.update(buffer, 0, n)
            output?.write(buffer, 0, n)
        }
        if (total == 0L) throw Rejected(a.getString(R.string.ui_empty_file))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copy(uri: Uri, known: List<JSONObject>): JSONObject {
        if (!valid(uri)) throw Rejected(a.getString(R.string.ui_no_access_to_file))
        val tmp = File.createTempFile("inbox-", ".part", a.cacheDir)
        try {
            val digest =
                resolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { hash(input, it) }
                } ?: throw Rejected(a.getString(R.string.ui_attachment_unavailable))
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
                    else -> throw Rejected(a.getString(R.string.ui_supported_files_are_pdf_jpeg_png))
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
                    .ifBlank { if (ext == "pdf") a.getString(R.string.ui_pdf_document) else a.getString(R.string.ui_document_photo) }
            val destination = File(sources, "${UUID.randomUUID()}.$ext")
            check(tmp.renameTo(destination))
            return JSONObject()
                .put("kind", "labSource")
                .put("title", name)
                .put("photo", destination.name)
                .put("mime", mime)
                .put("sha256", digest)
                .put("source", a.getString(R.string.ui_original_on_this_device))
                .put("dateKnown", false)
                .put("userEdited", true)
        } finally {
            tmp.delete()
        }
    }
}
