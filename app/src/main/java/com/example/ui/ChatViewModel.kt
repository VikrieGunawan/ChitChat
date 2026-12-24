package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppConfig
import com.example.data.ChitChatRepository
import com.example.data.Conversation
import com.example.data.ConversationListItem
import com.example.data.DecryptedMessage
import com.example.data.UiState
import com.example.data.UserDirectory
import com.example.data.UserPreferences
import com.example.data.UserPrivate
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
  val currentUserId: String,
) : ViewModel() {

  private val _isAdmin = MutableStateFlow(false)
  val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val _actionNotice = MutableStateFlow<String?>(null)
  val actionNotice: StateFlow<String?> = _actionNotice.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  val dynamicColor: StateFlow<Boolean> = preferences.dynamicColor
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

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
              user.handle.lowercase().contains(needle)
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
        val items = conversations.map { conv ->
          val peerUid = conv.participantIds.firstOrNull { it != currentUserId }
          val peer = peerUid?.let { usersById[it] }
          val (preview, fallback) = repository.decryptConversationPreview(
            myUid = currentUserId,
            conversation = conv,
            peerPublicKey = peer?.publicKey,
          )
          ConversationListItem(
            conversation = conv,
            peer = peer,
            previewText = preview,
            previewEncryptedFallback = fallback,
          )
        }
        UiState.Success(items)
      }
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  private val _activeConversationId = MutableStateFlow<String?>(null)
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
      _isAdmin.value = repository.checkAdminStatus(currentUserId)
    }
  }

  fun setSearchQuery(value: String) {
    _searchQuery.value = value
  }

  fun selectConversation(conversationId: String?) {
    _activeConversationId.value = conversationId
  }

  fun clearError() {
    _actionError.value = null
  }

  fun clearNotice() {
    _actionNotice.value = null
  }

  fun setDynamicColor(enabled: Boolean) {
    viewModelScope.launch {
      preferences.setDynamicColor(enabled)
    }
  }

  fun startConversationWith(peer: UserDirectory, onReady: (String) -> Unit) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.getOrCreateConversation(peer.uid)
        .onSuccess { id ->
          _activeConversationId.value = id
          onReady(id)
        }
        .onFailure { _actionError.value = it.localizedMessage ?: "Could not open conversation." }
      _isBusy.value = false
    }
  }

  fun sendMessage(conversationId: String, peer: UserDirectory, text: String, onSent: () -> Unit = {}) {
    viewModelScope.launch {
      val senderName = ownDirectory.value?.displayName
        ?: Firebase.auth.currentUser?.displayName
        ?: "Member"
      repository.sendMessage(conversationId, peer, senderName, text)
        .onSuccess { onSent() }
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to send message." }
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

  fun toggleAdminPanel(enabled: Boolean) {
    if (!isAdmin.value) return
    viewModelScope.launch {
      repository.setAdminPanelEnabled(enabled)
        .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update setting." }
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
