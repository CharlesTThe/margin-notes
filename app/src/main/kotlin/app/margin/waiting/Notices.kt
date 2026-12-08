package app.margin.waiting

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.margin.MainActivity
import app.margin.core.SaveResult
import app.margin.core.WaitingNotice

/** Margin's two notifications. Without the notification permission they are simply not shown; nothing else changes. */
object Notices {
    private const val WAITING_CHANNEL = "waiting"
    private const val SETUP_CHANNEL = "setup"
    private const val WAITING_ID = 1
    private const val UPDATED_ID = 2

    /** Shows, updates or removes "Saved on phone, not yet in your folder". */
    fun waiting(context: Context, waiting: List<SaveResult.Waiting>) {
        val nm = NotificationManagerCompat.from(context)
        val notice = WaitingNotice.of(waiting) ?: return nm.cancel(WAITING_ID)
        if (!allowed(context)) return
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(WAITING_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("Notes not yet in your folder").build(),
        )
        post(nm, WAITING_ID, NotificationCompat.Builder(context, WAITING_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.text))
            .setContentIntent(openMargin(context))
            .setOnlyAlertOnce(true)
            .build())
    }

    /** After a system update. */
    fun systemUpdated(context: Context) {
        if (!allowed(context)) return
        val nm = NotificationManagerCompat.from(context)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(SETUP_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("Setup reminders").build(),
        )
        post(nm, UPDATED_ID, NotificationCompat.Builder(context, SETUP_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Your phone was updated")
            .setContentText("Check Margin's setup: Samsung updates can undo settings.")
            .setContentIntent(openMargin(context))
            .setAutoCancel(true)
            .build())
    }

    /** The permission can be withdrawn between the check and here; then the notification is simply not shown. */
    private fun post(nm: NotificationManagerCompat, id: Int, notification: android.app.Notification) {
        try {
            nm.notify(id, notification)
        } catch (e: SecurityException) {
            Log.w("Margin", "notification $id not shown: no permission")
        }
    }

    private fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openMargin(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
