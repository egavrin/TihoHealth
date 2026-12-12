package app.tiho.health

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import java.time.ZonedDateTime

class DailyBrief : BroadcastReceiver() {
    companion object {
        fun schedule(c: Context, enabled: Boolean) {
            c.getSharedPreferences("assistant", 0).edit().putBoolean("daily", enabled).apply()
            val alarm = c.getSystemService(AlarmManager::class.java)
            val pi =
                PendingIntent.getBroadcast(
                    c,
                    1,
                    Intent(c, DailyBrief::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            alarm.cancel(pi)
            if (!enabled) {
                c.getSystemService(NotificationManager::class.java).cancel("summary", 1)
                return
            }
            val now = ZonedDateTime.now()
            val at = now.withHour(9).withMinute(0).withSecond(0).withNano(0)
            alarm.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                (if (at > now) at else at.plusDays(1)).toInstant().toEpochMilli(),
                pi,
            )
        }
    }

    override fun onReceive(c: Context, i: Intent) {
        if (!c.getSharedPreferences("assistant", 0).getBoolean("daily", false)) return
        schedule(c, true)
        if (
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        )
            return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("brief", c.getString(R.string.ui_morning), NotificationManager.IMPORTANCE_LOW)
        )
        val open =
            PendingIntent.getActivity(
                c,
                1,
                Intent(c, MainActivity::class.java).setAction("app.tiho.health.WEEK"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        nm.notify(
            "summary",
            1,
            NotificationCompat.Builder(c, "brief")
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(c.getString(R.string.ui_tiho_good_morning))
                .setContentText(c.getString(R.string.ui_open_the_weekly_summary))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
