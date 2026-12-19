package dev.openinbox.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dev.openinbox.android.data.AppPreferences
import dev.openinbox.android.data.OpenInboxApi
import dev.openinbox.android.data.PersistentCookieJar
import dev.openinbox.android.worker.MailSyncWorker

class OpenInboxApp : Application() {

    lateinit var prefs: AppPreferences
        private set

    lateinit var cookieJar: PersistentCookieJar
        private set

    lateinit var api: OpenInboxApi
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences(this)
        cookieJar = PersistentCookieJar(this)
        api = OpenInboxApi(prefs, cookieJar)
        createNotificationChannels()
        rescheduleBackgroundSync()
    }

    fun rescheduleBackgroundSync() {
        MailSyncWorker.scheduleOrCancel(
            context = this,
            enabled = prefs.notificationsEnabled && cookieJar.hasSessionCookie(prefs.serverUrl),
            intervalMinutes = prefs.syncIntervalMinutes,
        )
    }

    private fun createNotificationChannels() {
        val channel = NotificationChannel(
            CHANNEL_NEW_MAIL,
            "新邮件提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "收到新邮件时在系统通知栏发出提醒"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_NEW_MAIL = "openinbox_new_mail"
    }
}
