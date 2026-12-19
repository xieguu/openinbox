package dev.openinbox.android.data

import android.content.Context
import android.content.SharedPreferences
import dev.openinbox.android.BuildConfig
import java.net.URI

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var serverUrl: String
        get() = normalizeServerUrl(
            prefs.getString(KEY_SERVER_URL, BuildConfig.DEFAULT_SERVER_URL)
                ?: BuildConfig.DEFAULT_SERVER_URL
        )
        set(value) {
            prefs.edit().putString(KEY_SERVER_URL, normalizeServerUrl(value)).apply()
        }

    var savedEmail: String
        get() = prefs.getString(KEY_SAVED_EMAIL, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_SAVED_EMAIL, value.trim()).apply()
        }

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, value).apply()
        }

    var syncIntervalMinutes: Int
        get() = prefs.getInt(KEY_SYNC_INTERVAL, 15).coerceIn(15, 180)
        set(value) {
            prefs.edit().putInt(KEY_SYNC_INTERVAL, value.coerceIn(15, 180)).apply()
        }

    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, "system") ?: "system"
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value).apply()
        }

    var alwaysLoadRemoteImages: Boolean
        get() = prefs.getBoolean(KEY_REMOTE_IMAGES, false)
        set(value) {
            prefs.edit().putBoolean(KEY_REMOTE_IMAGES, value).apply()
        }

    var lastNotifiedAt: Long
        get() = prefs.getLong(KEY_LAST_NOTIFIED_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_NOTIFIED_AT, value).apply()
        }

    fun ensureNotificationBaselineInitialized() {
        if (lastNotifiedAt == 0L) {
            lastNotifiedAt = System.currentTimeMillis()
        }
    }

    fun isThreadStampNotified(stamp: String): Boolean {
        val set = prefs.getStringSet(KEY_NOTIFIED_STAMPS, emptySet()) ?: emptySet()
        return stamp in set
    }

    fun markThreadStampNotified(stamp: String) {
        val existing = (prefs.getStringSet(KEY_NOTIFIED_STAMPS, emptySet()) ?: emptySet()).toMutableList()
        if (stamp !in existing) {
            existing.add(stamp)
        }
        val trimmed = if (existing.size > 120) existing.takeLast(120).toSet() else existing.toSet()
        prefs.edit().putStringSet(KEY_NOTIFIED_STAMPS, trimmed).apply()
    }

    companion object {
        private const val PREFS_NAME = "openinbox_prefs"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_SAVED_EMAIL = "saved_email"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_SYNC_INTERVAL = "sync_interval_minutes"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_REMOTE_IMAGES = "always_load_remote_images"
        private const val KEY_LAST_NOTIFIED_AT = "last_notified_at"
        private const val KEY_NOTIFIED_STAMPS = "notified_stamps"

        fun normalizeServerUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return BuildConfig.DEFAULT_SERVER_URL
            val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
            return try {
                val uri = URI(withScheme)
                val scheme = (uri.scheme ?: "https").lowercase()
                val host = uri.host ?: return BuildConfig.DEFAULT_SERVER_URL
                val portPart = if (uri.port != -1 &&
                    !((scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80))
                ) {
                    ":${uri.port}"
                } else {
                    ""
                }
                "$scheme://$host$portPart"
            } catch (_: Exception) {
                withScheme.trimEnd('/')
            }
        }
    }
}
