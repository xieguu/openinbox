package dev.openinbox.android.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.ScheduleSend
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.openinbox.android.data.ContactDto
import dev.openinbox.android.data.EmailAddressDto
import dev.openinbox.android.ui.ComposeDraftState
import dev.openinbox.android.ui.SenderOption
import dev.openinbox.android.ui.UploadedItem
import dev.openinbox.android.ui.util.Formatters
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ComposeScreen(
    draft: ComposeDraftState,
    senders: List<SenderOption>,
    contactSuggestions: List<ContactDto>,
    onSelectSender: (SenderOption) -> Unit,
    onUpdateDraft: ((ComposeDraftState) -> ComposeDraftState) -> Unit,
    onQueryContacts: (String) -> Unit,
    onClearContacts: () -> Unit,
    onPickAttachments: (List<Uri>) -> Unit,
    onRemoveAttachment: (UploadedItem) -> Unit,
    onSaveDraft: () -> Unit,
    onSendNow: () -> Unit,
    onScheduleSend: (Long) -> Unit,
    onDiscard: () -> Unit,
    onClose: () -> Unit,
    onValidationError: (String) -> Unit,
) {
    var toInput by rememberSaveable { mutableStateOf("") }
    var ccInput by rememberSaveable { mutableStateOf("") }
    var bccInput by rememberSaveable { mutableStateOf("") }
    var showCcBcc by rememberSaveable(draft.cc.isNotEmpty() || draft.bcc.isNotEmpty()) {
        mutableStateOf(draft.cc.isNotEmpty() || draft.bcc.isNotEmpty())
    }
    var activeField by remember { mutableStateOf("to") }
    var showSenderDropdown by remember { mutableStateOf(false) }
    var showExitDialog by rememberSaveable { mutableStateOf(false) }
    var showScheduleDialog by rememberSaveable { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onPickAttachments(uris)
        }
    }

    fun commitPendingRecipients(): Boolean {
        if (toInput.isNotBlank()) {
            val parsed = Formatters.parseAddressToken(toInput)
            if (parsed == null) {
                onValidationError("收件人格式不正确：$toInput")
                return false
            }
            onUpdateDraft { st ->
                st.copy(to = (st.to + parsed).distinctBy { it.address })
            }
            toInput = ""
        }
        if (ccInput.isNotBlank()) {
            val parsed = Formatters.parseAddressToken(ccInput)
            if (parsed == null) {
                onValidationError("抄送地址格式不正确：$ccInput")
                return false
            }
            onUpdateDraft { st ->
                st.copy(cc = (st.cc + parsed).distinctBy { it.address })
            }
            ccInput = ""
        }
        if (bccInput.isNotBlank()) {
            val parsed = Formatters.parseAddressToken(bccInput)
            if (parsed == null) {
                onValidationError("密送地址格式不正确：$bccInput")
                return false
            }
            onUpdateDraft { st ->
                st.copy(bcc = (st.bcc + parsed).distinctBy { it.address })
            }
            bccInput = ""
        }
        onClearContacts()
        return true
    }

    val hasContent = draft.to.isNotEmpty() || toInput.isNotBlank() ||
        draft.subject.isNotBlank() || draft.attachments.isNotEmpty()

    BackHandler {
        if (hasContent && !draft.isSavingOrSending) {
            showExitDialog = true
        } else {
            onClose()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (hasContent && !draft.isSavingOrSending) {
                                showExitDialog = true
                            } else {
                                onClose()
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                },
                title = {
                    Text(
                        text = if (draft.draftId != null) "编辑草稿" else "写邮件",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    IconButton(
                        onClick = { filePicker.launch("*/*") },
                        enabled = !draft.isUploading && !draft.isSavingOrSending,
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = "添加附件")
                    }
                    IconButton(
                        onClick = {
                            if (commitPendingRecipients()) {
                                onSaveDraft()
                            }
                        },
                        enabled = !draft.isSavingOrSending,
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = "保存草稿")
                    }
                    IconButton(
                        onClick = {
                            if (commitPendingRecipients()) {
                                showScheduleDialog = true
                            }
                        },
                        enabled = !draft.isSavingOrSending,
                    ) {
                        Icon(Icons.Outlined.ScheduleSend, contentDescription = "定时发送")
                    }
                    IconButton(
                        onClick = {
                            if (commitPendingRecipients()) {
                                onSendNow()
                            }
                        },
                        enabled = !draft.isSavingOrSending && !draft.isUploading,
                    ) {
                        if (draft.isSavingOrSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "发送",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            if (draft.isUploading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // From selector
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = senders.size > 1) { showSenderDropdown = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "发件人",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(60.dp),
                    )
                    Text(
                        text = draft.fromAddress,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (senders.size > 1) {
                        Icon(Icons.Outlined.ArrowDropDown, contentDescription = "选择发件地址")
                    }
                }
                DropdownMenu(
                    expanded = showSenderDropdown,
                    onDismissRequest = { showSenderDropdown = false },
                ) {
                    for (s in senders) {
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(s.address, fontWeight = FontWeight.Medium)
                                    if (s.displayName.isNotBlank()) {
                                        Text(
                                            s.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                            onClick = {
                                showSenderDropdown = false
                                onSelectSender(s)
                            },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // To field
            RecipientEditorRow(
                label = "收件人",
                recipients = draft.to,
                inputValue = toInput,
                trailing = if (!showCcBcc) {
                    {
                        IconButton(onClick = { showCcBcc = true }) {
                            Icon(Icons.Outlined.ExpandMore, contentDescription = "展开抄送/密送")
                        }
                    }
                } else null,
                onInputChange = { text ->
                    activeField = "to"
                    if (text.endsWith(",") || text.endsWith(";") || text.endsWith(" ")) {
                        val parsed = Formatters.parseAddressToken(text)
                        if (parsed != null) {
                            onUpdateDraft { st ->
                                st.copy(to = (st.to + parsed).distinctBy { it.address })
                            }
                            toInput = ""
                            onClearContacts()
                        } else {
                            toInput = text
                        }
                    } else {
                        toInput = text
                        onQueryContacts(text)
                    }
                },
                onCommitCurrent = {
                    val parsed = Formatters.parseAddressToken(toInput)
                    if (parsed != null) {
                        onUpdateDraft { st ->
                            st.copy(to = (st.to + parsed).distinctBy { it.address })
                        }
                        toInput = ""
                        onClearContacts()
                    }
                },
                onRemoveRecipient = { target ->
                    onUpdateDraft { st -> st.copy(to = st.to - target) }
                },
            )

            if (activeField == "to" && contactSuggestions.isNotEmpty()) {
                ContactSuggestionBar(
                    suggestions = contactSuggestions,
                    onPick = { c ->
                        val addr = EmailAddressDto(name = c.name, address = c.address.lowercase())
                        onUpdateDraft { st ->
                            st.copy(to = (st.to + addr).distinctBy { it.address })
                        }
                        toInput = ""
                        onClearContacts()
                    },
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            if (showCcBcc) {
                RecipientEditorRow(
                    label = "抄送",
                    recipients = draft.cc,
                    inputValue = ccInput,
                    onInputChange = { text ->
                        activeField = "cc"
                        if (text.endsWith(",") || text.endsWith(";") || text.endsWith(" ")) {
                            val parsed = Formatters.parseAddressToken(text)
                            if (parsed != null) {
                                onUpdateDraft { st ->
                                    st.copy(cc = (st.cc + parsed).distinctBy { it.address })
                                }
                                ccInput = ""
                                onClearContacts()
                            } else {
                                ccInput = text
                            }
                        } else {
                            ccInput = text
                            onQueryContacts(text)
                        }
                    },
                    onCommitCurrent = {
                        val parsed = Formatters.parseAddressToken(ccInput)
                        if (parsed != null) {
                            onUpdateDraft { st ->
                                st.copy(cc = (st.cc + parsed).distinctBy { it.address })
                            }
                            ccInput = ""
                            onClearContacts()
                        }
                    },
                    onRemoveRecipient = { target ->
                        onUpdateDraft { st -> st.copy(cc = st.cc - target) }
                    },
                )
                if (activeField == "cc" && contactSuggestions.isNotEmpty()) {
                    ContactSuggestionBar(
                        suggestions = contactSuggestions,
                        onPick = { c ->
                            val addr = EmailAddressDto(name = c.name, address = c.address.lowercase())
                            onUpdateDraft { st ->
                                st.copy(cc = (st.cc + addr).distinctBy { it.address })
                            }
                            ccInput = ""
                            onClearContacts()
                        },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                RecipientEditorRow(
                    label = "密送",
                    recipients = draft.bcc,
                    inputValue = bccInput,
                    onInputChange = { text ->
                        activeField = "bcc"
                        if (text.endsWith(",") || text.endsWith(";") || text.endsWith(" ")) {
                            val parsed = Formatters.parseAddressToken(text)
                            if (parsed != null) {
                                onUpdateDraft { st ->
                                    st.copy(bcc = (st.bcc + parsed).distinctBy { it.address })
                                }
                                bccInput = ""
                                onClearContacts()
                            } else {
                                bccInput = text
                            }
                        } else {
                            bccInput = text
                            onQueryContacts(text)
                        }
                    },
                    onCommitCurrent = {
                        val parsed = Formatters.parseAddressToken(bccInput)
                        if (parsed != null) {
                            onUpdateDraft { st ->
                                st.copy(bcc = (st.bcc + parsed).distinctBy { it.address })
                            }
                            bccInput = ""
                            onClearContacts()
                        }
                    },
                    onRemoveRecipient = { target ->
                        onUpdateDraft { st -> st.copy(bcc = st.bcc - target) }
                    },
                )
                if (activeField == "bcc" && contactSuggestions.isNotEmpty()) {
                    ContactSuggestionBar(
                        suggestions = contactSuggestions,
                        onPick = { c ->
                            val addr = EmailAddressDto(name = c.name, address = c.address.lowercase())
                            onUpdateDraft { st ->
                                st.copy(bcc = (st.bcc + addr).distinctBy { it.address })
                            }
                            bccInput = ""
                            onClearContacts()
                        },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }

            // Subject
            TextField(
                value = draft.subject,
                onValueChange = { s -> onUpdateDraft { it.copy(subject = s) } },
                placeholder = { Text("邮件主题") },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Attachments chips
            if (draft.attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (item in draft.attachments) {
                        InputChip(
                            selected = false,
                            onClick = {},
                            label = {
                                Text("${item.filename} (${Formatters.formatBytes(item.size)})")
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "移除附件",
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onRemoveAttachment(item) },
                                )
                            },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }

            // Body
            TextField(
                value = draft.bodyText,
                onValueChange = { b -> onUpdateDraft { it.copy(bodyText = b) } },
                placeholder = { Text("撰写邮件内容...") },
                minLines = 12,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
            )
        }
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("保存草稿？") },
            text = { Text("你可以将当前编辑的内容保存到草稿箱，或直接舍弃。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitDialog = false
                        if (commitPendingRecipients()) {
                            onSaveDraft()
                        }
                    }
                ) {
                    Text("保存草稿")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showExitDialog = false
                            onDiscard()
                        }
                    ) {
                        Icon(Icons.Outlined.Delete, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("舍弃", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { showExitDialog = false }) {
                        Text("继续编辑")
                    }
                }
            },
        )
    }

    if (showScheduleDialog) {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val presets = listOf(
            "1 小时后" to now.plusHours(1),
            "今天 18:00 / 4 小时后" to if (now.hour < 17) {
                LocalDateTime.of(LocalDate.now(zone), LocalTime.of(18, 0))
            } else {
                now.plusHours(4)
            },
            "明天上午 09:00" to LocalDateTime.of(LocalDate.now(zone).plusDays(1), LocalTime.of(9, 0)),
            "明天下午 14:00" to LocalDateTime.of(LocalDate.now(zone).plusDays(1), LocalTime.of(14, 0)),
        )

        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            title = { Text("定时发送") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, dt) in presets) {
                        val epochMs = dt.atZone(zone).toInstant().toEpochMilli()
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showScheduleDialog = false
                                    onScheduleSend(epochMs)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(label, fontWeight = FontWeight.Medium)
                                Text(
                                    Formatters.formatFullDateTime(epochMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showScheduleDialog = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipientEditorRow(
    label: String,
    recipients: List<EmailAddressDto>,
    inputValue: String,
    trailing: (@Composable () -> Unit)? = null,
    onInputChange: (String) -> Unit,
    onCommitCurrent: () -> Unit,
    onRemoveRecipient: (EmailAddressDto) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            if (recipients.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    for (r in recipients) {
                        InputChip(
                            selected = false,
                            onClick = {},
                            label = {
                                Text(
                                    if (r.name.isNotBlank()) "${r.name} <${r.address}>" else r.address,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "删除",
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { onRemoveRecipient(r) },
                                )
                            },
                        )
                    }
                }
            }
            TextField(
                value = inputValue,
                onValueChange = onInputChange,
                placeholder = {
                    Text(if (recipients.isEmpty()) "输入邮箱地址，回车添加多位" else "继续添加...")
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onCommitCurrent() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun ContactSuggestionBar(
    suggestions: List<ContactDto>,
    onPick: (ContactDto) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            for (c in suggestions.take(4)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(c) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = c.name.ifBlank { c.address },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    if (c.name.isNotBlank()) {
                        Text(
                            text = c.address,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
