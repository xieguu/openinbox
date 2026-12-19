package dev.openinbox.android.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.openinbox.android.data.ApiException
import dev.openinbox.android.data.AppPreferences
import dev.openinbox.android.data.AttachmentDto
import dev.openinbox.android.data.ComposeRequest
import dev.openinbox.android.data.ContactDto
import dev.openinbox.android.data.EmailAddressDto
import dev.openinbox.android.data.LabelDto
import dev.openinbox.android.data.MailboxDto
import dev.openinbox.android.data.MessageBodyResponse
import dev.openinbox.android.data.MessageDto
import dev.openinbox.android.data.OpenInboxApi
import dev.openinbox.android.data.SessionResponse
import dev.openinbox.android.data.ThreadDetailResponse
import dev.openinbox.android.data.ThreadSummaryDto
import dev.openinbox.android.ui.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AuthStage {
    Checking,
    NeedsLogin,
    Needs2FA,
    NeedsPasswordChange,
    Authenticated,
}

data class UploadedItem(
    val uploadId: String? = null,
    val existingAttachmentId: Long? = null,
    val filename: String,
    val size: Long,
)

data class ComposeDraftState(
    val draftId: Long? = null,
    val mailboxId: Long = 0L,
    val fromAddress: String = "",
    val to: List<EmailAddressDto> = emptyList(),
    val cc: List<EmailAddressDto> = emptyList(),
    val bcc: List<EmailAddressDto> = emptyList(),
    val subject: String = "",
    val bodyText: String = "",
    val quotedHtml: String? = null,
    val replyToMessageId: Long? = null,
    val attachments: List<UploadedItem> = emptyList(),
    val isUploading: Boolean = false,
    val isSavingOrSending: Boolean = false,
)

data class SenderOption(
    val mailboxId: Long,
    val address: String,
    val displayName: String,
    val signature: String,
)

data class AppUiState(
    val authStage: AuthStage = AuthStage.Checking,
    val authBusy: Boolean = false,
    val authError: String? = null,
    val serverUrl: String = "",
    val savedEmail: String = "",
    val session: SessionResponse? = null,

    val mailboxes: List<MailboxDto> = emptyList(),
    val selectedMailboxId: Long? = null, // null = all mailboxes
    val currentView: String = "inbox",
    val selectedLabel: LabelDto? = null,

    val searchMode: Boolean = false,
    val searchQuery: String = "",

    val threads: List<ThreadSummaryDto> = emptyList(),
    val nextCursor: String? = null,
    val isLoadingThreads: Boolean = false,
    val isLoadingMore: Boolean = false,
    val listError: String? = null,
    val selectedThreadIds: Set<Long> = emptySet(),

    val activeThreadId: Long? = null,
    val activeThreadDetail: ThreadDetailResponse? = null,
    val deferredBodies: Map<Long, MessageBodyResponse> = emptyMap(),
    val isLoadingThreadDetail: Boolean = false,
    val downloadingAttachmentIds: Set<Long> = emptySet(),

    val composeOpen: Boolean = false,
    val composeState: ComposeDraftState = ComposeDraftState(),
    val contactSuggestions: List<ContactDto> = emptyList(),

    val settingsOpen: Boolean = false,
    val adminWebOpen: Boolean = false,
    val themeMode: String = "system",
    val notificationsEnabled: Boolean = true,
    val syncIntervalMinutes: Int = 15,
    val alwaysLoadRemoteImages: Boolean = false,
) {
    val totalInboxUnread: Int
        get() = mailboxes.sumOf { it.inboxUnread }

    val availableSenders: List<SenderOption>
        get() = mailboxes.filter { it.canSend }.flatMap { box ->
            val addrs = if (box.addresses.isNotEmpty()) {
                box.addresses
            } else {
                listOf(dev.openinbox.android.data.MailboxAddressDto(0L, box.address, true, box.displayName))
            }
            addrs.map { a ->
                SenderOption(
                    mailboxId = box.id,
                    address = a.address,
                    displayName = a.displayName?.takeIf { it.isNotBlank() } ?: box.displayName,
                    signature = box.signature,
                )
            }
        }

    val currentViewTitle: String
        get() = when {
            searchMode -> "搜索邮件"
            currentView == "label" && selectedLabel != null -> selectedLabel.name
            else -> Formatters.folderDisplayName(currentView)
        }
}

