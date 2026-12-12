package app.tiho.health

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.*
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only an explicit preference schedules a public GitHub request. No account or journal data. */
internal object UpdateJobs {
    private const val TIMER = "tiho.stable.poll"
    private const val NOW = "tiho.stable.once"
    private const val INSTALL = "tiho.stable.install"
    val lock = Mutex()

    fun prefs(c: Context) = c.getSharedPreferences("appUpdates", Context.MODE_PRIVATE)

    fun info(c: Context): StableRelease? {
        val p = prefs(c)
        val version = p.getString("version", null) ?: return null
        return runCatching {
                if (!StableRelease.isNewer(version)) return null
                StableRelease(
                    version,
                    p.getString("notes", "").orEmpty(),
                    p.getLong("size", 0),
                    p.getString("hash", null),
                )
            }
            .getOrNull()
    }

    fun initialize(c: Context) {
        val p = prefs(c)
        if (p.contains("version") && info(c) == null) {
            StableRelease.staged(c).delete()
            p.edit()
                .remove("version")
                .remove("notes")
                .remove("size")
                .remove("hash")
                .remove("skip")
                .remove("session")
                .remove("failure")
                .remove("manual")
                .putString("state", "current")
                .commit()
        }
        if (
            p.getString("state", null) in setOf("ready", "confirm") &&
                !StableRelease.staged(c).isFile
        )
            p.edit().putString("state", "available").apply()
        if (p.getString("state", null) == "installing" && !UpdateInstall.active(c))
            p.edit().putString("state", "ready").remove("session").apply()
    }

    fun background(c: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(c)
        val p = prefs(c)
        p.edit().putBoolean("automatic", enabled).apply()
        if (!enabled) {
            p.edit().putBoolean("install", false).apply()
            wm.cancelUniqueWork(TIMER)
            if (p.getString("state", null) == "wifi")
                p.edit().putString("state", if (info(c) != null) "available" else "idle").apply()
            if (
                p.getBoolean("backgroundRead", false) &&
                    p.getString("state", null) in setOf("checking", "download")
            )
                cancel(c)
            return
        }
        val job =
            PeriodicWorkRequestBuilder<UpdateCheck>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setInputData(workDataOf("mode" to "auto"))
                .build()
        wm.enqueueUniquePeriodicWork(TIMER, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, job)
    }

