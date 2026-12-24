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
data class Conversation(
  @DocumentId val id: String = "",
  val participantIds: List<String> = emptyList(),
  val lastCiphertext: String = "",
  val lastIv: String = "",
  val lastSenderId: String = "",
  val lastSenderName: String = "",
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
  val decryptionFailed: Boolean = false,
)

data class ConversationListItem(
  val conversation: Conversation,
  val peer: UserDirectory?,
  val previewText: String,
  val previewEncryptedFallback: Boolean,
)

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}
