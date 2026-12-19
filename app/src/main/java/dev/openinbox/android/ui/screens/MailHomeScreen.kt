package dev.openinbox.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.AllInbox
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Drafts
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.openinbox.android.data.LabelDto
import dev.openinbox.android.data.ThreadSummaryDto
import dev.openinbox.android.ui.AppUiState
import dev.openinbox.android.ui.theme.LABEL_COLOR_OPTIONS
import dev.openinbox.android.ui.theme.labelColorFor
import dev.openinbox.android.ui.util.Formatters
import kotlinx.coroutines.launch

private data class FolderItem(
    val key: String,
    val title: String,
    val icon: ImageVector,
)

private val FOLDER_ITEMS = listOf(
    FolderItem("inbox", "收件箱", Icons.Outlined.Inbox),
    FolderItem("starred", "星标邮件", Icons.Outlined.StarOutline),
    FolderItem("sent", "已发送", Icons.AutoMirrored.Outlined.Send),
    FolderItem("drafts", "草稿箱", Icons.Outlined.Drafts),
    FolderItem("snoozed", "稍后处理", Icons.Outlined.Schedule),
    FolderItem("archive", "已归档", Icons.Outlined.Archive),
    FolderItem("allmail", "所有邮件", Icons.Outlined.AllInbox),
    FolderItem("spam", "垃圾邮件", Icons.Outlined.Report),
    FolderItem("trash", "回收站", Icons.Outlined.Delete),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MailHomeScreen(
    state: AppUiState,
    onSelectMailbox: (Long?) -> Unit,
    onSelectFolder: (String) -> Unit,
    onSelectLabel: (LabelDto) -> Unit,
    onCreateLabel: (mailboxId: Long, name: String, color: String) -> Unit,
    onSetSearchMode: (Boolean) -> Unit,
    onUpdateSearchQuery: (query: String, submitNow: Boolean) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenThread: (Long) -> Unit,
    onToggleStar: (ThreadSummaryDto) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onClearSelection: () -> Unit,
    onBatchAction: (action: String) -> Unit,
    onOpenCompose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAdminWeb: () -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showCreateLabelDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = state.selectedThreadIds.isNotEmpty() || state.searchMode || drawerState.isOpen) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            state.selectedThreadIds.isNotEmpty() -> onClearSelection()
            state.searchMode -> onSetSearchMode(false)
        }
    }

    val activeMailboxes = if (state.selectedMailboxId == null) {
        state.mailboxes
    } else {
        state.mailboxes.filter { it.id == state.selectedMailboxId }
    }
    val visibleLabels = activeMailboxes.flatMap { it.labels }.distinctBy { it.id }
    val allLabelsById = remember(state.mailboxes) {
        state.mailboxes.flatMap { it.labels }.associateBy { it.id }
    }
    val selectedMailboxSubtitle = remember(state.mailboxes, state.selectedMailboxId) {
        if (state.selectedMailboxId == null) {
            if (state.mailboxes.size <= 1) {
                state.mailboxes.firstOrNull()?.address ?: "全部邮箱"
            } else {
                "全部邮箱 (${state.mailboxes.size})"
            }
        } else {
            state.mailboxes.find { it.id == state.selectedMailboxId }?.address ?: ""
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(304.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                ) {
                    // Header
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text(
                            text = state.session?.instanceName?.ifBlank { "OpenInbox" } ?: "OpenInbox",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        state.session?.user?.let { user ->
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = user.name.ifBlank { user.email },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = user.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    // Mailbox switcher (when user has mailboxes)
                    if (state.mailboxes.size > 1) {
                        Text(
                            text = "邮箱切换",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                        NavigationDrawerItem(
                            label = { Text("全部邮箱") },
                            selected = state.selectedMailboxId == null,
                            onClick = {
                                onSelectMailbox(null)
                                scope.launch { drawerState.close() }
                            },
                            icon = { Icon(Icons.Outlined.AllInbox, contentDescription = null) },
                            badge = {
                                if (state.totalInboxUnread > 0) {
                                    Text(state.totalInboxUnread.toString())
                                }
                            },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        )
                        for (box in state.mailboxes) {
                            NavigationDrawerItem(
                                label = {
                                    Column {
                                        Text(
                                            text = box.title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (box.displayName.isNotBlank()) {
                                            Text(
                                                text = box.address,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                },
                                selected = state.selectedMailboxId == box.id,
                                onClick = {
                                    onSelectMailbox(box.id)
                                    scope.launch { drawerState.close() }
                                },
                                icon = { Icon(Icons.Outlined.Mail, contentDescription = null) },
                                badge = {
                                    if (box.inboxUnread > 0) {
                                        Text(box.inboxUnread.toString())
                                    }
                                },
                                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    }

                    // Folders
                    Text(
                        text = "文件夹",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                    for (folder in FOLDER_ITEMS) {
                        val badgeNum = activeMailboxes.sumOf { it.unread[folder.key] ?: 0 }
                        NavigationDrawerItem(
                            label = { Text(folder.title) },
                            selected = !state.searchMode && state.currentView == folder.key,
                            onClick = {
                                onSelectFolder(folder.key)
                                scope.launch { drawerState.close() }
                            },
                            icon = { Icon(folder.icon, contentDescription = null) },
                            badge = {
                                if (badgeNum > 0) {
                                    Badge { Text(badgeNum.toString()) }
                                }
                            },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    // Labels
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "标签",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (state.mailboxes.isNotEmpty()) {
                            IconButton(
                                onClick = { showCreateLabelDialog = true },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = "新建标签",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    if (visibleLabels.isEmpty()) {
                        Text(
                            text = "暂无自定义标签",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    } else {
                        for (label in visibleLabels) {
                            NavigationDrawerItem(
                                label = { Text(label.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                selected = !state.searchMode &&
                                    state.currentView == "label" &&
                                    state.selectedLabel?.id == label.id,
                                onClick = {
                                    onSelectLabel(label)
                                    scope.launch { drawerState.close() }
                                },
                                icon = {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(labelColorFor(label.color))
                                    )
                                },
                                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    if (state.session?.user?.isAdmin == true) {
                        NavigationDrawerItem(
                            label = { Text("管理后台") },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onOpenAdminWeb()
                            },
                            icon = { Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null) },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        )
                    }

                    NavigationDrawerItem(
                        label = { Text("应用与账号设置") },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            onOpenSettings()
                        },
                        icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                when {
                    state.selectedThreadIds.isNotEmpty() -> {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = onClearSelection) {
                                    Icon(Icons.Outlined.Close, contentDescription = "取消选择")
                                }
                            },
                            title = {
                                Text("已选 ${state.selectedThreadIds.size} 封")
                            },
                            actions = {
                                IconButton(onClick = { onBatchAction("read") }) {
                                    Icon(Icons.Outlined.MarkEmailRead, contentDescription = "标为已读")
                                }
                                IconButton(onClick = { onBatchAction("unread") }) {
                                    Icon(Icons.Outlined.MarkEmailUnread, contentDescription = "标为未读")
                                }
                                if (state.currentView == "inbox") {
                                    IconButton(onClick = { onBatchAction("archive") }) {
                                        Icon(Icons.Outlined.Archive, contentDescription = "归档")
                                    }
                                } else {
                                    IconButton(onClick = { onBatchAction("inbox") }) {
                                        Icon(Icons.Outlined.MoveToInbox, contentDescription = "移入收件箱")
                                    }
                                }
                                if (state.currentView == "trash" || state.currentView == "spam") {
                                    IconButton(onClick = { onBatchAction("delete") }) {
                                        Icon(Icons.Outlined.DeleteForever, contentDescription = "彻底删除")
                                    }
                                } else {
                                    IconButton(onClick = { onBatchAction("trash") }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "移至回收站")
                                    }
                                }
                            },
                        )
                    }
                    state.searchMode -> {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = { onSetSearchMode(false) }) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                                }
                            },
                            title = {
                                OutlinedTextField(
                                    value = state.searchQuery,
                                    onValueChange = { onUpdateSearchQuery(it, false) },
                                    placeholder = { Text("搜索邮件、发件人、主题...") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { onUpdateSearchQuery(state.searchQuery, true) }
                                    ),
                                    trailingIcon = {
                                        if (state.searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { onUpdateSearchQuery("", true) }) {
                                                Icon(Icons.Outlined.Close, contentDescription = "清空")
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(end = 8.dp),
                                )
                            },
                            actions = {
                                IconButton(onClick = { onUpdateSearchQuery(state.searchQuery, true) }) {
                                    Icon(Icons.Outlined.Search, contentDescription = "搜索")
                                }
                            },
                        )
                    }
                    else -> {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(Icons.Outlined.Menu, contentDescription = "菜单")
                                }
                            },
                            title = {
                                Column {
                                    Text(
                                        text = state.currentViewTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (selectedMailboxSubtitle.isNotBlank()) {
                                        Text(
                                            text = selectedMailboxSubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            },
                            actions = {
                                IconButton(onClick = { onSetSearchMode(true) }) {
                                    Icon(Icons.Outlined.Search, contentDescription = "搜索邮件")
                                }
                                IconButton(onClick = onRefresh) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                                }
                            },
                        )
                    }
                }
            },
            floatingActionButton = {
                if (state.availableSenders.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = onOpenCompose,
                        icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        text = { Text("写邮件") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (state.searchMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val quickFilters = listOf(
                            "未读" to "is:unread",
                            "有附件" to "has:attachment",
                            "星标" to "is:starred",
                        )
                        for ((label, token) in quickFilters) {
                            AssistChip(
                                onClick = {
                                    val next = if (state.searchQuery.contains(token)) {
                                        state.searchQuery.replace(token, "").trim()
                                    } else {
                                        "${state.searchQuery} $token".trim()
                                    }
                                    onUpdateSearchQuery(next, true)
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                PullToRefreshBox(
                    isRefreshing = state.isLoadingThreads,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        !state.listError.isNullOrBlank() && state.threads.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = state.listError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(onClick = onRefresh) {
                                    Text("重新加载")
                                }
                            }
                        }
                        !state.isLoadingThreads && state.threads.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Inbox,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(64.dp),
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = if (state.searchMode && state.searchQuery.isBlank()) {
                                        "输入关键词按回车开始搜索"
                                    } else if (state.searchMode) {
                                        "没有找到匹配的邮件"
                                    } else {
                                        "「${state.currentViewTitle}」暂无邮件"
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 88.dp),
                            ) {
                                itemsIndexed(
                                    items = state.threads,
                                    key = { _, item -> item.id },
                                ) { index, thread ->
                                    if (index >= state.threads.lastIndex - 3 && state.nextCursor != null) {
                                        LaunchedEffect(state.nextCursor) {
                                            onLoadMore()
                                        }
                                    }
                                    val isSelected = thread.id in state.selectedThreadIds
                                    ThreadListRow(
                                        thread = thread,
                                        isSelected = isSelected,
                                        selectionActive = state.selectedThreadIds.isNotEmpty(),
                                        labelsById = allLabelsById,
                                        onClick = {
                                            if (state.selectedThreadIds.isNotEmpty()) {
                                                onToggleSelection(thread.id)
                                            } else {
                                                onOpenThread(thread.id)
                                            }
                                        },
                                        onLongClick = { onToggleSelection(thread.id) },
                                        onToggleStar = { onToggleStar(thread) },
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.padding(start = 72.dp),
                                    )
                                }

                                if (state.isLoadingMore) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.dp,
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

    if (showCreateLabelDialog && state.mailboxes.isNotEmpty()) {
        val targetBox = state.mailboxes.find { it.id == state.selectedMailboxId } ?: state.mailboxes.first()
        var labelName by rememberSaveable { mutableStateOf("") }
        var labelColor by rememberSaveable { mutableStateOf("indigo") }

        AlertDialog(
            onDismissRequest = { showCreateLabelDialog = false },
            title = { Text("新建标签") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "所属邮箱：${targetBox.address}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = labelName,
                        onValueChange = { labelName = it },
                        label = { Text("标签名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((key, title) in LABEL_COLOR_OPTIONS) {
                            FilterChip(
                                selected = labelColor == key,
                                onClick = { labelColor = key },
                                label = { Text(title) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(labelColorFor(key))
                                    )
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateLabelDialog = false
                        onCreateLabel(targetBox.id, labelName, labelColor)
                    },
                    enabled = labelName.isNotBlank(),
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateLabelDialog = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadListRow(
    thread: ThreadSummaryDto,
    isSelected: Boolean,
    selectionActive: Boolean,
    labelsById: Map<Long, LabelDto>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleStar: () -> Unit,
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        thread.isUnread -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.background
    }
    val primaryParticipant = thread.participants.lastOrNull() ?: thread.participants.firstOrNull()
    val avatarSeed = primaryParticipant?.address ?: thread.displaySubject
    val avatarText = Formatters.avatarInitial(primaryParticipant?.displayLabel ?: thread.displaySubject)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    if (isSelected) MaterialTheme.colorScheme.primary
                    else Formatters.avatarColor(avatarSeed)
                )
                .clickable {
                    if (selectionActive) onClick() else onLongClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "已选中",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = avatarText,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (thread.isUnread) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Text(
                    text = thread.participantsSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (thread.isUnread) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (thread.messageCount > 1) {
                    Text(
                        text = "${thread.messageCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
                if (thread.draftCount > 0) {
                    Text(
                        text = "草稿",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
                Text(
                    text = Formatters.formatRelativeTime(thread.lastMessageAt),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (thread.isUnread) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (thread.isUnread) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = thread.displaySubject,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (thread.isUnread) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (thread.hasAttachments) {
                    Icon(
                        imageVector = Icons.Outlined.AttachFile,
                        contentDescription = "包含附件",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(16.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = thread.snippet.ifBlank { "（无正文摘要）" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (thread.labels.isNotEmpty()) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (lid in thread.labels.take(3)) {
                                val label = labelsById[lid] ?: continue
                                val c = labelColorFor(label.color)
                                Surface(
                                    color = c.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.border(0.5.dp, c.copy(alpha = 0.4f), RoundedCornerShape(6.dp)),
                                ) {
                                    Text(
                                        text = label.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = if (thread.starred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = if (thread.starred) "取消星标" else "添加星标",
                        tint = if (thread.starred) {
                            Color(0xFFF59E0B)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
