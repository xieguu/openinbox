package dev.openinbox.android.worker

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.openinbox.android.MainActivity
import dev.openinbox.android.OpenInboxApp
import dev.openinbox.android.R
import dev.openinbox.android.data.ApiException
import java.util.concurrent.TimeUnit

class MailSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? OpenInboxApp ?: return Result.success()
        val prefs = app.prefs
        val api = app.api

        if (!prefs.notificationsEnabled) return Result.success()
        if (!api.cookieJar.hasSessionCookie(prefs.serverUrl)) return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return Result.success()
        }

        prefs.ensureNotificationBaselineInitialized()
        val baseline = prefs.lastNotifiedAt

        return try {
            val inbox = api.listThreads(mailbox = "all", view = "inbox")
            val candidates = inbox.threads
                .filter { it.unreadCount > 0 && it.lastMessageAt > baseline }
                .sortedBy { it.lastMessageAt }

            var newestSeen = baseline
            for (thread in candidates) {
                val stamp = "${thread.id}:${thread.lastMessageAt}"
                if (prefs.isThreadStampNotified(stamp)) continue

                postNewMailNotification(
                    threadId = thread.id,
                    sender = thread.participants.lastOrNull()?.displayLabel ?: "新邮件",
                    subject = thread.displaySubject,
                    snippet = thread.snippet,
                )
                prefs.markThreadStampNotified(stamp)
                if (thread.lastMessageAt > newestSeen) {
                    newestSeen = thread.lastMessageAt
                }
            }
            if (newestSeen > baseline) {
                prefs.lastNotifiedAt = newestSeen
            }
            Result.success()
        } catch (e: ApiException) {
            if (e.status == 401 || e.status == 403) Result.success() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun postNewMailNotification(
        threadId: Long,
        sender: String,
        subject: String,
        snippet: String,
    ) {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_THREAD_ID, threadId)
        }
        val notifId = (threadId xor (threadId ushr 32)).toInt() and 0x7FFFFFFF
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val bodyText = if (snippet.isNotBlank()) "$subject\n$snippet" else subject

        val notification = NotificationCompat.Builder(applicationContext, OpenInboxApp.CHANNEL_NEW_MAIL)
            .setSmallIcon(R.drawable.ic_notification_mail)
            .setContentTitle(sender)
            .setContentText(subject)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "openinbox_periodic_mail_sync"

        fun scheduleOrCancel(context: Context, enabled: Boolean, intervalMinutes: Int) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<MailSyncWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}