class MailViewModel(
    private val appContext: Context,
    private val prefs: AppPreferences,
    val api: OpenInboxApi,
    private val onRescheduleSync: () -> Unit,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AppUiState(
            serverUrl = prefs.serverUrl,
            savedEmail = prefs.savedEmail,
            themeMode = prefs.themeMode,
            notificationsEnabled = prefs.notificationsEnabled,
            syncIntervalMinutes = prefs.syncIntervalMinutes,
            alwaysLoadRemoteImages = prefs.alwaysLoadRemoteImages,
        )
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _openFileEvents = MutableSharedFlow<Pair<File, String>>(extraBufferCapacity = 4)
    val openFileEvents: SharedFlow<Pair<File, String>> = _openFileEvents.asSharedFlow()

    private var syncLoopJob: Job? = null
    private var lastSyncStates: Map<String, Long> = emptyMap()
    private var pendingOpenThreadId: Long? = null
    private var pendingMailtoUri: Uri? = null

    init {
        bootstrapSession()
    }

    private fun emitToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    fun handleIncomingThreadIntent(threadId: Long) {
        if (threadId <= 0L) return
        if (_uiState.value.authStage == AuthStage.Authenticated) {
            openThread(threadId)
        } else {
            pendingOpenThreadId = threadId
        }
    }

    fun handleMailtoIntent(uri: Uri) {
        if (_uiState.value.authStage == AuthStage.Authenticated) {
            openComposeFromMailto(uri)
        } else {
            pendingMailtoUri = uri
        }
    }

    fun bootstrapSession() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    authStage = AuthStage.Checking,
                    authError = null,
                    serverUrl = prefs.serverUrl,
                    savedEmail = prefs.savedEmail,
                )
            }
            try {
                val sess = api.getSession()
                val user = sess.user
                when {
                    user == null -> {
                        stopForegroundSync()
                        _uiState.update {
                            it.copy(session = sess, authStage = AuthStage.NeedsLogin)
                        }
                    }
                    user.mfaPending -> {
                        _uiState.update {
                            it.copy(session = sess, authStage = AuthStage.Needs2FA)
                        }
                    }
                    user.mustChangePassword -> {
                        _uiState.update {
                            it.copy(session = sess, authStage = AuthStage.NeedsPasswordChange)
                        }
                    }
                    else -> {
                        prefs.savedEmail = user.email
                        prefs.ensureNotificationBaselineInitialized()
                        api.cookieJar.syncToWebView(prefs.serverUrl)
                        _uiState.update {
                            it.copy(
                                session = sess,
                                savedEmail = user.email,
                                authStage = AuthStage.Authenticated,
                            )
                        }
                        onAuthenticatedReady()
                    }
                }
            } catch (e: Exception) {
                // If network is temporarily unreachable while we have a stored session cookie, show login with retry message
                _uiState.update {
                    it.copy(
                        authStage = AuthStage.NeedsLogin,
                        authError = "连接服务器失败：${e.message ?: "请检查网络或服务器地址"}",
                    )
                }
            }
        }
    }

    private suspend fun onAuthenticatedReady() {
        onRescheduleSync()
        refreshAll(silent = false)
        startForegroundSync()
        pendingOpenThreadId?.let { tid ->
            pendingOpenThreadId = null
            openThread(tid)
        }
        pendingMailtoUri?.let { uri ->
            pendingMailtoUri = null
            openComposeFromMailto(uri)
        }
    }

    private fun startForegroundSync() {
        syncLoopJob?.cancel()
        syncLoopJob = viewModelScope.launch {
            while (isActive) {
                delay(25_000L)
                if (_uiState.value.authStage != AuthStage.Authenticated) continue
                runCatching {
                    val sync = api.syncStates()
                    if (lastSyncStates.isNotEmpty() && sync.states != lastSyncStates) {
                        refreshAll(silent = true)
                    }
                    lastSyncStates = sync.states
                }
            }
        }
    }

    private fun stopForegroundSync() {
        syncLoopJob?.cancel()
        syncLoopJob = null
    }

    fun updateServerUrl(newUrl: String) {
        val normalized = AppPreferences.normalizeServerUrl(newUrl)
        val old = prefs.serverUrl
        prefs.serverUrl = normalized
        if (old != normalized) {
            api.cookieJar.clearAll()
        }
        _uiState.update { it.copy(serverUrl = normalized, authError = null) }
        bootstrapSession()
    }

    fun login(email: String, password: String) {
        if (email.isBlank() || password.isEmpty()) {
            _uiState.update { it.copy(authError = "请输入邮箱地址和密码") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null) }
            try {
                prefs.savedEmail = email.trim()
                val res = api.login(email.trim(), password)
                val sess = api.getSession()
                when {
                    res.mfaRequired || sess.user?.mfaPending == true -> {
                        _uiState.update {
                            it.copy(
                                authBusy = false,
                                session = sess,
                                savedEmail = email.trim(),
                                authStage = AuthStage.Needs2FA,
                            )
                        }
                    }
                    res.mustChangePassword || sess.user?.mustChangePassword == true -> {
                        _uiState.update {
                            it.copy(
                                authBusy = false,
                                session = sess,
                                savedEmail = email.trim(),
                                authStage = AuthStage.NeedsPasswordChange,
                            )
                        }
                    }
                    else -> {
                        prefs.ensureNotificationBaselineInitialized()
                        api.cookieJar.syncToWebView(prefs.serverUrl)
                        _uiState.update {
                            it.copy(
                                authBusy = false,
                                session = sess,
                                savedEmail = email.trim(),
                                authStage = AuthStage.Authenticated,
                            )
                        }
                        onAuthenticatedReady()
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(authBusy = false, authError = e.message ?: "登录失败")
                }
            }
        }
    }

    fun submit2fa(code: String) {
        if (code.trim().length < 6) {
            _uiState.update { it.copy(authError = "请输入至少 6 位验证码或恢复码") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null) }
            try {
                api.verify2fa(code.trim())
                val sess = api.getSession()
                if (sess.user?.mustChangePassword == true) {
                    _uiState.update {
                        it.copy(authBusy = false, session = sess, authStage = AuthStage.NeedsPasswordChange)
                    }
                } else {
                    prefs.ensureNotificationBaselineInitialized()
                    api.cookieJar.syncToWebView(prefs.serverUrl)
                    _uiState.update {
                        it.copy(authBusy = false, session = sess, authStage = AuthStage.Authenticated)
                    }
                    onAuthenticatedReady()
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(authBusy = false, authError = e.message ?: "验证失败")
                }
            }
        }
    }

    fun changePassword(current: String, next: String, onSuccess: (() -> Unit)? = null) {
        if (next.length < 10) {
            val msg = "新密码长度至少需要 10 位"
            if (_uiState.value.authStage == AuthStage.NeedsPasswordChange) {
                _uiState.update { it.copy(authError = msg) }
            } else {
                emitToast(msg)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null) }
            try {
                api.changePassword(current, next)
                val sess = api.getSession()
                val wasForced = _uiState.value.authStage == AuthStage.NeedsPasswordChange
                _uiState.update {
                    it.copy(
                        authBusy = false,
                        session = sess,
                        authStage = AuthStage.Authenticated,
                    )
                }
                emitToast("密码已更新")
                onSuccess?.invoke()
                if (wasForced) {
                    onAuthenticatedReady()
                }
            } catch (e: Exception) {
                val msg = e.message ?: "修改密码失败"
                if (_uiState.value.authStage == AuthStage.NeedsPasswordChange) {
                    _uiState.update { it.copy(authBusy = false, authError = msg) }
                } else {
                    _uiState.update { it.copy(authBusy = false) }
                    emitToast(msg)
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            stopForegroundSync()
            runCatching { api.logout() }
            api.cookieJar.clearAll()
            _uiState.update {
                AppUiState(
                    authStage = AuthStage.NeedsLogin,
                    serverUrl = prefs.serverUrl,
                    savedEmail = prefs.savedEmail,
                    themeMode = prefs.themeMode,
                    notificationsEnabled = prefs.notificationsEnabled,
                    syncIntervalMinutes = prefs.syncIntervalMinutes,
                    alwaysLoadRemoteImages = prefs.alwaysLoadRemoteImages,
                )
            }
        }
    }

    fun refreshAll(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoadingThreads = true, listError = null) }
            }
            try {
                val boxes = api.getMailboxes()
                lastSyncStates = boxes.associate { it.id.toString() to it.state }
                val state = _uiState.value
                val mailboxParam = state.selectedMailboxId?.toString() ?: "all"
                if (state.searchMode && state.searchQuery.isNotBlank()) {
                    val res = api.searchThreads(state.searchQuery, mailboxParam)
                    _uiState.update {
                        it.copy(
                            mailboxes = boxes,
                            threads = res.threads,
                            nextCursor = null,
                            isLoadingThreads = false,
                            listError = null,
                        )
                    }
                } else {
                    val res = api.listThreads(
                        mailbox = mailboxParam,
                        view = state.currentView,
                        labelId = state.selectedLabel?.id,
                        cursor = null,
                    )
                    _uiState.update {
                        it.copy(
                            mailboxes = boxes,
                            threads = res.threads,
                            nextCursor = res.nextCursor,
                            isLoadingThreads = false,
                            listError = null,
                        )
                    }
                }
            } catch (e: ApiException) {
                if (e.status == 401) {
                    logout()
                    return@launch
                }
                _uiState.update {
                    it.copy(isLoadingThreads = false, listError = e.message)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoadingThreads = false, listError = e.message ?: "加载失败")
                }
            }
        }
    }

    fun loadMoreThreads() {
        val state = _uiState.value
        val cursor = state.nextCursor ?: return
        if (state.isLoadingMore || state.isLoadingThreads || state.searchMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            try {
                val res = api.listThreads(
                    mailbox = state.selectedMailboxId?.toString() ?: "all",
                    view = state.currentView,
                    labelId = state.selectedLabel?.id,
                    cursor = cursor,
                )
                _uiState.update { cur ->
                    val existingIds = cur.threads.mapTo(HashSet()) { it.id }
                    val merged = cur.threads + res.threads.filterNot { it.id in existingIds }
                    cur.copy(
                        threads = merged,
                        nextCursor = res.nextCursor,
                        isLoadingMore = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoadingMore = false) }
                emitToast(e.message ?: "加载更多失败")
            }
        }
    }

    fun selectMailbox(mailboxId: Long?) {
        _uiState.update {
            it.copy(
                selectedMailboxId = mailboxId,
                selectedThreadIds = emptySet(),
                selectedLabel = if (it.currentView == "label" && mailboxId != null &&
                    it.mailboxes.find { b -> b.id == mailboxId }?.labels?.none { l -> l.id == it.selectedLabel?.id } == true
                ) null else it.selectedLabel,
                currentView = if (it.currentView == "label" && mailboxId != null &&
                    it.mailboxes.find { b -> b.id == mailboxId }?.labels?.none { l -> l.id == it.selectedLabel?.id } == true
                ) "inbox" else it.currentView,
            )
        }
        refreshAll()
    }

    fun selectFolder(view: String) {
        _uiState.update {
            it.copy(
                currentView = view,
                selectedLabel = null,
                searchMode = false,
                searchQuery = "",
                selectedThreadIds = emptySet(),
                activeThreadId = null,
                activeThreadDetail = null,
            )
        }
        refreshAll()
    }

    fun selectLabel(label: LabelDto) {
        _uiState.update {
            it.copy(
                currentView = "label",
                selectedLabel = label,
                searchMode = false,
                searchQuery = "",
                selectedThreadIds = emptySet(),
                activeThreadId = null,
                activeThreadDetail = null,
            )
        }
        refreshAll()
    }

    fun setSearchMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                searchMode = enabled,
                searchQuery = if (enabled) it.searchQuery else "",
                selectedThreadIds = emptySet(),
            )
        }
        if (!enabled) refreshAll()
    }

    fun updateSearchQuery(query: String, submitNow: Boolean = false) {
        _uiState.update { it.copy(searchQuery = query, searchMode = true) }
        if (submitNow) {
            if (query.isBlank()) {
                _uiState.update { it.copy(threads = emptyList(), nextCursor = null) }
            } else {
                refreshAll()
            }
        }
    }

    fun toggleThreadSelection(threadId: Long) {
        _uiState.update { state ->
            val next = state.selectedThreadIds.toMutableSet()
            if (!next.add(threadId)) next.remove(threadId)
            state.copy(selectedThreadIds = next)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedThreadIds = emptySet()) }
    }

    fun openThread(threadId: Long) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeThreadId = threadId,
                    isLoadingThreadDetail = true,
                    activeThreadDetail = null,
                )
            }
            try {
                api.cookieJar.syncToWebView(prefs.serverUrl)
                val detail = api.getThread(threadId)
                _uiState.update {
                    it.copy(
                        activeThreadDetail = detail,
                        isLoadingThreadDetail = false,
                    )
                }
                if (detail.thread.unreadCount > 0) {
                    runCatching { api.threadAction(listOf(threadId), "read") }
                    _uiState.update { st ->
                        st.copy(
                            threads = st.threads.map { t ->
                                if (t.id == threadId) t.copy(unreadCount = 0) else t
                            },
                            mailboxes = runCatching { api.getMailboxes() }.getOrDefault(st.mailboxes),
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(activeThreadId = null, isLoadingThreadDetail = false)
                }
                emitToast(e.message ?: "无法打开邮件")
            }
        }
    }

    fun closeThread() {
        _uiState.update {
            it.copy(activeThreadId = null, activeThreadDetail = null)
        }
    }

    fun fetchDeferredMessageBody(messageId: Long) {
        if (_uiState.value.deferredBodies.containsKey(messageId)) return
        viewModelScope.launch {
            runCatching { api.getMessageBody(messageId) }
                .onSuccess { body ->
                    _uiState.update { st ->
                        st.copy(deferredBodies = st.deferredBodies + (messageId to body))
                    }
                }
        }
    }

    fun performThreadAction(
        threadIds: List<Long>,
        action: String,
        labelId: Long? = null,
        closeDetailAfter: Boolean = false,
        toastMessage: String? = null,
    ) {
        if (threadIds.isEmpty()) return
        viewModelScope.launch {
            try {
                api.threadAction(threadIds = threadIds, action = action, labelId = labelId)
                if (closeDetailAfter) {
                    _uiState.update {
                        it.copy(
                            activeThreadId = null,
                            activeThreadDetail = null,
                            selectedThreadIds = emptySet(),
                        )
                    }
                } else {
                    _uiState.update { it.copy(selectedThreadIds = emptySet()) }
                    val activeId = _uiState.value.activeThreadId
                    if (activeId != null && activeId in threadIds) {
                        runCatching { api.getThread(activeId) }.onSuccess { refreshed ->
                            _uiState.update { it.copy(activeThreadDetail = refreshed) }
                        }
                    }
                }
                toastMessage?.let { emitToast(it) }
                refreshAll(silent = true)
            } catch (e: Exception) {
                emitToast(e.message ?: "操作失败")
            }
        }
    }

    fun toggleStar(thread: ThreadSummaryDto) {
        val nextStar = !thread.starred
        _uiState.update { st ->
            st.copy(
                threads = st.threads.map {
                    if (it.id == thread.id) it.copy(starred = nextStar) else it
                },
                activeThreadDetail = st.activeThreadDetail?.let { d ->
                    if (d.thread.id == thread.id) d.copy(thread = d.thread.copy(starred = nextStar)) else d
                },
            )
        }
        performThreadAction(
            threadIds = listOf(thread.id),
            action = if (nextStar) "star" else "unstar",
        )
    }

    fun addThreadNote(threadId: Long, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            try {
                api.addNote(threadId, text.trim())
                val detail = api.getThread(threadId)
                _uiState.update { it.copy(activeThreadDetail = detail) }
                emitToast("备注已添加")
            } catch (e: Exception) {
                emitToast(e.message ?: "添加备注失败")
            }
        }
    }

    fun deleteThreadNote(threadId: Long, noteId: Long) {
        viewModelScope.launch {
            try {
                api.deleteNote(noteId)
                val detail = api.getThread(threadId)
                _uiState.update { it.copy(activeThreadDetail = detail) }
            } catch (e: Exception) {
                emitToast(e.message ?: "删除备注失败")
            }
        }
    }

    fun createNewLabel(mailboxId: Long, name: String, color: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                api.createLabel(mailboxId, name.trim(), color)
                refreshAll(silent = true)
                emitToast("已创建标签「${name.trim()}」")
            } catch (e: Exception) {
                emitToast(e.message ?: "创建标签失败")
            }
        }
    }

    fun downloadAndOpenAttachment(attachment: AttachmentDto) {
        if (!attachment.stored) {
            emitToast("该附件未保存在服务端（收信时未开启 R2 附件存储）")
            return
        }
        if (attachment.id in _uiState.value.downloadingAttachmentIds) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(downloadingAttachmentIds = it.downloadingAttachmentIds + attachment.id)
            }
            try {
                val safeName = attachment.filename
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                    .ifBlank { "attachment_${attachment.id}" }
                val dest = File(appContext.cacheDir, "attachments/${attachment.id}_$safeName")
                api.downloadAttachmentToFile(attachment.id, dest)
                _openFileEvents.tryEmit(dest to attachment.contentType)
            } catch (e: Exception) {
                emitToast(e.message ?: "下载附件失败")
            } finally {
                _uiState.update {
                    it.copy(downloadingAttachmentIds = it.downloadingAttachmentIds - attachment.id)
                }
            }
        }
    }

    // Compose -----------------------------------------------------------------------------------

    private fun defaultSenderFor(preferredMailboxId: Long? = null): SenderOption? {
        val senders = _uiState.value.availableSenders
        if (senders.isEmpty()) return null
        val targetBoxId = preferredMailboxId ?: _uiState.value.selectedMailboxId
        return senders.firstOrNull { it.mailboxId == targetBoxId } ?: senders.first()
    }

    private fun withSignatureBody(initialText: String, signature: String): String {
        val cleanSig = signature
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .trim()
        return if (cleanSig.isNotEmpty()) {
            if (initialText.isBlank()) "\n\n-- \n$cleanSig" else "$initialText\n\n-- \n$cleanSig"
        } else {
            initialText
        }
    }

    fun openNewCompose() {
        val sender = defaultSenderFor()
        if (sender == null) {
            emitToast("当前账号暂无可发信的邮箱地址")
            return
        }
        _uiState.update {
            it.copy(
                composeOpen = true,
                contactSuggestions = emptyList(),
                composeState = ComposeDraftState(
                    mailboxId = sender.mailboxId,
                    fromAddress = sender.address,
                    bodyText = withSignatureBody("", sender.signature),
                ),
            )
        }
    }

    private fun openComposeFromMailto(uri: Uri) {
        val sender = defaultSenderFor() ?: return
        val schemePart = uri.schemeSpecificPart.substringBefore('?')
        val toList = schemePart.split(',')
            .mapNotNull { Formatters.parseAddressToken(Uri.decode(it)) }
        val subject = uri.getQueryParameter("subject").orEmpty()
        val body = uri.getQueryParameter("body").orEmpty()
        _uiState.update {
            it.copy(
                composeOpen = true,
                contactSuggestions = emptyList(),
                composeState = ComposeDraftState(
                    mailboxId = sender.mailboxId,
                    fromAddress = sender.address,
                    to = toList,
                    subject = subject,
                    bodyText = withSignatureBody(body, sender.signature),
                ),
            )
        }
    }

    fun openReplyOrForward(
        thread: ThreadSummaryDto,
        message: MessageDto,
        mode: String, // "reply" | "reply_all" | "forward" | "edit_draft"
    ) {
        val sender = defaultSenderFor(thread.mailboxId)
        if (sender == null) {
            emitToast("当前邮箱无发信权限")
            return
        }
        if (mode == "edit_draft") {
            _uiState.update {
                it.copy(
                    composeOpen = true,
                    contactSuggestions = emptyList(),
                    composeState = ComposeDraftState(
                        draftId = message.id,
                        mailboxId = thread.mailboxId,
                        fromAddress = message.from.address.ifBlank { sender.address },
                        to = message.to,
                        cc = message.cc,
                        bcc = message.bcc,
                        subject = message.subject,
                        bodyText = message.text,
                        attachments = message.attachments.map { a ->
                            UploadedItem(
                                existingAttachmentId = a.id,
                                filename = a.filename,
                                size = a.size,
                            )
                        },
                    ),
                )
            }
            return
        }

        val myAddresses = _uiState.value.availableSenders.mapTo(HashSet()) { it.address.lowercase() }
        val replyTarget = message.replyTo ?: message.from

        val toList: List<EmailAddressDto>
        val ccList: List<EmailAddressDto>
        val subjectPrefix: String

        when (mode) {
            "reply_all" -> {
                val primaryTo = if (replyTarget.address.lowercase() in myAddresses && message.to.isNotEmpty()) {
                    message.to
                } else {
                    listOf(replyTarget)
                }
                toList = primaryTo.distinctBy { it.address.lowercase() }
                val toSet = toList.mapTo(HashSet()) { it.address.lowercase() }
                ccList = (message.to + message.cc)
                    .filter { a ->
                        val lower = a.address.lowercase()
                        lower !in myAddresses && lower !in toSet
                    }
                    .distinctBy { it.address.lowercase() }
                subjectPrefix = "Re: "
            }
            "forward" -> {
                toList = emptyList()
                ccList = emptyList()
                subjectPrefix = "Fwd: "
            }
            else -> {
                toList = if (replyTarget.address.lowercase() in myAddresses && message.to.isNotEmpty()) {
                    message.to
                } else {
                    listOf(replyTarget)
                }
                ccList = emptyList()
                subjectPrefix = "Re: "
            }
        }

        val cleanSubj = message.subject.trim()
        val finalSubject = if (
            (subjectPrefix == "Re: " && cleanSubj.startsWith("re:", ignoreCase = true)) ||
            (subjectPrefix == "Fwd: " && (cleanSubj.startsWith("fwd:", ignoreCase = true) || cleanSubj.startsWith("fw:", ignoreCase = true)))
        ) {
            cleanSubj
        } else {
            "$subjectPrefix$cleanSubj"
        }

        val headerDate = Formatters.formatFullDateTime(message.sentAt)
        val senderLine = "${message.from.displayLabel} <${message.from.address}>"
        val plainQuote = buildString {
            append("\n\n")
            if (mode == "forward") {
                append("---------- 转发的邮件 ----------\n")
                append("发件人: $senderLine\n")
                append("时间: $headerDate\n")
                append("主题: ${message.subject}\n")
                if (message.to.isNotEmpty()) {
                    append("收件人: ${message.to.joinToString(", ") { it.address }}\n")
                }
                append("\n")
                append(message.text)
            } else {
                append("在 $headerDate，$senderLine 写道：\n")
                message.text.lines().forEach { line ->
                    append("> ").append(line).append("\n")
                }
            }
        }

        val forwardedAttachments = if (mode == "forward") {
            message.attachments.filter { it.stored }.map { a ->
                UploadedItem(
                    existingAttachmentId = a.id,
                    filename = a.filename,
                    size = a.size,
                )
            }
        } else {
            emptyList()
        }

        _uiState.update {
            it.copy(
                composeOpen = true,
                contactSuggestions = emptyList(),
                composeState = ComposeDraftState(
                    mailboxId = sender.mailboxId,
                    fromAddress = sender.address,
                    to = toList,
                    cc = ccList,
                    subject = finalSubject,
                    bodyText = withSignatureBody("", sender.signature) + plainQuote,
                    replyToMessageId = if (mode == "forward") null else message.id,
                    attachments = forwardedAttachments,
                ),
            )
        }
    }

    fun updateComposeState(transform: (ComposeDraftState) -> ComposeDraftState) {
        _uiState.update { it.copy(composeState = transform(it.composeState)) }
    }

    fun selectComposeSender(sender: SenderOption) {
        _uiState.update { st ->
            st.copy(
                composeState = st.composeState.copy(
                    mailboxId = sender.mailboxId,
                    fromAddress = sender.address,
                )
            )
        }
    }

    fun queryContacts(input: String) {
        if (input.trim().length < 2) {
            _uiState.update { it.copy(contactSuggestions = emptyList()) }
            return
        }
        viewModelScope.launch {
            val list = runCatching { api.searchContacts(input.trim()) }.getOrDefault(emptyList())
            _uiState.update { it.copy(contactSuggestions = list) }
        }
    }

    fun clearContactSuggestions() {
        _uiState.update { it.copy(contactSuggestions = emptyList()) }
    }

    fun uploadComposeFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_uiState.value.session?.storageMode != "r2") {
            emitToast("服务端当前未开启 R2 附件存储（可在管理后台 > 集成中配置 R2 开启附件功能）")
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(composeState = it.composeState.copy(isUploading = true))
            }
            for (uri in uris) {
                try {
                    val (fileName, mimeType, bytes) = withContext(Dispatchers.IO) {
                        val cr = appContext.contentResolver
                        var name = "attachment"
                        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) {
                                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (idx >= 0 && !c.isNull(idx)) {
                                    name = c.getString(idx)
                                }
                            }
                        }
                        val mime = cr.getType(uri) ?: "application/octet-stream"
                        val data = cr.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("无法读取所选文件")
                        Triple(name, mime, data)
                    }
                    if (bytes.size > 20 * 1024 * 1024) {
                        emitToast("文件「$fileName」超过 20 MB 限制")
                        continue
                    }
                    val uploaded = api.uploadAttachment(fileName, mimeType, bytes)
                    _uiState.update { st ->
                        st.copy(
                            composeState = st.composeState.copy(
                                attachments = st.composeState.attachments + UploadedItem(
                                    uploadId = uploaded.id,
                                    filename = uploaded.filename,
                                    size = uploaded.size,
                                )
                            )
                        )
                    }
                } catch (e: Exception) {
                    emitToast(e.message ?: "上传附件失败")
                }
            }
            _uiState.update {
                it.copy(composeState = it.composeState.copy(isUploading = false))
            }
        }
    }

    fun removeComposeAttachment(item: UploadedItem) {
        _uiState.update { st ->
            st.copy(
                composeState = st.composeState.copy(
                    attachments = st.composeState.attachments - item
                )
            )
        }
        item.uploadId?.let { uid ->
            viewModelScope.launch {
                runCatching { api.deleteUpload(uid) }
            }
        }
    }

    private fun buildComposeRequest(cs: ComposeDraftState): ComposeRequest {
        val text = cs.bodyText
        val html = Formatters.plainTextToHtml(text)
        val existingIds = cs.attachments.mapNotNull { it.existingAttachmentId }.takeIf { it.isNotEmpty() }
        val uploadIds = cs.attachments.mapNotNull { it.uploadId }.takeIf { it.isNotEmpty() }
        return ComposeRequest(
            mailboxId = cs.mailboxId,
            from = cs.fromAddress,
            to = cs.to,
            cc = cs.cc,
            bcc = cs.bcc,
            subject = cs.subject.trim(),
            html = html,
            text = text,
            replyToMessageId = cs.replyToMessageId,
            attachmentIds = existingIds,
            uploadIds = uploadIds,
        )
    }

    fun saveComposeAsDraft(closeAfter: Boolean = true) {
        val cs = _uiState.value.composeState
        if (cs.isSavingOrSending) return
        viewModelScope.launch {
            _uiState.update { it.copy(composeState = it.composeState.copy(isSavingOrSending = true)) }
            try {
                val saved = api.saveDraft(buildComposeRequest(cs), cs.draftId)
                if (closeAfter) {
                    _uiState.update {
                        it.copy(composeOpen = false, composeState = ComposeDraftState())
                    }
                    emitToast("已保存至草稿箱")
                } else {
                    _uiState.update {
                        it.copy(
                            composeState = it.composeState.copy(
                                draftId = saved.id,
                                isSavingOrSending = false,
                            )
                        )
                    }
                }
                refreshAll(silent = true)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(composeState = it.composeState.copy(isSavingOrSending = false))
                }
                emitToast(e.message ?: "保存草稿失败")
            }
        }
    }

    fun sendCompose(sendAtEpochMs: Long? = null) {
        val cs = _uiState.value.composeState
        if (cs.isSavingOrSending) return
        if (cs.to.isEmpty() && cs.cc.isEmpty() && cs.bcc.isEmpty()) {
            emitToast("请至少填写一位收件人")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(composeState = it.composeState.copy(isSavingOrSending = true)) }
            try {
                val saved = api.saveDraft(buildComposeRequest(cs), cs.draftId)
                api.sendDraft(saved.id, sendAtEpochMs)
                _uiState.update {
                    it.copy(composeOpen = false, composeState = ComposeDraftState())
                }
                emitToast(if (sendAtEpochMs != null) "邮件已加入定时发送队列" else "邮件已发送")
                val activeId = _uiState.value.activeThreadId
                if (activeId != null) {
                    runCatching { api.getThread(activeId) }.onSuccess { d ->
                        _uiState.update { it.copy(activeThreadDetail = d) }
                    }
                }
                refreshAll(silent = true)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(composeState = it.composeState.copy(isSavingOrSending = false))
                }
                emitToast(e.message ?: "发送失败")
            }
        }
    }

    fun discardCompose() {
        val draftId = _uiState.value.composeState.draftId
        _uiState.update { it.copy(composeOpen = false, composeState = ComposeDraftState()) }
        if (draftId != null) {
            viewModelScope.launch {
                runCatching { api.deleteDraft(draftId) }
                refreshAll(silent = true)
            }
        }
    }

    fun closeComposeSheet() {
        _uiState.update { it.copy(composeOpen = false) }
    }

    // Settings & Admin --------------------------------------------------------------------------

    fun setSettingsOpen(open: Boolean) {
        _uiState.update { it.copy(settingsOpen = open) }
    }

    fun setAdminWebOpen(open: Boolean) {
        if (open) {
            api.cookieJar.syncToWebView(prefs.serverUrl)
        }
        _uiState.update { it.copy(adminWebOpen = open) }
    }

    fun setThemeMode(mode: String) {
        prefs.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.notificationsEnabled = enabled
        _uiState.update { it.copy(notificationsEnabled = enabled) }
        onRescheduleSync()
    }

    fun setSyncIntervalMinutes(minutes: Int) {
        prefs.syncIntervalMinutes = minutes
        _uiState.update { it.copy(syncIntervalMinutes = minutes) }
        onRescheduleSync()
    }

    fun setAlwaysLoadRemoteImages(allow: Boolean) {
        prefs.alwaysLoadRemoteImages = allow
        _uiState.update { it.copy(alwaysLoadRemoteImages = allow) }
    }

    class Factory(
        private val appContext: Context,
        private val prefs: AppPreferences,
        private val api: OpenInboxApi,
        private val onRescheduleSync: () -> Unit,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MailViewModel(appContext, prefs, api, onRescheduleSync) as T
        }
    }
}
