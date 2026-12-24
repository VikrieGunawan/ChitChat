package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val OWNER_ADMIN_EMAIL = "vikriegunawan10@gmail.com"

@Keep
@IgnoreExtraProperties
data class UserDirectory(
  @DocumentId val id: String = "",
  val uid: String = "",
  val displayName: String = "",
  val handle: String = "",
  val photoUrl: String? = null,
  val publicKey: String = "",
  val statusText: String? = null,
  val suspended: Boolean = false,
  val online: Boolean = false,
  val lastSeenAt: Timestamp? = null,
  val storyText: String? = null,
  val storyColor: String? = null,
  val storyUpdatedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserPrivate(
  @DocumentId val id: String = "",
  val uid: String = "",
  val email: String = "",
  val displayName: String = "",
  val suspended: Boolean = false,
  val adminPanelEnabled: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AdminMember(
  @DocumentId val id: String = "",
  val uid: String = "",
  val email: String = "",
  val displayName: String = "",
  val addedBy: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Conversation(
  @DocumentId val id: String = "",
  val participantIds: List<String> = emptyList(),
  val lastCiphertext: String = "",
  val lastIv: String = "",
  val lastSenderId: String = "",
  val lastSenderName: String = "",
  val readAtMap: Map<String, Timestamp> = emptyMap(),
  val typingMap: Map<String, Timestamp> = emptyMap(),
  val unreadCountMap: Map<String, Long> = emptyMap(),
  val pinnedBy: List<String> = emptyList(),
  val archivedBy: List<String> = emptyList(),
  val mutedBy: List<String> = emptyList(),
  @ServerTimestamp val lastMessageAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EncryptedMessage(
  @DocumentId val id: String = "",
  val conversationId: String = "",
  val participantIds: List<String> = emptyList(),
  val senderId: String = "",
  val recipientId: String = "",
  val ciphertext: String = "",
  val iv: String = "",
  val senderPublicKey: String = "",
  val recipientPublicKey: String = "",
  val replyToId: String? = null,
  val replyToSenderId: String? = null,
  val reactions: Map<String, String> = emptyMap(),
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AppConfig(
  @DocumentId val id: String = "",
  val announcement: String = "",
  val maintenanceMode: Boolean = false,
  val updatedBy: String = "",
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class DecryptedMessage(
  val id: String,
  val senderId: String,
  val recipientId: String,
  val text: String,
  val createdAt: Timestamp?,
  val replyToId: String? = null,
  val replyToSenderId: String? = null,
  val reactions: Map<String, String> = emptyMap(),
  val decryptionFailed: Boolean = false,
)

data class ConversationListItem(
  val conversation: Conversation,
  val peer: UserDirectory?,
  val previewText: String,
  val previewEncryptedFallback: Boolean,
  val unreadCount: Int = 0,
  val pinned: Boolean = false,
  val archived: Boolean = false,
  val muted: Boolean = false,
  val lastMessageReadByPeer: Boolean = false,
  val peerTyping: Boolean = false,
)

data class ChatPreferences(
  val dynamicColor: Boolean = true,
  val themeMode: String = "system",
  val chatWallpaper: String = "default",
  val fontSize: String = "normal",
  val enterToSend: Boolean = false,
  val readReceipts: Boolean = true,
  val showOnlineStatus: Boolean = true,
  val screenPrivacy: Boolean = false,
  val notificationsEnabled: Boolean = true,
  val directReplyEnabled: Boolean = true,
  val showNotificationPreview: Boolean = true,
  val vibrateOnMessage: Boolean = true,
  val starredMessageIds: Set<String> = emptySet(),
)

enum class ChatFilter {
  ALL,
  UNREAD,
  PINNED,
  ARCHIVED,
}

enum class ConversationFlag(val fieldName: String) {
  PINNED("pinnedBy"),
  ARCHIVED("archivedBy"),
  MUTED("mutedBy"),
}

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}
