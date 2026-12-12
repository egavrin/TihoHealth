package app.tiho.health

import android.app.Service
import android.content.*
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.*
import java.io.File
import kotlinx.coroutines.*

/**
 * The native PDF parser receives descriptors only. This non-exported service runs under an isolated
 * UID without access to the journal, preferences or Internet.
 */
class PdfWorker : Service() {
    private val thread = HandlerThread("pdf-reader")

    override fun onCreate() {
        super.onCreate()
        thread.start()
    }

    override fun onDestroy() {
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder =
        Messenger(
                Handler(thread.looper) { request ->
                    val reply = Message.obtain()
                    try {
                        val data = request.data
                        val src = data.getParcelable("source", ParcelFileDescriptor::class.java)!!
                        val target = data.getParcelable("output", ParcelFileDescriptor::class.java)
                        target.use {
                            src.use {
                                PdfRenderer(src).use { pdf ->
                                    reply.arg1 = pdf.pageCount
                                    if (target == null) {
                                        val text = ArrayList<String>()
                                        var partial = false
                                        // The import reads the first window. Local search can
                                        // request the next
                                        // one. Each Binder message remains bounded, including for
                                        // long PDFs.
                                        val start = request.arg1
                                        require(start in 0 until pdf.pageCount)
                                        for (i in start until minOf(start + 8, pdf.pageCount)) pdf
                                            .openPage(i)
                                            .use { p ->
                                                val page = StringBuilder()
                                                for (block in p.textContents) {
                                                    if (page.length >= 10000) {
                                                        partial = true
                                                        break
                                                    }
                                                    if (block.text.length > 10000 - page.length)
                                                        partial = true
                                                    page
                                                        .append(
                                                            block.text.take(10000 - page.length)
                                                        )
                                                        .append('\n')
                                                }
                                                text.add(page.toString())
                                            }
                                        reply.data =
                                            Bundle().apply {
                                                putStringArrayList("pages", text)
                                                putBoolean("partial", partial)
                                            }
                                    } else
                                        pdf.openPage(request.arg1).use { p ->
                                            val scale = minOf(3f, 1600f / p.width, 2400f / p.height)
                                            val bitmap =
                                                Bitmap.createBitmap(
                                                    (p.width * scale).toInt().coerceIn(1, 1600),
                                                    (p.height * scale).toInt().coerceIn(1, 2400),
                                                    Bitmap.Config.ARGB_8888,
                                                )
                                            try {
                                                bitmap.eraseColor(Color.WHITE)
                                                p.render(
                                                    bitmap,
                                                    null,
                                                    null,
                                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                                                )
                                                ParcelFileDescriptor.AutoCloseOutputStream(target)
                                                    .use { stream ->
                                                        check(
                                                            bitmap.compress(
                                                                Bitmap.CompressFormat.JPEG,
                                                                88,
                                                                stream,
                                                            )
                                                        )
                                                    }
                                            } finally {
                                                bitmap.recycle()
                                            }
                                        }
                                }
                            }
                        }
                    } catch (_: Exception) {
                        reply.arg1 = -1
                    }
                    runCatching { request.replyTo.send(reply) }
                    true
                }
            )
            .binder
}

internal data class PdfInfo(val count: Int, val pages: List<String>, val partial: Boolean)

internal object PdfFiles {
    suspend fun read(c: Context, file: File, index: Int = 0, output: File? = null): PdfInfo {
        val result = CompletableDeferred<PdfInfo>()
        val done =
            Messenger(
                Handler(Looper.getMainLooper()) { msg ->
                    if (msg.arg1 > 0)
                        result.complete(
                            PdfInfo(
                                msg.arg1,
                                msg.data.getStringArrayList("pages").orEmpty(),
                                msg.data.getBoolean("partial"),
                            )
                        )
                    else
                        result.completeExceptionally(
                            IllegalArgumentException(
                                c.getString(R.string.ui_password_protected_or_unreadable_pdf_the)
                            )
                        )
                    true
                }
            )
        val connection =
            object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    runCatching {
                            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                                .use { input ->
                                    output
                                        ?.let {
                                            ParcelFileDescriptor.open(
                                                it,
                                                ParcelFileDescriptor.MODE_WRITE_ONLY or
                                                    ParcelFileDescriptor.MODE_TRUNCATE or
                                                    ParcelFileDescriptor.MODE_CREATE,
                                            )
                                        }
                                        .use { out ->
                                            val job = Message.obtain()
                                            job.replyTo = done
                                            job.arg1 = index
                                            job.data =
                                                Bundle().apply {
                                                    putParcelable("source", input)
                                                    putParcelable("output", out)
                                                }
                                            Messenger(binder).send(job)
                                        }
                                }
                        }
                        .onFailure { result.completeExceptionally(it) }
                }

                override fun onServiceDisconnected(name: ComponentName) {
                    result.completeExceptionally(IllegalStateException(c.getString(R.string.ui_could_not_read_pdf)))
                }
            }
        check(
            c.bindService(Intent(c, PdfWorker::class.java), connection, Context.BIND_AUTO_CREATE)
        ) {
            c.getString(R.string.ui_pdf_viewer_unavailable)
        }
        try {
            return withTimeoutOrNull(20000) { result.await() }
                ?: error(c.getString(R.string.ui_reading_timed_out))
        } finally {
            c.unbindService(connection)
        }
    }
}
