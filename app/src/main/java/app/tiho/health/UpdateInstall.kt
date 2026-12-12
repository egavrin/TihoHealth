package app.tiho.health

import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageInstaller
import android.net.Uri
import android.view.inspector.WindowInspector
import java.io.File
import java.lang.ref.WeakReference
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

/** The install boundary is separate from automatic download and never opens UI from a worker. */
internal object UpdateInstall {
    private var owner = WeakReference<Updater>(null)
    private var showing = false
    private var prompt: Intent? = null

    fun enter(updater: Updater) {
        owner = WeakReference(updater)
        showing = true
    }

    fun leave(updater: Updater) {
        if (owner.get() === updater) showing = false
    }

    fun active(c: Context): Boolean {
        val session = UpdateJobs.prefs(c).getInt("session", -1)
        return session >= 0 && c.packageManager.packageInstaller.getSessionInfo(session) != null
    }

    fun abandon(c: Context) {
        val p = UpdateJobs.prefs(c)
        val id = p.getInt("session", -1)
        p.edit().remove("session").remove("manual").commit()
        prompt = null
        if (id >= 0) runCatching { c.packageManager.packageInstaller.abandonSession(id) }
    }

    fun confirm(a: MainActivity): Boolean {
        val intent = prompt ?: return false
        if (!active(a)) return false
        return runCatching {
                a.startActivity(intent)
                prompt = null
                UpdateJobs.prefs(a).edit().putString("state", "installing").apply()
                true
            }
            .getOrDefault(false)
    }

    fun result(c: Context, intent: Intent) {
        val p = UpdateJobs.prefs(c)
        val id = p.getInt("session", -1)
        if (
            id < 0 ||
                intent.data?.schemeSpecificPart != id.toString() ||
                intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, id) != id
        )
            return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                prompt = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                p.edit().putString("state", "confirm").apply()
                if (showing && p.getBoolean("manual", false)) owner.get()?.showSystemConfirmation()
            }
            PackageInstaller.STATUS_SUCCESS -> {
                p.edit().remove("session").remove("manual").putString("state", "current").apply()
                StableRelease.staged(c).delete()
            }
            else -> {
                prompt = null
                val reason =
                    if (
                        intent.getIntExtra(PackageInstaller.EXTRA_STATUS, 0) ==
                            PackageInstaller.STATUS_FAILURE_ABORTED
                    )
                        "declined"
                    else "installer"
                p.edit()
                    .remove("session")
                    .remove("manual")
                    .putString("state", "ready")
                    .putString("failure", reason)
                    .putBoolean("install", false)
                    .apply()
            }
        }
    }

    /** Keep all approvals private, including a paused voice take and an unfinished visit. */
    fun hasDraft(c: Context): Boolean {
        val chat = c.getSharedPreferences("assistant", 0)
        val visit = c.getSharedPreferences("visitDraft", 0)
        return listOf("draft", "chat.draft", "meal.draft").any {
            !chat.getString(it, null).isNullOrBlank()
        } ||
            listOf("text", "step").any { !visit.getString(it, null).isNullOrBlank() } ||
            c.getSharedPreferences("documentCopies", 0).contains("active") ||
            listOf(
                    "meal-draft.jpg",
                    "visit-voice.m4a",
                    "visit-photo.jpg",
                    "voice-draft.m4a",
                    "food-voice.m4a",
                    "chat-active-take.m4a",
                    "visit-active-take.m4a",
                )
                .any { File(c.filesDir, it).isFile }
    }

    private fun safe(c: Context, manual: Boolean): Boolean {
        val prefs = UpdateJobs.prefs(c)
        if (
            prefs.getString("state", null) != "ready" ||
                !c.packageManager.canRequestPackageInstalls() ||
                hasDraft(c)
        )
            return false
        val host = owner.get()
        if (manual) return showing && host?.wantsInstall == true
        if (showing || !prefs.getBoolean("automatic", false) || !prefs.getBoolean("install", false))
            return false
        val main = host?.activity?.window?.decorView
        // An open form can contain text that has not reached an on-disk draft yet.
        return WindowInspector.getGlobalWindowViews().none { it !== main }
    }

    suspend fun submit(c: Context, manual: Boolean) =
        withContext(Dispatchers.IO) {
            UpdateJobs.lock.withLock {
                val p = UpdateJobs.prefs(c)
                val release = UpdateJobs.info(c) ?: return@withLock
                val installer = c.packageManager.packageInstaller
                if (!withContext(Dispatchers.Main.immediate) { safe(c, manual) }) return@withLock
                var sessionId = -1
                var committed = false
                try {
                    val apk = StableRelease.staged(c)
                    release.verify(c, apk)
                    val params =
                        PackageInstaller.SessionParams(
                                PackageInstaller.SessionParams.MODE_FULL_INSTALL
                            )
                            .apply {
                                setAppPackageName(c.packageName)
                                setSize(apk.length())
                                setRequireUserAction(
                                    if (manual) PackageInstaller.SessionParams.USER_ACTION_REQUIRED
                                    else PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                                )
                            }
                    sessionId = installer.createSession(params)
                    installer.openSession(sessionId).use { session ->
                        session.openWrite("base.apk", 0, apk.length()).use { output ->
                            apk.inputStream().use { it.copyTo(output) }
                            session.fsync(output)
                        }
                        val target =
                            Intent(c, InstallResult::class.java)
                                .setData(Uri.fromParts("tiho-update", sessionId.toString(), null))
                        val callback =
                            PendingIntent.getBroadcast(
                                c,
                                sessionId,
                                target,
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                            )
                        ensureActive()
                        withContext(Dispatchers.Main.immediate) {
                            if (!safe(c, manual)) return@withContext
                            p.edit()
                                .putString("state", "installing")
                                .putBoolean("manual", manual)
                                .putInt("session", sessionId)
                                .remove("failure")
                                .commit()
                            session.commit(callback.intentSender)
                            committed = true
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (error is UpdateProblem) {
                        apkFailure(c, error)
                    } else if (p.contains("version")) {
                        p.edit()
                            .remove("session")
                            .putString("failure", "installer")
                            .putBoolean("install", false)
                            .putString("state", "ready")
                            .apply()
                    }
                } finally {
                    if (!committed && sessionId >= 0)
                        runCatching { installer.abandonSession(sessionId) }
                }
            }
        }

    private fun apkFailure(c: Context, error: UpdateProblem) {
        StableRelease.staged(c).delete()
        UpdateJobs.failure(c, error)
    }
}

class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = UpdateInstall.result(context, intent)
}
