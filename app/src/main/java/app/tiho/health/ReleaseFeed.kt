package app.tiho.health

import android.content.Context
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** The production transport cannot be redirected by a release body, intent or preference. */
internal object ReleaseFeed {
    private val hosts =
        setOf(
            "api.github.com",
            "github.com",
            "release-assets.githubusercontent.com",
            "objects.githubusercontent.com",
            "github-releases.githubusercontent.com",
        )

    fun <T> read(context: Context, address: String, consume: (InputStream) -> T): T {
        var url = URL(address)
        repeat(5) {
            require(
                url.protocol == "https" &&
                    url.host in hosts &&
                    url.port in setOf(-1, 443) &&
                    url.userInfo == null &&
                    url.ref == null
            )
            val conn =
                (url.openConnection() as HttpsURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 25_000
                    instanceFollowRedirects = false
                    useCaches = false
                    setRequestProperty(
                        "User-Agent",
                        context.packageName + "/" + BuildConfig.VERSION_NAME,
                    )
                    setRequestProperty(
                        "Accept",
                        if (url.host == "api.github.com") "application/vnd.github+json"
                        else "application/octet-stream",
                    )
                }
            try {
                when (conn.responseCode) {
                    200 -> return conn.inputStream.use(consume)
                    301,
                    302,
                    303,
                    307,
                    308 -> url = URL(url, requireNotNull(conn.getHeaderField("Location")))
                    else -> throw java.io.IOException("GitHub HTTP ${conn.responseCode}")
                }
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }
}
