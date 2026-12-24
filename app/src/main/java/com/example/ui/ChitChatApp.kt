package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.auth.signOut
import com.example.crypto.E2eeCryptoManager
import com.example.data.ChitChatRepository
import com.example.data.UiState
import com.example.data.UserPreferences
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.PeopleScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ChitChatTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_HOME = "home"
private const val ROUTE_CONVERSATION = "conversation/{conversationId}/{peerUid}"
private const val ROUTE_ADMIN = "admin"

private enum class HomeTab(
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  CHATS(R.string.nav_chats, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_tab_chats"),
  PEOPLE(R.string.nav_contacts, Icons.Rounded.People, Icons.Outlined.PeopleOutline, "nav_tab_people"),
  SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_tab_settings"),
}

@Composable
fun ChitChatRoot() {
  val context = LocalContext.current
  val preferences = remember(context) { UserPreferences(context.applicationContext) }
  val dynamicColor by preferences.dynamicColor.collectAsStateWithLifecycle(initialValue = true)
  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth ->
      currentUser = auth.currentUser
    }
    Firebase.auth.addAuthStateListener(listener)
    onDispose {
      Firebase.auth.removeAuthStateListener(listener)
    }
  }

  val user = currentUser
  ChitChatTheme(dynamicColor = dynamicColor) {
    if (user == null) {
      AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
      key(user.uid) {
        AuthenticatedApp(currentUserId = user.uid, preferences = preferences)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedApp(
  currentUserId: String,
  preferences: UserPreferences,
) {
  val context = LocalContext.current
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
        ChatViewModel(repository, preferences, currentUserId)
      }
    },
  )

  val dynamicColor by vm.dynamicColor.collectAsStateWithLifecycle()
  val ownDirectory by vm.ownDirectory.collectAsStateWithLifecycle()
  val ownPrivate by vm.ownPrivate.collectAsStateWithLifecycle()
  val appConfig by vm.appConfig.collectAsStateWithLifecycle()
  val conversationsState by vm.conversationsState.collectAsStateWithLifecycle()
  val directoryState by vm.directoryState.collectAsStateWithLifecycle()
  val filteredPeers by vm.filteredPeers.collectAsStateWithLifecycle()
  val messagesState by vm.messagesState.collectAsStateWithLifecycle()
  val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
  val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
  val adminUsersState by vm.adminUsersState.collectAsStateWithLifecycle()
  val adminTotalConversations by vm.adminTotalConversations.collectAsStateWithLifecycle()
  val isBusy by vm.isBusy.collectAsStateWithLifecycle()
  val actionError by vm.actionError.collectAsStateWithLifecycle()
  val actionNotice by vm.actionNotice.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  val navController = rememberNavController()
  var activeTab by remember { mutableStateOf(HomeTab.CHATS) }

  LaunchedEffect(actionError) {
    val msg = actionError ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    vm.clearError()
  }

  LaunchedEffect(actionNotice) {
    val msg = actionNotice ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    vm.clearNotice()
  }

  ChitChatTheme(dynamicColor = dynamicColor) {
    NavHost(
      navController = navController,
      startDestination = ROUTE_HOME,
      enterTransition = {
        slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 6 } + fadeIn()
      },
      exitTransition = {
        fadeOut()
      },
      popEnterTransition = {
        fadeIn()
      },
      popExitTransition = {
        slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 6 } + fadeOut()
      },
    ) {
      composable(ROUTE_HOME) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val useRail = maxWidth >= 600.dp
          Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
              TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                  containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                  Text(
                    text = when (activeTab) {
                      HomeTab.CHATS -> stringResource(R.string.app_name)
                      HomeTab.PEOPLE -> stringResource(R.string.nav_contacts)
                      HomeTab.SETTINGS -> stringResource(R.string.settings_title)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                  )
                },
              )
            },
            floatingActionButton = {
              if (activeTab == HomeTab.CHATS) {
                FloatingActionButton(
                  onClick = { activeTab = HomeTab.PEOPLE },
                  shape = RoundedCornerShape(20.dp),
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.testTag("new_chat_fab"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.AddComment,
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
                    conversationsState = conversationsState,
                    appConfig = appConfig,
                    isSuspended = ownDirectory?.suspended == true,
                    onOpenConversation = { item ->
                      val peerUid = item.peer?.uid
                        ?: item.conversation.participantIds.firstOrNull { it != currentUserId }
                        ?: return@ChatsScreen
                      vm.selectConversation(item.conversation.id)
                      navController.navigate("conversation/${item.conversation.id}/$peerUid")
                    },
                  )
                  HomeTab.PEOPLE -> PeopleScreen(
                    peersState = filteredPeers,
                    searchQuery = searchQuery,
                    onSearchQueryChange = vm::setSearchQuery,
                    onUserClick = { peer ->
                      vm.startConversationWith(peer) { convId ->
                        navController.navigate("conversation/$convId/${peer.uid}")
                      }
                    },
                  )
                  HomeTab.SETTINGS -> SettingsScreen(
                    directory = ownDirectory,
                    privateProfile = ownPrivate,
                    keyFingerprint = vm.localKeyFingerprint,
                    dynamicColor = dynamicColor,
                    isAdmin = isAdmin,
                    isBusy = isBusy,
                    onSaveProfile = vm::saveProfile,
                    onDynamicColorChange = vm::setDynamicColor,
                    onToggleAdminPanel = vm::toggleAdminPanel,
                    onOpenAdminPanel = {
                      if (isAdmin && ownPrivate?.adminPanelEnabled == true) {
                        navController.navigate(ROUTE_ADMIN)
                      }
                    },
                    onSignOut = {
                      signOut(credentialManager = credentialManager, scope = scope)
                    },
                  )
                }
              }
            }
          }
        }
      }

      composable(ROUTE_CONVERSATION) { backStackEntry ->
        val conversationId = backStackEntry.arguments?.getString("conversationId").orEmpty()
        val peerUid = backStackEntry.arguments?.getString("peerUid").orEmpty()
        val peer = (directoryState as? UiState.Success)?.data?.firstOrNull { it.uid == peerUid }

        LaunchedEffect(conversationId) {
          if (conversationId.isNotBlank()) {
            vm.selectConversation(conversationId)
          }
        }

        ConversationScreen(
          peer = peer,
          currentUserId = currentUserId,
          messagesState = messagesState,
          onBack = {
            vm.selectConversation(null)
            navController.popBackStack()
          },
          onSendMessage = { text ->
            if (peer != null && conversationId.isNotBlank()) {
              vm.sendMessage(conversationId, peer, text)
            }
          },
          onDeleteMessage = { messageId ->
            if (conversationId.isNotBlank()) {
              vm.deleteMessage(conversationId, messageId)
            }
          },
        )
      }

      composable(ROUTE_ADMIN) {
        if (isAdmin) {
          AdminPanelScreen(
            currentUserId = currentUserId,
            usersState = adminUsersState,
            totalConversations = adminTotalConversations,
            appConfig = appConfig,
            isBusy = isBusy,
            onBack = { navController.popBackStack() },
            onSaveConfig = vm::saveAppConfig,
            onToggleUserSuspended = vm::toggleUserSuspended,
          )
        } else {
          LaunchedEffect(Unit) {
            navController.popBackStack()
          }
        }
      }
    }
  }
}
