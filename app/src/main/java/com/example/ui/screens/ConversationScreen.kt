package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.bridge.WaChat
import com.example.bridge.WaMessage
import com.example.data.ChatPreferences
import com.example.data.ConversationFlag
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatMillisMessageTime
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private val reactionOptions = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")
private val quickEmojis = listOf("😀", "😂", "😍", "🥳", "👍", "🙏", "❤️", "🔥", "🎉", "✨", "😎", "🤝")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
  chatJid: String,
  chat: WaChat?,
  myLinkedId: String,
  messages: List<WaMessage>,
  isLoading: Boolean,
  isConnected: Boolean,
  preferences: ChatPreferences,
  initialDraft: String,
  onDraftChanged: (String) -> Unit,
  onBack: () -> Unit,
  onSendMessage: (String, WaMessage?) -> Unit,
  onDeleteMessage: (String) -> Unit,
  onReact: (WaMessage, String) -> Unit,
  onToggleStar: (String) -> Unit,
  onToggleFlag: (ConversationFlag, Boolean) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var draft by remember(chatJid) { mutableStateOf(initialDraft) }
  var replyTarget by remember { mutableStateOf<WaMessage?>(null) }
  var selectedMessage by remember { mutableStateOf<WaMessage?>(null) }
  var pendingDeleteId by remember { mutableStateOf<String?>(null) }
  var showSearch by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf("") }
  var showEmojiRow by remember { mutableStateOf(false) }
  var showContactInfo by remember { mutableStateOf(false) }

  LaunchedEffect(initialDraft) {
    if (draft.isEmpty() && initialDraft.isNotEmpty()) {
      draft = initialDraft
    }
  }

  val listState = rememberLazyListState()
  val visibleMessages = remember(messages, searchQuery) {
    val needle = searchQuery.trim().lowercase()
    if (needle.isEmpty()) messages else messages.filter { it.text.lowercase().contains(needle) }
  }
  val showScrollDown by remember {
    derivedStateOf {
      val info = listState.layoutInfo
      val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
      info.totalItemsCount > 0 && lastVisible < info.totalItemsCount - 2
    }
  }

  val wallpaperColor = when (preferences.chatWallpaper) {
    "ocean" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    "sand" -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f)
    "graphite" -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
    else -> MaterialTheme.colorScheme.background
  }

  val messageTextSize = when (preferences.fontSize) {
    "small" -> 13.5.sp
    "large" -> 17.5.sp
    else -> 15.sp
  }

  val chatTitle = chat?.name ?: chatJid.substringBefore("@").ifBlank { "WhatsApp Chat" }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty() && searchQuery.isBlank()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  if (pendingDeleteId != null) {
    val targetId = pendingDeleteId!!
    AlertDialog(
      onDismissRequest = { pendingDeleteId = null },
      title = { Text(stringResource(R.string.action_delete)) },
      text = { Text("Delete this WhatsApp message for everyone?") },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteMessage(targetId)
            pendingDeleteId = null
          },
          modifier = Modifier.testTag("confirm_delete_message_button"),
        ) {
          Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteId = null }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  val activeMessage = selectedMessage
  if (activeMessage != null) {
    val starKey = "$chatJid:${activeMessage.id}"
    val isStarred = starKey in preferences.starredMessageIds
    AlertDialog(
      onDismissRequest = { selectedMessage = null },
      title = {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
          reactionOptions.forEach { emoji ->
            val picked = activeMessage.reactions[myLinkedId] == emoji
            Surface(
              shape = CircleShape,
              color = if (picked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable {
                  onReact(activeMessage, emoji)
                  selectedMessage = null
                },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(text = emoji, fontSize = 20.sp)
              }
            }
          }
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          WaMessageActionItem(
            icon = Icons.AutoMirrored.Rounded.Reply,
            label = stringResource(R.string.action_reply),
            onClick = {
              replyTarget = activeMessage
              selectedMessage = null
            },
          )
          WaMessageActionItem(
            icon = Icons.Rounded.ContentCopy,
            label = stringResource(R.string.action_copy),
            onClick = {
              val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              cm.setPrimaryClip(ClipData.newPlainText("ChitChat", activeMessage.text))
              selectedMessage = null
            },
          )
          WaMessageActionItem(
            icon = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            label = stringResource(if (isStarred) R.string.action_unstar else R.string.action_star),
            onClick = {
              onToggleStar(activeMessage.id)
              selectedMessage = null
            },
          )
          if (activeMessage.fromMe) {
            WaMessageActionItem(
              icon = Icons.Rounded.Delete,
              label = stringResource(R.string.action_delete),
              tint = MaterialTheme.colorScheme.error,
              onClick = {
                pendingDeleteId = activeMessage.id
                selectedMessage = null
              },
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { selectedMessage = null }) {
          Text(stringResource(R.string.action_close))
        }
      },
    )
  }

  if (showContactInfo && chat != null) {
    AlertDialog(
      onDismissRequest = { showContactInfo = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          UserAvatar(name = chat.name, photoUrl = chat.avatarUrl, size = 46.dp, cornerRadius = 18.dp)
          Spacer(modifier = Modifier.width(12.dp))
          Column {
            Text(chat.name, style = MaterialTheme.typography.titleMedium)
            if (chat.phone.isNotBlank()) {
              Text("+${chat.phone}", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
            }
          }
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = if (chat.isGroup) "WhatsApp Group" else "WhatsApp Linked Chat",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          WaMessageActionItem(
            icon = Icons.Rounded.PushPin,
            label = stringResource(if (chat.pinned) R.string.action_unpin else R.string.action_pin),
            onClick = { onToggleFlag(ConversationFlag.PINNED, !chat.pinned) },
          )
          WaMessageActionItem(
            icon = Icons.Rounded.NotificationsOff,
            label = stringResource(if (chat.muted) R.string.action_unmute else R.string.action_mute),
            onClick = { onToggleFlag(ConversationFlag.MUTED, !chat.muted) },
          )
        }
      },
      confirmButton = {
        TextButton(onClick = { showContactInfo = false }) {
          Text(stringResource(R.string.action_close))
        }
      },
    )
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("conversation_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
          }
        },
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .clip(RoundedCornerShape(12.dp))
              .clickable(enabled = chat != null) { showContactInfo = true },
          ) {
            UserAvatar(name = chatTitle, photoUrl = chat?.avatarUrl, size = 38.dp, cornerRadius = 14.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(chatTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              val subtitle = when {
                chat?.typing == true -> stringResource(R.string.status_typing)
                !isConnected -> stringResource(R.string.bridge_state_disconnected)
                chat?.isGroup == true -> "WhatsApp group"
                else -> stringResource(R.string.linked_device_badge)
              }
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (chat?.typing != true && isConnected) {
                  Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(11.dp))
                  Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                  text = subtitle,
                  style = MaterialTheme.typography.labelSmall,
                  fontStyle = if (chat?.typing == true) FontStyle.Italic else FontStyle.Normal,
                  color = if (!isConnected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
        },
        actions = {
          IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.action_search))
          }
          IconButton(onClick = { if (chat != null) showContactInfo = true }) {
            Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.action_contact_info))
          }
        },
      )
    },
    bottomBar = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .navigationBarsPadding()
          .imePadding(),
      ) {
        AnimatedVisibility(visible = showEmojiRow, enter = expandVertically(), exit = shrinkVertically()) {
          Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              quickEmojis.forEach { emoji ->
                Surface(
                  shape = CircleShape,
                  color = Color.Transparent,
                  modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable {
                      if (draft.length + emoji.length <= 4000) {
                        draft += emoji
                        onDraftChanged(draft)
                      }
                    },
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(text = emoji, fontSize = 20.sp)
                  }
                }
              }
            }
          }
        }

        AnimatedVisibility(visible = replyTarget != null, enter = expandVertically(), exit = shrinkVertically()) {
          val reply = replyTarget
          if (reply != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier = Modifier
                    .width(3.dp)
                    .height(32.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = if (reply.fromMe) "You" else reply.senderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(reply.text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { replyTarget = null }) {
                  Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }

        WaComposerBar(
          value = draft,
          onValueChange = {
            if (it.length <= 4000) {
              draft = it
              onDraftChanged(it)
            }
          },
          enabled = isConnected,
          enterToSend = preferences.enterToSend,
          onToggleEmoji = { showEmojiRow = !showEmojiRow },
          onSend = {
            val outgoing = draft.trim()
            if (outgoing.isNotEmpty()) {
              onSendMessage(outgoing, replyTarget)
              draft = ""
              replyTarget = null
              showEmojiRow = false
            }
          },
        )
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(wallpaperColor)
        .padding(innerPadding),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = showSearch) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.search_messages_placeholder)) },
            singleLine = true,
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { searchQuery = "" }) {
                  Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
                }
              }
            },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 8.dp),
          )
        }

        when {
          isLoading && visibleMessages.isEmpty() -> ExpressiveLoadingBox()
          visibleMessages.isEmpty() -> EmptyStateView(
            icon = Icons.Rounded.Lock,
            title = stringResource(R.string.empty_messages_title),
            body = stringResource(R.string.empty_messages_body),
          )
          else -> {
            LazyColumn(
              state = listState,
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              items(items = visibleMessages.indices.toList(), key = { visibleMessages[it].id }) { index ->
                val message = visibleMessages[index]
                val prev = if (index > 0) visibleMessages[index - 1] else null
                val currentDay = dayLabelMillis(message.timestamp)
                val showDateHeader = currentDay.isNotEmpty() && currentDay != dayLabelMillis(prev?.timestamp ?: 0L)
                val isStarred = "$chatJid:${message.id}" in preferences.starredMessageIds

                Column(modifier = Modifier.animateItem()) {
                  if (showDateHeader) {
                    Box(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                      contentAlignment = Alignment.Center,
                    ) {
                      Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(
                          text = currentDay,
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                      }
                    }
                  }
                  WaMessageBubble(
                    message = message,
                    showSenderLabel = chat?.isGroup == true && !message.fromMe,
                    isStarred = isStarred,
                    textSize = messageTextSize,
                    showReadTicks = preferences.readReceipts,
                    onLongPress = { selectedMessage = message },
                  )
                }
              }
            }
          }
        }
      }

      if (showScrollDown) {
        SmallFloatingActionButton(
          onClick = {
            scope.launch {
              if (visibleMessages.isNotEmpty()) listState.animateScrollToItem(visibleMessages.lastIndex)
            }
          },
          containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 14.dp, bottom = 14.dp),
        ) {
          Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Scroll down")
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WaMessageBubble(
  message: WaMessage,
  showSenderLabel: Boolean,
  isStarred: Boolean,
  textSize: androidx.compose.ui.unit.TextUnit,
  showReadTicks: Boolean,
  onLongPress: () -> Unit,
) {
  val bubbleColor = if (message.fromMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
  val textColor = if (message.fromMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
  val shape = if (message.fromMe) {
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
  } else {
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (message.fromMe) Alignment.End else Alignment.Start,
  ) {
    Surface(
      shape = shape,
      color = bubbleColor,
      modifier = Modifier
        .widthIn(max = 304.dp)
        .clip(shape)
        .combinedClickable(onClick = {}, onLongClick = onLongPress)
        .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
    ) {
      Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
        if (showSenderLabel && message.senderName.isNotBlank()) {
          Text(
            text = message.senderName,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 2.dp),
          )
        }
        if (!message.replyToText.isNullOrBlank()) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = textColor.copy(alpha = 0.12f),
            modifier = Modifier.padding(bottom = 6.dp),
          ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
              Text(
                text = message.replyToSender.orEmpty().ifBlank { "Quoted" },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = textColor,
              )
              Text(
                text = message.replyToText,
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        Text(
          text = message.text,
          style = MaterialTheme.typography.bodyLarge.copy(fontSize = textSize),
          color = textColor,
        )
        Row(
          modifier = Modifier
            .align(Alignment.End)
            .padding(top = 3.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          if (isStarred) {
            Icon(Icons.Rounded.Star, contentDescription = null, tint = textColor.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
          }
          val time = formatMillisMessageTime(message.timestamp)
          if (time.isNotEmpty()) {
            Text(text = time, style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.72f))
          }
          if (message.fromMe) {
            val isRead = message.status == "read"
            val isDelivered = message.status == "delivered" || isRead
            Icon(
              imageVector = if (isDelivered) Icons.Rounded.DoneAll else Icons.Rounded.Done,
              contentDescription = null,
              tint = if (showReadTicks && isRead) Color(0xFFB3E5FC) else textColor.copy(alpha = 0.72f),
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }
    }

    if (message.reactions.isNotEmpty()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
      ) {
        Text(
          text = message.reactions.values.distinct().joinToString(" "),
          fontSize = 13.sp,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
      }
    }
  }
}

@Composable
private fun WaComposerBar(
  value: String,
  onValueChange: (String) -> Unit,
  enabled: Boolean,
  enterToSend: Boolean,
  onToggleEmoji: () -> Unit,
  onSend: () -> Unit,
) {
  val canSend = enabled && value.trim().isNotEmpty()
  val sendScale by animateFloatAsState(
    targetValue = if (canSend) 1f else 0.9f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
    label = "send_scale",
  )

  Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      IconButton(onClick = onToggleEmoji, enabled = enabled, modifier = Modifier.testTag("emoji_toggle_button")) {
        Icon(Icons.Rounded.Mood, contentDescription = "Emoji", tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        placeholder = { Text(stringResource(R.string.message_placeholder)) },
        maxLines = 5,
        keyboardOptions = KeyboardOptions(imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default),
        keyboardActions = KeyboardActions(onSend = { if (enterToSend) onSend() }),
        shape = RoundedCornerShape(26.dp),
        colors = OutlinedTextFieldDefaults.colors(
          focusedContainerColor = MaterialTheme.colorScheme.surface,
          unfocusedContainerColor = MaterialTheme.colorScheme.surface,
          focusedBorderColor = MaterialTheme.colorScheme.primary,
          unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
          .weight(1f)
          .testTag("message_input_field"),
      )
      Spacer(modifier = Modifier.width(6.dp))
      FilledIconButton(
        onClick = onSend,
        enabled = canSend,
        shape = RoundedCornerShape(18.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = Modifier
          .size(50.dp)
          .scale(sendScale)
          .testTag("send_message_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.action_send), modifier = Modifier.size(21.dp))
      }
    }
  }
}

@Composable
private fun WaMessageActionItem(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tint: Color = MaterialTheme.colorScheme.primary,
  onClick: () -> Unit,
) {
  Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, onClick = onClick, modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 11.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

private fun dayLabelMillis(millis: Long): String {
  if (millis <= 0L) return ""
  val date = Date(millis)
  val now = Calendar.getInstance()
  val target = Calendar.getInstance().apply { time = date }
  return when {
    now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
      now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) -> "Today"
    now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
      now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 -> "Yesterday"
    else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(date)
  }
}
