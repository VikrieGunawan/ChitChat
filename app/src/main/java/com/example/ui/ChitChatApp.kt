package com.example.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.auth.signOut
import com.example.bridge.BridgeClient
import com.example.bridge.BridgeConnectionState
import com.example.crypto.E2eeCryptoManager
import com.example.data.ChatPreferences
import com.example.data.ChitChatRepository
import com.example.data.UserPreferences
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.ContactInfoScreen
import com.example.ui.screens.ContactsPickerScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.LinkedDeviceScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatusEditorScreen
import com.example.ui.screens.StatusViewerScreen
import com.example.ui.screens.UpdatesScreen
import com.example.ui.theme.ChitChatTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_HOME = "home"
private const val ROUTE_CONVERSATION = "conversation/{chatJid}"
private const val ROUTE_CONTACT_INFO = "contact_info/{chatJid}"
private const val ROUTE_STATUS_EDITOR = "status_editor"
private const val ROUTE_STATUS_VIEWER = "status_viewer/{senderJid}"
private const val ROUTE_CONTACTS = "contacts"
private const val ROUTE_LINKED_DEVICE = "linked_device"

private enum class HomeTab(
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  CHATS(R.string.nav_chats, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_tab_chats"),
  UPDATES(R.string.nav_updates, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_tab_updates"),
  CALLS(R.string.nav_calls, Icons.Rounded.Call, Icons.Outlined.Call, "nav_tab_calls"),
  SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_tab_settings"),
}

@Composable
fun ChitChatRoot(
  pendingConversationTarget: Pair<String, String>? = null,
  onPendingTargetConsumed: () -> Unit = {},
  onScreenPrivacyChanged: (Boolean) -> Unit = {},
) {
  val context = LocalContext.current
  val preferences = remember(context) { UserPreferences(context.applicationContext) }
  val chatPreferences by preferences.chatPreferences.collectAsStateWithLifecycle(initialValue = ChatPreferences())
  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

  LaunchedEffect(chatPreferences.screenPrivacy) {
    onScreenPrivacyChanged(chatPreferences.screenPrivacy)
  }

  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth ->
      currentUser = auth.currentUser
    }
    Firebase.auth.addAuthStateListener(listener)
    onDispose {
      Firebase.auth.removeAuthStateListener(listener)
    }
  }

  val darkTheme = when (chatPreferences.themeMode) {
    "light" -> false
    "dark" -> true
    else -> isSystemInDarkTheme()
  }

  val user = currentUser
  ChitChatTheme(darkTheme = darkTheme, dynamicColor = chatPreferences.dynamicColor) {
    if (user == null) {
      AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
      key(user.uid) {
        AuthenticatedApp(
          currentUserId = user.uid,
          preferences = preferences,
          pendingConversationTarget = pendingConversationTarget,
          onPendingTargetConsumed = onPendingTargetConsumed,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedApp(
  currentUserId: String,
  preferences: UserPreferences,
  pendingConversationTarget: Pair<String, String>?,
  onPendingTargetConsumed: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember { CredentialManager.create(context) }

  val vm: ChatViewModel = viewModel(
    key = currentUserId,
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY])
        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
        val crypto = E2eeCryptoManager(app)
        val repository = ChitChatRepository(db, crypto)
        ChatViewModel(repository, BridgeClient(), preferences, app.applicationContext, currentUserId)
      }
    },
  )

  val chatPreferences by vm.chatPreferences.collectAsStateWithLifecycle()
  val bridgeConfig by vm.bridgeConfig.collectAsStateWithLifecycle()
  val bridgeStatus by vm.bridgeStatus.collectAsStateWithLifecycle()
  val ownDirectory by vm.ownDirectory.collectAsStateWithLifecycle()
  val ownPrivate by vm.ownPrivate.collectAsStateWithLifecycle()
  val appConfig by vm.appConfig.collectAsStateWithLifecycle()
  val allChats by vm.waChats.collectAsStateWithLifecycle()
  val filteredChats by vm.filteredChats.collectAsStateWithLifecycle()
  val chatsLoaded by vm.chatsLoaded.collectAsStateWithLifecycle()
  val chatFilter by vm.chatFilter.collectAsStateWithLifecycle()
  val chatSearchQuery by vm.chatSearchQuery.collectAsStateWithLifecycle()
  val activeChat by vm.activeChat.collectAsStateWithLifecycle()
  val activeMessages by vm.activeMessages.collectAsStateWithLifecycle()
  val messagesLoading by vm.messagesLoading.collectAsStateWithLifecycle()
  val statusGroups by vm.statusGroups.collectAsStateWithLifecycle()
  val activeStatusByJid by vm.activeStatusByJid.collectAsStateWithLifecycle()
  val waChannels by vm.waChannels.collectAsStateWithLifecycle()
  val filteredCalls by vm.filteredCalls.collectAsStateWithLifecycle()
  val waContacts by vm.waContacts.collectAsStateWithLifecycle()
  val waStickers by vm.waStickers.collectAsStateWithLifecycle()
  val contactInfo by vm.contactInfo.collectAsStateWithLifecycle()
  val contactInfoLoading by vm.contactInfoLoading.collectAsStateWithLifecycle()
  val downloadingMediaIds by vm.downloadingMediaIds.collectAsStateWithLifecycle()
  val callFilter by vm.callFilter.collectAsStateWithLifecycle()
  val isBusy by vm.isBusy.collectAsStateWithLifecycle()
  val isPostingStatus by vm.isPostingStatus.collectAsStateWithLifecycle()
  val actionError by vm.actionError.collectAsStateWithLifecycle()
  val actionNotice by vm.actionNotice.collectAsStateWithLifecycle()

  val navController = rememberNavController()
  var activeTab by remember { mutableStateOf(HomeTab.CHATS) }
  var homeResumeTick by remember { mutableIntStateOf(0) }

  fun safePopBack(expectedPrefix: String? = null) {
    val currentRoute = navController.currentBackStackEntry?.destination?.route
    if (currentRoute == null || currentRoute == ROUTE_HOME) return
    if (expectedPrefix != null && !currentRoute.startsWith(expectedPrefix)) return
    if (navController.previousBackStackEntry != null) {
      navController.popBackStack()
    }
  }

  DisposableEffect(lifecycleOwner, vm) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          vm.updatePresenceOnLifecycle(true)
          homeResumeTick += 1
        }
        Lifecycle.Event.ON_PAUSE -> vm.updatePresenceOnLifecycle(false)
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(pendingConversationTarget) {
    val target = pendingConversationTarget ?: return@LaunchedEffect
    vm.selectChat(target.first)
    navController.navigate("conversation/${Uri.encode(target.first)}") {
      launchSingleTop = true
    }
    onPendingTargetConsumed()
  }

  LaunchedEffect(actionError) {
    val msg = actionError ?: return@LaunchedEffect
    Toast.makeText(context, msg, if (msg.length > 55) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    vm.clearError()
  }

  LaunchedEffect(actionNotice) {
    val msg = actionNotice ?: return@LaunchedEffect
    Toast.makeText(context, msg, if (msg.length > 55) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    vm.clearNotice()
  }

  NavHost(
    navController = navController,
    startDestination = ROUTE_HOME,
    enterTransition = {
      slideInHorizontally(
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        initialOffsetX = { (it * 0.28f).toInt() },
      ) + fadeIn(tween(220, easing = FastOutSlowInEasing))
    },
    exitTransition = {
      slideOutHorizontally(
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        targetOffsetX = { -(it * 0.12f).toInt() },
      ) + fadeOut(tween(180))
    },
    popEnterTransition = {
      slideInHorizontally(
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        initialOffsetX = { -(it * 0.12f).toInt() },
      ) + fadeIn(tween(200))
    },
    popExitTransition = {
      slideOutHorizontally(
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        targetOffsetX = { (it * 0.28f).toInt() },
      ) + fadeOut(tween(180))
    },
  ) {
    composable(ROUTE_HOME) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        Scaffold(
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          topBar = {
            TopAppBar(
              colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
              title = {
                Text(
                  text = when (activeTab) {
                    HomeTab.CHATS -> stringResource(R.string.app_name)
                    HomeTab.UPDATES -> stringResource(R.string.nav_updates)
                    HomeTab.CALLS -> stringResource(R.string.nav_calls)
                    HomeTab.SETTINGS -> stringResource(R.string.settings_title)
                  },
                  style = MaterialTheme.typography.headlineSmall,
                )
              },
              actions = {
                if (activeTab != HomeTab.SETTINGS) {
                  IconButton(
                    onClick = vm::syncAllNow,
                    modifier = Modifier.testTag("top_sync_button"),
                  ) {
                    Icon(Icons.Rounded.Sync, contentDescription = stringResource(R.string.action_sync_now))
                  }
                  IconButton(
                    onClick = { navController.navigate(ROUTE_LINKED_DEVICE) { launchSingleTop = true } },
                    modifier = Modifier.testTag("top_linked_device_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Devices,
                      contentDescription = stringResource(R.string.linked_device_title),
                      tint = if (bridgeStatus.state == BridgeConnectionState.CONNECTED) {
                        MaterialTheme.colorScheme.primary
                      } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                      },
                    )
                  }
                }
              },
            )
          },
          floatingActionButton = {
            if (activeTab == HomeTab.CHATS) {
              FloatingActionButton(
                onClick = {
                  if (bridgeStatus.state == BridgeConnectionState.CONNECTED) {
                    navController.navigate(ROUTE_CONTACTS) { launchSingleTop = true }
                  } else {
                    navController.navigate(ROUTE_LINKED_DEVICE) { launchSingleTop = true }
                  }
                },
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("new_chat_fab"),
              ) {
                Icon(
                  imageVector = if (bridgeStatus.state == BridgeConnectionState.CONNECTED) {
                    Icons.Rounded.AddComment
                  } else {
                    Icons.Rounded.Devices
                  },
                  contentDescription = stringResource(R.string.action_new_chat),
                )
              }
            }
          },
          bottomBar = {
            if (!useRail) {
              NavigationBar {
                HomeTab.entries.forEach { tab ->
                  val selected = tab == activeTab
                  NavigationBarItem(
                    selected = selected,
                    onClick = { activeTab = tab },
                    icon = {
                      Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = stringResource(tab.labelRes),
                      )
                    },
                    label = { Text(stringResource(tab.labelRes)) },
                    modifier = Modifier.testTag(tab.testTag),
                  )
                }
              }
            }
          },
        ) { innerPadding ->
          Row(
            modifier = Modifier
              .fillMaxSize()
              .padding(innerPadding),
          ) {
            if (useRail) {
              NavigationRail {
                HomeTab.entries.forEach { tab ->
                  val selected = tab == activeTab
                  NavigationRailItem(
                    selected = selected,
                    onClick = { activeTab = tab },
                    icon = {
                      Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = stringResource(tab.labelRes),
                      )
                    },
                    label = { Text(stringResource(tab.labelRes)) },
                    modifier = Modifier.testTag(tab.testTag),
                  )
                }
              }
            }

            AnimatedContent(
              targetState = activeTab,
              transitionSpec = {
                fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
                  fadeOut(spring(stiffness = Spring.StiffnessMedium))
              },
              label = "home_tab_transition",
              modifier = Modifier.weight(1f),
            ) { tab ->
              when (tab) {
                HomeTab.CHATS -> ChatsScreen(
                  chats = filteredChats,
                  allChatsCount = allChats.size,
                  chatsLoaded = chatsLoaded,
                  bridgeState = bridgeStatus.state,
                  appConfig = appConfig,
                  isSuspended = ownDirectory?.suspended == true,
                  chatFilter = chatFilter,
                  searchQuery = chatSearchQuery,
                  onSearchQueryChange = vm::setChatSearchQuery,
                  onFilterChange = vm::setChatFilter,
                  onOpenChat = { chat ->
                    vm.selectChat(chat.jid)
                    navController.navigate("conversation/${Uri.encode(chat.jid)}") { launchSingleTop = true }
                  },
                  onOpenLinkedDevice = { navController.navigate(ROUTE_LINKED_DEVICE) { launchSingleTop = true } },
                  onToggleFlag = vm::toggleConversationFlag,
                  onMarkRead = vm::markChatRead,
                  onDeleteChat = vm::deleteChat,
                  onOpenContactInfo = { jid ->
                    navController.navigate("contact_info/${Uri.encode(jid)}") { launchSingleTop = true }
                  },
                  resumeTick = homeResumeTick,
                  activeStatusByJid = activeStatusByJid,
                  viewedStatusIds = chatPreferences.viewedStatusIds,
                  onOpenStatus = { senderJid ->
                    navController.navigate("status_viewer/${Uri.encode(senderJid)}") { launchSingleTop = true }
                  },
                  resolveMediaUrl = vm::resolveMediaUrl,
                )
                HomeTab.UPDATES -> UpdatesScreen(
                  statusGroups = statusGroups,
                  viewedStatusIds = chatPreferences.viewedStatusIds,
                  channels = waChannels,
                  ownDisplayName = bridgeStatus.user?.name ?: ownDirectory?.displayName.orEmpty(),
                  bridgeState = bridgeStatus.state,
                  onOpenStatusEditor = { navController.navigate(ROUTE_STATUS_EDITOR) { launchSingleTop = true } },
                  onOpenStatusViewer = { senderJid ->
                    navController.navigate("status_viewer/${Uri.encode(senderJid)}") { launchSingleTop = true }
                  },
                  onToggleFollowChannel = vm::toggleChannelFollow,
                  onToggleMuteChannel = vm::toggleChannelMute,
                  onOpenChannel = { channel ->
                    vm.selectChat(channel.jid)
                    navController.navigate("conversation/${Uri.encode(channel.jid)}") { launchSingleTop = true }
                  },
                  onOpenLinkedDevice = { navController.navigate(ROUTE_LINKED_DEVICE) { launchSingleTop = true } },
                  resolveMediaUrl = vm::resolveMediaUrl,
                )
                HomeTab.CALLS -> CallsScreen(
                  calls = filteredCalls,
                  callFilter = callFilter,
                  bridgeState = bridgeStatus.state,
                  onFilterChange = vm::setCallFilter,
                  onOpenChat = { call ->
                    vm.selectChat(call.jid)
                    navController.navigate("conversation/${Uri.encode(call.jid)}") { launchSingleTop = true }
                  },
                  onOpenLinkedDevice = { navController.navigate(ROUTE_LINKED_DEVICE) { launchSingleTop = true } },
                  resolveMediaUrl = vm::resolveMediaUrl,
                )
                HomeTab.SETTINGS -> SettingsScreen(
                  directory = ownDirectory,
                  privateProfile = ownPrivate,
                  keyFingerprint = vm.localKeyFingerprint,
                  bridgeStatus = bridgeStatus,
                  preferences = chatPreferences,
                  isBusy = isBusy,
                  onOpenLinkedDevice = { navController.navigate(ROUTE_LINKED_DEVICE) { launchSingleTop = true } },
                  onRefreshAvatars = vm::refreshAvatars,
                  onDynamicColorChange = vm::setDynamicColor,
                  onThemeModeChange = vm::setThemeMode,
                  onChatWallpaperChange = vm::setChatWallpaper,
                  onFontSizeChange = vm::setFontSize,
                  onEnterToSendChange = vm::setEnterToSend,
                  onReadReceiptsChange = vm::setReadReceipts,
                  onShowOnlineStatusChange = vm::setShowOnlineStatus,
                  onScreenPrivacyChange = vm::setScreenPrivacy,
                  onNotificationsEnabledChange = vm::setNotificationsEnabled,
                  onDirectReplyEnabledChange = vm::setDirectReplyEnabled,
                  onShowNotificationPreviewChange = vm::setShowNotificationPreview,
                  onVibrateOnMessageChange = vm::setVibrateOnMessage,
                  onSignOut = {
                    vm.updatePresenceOnLifecycle(false)
                    signOut(credentialManager = credentialManager, scope = scope)
                  },
                )
              }
            }
          }
        }
      }
    }

    composable(
      route = ROUTE_CONVERSATION,
      arguments = listOf(navArgument("chatJid") { type = NavType.StringType }),
    ) { backStackEntry ->
      val chatJid = Uri.decode(backStackEntry.arguments?.getString("chatJid").orEmpty())
      val savedDraft by remember(chatJid) { vm.draftFor(chatJid) }
        .collectAsStateWithLifecycle(initialValue = "")

      val initialUnreadCount = remember(chatJid) {
        allChats.firstOrNull { it.jid == chatJid }?.unreadCount ?: 0
      }
      LaunchedEffect(chatJid) {
        if (chatJid.isNotBlank()) vm.selectChat(chatJid)
      }
      androidx.compose.runtime.DisposableEffect(chatJid) {
        onDispose {
          if (chatJid.isNotBlank()) vm.clearActiveChatIfMatches(chatJid)
        }
      }

      val activeChannel = waChannels.firstOrNull { it.jid == chatJid }
      val matchedChat = allChats.firstOrNull { it.jid == chatJid } ?: activeChat?.takeIf { it.jid == chatJid }
      ConversationScreen(
        chatJid = chatJid,
        chat = matchedChat,
        channel = activeChannel,
        stickers = waStickers,
        myLinkedId = bridgeStatus.user?.id ?: "me",
        messages = activeMessages,
        isLoading = messagesLoading,
        isConnected = bridgeStatus.state == BridgeConnectionState.CONNECTED,
        preferences = chatPreferences,
        initialDraft = savedDraft,
        resolveMediaUrl = vm::resolveMediaUrl,
        onDraftChanged = { text ->
          if (chatJid.isNotBlank()) {
            vm.saveDraft(chatJid, text)
            if (!chatJid.endsWith("@newsletter")) {
              vm.onComposerTyping(chatJid, text.isNotBlank())
            }
          }
        },
        onBack = {
          vm.selectChat(null)
          safePopBack("conversation/")
        },
        onSendMessage = { text, replyTo ->
          if (chatJid.isNotBlank()) vm.sendMessage(chatJid, text, replyTo)
        },
        onSendMedia = { mediaType, base64, stickerId, mimeType, caption, fileName, ptt, replyTo, durationSec, width, height, thumbnailBase64 ->
          if (chatJid.isNotBlank()) {
            vm.sendMedia(chatJid, mediaType, base64, stickerId, mimeType, caption, fileName, ptt, replyTo, durationSec, width, height, thumbnailBase64)
          }
        },
        onToggleMuteChannel = {
          activeChannel?.let { vm.toggleChannelMute(it) }
        },
        onUploadAndSendSticker = { base64, replyTo ->
          if (chatJid.isNotBlank()) vm.uploadAndSendSticker(chatJid, base64, replyTo)
        },
        onSaveSticker = { msg ->
          if (chatJid.isNotBlank()) vm.saveStickerFromMessage(chatJid, msg.id)
        },
        onDeleteSticker = vm::deleteSticker,
        onDeleteMessage = { messageId ->
          if (chatJid.isNotBlank()) vm.deleteMessage(chatJid, messageId)
        },
        onReact = { message, emoji ->
          if (chatJid.isNotBlank()) vm.toggleReaction(chatJid, message, emoji)
        },
        onToggleStar = { messageId ->
          if (chatJid.isNotBlank()) vm.toggleStarredMessage(chatJid, messageId)
        },
        onOpenContactInfo = {
          if (chatJid.isNotBlank()) {
            navController.navigate("contact_info/${Uri.encode(chatJid)}") { launchSingleTop = true }
          }
        },
        downloadingMediaIds = downloadingMediaIds,
        onDownloadMedia = vm::downloadMessageMedia,
        onDownloadHdMedia = vm::downloadHdMessageMedia,
        initialUnreadCount = initialUnreadCount,
        onRetryPending = { msg ->
          if (chatJid.isNotBlank()) vm.retryPendingMessage(chatJid, msg)
        },
        onFetchLinkPreview = vm::fetchLinkPreview,
        onFetchChannelPreview = vm::fetchChannelPreview,
        onOpenChannel = { targetChannelJid ->
          vm.selectChat(targetChannelJid)
          navController.navigate("conversation/${Uri.encode(targetChannelJid)}") { launchSingleTop = true }
        },
        onOpenContactByPhone = { phone ->
          vm.startChatWithPhone(phone) { targetJid ->
            navController.navigate("contact_info/${Uri.encode(targetJid)}") { launchSingleTop = true }
          }
        },
      )
    }

    composable(
      route = ROUTE_CONTACT_INFO,
      arguments = listOf(navArgument("chatJid") { type = NavType.StringType }),
    ) { backStackEntry ->
      val chatJid = Uri.decode(backStackEntry.arguments?.getString("chatJid").orEmpty())
      val matchedChat = allChats.firstOrNull { it.jid == chatJid }
      val matchedChannel = waChannels.firstOrNull { it.jid == chatJid }
      val starredCount = chatPreferences.starredMessageIds.count { it.startsWith("$chatJid:") }
      ContactInfoScreen(
        chatJid = chatJid,
        chat = matchedChat,
        channel = matchedChannel,
        contactInfo = contactInfo?.takeIf { it.jid == chatJid },
        isLoading = contactInfoLoading,
        starredCount = starredCount,
        resolveMediaUrl = vm::resolveMediaUrl,
        onLoadInfo = vm::loadContactInfo,
        onBack = { safePopBack("contact_info/") },
        onOpenChat = { targetJid ->
          vm.selectChat(targetJid)
          navController.navigate("conversation/${Uri.encode(targetJid)}") {
            launchSingleTop = true
          }
        },
        onToggleFlag = { flag, enabled ->
          if (chatJid.isNotBlank()) vm.toggleConversationFlag(chatJid, flag, enabled)
        },
        onToggleFollowChannel = vm::toggleChannelFollow,
      )
    }

    composable(ROUTE_STATUS_EDITOR) {
      StatusEditorScreen(
        isPosting = isPostingStatus,
        onBack = { safePopBack(ROUTE_STATUS_EDITOR) },
        onPostStatus = { text, bg, mediaType, base64, mimeType, font, durationSec, onDone ->
          vm.postWhatsAppStatus(text, bg, mediaType, base64, mimeType, font, durationSec, onDone)
        },
      )
    }

    composable(
      route = ROUTE_STATUS_VIEWER,
      arguments = listOf(navArgument("senderJid") { type = NavType.StringType }),
    ) { backStackEntry ->
      val senderJid = Uri.decode(backStackEntry.arguments?.getString("senderJid").orEmpty())
      val viewerList = remember(statusGroups) {
        val unmuted = statusGroups.filterNot { !it.fromMe && it.items.all { s -> s.muted } }
        unmuted.ifEmpty { statusGroups }
      }
      val groupIndex = viewerList.indexOfFirst { it.groupKey == senderJid || it.senderJid == senderJid }
      val group = if (groupIndex >= 0) viewerList[groupIndex] else statusGroups.firstOrNull { it.groupKey == senderJid || it.senderJid == senderJid }
      val nextGroup = if (groupIndex >= 0 && groupIndex < viewerList.lastIndex) viewerList[groupIndex + 1] else null
      StatusViewerScreen(
        group = group,
        viewedStatusIds = chatPreferences.viewedStatusIds,
        resolveMediaUrl = vm::resolveMediaUrl,
        onMarkViewed = vm::markStatusViewed,
        onDeleteStatus = vm::deleteStatus,
        onDownloadStatusMedia = vm::downloadStatusMedia,
        onReply = { status, text, onSent ->
          vm.replyToStatus(status, text, onSent)
        },
        onToggleLove = vm::toggleStatusLove,
        onOpenChat = { targetJid ->
          safePopBack("status_viewer/")
          navController.navigate("conversation/${Uri.encode(targetJid)}") { launchSingleTop = true }
        },
        onOpenContactInfo = { targetJid ->
          safePopBack("status_viewer/")
          navController.navigate("contact_info/${Uri.encode(targetJid)}") { launchSingleTop = true }
        },
        onOpenContactByPhone = { phone ->
          vm.startChatWithPhone(phone) { targetJid ->
            safePopBack("status_viewer/")
            navController.navigate("contact_info/${Uri.encode(targetJid)}") { launchSingleTop = true }
          }
        },
        onHideSender = { targetJid, onDone ->
          vm.muteStatusSender(targetJid, true, onDone)
        },
        onNotify = vm::notifyMessage,
        onFetchLinkPreview = vm::fetchLinkPreview,
        onFetchChannelPreview = vm::fetchChannelPreview,
        onOpenChannel = { targetChannelJid ->
          safePopBack("status_viewer/")
          vm.selectChat(targetChannelJid)
          navController.navigate("conversation/${Uri.encode(targetChannelJid)}") { launchSingleTop = true }
        },
        onNextGroup = {
          val next = nextGroup
          if (next != null) {
            navController.navigate("status_viewer/${Uri.encode(next.senderJid)}") {
              popUpTo(ROUTE_STATUS_VIEWER) { inclusive = true }
              launchSingleTop = true
            }
          } else {
            safePopBack("status_viewer/")
          }
        },
        onAddMoreStatus = {
          safePopBack("status_viewer/")
          navController.navigate(ROUTE_STATUS_EDITOR) { launchSingleTop = true }
        },
        onBack = { safePopBack("status_viewer/") },
      )
    }

    composable(ROUTE_CONTACTS) {
      ContactsPickerScreen(
        contacts = waContacts,
        resolveMediaUrl = vm::resolveMediaUrl,
        isBusy = isBusy,
        onBack = { safePopBack(ROUTE_CONTACTS) },
        onSyncPhoneContacts = vm::syncPhonebookContacts,
        onPickContact = { contact ->
          vm.startChatWithPhone(contact.phone, contact.name) { jid ->
            safePopBack(ROUTE_CONTACTS)
            navController.navigate("conversation/${Uri.encode(jid)}") { launchSingleTop = true }
          }
        },
        onStartByManualPhone = { phone ->
          vm.startChatWithPhone(phone) { jid ->
            safePopBack(ROUTE_CONTACTS)
            navController.navigate("conversation/${Uri.encode(jid)}") { launchSingleTop = true }
          }
        },
      )
    }

    composable(ROUTE_LINKED_DEVICE) {
      LinkedDeviceScreen(
        bridgeConfig = bridgeConfig,
        bridgeStatus = bridgeStatus,
        isBusy = isBusy,
        onBack = { safePopBack(ROUTE_LINKED_DEVICE) },
        onSaveBridgeConfig = { url, token -> vm.saveBridgeConfig(url, token) },
        onStartQrPairing = vm::startQrPairing,
        onRequestPairingCode = vm::requestPairingCode,
        onSyncNow = vm::syncAllNow,
        onUnlink = vm::unlinkWhatsAppDevice,
      )
    }
  }
}
