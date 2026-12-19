package dev.openinbox.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.openinbox.android.ui.AuthStage
import dev.openinbox.android.ui.MailViewModel
import dev.openinbox.android.ui.screens.AdminWebViewScreen
import dev.openinbox.android.ui.screens.ComposeScreen
import dev.openinbox.android.ui.screens.ForcePasswordScreen
import dev.openinbox.android.ui.screens.LoginScreen
import dev.openinbox.android.ui.screens.MailHomeScreen
import dev.openinbox.android.ui.screens.SettingsScreen
import dev.openinbox.android.ui.screens.ThreadDetailScreen
import dev.openinbox.android.ui.screens.TwoFactorScreen
import dev.openinbox.android.ui.theme.OpenInboxTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MailViewModel by viewModels {
        val app = application as OpenInboxApp
        MailViewModel.Factory(
            appContext = app.applicationContext,
            prefs = app.prefs,
            api = app.api,
            onRescheduleSync = { app.rescheduleBackgroundSync() },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            val notifPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ ->
                (application as OpenInboxApp).rescheduleBackgroundSync()
            }

            LaunchedEffect(state.authStage, state.notificationsEnabled) {
                if (state.authStage == AuthStage.Authenticated &&
                    state.notificationsEnabled &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.toastEvents.collect { msg ->
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }

            LaunchedEffect(Unit) {
                viewModel.openFileEvents.collect { (file, mimeType) ->
                    openAttachmentExternally(file, mimeType)
                }
            }

            OpenInboxTheme(themeMode = state.themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    RootContent(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
        if (threadId > 0L) {
            intent.removeExtra(EXTRA_THREAD_ID)
            viewModel.handleIncomingThreadIntent(threadId)
        }
        val data = intent.data
        if (data != null && data.scheme.equals("mailto", ignoreCase = true)) {
            intent.data = null
            viewModel.handleMailtoIntent(data)
        }
    }

    private fun openAttachmentExternally(file: File, mimeType: String) {
        try {
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file,
            )
            val safeMime = mimeType.ifBlank { "*/*" }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, safeMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(Intent.createChooser(viewIntent, file.name))
        } catch (_: Exception) {
            Toast.makeText(this, "未找到可打开此附件的应用：${file.name}", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val EXTRA_THREAD_ID = "extra_open_thread_id"
    }
}

@Composable
private fun RootContent(viewModel: MailViewModel) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    when (state.authStage) {
        AuthStage.Checking -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "正在连接邮箱...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        AuthStage.NeedsLogin -> {
            LoginScreen(
                instanceName = state.session?.instanceName ?: "OpenInbox",
                serverUrl = state.serverUrl,
                savedEmail = state.savedEmail,
                isBusy = state.authBusy,
                errorMessage = state.authError,
                onLogin = { email, password -> viewModel.login(email, password) },
                onChangeServerUrl = { url -> viewModel.updateServerUrl(url) },
            )
        }
        AuthStage.Needs2FA -> {
            TwoFactorScreen(
                email = state.session?.user?.email ?: state.savedEmail,
                isBusy = state.authBusy,
                errorMessage = state.authError,
                onSubmitCode = { code -> viewModel.submit2fa(code) },
                onCancelAndLogout = { viewModel.logout() },
            )
        }
        AuthStage.NeedsPasswordChange -> {
            ForcePasswordScreen(
                email = state.session?.user?.email ?: state.savedEmail,
                isBusy = state.authBusy,
                errorMessage = state.authError,
                onSubmitNewPassword = { next -> viewModel.changePassword("", next) },
                onLogout = { viewModel.logout() },
            )
        }
        AuthStage.Authenticated -> {
            when {
                state.composeOpen -> {
                    ComposeScreen(
                        draft = state.composeState,
                        senders = state.availableSenders,
                        contactSuggestions = state.contactSuggestions,
                        onSelectSender = { viewModel.selectComposeSender(it) },
                        onUpdateDraft = { viewModel.updateComposeState(it) },
                        onQueryContacts = { viewModel.queryContacts(it) },
                        onClearContacts = { viewModel.clearContactSuggestions() },
                        onPickAttachments = { viewModel.uploadComposeFiles(it) },
                        onRemoveAttachment = { viewModel.removeComposeAttachment(it) },
                        onSaveDraft = { viewModel.saveComposeAsDraft(closeAfter = true) },
                        onSendNow = { viewModel.sendCompose(null) },
                        onScheduleSend = { epochMs -> viewModel.sendCompose(epochMs) },
                        onDiscard = { viewModel.discardCompose() },
                        onClose = { viewModel.closeComposeSheet() },
                        onValidationError = { msg ->
                            viewModel.clearContactSuggestions()
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
                state.adminWebOpen -> {
                    AdminWebViewScreen(
                        baseUrl = state.serverUrl,
                        onClose = { viewModel.setAdminWebOpen(false) },
                    )
                }
                state.settingsOpen -> {
                    SettingsScreen(
                        state = state,
                        onBack = { viewModel.setSettingsOpen(false) },
                        onSetNotificationsEnabled = { viewModel.setNotificationsEnabled(it) },
                        onSetSyncInterval = { viewModel.setSyncIntervalMinutes(it) },
                        onSetThemeMode = { viewModel.setThemeMode(it) },
                        onSetAlwaysLoadRemoteImages = { viewModel.setAlwaysLoadRemoteImages(it) },
                        onChangePassword = { cur, next -> viewModel.changePassword(cur, next) },
                        onChangeServerUrl = { url ->
                            viewModel.setSettingsOpen(false)
                            viewModel.updateServerUrl(url)
                        },
                        onOpenAdminWeb = {
                            viewModel.setSettingsOpen(false)
                            viewModel.setAdminWebOpen(true)
                        },
                        onLogout = { viewModel.logout() },
                    )
                }
                state.activeThreadId != null -> {
                    val threadBoxId = state.activeThreadDetail?.thread?.mailboxId
                    val boxLabels = state.mailboxes
                        .find { it.id == threadBoxId }
                        ?.labels
                        .orEmpty()

                    ThreadDetailScreen(
                        isLoading = state.isLoadingThreadDetail,
                        detail = state.activeThreadDetail,
                        baseUrl = state.serverUrl,
                        remoteImagesPolicy = state.session?.remoteImages ?: "block",
                        alwaysLoadRemoteImages = state.alwaysLoadRemoteImages,
                        mailboxLabels = boxLabels,
                        deferredBodies = state.deferredBodies,
                        downloadingAttachmentIds = state.downloadingAttachmentIds,
                        onBack = { viewModel.closeThread() },
                        onAction = { action, labelId, closeAfter, toast ->
                            val tid = state.activeThreadId ?: return@ThreadDetailScreen
                            viewModel.performThreadAction(
                                threadIds = listOf(tid),
                                action = action,
                                labelId = labelId,
                                closeDetailAfter = closeAfter,
                                toastMessage = toast,
                            )
                        },
                        onToggleStar = {
                            state.activeThreadDetail?.thread?.let { viewModel.toggleStar(it) }
                        },
                        onFetchDeferredBody = { msgId -> viewModel.fetchDeferredMessageBody(msgId) },
                        onDownloadAttachment = { att -> viewModel.downloadAndOpenAttachment(att) },
                        onReplyOrForward = { msg, mode ->
                            val t = state.activeThreadDetail?.thread ?: return@ThreadDetailScreen
                            viewModel.openReplyOrForward(t, msg, mode)
                        },
                        onAddNote = { body ->
                            val tid = state.activeThreadId ?: return@ThreadDetailScreen
                            viewModel.addThreadNote(tid, body)
                        },
                        onDeleteNote = { noteId ->
                            val tid = state.activeThreadId ?: return@ThreadDetailScreen
                            viewModel.deleteThreadNote(tid, noteId)
                        },
                        onMailtoClick = { uri -> viewModel.handleMailtoIntent(uri) },
                    )
                }
                else -> {
                    MailHomeScreen(
                        state = state,
                        onSelectMailbox = { viewModel.selectMailbox(it) },
                        onSelectFolder = { viewModel.selectFolder(it) },
                        onSelectLabel = { viewModel.selectLabel(it) },
                        onCreateLabel = { boxId, name, color ->
                            viewModel.createNewLabel(boxId, name, color)
                        },
                        onSetSearchMode = { viewModel.setSearchMode(it) },
                        onUpdateSearchQuery = { q, submit ->
                            viewModel.updateSearchQuery(q, submit)
                        },
                        onRefresh = { viewModel.refreshAll(silent = false) },
                        onLoadMore = { viewModel.loadMoreThreads() },
                        onOpenThread = { viewModel.openThread(it) },
                        onToggleStar = { viewModel.toggleStar(it) },
                        onToggleSelection = { viewModel.toggleThreadSelection(it) },
                        onClearSelection = { viewModel.clearSelection() },
                        onBatchAction = { action ->
                            val ids = state.selectedThreadIds.toList()
                            val msg = when (action) {
                                "read" -> "已标为已读"
                                "unread" -> "已标为未读"
                                "archive" -> "已归档 ${ids.size} 封邮件"
                                "inbox" -> "已移入收件箱"
                                "trash" -> "已移至回收站"
                                "delete" -> "已彻底删除"
                                else -> null
                            }
                            viewModel.performThreadAction(
                                threadIds = ids,
                                action = action,
                                toastMessage = msg,
                            )
                        },
                        onOpenCompose = { viewModel.openNewCompose() },
                        onOpenSettings = { viewModel.setSettingsOpen(true) },
                        onOpenAdminWeb = { viewModel.setAdminWebOpen(true) },
                    )
                }
            }
        }
    }
}
