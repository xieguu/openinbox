package dev.openinbox.android.data

import kotlinx.serialization.Serializable

@Serializable
data class ApiErrorEnvelope(
    val error: ApiErrorBody? = null,
)

@Serializable
data class ApiErrorBody(
    val code: String = "error",
    val message: String = "请求失败",
)

@Serializable
data class OkResponse(
    val ok: Boolean = true,
)

@Serializable
data class IdResponse(
    val id: Long = 0L,
)

@Serializable
data class EmailAddressDto(
    val name: String = "",
    val address: String = "",
) {
    val displayLabel: String
        get() = name.trim().ifEmpty { address.substringBefore('@').ifEmpty { address } }
}

@Serializable
data class SessionResponse(
    val setupComplete: Boolean = true,
    val instanceName: String = "OpenInbox",
    val version: String = "",
    val storageMode: String = "text",
    val remoteImages: String = "block",
    val user: SessionUserDto? = null,
)

@Serializable
data class SessionUserDto(
    val id: Long,
    val email: String,
    val name: String = "",
    val role: String = "member",
    val mustChangePassword: Boolean = false,
    val totpEnabled: Boolean = false,
    val mfaPending: Boolean = false,
) {
    val isAdmin: Boolean
        get() = role == "owner" || role == "admin"
}

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
data class LoginResponse(
    val ok: Boolean = false,
    val mfaRequired: Boolean = false,
    val mustChangePassword: Boolean = false,
)

@Serializable
data class TotpRequest(
    val code: String,
)

@Serializable
data class PasswordChangeRequest(
    val current: String = "",
    val next: String,
)

@Serializable
data class LabelDto(
    val id: Long,
    val name: String,
    val color: String = "indigo",
)

@Serializable
data class MailboxAddressDto(
    val id: Long,
    val address: String,
    val isPrimary: Boolean = false,
    val displayName: String? = null,
)

@Serializable
data class MailboxDto(
    val id: Long,
    val address: String,
    val displayName: String = "",
    val kind: String = "personal",
    val canSend: Boolean = true,
    val signature: String = "",
    val state: Long = 0L,
    val addresses: List<MailboxAddressDto> = emptyList(),
    val labels: List<LabelDto> = emptyList(),
    val unread: Map<String, Int> = emptyMap(),
) {
    val inboxUnread: Int
        get() = unread["inbox"] ?: 0

    val draftsCount: Int
        get() = unread["drafts"] ?: 0

    val title: String
        get() = displayName.trim().ifEmpty { address }
}

@Serializable
data class SyncResponse(
    val states: Map<String, Long> = emptyMap(),
)

@Serializable
data class ThreadSummaryDto(
    val id: Long,
    val mailboxId: Long,
    val folder: String = "inbox",
    val subject: String = "",
    val snippet: String = "",
    val participants: List<EmailAddressDto> = emptyList(),
    val messageCount: Int = 1,
    val unreadCount: Int = 0,
    val draftCount: Int = 0,
    val hasAttachments: Boolean = false,
    val starred: Boolean = false,
    val lastMessageAt: Long = 0L,
    val lastSentAt: Long? = null,
    val snoozedUntil: Long? = null,
    val assignedTo: Long? = null,
    val labels: List<Long> = emptyList(),
) {
    val isUnread: Boolean
        get() = unreadCount > 0

    val displaySubject: String
        get() = subject.trim().ifEmpty { "（无主题）" }

    val participantsSummary: String
        get() {
            if (participants.isEmpty()) return "未知发件人"
            return participants.joinToString(", ") { it.displayLabel }
        }
}

@Serializable
data class ThreadListResponse(
    val threads: List<ThreadSummaryDto> = emptyList(),
    val nextCursor: String? = null,
)

@Serializable
data class SearchResponse(
    val threads: List<ThreadSummaryDto> = emptyList(),
)

@Serializable
data class AuthResultDto(
    val spf: String? = null,
    val dkim: String? = null,
    val dmarc: String? = null,
)

@Serializable
data class AttachmentDto(
    val id: Long,
    val filename: String = "attachment",
    val contentType: String = "application/octet-stream",
    val size: Long = 0L,
    val inline: Boolean = false,
    val contentId: String? = null,
    val stored: Boolean = false,
)

@Serializable
data class MessageDto(
    val id: Long,
    val direction: String = "in",
    val status: String = "received",
    val from: EmailAddressDto = EmailAddressDto(),
    val to: List<EmailAddressDto> = emptyList(),
    val cc: List<EmailAddressDto> = emptyList(),
    val bcc: List<EmailAddressDto> = emptyList(),
    val replyTo: EmailAddressDto? = null,
    val deliveredTo: String? = null,
    val subject: String = "",
    val snippet: String = "",
    val sentAt: Long = 0L,
    val isRead: Boolean = true,
    val text: String = "",
    val html: String? = null,
    val htmlDeferred: Boolean = false,
    val truncated: Boolean = false,
    val rawAvailable: Boolean = false,
    val auth: AuthResultDto = AuthResultDto(),
    val fromLogo: String? = null,
    val spamReason: String? = null,
    val error: String? = null,
    val sendAt: Long? = null,
    val messageId: String? = null,
    val attachments: List<AttachmentDto> = emptyList(),
)

@Serializable
data class ThreadNoteDto(
    val id: Long,
    val userId: Long? = null,
    val name: String? = null,
    val body: String = "",
    val createdAt: Long = 0L,
)

@Serializable
data class ThreadDetailResponse(
    val thread: ThreadSummaryDto,
    val messages: List<MessageDto> = emptyList(),
    val notes: List<ThreadNoteDto> = emptyList(),
    val canSend: Boolean = true,
)

@Serializable
data class MessageBodyResponse(
    val text: String = "",
    val html: String? = null,
)

@Serializable
data class ThreadActionRequest(
    val threadIds: List<Long>,
    val action: String,
    val labelId: Long? = null,
    val until: Long? = null,
)

@Serializable
data class ThreadActionResponse(
    val ok: Boolean = true,
    val count: Int = 0,
)

@Serializable
data class CreateNoteRequest(
    val body: String,
)

@Serializable
data class CreateLabelRequest(
    val name: String,
    val color: String = "indigo",
)

@Serializable
data class ContactDto(
    val address: String,
    val name: String = "",
)

@Serializable
data class ComposeRequest(
    val mailboxId: Long,
    val from: String,
    val to: List<EmailAddressDto> = emptyList(),
    val cc: List<EmailAddressDto> = emptyList(),
    val bcc: List<EmailAddressDto> = emptyList(),
    val subject: String = "",
    val html: String = "",
    val text: String? = null,
    val replyToMessageId: Long? = null,
    val attachmentIds: List<Long>? = null,
    val uploadIds: List<String>? = null,
)

@Serializable
data class DraftAttachmentDto(
    val id: Long,
    val filename: String = "",
    val size: Long = 0L,
    val uploadId: String? = null,
)

@Serializable
data class DraftResponse(
    val id: Long,
    val threadId: Long,
    val attachments: List<DraftAttachmentDto> = emptyList(),
)

@Serializable
data class SendDraftRequest(
    val sendAt: Long? = null,
)

@Serializable
data class UploadResponse(
    val id: String,
    val filename: String = "",
    val contentType: String = "",
    val size: Long = 0L,
)
