package dev.openinbox.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.openinbox.android.BuildConfig
import dev.openinbox.android.ui.AppUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSetNotificationsEnabled: (Boolean) -> Unit,
    onSetSyncInterval: (Int) -> Unit,
    onSetThemeMode: (String) -> Unit,
    onSetAlwaysLoadRemoteImages: (Boolean) -> Unit,
    onChangePassword: (current: String, next: String) -> Unit,
    onChangeServerUrl: (String) -> Unit,
    onOpenAdminWeb: () -> Unit,
    onLogout: () -> Unit,
) {
    BackHandler(onBack = onBack)

    var showPasswordDialog by rememberSaveable { mutableStateOf(false) }
    var showServerDialog by rememberSaveable { mutableStateOf(false) }
    var showLogoutConfirm by rememberSaveable { mutableStateOf(false) }

    val user = state.session?.user

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                title = { Text("应用与账号设置") },
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Account Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = user?.name?.ifBlank { user.email } ?: state.savedEmail,
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = "${user?.email ?: ""} · 角色：${user?.role ?: "member"} · 附件模式：${state.session?.storageMode?.uppercase() ?: "TEXT"}",
                            )
                        },
                    )
                    HorizontalDivider()
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                        headlineContent = { Text("修改登录密码") },
                        supportingContent = { Text("更新当前账号的邮箱登录密码") },
                        modifier = Modifier.clickable { showPasswordDialog = true },
                    )
                    if (user?.isAdmin == true) {
                        HorizontalDivider()
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null) },
                            headlineContent = { Text("打开管理后台") },
                            supportingContent = { Text("免二次登录管理域名、收件箱、别名、用户与发信通道") },
                            modifier = Modifier.clickable { onOpenAdminWeb() },
                        )
                    }
                    HorizontalDivider()
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Dns, contentDescription = null) },
                        headlineContent = { Text("服务器地址") },
                        supportingContent = { Text(state.serverUrl) },
                        modifier = Modifier.clickable { showServerDialog = true },
                    )
                }
            }

            // Notifications & Display Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.NotificationsActive, contentDescription = null) },
                        headlineContent = { Text("后台新邮件通知提醒") },
                        supportingContent = { Text("在后台定时检查未读新邮件并推送系统通知") },
                        trailingContent = {
                            Switch(
                                checked = state.notificationsEnabled,
                                onCheckedChange = onSetNotificationsEnabled,
                            )
                        },
                    )

                    if (state.notificationsEnabled) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Text(
                                text = "后台检查间隔",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (mins in listOf(15, 30, 60)) {
                                    FilterChip(
                                        selected = state.syncIntervalMinutes == mins,
                                        onClick = { onSetSyncInterval(mins) },
                                        label = { Text("每 ${mins} 分钟") },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Image, contentDescription = null) },
                        headlineContent = { Text("自动加载邮件中的远程图片") },
                        supportingContent = { Text("关闭时将默认拦截外部图片追踪，阅读时可随时手动点击显示") },
                        trailingContent = {
                            Switch(
                                checked = state.alwaysLoadRemoteImages,
                                onCheckedChange = onSetAlwaysLoadRemoteImages,
                            )
                        },
                    )

                    HorizontalDivider()

                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Palette, contentDescription = null) },
                        headlineContent = { Text("界面外观主题") },
                        supportingContent = {
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val modes = listOf(
                                    "system" to "跟随系统",
                                    "light" to "浅色",
                                    "dark" to "深色",
                                )
                                for ((key, label) in modes) {
                                    FilterChip(
                                        selected = state.themeMode == key,
                                        onClick = { onSetThemeMode(key) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        },
                    )
                }
            }

            OutlinedButton(
                onClick = { showLogoutConfirm = true },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
                Spacer(modifier = Modifier.padding(4.dp))
                Text("退出当前账号")
            }
        }
    }

    if (showPasswordDialog) {
        var currentPwd by rememberSaveable { mutableStateOf("") }
        var nextPwd by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("修改密码") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = currentPwd,
                        onValueChange = { currentPwd = it },
                        label = { Text("当前密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = nextPwd,
                        onValueChange = { nextPwd = it },
                        label = { Text("新密码（至少 10 位）") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPasswordDialog = false
                        onChangePassword(currentPwd, nextPwd)
                    },
                    enabled = currentPwd.isNotEmpty() && nextPwd.length >= 10,
                ) {
                    Text("更新密码")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordDialog = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showServerDialog) {
        var urlDraft by rememberSaveable(state.serverUrl) { mutableStateOf(state.serverUrl) }
        AlertDialog(
            onDismissRequest = { showServerDialog = false },
            title = { Text("切换服务器地址") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "切换为不同域名时需重新登录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("OpenInbox 网址") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { urlDraft = BuildConfig.DEFAULT_SERVER_URL }) {
                        Text("恢复默认内置地址")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showServerDialog = false
                        onChangeServerUrl(urlDraft)
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showServerDialog = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("确认退出登录？") },
            text = { Text("退出后将清除本机保存的会话凭证。") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirm = false
                        onLogout()
                    }
                ) {
                    Text("退出登录")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }
}
