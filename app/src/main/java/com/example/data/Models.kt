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
data class AppConfig(
  @DocumentId val id: String = "",
  val announcement: String = "",
  val maintenanceMode: Boolean = false,
  val updatedBy: String = "",
  @ServerTimestamp val updatedAt: Timestamp? = null,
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
  val viewedStatusIds: Set<String> = emptySet(),
)

enum class ChatFilter {
  ALL,
  UNREAD,
  PINNED,
  ARCHIVED,
}

enum class CallFilter {
  ALL,
  MISSED,
}

enum class ConversationFlag {
  PINNED,
  ARCHIVED,
  MUTED,
}

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}
