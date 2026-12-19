package dev.openinbox.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(
    val status: Int,
    val code: String,
    override val message: String,
) : IOException(message)

class OpenInboxApi(
    private val prefs: AppPreferences,
    val cookieJar: PersistentCookieJar,
) {

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val baseUrl: String
        get() = prefs.serverUrl

    private suspend fun ensureCsrfCookieIfNeeded() {
        val currentBase = baseUrl
        if (cookieJar.getCsrfToken(currentBase).isNullOrBlank()) {
            executeRawRequest(method = "GET", path = "/auth/session", allowCsrfRetry = false)
        }
    }

    private suspend fun executeRawRequest(
        method: String,
        path: String,
        query: Map<String, String?> = emptyMap(),
        jsonBody: String? = null,
        rawBody: RequestBody? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        allowCsrfRetry: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        val upperMethod = method.uppercase()
        if (upperMethod != "GET" && upperMethod != "HEAD") {
            ensureCsrfCookieIfNeeded()
        }

        val currentBase = baseUrl
        val urlBuilder = "$currentBase/api$path".toHttpUrl().newBuilder()
        for ((k, v) in query) {
            if (!v.isNullOrBlank()) {
                urlBuilder.addQueryParameter(k, v)
            }
        }

        val body: RequestBody? = when {
            rawBody != null -> rawBody
            jsonBody != null -> jsonBody.toRequestBody(JSON_MEDIA_TYPE)
            upperMethod == "POST" || upperMethod == "PUT" || upperMethod == "PATCH" ->
                "{}".toRequestBody(JSON_MEDIA_TYPE)
            else -> null
        }

        val reqBuilder = Request.Builder()
            .url(urlBuilder.build())
            .method(upperMethod, body)
            .header("Accept", "application/json")
            .header("User-Agent", "OpenInbox-Android/1.0")

        if (upperMethod != "GET" && upperMethod != "HEAD") {
            reqBuilder.header("Origin", currentBase)
            cookieJar.getCsrfToken(currentBase)?.let { csrf ->
                reqBuilder.header("X-CSRF-Token", csrf)
            }
        }

        for ((hk, hv) in extraHeaders) {
            reqBuilder.header(hk, hv)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { res ->
            val responseText = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val parsedErr = runCatching {
                    json.decodeFromString<ApiErrorEnvelope>(responseText).error
                }.getOrNull()
                val errCode = parsedErr?.code ?: "http_${res.code}"
                if (res.code == 403 && errCode == "csrf" && allowCsrfRetry && upperMethod != "GET") {
                    executeRawRequest(method = "GET", path = "/auth/session", allowCsrfRetry = false)
                    return@withContext executeRawRequest(
                        method = method,
                        path = path,
                        query = query,
                        jsonBody = jsonBody,
                        rawBody = rawBody,
                        extraHeaders = extraHeaders,
                        allowCsrfRetry = false,
                    )
                }
                val friendlyMsg = localizeError(res.code, errCode, parsedErr?.message)
                throw ApiException(res.code, errCode, friendlyMsg)
            }
            responseText
        }
    }

    private suspend inline fun <reified T> requestJson(
        method: String,
        path: String,
        query: Map<String, String?> = emptyMap(),
        jsonBody: String? = null,
        rawBody: RequestBody? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): T {
        val raw = executeRawRequest(
            method = method,
            path = path,
            query = query,
            jsonBody = jsonBody,
            rawBody = rawBody,
            extraHeaders = extraHeaders,
        )
        return json.decodeFromString<T>(raw.ifBlank { "{}" })
    }

    suspend fun getSession(): SessionResponse =
        requestJson(method = "GET", path = "/auth/session")

    suspend fun login(email: String, password: String): LoginResponse =
        requestJson(
            method = "POST",
            path = "/auth/login",
            jsonBody = json.encodeToString(LoginRequest(email.trim(), password)),
        )

    suspend fun verify2fa(code: String): OkResponse =
        requestJson(
            method = "POST",
            path = "/auth/2fa",
            jsonBody = json.encodeToString(TotpRequest(code.trim())),
        )

    suspend fun logout(): OkResponse =
        requestJson(method = "POST", path = "/auth/logout")

    suspend fun changePassword(current: String, next: String): OkResponse =
        requestJson(
            method = "POST",
            path = "/account/password",
            jsonBody = json.encodeToString(PasswordChangeRequest(current, next)),
        )

    suspend fun getMailboxes(): List<MailboxDto> =
        requestJson(method = "GET", path = "/mailboxes")

    suspend fun syncStates(): SyncResponse =
        requestJson(method = "GET", path = "/sync")

    suspend fun listThreads(
        mailbox: String = "all",
        view: String = "inbox",
        labelId: Long? = null,
        cursor: String? = null,
    ): ThreadListResponse =
        requestJson(
            method = "GET",
            path = "/threads",
            query = mapOf(
                "mailbox" to mailbox,
                "view" to view,
                "label" to labelId?.toString(),
                "cursor" to cursor,
            ),
        )

    suspend fun searchThreads(
        query: String,
        mailbox: String = "all",
    ): SearchResponse =
        requestJson(
            method = "GET",
            path = "/search",
            query = mapOf(
                "q" to query,
                "mailbox" to mailbox,
            ),
        )

    suspend fun getThread(threadId: Long): ThreadDetailResponse =
        requestJson(method = "GET", path = "/threads/$threadId")

    suspend fun getMessageBody(messageId: Long): MessageBodyResponse =
        requestJson(method = "GET", path = "/messages/$messageId/body")

    suspend fun threadAction(
        threadIds: List<Long>,
        action: String,
        labelId: Long? = null,
        until: Long? = null,
    ): ThreadActionResponse =
        requestJson(
            method = "POST",
            path = "/threads/actions",
            jsonBody = json.encodeToString(
                ThreadActionRequest(
                    threadIds = threadIds,
                    action = action,
                    labelId = labelId,
                    until = until,
                )
            ),
        )

    suspend fun addNote(threadId: Long, body: String): IdResponse =
        requestJson(
            method = "POST",
            path = "/threads/$threadId/notes",
            jsonBody = json.encodeToString(CreateNoteRequest(body)),
        )

    suspend fun deleteNote(noteId: Long): OkResponse =
        requestJson(method = "DELETE", path = "/notes/$noteId")

    suspend fun createLabel(mailboxId: Long, name: String, color: String): IdResponse =
        requestJson(
            method = "POST",
            path = "/mailboxes/$mailboxId/labels",
            jsonBody = json.encodeToString(CreateLabelRequest(name.trim(), color)),
        )

    suspend fun deleteLabel(labelId: Long): OkResponse =
        requestJson(method = "DELETE", path = "/labels/$labelId")

    suspend fun searchContacts(query: String): List<ContactDto> {
        if (query.isBlank()) return emptyList()
        return requestJson(
            method = "GET",
            path = "/contacts",
            query = mapOf("q" to query.trim()),
        )
    }

    suspend fun saveDraft(draft: ComposeRequest, draftId: Long? = null): DraftResponse =
        if (draftId == null) {
            requestJson(
                method = "POST",
                path = "/drafts",
                jsonBody = json.encodeToString(draft),
            )
        } else {
            requestJson(
                method = "PUT",
                path = "/drafts/$draftId",
                jsonBody = json.encodeToString(draft),
            )
        }

    suspend fun deleteDraft(draftId: Long): OkResponse =
        requestJson(method = "DELETE", path = "/drafts/$draftId")

    suspend fun sendDraft(draftId: Long, sendAt: Long? = null) {
        requestJson<JsonElement>(
            method = "POST",
            path = "/drafts/$draftId/send",
            jsonBody = json.encodeToString(SendDraftRequest(sendAt)),
        )
    }

    suspend fun uploadAttachment(
        filename: String,
        contentType: String,
        bytes: ByteArray,
    ): UploadResponse {
        val safeMedia = runCatching { contentType.toMediaType() }
            .getOrElse { "application/octet-stream".toMediaType() }
        val encodedName = URLEncoder.encode(filename, "UTF-8").replace("+", "%20")
        return requestJson(
            method = "POST",
            path = "/uploads",
            rawBody = bytes.toRequestBody(safeMedia),
            extraHeaders = mapOf("X-Filename" to encodedName),
        )
    }

    suspend fun deleteUpload(uploadId: String): OkResponse =
        requestJson(method = "DELETE", path = "/uploads/$uploadId")

    suspend fun downloadAttachmentToFile(attachmentId: Long, targetFile: File): File =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$baseUrl/api/attachments/$attachmentId")
                .get()
                .header("User-Agent", "OpenInbox-Android/1.0")
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val text = res.body?.string().orEmpty()
                    val parsed = runCatching {
                        json.decodeFromString<ApiErrorEnvelope>(text).error
                    }.getOrNull()
                    throw ApiException(
                        res.code,
                        parsed?.code ?: "download_failed",
                        localizeError(res.code, parsed?.code ?: "download_failed", parsed?.message),
                    )
                }
                val body = res.body ?: throw ApiException(500, "empty_body", "附件内容为空")
                targetFile.parentFile?.mkdirs()
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                targetFile
            }
        }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun localizeError(status: Int, code: String, rawMessage: String?): String {
            return when (code) {
                "invalid_login" -> "邮箱地址或密码不正确"
                "invalid_code" -> "两步验证码无效，请检查验证器中的最新验证码"
                "disabled" -> "该账号已被停用，请联系管理员"
                "wrong_password" -> "当前密码不正确"
                "mfa_required" -> "请输入两步验证码"
                "password_change_required" -> "首次登录请先设置新密码"
                "setup_required" -> "服务端尚未完成初始化配置，请先打开网页完成初始化"
                "attachments_disabled" -> "服务端尚未开启 R2 附件存储（可在管理后台 > 集成中开启）"
                "not_stored" -> "该附件未被存储（收信时未开启 R2 附件功能）"
                "csrf" -> "安全令牌已过期，请下拉刷新或重试"
                "unauthorized" -> "登录状态已失效，请重新登录"
                else -> when {
                    status == 429 -> "操作过于频繁，请稍后再试"
                    status == 401 -> rawMessage ?: "登录已过期，请重新登录"
                    !rawMessage.isNullOrBlank() -> rawMessage
                    else -> "请求失败（HTTP $status）"
                }
            }
        }
    }
}
