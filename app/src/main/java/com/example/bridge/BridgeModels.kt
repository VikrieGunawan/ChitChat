package com.example.bridge

data class BridgeConfig(
  val serverUrl: String = "",
  val apiToken: String = "",
) {
  val isConfigured: Boolean
    get() = serverUrl.isNotBlank() &&
      (serverUrl.startsWith("https://", ignoreCase = true) ||
        serverUrl.startsWith("http://", ignoreCase = true))

  val normalizedUrl: String
    get() = serverUrl.trim().trimEnd('/')

  fun resolveMediaUrl(rawPath: String?): String? {
    val value = rawPath?.trim().orEmpty()
    if (value.isEmpty() || value == "null") return null
    if (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)) {
      return value
    }
    if (!isConfigured) return null
    val base = normalizedUrl
    val full = if (value.startsWith("/")) "$base$value" else "$base/$value"
    if (apiToken.isBlank()) return full
    val sep = if (full.contains("?")) "&" else "?"
    return "$full${sep}token=${java.net.URLEncoder.encode(apiToken, "UTF-8")}"
  }
}

enum class BridgeConnectionState {
  DISCONNECTED,
  CONNECTING,
  QR,
  PAIRING_CODE,
  CONNECTED,
}

data class BridgeLinkedUser(
  val id: String = "",
  val name: String = "",
  val phone: String = "",
)

data class BridgeSessionStatus(
  val state: BridgeConnectionState = BridgeConnectionState.DISCONNECTED,
  val qrRaw: String = "",
  val qrDataUrl: String = "",
  val pairingCode: String = "",
  val lastError: String = "",
  val user: BridgeLinkedUser? = null,
  val chatsCount: Int = 0,
  val statusesCount: Int = 0,
  val channelsCount: Int = 0,
  val callsCount: Int = 0,
  val contactsCount: Int = 0,
  val stickersCount: Int = 0,
)

data class WaChat(
  val jid: String,
  val name: String,
  val phone: String,
  val isGroup: Boolean = false,
  val unreadCount: Int = 0,
  val lastMessage: String = "",
  val lastSenderName: String = "",
  val lastFromMe: Boolean = false,
  val lastMessageAt: Long = 0L,
  val pinned: Boolean = false,
  val archived: Boolean = false,
  val muted: Boolean = false,
  val typing: Boolean = false,
  val avatarUrl: String? = null,
  val lastMessageStatus: String = "sent",
  val online: Boolean = false,
  val lastSeen: Long = 0L,
)

data class WaMessage(
  val id: String,
  val jid: String,
  val fromMe: Boolean,
  val senderId: String,
  val senderName: String,
  val text: String,
  val mediaType: String = "text",
  val mediaUrl: String? = null,
  val mimeType: String? = null,
  val fileName: String? = null,
  val durationSeconds: Int = 0,
  val width: Int = 0,
  val height: Int = 0,
  val mediaDownloaded: Boolean = true,
  val mediaSize: Long = 0L,
  val starred: Boolean = false,
  val timestamp: Long = 0L,
  val status: String = "sent",
  val replyToId: String? = null,
  val replyToText: String? = null,
  val replyToSender: String? = null,
  val reactions: Map<String, String> = emptyMap(),
  val localKey: String = "",
  val hasHd: Boolean = false,
  val hdMediaId: String? = null,
  val hdMediaUrl: String? = null,
  val hdMediaSize: Long = 0L,
  val hdMediaDownloaded: Boolean = false,
  val isViewOnce: Boolean = false,
  val viewOnceOpened: Boolean = false,
  val isEncryptedNotice: Boolean = false,
  val noticeKind: String? = null,
  val mentionedJids: List<String> = emptyList(),
  val mentionsMe: Boolean = false,
  val mentionsAll: Boolean = false,
  val senderAvatarUrl: String? = null,
  val channelAvatarUrl: String? = null,
)

data class WaStatus(
  val id: String,
  val senderJid: String,
  val senderName: String,
  val text: String,
  val mediaType: String = "text",
  val mediaUrl: String? = null,
  val avatarUrl: String? = null,
  val backgroundColor: String = "#006874",
  val font: Int = 1,
  val durationSeconds: Int = 0,
  val width: Int = 0,
  val height: Int = 0,
  val mediaDownloaded: Boolean = true,
  val mediaSize: Long = 0L,
  val viewed: Boolean = false,
  val timestamp: Long = 0L,
  val fromMe: Boolean = false,
  val likedByMe: Boolean = false,
  val muted: Boolean = false,
  val isCustomAudience: Boolean = false,
  val audienceName: String? = null,
  val audienceEmoji: String? = null,
  val musicTitle: String? = null,
  val musicArtist: String? = null,
  val musicArtworkUrl: String? = null,
  val musicAudioUrl: String? = null,
  val musicDurationSeconds: Int = 0,
)

