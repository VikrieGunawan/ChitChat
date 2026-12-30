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
)

data class WaMessage(
  val id: String,
  val jid: String,
  val fromMe: Boolean,
  val senderId: String,
  val senderName: String,
  val text: String,
  val mediaType: String = "text",
  val timestamp: Long = 0L,
  val status: String = "sent",
  val replyToId: String? = null,
  val replyToText: String? = null,
  val replyToSender: String? = null,
  val reactions: Map<String, String> = emptyMap(),
)

data class WaStatus(
  val id: String,
  val senderJid: String,
  val senderName: String,
  val text: String,
  val mediaType: String = "text",
  val backgroundColor: String = "#006874",
  val timestamp: Long = 0L,
  val fromMe: Boolean = false,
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
)

sealed interface BridgeEvent {
  data class StatusChanged(val status: BridgeSessionStatus) : BridgeEvent
  data class ChatsSynced(val chats: List<WaChat>) : BridgeEvent
  data class ChatUpdated(val chat: WaChat) : BridgeEvent
  data class MessageReceived(val message: WaMessage) : BridgeEvent
  data class MessageUpdated(val message: WaMessage) : BridgeEvent
  data class MessageDeleted(val jid: String, val messageId: String) : BridgeEvent
  data class StatusItem(val item: WaStatus) : BridgeEvent
  data class ChannelUpdated(val channel: WaChannel) : BridgeEvent
  data class CallLogged(val call: WaCallLog) : BridgeEvent
  data class TypingChanged(val jid: String, val typing: Boolean) : BridgeEvent
}
