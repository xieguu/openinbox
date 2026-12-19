package dev.openinbox.android.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.openinbox.android.data.AttachmentDto
import java.io.ByteArrayInputStream

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlMailView(
    html: String,
    baseUrl: String,
    attachments: List<AttachmentDto>,
    allowRemoteImagesByDefault: Boolean,
    onMailtoClick: ((Uri) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var allowRemote by remember(allowRemoteImagesByDefault) {
        mutableStateOf(allowRemoteImagesByDefault)
    }
    var blockedDetected by remember(html) { mutableStateOf(false) }

    val preparedHtml = remember(html, baseUrl, attachments, isDark) {
        var resolved = html.replace(
            Regex("<script\\b[^<]*(?:(?!</script>)<[^<]*)*</script>", RegexOption.IGNORE_CASE),
            ""
        )
        for (att in attachments) {
            val cid = att.contentId?.trim('<', '>', ' ')
            if (!cid.isNullOrEmpty() && att.stored) {
                resolved = resolved.replace(
                    "cid:$cid",
                    "$baseUrl/api/attachments/${att.id}?inline=1",
                    ignoreCase = true,
                )
            }
        }
        val textColor = if (isDark) "#E2E8F0" else "#0F172A"
        val linkColor = if (isDark) "#818CF8" else "#4F46E5"
        val quoteBorder = if (isDark) "#334155" else "#CBD5E1"
        val quoteText = if (isDark) "#94A3B8" else "#475569"

        """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=2.0">
            <style>
                html, body {
                    margin: 0;
                    padding: 2px 0;
                    background: transparent;
                    color: $textColor;
                    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                    font-size: 15px;
                    line-height: 1.58;
                    word-break: break-word;
                    overflow-wrap: anywhere;
                }
                img {
                    max-width: 100% !important;
                    height: auto !important;
                }
                table {
                    max-width: 100% !important;
                }
                pre, code {
                    white-space: pre-wrap;
                    word-break: break-all;
                }
                a {
                    color: $linkColor;
                }
                blockquote {
                    margin: 8px 0;
                    padding-left: 12px;
                    border-left: 3px solid $quoteBorder;
                    color: $quoteText;
                }
            </style>
        </head>
        <body>$resolved</body>
        </html>
        """.trimIndent()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (blockedDetected && !allowRemote) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.HideImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "已拦截远程图片以保护隐私",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { allowRemote = true }) {
                        Text("显示图片", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        val renderKey = "$allowRemote|$isDark|${preparedHtml.hashCode()}"

        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = true
                    settings.apply {
                        javaScriptEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        domStorageEnabled = false
                        loadsImagesAutomatically = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        setSupportZoom(false)
                    }
                }
            },
            update = { webView ->
                webView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val urlStr = request?.url?.toString() ?: return null
                        if (!allowRemote &&
                            (urlStr.startsWith("http://", true) || urlStr.startsWith("https://", true)) &&
                            !urlStr.startsWith(baseUrl, ignoreCase = true)
                        ) {
                            view?.post { blockedDetected = true }
                            return WebResourceResponse(
                                "image/png",
                                "UTF-8",
                                ByteArrayInputStream(ByteArray(0)),
                            )
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val uri = request?.url ?: return false
                        if (uri.scheme.equals("mailto", ignoreCase = true)) {
                            onMailtoClick?.invoke(uri)
                            return true
                        }
                        if (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            return true
                        }
                        return true
                    }
                }

                if (webView.tag != renderKey) {
                    webView.tag = renderKey
                    webView.loadDataWithBaseURL(
                        baseUrl,
                        preparedHtml,
                        "text/html",
                        "UTF-8",
                        null,
                    )
                }
            },
        )
    }
}
