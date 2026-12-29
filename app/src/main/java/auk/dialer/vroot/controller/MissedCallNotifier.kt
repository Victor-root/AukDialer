package auk.dialer.vroot.controller

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import auk.dialer.vroot.MainActivity
import auk.dialer.vroot.R
import java.util.Date

/** The notification telling that a call was missed. */
object MissedCallNotifier {
    private const val CHANNEL_ID = "missed_call_channel"

    /** [simLabel] names the SIM that took the call, on a phone with more than one. */
    fun notify(context: Context, number: String, caller: String, photo: Bitmap?, simLabel: String?) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_missed_calls),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                enableVibration(true)
                setShowBadge(true)
            }
        )

        val pendingIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java)
                .setAction("auk.dialer.vroot.ACTION_VIEW_RECENTS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val time = DateFormat.getTimeFormat(context).format(Date())
        val text = buildString {
            append(context.getString(R.string.notif_missed_call_text, caller, time))
            if (simLabel != null) {
                append(" ")
                append(context.getString(R.string.notif_via_sim, simLabel))
            }
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_missed_call)
            .setContentTitle(context.getString(R.string.notif_missed_call_title))
            .setContentText(text)
            .setLargeIcon(photo)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setColor(context.getColor(R.color.notification_missed_call))

        // Call back or answer by text right from the notification, which then goes away.
        // One per caller, those without a number by what stands for it.
        val notificationId = number.ifEmpty { caller }.hashCode()
        if (number.isNotEmpty()) {
            fun action(intentAction: String, requestOffset: Int): PendingIntent = PendingIntent.getActivity(
                context,
                notificationId * 31 + requestOffset,
                Intent(intentAction)
                    .setClassName(context, MainActivity.OWN_REQUEST)
                    .setData(Uri.fromParts("tel", number, null))
                    .putExtra(MainActivity.EXTRA_DISMISS_NOTIFICATION, notificationId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, context.getString(R.string.notif_action_call_back), action(Intent.ACTION_CALL, 1))
            builder.addAction(0, context.getString(R.string.action_message), action(MainActivity.ACTION_MESSAGE_CALLER, 2))
        }

        notificationManager.notify(notificationId, builder.build())
    }

    /** Clears those posted, once the call history is seen. */
    fun cancelAll(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.activeNotifications
            .filter { it.notification.channelId == CHANNEL_ID }
            .forEach { notificationManager.cancel(it.tag, it.id) }
    }
}
