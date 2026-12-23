package auk.dialer.vroot.controller.fakecall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.NotificationCompat
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.MainActivity
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.DebugCallTrace
import java.util.Date
import org.koin.android.ext.android.inject

/**
 * Keeps the app running while a fake call is waited for. Some phones (Honor) freeze an app out of
 * sight within seconds, alarms included: the call then only rang once the app was opened again. Its
 * notification says nothing of a call, and stays off the lock screen.
 */
class FakeCallWaitService : Service() {
    private val fakeCalls: FakeCalls by inject()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            fakeCalls.cancel()
            return START_NOT_STICKY
        }
        // Android wants the notification of a service started this way even when it is over by now.
        val at = fakeCalls.scheduledAt
        startForeground(NOTIFICATION_ID, notification(at), ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        if (at == null) stopSelf() else running = this
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running == this) running = null
        super.onDestroy()
    }

    private fun notification(at: Long?): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.fake_call_title), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancel = PendingIntent.getService(
            this, 0, Intent(this, FakeCallWaitService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setContentTitle(at?.let { getString(R.string.fake_call_reminder, DateFormat.getTimeFormat(this).format(Date(it))) })
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .addAction(0, getString(R.string.action_cancel), cancel)
            .build()
    }

    companion object {
        private const val TAG = "AukCallDebug"
        private const val CHANNEL_ID = "fake_call_waiting"
        private const val NOTIFICATION_ID = 102
        private const val ACTION_CANCEL = "CANCEL"
        private var running: FakeCallWaitService? = null

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, FakeCallWaitService::class.java))
            } catch (e: IllegalStateException) {
                // Android may refuse it out of sight: the alarm alone is then left to wake the app.
                DebugCallTrace.add("app: not kept running, $e")
                if (BuildConfig.DEBUG_TOOLS) Log.d(TAG, "fake call wait not kept running", e)
            }
        }

        /** One started and not running yet stops by itself, finding no call to wait for. */
        fun stop() {
            running?.stopSelf()
            running = null
        }
    }
}