    fun request(c: Context, download: Boolean = false) {
        val id = UUID.randomUUID().toString()
        val mode = if (download) "download" else "check"
        val p = prefs(c)
        p.edit()
            .putString("request", id)
            .putBoolean("backgroundRead", false)
            .putBoolean("userDownload", download)
            .putString("state", "checking")
            .remove("failure")
            .remove("skip")
            .commit()
        val work =
            OneTimeWorkRequestBuilder<UpdateCheck>()
                .setInputData(workDataOf("mode" to mode, "request" to id))
                .build()
        WorkManager.getInstance(c).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, work)
    }

    fun cancel(c: Context) {
        val p = prefs(c)
        p.edit()
            .remove("request")
            .putString("skip", p.getString("version", ""))
            .putString("state", "cancelled")
            .commit()
        WorkManager.getInstance(c).cancelUniqueWork(NOW)
    }

    fun clear(c: Context) {
        val wm = WorkManager.getInstance(c)
        for (id in listOf(NOW, TIMER, INSTALL)) wm.cancelUniqueWork(id)
        UpdateInstall.abandon(c)
        prefs(c).edit().clear().commit()
        StableRelease.staged(c).delete()
    }

    fun whenIdle(c: Context) {
        val p = prefs(c)
        if (
            !p.getBoolean("install", false) ||
                !p.getBoolean("automatic", false) ||
                p.getString("state", null) != "ready" ||
                !c.packageManager.canRequestPackageInstalls()
        )
            return
        val task =
            OneTimeWorkRequestBuilder<ApplyUpdate>().setInitialDelay(3, TimeUnit.SECONDS).build()
        WorkManager.getInstance(c).enqueueUniqueWork(INSTALL, ExistingWorkPolicy.KEEP, task)
    }

    fun wifi(c: Context): Boolean {
        val network = c.getSystemService(ConnectivityManager::class.java)
        return network
            .getNetworkCapabilities(network.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    fun failure(c: Context, error: Exception) {
        val reason =
            when (error) {
                is UpdateProblem -> error.reason
                is IOException -> "network"
                else -> "failed"
            }
        prefs(c).edit().putString("state", "failed").putString("failure", reason).commit()
    }
}

class UpdateCheck(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            UpdateJobs.lock.withLock {
                val c = applicationContext
                val p = UpdateJobs.prefs(c)
                val mode = inputData.getString("mode")
                val auto = mode == "auto"
                if (p.getString("state", null) in setOf("installing", "confirm"))
                    return@withLock Result.success()
                val id =
                    if (auto) this@UpdateCheck.id.toString()
                    else inputData.getString("request") ?: return@withLock Result.failure()
                if (auto) {
                    if (
                        !p.getBoolean("automatic", false) ||
                            (!p.getBoolean("backgroundRead", false) &&
                                p.getString("state", null) in setOf("checking", "download"))
                    )
                        return@withLock Result.success()
                    p.edit()
                        .putString("request", id)
                        .putBoolean("backgroundRead", true)
                        .putBoolean("userDownload", false)
                        .commit()
                }
                val byPreference = mode != "download" && p.getBoolean("automatic", false)
                var downloading = false
                fun current() =
                    !isStopped &&
                        p.getString("request", null) == id &&
                        (!auto || p.getBoolean("automatic", false))
                fun checkActive() {
                    ensureActive()
                    if (!current()) throw CancellationException("Cancelled update")
                    if (byPreference && downloading) {
                        if (!p.getBoolean("automatic", false))
                            throw CancellationException("Download disabled")
                        if (p.getBoolean("wifi", true) && !UpdateJobs.wifi(c))
                            throw UpdateProblem("wifi")
                    }
                }
                val existing = UpdateJobs.info(c)
                val ready =
                    p.getString("state", null) == "ready" &&
                        existing != null &&
                        StableRelease.staged(c).isFile
                try {
                    checkActive()
                    if (!ready) p.edit().putString("state", "checking").remove("failure").apply()
                    val release = StableRelease.latest(c)
                    checkActive()
                    if (release == null) {
                        p.edit()
                            .putString("state", "current")
                            .remove("version")
                            .remove("notes")
                            .remove("size")
                            .remove("hash")
                            .commit()
                        StableRelease.staged(c).delete()
                        return@withLock Result.success()
                    }
                    if (auto && p.getString("skip", null) == release.version) {
                        p.edit().putString("state", "cancelled").apply()
                        return@withLock Result.success()
                    }
                    val same =
                        existing?.version == release.version &&
                            existing.size == release.size &&
                            (release.digest == null || release.digest == existing.digest)
                    if (same && StableRelease.staged(c).isFile) {
                        existing.verify(c)
                        checkActive()
                        p.edit()
                            .putString("state", "ready")
                            .putString("notes", release.notes)
                            .commit()
                        UpdateJobs.whenIdle(c)
                        return@withLock Result.success()
                    }
                    StableRelease.staged(c).delete()
                    val download =
                        mode == "download" || (byPreference && p.getBoolean("automatic", false))
                    val dir = File(c.cacheDir, "updates")
                    dir.listFiles()
                        ?.filter { it.name.startsWith("tiho-") && it.extension == "apk" }
                        ?.forEach { it.delete() }
                    p.edit()
                        .putString("version", release.version)
                        .putString("notes", release.notes)
                        .putLong("size", release.size)
                        .putString("hash", release.digest)
                        .putInt("progress", 0)
                        .putString("state", if (download) "download" else "available")
                        .commit()
                    if (download) {
                        downloading = true
                        if (byPreference) p.edit().putBoolean("backgroundRead", true).apply()
                        checkActive()
                        val hash =
                            release.save(c) { percent ->
                                checkActive()
                                p.edit().putInt("progress", percent).apply()
                            }
                        checkActive()
                        p.edit().putString("hash", hash).putString("state", "ready").commit()
                        UpdateJobs.whenIdle(c)
                    }
                    Result.success()
                } catch (cancel: CancellationException) {
                    if (!isStopped && p.getString("request", null) == id)
                        p.edit().putString("state", "cancelled").apply()
                    throw cancel
                } catch (error: Exception) {
                    if (!current()) return@withLock Result.success()
                    if (error is UpdateProblem && error.reason == "wifi") {
                        p.edit().putString("state", "wifi").apply()
                        return@withLock if (auto && runAttemptCount < 3) Result.retry()
                        else Result.success()
                    }
                    if (!ready || error !is IOException) {
                        StableRelease.staged(c).delete()
                        UpdateJobs.failure(c, error)
                    }
                    if (auto && error is IOException && runAttemptCount < 2) Result.retry()
                    else Result.success()
                }
            }
        }
}

class ApplyUpdate(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        UpdateInstall.submit(applicationContext, manual = false)
        return Result.success()
    }
}
