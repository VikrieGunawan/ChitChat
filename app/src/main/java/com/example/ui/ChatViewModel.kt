package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminMember
import com.example.data.AppConfig
import com.example.data.ChatFilter
import com.example.data.ChatPreferences
import com.example.data.ChitChatRepository
import com.example.data.Conversation
import com.example.data.ConversationFlag
import com.example.data.ConversationListItem
import com.example.data.DecryptedMessage
import com.example.data.UiState
import com.example.data.UserDirectory
import com.example.data.UserPreferences
import com.example.data.UserPrivate
import com.example.notifications.ChatNotificationManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
  private val repository: ChitChatRepository,
  private val preferences: UserPreferences,
  private val appContext: Context,
  val currentUserId: String,
) : ViewModel() {

  private val _isOwner = MutableStateFlow(repository.isOwnerUser())
  val isOwner: StateFlow<Boolean> = _isOwner.asStateFlow()

  private val _isAdmin = MutableStateFlow(repository.isOwnerUser())
  val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val _actionNotice = MutableStateFlow<String?>(null)
  val actionNotice: StateFlow<String?> = _actionNotice.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _chatSearchQuery = MutableStateFlow("")
  val chatSearchQuery: StateFlow<String> = _chatSearchQuery.asStateFlow()

  private val _chatFilter = MutableStateFlow(ChatFilter.ALL)
  val chatFilter: StateFlow<ChatFilter> = _chatFilter.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val lastNotifiedTimestamps = mutableMapOf<String, Long>()
  private var initialConversationsLoaded = false
  private var typingJob: Job? = null

  val chatPreferences: StateFlow<ChatPreferences> = preferences.chatPreferences
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatPreferences())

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

  val directoryState: StateFlow<UiState<List<UserDirectory>>> = repository.observeDirectory(currentUserId)
    .map<List<UserDirectory>, UiState<List<UserDirectory>>> { UiState.Success(it) }
    .catch { error ->
      val root = unwrapFirestoreError(error) ?: throw error
      emit(UiState.Error(root.message ?: "Failed to load directory"))
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val filteredPeers: StateFlow<UiState<List<UserDirectory>>> = combine(
    directoryState,
    searchQuery,
  ) { state, query ->
    when (state) {
      UiState.Loading -> UiState.Loading
      is UiState.Error -> state
      is UiState.Success -> {
        val needle = query.trim().lowercase()
        val others = state.data.filter { user ->
          user.uid != currentUserId && (
            needle.isEmpty() ||
              user.displayName.lowercase().contains(needle) ||
              user.handle.lowercase().contains(needle) ||
              user.statusText.orEmpty().lowercase().contains(needle)
            )
        }
        UiState.Success(others)
      }
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  private val rawConversations: StateFlow<UiState<List<Conversation>>> =
    repository.observeConversations(currentUserId)
      .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
      .catch { error ->
        val root = unwrapFirestoreError(error) ?: throw error
        emit(UiState.Error(root.message ?: "Failed to load conversations"))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val conversationsState: StateFlow<UiState<List<ConversationListItem>>> = combine(
    rawConversations,
    directoryState,
  ) { convState, dirState ->
    when {
      convState is UiState.Error -> convState
      convState is UiState.Loading -> UiState.Loading
      else -> {
        val conversations = (convState as UiState.Success).data
        val usersById = (dirState as? UiState.Success)?.data?.associateBy { it.uid }.orEmpty()
        val nowMs = System.currentTimeMillis()
        val items = conversations.map { conv ->
          val peerUid = conv.participantIds.firstOrNull { it != currentUserId }
          val peer = peerUid?.let { usersById[it] }
          val (preview, fallback) = repository.decryptConversationPreview(
            myUid = currentUserId,
            conversation = conv,
            peerPublicKey = peer?.publicKey,
          )
          val peerReadMs = peerUid?.let { conv.readAtMap[it]?.toDate()?.time } ?: 0L
          val lastMsgMs = conv.lastMessageAt?.toDate()?.time ?: 0L
          val typingMs = peerUid?.let { conv.typingMap[it]?.toDate()?.time } ?: 0L
          val unread = (conv.unreadCountMap[currentUserId] ?: 0L).toInt().coerceAtLeast(0)
          ConversationListItem(
            conversation = conv,
            peer = peer,
            previewText = preview,
            previewEncryptedFallback = fallback,
            unreadCount = unread,
            pinned = currentUserId in conv.pinnedBy,
            archived = currentUserId in conv.archivedBy,
            muted = currentUserId in conv.mutedBy,
            lastMessageReadByPeer = conv.lastSenderId == currentUserId && lastMsgMs > 0L && peerReadMs >= lastMsgMs,
            peerTyping = typingMs > 0L && (nowMs - typingMs) < 12_000L,
          )
        }.sortedWith(
          compareByDescending<ConversationListItem> { it.pinned }
            .thenByDescending { it.conversation.lastMessageAt?.toDate()?.time ?: 0L }
        )
        UiState.Success(items)
      }
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val filteredConversationsState: StateFlow<UiState<List<ConversationListItem>>> = combine(
    conversationsState,
    chatFilter,
    chatSearchQuery,
  ) { state, filter, query ->
    when (state) {
      UiState.Loading -> UiState.Loading
      is UiState.Error -> state
      is UiState.Success -> {
        val needle = query.trim().lowercase()
        val filtered = state.data.filter { item ->
          val matchesFilter = when (filter) {
            ChatFilter.ALL -> !item.archived
            ChatFilter.UNREAD -> !item.archived && item.unreadCount > 0
            ChatFilter.PINNED -> !item.archived && item.pinned
            ChatFilter.ARCHIVED -> item.archived
          }
          val matchesQuery = needle.isEmpty() ||
            item.peer?.displayName.orEmpty().lowercase().contains(needle) ||
            item.conversation.lastSenderName.lowercase().contains(needle) ||
            item.previewText.lowercase().contains(needle)
          matchesFilter && matchesQuery
        }
        UiState.Success(filtered)
      }
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  private val _activeConversationId = MutableStateFlow<String?>(null)
  val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

  val activeConversationItem: StateFlow<ConversationListItem?> = combine(
    conversationsState,
    _activeConversationId,
  ) { state, convId ->
    if (convId.isNullOrBlank()) null
    else (state as? UiState.Success)?.data?.firstOrNull { it.conversation.id == convId }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val messagesState: StateFlow<UiState<List<DecryptedMessage>>> = _activeConversationId
    .flatMapLatest { convId ->
      if (convId.isNullOrBlank()) {
        flowOf(UiState.Success(emptyList()))
      } else {
        repository.observeMessages(currentUserId, convId)
          .map<List<com.example.data.EncryptedMessage>, UiState<List<DecryptedMessage>>> { list ->
            UiState.Success(list.map { repository.decryptMessage(currentUserId, it) })
          }
          .catch { error ->
            val root = unwrapFirestoreError(error) ?: throw error
            emit(UiState.Error(root.message ?: "Failed to load messages"))
          }
      }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val adminsState: StateFlow<UiState<List<AdminMember>>> = isAdmin
    .flatMapLatest { allowed ->
      if (!allowed) {
        flowOf(UiState.Success(emptyList()))
      } else {
        repository.observeAdmins(currentUserId)
          .map<List<AdminMember>, UiState<List<AdminMember>>> { UiState.Success(it) }
          .catch { error ->
            val root = unwrapFirestoreError(error) ?: throw error
            emit(UiState.Error(root.message ?: "Failed to load admins"))
          }
      }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val adminUsersState: StateFlow<UiState<List<UserPrivate>>> = isAdmin
    .flatMapLatest { allowed ->
      if (!allowed) {
        flowOf(UiState.Success(emptyList()))
      } else {
        repository.observeAllPrivateUsers(currentUserId)
          .map<List<UserPrivate>, UiState<List<UserPrivate>>> { UiState.Success(it) }
          .catch { error ->
            val root = unwrapFirestoreError(error) ?: throw error
            emit(UiState.Error(root.message ?: "Failed to load accounts"))
          }
      }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val adminTotalConversations: StateFlow<Int> = isAdmin
    .flatMapLatest { allowed ->
      if (!allowed) {
        flowOf(0)
      } else {
        repository.observeAllConversationsForAdmin(currentUserId)
          .map { it.size }
          .catch { error -> if (isPureCancellation(error)) throw error else emit(0) }
      }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

  init {
    viewModelScope.launch {
      val user = Firebase.auth.currentUser ?: return@launch
      repository.ensureUserProvisioned(user)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to set up profile." }
      _isOwner.value = repository.isOwnerUser(user)
      _isAdmin.value = repository.checkAdminStatus(currentUserId)
      if (chatPreferences.value.showOnlineStatus) {
        repository.setPresence(true)
      }
    }
    viewModelScope.launch {
      conversationsState.collect { state ->
        if (state !is UiState.Success) return@collect
        val prefs = chatPreferences.value
        val items = state.data
        if (!initialConversationsLoaded) {
          items.forEach { item ->
            val ts = item.conversation.lastMessageAt?.toDate()?.time ?: 0L
            lastNotifiedTimestamps[item.conversation.id] = ts
          }
          initialConversationsLoaded = true
          return@collect
        }
        items.forEach { item ->
          val conv = item.conversation
          val ts = conv.lastMessageAt?.toDate()?.time ?: 0L
          val prev = lastNotifiedTimestamps[conv.id] ?: 0L
          if (ts > prev) {
            lastNotifiedTimestamps[conv.id] = ts
            val fromPeer = conv.lastSenderId.isNotBlank() && conv.lastSenderId != currentUserId
            val isViewing = _activeConversationId.value == conv.id
            if (fromPeer && !isViewing && !item.muted && prefs.notificationsEnabled) {
              val peerUid = conv.participantIds.firstOrNull { it != currentUserId }.orEmpty()
              val peerName = item.peer?.displayName ?: conv.lastSenderName
              ChatNotificationManager.showMessageNotification(
                context = appContext,
                conversationId = conv.id,
                peerUid = peerUid,
                peerName = peerName,
                messageText = item.previewText,
                showPreview = prefs.showNotificationPreview,
                enableDirectReply = prefs.directReplyEnabled,
                vibrate = prefs.vibrateOnMessage,
                timestampMillis = ts,
              )
            }
          }
        }
      }
    }
  }

  fun setSearchQuery(value: String) {
    _searchQuery.value = value
  }

  fun setChatSearchQuery(value: String) {
    _chatSearchQuery.value = value
  }

  fun setChatFilter(filter: ChatFilter) {
    _chatFilter.value = filter
  }

  fun selectConversation(conversationId: String?) {
    val previous = _activeConversationId.value
    if (previous != null && previous != conversationId) {
      viewModelScope.launch { repository.setTypingStatus(previous, false) }
    }
    _activeConversationId.value = conversationId
    if (!conversationId.isNullOrBlank()) {
      ChatNotificationManager.cancelConversation(appContext, conversationId)
      viewModelScope.launch {
        repository.markConversationRead(conversationId, chatPreferences.value.readReceipts)
      }
    }
  }

  fun onComposerTyping(conversationId: String, hasText: Boolean) {
    typingJob?.cancel()
    if (!hasText) {
      viewModelScope.launch { repository.setTypingStatus(conversationId, false) }
      return
    }
    typingJob = viewModelScope.launch {
      repository.setTypingStatus(conversationId, true)
      delay(4000L)
      repository.setTypingStatus(conversationId, false)
    }
  }

  fun draftFor(conversationId: String): Flow<String> = preferences.draftFor(conversationId)

  fun saveDraft(conversationId: String, text: String) {
    viewModelScope.launch {
      preferences.saveDraft(conversationId, text)
    }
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

  fun toggleStarredMessage(conversationId: String, messageId: String) {
    viewModelScope.launch {
      preferences.toggleStarredMessage("$conversationId:$messageId")
    }
  }

  fun startConversationWith(peer: UserDirectory, onReady: (String) -> Unit) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.getOrCreateConversation(peer.uid)
        .onSuccess { id ->
          _activeConversationId.value = id
          ChatNotificationManager.cancelConversation(appContext, id)
          onReady(id)
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Could not open conversation." }
      _isBusy.value = false
    }
  }

  fun sendMessage(
    conversationId: String,
    peer: UserDirectory,
    text: String,
    replyTo: DecryptedMessage? = null,
    onSent: () -> Unit = {},
  ) {
    viewModelScope.launch {
      val senderName = ownDirectory.value?.displayName
        ?: Firebase.auth.currentUser?.displayName
        ?: "Member"
      repository.sendMessage(
        conversationId = conversationId,
        peer = peer,
        senderDisplayName = senderName,
        plaintext = text,
        replyToId = replyTo?.id,
        replyToSenderId = replyTo?.senderId,
      )
        .onSuccess {
          preferences.saveDraft(conversationId, "")
          onSent()
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to send message." }
    }
  }

  fun toggleReaction(conversationId: String, message: DecryptedMessage, emoji: String) {
    val current = message.reactions[currentUserId]
    val next = if (current == emoji) null else emoji
    viewModelScope.launch {
      repository.toggleReaction(conversationId, message.id, next)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update reaction." }
    }
  }

  fun toggleConversationFlag(conversationId: String, flag: ConversationFlag, enabled: Boolean) {
    viewModelScope.launch {
      repository.setConversationFlag(conversationId, flag, enabled)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update conversation." }
    }
  }

  fun markConversationRead(conversationId: String) {
    viewModelScope.launch {
      repository.markConversationRead(conversationId, chatPreferences.value.readReceipts)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to mark read." }
    }
  }

  fun deleteMessage(conversationId: String, messageId: String) {
    viewModelScope.launch {
      repository.deleteMessage(conversationId, messageId)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to delete message." }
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

  fun publishStory(text: String, colorKey: String) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.publishStory(text, colorKey)
        .onSuccess { _actionNotice.value = "Status posted" }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to post status." }
      _isBusy.value = false
    }
  }

  fun clearStory() {
    viewModelScope.launch {
      _isBusy.value = true
      repository.clearStory()
        .onSuccess { _actionNotice.value = "Status removed" }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to remove status." }
      _isBusy.value = false
    }
  }

  fun toggleAdminPanel(enabled: Boolean) {
    if (!isAdmin.value) return
    viewModelScope.launch {
      repository.setAdminPanelEnabled(enabled)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update setting." }
    }
  }

  fun addAdmin(target: UserPrivate) {
    if (!isOwner.value) return
    viewModelScope.launch {
      _isBusy.value = true
      repository.addAdmin(target)
        .onSuccess { _actionNotice.value = "${target.displayName} is now an Admin" }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to promote admin." }
      _isBusy.value = false
    }
  }

  fun removeAdmin(targetUid: String, displayName: String) {
    if (!isOwner.value) return
    viewModelScope.launch {
      _isBusy.value = true
      repository.removeAdmin(targetUid)
        .onSuccess { _actionNotice.value = "$displayName removed from Admin" }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to remove admin." }
      _isBusy.value = false
    }
  }

  fun toggleUserSuspended(targetUid: String, suspended: Boolean) {
    if (!isAdmin.value || targetUid == currentUserId) return
    viewModelScope.launch {
      repository.setUserSuspended(targetUid, suspended)
        .onSuccess { _actionNotice.value = if (suspended) "Account suspended" else "Account restored" }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update account." }
    }
  }

  fun saveAppConfig(announcement: String, maintenanceMode: Boolean) {
    if (!isAdmin.value) return
    viewModelScope.launch {
      _isBusy.value = true
      repository.updateAppConfig(announcement, maintenanceMode)
        .onSuccess { _actionNotice.value = "App configuration saved" }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to save configuration." }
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

  private fun unwrapFirestoreError(error: Throwable): Throwable? {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    if (firestoreError == null && error is CancellationException) return null
    return firestoreError ?: error
  }

  private companion object {
    const val STOP_TIMEOUT_MS = 5000L
  }
}
