package dev.openinbox.android.data

import android.content.Context
import android.webkit.CookieManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.ConcurrentHashMap

class PersistentCookieJar(context: Context) : CookieJar {

    @Serializable
    private data class StoredCookie(
        val name: String,
        val value: String,
        val expiresAt: Long,
        val domain: String,
        val path: String,
        val secure: Boolean,
        val httpOnly: Boolean,
        val hostOnly: Boolean,
    ) {
        fun toOkHttpCookie(): Cookie {
            val builder = Cookie.Builder()
                .name(name)
                .value(value)
                .expiresAt(expiresAt)
                .path(path)
            if (hostOnly) builder.hostOnlyDomain(domain) else builder.domain(domain)
            if (secure) builder.secure()
            if (httpOnly) builder.httpOnly()
            return builder.build()
        }

        companion object {
            fun from(cookie: Cookie): StoredCookie = StoredCookie(
                name = cookie.name,
                value = cookie.value,
                expiresAt = cookie.expiresAt,
                domain = cookie.domain,
                path = cookie.path,
                secure = cookie.secure,
                httpOnly = cookie.httpOnly,
                hostOnly = cookie.hostOnly,
            )
        }
    }

    private val prefs =
        context.applicationContext.getSharedPreferences("openinbox_cookies", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, Cookie>()

    init {
        loadFromDisk()
    }

    private fun cookieKey(cookie: Cookie): String =
        "${cookie.domain}|${cookie.path}|${cookie.name}"

    private fun loadFromDisk() {
        val raw = prefs.getString(KEY_COOKIES_JSON, null) ?: return
        try {
            val list = json.decodeFromString<List<StoredCookie>>(raw)
            val now = System.currentTimeMillis()
            for (sc in list) {
                if (sc.expiresAt > now) {
                    val cookie = sc.toOkHttpCookie()
                    cache[cookieKey(cookie)] = cookie
                }
            }
        } catch (_: Exception) {
            prefs.edit().remove(KEY_COOKIES_JSON).apply()
        }
    }

    @Synchronized
    private fun persistToDisk() {
        val now = System.currentTimeMillis()
        val valid = cache.values.filter { it.expiresAt > now }.map { StoredCookie.from(it) }
        prefs.edit().putString(KEY_COOKIES_JSON, json.encodeToString(valid)).apply()
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        var changed = false
        for (cookie in cookies) {
            val key = cookieKey(cookie)
            if (cookie.expiresAt <= now || cookie.value.isEmpty()) {
                if (cache.remove(key) != null) changed = true
            } else {
                cache[key] = cookie
                changed = true
            }
        }
        if (changed) {
            persistToDisk()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val expiredKeys = mutableListOf<String>()
        val result = mutableListOf<Cookie>()
        for ((key, cookie) in cache.entries) {
            if (cookie.expiresAt <= now) {
                expiredKeys.add(key)
            } else if (cookie.matches(url)) {
                result.add(cookie)
            }
        }
        if (expiredKeys.isNotEmpty()) {
            expiredKeys.forEach { cache.remove(it) }
            persistToDisk()
        }
        return result
    }

    fun getCsrfToken(baseUrl: String): String? {
        val httpUrl = baseUrl.toHttpUrlOrNull() ?: return null
        return loadForRequest(httpUrl).firstOrNull { it.name == "oi_csrf" }?.value
    }

    fun hasSessionCookie(baseUrl: String): Boolean {
        val httpUrl = baseUrl.toHttpUrlOrNull() ?: return false
        return loadForRequest(httpUrl).any { it.name == "oi_session" && it.value.isNotBlank() }
    }

    fun syncToWebView(baseUrl: String) {
        val httpUrl = baseUrl.toHttpUrlOrNull() ?: return
        try {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            for (cookie in loadForRequest(httpUrl)) {
                val sb = StringBuilder("${cookie.name}=${cookie.value}; Path=${cookie.path}")
                if (cookie.secure) sb.append("; Secure")
                if (cookie.httpOnly) sb.append("; HttpOnly")
                sb.append("; SameSite=Lax")
                cm.setCookie(baseUrl, sb.toString())
            }
            cm.flush()
        } catch (_: Exception) {
            // WebView engine unavailable on headless/stripped ROMs
        }
    }

    fun clearAll() {
        cache.clear()
        prefs.edit().remove(KEY_COOKIES_JSON).apply()
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val KEY_COOKIES_JSON = "cookies_v1"
    }
}
