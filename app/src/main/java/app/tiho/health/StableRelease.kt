package app.tiho.health

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONObject

internal class UpdateProblem(val reason: String) : Exception(reason)

internal data class StableRelease(
    val version: String,
    val notes: String,
    val size: Long,
    val digest: String?,
) {
    val address
        get() = "$REPO/releases/download/v$version/Tiho-$version.apk"

    companion object {
        const val REPO = "https://github.com/egavrin/TihoHealth"
        private const val LATEST = "https://api.github.com/repos/egavrin/TihoHealth/releases/latest"
        private const val LIMIT = 128L * 1024 * 1024

        fun isNewer(label: String): Boolean {
            fun parts(value: String): List<Int> {
                if (
                    !Regex("""(?:0|[1-9][0-9]{0,6})(?:\.(?:0|[1-9][0-9]{0,6})){2}""").matches(value)
                )
                    throw UpdateProblem("untrusted")
                return value.split('.').map(String::toInt)
            }
            val next = parts(label)
            val installed = parts(BuildConfig.VERSION_NAME)
            val first = next.indices.firstOrNull { next[it] != installed[it] } ?: return false
            return next[first] > installed[first]
        }

        fun latest(c: Context): StableRelease? {
            val bytes = ReleaseFeed.read(c, LATEST) { it.readNBytes(1_048_577) }
            if (bytes.size > 1_048_576) throw UpdateProblem("untrusted")
            val release = JSONObject(String(bytes, Charsets.UTF_8))
            if (release.optBoolean("draft", true) || release.optBoolean("prerelease", true))
                throw UpdateProblem("untrusted")
            val tag = release.getString("tag_name")
            if (!tag.startsWith('v')) throw UpdateProblem("untrusted")
            val version = tag.drop(1)
            if (!isNewer(version)) return null
            val assets = release.getJSONArray("assets")
            val match =
                (0 until assets.length())
                    .mapNotNull { assets.optJSONObject(it) }
                    .singleOrNull { it.optString("name") == "Tiho-$version.apk" }
                    ?: throw UpdateProblem("untrusted")
            val digest =
                if (match.isNull("digest")) null
                else
                    match.getString("digest").let {
                        if (!Regex("sha256:[0-9a-fA-F]{64}").matches(it))
                            throw UpdateProblem("digest")
                        it.substringAfter(':').lowercase()
                    }
            val result =
                StableRelease(
                    version,
                    release.optString("body").take(12_000),
                    match.getLong("size"),
                    digest,
                )
            if (
                match.getString("browser_download_url") != result.address ||
                    result.size !in 1..LIMIT
            )
                throw UpdateProblem("untrusted")
            return result
        }

        fun staged(c: Context) = File(c.cacheDir, "updates/verified.apk")

        fun fingerprint(file: File): String {
            val hash = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    hash.update(buffer, 0, count)
                }
            }
            return hash.digest().joinToString("") { "%02x".format(it) }
        }
    }

    fun save(c: Context, progress: (Int) -> Unit): String {
        val directory = requireNotNull(staged(c).parentFile).also { it.mkdirs() }
        val temporary = File.createTempFile("tiho-", ".apk", directory)
        try {
            ReleaseFeed.read(c, address) { input ->
                temporary.outputStream().use { out ->
                    var bytes = 0L
                    var last = -1
                    val buffer = ByteArray(65536)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > size) throw UpdateProblem("damage")
                        out.write(buffer, 0, count)
                        val part = (bytes * 100 / size).toInt()
                        if (part != last) {
                            last = part
                            progress(part)
                        }
                    }
                    if (bytes != size) throw IOException("Short response")
                    out.fd.sync()
                }
            }
            val hash = verify(c, temporary)
            progress(100)
            if (!temporary.renameTo(staged(c))) throw IOException("Cannot stage update")
            return hash
        } finally {
            temporary.delete()
        }
    }

    fun verify(c: Context, file: File = staged(c)): String {
        if (!isNewer(version)) throw UpdateProblem("old")
        if (size !in 1..LIMIT || !file.isFile || file.length() != size)
            throw UpdateProblem("damage")
        val hash = fingerprint(file)
        if (digest != null && digest != hash) throw UpdateProblem("digest")
        val pm = c.packageManager
        val flags =
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val installed = pm.getPackageInfo(c.packageName, flags)
        val candidate =
            pm.getPackageArchiveInfo(file.absolutePath, flags) ?: throw UpdateProblem("damage")
        if (candidate.packageName != c.packageName) throw UpdateProblem("package")
        if ((candidate.applicationInfo?.minSdkVersion ?: Int.MAX_VALUE) > Build.VERSION.SDK_INT)
            throw UpdateProblem("sdk")
        if (candidate.longVersionCode <= installed.longVersionCode) throw UpdateProblem("old")
        if (candidate.versionName != version) throw UpdateProblem("untrusted")
        val certs = installed.signingInfo?.apkContentsSigners?.toSet()
        if (certs.isNullOrEmpty() || candidate.signingInfo?.apkContentsSigners?.toSet() != certs)
            throw UpdateProblem("signature")
        return hash
    }
}
