package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.blockReason
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.util.PrivacyMask
import auk.dialer.vroot.controller.util.hiddenCallerLabel
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.UserManager
import android.provider.CallLog
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** The notification telling that a call from a blocked number was stopped. */
object BlockedCallNotifier {
    private const val CHANNEL_ID = "blocked_call_channel"

    /** [presentation] is the call log's (or Telecom's, the same values): a withheld caller has no number to show. */
    fun notify(context: Context, number: String, presentation: Int, privacy: PrivacyMask, reason: Int? = null) {
        val caller = hiddenCallerLabel(context, number, presentation) ?: privacy.number(number)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_blocked_calls),
                NotificationManager.IMPORTANCE_LOW
            )
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_blocked_call)
            .setColor(context.getColor(R.color.notification_blocked_call))
            .setContentTitle(context.getString(R.string.notif_blocked_call_title))
            .setContentText(context.getString(R.string.notif_blocked_call_text, caller))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)

        Journal.note { "blocked calls: one notified${reason?.let { ", ${blockReason(it)}" }.orEmpty()}" }
        notificationManager.notify(number.hashCode(), builder.build())
    }
}

/**
 * Tells about the calls Android's block list stopped. Those never reach the app: Telecom rejects
 * them before the in-call service hears of them, and only writes them to the call log. So this
 * watches the call log, woken by WorkManager whenever it changes, and notifies each blocked call
 * logged since it last looked. Calls a caller ID and spam app stopped are left to that app, which
 * has its own setting for telling about them.
 */
class BlockedCallWorker(
    appContext: Context,
    params: WorkerParameters,
) : Worker(appContext, params), KoinComponent {

    private val preferenceManager: PreferenceManager by inject()

    override fun doWork(): Result {
        val context = applicationContext
        if (!preferenceManager.getBoolean(PreferenceManager.KEY_BLOCK_NOTIFICATION, true)) {
            return Result.success()
        }
        Journal.note { "blocked calls: the call history changed, looks for new ones" }
        val seen = context.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)
        val seenUntil = seen.getLong(KEY_SEEN_UNTIL, System.currentTimeMillis())
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            var latest = seenUntil
            val privacy = PrivacyMask.of(context, preferenceManager)
            runCatching {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.NUMBER_PRESENTATION, CallLog.Calls.BLOCK_REASON),
                    "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.DATE} > ? AND ${CallLog.Calls.BLOCK_REASON} != ?",
                    arrayOf(
                        CallLog.Calls.BLOCKED_TYPE.toString(),
                        seenUntil.toString(),
                        CallLog.Calls.BLOCK_REASON_CALL_SCREENING_SERVICE.toString(),
                    ),
                    "${CallLog.Calls.DATE} ASC"
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        BlockedCallNotifier.notify(context, cursor.getString(0).orEmpty(), cursor.getInt(2), privacy, cursor.getInt(3))
                        latest = maxOf(latest, cursor.getLong(1))
                    }
                }
            }.noted { "blocked calls" }
            seen.edit().putLong(KEY_SEEN_UNTIL, latest).apply()
        } else {
            Journal.note { "blocked calls: the call history is not allowed to be read" }
        }
        // A content trigger fires once: the next change of the call log needs a new request,
        // queued behind this one.
        enqueue(context, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "auk.blocked_calls.watch"
        private const val STATE_FILE = "auk_blocked_calls"
        private const val KEY_SEEN_UNTIL = "seen_until"

        /** Starts watching, or stops it, as the blocked call notifications setting says. */
        fun schedule(context: Context, preferenceManager: PreferenceManager) {
            // WorkManager keeps its queue in storage that stays locked until the first unlock.
            if (!context.getSystemService(UserManager::class.java).isUserUnlocked) {
                Journal.note { "blocked calls: not watched, the phone has not been unlocked since it started" }
                return
            }
            val seen = context.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)
            if (preferenceManager.getBoolean(PreferenceManager.KEY_BLOCK_NOTIFICATION, true)) {
                // What was blocked before the watch started is old news.
                if (!seen.contains(KEY_SEEN_UNTIL)) {
                    seen.edit().putLong(KEY_SEEN_UNTIL, System.currentTimeMillis()).apply()
                }
                enqueue(context, ExistingWorkPolicy.KEEP)
            } else {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
                seen.edit().remove(KEY_SEEN_UNTIL).apply()
            }
        }

        private fun enqueue(context: Context, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<BlockedCallWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .addContentUriTrigger(CallLog.Calls.CONTENT_URI, true)
                        .build()
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(WORK_NAME, policy, request)
        }
    }
}
