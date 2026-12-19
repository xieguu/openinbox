package dev.openinbox.android.ui.util

import androidx.compose.ui.graphics.Color
import dev.openinbox.android.data.EmailAddressDto
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object Formatters {

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val monthDayFormatter = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
    private val yearDateFormatter = DateTimeFormatter.ofPattern("yyyy/M/d", Locale.CHINA)
    private val fullDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)

    private val avatarPalette = listOf(
        Color(0xFF4F46E5),
        Color(0xFF2563EB),
        Color(0xFF0891B2),
        Color(0xFF059669),
        Color(0xFFD97706),
        Color(0xFFDC2626),
        Color(0xFF9333EA),
        Color(0xFFDB2777),
    )

    fun formatRelativeTime(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        val nowMs = System.currentTimeMillis()
        val diff = nowMs - epochMs
        if (diff in 0 until 60_000L) return "刚刚"

        val zone = ZoneId.systemDefault()
        val dateTime = Instant.ofEpochMilli(epochMs).atZone(zone)
        val today = LocalDate.now(zone)
        val msgDate = dateTime.toLocalDate()

        return when {
            msgDate == today -> dateTime.format(timeFormatter)
            msgDate == today.minusDays(1) -> "昨天"
            msgDate.year == today.year -> dateTime.format(monthDayFormatter)
            else -> dateTime.format(yearDateFormatter)
        }
    }

    fun formatFullDateTime(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(fullDateTimeFormatter)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "${bytes} B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun avatarInitial(label: String): String {
        val cleaned = label.trim().trim('"', '\'', '<', '>')
        if (cleaned.isEmpty()) return "?"
        val first = cleaned.first()
        return first.uppercaseChar().toString()
    }

    fun avatarColor(seed: String): Color {
        val idx = abs(seed.lowercase().hashCode()) % avatarPalette.size
        return avatarPalette[idx]
    }

    fun parseAddressToken(raw: String): EmailAddressDto? {
        val s = raw.trim().trim(',', ';')
        if (s.isEmpty()) return null
        val angleMatch = Regex("""^(.*?)<([^<>@\s]+@[^<>@\s]+\.[^<>@\s]+)>$""").find(s)
        if (angleMatch != null) {
            val name = angleMatch.groupValues[1].trim().trim('"', '\'')
            val addr = angleMatch.groupValues[2].trim().lowercase()
            return EmailAddressDto(name = name, address = addr)
        }
        if (Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""").matches(s)) {
            return EmailAddressDto(name = "", address = s.lowercase())
        }
        return null
    }

    fun escapeHtml(text: String): String = buildString(text.length + 32) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    fun plainTextToHtml(text: String): String {
        if (text.isBlank()) return "<div></div>"
        val lines = text.split("\n")
        return buildString {
            append("<div style=\"font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; font-size: 15px; line-height: 1.6; color: #111827;\">")
            for (line in lines) {
                if (line.isBlank()) {
                    append("<br>")
                } else {
                    append("<div>")
                    append(escapeHtml(line))
                    append("</div>")
                }
            }
            append("</div>")
        }
    }

    fun folderDisplayName(view: String): String = when (view) {
        "inbox" -> "收件箱"
        "starred" -> "星标邮件"
        "sent" -> "已发送"
        "drafts" -> "草稿箱"
        "snoozed" -> "稍后处理"
        "archive" -> "已归档"
        "allmail" -> "所有邮件"
        "spam" -> "垃圾邮件"
        "trash" -> "回收站"
        "scheduled" -> "定时发送"
        "assigned" -> "分配给我"
        else -> view
    }
}