data class WaLinkPreview(
  val url: String,
  val title: String,
  val description: String = "",
  val imageUrl: String? = null,
  val siteName: String = "",
)

data class WaChannelPreview(
  val code: String,
  val jid: String,
  val name: String,
  val description: String = "",
  val subscribers: Long = 0L,
  val avatarUrl: String? = null,
  val following: Boolean = false,
)

data class WaStatusGroup(
  val groupKey: String,
  val senderJid: String,
  val senderName: String,
  val avatarUrl: String? = null,
  val fromMe: Boolean = false,
  val items: List<WaStatus> = emptyList(),
  val latestTimestamp: Long = 0L,
)

data class WaCommonGroup(
  val jid: String,
  val name: String,
  val avatarUrl: String? = null,
)

data class WaSharedMedia(
  val id: String,
  val mediaType: String,
  val mediaUrl: String? = null,
  val text: String = "",
  val timestamp: Long = 0L,
)

data class WaContactInfo(
  val jid: String,
  val name: String,
  val phone: String = "",
  val about: String = "",
  val aboutUpdatedAt: Long = 0L,
  val avatarUrl: String? = null,
  val isGroup: Boolean = false,
  val isChannel: Boolean = false,
  val isBusiness: Boolean = false,
  val businessCategory: String = "",
  val businessDescription: String = "",
  val businessWebsite: String = "",
  val businessEmail: String = "",
  val businessAddress: String = "",
  val groupParticipantsCount: Int = 0,
  val channelSubscribers: Long = 0L,
  val channelIsAdmin: Boolean = false,
  val channelFollowing: Boolean = true,
  val online: Boolean = false,
  val lastSeen: Long = 0L,
  val isBlocked: Boolean = false,
  val pinned: Boolean = false,
  val muted: Boolean = false,
  val archived: Boolean = false,
  val mediaCount: Int = 0,
  val sharedMedia: List<WaSharedMedia> = emptyList(),
  val commonGroups: List<WaCommonGroup> = emptyList(),
)

data class WaChannel(
  val jid: String,
  val name: String,
  val description: String = "",
  val subscribers: Long = 0L,
  val following: Boolean = true,
  val lastPost: String = "",
  val lastPostAt: Long = 0L,
  val avatarUrl: String? = null,
  val role: String = "SUBSCRIBER",
  val isAdmin: Boolean = false,
  val muted: Boolean = false,
)

data class WaCallLog(
  val id: String,
  val jid: String,
  val name: String,
  val phone: String,
  val isVideo: Boolean = false,
  val direction: String = "incoming",
  val status: String = "missed",
  val timestamp: Long = 0L,
  val isGroup: Boolean = false,
  val avatarUrl: String? = null,
)

data class WaContact(
  val jid: String,
  val phone: String,
  val name: String,
  val saved: Boolean = false,
  val avatarUrl: String? = null,
)

data class WaSticker(
  val id: String,
  val url: String,
  val mimeType: String = "image/webp",
  val timestamp: Long = 0L,
  val fromMe: Boolean = false,
)

sealed interface BridgeEvent {
  data class StatusChanged(val status: BridgeSessionStatus) : BridgeEvent
  data class ChatsSynced(val chats: List<WaChat>) : BridgeEvent
  data class ChatUpdated(val chat: WaChat) : BridgeEvent
  data class ChatDeleted(val jid: String) : BridgeEvent
  data class MessageReceived(val message: WaMessage) : BridgeEvent
  data class MessageUpdated(val message: WaMessage) : BridgeEvent
  data class MessageDeleted(val jid: String, val messageId: String) : BridgeEvent
  data class StatusItem(val item: WaStatus) : BridgeEvent
  data class StatusDeleted(val statusId: String) : BridgeEvent
  data class StatusViewed(val statusId: String, val senderJid: String) : BridgeEvent
  data class ChannelUpdated(val channel: WaChannel) : BridgeEvent
  data class CallLogged(val call: WaCallLog) : BridgeEvent
  data class TypingChanged(val jid: String, val typing: Boolean) : BridgeEvent
  data class PresenceChanged(
    val jid: String,
    val typing: Boolean,
    val online: Boolean,
    val lastSeen: Long,
  ) : BridgeEvent
  data class StickerAdded(val sticker: WaSticker) : BridgeEvent
}
