package dev.openinbox.android.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Forward
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.ReplyAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.openinbox.android.data.AttachmentDto
import dev.openinbox.android.data.LabelDto
import dev.openinbox.android.data.MessageBodyResponse
import dev.openinbox.android.data.MessageDto
import dev.openinbox.android.data.ThreadDetailResponse
import dev.openinbox.android.ui.components.HtmlMailView
import dev.openinbox.android.ui.theme.labelColorFor
import dev.openinbox.android.ui.util.Formatters

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThreadDetailScreen(
    isLoading: Boolean,
    detail: ThreadDetailResponse?,
    baseUrl: String,
    remoteImagesPolicy: String,
    alwaysLoadRemoteImages: Boolean,
    mailboxLabels: List<LabelDto>,
    deferredBodies: Map<Long, MessageBodyResponse>,
    downloadingAttachmentIds: Set<Long>,
    onBack: () -> Unit,
    onAction: (action: String, labelId: Long?, closeAfter: Boolean, toast: String?) -> Unit,
    onToggleStar: () -> Unit,
    onFetchDeferredBody: (Long) -> Unit,
    onDownloadAttachment: (AttachmentDto) -> Unit,
    onReplyOrForward: (message: MessageDto, mode: String) -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onMailtoClick: (Uri) -> Unit,
) {
    BackHandler(onBack = onBack)

    var showMoreMenu by remember { mutableStateOf(false) }
    var showLabelsDialog by rememberSaveable { mutableStateOf(false) }
    var showAddNoteDialog by rememberSaveable { mutableStateOf(false) }

    val thread = detail?.thread

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回列表")
                    }
                },
                title = {},
                actions = {
                    if (thread != null) {
                        if (thread.folder == "inbox") {
                            IconButton(
                                onClick = { onAction("archive", null, true, "已归档") }
                            ) {
                                Icon(Icons.Outlined.Archive, contentDescription = "归档")
                            }
                        } else {
                            IconButton(
                                onClick = { onAction("inbox", null, false, "已移入收件箱") }
                            ) {
                                Icon(Icons.Outlined.MoveToInbox, contentDescription = "移入收件箱")
                            }
                        }

                        IconButton(
                            onClick = { onAction("unread", null, true, "已标为未读") }
                        ) {
                            Icon(Icons.Outlined.MarkEmailUnread, contentDescription = "标为未读")
                        }

                        if (thread.folder == "trash" || thread.folder == "spam") {
                            IconButton(
                                onClick = { onAction("delete", null, true, "已彻底删除") }
                            ) {
                                Icon(Icons.Outlined.DeleteForever, contentDescription = "彻底删除")
                            }
                        } else {
                            IconButton(
                                onClick = { onAction("trash", null, true, "已移至回收站") }
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "删除")
                            }
                        }

                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "更多操作")
                            }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                            ) {
                                if (mailboxLabels.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("管理标签") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, null) },
                                        onClick = {
                                            showMoreMenu = false
                                            showLabelsDialog = true
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("添加内部备注") },
                                    leadingIcon = { Icon(Icons.Outlined.NoteAdd, null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showAddNoteDialog = true
                                    },
                                )
                                if (thread.folder == "spam") {
                                    DropdownMenuItem(
                                        text = { Text("这不是垃圾邮件") },
                                        leadingIcon = { Icon(Icons.Outlined.MoveToInbox, null) },
                                        onClick = {
                                            showMoreMenu = false
                                            onAction("notspam", null, true, "已移回正常收件箱")
                                        },
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text("举报垃圾邮件") },
                                        leadingIcon = { Icon(Icons.Outlined.Report, null) },
                                        onClick = {
                                            showMoreMenu = false
                                            onAction("spam", null, true, "已移至垃圾邮件")
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            val latestNonDraft = detail?.messages?.lastOrNull { it.status != "draft" }
                ?: detail?.messages?.lastOrNull()
            if (detail != null && detail.canSend && latestNonDraft != null) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { onReplyOrForward(latestNonDraft, "reply") },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Reply,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("回复")
                        }
                        if (latestNonDraft.to.size + latestNonDraft.cc.size > 1) {
                            OutlinedButton(
                                onClick = { onReplyOrForward(latestNonDraft, "reply_all") },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ReplyAll,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("全部")
                            }
                        }
                        OutlinedButton(
                            onClick = { onReplyOrForward(latestNonDraft, "forward") },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Forward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("转发")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (isLoading || detail == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val expandedMap = remember(detail.thread.id, detail.messages.size) {
            mutableStateMapOf<Long, Boolean>().apply {
                detail.messages.forEachIndexed { idx, m ->
                    put(m.id, idx == detail.messages.lastIndex || !m.isRead || m.status == "draft")
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Subject & star header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detail.thread.displaySubject,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = Formatters.folderDisplayName(detail.thread.folder),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        for (lid in detail.thread.labels) {
                            val label = mailboxLabels.find { it.id == lid } ?: continue
                            val c = labelColorFor(label.color)
                            Surface(
                                color = c.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = label.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = onToggleStar) {
                    Icon(
                        imageVector = if (detail.thread.starred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = "星标",
                        tint = if (detail.thread.starred) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Messages
            for (msg in detail.messages) {
                val isExpanded = expandedMap[msg.id] ?: true
                LaunchedEffect(isExpanded, msg.id, msg.htmlDeferred) {
                    if (isExpanded && msg.htmlDeferred && msg.html == null) {
                        onFetchDeferredBody(msg.id)
                    }
                }

                MessageCard(
                    message = msg,
                    deferredBody = deferredBodies[msg.id],
                    isExpanded = isExpanded,
                    canToggleExpand = detail.messages.size > 1,
                    onToggleExpand = { expandedMap[msg.id] = !isExpanded },
                    baseUrl = baseUrl,
                    allowRemoteImagesByDefault = alwaysLoadRemoteImages || remoteImagesPolicy == "allow",
                    downloadingAttachmentIds = downloadingAttachmentIds,
                    canSend = detail.canSend,
                    onDownloadAttachment = onDownloadAttachment,
                    onReplyOrForward = { mode -> onReplyOrForward(msg, mode) },
                    onMailtoClick = onMailtoClick,
                )
            }

            // Notes section
            if (detail.notes.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "内部备注 (${detail.notes.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        for (note in detail.notes) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = note.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = "${note.name ?: "成员"} · ${Formatters.formatFullDateTime(note.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onDeleteNote(note.id) }) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = "删除备注",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showLabelsDialog && thread != null) {
        AlertDialog(
            onDismissRequest = { showLabelsDialog = false },
            title = { Text("设置邮件标签") },
            text = {
                Column {
                    for (label in mailboxLabels) {
                        val checked = label.id in thread.labels
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAction(
                                        if (checked) "unlabel" else "label",
                                        label.id,
                                        false,
                                        null,
                                    )
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    onAction(
                                        if (checked) "unlabel" else "label",
                                        label.id,
                                        false,
                                        null,
                                    )
                                },
                            )
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(labelColorFor(label.color))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLabelsDialog = false }) {
                    Text("完成")
                }
            },
        )
    }

    if (showAddNoteDialog) {
        var noteBody by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddNoteDialog = false },
            title = { Text("添加内部备注") },
            text = {
                OutlinedTextField(
                    value = noteBody,
                    onValueChange = { noteBody = it },
                    placeholder = { Text("仅邮箱成员可见，不会发送给外部联系人") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAddNoteDialog = false
                        onAddNote(noteBody)
                    },
                    enabled = noteBody.isNotBlank(),
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun MessageCard(
    message: MessageDto,
    deferredBody: MessageBodyResponse?,
    isExpanded: Boolean,
    canToggleExpand: Boolean,
    onToggleExpand: () -> Unit,
    baseUrl: String,
    allowRemoteImagesByDefault: Boolean,
    downloadingAttachmentIds: Set<Long>,
    canSend: Boolean,
    onDownloadAttachment: (AttachmentDto) -> Unit,
    onReplyOrForward: (String) -> Unit,
    onMailtoClick: (Uri) -> Unit,
) {
    var showHeaders by rememberSaveable { mutableStateOf(false) }
    var showMsgMenu by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Sender Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canToggleExpand) { onToggleExpand() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Formatters.avatarColor(message.from.address)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = Formatters.avatarInitial(message.from.displayLabel),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = message.from.displayLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (message.status == "draft") {
                            Text(
                                text = " · 草稿",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else if (message.status == "failed") {
                            Text(
                                text = " · 发送失败",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }

                    if (!isExpanded) {
                        Text(
                            text = message.snippet.ifBlank { "（无内容）" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { showHeaders = !showHeaders },
                        ) {
                            val toPreview = message.to.joinToString(", ") { it.displayLabel }
                            Text(
                                text = if (toPreview.isNotBlank()) "发至 $toPreview" else message.from.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = if (showHeaders) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = "展开详情",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = Formatters.formatRelativeTime(message.sentAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (isExpanded && canSend) {
                    if (message.status == "draft") {
                        IconButton(onClick = { onReplyOrForward("edit_draft") }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "继续编辑草稿")
                        }
                    } else {
                        Box {
                            IconButton(
                                onClick = { showMsgMenu = true },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.MoreVert,
                                    contentDescription = "单封操作",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = showMsgMenu,
                                onDismissRequest = { showMsgMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("回复此封") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Reply, null) },
                                    onClick = {
                                        showMsgMenu = false
                                        onReplyOrForward("reply")
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("全部回复") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ReplyAll, null) },
                                    onClick = {
                                        showMsgMenu = false
                                        onReplyOrForward("reply_all")
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("转发此封") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Forward, null) },
                                    onClick = {
                                        showMsgMenu = false
                                        onReplyOrForward("forward")
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (isExpanded) {
                if (showHeaders) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            HeaderDetailLine("发件人", "${message.from.name} <${message.from.address}>".trim())
                            if (message.to.isNotEmpty()) {
                                HeaderDetailLine(
                                    "收件人",
                                    message.to.joinToString(", ") { "${it.name} <${it.address}>".trim() },
                                )
                            }
                            if (message.cc.isNotEmpty()) {
                                HeaderDetailLine(
                                    "抄送",
                                    message.cc.joinToString(", ") { "${it.name} <${it.address}>".trim() },
                                )
                            }
                            if (message.bcc.isNotEmpty()) {
                                HeaderDetailLine(
                                    "密送",
                                    message.bcc.joinToString(", ") { "${it.name} <${it.address}>".trim() },
                                )
                            }
                            HeaderDetailLine("时间", Formatters.formatFullDateTime(message.sentAt))
                            val authSummary = listOfNotNull(
                                message.auth.spf?.let { "SPF: $it" },
                                message.auth.dkim?.let { "DKIM: $it" },
                                message.auth.dmarc?.let { "DMARC: $it" },
                            ).joinToString(" · ")
                            if (authSummary.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Outlined.VerifiedUser,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = authSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!message.spamReason.isNullOrBlank() || !message.error.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = message.error ?: "安全提示：${message.spamReason}",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                )

                val effectiveHtml = message.html ?: deferredBody?.html
                val effectiveText = deferredBody?.text?.ifBlank { message.text } ?: message.text

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    when {
                        message.htmlDeferred && effectiveHtml == null && deferredBody == null -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("正在加载完整邮件正文...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        !effectiveHtml.isNullOrBlank() -> {
                            HtmlMailView(
                                html = effectiveHtml,
                                baseUrl = baseUrl,
                                attachments = message.attachments,
                                allowRemoteImagesByDefault = allowRemoteImagesByDefault,
                                onMailtoClick = onMailtoClick,
                            )
                        }
                        else -> {
                            SelectionContainer {
                                Text(
                                    text = effectiveText.ifBlank { "（无正文内容）" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                // Non-inline (or downloadable) attachments
                val visibleAttachments = message.attachments.filter { !it.inline || effectiveHtml.isNullOrBlank() }
                if (visibleAttachments.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "附件 (${visibleAttachments.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (att in visibleAttachments) {
                                val isDownloading = att.id in downloadingAttachmentIds
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.clickable(enabled = !isDownloading) {
                                        onDownloadAttachment(att)
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AttachFile,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column {
                                            Text(
                                                text = att.filename,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = if (att.stored) Formatters.formatBytes(att.size) else "未存储",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (isDownloading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else if (att.stored) {
                                            Icon(
                                                imageVector = Icons.Outlined.Download,
                                                contentDescription = "下载打开",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderDetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "$label：",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp),
        )
        SelectionContainer {
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
