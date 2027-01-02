package com.example.bridge

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

class BridgeClient {
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val httpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .writeTimeout(45, TimeUnit.SECONDS)
    .pingInterval(20, TimeUnit.SECONDS)
    .build()

  suspend fun getStatus(config: BridgeConfig): Result<BridgeSessionStatus> = requestJson(
    config = config,
    method = "GET",
    path = "/api/status",
  ).mapCatching { parseStatus(it) }

  suspend fun startQrPairing(config: BridgeConfig): Result<BridgeSessionStatus> = requestJson(
    config = config,
    method = "POST",
    path = "/api/pair/qr",
    body = JSONObject(),
  ).mapCatching { parseStatus(it) }

  suspend fun requestPairingCode(
    config: BridgeConfig,
    phoneNumber: String,
  ): Result<BridgeSessionStatus> = requestJson(
    config = config,
    method = "POST",
    path = "/api/pair/code",
    body = JSONObject().put("phoneNumber", phoneNumber),
  ).mapCatching { parseStatus(it) }

  suspend fun logoutSession(config: BridgeConfig): Result<Unit> = requestJson(
    config = config,
    method = "POST",
    path = "/api/session/logout",
    body = JSONObject(),
  ).map { Unit }

  suspend fun fetchChats(config: BridgeConfig): Result<List<WaChat>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/chats",
  ).mapCatching { json ->
    val arr = json.optJSONArray("chats") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseChat(arr.getJSONObject(i)))
      }
    }
  }

  suspend fun fetchContacts(config: BridgeConfig): Result<List<WaContact>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/contacts",
  ).mapCatching { json ->
    val arr = json.optJSONArray("contacts") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseContact(arr.getJSONObject(i)))
      }
    }
  }

  suspend fun syncPhonebookContacts(
    config: BridgeConfig,
    contacts: List<Pair<String, String>>,
  ): Result<Int> = requestJson(
    config = config,
    method = "POST",
    path = "/api/contacts/sync",
    body = JSONObject().put(
      "contacts",
      JSONArray().apply {
        contacts.forEach { (name, phone) ->
          put(JSONObject().put("name", name).put("phoneNumber", phone))
        }
      },
    ),
  ).mapCatching { it.optInt("synced", contacts.size) }

  suspend fun fetchStickers(config: BridgeConfig): Result<List<WaSticker>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/stickers",
  ).mapCatching { json ->
    val arr = json.optJSONArray("stickers") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseSticker(arr.getJSONObject(i)))
      }
    }
  }

  suspend fun uploadSticker(
    config: BridgeConfig,
    base64: String,
  ): Result<WaSticker?> = requestJson(
    config = config,
    method = "POST",
    path = "/api/stickers",
    body = JSONObject().put("base64", base64),
  ).mapCatching { json -> json.optJSONObject("sticker")?.let { parseSticker(it) } }

  suspend fun deleteSticker(
    config: BridgeConfig,
    stickerId: String,
  ): Result<Unit> = requestJson(
    config = config,
    method = "DELETE",
    path = "/api/stickers/${encodeSegment(stickerId)}",
  ).map { Unit }

  data class StickerSyncResult(
    val starredFound: Int,
    val rawAvailable: Int,
    val cachedStickersOnDisk: Int,
    val downloaded: Int,
    val downloadErrors: Int,
    val refetchRequested: Int,
    val totalStickersInHistory: Int,
    val stickerMetaCount: Int,
    val appStateResynced: Boolean,
    val stickers: List<WaSticker>,
  )

  suspend fun saveStickerFromMessage(
    config: BridgeConfig,
    jid: String,
    messageId: String,
  ): Result<List<WaSticker>> = requestJson(
    config = config,
    method = "POST",
    path = "/api/stickers/save-from-message",
    body = JSONObject()
      .put("jid", jid)
      .put("id", messageId),
  ).mapCatching { json ->
    val arr = json.optJSONArray("stickers") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseSticker(arr.getJSONObject(i)))
      }
    }
  }

  suspend fun syncStickers(
    config: BridgeConfig,
  ): Result<StickerSyncResult> = requestJson(
    config = config,
    method = "POST",
    path = "/api/stickers/sync",
    body = JSONObject(),
  ).mapCatching { json ->
    val arr = json.optJSONArray("stickers") ?: JSONArray()
    val list = buildList {
      for (i in 0 until arr.length()) {
        add(parseSticker(arr.getJSONObject(i)))
      }
    }
    StickerSyncResult(
      starredFound = json.optInt("starredFound", 0),
      rawAvailable = json.optInt("rawAvailable", 0),
      cachedStickersOnDisk = json.optInt("cachedStickersOnDisk", 0),
      downloaded = json.optInt("downloaded", json.optInt("queued", 0)),
      downloadErrors = json.optInt("downloadErrors", 0),
      refetchRequested = json.optInt("refetchRequested", 0),
      totalStickersInHistory = json.optInt("totalStickersInHistory", 0),
      stickerMetaCount = json.optInt("stickerMetaCount", 0),
      appStateResynced = json.optBoolean("appStateResynced", false),
      stickers = list,
    )
  }

  suspend fun downloadMedia(
    config: BridgeConfig,
    mediaId: String,
    jidHint: String? = null,
  ): Result<Long> = requestJson(
    config = config,
    method = "POST",
    path = "/api/media/${encodeSegment(mediaId)}/download",
    body = JSONObject().apply {
      if (!jidHint.isNullOrBlank()) put("jid", jidHint)
    },
  ).mapCatching { it.optLong("mediaSize", 0L) }

  suspend fun fetchChannelPreview(
    config: BridgeConfig,
    inviteCode: String,
  ): Result<WaChannelPreview> = requestJson(
    config = config,
    method = "GET",
    path = "/api/channel-preview?code=${URLEncoder.encode(inviteCode, "UTF-8")}",
  ).mapCatching { json ->
    WaChannelPreview(
      code = json.optString("code", inviteCode),
      jid = json.optString("jid"),
      name = json.optString("name", "WhatsApp Channel"),
      description = json.optString("description"),
      subscribers = json.optLong("subscribers", 0L),
      avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
      following = json.optBoolean("following", false),
    )
  }

  suspend fun refreshAvatars(config: BridgeConfig): Result<Unit> = requestJson(
    config = config,
    method = "POST",
    path = "/api/avatars/refresh",
  ).map { Unit }

  suspend fun subscribePresence(
    config: BridgeConfig,
    jid: String,
  ): Result<Pair<Boolean, Long>> = requestJson(
    config = config,
    method = "POST",
    path = "/api/chats/${encodeSegment(jid)}/subscribe-presence",
    body = JSONObject(),
  ).mapCatching { json ->
    json.optBoolean("online", false) to json.optLong("lastSeen", 0L)
  }

  suspend fun fetchContactInfo(
    config: BridgeConfig,
    jid: String,
  ): Result<WaContactInfo> = requestJson(
    config = config,
    method = "GET",
    path = "/api/contacts/${encodeSegment(jid)}/info",
  ).mapCatching { parseContactInfo(it) }

  suspend fun startChatByPhone(
    config: BridgeConfig,
    phoneNumber: String,
    displayName: String? = null,
  ): Result<WaChat> = requestJson(
    config = config,
    method = "POST",
    path = "/api/chats/start",
    body = JSONObject().apply {
      put("phoneNumber", phoneNumber)
      if (!displayName.isNullOrBlank()) put("name", displayName)
    },
  ).mapCatching { parseChat(it.getJSONObject("chat")) }

  suspend fun fetchMessages(
    config: BridgeConfig,
    jid: String,
    limit: Int = 300,
  ): Result<List<WaMessage>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/chats/${encodeSegment(jid)}/messages?limit=$limit",
  ).mapCatching { json ->
    val arr = json.optJSONArray("messages") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseMessage(arr.getJSONObject(i)))
      }
    }
  }

  suspend fun fetchChannelMessages(
    config: BridgeConfig,
    jid: String,
    force: Boolean = false,
  ): Result<Triple<WaChannel?, List<WaMessage>, String>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/channels/${encodeSegment(jid)}/messages${if (force) "?force=1" else ""}",
  ).mapCatching { json ->
    val ch = json.optJSONObject("channel")?.let { parseChannel(it) }
    val arr = json.optJSONArray("messages") ?: JSONArray()
    val messages = buildList {
      for (i in 0 until arr.length()) {
        add(parseMessage(arr.getJSONObject(i)))
      }
    }
    Triple(ch, messages, json.optString("error").orEmpty())
  }

  suspend fun sendMessage(
    config: BridgeConfig,
    jid: String,
    text: String,
    replyToId: String? = null,
  ): Result<WaMessage?> = requestJson(
    config = config,
    method = "POST",
    path = "/api/chats/${encodeSegment(jid)}/messages",
    body = JSONObject().apply {
      put("text", text)
      if (!replyToId.isNullOrBlank()) put("replyToId", replyToId)
    },
  ).mapCatching { json ->
    json.optJSONObject("message")?.let { parseMessage(it) }
  }

  suspend fun sendMedia(
    config: BridgeConfig,
    jid: String,
    mediaType: String,
    base64: String? = null,
    stickerId: String? = null,
    mimeType: String? = null,
    caption: String? = null,
    fileName: String? = null,
    ptt: Boolean = false,
    replyToId: String? = null,
    durationSeconds: Int = 0,
    width: Int = 0,
    height: Int = 0,
    thumbnailBase64: String? = null,
  ): Result<WaMessage?> = requestJson(
    config = config,
    method = "POST",
    path = "/api/chats/${encodeSegment(jid)}/media",
    body = JSONObject().apply {
      put("mediaType", mediaType)
      if (!base64.isNullOrBlank()) put("base64", base64)
      if (!stickerId.isNullOrBlank()) put("stickerId", stickerId)
      if (!mimeType.isNullOrBlank()) put("mimetype", mimeType)
      if (!caption.isNullOrBlank()) put("caption", caption)
      if (!fileName.isNullOrBlank()) put("fileName", fileName)
      put("ptt", ptt)
      if (durationSeconds > 0) put("durationSeconds", durationSeconds)
      if (width > 0) put("width", width)
      if (height > 0) put("height", height)
      if (!thumbnailBase64.isNullOrBlank()) put("thumbnailBase64", thumbnailBase64)
      if (!replyToId.isNullOrBlank()) put("replyToId", replyToId)
    },
  ).mapCatching { json ->
    json.optJSONObject("message")?.let { parseMessage(it) }
  }

  suspend fun markChatRead(config: BridgeConfig, jid: String): Result<Unit> = requestJson(
    config = config,
    method = "POST",
    path = "/api/chats/${encodeSegment(jid)}/read",
    body = JSONObject(),
  ).map { Unit }

  suspend fun sendTyping(config: BridgeConfig, jid: String, typing: Boolean): Result<Unit> = requestJson(
    config = config,
    method = "POST",
    path = "/api/chats/${encodeSegment(jid)}/typing",
    body = JSONObject().put("typing", typing),
  ).map { Unit }

  suspend fun updateChatFlag(
    config: BridgeConfig,
    jid: String,
    pinned: Boolean? = null,
    archived: Boolean? = null,
    muted: Boolean? = null,
  ): Result<WaChat?> = requestJson(
    config = config,
    method = "PATCH",
    path = "/api/chats/${encodeSegment(jid)}",
    body = JSONObject().apply {
      if (pinned != null) put("pinned", pinned)
      if (archived != null) put("archived", archived)
      if (muted != null) put("muted", muted)
    },
  ).mapCatching { json -> json.optJSONObject("chat")?.let { parseChat(it) } }

  suspend fun deleteChat(
    config: BridgeConfig,
    jid: String,
    deleteOnWhatsApp: Boolean,
  ): Result<Boolean> = requestJson(
    config = config,
    method = "DELETE",
    path = "/api/chats/${encodeSegment(jid)}?deleteOnWhatsApp=${if (deleteOnWhatsApp) "1" else "0"}",
  ).mapCatching { it.optBoolean("deletedOnWhatsApp", deleteOnWhatsApp) }

  suspend fun reactToMessage(
    config: BridgeConfig,
    jid: String,
    messageId: String,
    emoji: String,
  ): Result<Unit> = requestJson(
    config = config,
    method = "POST",
    path = "/api/messages/${encodeSegment(messageId)}/react",
    body = JSONObject()
      .put("jid", jid)
      .put("emoji", emoji),
  ).map { Unit }

  suspend fun starMessage(
    config: BridgeConfig,
    jid: String,
    messageId: String,
    star: Boolean,
  ): Result<Boolean> = requestJson(
    config = config,
    method = "POST",
    path = "/api/messages/${encodeSegment(messageId)}/star",
    body = JSONObject()
      .put("jid", jid)
      .put("star", star),
  ).map { star }

  suspend fun deleteMessage(
    config: BridgeConfig,
    jid: String,
    messageId: String,
  ): Result<Unit> = requestJson(
    config = config,
    method = "DELETE",
    path = "/api/messages/${encodeSegment(messageId)}?jid=${encodeSegment(jid)}",
  ).map { Unit }

  suspend fun fetchStatuses(config: BridgeConfig): Result<List<WaStatus>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/statuses",
  ).mapCatching { json ->
    val arr = json.optJSONArray("statuses") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseStatusItem(arr.getJSONObject(i)))
      }
    }
  }

  suspend fun postStatus(
    config: BridgeConfig,
    text: String,
    backgroundColor: String,
    mediaType: String = "text",
    base64: String? = null,
    mimeType: String? = null,
    font: Int = 1,
    durationSeconds: Int = 0,
  ): Result<Pair<WaStatus?, Int>> = requestJson(
    config = config,
    method = "POST",
    path = "/api/statuses",
    body = JSONObject().apply {
      put("mediaType", mediaType)
      put("text", text)
      put("backgroundColor", backgroundColor)
      put("font", font)
      if (durationSeconds > 0) put("durationSeconds", durationSeconds)
      if (!base64.isNullOrBlank()) put("base64", base64)
      if (!mimeType.isNullOrBlank()) put("mimetype", mimeType)
    },
  ).mapCatching { json ->
    val status = json.optJSONObject("status")?.let { parseStatusItem(it) }
    val recipients = json.optInt("recipients", 0)
    status to recipients
  }

  suspend fun deleteStatus(
    config: BridgeConfig,
    statusId: String,
  ): Result<Unit> = requestJson(
    config = config,
    method = "DELETE",
    path = "/api/statuses/${encodeSegment(statusId)}",
  ).map { Unit }

  suspend fun markStatusViewed(
    config: BridgeConfig,
    statusId: String,
  ): Result<Unit> = requestJson(
    config = config,
    method = "POST",
    path = "/api/statuses/${encodeSegment(statusId)}/view",
    body = JSONObject(),
  ).map { Unit }

  suspend fun replyToStatus(
    config: BridgeConfig,
    statusId: String,
    text: String,
  ): Result<WaMessage?> = requestJson(
    config = config,
    method = "POST",
    path = "/api/statuses/${encodeSegment(statusId)}/reply",
    body = JSONObject().put("text", text),
  ).mapCatching { json ->
    json.optJSONObject("message")?.let { parseMessage(it) }
  }

  suspend fun reactToStatus(
    config: BridgeConfig,
    statusId: String,
    emoji: String,
  ): Result<Boolean> = requestJson(
    config = config,
    method = "POST",
    path = "/api/statuses/${encodeSegment(statusId)}/react",
    body = JSONObject().put("emoji", emoji),
  ).mapCatching { json -> json.optBoolean("likedByMe", emoji.isNotBlank()) }

  suspend fun muteStatusSender(
    config: BridgeConfig,
    senderJid: String,
    muted: Boolean,
  ): Result<Boolean> = requestJson(
    config = config,
    method = "POST",
    path = "/api/statuses/mute",
    body = JSONObject()
      .put("senderJid", senderJid)
      .put("muted", muted),
  ).mapCatching { json -> json.optBoolean("muted", muted) }

  suspend fun fetchLinkPreview(
    config: BridgeConfig,
    url: String,
  ): Result<WaLinkPreview> = requestJson(
    config = config,
    method = "GET",
    path = "/api/link-preview?url=${encodeSegment(url)}",
  ).mapCatching { json ->
    WaLinkPreview(
      url = json.optString("url", url),
      title = json.optString("title"),
      description = json.optString("description"),
      imageUrl = json.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
      siteName = json.optString("siteName"),
    )
  }

  suspend fun fetchChannels(config: BridgeConfig): Result<List<WaChannel>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/channels",
  ).mapCatching { json ->
    val arr = json.optJSONArray("channels") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseChannel(arr.getJSONObject(i)))
      }
    }
  }

  suspend fun setChannelFollow(
    config: BridgeConfig,
    jid: String,
    follow: Boolean,
  ): Result<Unit> = requestJson(
    config = config,
    method = "POST",
    path = "/api/channels/${encodeSegment(jid)}/follow",
    body = JSONObject().put("follow", follow),
  ).map { Unit }

  suspend fun setChannelMute(
    config: BridgeConfig,
    jid: String,
    muted: Boolean,
  ): Result<Boolean> = requestJson(
    config = config,
    method = "POST",
    path = "/api/channels/${encodeSegment(jid)}/mute",
    body = JSONObject().put("muted", muted),
  ).mapCatching { it.optBoolean("muted", muted) }

  suspend fun fetchCalls(config: BridgeConfig): Result<List<WaCallLog>> = requestJson(
    config = config,
    method = "GET",
    path = "/api/calls",
  ).mapCatching { json ->
    val arr = json.optJSONArray("calls") ?: JSONArray()
    buildList {
      for (i in 0 until arr.length()) {
        add(parseCall(arr.getJSONObject(i)))
      }
    }
  }

  fun observeEvents(config: BridgeConfig): Flow<BridgeEvent> = callbackFlow {
    if (!config.isConfigured) {
      close()
      return@callbackFlow
    }
    val wsBase = when {
      config.normalizedUrl.startsWith("https://", ignoreCase = true) ->
        "wss://" + config.normalizedUrl.removePrefix("https://").removePrefix("HTTPS://")
      else ->
        "ws://" + config.normalizedUrl.removePrefix("http://").removePrefix("HTTP://")
    }
    val tokenQuery = if (config.apiToken.isNotBlank()) "?token=${encodeSegment(config.apiToken)}" else ""
    val requestBuilder = Request.Builder()
      .url("$wsBase/ws$tokenQuery")
      .header("ngrok-skip-browser-warning", "1")
    if (config.apiToken.isNotBlank()) {
      requestBuilder.header("Authorization", "Bearer ${config.apiToken}")
    }
    val socket = httpClient.newWebSocket(
      requestBuilder.build(),
      object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
          parseEvent(text)?.let { trySend(it) }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          close()
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          close()
        }
      },
    )
    awaitClose {
      socket.close(1000, "Client closed")
    }
  }

  private suspend fun requestJson(
    config: BridgeConfig,
    method: String,
    path: String,
    body: JSONObject? = null,
  ): Result<JSONObject> = withContext(Dispatchers.IO) {
    if (!config.isConfigured) {
      return@withContext Result.failure(IllegalStateException("Configure your WhatsApp bridge server URL first."))
    }
    runCatching {
      val builder = Request.Builder()
        .url("${config.normalizedUrl}$path")
        .header("ngrok-skip-browser-warning", "1")
      if (config.apiToken.isNotBlank()) {
        builder.header("Authorization", "Bearer ${config.apiToken}")
      }
      val requestBody = body?.toString()?.toRequestBody(jsonMediaType)
      when (method) {
        "GET" -> builder.get()
        "POST" -> builder.post(requestBody ?: "{}".toRequestBody(jsonMediaType))
        "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(jsonMediaType))
        "DELETE" -> builder.delete(requestBody)
        else -> builder.method(method, requestBody)
      }
      httpClient.newCall(builder.build()).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          val msg = try {
            JSONObject(raw).optString("error").takeIf { it.isNotBlank() }
          } catch (_: Exception) {
            null
          } ?: "Bridge error (${response.code})"
          throw IllegalStateException(msg)
        }
        if (raw.isBlank()) JSONObject() else JSONObject(raw)
      }
    }
  }

  private fun parseEvent(raw: String): BridgeEvent? = try {
    val root = JSONObject(raw)
    when (root.optString("type")) {
      "status" -> BridgeEvent.StatusChanged(parseStatus(root.getJSONObject("data")))
      "chats_synced" -> {
        val arr = root.optJSONArray("data") ?: JSONArray()
        val list = buildList {
          for (i in 0 until arr.length()) add(parseChat(arr.getJSONObject(i)))
        }
        BridgeEvent.ChatsSynced(list)
      }
      "chat_update" -> BridgeEvent.ChatUpdated(parseChat(root.getJSONObject("data")))
      "chat_delete" -> BridgeEvent.ChatDeleted(root.getJSONObject("data").optString("jid"))
      "message" -> BridgeEvent.MessageReceived(parseMessage(root.getJSONObject("data")))
      "message_update" -> BridgeEvent.MessageUpdated(parseMessage(root.getJSONObject("data")))
      "message_delete" -> {
        val data = root.getJSONObject("data")
        BridgeEvent.MessageDeleted(data.optString("jid"), data.optString("id"))
      }
      "status_item" -> BridgeEvent.StatusItem(parseStatusItem(root.getJSONObject("data")))
      "status_delete" -> {
        val data = root.getJSONObject("data")
        BridgeEvent.StatusDeleted(data.optString("id"))
      }
      "status_viewed" -> {
        val data = root.getJSONObject("data")
        BridgeEvent.StatusViewed(data.optString("id"), data.optString("senderJid"))
      }
      "channel_update" -> BridgeEvent.ChannelUpdated(parseChannel(root.getJSONObject("data")))
      "call" -> BridgeEvent.CallLogged(parseCall(root.getJSONObject("data")))
      "sticker_added" -> BridgeEvent.StickerAdded(parseSticker(root.getJSONObject("data")))
      "typing" -> {
        val data = root.getJSONObject("data")
        BridgeEvent.TypingChanged(data.optString("jid"), data.optBoolean("typing"))
      }
      "presence" -> {
        val data = root.getJSONObject("data")
        BridgeEvent.PresenceChanged(
          jid = data.optString("jid"),
          typing = data.optBoolean("typing"),
          online = data.optBoolean("online"),
          lastSeen = data.optLong("lastSeen", 0L),
        )
      }
      else -> null
    }
  } catch (_: Exception) {
    null
  }

  private fun parseStatus(json: JSONObject): BridgeSessionStatus {
    val state = when (json.optString("state")) {
      "connecting" -> BridgeConnectionState.CONNECTING
      "qr" -> BridgeConnectionState.QR
      "pairing_code" -> BridgeConnectionState.PAIRING_CODE
      "connected" -> BridgeConnectionState.CONNECTED
      else -> BridgeConnectionState.DISCONNECTED
    }
    val userJson = json.optJSONObject("user")
    val user = userJson?.let {
      BridgeLinkedUser(
        id = it.optString("id"),
        name = it.optString("name"),
        phone = it.optString("phone"),
      )
    }
    return BridgeSessionStatus(
      state = state,
      qrRaw = json.optString("qrRaw"),
      qrDataUrl = json.optString("qrDataUrl"),
      pairingCode = json.optString("pairingCode"),
      lastError = json.optString("lastError"),
      user = user,
      chatsCount = json.optInt("chatsCount"),
      statusesCount = json.optInt("statusesCount"),
      channelsCount = json.optInt("channelsCount"),
      callsCount = json.optInt("callsCount"),
      contactsCount = json.optInt("contactsCount"),
      stickersCount = json.optInt("stickersCount"),
    )
  }

  private fun parseChat(json: JSONObject): WaChat = WaChat(
    jid = json.optString("jid"),
    name = json.optString("name").ifBlank { json.optString("phone", "Contact") },
    phone = json.optString("phone"),
    isGroup = json.optBoolean("isGroup"),
    unreadCount = json.optInt("unreadCount"),
    lastMessage = json.optString("lastMessage"),
    lastSenderName = json.optString("lastSenderName"),
    lastFromMe = json.optBoolean("lastFromMe"),
    lastMessageAt = json.optLong("lastMessageAt"),
    pinned = json.optBoolean("pinned"),
    archived = json.optBoolean("archived"),
    muted = json.optBoolean("muted"),
    typing = json.optBoolean("typing"),
    avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
    lastMessageStatus = json.optString("lastMessageStatus", "sent").ifBlank { "sent" },
    online = json.optBoolean("online", false),
    lastSeen = json.optLong("lastSeen", 0L),
  )

  private fun parseMessage(json: JSONObject): WaMessage {
    val reactionsObj = json.optJSONObject("reactions")
    val reactions = buildMap {
      if (reactionsObj != null) {
        val keys = reactionsObj.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val v = reactionsObj.optString(k)
          if (v.isNotBlank()) put(k, v)
        }
      }
    }
    return WaMessage(
      id = json.optString("id"),
      jid = json.optString("jid"),
      fromMe = json.optBoolean("fromMe"),
      senderId = json.optString("senderId"),
      senderName = json.optString("senderName"),
      text = json.optString("text"),
      mediaType = json.optString("mediaType", "text"),
      mediaUrl = json.optString("mediaUrl").takeIf { it.isNotBlank() && it != "null" },
      mimeType = json.optString("mimeType").takeIf { it.isNotBlank() && it != "null" },
      fileName = json.optString("fileName").takeIf { it.isNotBlank() && it != "null" },
      durationSeconds = json.optInt("durationSeconds", 0),
      width = json.optInt("width", 0),
      height = json.optInt("height", 0),
      mediaDownloaded = json.optBoolean("mediaDownloaded", true),
      mediaSize = json.optLong("mediaSize", 0L),
      starred = json.optBoolean("starred", false),
      timestamp = json.optLong("timestamp"),
      status = json.optString("status", "sent"),
      replyToId = json.optString("replyToId").takeIf { it.isNotBlank() && it != "null" },
      replyToText = json.optString("replyToText").takeIf { it.isNotBlank() && it != "null" },
      replyToSender = json.optString("replyToSender").takeIf { it.isNotBlank() && it != "null" },
      reactions = reactions,
      hasHd = json.optBoolean("hasHd", false),
      hdMediaId = json.optString("hdMediaId").takeIf { it.isNotBlank() && it != "null" },
      hdMediaUrl = json.optString("hdMediaUrl").takeIf { it.isNotBlank() && it != "null" },
      hdMediaSize = json.optLong("hdMediaSize", 0L),
      hdMediaDownloaded = json.optBoolean("hdMediaDownloaded", false),
      isViewOnce = json.optBoolean("isViewOnce", false),
      viewOnceOpened = json.optBoolean("viewOnceOpened", false),
      isEncryptedNotice = json.optBoolean("isEncryptedNotice", false),
      noticeKind = json.optString("noticeKind").takeIf { it.isNotBlank() && it != "null" },
      mentionedJids = buildList {
        val arr = json.optJSONArray("mentionedJids")
        if (arr != null) {
          for (i in 0 until arr.length()) {
            val v = arr.optString(i)
            if (v.isNotBlank()) add(v)
          }
        }
      },
      mentionsMe = json.optBoolean("mentionsMe", false),
      mentionsAll = json.optBoolean("mentionsAll", false),
      senderAvatarUrl = json.optString("senderAvatarUrl").takeIf { it.isNotBlank() && it != "null" },
      channelAvatarUrl = json.optString("channelAvatarUrl").takeIf { it.isNotBlank() && it != "null" },
    )
  }

  private fun parseStatusItem(json: JSONObject): WaStatus = WaStatus(
    id = json.optString("id"),
    senderJid = json.optString("senderJid"),
    senderName = json.optString("senderName").ifBlank { "Contact" },
    text = json.optString("text"),
    mediaType = json.optString("mediaType", "text"),
    mediaUrl = json.optString("mediaUrl").takeIf { it.isNotBlank() && it != "null" },
    avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
    backgroundColor = json.optString("backgroundColor", "#006874"),
    font = json.optInt("font", 1),
    durationSeconds = json.optInt("durationSeconds", 0),
    width = json.optInt("width", 0),
    height = json.optInt("height", 0),
    mediaDownloaded = json.optBoolean("mediaDownloaded", true),
    mediaSize = json.optLong("mediaSize", 0L),
    viewed = json.optBoolean("viewed", false),
    timestamp = json.optLong("timestamp"),
    fromMe = json.optBoolean("fromMe"),
    likedByMe = json.optBoolean("likedByMe", false),
    muted = json.optBoolean("muted", false),
    isCustomAudience = json.optBoolean("isCustomAudience", false),
    audienceName = json.optString("audienceName").takeIf { it.isNotBlank() && it != "null" },
    audienceEmoji = json.optString("audienceEmoji").takeIf { it.isNotBlank() && it != "null" },
    musicTitle = json.optString("musicTitle").takeIf { it.isNotBlank() && it != "null" },
    musicArtist = json.optString("musicArtist").takeIf { it.isNotBlank() && it != "null" },
    musicArtworkUrl = json.optString("musicArtworkUrl").takeIf { it.isNotBlank() && it != "null" },
    musicAudioUrl = json.optString("musicAudioUrl").takeIf { it.isNotBlank() && it != "null" },
    musicDurationSeconds = json.optInt("musicDurationSeconds", 0),
  )

  private fun parseChannel(json: JSONObject): WaChannel = WaChannel(
    jid = json.optString("jid"),
    name = json.optString("name").ifBlank { json.optString("jid").substringBefore("@") },
    description = json.optString("description"),
    subscribers = json.optLong("subscribers"),
    following = json.optBoolean("following", true),
    lastPost = json.optString("lastPost"),
    lastPostAt = json.optLong("lastPostAt"),
    avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
    role = json.optString("role", "SUBSCRIBER"),
    isAdmin = json.optBoolean("isAdmin", false),
    muted = json.optBoolean("muted", false),
  )

  private fun parseCall(json: JSONObject): WaCallLog = WaCallLog(
    id = json.optString("id"),
    jid = json.optString("jid"),
    name = json.optString("name").ifBlank { json.optString("phone", "Unknown") },
    phone = json.optString("phone"),
    isVideo = json.optBoolean("isVideo"),
    direction = json.optString("direction", "incoming"),
    status = json.optString("status", "missed"),
    timestamp = json.optLong("timestamp"),
    isGroup = json.optBoolean("isGroup"),
    avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
  )

  private fun parseContact(json: JSONObject): WaContact = WaContact(
    jid = json.optString("jid"),
    phone = json.optString("phone"),
    name = json.optString("name").ifBlank { json.optString("phone", "Contact") },
    saved = json.optBoolean("saved", false),
    avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
  )

  private fun parseSticker(json: JSONObject): WaSticker = WaSticker(
    id = json.optString("id"),
    url = json.optString("url"),
    mimeType = json.optString("mimetype", "image/webp"),
    timestamp = json.optLong("timestamp"),
    fromMe = json.optBoolean("fromMe"),
  )

  private fun parseContactInfo(json: JSONObject): WaContactInfo {
    val mediaArr = json.optJSONArray("sharedMedia") ?: JSONArray()
    val sharedMedia = buildList {
      for (i in 0 until mediaArr.length()) {
        val obj = mediaArr.getJSONObject(i)
        add(
          WaSharedMedia(
            id = obj.optString("id"),
            mediaType = obj.optString("mediaType", "image"),
            mediaUrl = obj.optString("mediaUrl").takeIf { it.isNotBlank() && it != "null" },
            text = obj.optString("text"),
            timestamp = obj.optLong("timestamp"),
          )
        )
      }
    }
    val groupsArr = json.optJSONArray("commonGroups") ?: JSONArray()
    val commonGroups = buildList {
      for (i in 0 until groupsArr.length()) {
        val obj = groupsArr.getJSONObject(i)
        add(
          WaCommonGroup(
            jid = obj.optString("jid"),
            name = obj.optString("name").ifBlank { "WhatsApp Group" },
            avatarUrl = obj.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
          )
        )
      }
    }
    return WaContactInfo(
      jid = json.optString("jid"),
      name = json.optString("name").ifBlank { json.optString("phone", "Contact") },
      phone = json.optString("phone"),
      about = json.optString("about"),
      aboutUpdatedAt = json.optLong("aboutUpdatedAt", 0L),
      avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
      isGroup = json.optBoolean("isGroup"),
      isChannel = json.optBoolean("isChannel"),
      isBusiness = json.optBoolean("isBusiness", false),
      businessCategory = json.optString("businessCategory"),
      businessDescription = json.optString("businessDescription"),
      businessWebsite = json.optString("businessWebsite"),
      businessEmail = json.optString("businessEmail"),
      businessAddress = json.optString("businessAddress"),
      groupParticipantsCount = json.optInt("groupParticipantsCount", 0),
      channelSubscribers = json.optLong("channelSubscribers", 0L),
      channelIsAdmin = json.optBoolean("channelIsAdmin", false),
      channelFollowing = json.optBoolean("channelFollowing", true),
      online = json.optBoolean("online", false),
      lastSeen = json.optLong("lastSeen", 0L),
      isBlocked = json.optBoolean("isBlocked", false),
      pinned = json.optBoolean("pinned", false),
      muted = json.optBoolean("muted", false),
      archived = json.optBoolean("archived", false),
      mediaCount = json.optInt("mediaCount", sharedMedia.size),
      sharedMedia = sharedMedia,
      commonGroups = commonGroups,
    )
  }

  private fun encodeSegment(value: String): String = URLEncoder.encode(value, "UTF-8")
}
