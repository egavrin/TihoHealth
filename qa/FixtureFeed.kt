package app.tiho.health

import android.content.Context
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/** Only in the disposable copy made by qa/update_fixture.py. No network or live upgrade channel. */
internal object ReleaseFeed {
    fun <T> read(context: Context, address: String, consume: (InputStream) -> T): T {
        require(
            BuildConfig.DEBUG &&
                context.packageName in
                    setOf("app.tiho.health.upgradeqa", "app.tiho.health.upgradeqa.second")
        )
        val dir = File(context.filesDir, "feed")
        val metadata = address.endsWith("/releases/latest")
        if (!metadata) require(address.endsWith("/Tiho-0.11.0.apk"))
        val mode = File(dir, "case.txt").readText()
        val path = File(dir, if (metadata) "release.json" else "candidate.apk")
        if (metadata) return path.inputStream().use(consume)
        val stream =
            object : FilterInputStream(path.inputStream()) {
                var total = 0

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (mode == "interrupted" && total > 65536)
                        throw IOException("Fixture interrupted")
                    if (mode == "slow") Thread.sleep(55)
                    return super.read(buffer, offset, minOf(32768, length)).also {
                        if (it > 0) total += it
                    }
                }
            }
        return stream.use(consume)
    }
}
