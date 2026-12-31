package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bridge.BridgeClient
import com.example.bridge.BridgeConfig
import com.example.bridge.BridgeConnectionState
import com.example.bridge.BridgeEvent
import com.example.bridge.BridgeSessionStatus
import com.example.bridge.WaCallLog
import com.example.bridge.WaChannel
import com.example.bridge.WaChat
import com.example.bridge.WaContact
import com.example.bridge.WaContactInfo
import com.example.bridge.WaChannelPreview
import com.example.bridge.WaLinkPreview
import com.example.bridge.WaMessage
import com.example.bridge.WaStatus
import com.example.bridge.WaStatusGroup
import com.example.bridge.WaSticker
import com.example.bridge.PhoneContactsHelper
import com.example.data.AppConfig
import com.example.data.CallFilter
import com.example.data.ChatFilter
import com.example.data.ChatPreferences
import com.example.data.ChitChatRepository
import com.example.data.ConversationFlag
import com.example.data.UserDirectory
import com.example.data.UserPreferences
import com.example.data.UserPrivate
import com.example.notifications.ActiveChatTracker
import com.example.notifications.BridgeForegroundService
import com.example.notifications.ChatNotificationManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(
  private val repository: ChitChatRepository,
  private val bridgeClient: BridgeClient,
  private val preferences: UserPreferences,
  private val appContext: Context,
  val currentUserId: String,
) : ViewModel() {

  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val _actionNotice = MutableStateFlow<String?>(null)
  val actionNotice: StateFlow<String?> = _actionNotice.asStateFlow()

  private val _chatSearchQuery = MutableStateFlow("")
  val chatSearchQuery: StateFlow<String> = _chatSearchQuery.asStateFlow()

  private val _chatFilter = MutableStateFlow(ChatFilter.ALL)
  val chatFilter: StateFlow<ChatFilter> = _chatFilter.asStateFlow()

  private val _callFilter = MutableStateFlow(CallFilter.ALL)
  val callFilter: StateFlow<CallFilter> = _callFilter.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val _isPostingStatus = MutableStateFlow(false)
  val isPostingStatus: StateFlow<Boolean> = _isPostingStatus.asStateFlow()

  private val _bridgeStatus = MutableStateFlow(BridgeSessionStatus())
  val bridgeStatus: StateFlow<BridgeSessionStatus> = _bridgeStatus.asStateFlow()

  private val _waChats = MutableStateFlow<List<WaChat>>(emptyList())
  val waChats: StateFlow<List<WaChat>> = _waChats.asStateFlow()

  private val _chatsLoaded = MutableStateFlow(false)
  val chatsLoaded: StateFlow<Boolean> = _chatsLoaded.asStateFlow()

  private val _activeChatJid = MutableStateFlow<String?>(null)
  val activeChatJid: StateFlow<String?> = _activeChatJid.asStateFlow()

  private val _messagesByJid = MutableStateFlow<Map<String, List<WaMessage>>>(emptyMap())
  private val _messagesLoading = MutableStateFlow(false)
  val messagesLoading: StateFlow<Boolean> = _messagesLoading.asStateFlow()

  private val _waStatuses = MutableStateFlow<List<WaStatus>>(emptyList())
  val waStatuses: StateFlow<List<WaStatus>> = _waStatuses.asStateFlow()

  private val _waChannels = MutableStateFlow<List<WaChannel>>(emptyList())
  val waChannels: StateFlow<List<WaChannel>> = _waChannels.asStateFlow()

  private val _waCalls = MutableStateFlow<List<WaCallLog>>(emptyList())
  val waCalls: StateFlow<List<WaCallLog>> = _waCalls.asStateFlow()

  private val _waContacts = MutableStateFlow<List<WaContact>>(emptyList())
  val waContacts: StateFlow<List<WaContact>> = _waContacts.asStateFlow()

  private val _waStickers = MutableStateFlow<List<WaSticker>>(emptyList())
  val waStickers: StateFlow<List<WaSticker>> = _waStickers.asStateFlow()

  private val _contactInfo = MutableStateFlow<WaContactInfo?>(null)
  val contactInfo: StateFlow<WaContactInfo?> = _contactInfo.asStateFlow()

  private val _contactInfoLoading = MutableStateFlow(false)
  val contactInfoLoading: StateFlow<Boolean> = _contactInfoLoading.asStateFlow()

  private val _downloadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
  val downloadingMediaIds: StateFlow<Set<String>> = _downloadingMediaIds.asStateFlow()

  private data class PendingSendPayload(
    val jid: String,
    val text: String,
    val mediaType: String,
    val base64: String? = null,
    val stickerId: String? = null,
    val mimeType: String? = null,
    val fileName: String? = null,
    val ptt: Boolean = false,
    val replyToId: String? = null,
    val durationSeconds: Int = 0,
  )

  private val pendingPayloads = mutableMapOf<String, PendingSendPayload>()
  private val typingClearJobs = mutableMapOf<String, Job>()

  private var wsJob: Job? = null
  private var pollJob: Job? = null
  private var typingJob: Job? = null

  val chatPreferences: StateFlow<ChatPreferences> = preferences.chatPreferences
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatPreferences())

  val bridgeConfig: StateFlow<BridgeConfig> = preferences.bridgeConfig
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), BridgeConfig())

  val localKeyFingerprint: String = repository.localKeyFingerprint(currentUserId)

  val ownDirectory: StateFlow<UserDirectory?> = repository.observeOwnDirectory(currentUserId)
    .catch { error -> if (isPureCancellation(error)) throw error else emit(null) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val ownPrivate: StateFlow<UserPrivate?> = repository.observeOwnPrivate(currentUserId)
    .catch { error -> if (isPureCancellation(error)) throw error else emit(null) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val appConfig: StateFlow<AppConfig?> = repository.observeAppConfig(currentUserId)
    .catch { error -> if (isPureCancellation(error)) throw error else emit(null) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val filteredChats: StateFlow<List<WaChat>> = combine(
    _waChats,
    _chatFilter,
    _chatSearchQuery,
  ) { list, filter, query ->
    val needle = query.trim().lowercase()
    list.filter { chat ->
      val matchesFilter = when (filter) {
        ChatFilter.ALL -> !chat.archived
        ChatFilter.UNREAD -> !chat.archived && chat.unreadCount > 0
        ChatFilter.PINNED -> !chat.archived && chat.pinned
        ChatFilter.ARCHIVED -> chat.archived
      }
      val matchesQuery = needle.isEmpty() ||
        chat.name.lowercase().contains(needle) ||
        chat.phone.contains(needle) ||
        chat.lastMessage.lowercase().contains(needle)
      matchesFilter && matchesQuery
    }.sortedWith(
      compareByDescending<WaChat> { it.pinned }
        .thenByDescending { it.lastMessageAt }
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  val activeChat: StateFlow<WaChat?> = combine(_waChats, _activeChatJid) { list, jid ->
    if (jid.isNullOrBlank()) null else list.firstOrNull { it.jid == jid }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val activeMessages: StateFlow<List<WaMessage>> = combine(_messagesByJid, _activeChatJid) { map, jid ->
    if (jid.isNullOrBlank()) emptyList() else map[jid].orEmpty()
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  val filteredCalls: StateFlow<List<WaCallLog>> = combine(_waCalls, _callFilter) { list, filter ->
    when (filter) {
      CallFilter.ALL -> list
      CallFilter.MISSED -> list.filter { it.status.equals("missed", ignoreCase = true) || it.status.equals("reject", ignoreCase = true) }
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  val statusGroups: StateFlow<List<WaStatusGroup>> = _waStatuses
    .combine(_waChats) { statuses, chats ->
      val chatsByJid = chats.associateBy { it.jid }
      val deduped = mutableListOf<WaStatus>()
      statuses.sortedByDescending { it.timestamp }.forEach { s ->
        val isDup = deduped.any { d ->
          d.senderJid == s.senderJid &&
            d.mediaType == s.mediaType &&
            s.mediaType == "video" &&
            s.durationSeconds > 0 &&
            d.durationSeconds == s.durationSeconds &&
            d.width == s.width &&
            d.height == s.height &&
            kotlin.math.abs(d.timestamp - s.timestamp) < 20_000L
        }
        if (!isDup) deduped.add(s)
      }
      deduped
        .groupBy { if (it.fromMe) "__me__" else it.senderJid }
        .map { (key, items) ->
          val sortedAsc = items.sortedBy { it.timestamp }
          val latest = sortedAsc.last()
          val matchedChat = if (key == "__me__") null else chatsByJid[key]
          WaStatusGroup(
            groupKey = key,
            senderJid = if (key == "__me__") "__me__" else latest.senderJid,
            senderName = if (key == "__me__") "My status" else (matchedChat?.name?.takeIf { it.isNotBlank() } ?: latest.senderName),
            avatarUrl = latest.avatarUrl ?: matchedChat?.avatarUrl,
            fromMe = key == "__me__",
            items = sortedAsc,
            latestTimestamp = latest.timestamp,
          )
        }
        .sortedWith(
          compareByDescending<WaStatusGroup> { it.fromMe }
            .thenByDescending { it.latestTimestamp }
        )
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  val activeStatusByJid: StateFlow<Map<String, WaStatusGroup>> = statusGroups
    .combine(_waChats) { groups, _ ->
      groups.filter { !it.fromMe && it.senderJid.isNotBlank() }.associateBy { it.senderJid }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

  init {
    viewModelScope.launch {
      val user = Firebase.auth.currentUser ?: return@launch
      repository.ensureUserProvisioned(user)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to set up profile." }
      if (chatPreferences.value.showOnlineStatus) {
        repository.setPresence(true)
      }
    }
    viewModelScope.launch {
      combine(preferences.bridgeConfig, preferences.chatPreferences) { cfg, prefs ->
        cfg.isConfigured && prefs.notificationsEnabled
      }
        .distinctUntilChanged()
        .collect { shouldRun ->
          if (shouldRun) {
            BridgeForegroundService.start(appContext)
          } else {
            BridgeForegroundService.stop(appContext)
          }
        }
    }
    viewModelScope.launch {
      preferences.bridgeConfig.collect { cfg ->
        restartBridgeConnection(cfg)
      }
    }
  }

  private fun restartBridgeConnection(config: BridgeConfig) {
    wsJob?.cancel()
    pollJob?.cancel()
    if (!config.isConfigured) {
      _bridgeStatus.value = BridgeSessionStatus(state = BridgeConnectionState.DISCONNECTED)
      _waChats.value = emptyList()
      _waStatuses.value = emptyList()
      _waChannels.value = emptyList()
      _waCalls.value = emptyList()
      _waContacts.value = emptyList()
      _waStickers.value = emptyList()
      _chatsLoaded.value = true
      return
    }
    wsJob = viewModelScope.launch {
      refreshBridgeAll(config, silent = true)
      while (true) {
        bridgeClient.observeEvents(config).collect { event ->
          handleBridgeEvent(event)
        }
        delay(4000L)
      }
    }
    pollJob = viewModelScope.launch {
      while (true) {
        delay(12_000L)
        if (_bridgeStatus.value.state == BridgeConnectionState.CONNECTING ||
          _bridgeStatus.value.state == BridgeConnectionState.QR ||
          _bridgeStatus.value.state == BridgeConnectionState.PAIRING_CODE
        ) {
          bridgeClient.getStatus(config).onSuccess { _bridgeStatus.value = it }
        }
      }
    }
  }

  private fun handleBridgeEvent(event: BridgeEvent) {
    when (event) {
      is BridgeEvent.StatusChanged -> {
        val prevState = _bridgeStatus.value.state
        _bridgeStatus.value = event.status
        if (event.status.state == BridgeConnectionState.CONNECTED && prevState != BridgeConnectionState.CONNECTED) {
          viewModelScope.launch {
            refreshBridgeAll(bridgeConfig.value, silent = true)
            flushPendingMessages(bridgeConfig.value)
          }
        }
      }
      is BridgeEvent.ChatsSynced -> {
        val viewing = _activeChatJid.value
        _waChats.value = event.chats.map {
          if (viewing != null && it.jid == viewing && it.unreadCount > 0) it.copy(unreadCount = 0) else it
        }
        _chatsLoaded.value = true
      }
      is BridgeEvent.ChatUpdated -> {
        val viewing = _activeChatJid.value
        val updated = if (viewing != null && event.chat.jid == viewing && event.chat.unreadCount > 0) {
          event.chat.copy(unreadCount = 0)
        } else {
          event.chat
        }
        val current = _waChats.value.toMutableList()
        val idx = current.indexOfFirst { it.jid == updated.jid }
        if (idx >= 0) current[idx] = updated else current.add(updated)
        _waChats.value = current
      }
      is BridgeEvent.MessageReceived -> {
        val msg = event.message
        val map = _messagesByJid.value.toMutableMap()
        val existing = map[msg.jid].orEmpty().toMutableList()
        if (existing.none { it.id == msg.id }) {
          existing.add(msg)
          existing.sortBy { it.timestamp }
          map[msg.jid] = existing.distinctBy { it.id }
          _messagesByJid.value = map
        }
        val prefs = chatPreferences.value
        val chat = _waChats.value.firstOrNull { it.jid == msg.jid }
        val isMuted = chat?.muted == true
        val isViewing = _activeChatJid.value == msg.jid
        if (!msg.fromMe) {
          updateChatTyping(msg.jid, false)
        }
        if (isViewing && !msg.fromMe) {
          _waChats.value = _waChats.value.map {
            if (it.jid == msg.jid && it.unreadCount > 0) it.copy(unreadCount = 0) else it
          }
          val cfg = bridgeConfig.value
          if (cfg.isConfigured && !msg.jid.endsWith("@newsletter")) {
            viewModelScope.launch { bridgeClient.markChatRead(cfg, msg.jid) }
          }
        }
        if (!msg.fromMe && !isViewing && !isMuted && prefs.notificationsEnabled &&
          ActiveChatTracker.shouldNotifyMessage(msg.jid, msg.id)
        ) {
          val isGroup = msg.jid.endsWith("@g.us")
          val isChannel = msg.jid.endsWith("@newsletter")
          val matchedChannel = if (isChannel) _waChannels.value.firstOrNull { it.jid == msg.jid } else null
          ChatNotificationManager.showMessageNotification(
            context = appContext,
            conversationId = msg.jid,
            peerUid = msg.jid,
            peerName = chat?.name ?: matchedChannel?.name ?: msg.senderName,
            senderName = msg.senderName,
            messageText = if (msg.isViewOnce) "Photo" else msg.text,
            showPreview = prefs.showNotificationPreview,
            enableDirectReply = prefs.directReplyEnabled && !isChannel,
            vibrate = prefs.vibrateOnMessage,
            timestampMillis = msg.timestamp,
            avatarUrl = resolveMediaUrl(chat?.avatarUrl ?: matchedChannel?.avatarUrl),
            isGroup = isGroup,
            isChannel = isChannel,
            isMuted = isMuted,
            unreadCount = chat?.unreadCount ?: 1,
          )
        } else if (!msg.fromMe) {
          ActiveChatTracker.markMessageSeen(msg.jid, msg.id)
        }
      }
      is BridgeEvent.MessageUpdated -> {
        val msg = event.message
        val map = _messagesByJid.value.toMutableMap()
        val list = map[msg.jid].orEmpty().toMutableList()
        val idx = list.indexOfFirst { it.id == msg.id }
        if (idx >= 0) {
          list[idx] = msg.copy(localKey = list[idx].localKey)
          map[msg.jid] = list
          _messagesByJid.value = map
        }
      }
      is BridgeEvent.MessageDeleted -> {
        val map = _messagesByJid.value.toMutableMap()
        val filtered = map[event.jid].orEmpty().filterNot { it.id == event.messageId }
        map[event.jid] = filtered
        _messagesByJid.value = map
      }
      is BridgeEvent.StatusItem -> {
        val current = _waStatuses.value.toMutableList()
        val idx = current.indexOfFirst { it.id == event.item.id }
        if (idx >= 0) current[idx] = event.item else current.add(0, event.item)
        _waStatuses.value = current.sortedByDescending { it.timestamp }
      }
      is BridgeEvent.StatusDeleted -> {
        _waStatuses.value = _waStatuses.value.filterNot { it.id == event.statusId }
      }
      is BridgeEvent.StatusViewed -> {
        _waStatuses.value = _waStatuses.value.map {
          if (it.id == event.statusId) it.copy(viewed = true) else it
        }
        viewModelScope.launch { preferences.markStatusViewed(event.statusId) }
      }
      is BridgeEvent.ChannelUpdated -> {
        val current = _waChannels.value.toMutableList()
        val idx = current.indexOfFirst { it.jid == event.channel.jid }
        if (idx >= 0) current[idx] = event.channel else current.add(event.channel)
        _waChannels.value = current.sortedByDescending { it.lastPostAt }
      }
      is BridgeEvent.CallLogged -> {
        val current = _waCalls.value.toMutableList()
        val idx = current.indexOfFirst { it.id == event.call.id }
        if (idx >= 0) current[idx] = event.call else current.add(0, event.call)
        _waCalls.value = current.sortedByDescending { it.timestamp }
      }
      is BridgeEvent.StickerAdded -> {
        val current = _waStickers.value.toMutableList()
        if (current.none { it.id == event.sticker.id }) {
          current.add(0, event.sticker)
          _waStickers.value = current
        }
      }
      is BridgeEvent.TypingChanged -> {
        updateChatTyping(event.jid, event.typing)
      }
      is BridgeEvent.PresenceChanged -> {
        _waChats.value = _waChats.value.map { chat ->
          if (chat.jid == event.jid) {
            chat.copy(
              typing = event.typing,
              online = event.online,
              lastSeen = if (event.lastSeen > 0L) event.lastSeen else chat.lastSeen,
            )
          } else {
            chat
          }
        }
        scheduleTypingAutoClear(event.jid, event.typing)
        val info = _contactInfo.value
        if (info != null && info.jid == event.jid) {
          _contactInfo.value = info.copy(
            online = event.online,
            lastSeen = if (event.lastSeen > 0L) event.lastSeen else info.lastSeen,
          )
        }
      }
    }
  }

  private fun updateChatTyping(jid: String, typing: Boolean) {
    _waChats.value = _waChats.value.map { chat ->
      if (chat.jid == jid) chat.copy(typing = typing) else chat
    }
    scheduleTypingAutoClear(jid, typing)
  }

  private fun scheduleTypingAutoClear(jid: String, typing: Boolean) {
    typingClearJobs.remove(jid)?.cancel()
    if (typing) {
      typingClearJobs[jid] = viewModelScope.launch {
        delay(4500L)
        _waChats.value = _waChats.value.map { chat ->
          if (chat.jid == jid && chat.typing) chat.copy(typing = false) else chat
        }
        typingClearJobs.remove(jid)
      }
    }
  }

  fun saveBridgeConfig(serverUrl: String, apiToken: String, onDone: () -> Unit = {}) {
    val cleanUrl = serverUrl.trim().trimEnd('/')
    if (!cleanUrl.startsWith("https://", ignoreCase = true) &&
      !cleanUrl.startsWith("http://", ignoreCase = true)
    ) {
      _actionError.value = "Server URL must start with https:// or http://"
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      preferences.saveBridgeConfig(cleanUrl, apiToken)
      val cfg = BridgeConfig(cleanUrl, apiToken.trim())
      bridgeClient.getStatus(cfg)
        .onSuccess { status ->
          _bridgeStatus.value = status
          _actionNotice.value = "Bridge connected"
          refreshBridgeAll(cfg, silent = true)
          onDone()
        }
        .onFailure {
          _actionError.value = it.localizedMessage ?: "Could not reach bridge server."
        }
      _isBusy.value = false
    }
  }

  fun startQrPairing() {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Save your bridge server URL first."
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      bridgeClient.startQrPairing(cfg)
        .onSuccess { _bridgeStatus.value = it }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to start QR pairing." }
      _isBusy.value = false
    }
  }

  fun requestPairingCode(phoneNumber: String) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Save your bridge server URL first."
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      bridgeClient.requestPairingCode(cfg, phoneNumber)
        .onSuccess {
          _bridgeStatus.value = it
          _actionNotice.value = "Enter this code in WhatsApp Linked Devices"
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to get pairing code." }
      _isBusy.value = false
    }
  }

  fun unlinkWhatsAppDevice() {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      _isBusy.value = true
      bridgeClient.logoutSession(cfg)
        .onSuccess {
          _bridgeStatus.value = BridgeSessionStatus(state = BridgeConnectionState.DISCONNECTED)
          _waChats.value = emptyList()
          _waStatuses.value = emptyList()
          _waChannels.value = emptyList()
          _waCalls.value = emptyList()
          _waContacts.value = emptyList()
          _waStickers.value = emptyList()
          _messagesByJid.value = emptyMap()
          _actionNotice.value = "Device unlinked"
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to unlink device." }
      _isBusy.value = false
    }
  }

  fun syncAllNow() {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Link a WhatsApp bridge server first."
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      refreshBridgeAll(cfg, silent = false)
      _isBusy.value = false
    }
  }

  private suspend fun refreshBridgeAll(config: BridgeConfig, silent: Boolean) {
    bridgeClient.getStatus(config)
      .onSuccess { _bridgeStatus.value = it }
      .onFailure { if (!silent) _actionError.value = it.localizedMessage ?: "Bridge unreachable." }
    bridgeClient.fetchChats(config)
      .onSuccess {
        _waChats.value = it
        _chatsLoaded.value = true
      }
      .onFailure { _chatsLoaded.value = true }
    bridgeClient.fetchStatuses(config).onSuccess { _waStatuses.value = it }
    bridgeClient.fetchChannels(config).onSuccess { _waChannels.value = it }
    bridgeClient.fetchCalls(config).onSuccess { _waCalls.value = it }
    bridgeClient.fetchContacts(config).onSuccess { _waContacts.value = it }
    bridgeClient.fetchStickers(config).onSuccess { _waStickers.value = it }
  }

  fun resolveMediaUrl(rawPath: String?): String? = bridgeConfig.value.resolveMediaUrl(rawPath)

  fun syncPhonebookContacts() {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      _isBusy.value = true
      val saved = PhoneContactsHelper.readSavedContacts(appContext)
      if (saved.isNotEmpty()) {
        bridgeClient.syncPhonebookContacts(cfg, saved)
          .onSuccess { count ->
            _actionNotice.value = "Synced $count contacts"
            refreshBridgeAll(cfg, silent = true)
          }
          .onFailure { _actionError.value = it.localizedMessage ?: "Failed to sync contacts." }
      } else {
        bridgeClient.fetchContacts(cfg).onSuccess { _waContacts.value = it }
      }
      _isBusy.value = false
    }
  }

  fun startChatWithPhone(phoneNumber: String, displayName: String? = null, onReady: (String) -> Unit) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Link a WhatsApp bridge server first."
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      bridgeClient.startChatByPhone(cfg, phoneNumber, displayName)
        .onSuccess { chat ->
          val current = _waChats.value.toMutableList()
          val idx = current.indexOfFirst { it.jid == chat.jid }
          if (idx >= 0) current[idx] = chat else current.add(0, chat)
          _waChats.value = current
          selectChat(chat.jid)
          onReady(chat.jid)
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Invalid phone number." }
      _isBusy.value = false
    }
  }

  fun clearActiveChatIfMatches(jid: String) {
    if (_activeChatJid.value == jid) {
      selectChat(null)
    }
  }

  fun selectChat(jid: String?) {
    val prev = _activeChatJid.value
    val cfg = bridgeConfig.value
    if (prev != null && prev != jid && cfg.isConfigured) {
      viewModelScope.launch { bridgeClient.sendTyping(cfg, prev, false) }
    }
    _activeChatJid.value = jid
    ActiveChatTracker.activeChatJid = jid
    if (!jid.isNullOrBlank() && cfg.isConfigured) {
      ChatNotificationManager.cancelConversation(appContext, jid)
      viewModelScope.launch {
        _messagesLoading.value = true
        if (jid.endsWith("@newsletter")) {
          bridgeClient.fetchChannelMessages(cfg, jid)
            .onSuccess { (channel, list, errorMsg) ->
              if (channel != null) handleBridgeEvent(BridgeEvent.ChannelUpdated(channel))
              val map = _messagesByJid.value.toMutableMap()
              map[jid] = list
              _messagesByJid.value = map
              if (list.isEmpty() && errorMsg.isNotBlank()) {
                _actionError.value = "Channel sync: $errorMsg"
              }
            }
            .onFailure {
              _actionError.value = it.localizedMessage ?: "Failed to sync channel messages."
            }
        } else {
          bridgeClient.fetchMessages(cfg, jid).onSuccess { list ->
            val map = _messagesByJid.value.toMutableMap()
            map[jid] = list
            _messagesByJid.value = map
          }
          if (chatPreferences.value.readReceipts) {
            bridgeClient.markChatRead(cfg, jid)
          }
          if (!jid.endsWith("@g.us")) {
            bridgeClient.subscribePresence(cfg, jid).onSuccess { (online, lastSeen) ->
              _waChats.value = _waChats.value.map {
                if (it.jid == jid) {
                  it.copy(
                    online = online,
                    lastSeen = if (lastSeen > 0L) lastSeen else it.lastSeen,
                  )
                } else {
                  it
                }
              }
            }
          }
          _waChats.value = _waChats.value.map { if (it.jid == jid) it.copy(unreadCount = 0) else it }
        }
        _messagesLoading.value = false
      }
    }
  }

  fun onComposerTyping(jid: String, hasText: Boolean) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    typingJob?.cancel()
    if (!hasText) {
      viewModelScope.launch { bridgeClient.sendTyping(cfg, jid, false) }
      return
    }
    typingJob = viewModelScope.launch {
      bridgeClient.sendTyping(cfg, jid, true)
      delay(2500L)
      bridgeClient.sendTyping(cfg, jid, false)
    }
  }

  private fun replacePendingMessage(jid: String, tempId: String, serverMsg: WaMessage?) {
    val map = _messagesByJid.value.toMutableMap()
    val list = map[jid].orEmpty().toMutableList()
    val pendingIdx = list.indexOfFirst { it.id == tempId }
    val stableKey = if (pendingIdx >= 0) list[pendingIdx].localKey.ifBlank { tempId } else tempId
    if (serverMsg != null) {
      val existingServerIdx = list.indexOfFirst { it.id == serverMsg.id }
      if (existingServerIdx >= 0) {
        if (pendingIdx >= 0) list.removeAt(pendingIdx)
        val mergedIdx = list.indexOfFirst { it.id == serverMsg.id }
        if (mergedIdx >= 0) {
          list[mergedIdx] = serverMsg.copy(localKey = list[mergedIdx].localKey.ifBlank { stableKey })
        }
      } else if (pendingIdx >= 0) {
        list[pendingIdx] = serverMsg.copy(localKey = stableKey)
      } else {
        list.add(serverMsg.copy(localKey = stableKey))
      }
    } else if (pendingIdx >= 0) {
      list.removeAt(pendingIdx)
    }
    list.sortBy { it.timestamp }
    map[jid] = list.distinctBy { it.id }
    _messagesByJid.value = map
    pendingPayloads.remove(tempId)
  }

  private fun markPendingMessageFailed(jid: String, tempId: String) {
    val map = _messagesByJid.value.toMutableMap()
    val list = map[jid].orEmpty().map {
      if (it.id == tempId) it.copy(status = "failed") else it
    }
    map[jid] = list
    _messagesByJid.value = map
  }

  private fun insertOptimisticMessage(msg: WaMessage, preview: String) {
    val map = _messagesByJid.value.toMutableMap()
    val list = map[msg.jid].orEmpty().toMutableList()
    list.add(msg)
    list.sortBy { it.timestamp }
    map[msg.jid] = list
    _messagesByJid.value = map
    _waChats.value = _waChats.value.map { chat ->
      if (chat.jid == msg.jid) {
        chat.copy(
          lastMessage = preview,
          lastFromMe = true,
          lastMessageStatus = "pending",
          lastMessageAt = msg.timestamp,
        )
      } else {
        chat
      }
    }
  }

  fun sendMessage(jid: String, text: String, replyTo: WaMessage? = null) {
    val cfg = bridgeConfig.value
    val now = System.currentTimeMillis()
    val tempId = "pending_${now}_${(100..999).random()}"
    val optimistic = WaMessage(
      id = tempId,
      jid = jid,
      fromMe = true,
      senderId = _bridgeStatus.value.user?.id ?: "me",
      senderName = "You",
      text = text,
      mediaType = "text",
      timestamp = now,
      status = "pending",
      replyToId = replyTo?.id,
      replyToText = replyTo?.text,
      replyToSender = replyTo?.let { if (it.fromMe) "You" else it.senderName },
      localKey = tempId,
    )
    pendingPayloads[tempId] = PendingSendPayload(
      jid = jid,
      text = text,
      mediaType = "text",
      replyToId = replyTo?.id,
    )
    insertOptimisticMessage(optimistic, text)
    viewModelScope.launch { preferences.saveDraft(jid, "") }

    if (!cfg.isConfigured || _bridgeStatus.value.state != BridgeConnectionState.CONNECTED) {
      return
    }
    executePendingSend(tempId, cfg)
  }

  fun sendMedia(
    jid: String,
    mediaType: String,
    base64: String? = null,
    stickerId: String? = null,
    mimeType: String? = null,
    caption: String? = null,
    fileName: String? = null,
    ptt: Boolean = false,
    replyTo: WaMessage? = null,
    durationSeconds: Int = 0,
  ) {
    val cfg = bridgeConfig.value
    val now = System.currentTimeMillis()
    val tempId = "pending_${now}_${(100..999).random()}"
    val label = caption?.takeIf { it.isNotBlank() } ?: when (mediaType) {
      "image" -> "Photo"
      "video" -> "Video"
      "sticker" -> "Sticker"
      "voice" -> "Voice note"
      "audio" -> "Audio"
      else -> fileName ?: "Media"
    }
    val optimistic = WaMessage(
      id = tempId,
      jid = jid,
      fromMe = true,
      senderId = _bridgeStatus.value.user?.id ?: "me",
      senderName = "You",
      text = label,
      mediaType = mediaType,
      mimeType = mimeType,
      fileName = fileName,
      durationSeconds = durationSeconds,
      mediaDownloaded = true,
      timestamp = now,
      status = "pending",
      replyToId = replyTo?.id,
      replyToText = replyTo?.text,
      replyToSender = replyTo?.let { if (it.fromMe) "You" else it.senderName },
      localKey = tempId,
    )
    pendingPayloads[tempId] = PendingSendPayload(
      jid = jid,
      text = caption.orEmpty(),
      mediaType = mediaType,
      base64 = base64,
      stickerId = stickerId,
      mimeType = mimeType,
      fileName = fileName,
      ptt = ptt,
      replyToId = replyTo?.id,
      durationSeconds = durationSeconds,
    )
    insertOptimisticMessage(optimistic, label)

    if (!cfg.isConfigured || _bridgeStatus.value.state != BridgeConnectionState.CONNECTED) {
      return
    }
    executePendingSend(tempId, cfg)
  }

  private fun flushPendingMessages(cfg: BridgeConfig) {
    if (!cfg.isConfigured) return
    val ids = pendingPayloads.keys.toList()
    ids.forEach { executePendingSend(it, cfg) }
  }

  fun retryPendingMessage(jid: String, message: WaMessage) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured || _bridgeStatus.value.state != BridgeConnectionState.CONNECTED) {
      _actionError.value = "Bridge is offline."
      return
    }
    val map = _messagesByJid.value.toMutableMap()
    map[jid] = map[jid].orEmpty().map { if (it.id == message.id) it.copy(status = "pending") else it }
    _messagesByJid.value = map
    if (pendingPayloads.containsKey(message.id)) {
      executePendingSend(message.id, cfg)
    } else if (message.mediaType == "text") {
      pendingPayloads[message.id] = PendingSendPayload(
        jid = jid,
        text = message.text,
        mediaType = "text",
        replyToId = message.replyToId,
      )
      executePendingSend(message.id, cfg)
    }
  }

  private fun executePendingSend(tempId: String, cfg: BridgeConfig) {
    val payload = pendingPayloads[tempId] ?: return
    viewModelScope.launch {
      val result = if (payload.mediaType == "text") {
        bridgeClient.sendMessage(cfg, payload.jid, payload.text, payload.replyToId)
      } else {
        bridgeClient.sendMedia(
          config = cfg,
          jid = payload.jid,
          mediaType = payload.mediaType,
          base64 = payload.base64,
          stickerId = payload.stickerId,
          mimeType = payload.mimeType,
          caption = payload.text.ifBlank { null },
          fileName = payload.fileName,
          ptt = payload.ptt,
          replyToId = payload.replyToId,
          durationSeconds = payload.durationSeconds,
        )
      }
      result
        .onSuccess { msg ->
          replacePendingMessage(payload.jid, tempId, msg)
          if (msg != null) {
            _waChats.value = _waChats.value.map { chat ->
              if (chat.jid == payload.jid && chat.lastMessageAt <= msg.timestamp) {
                chat.copy(lastMessageStatus = msg.status, lastMessageAt = msg.timestamp)
              } else {
                chat
              }
            }
          }
        }
        .onFailure {
          markPendingMessageFailed(payload.jid, tempId)
          _actionError.value = it.localizedMessage ?: "Failed to send message."
        }
    }
  }

  fun downloadMessageMedia(message: WaMessage) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    if (message.id in _downloadingMediaIds.value) return
    viewModelScope.launch {
      _downloadingMediaIds.value = _downloadingMediaIds.value + message.id
      bridgeClient.downloadMedia(cfg, message.id, message.jid)
        .onSuccess { size ->
          val map = _messagesByJid.value.toMutableMap()
          map[message.jid] = map[message.jid].orEmpty().map {
            if (it.id == message.id) it.copy(mediaDownloaded = true, mediaSize = if (size > 0L) size else it.mediaSize) else it
          }
          _messagesByJid.value = map
        }
        .onFailure {
          _actionError.value = it.localizedMessage ?: "Failed to download media."
        }
      _downloadingMediaIds.value = _downloadingMediaIds.value - message.id
    }
  }

  fun downloadHdMessageMedia(message: WaMessage) {
    val hdId = message.hdMediaId ?: return
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    if (hdId in _downloadingMediaIds.value) return
    viewModelScope.launch {
      _downloadingMediaIds.value = _downloadingMediaIds.value + hdId
      bridgeClient.downloadMedia(cfg, hdId, message.jid)
        .onSuccess { size ->
          val map = _messagesByJid.value.toMutableMap()
          map[message.jid] = map[message.jid].orEmpty().map {
            if (it.id == message.id) it.copy(hdMediaDownloaded = true, hdMediaSize = if (size > 0L) size else it.hdMediaSize) else it
          }
          _messagesByJid.value = map
        }
        .onFailure {
          _actionError.value = it.localizedMessage ?: "Failed to download HD image."
        }
      _downloadingMediaIds.value = _downloadingMediaIds.value - hdId
    }
  }

  fun downloadStatusMedia(status: WaStatus, onResult: (Boolean) -> Unit = {}) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      onResult(false)
      return
    }
    if (status.id in _downloadingMediaIds.value) return
    viewModelScope.launch {
      _downloadingMediaIds.value = _downloadingMediaIds.value + status.id
      bridgeClient.downloadMedia(cfg, status.id, "status@broadcast")
        .onSuccess { size ->
          _waStatuses.value = _waStatuses.value.map {
            if (it.id == status.id) it.copy(mediaDownloaded = true, mediaSize = if (size > 0L) size else it.mediaSize) else it
          }
          onResult(true)
        }
        .onFailure {
          onResult(false)
        }
      _downloadingMediaIds.value = _downloadingMediaIds.value - status.id
    }
  }

  fun uploadAndSendSticker(jid: String, base64: String, replyTo: WaMessage? = null) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      bridgeClient.uploadSticker(cfg, base64).onSuccess { sticker ->
        if (sticker != null) handleBridgeEvent(BridgeEvent.StickerAdded(sticker))
      }
      sendMedia(
        jid = jid,
        mediaType = "sticker",
        base64 = base64,
        mimeType = "image/webp",
        replyTo = replyTo,
      )
    }
  }

  fun deleteSticker(sticker: WaSticker) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      bridgeClient.deleteSticker(cfg, sticker.id)
        .onSuccess {
          _waStickers.value = _waStickers.value.filterNot { it.id == sticker.id }
          _actionNotice.value = "Sticker removed"
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to remove sticker." }
    }
  }

  fun saveStickerFromMessage(chatId: String, messageId: String) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      _isBusy.value = true
      bridgeClient.saveStickerFromMessage(cfg, chatId, messageId)
        .onSuccess { list ->
          _waStickers.value = list
          _actionNotice.value = "Sticker saved (${list.size} total)"
        }
        .onFailure {
          _actionError.value = it.localizedMessage ?: "Failed to save sticker."
        }
      _isBusy.value = false
    }
  }

  fun syncStickersFromWhatsApp() {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      _isBusy.value = true
      bridgeClient.syncStickers(cfg)
        .onSuccess { result ->
          val list = result.stickers
          _waStickers.value = list
          _actionNotice.value = when {
            result.downloaded > 0 ->
              "Synced ${result.downloaded} starred stickers (${list.size} saved)"
            result.starredFound > 0 && result.rawAvailable == 0 && result.cachedStickersOnDisk == 0 ->
              if (result.refetchRequested > 0) {
                "${result.starredFound} starred found, ${list.size} saved — old metadata missing, refetch requested"
              } else {
                "${result.starredFound} starred found, ${list.size} saved — old metadata unavailable"
              }
            result.starredFound > 0 && result.downloadErrors > 0 ->
              "${result.starredFound} starred found, ${list.size} saved (${result.downloadErrors} failed)"
            result.starredFound > 0 ->
              "${result.starredFound} starred found (${list.size} saved)"
            else ->
              "No starred stickers found (${result.totalStickersInHistory} in chats). Star a sticker message or long-press and tap Save sticker."
          }
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to sync stickers." }
      _isBusy.value = false
    }
  }

  fun loadContactInfo(jid: String) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      if (_contactInfo.value?.jid != jid) {
        _contactInfo.value = null
      }
      _contactInfoLoading.value = true
      bridgeClient.fetchContactInfo(cfg, jid)
        .onSuccess { info ->
          _contactInfo.value = info
          _waChats.value = _waChats.value.map { chat ->
            if (chat.jid == jid) {
              chat.copy(
                online = info.online,
                lastSeen = if (info.lastSeen > 0L) info.lastSeen else chat.lastSeen,
              )
            } else {
              chat
            }
          }
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to load contact info." }
      _contactInfoLoading.value = false
    }
  }

  fun markStatusViewed(statusId: String) {
    viewModelScope.launch {
      preferences.markStatusViewed(statusId)
      _waStatuses.value = _waStatuses.value.map {
        if (it.id == statusId) it.copy(viewed = true) else it
      }
      val cfg = bridgeConfig.value
      if (cfg.isConfigured && _bridgeStatus.value.state == BridgeConnectionState.CONNECTED) {
        bridgeClient.markStatusViewed(cfg, statusId)
      }
    }
  }

  fun deleteStatus(statusId: String, onDone: () -> Unit = {}) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Link a WhatsApp bridge server first."
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      bridgeClient.deleteStatus(cfg, statusId)
        .onSuccess {
          _waStatuses.value = _waStatuses.value.filterNot { it.id == statusId }
          _actionNotice.value = "Status deleted from WhatsApp"
          onDone()
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to delete status." }
      _isBusy.value = false
    }
  }

  fun replyToStatus(status: WaStatus, text: String, onSent: () -> Unit = {}) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Link a WhatsApp bridge server first."
      return
    }
    viewModelScope.launch {
      bridgeClient.replyToStatus(cfg, status.id, clean)
        .onSuccess { msg ->
          if (msg != null) handleBridgeEvent(BridgeEvent.MessageReceived(msg))
          _actionNotice.value = "Reply sent to ${status.senderName}"
          onSent()
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to reply to status." }
    }
  }

  fun toggleStatusLove(status: WaStatus) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Link a WhatsApp bridge server first."
      return
    }
    val nextLiked = !status.likedByMe
    val emoji = if (nextLiked) "❤️" else ""
    _waStatuses.value = _waStatuses.value.map {
      if (it.id == status.id) it.copy(likedByMe = nextLiked) else it
    }
    viewModelScope.launch {
      bridgeClient.reactToStatus(cfg, status.id, emoji)
        .onFailure { err ->
          _waStatuses.value = _waStatuses.value.map {
            if (it.id == status.id) it.copy(likedByMe = status.likedByMe) else it
          }
          _actionError.value = err.localizedMessage ?: "Failed to react to status."
        }
    }
  }

  fun muteStatusSender(senderJid: String, muted: Boolean, onDone: () -> Unit = {}) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Link a WhatsApp bridge server first."
      return
    }
    _waStatuses.value = _waStatuses.value.map {
      if (it.senderJid == senderJid) it.copy(muted = muted) else it
    }
    viewModelScope.launch {
      bridgeClient.muteStatusSender(cfg, senderJid, muted)
        .onSuccess { onDone() }
        .onFailure { err ->
          _waStatuses.value = _waStatuses.value.map {
            if (it.senderJid == senderJid) it.copy(muted = !muted) else it
          }
          _actionError.value = err.localizedMessage ?: "Failed to update status mute."
        }
    }
  }

  fun fetchLinkPreview(url: String, onResult: (WaLinkPreview?) -> Unit) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      onResult(null)
      return
    }
    viewModelScope.launch {
      bridgeClient.fetchLinkPreview(cfg, url)
        .onSuccess { onResult(it) }
        .onFailure { onResult(null) }
    }
  }

  fun fetchChannelPreview(inviteCode: String, onResult: (WaChannelPreview?) -> Unit) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      onResult(null)
      return
    }
    viewModelScope.launch {
      bridgeClient.fetchChannelPreview(cfg, inviteCode)
        .onSuccess { preview ->
          if (preview.jid.isNotBlank() && _waChannels.value.none { it.jid == preview.jid }) {
            _waChannels.value = _waChannels.value + WaChannel(
              jid = preview.jid,
              name = preview.name,
              description = preview.description,
              subscribers = preview.subscribers,
              following = preview.following,
              avatarUrl = preview.avatarUrl,
            )
          }
          onResult(preview)
        }
        .onFailure { onResult(null) }
    }
  }

  fun openViewOncePhoto(
    jid: String,
    messageId: String,
    onResult: (ByteArray?, String?, String?) -> Unit,
  ) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      onResult(null, null, "Bridge server not configured.")
      return
    }
    viewModelScope.launch {
      bridgeClient.openViewOncePhoto(cfg, jid, messageId)
        .onSuccess { res ->
          val bytes = runCatching { android.util.Base64.decode(res.dataBase64, android.util.Base64.DEFAULT) }.getOrNull()
          val map = _messagesByJid.value.toMutableMap()
          map[jid] = map[jid].orEmpty().map {
            if (it.id == messageId) {
              res.message ?: it.copy(viewOnceOpened = true, mediaUrl = null, mediaDownloaded = false)
            } else {
              it
            }
          }
          _messagesByJid.value = map
          if (bytes != null && bytes.isNotEmpty()) {
            onResult(bytes, res.mimeType, null)
          } else {
            onResult(null, null, "Unable to decode photo.")
          }
        }
        .onFailure { err ->
          onResult(null, null, err.localizedMessage ?: "Unable to open view once photo.")
        }
    }
  }

  fun notifyMessage(text: String) {
    _actionNotice.value = text
  }

  fun toggleReaction(jid: String, message: WaMessage, emoji: String) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    val myId = _bridgeStatus.value.user?.id ?: "me"
    val current = message.reactions[myId]
    val next = if (current == emoji) "" else emoji
    viewModelScope.launch {
      bridgeClient.reactToMessage(cfg, jid, message.id, next)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to react." }
    }
  }

  fun deleteMessage(jid: String, messageId: String) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      bridgeClient.deleteMessage(cfg, jid, messageId)
        .onSuccess { handleBridgeEvent(BridgeEvent.MessageDeleted(jid, messageId)) }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to delete message." }
    }
  }

  fun toggleConversationFlag(jid: String, flag: ConversationFlag, enabled: Boolean) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      val result = when (flag) {
        ConversationFlag.PINNED -> bridgeClient.updateChatFlag(cfg, jid, pinned = enabled)
        ConversationFlag.ARCHIVED -> bridgeClient.updateChatFlag(cfg, jid, archived = enabled)
        ConversationFlag.MUTED -> bridgeClient.updateChatFlag(cfg, jid, muted = enabled)
      }
      result
        .onSuccess { updated ->
          if (updated != null) handleBridgeEvent(BridgeEvent.ChatUpdated(updated))
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update chat." }
    }
  }

  fun markChatRead(jid: String) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      bridgeClient.markChatRead(cfg, jid)
        .onSuccess {
          _waChats.value = _waChats.value.map { if (it.jid == jid) it.copy(unreadCount = 0) else it }
        }
    }
  }

  fun postWhatsAppStatus(
    text: String,
    backgroundColorHex: String,
    mediaType: String = "text",
    base64: String? = null,
    mimeType: String? = null,
    font: Int = 1,
    durationSeconds: Int = 0,
    onDone: () -> Unit = {},
  ) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) {
      _actionError.value = "Link a WhatsApp bridge server first."
      return
    }
    viewModelScope.launch {
      _isPostingStatus.value = true
      bridgeClient.postStatus(
        config = cfg,
        text = text,
        backgroundColor = backgroundColorHex,
        mediaType = mediaType,
        base64 = base64,
        mimeType = mimeType,
        font = font,
        durationSeconds = durationSeconds,
      )
        .onSuccess { (status, recipients) ->
          if (status != null) handleBridgeEvent(BridgeEvent.StatusItem(status))
          _actionNotice.value = if (recipients > 0) {
            "Status sent to WhatsApp ($recipients contacts)"
          } else {
            "Status posted to WhatsApp"
          }
          onDone()
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to post status." }
      _isPostingStatus.value = false
    }
  }

  fun toggleChannelFollow(channel: WaChannel) {
    val cfg = bridgeConfig.value
    if (!cfg.isConfigured) return
    viewModelScope.launch {
      bridgeClient.setChannelFollow(cfg, channel.jid, !channel.following)
        .onSuccess {
          handleBridgeEvent(BridgeEvent.ChannelUpdated(channel.copy(following = !channel.following)))
          _actionNotice.value = if (!channel.following) "Following ${channel.name}" else "Unfollowed ${channel.name}"
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update channel." }
    }
  }

  fun setChatSearchQuery(value: String) {
    _chatSearchQuery.value = value
  }

  fun setChatFilter(filter: ChatFilter) {
    _chatFilter.value = filter
  }

  fun setCallFilter(filter: CallFilter) {
    _callFilter.value = filter
  }

  fun draftFor(chatId: String): Flow<String> = preferences.draftFor(chatId)

  fun saveDraft(chatId: String, text: String) {
    viewModelScope.launch { preferences.saveDraft(chatId, text) }
  }

  fun clearError() {
    _actionError.value = null
  }

  fun clearNotice() {
    _actionNotice.value = null
  }

  fun setDynamicColor(enabled: Boolean) {
    viewModelScope.launch { preferences.setDynamicColor(enabled) }
  }

  fun setThemeMode(mode: String) {
    viewModelScope.launch { preferences.setThemeMode(mode) }
  }

  fun setChatWallpaper(wallpaper: String) {
    viewModelScope.launch { preferences.setChatWallpaper(wallpaper) }
  }

  fun setFontSize(size: String) {
    viewModelScope.launch { preferences.setFontSize(size) }
  }

  fun setEnterToSend(enabled: Boolean) {
    viewModelScope.launch { preferences.setEnterToSend(enabled) }
  }

  fun setReadReceipts(enabled: Boolean) {
    viewModelScope.launch { preferences.setReadReceipts(enabled) }
  }

  fun setShowOnlineStatus(enabled: Boolean) {
    viewModelScope.launch {
      preferences.setShowOnlineStatus(enabled)
      repository.setPresence(enabled)
    }
  }

  fun setScreenPrivacy(enabled: Boolean) {
    viewModelScope.launch { preferences.setScreenPrivacy(enabled) }
  }

  fun setNotificationsEnabled(enabled: Boolean) {
    viewModelScope.launch { preferences.setNotificationsEnabled(enabled) }
  }

  fun setDirectReplyEnabled(enabled: Boolean) {
    viewModelScope.launch { preferences.setDirectReplyEnabled(enabled) }
  }

  fun setShowNotificationPreview(enabled: Boolean) {
    viewModelScope.launch { preferences.setShowNotificationPreview(enabled) }
  }

  fun setVibrateOnMessage(enabled: Boolean) {
    viewModelScope.launch { preferences.setVibrateOnMessage(enabled) }
  }

  fun toggleStarredMessage(chatId: String, messageId: String) {
    val starKey = "$chatId:$messageId"
    val targetMsg = _messagesByJid.value[chatId]?.firstOrNull { it.id == messageId }
    val currentlyStarred = (starKey in chatPreferences.value.starredMessageIds) || (targetMsg?.starred == true)
    val nextStar = !currentlyStarred
    viewModelScope.launch {
      preferences.toggleStarredMessage(starKey)
      val map = _messagesByJid.value.toMutableMap()
      map[chatId] = map[chatId].orEmpty().map {
        if (it.id == messageId) it.copy(starred = nextStar) else it
      }
      _messagesByJid.value = map
      val cfg = bridgeConfig.value
      if (cfg.isConfigured && _bridgeStatus.value.state == BridgeConnectionState.CONNECTED) {
        bridgeClient.starMessage(cfg, chatId, messageId, nextStar)
        if (nextStar && targetMsg?.mediaType == "sticker") {
          kotlinx.coroutines.delay(800)
          bridgeClient.fetchStickers(cfg).onSuccess { _waStickers.value = it }
        }
      }
    }
  }

  fun saveProfile(displayName: String, handle: String, statusText: String) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.updateProfile(displayName, handle, statusText)
        .onSuccess { _actionNotice.value = "Profile updated" }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to save profile." }
      _isBusy.value = false
    }
  }

  fun updatePresenceOnLifecycle(online: Boolean) {
    if (chatPreferences.value.showOnlineStatus) {
      viewModelScope.launch { repository.setPresence(online) }
    }
  }

  private fun isPureCancellation(error: Throwable): Boolean {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    return firestoreError == null && error is CancellationException
  }

  private companion object {
    const val STOP_TIMEOUT_MS = 5000L
  }
}
