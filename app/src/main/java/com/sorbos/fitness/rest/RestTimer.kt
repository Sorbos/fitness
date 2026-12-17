package com.sorbos.fitness.rest

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sorbos.fitness.MainActivity
import com.sorbos.fitness.R

/**
 * Rest timer end alert. An exact alarm fires a broadcast at the end of the
 * rest; the receiver posts a high-priority notification with vibration.
 * Garmin Connect mirrors phone notifications to the watch, so the wrist buzzes.
 *
 * No countdown notification is shown on purpose: Garmin could forward its
 * updates and buzz the watch every second. The countdown lives in the app.
 */
object RestTimer {
    const val CHANNEL_ID = "rest_over"
    private const val NOTIFICATION_ID = 1
    private const val EXTRA_LABEL = "label"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Rest over", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Buzzes when a rest period ends. Allow this app in Garmin Connect's notification settings to get it on the watch."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** [totalSec] is the whole rest (for the watch's progress ring). */
    fun schedule(context: Context, endsAt: Long, label: String, totalSec: Int) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(context, label)
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exactAllowed) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, pi)
        }
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        GarminLink.rest(context, ((endsAt - System.currentTimeMillis() + 500) / 1000).toInt(), totalSec, label)
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, ""))
        GarminLink.clear(context)
    }

    private fun alarmIntent(context: Context, label: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, RestOverReceiver::class.java).putExtra(EXTRA_LABEL, label),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    internal fun notifyRestOver(context: Context, label: String) {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle("Rest over")
            .setContentText(label)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVibrate(longArrayOf(0, 400, 200, 400))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(90_000)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        } catch (_: SecurityException) {
            // Notification permission denied: the in-app countdown still works.
        }
    }

    class RestOverReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            notifyRestOver(context, intent.getStringExtra(EXTRA_LABEL).orEmpty())
        }
    }
}
