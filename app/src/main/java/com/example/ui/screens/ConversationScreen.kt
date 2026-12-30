package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.core.content.ContextCompat
import com.example.R
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.MediaIoHelper
import com.example.bridge.VoiceNoteRecorder
import com.example.bridge.WaChannel
import com.example.bridge.WaChat
import com.example.bridge.WaMessage
import com.example.bridge.WaSticker
import com.example.data.ChatPreferences
import com.example.data.ConversationFlag
import com.example.ui.components.EmojiStickerPanel
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar
import com.example.ui.components.WaMediaContent
import com.example.ui.components.formatDuration
import com.example.ui.components.formatMillisMessageTime
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val reactionOptions = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
  chatJid: String,
  chat: WaChat?,
  channel: WaChannel?,
  stickers: List<WaSticker>,
  myLinkedId: String,
  messages: List<WaMessage>,
  isLoading: Boolean,
  isConnected: Boolean,
  preferences: ChatPreferences,
  initialDraft: String,
  resolveMediaUrl: (String?) -> String?,
  onDraftChanged: (String) -> Unit,
  onBack: () -> Unit,
  onSendMessage: (String, WaMessage?) -> Unit,
  onSendMedia: (mediaType: String, base64: String?, stickerId: String?, mimeType: String?, caption: String?, fileName: String?, ptt: Boolean, replyTo: WaMessage?) -> Unit,
  onUploadAndSendSticker: (base64: String, replyTo: WaMessage?) -> Unit,
  onDeleteSticker: ((WaSticker) -> Unit)? = null,
  onDeleteMessage: (String) -> Unit,
  onReact: (WaMessage, String) -> Unit,
  onToggleStar: (String) -> Unit,
  onToggleFlag: (ConversationFlag, Boolean) -> Unit,
  onToggleFollowChannel: ((WaChannel) -> Unit)? = null,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val isChannel = chatJid.endsWith("@newsletter") || channel != null
  val canCompose = isConnected && (!isChannel || channel?.isAdmin == true)

  var draft by remember(chatJid) { mutableStateOf(initialDraft) }
  var replyTarget by remember { mutableStateOf<WaMessage?>(null) }
  var selectedMessage by remember { mutableStateOf<WaMessage?>(null) }
  var pendingDeleteId by remember { mutableStateOf<String?>(null) }
  var showSearch by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf("") }
  var showEmojiPanel by remember { mutableStateOf(false) }
  var showAttachMenu by remember { mutableStateOf(false) }
  var showContactInfo by remember { mutableStateOf(false) }
  var playingAudioUrl by remember { mutableStateOf<String?>(null) }
  var isRecording by remember { mutableStateOf(false) }
  var recordingSeconds by remember { mutableIntStateOf(0) }

  val audioPlayer = remember { InlineAudioPlayer() }
  val recorder = remember(context) { VoiceNoteRecorder(context) }

  DisposableEffect(Unit) {
    onDispose {
      audioPlayer.stop()
      recorder.stopAndDiscard()
    }
  }

  LaunchedEffect(isRecording) {
    if (isRecording) {
      recordingSeconds = 0
      while (isRecording) {
        delay(1000L)
        recordingSeconds += 1
      }
    }
  }

  val visualMediaPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        MediaIoHelper.readUriPayload(context, uri, "image").onSuccess { payload ->
          onSendMedia(payload.mediaType, payload.base64, null, payload.mimeType, draft.trim().ifBlank { null }, payload.fileName, false, replyTarget)
          if (draft.isNotBlank()) draft = ""
          replyTarget = null
        }
      }
    }
  }

  val stickerPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        MediaIoHelper.readUriPayload(context, uri, "sticker").onSuccess { payload ->
          onUploadAndSendSticker(payload.base64, replyTarget)
          replyTarget = null
          showEmojiPanel = false
        }
      }
    }
  }

  val filePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        MediaIoHelper.readUriPayload(context, uri, "document").onSuccess { payload ->
          onSendMedia(payload.mediaType, payload.base64, null, payload.mimeType, draft.trim().ifBlank { null }, payload.fileName, false, replyTarget)
          if (draft.isNotBlank()) draft = ""
          replyTarget = null
        }
      }
    }
  }

  val audioPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      isRecording = recorder.start()
    }
  }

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

  val chatTitle = when {
    isChannel -> channel?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
    else -> chat?.name ?: chatJid.substringBefore("@").ifBlank { "WhatsApp Chat" }
  }
  val headerAvatar = resolveMediaUrl(if (isChannel) channel?.avatarUrl else chat?.avatarUrl)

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
          if (canCompose) {
            WaMessageActionItem(
              icon = Icons.AutoMirrored.Rounded.Reply,
              label = stringResource(R.string.action_reply),
              onClick = {
                replyTarget = activeMessage
                selectedMessage = null
              },
            )
          }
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
          if (activeMessage.fromMe && canCompose) {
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

  if (showContactInfo) {
    AlertDialog(
      onDismissRequest = { showContactInfo = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          UserAvatar(name = chatTitle, photoUrl = headerAvatar, size = 46.dp, cornerRadius = 18.dp)
          Spacer(modifier = Modifier.width(12.dp))
          Column {
            Text(chatTitle, style = MaterialTheme.typography.titleMedium)
            if (!isChannel && !chat?.phone.isNullOrBlank()) {
              Text("+${chat?.phone}", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
            } else if (isChannel && (channel?.subscribers ?: 0L) > 0L) {
              Text("${channel?.subscribers} followers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
          }
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (isChannel) {
            if (!channel?.description.isNullOrBlank()) {
              Text(channel?.description.orEmpty(), style = MaterialTheme.typography.bodySmall)
            }
            Text(
              text = if (channel?.isAdmin == true) "Role: Admin (can post updates)" else "Role: Follower (read-only)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (channel != null && onToggleFollowChannel != null) {
              Button(
                onClick = {
                  onToggleFollowChannel(channel)
                  showContactInfo = false
                },
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(stringResource(if (channel.following) R.string.channel_unfollow else R.string.channel_follow))
              }
            }
          } else if (chat != null) {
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
              .clickable { showContactInfo = true },
          ) {
            UserAvatar(name = chatTitle, photoUrl = headerAvatar, size = 38.dp, cornerRadius = 14.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(chatTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              val subtitle = when {
                isChannel -> if (channel?.isAdmin == true) {
                  "Channel · Admin"
                } else {
                  if ((channel?.subscribers ?: 0L) > 0L) "${channel?.subscribers} followers" else "WhatsApp Channel"
                }
                chat?.typing == true -> stringResource(R.string.status_typing)
                !isConnected -> stringResource(R.string.bridge_state_disconnected)
                chat?.isGroup == true -> "WhatsApp group"
                else -> stringResource(R.string.linked_device_badge)
              }
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isChannel && chat?.typing != true && isConnected) {
                  Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(11.dp))
                  Spacer(modifier = Modifier.width(3.dp))
                } else if (isChannel) {
                  Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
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
          IconButton(onClick = { showContactInfo = true }) {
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
        if (isChannel && channel?.isAdmin != true) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.channel_readonly_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else {
          AnimatedVisibility(visible = showEmojiPanel, enter = expandVertically(), exit = shrinkVertically()) {
            EmojiStickerPanel(
              stickers = stickers,
              resolveUrl = resolveMediaUrl,
              onEmojiPicked = { emoji ->
                if (draft.length + emoji.length <= 4000) {
                  draft += emoji
                  onDraftChanged(draft)
                }
              },
              onStickerPicked = { sticker ->
                onSendMedia("sticker", null, sticker.id, sticker.mimeType, null, null, false, replyTarget)
                replyTarget = null
              },
              onAddStickerClick = {
                stickerPicker.launch(arrayOf("image/webp", "image/*"))
              },
              onDeleteSticker = onDeleteSticker,
            )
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
            enabled = canCompose,
            enterToSend = preferences.enterToSend,
            isRecording = isRecording,
            recordingSeconds = recordingSeconds,
            showAttachMenu = showAttachMenu,
            onAttachMenuDismiss = { showAttachMenu = false },
            onToggleAttach = { showAttachMenu = !showAttachMenu },
            onPickPhotoVideo = {
              showAttachMenu = false
              visualMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onPickSticker = {
              showAttachMenu = false
              stickerPicker.launch(arrayOf("image/webp"))
            },
            onPickAudioOrDoc = {
              showAttachMenu = false
              filePicker.launch(arrayOf("audio/*", "application/*", "image/*"))
            },
            onToggleEmoji = { showEmojiPanel = !showEmojiPanel },
            onStartVoiceRecord = {
              val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
              if (granted) {
                isRecording = recorder.start()
              } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
              }
            },
            onCancelVoiceRecord = {
              isRecording = false
              recorder.stopAndDiscard()
            },
            onSendVoiceRecord = {
              isRecording = false
              val result = recorder.stopAndGetFile() ?: return@WaComposerBar
              val (file, _, mimeType) = result
              val isOpusOgg = mimeType.contains("ogg", ignoreCase = true)
              scope.launch {
                val base64 = MediaIoHelper.encodeFileBase64(file)
                file.delete()
                onSendMedia(
                  if (isOpusOgg) "voice" else "audio",
                  base64,
                  null,
                  mimeType,
                  null,
                  file.name,
                  isOpusOgg,
                  replyTarget,
                )
                replyTarget = null
              }
            },
            onSend = {
              val outgoing = draft.trim()
              if (outgoing.isNotEmpty()) {
                onSendMessage(outgoing, replyTarget)
                draft = ""
                replyTarget = null
                showEmojiPanel = false
              }
            },
          )
        }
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
            icon = if (isChannel) Icons.Rounded.Campaign else Icons.Rounded.Lock,
            title = if (isChannel) "No channel posts synced" else stringResource(R.string.empty_messages_title),
            body = if (isChannel) "Posts published to this WhatsApp channel will appear here." else stringResource(R.string.empty_messages_body),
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
                    fullMediaUrl = resolveMediaUrl(message.mediaUrl),
                    showSenderLabel = (chat?.isGroup == true || isChannel) && !message.fromMe,
                    isStarred = isStarred,
                    textSize = messageTextSize,
                    showReadTicks = preferences.readReceipts,
                    audioPlayer = audioPlayer,
                    playingUrl = playingAudioUrl,
                    onPlayingUrlChange = { playingAudioUrl = it },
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
  fullMediaUrl: String?,
  showSenderLabel: Boolean,
  isStarred: Boolean,
  textSize: androidx.compose.ui.unit.TextUnit,
  showReadTicks: Boolean,
  audioPlayer: InlineAudioPlayer,
  playingUrl: String?,
  onPlayingUrlChange: (String?) -> Unit,
  onLongPress: () -> Unit,
) {
  val isStickerOnly = message.mediaType == "sticker" && !fullMediaUrl.isNullOrBlank()
  val bubbleColor = when {
    isStickerOnly -> Color.Transparent
    message.fromMe -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.surfaceContainerHigh
  }
  val textColor = when {
    isStickerOnly -> MaterialTheme.colorScheme.onSurfaceVariant
    message.fromMe -> MaterialTheme.colorScheme.onPrimary
    else -> MaterialTheme.colorScheme.onSurface
  }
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
      Column(modifier = Modifier.padding(horizontal = if (isStickerOnly) 4.dp else 12.dp, vertical = if (isStickerOnly) 4.dp else 8.dp)) {
        if (showSenderLabel && !isStickerOnly && message.senderName.isNotBlank()) {
          Text(
            text = message.senderName,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 2.dp),
          )
        }
        if (!message.replyToText.isNullOrBlank() && !isStickerOnly) {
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
        if (message.mediaType != "text" && message.mediaType != "location" && message.mediaType != "contact") {
          WaMediaContent(
            message = message,
            fullMediaUrl = fullMediaUrl,
            textColor = textColor,
            audioPlayer = audioPlayer,
            playingUrl = playingUrl,
            onPlayingUrlChange = onPlayingUrlChange,
          )
        }
        if (!isStickerOnly && message.text.isNotBlank() &&
          !(message.mediaType in listOf("voice", "audio", "document") && message.text in listOf("Voice note", "Audio", message.fileName))
        ) {
          Text(
            text = message.text,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = textSize),
            color = textColor,
          )
        }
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
  isRecording: Boolean,
  recordingSeconds: Int,
  showAttachMenu: Boolean,
  onAttachMenuDismiss: () -> Unit,
  onToggleAttach: () -> Unit,
  onPickPhotoVideo: () -> Unit,
  onPickSticker: () -> Unit,
  onPickAudioOrDoc: () -> Unit,
  onToggleEmoji: () -> Unit,
  onStartVoiceRecord: () -> Unit,
  onCancelVoiceRecord: () -> Unit,
  onSendVoiceRecord: () -> Unit,
  onSend: () -> Unit,
) {
  val hasText = value.trim().isNotEmpty()
  val sendScale by animateFloatAsState(
    targetValue = if (hasText || isRecording) 1f else 0.94f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
    label = "send_scale",
  )

  Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
    if (isRecording) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onCancelVoiceRecord, modifier = Modifier.testTag("cancel_voice_button")) {
          Icon(Icons.Rounded.Delete, contentDescription = "Cancel recording", tint = MaterialTheme.colorScheme.error)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.weight(1f),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
            Text(
              text = "Recording ${formatDuration(recordingSeconds)}",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              fontFamily = FontFamily.Monospace,
            )
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        FilledIconButton(
          onClick = onSendVoiceRecord,
          shape = RoundedCornerShape(18.dp),
          colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .size(50.dp)
            .testTag("send_voice_button"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.action_stop_send_voice), modifier = Modifier.size(21.dp))
        }
      }
    } else {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        IconButton(onClick = onToggleEmoji, enabled = enabled, modifier = Modifier.testTag("emoji_toggle_button")) {
          Icon(Icons.Rounded.Mood, contentDescription = "Emoji and stickers", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(
          value = value,
          onValueChange = onValueChange,
          enabled = enabled,
          placeholder = { Text(stringResource(R.string.message_placeholder)) },
          maxLines = 5,
          trailingIcon = {
            Box {
              IconButton(onClick = onToggleAttach, enabled = enabled, modifier = Modifier.testTag("attach_media_button")) {
                Icon(Icons.Rounded.AttachFile, contentDescription = stringResource(R.string.action_attach_media), modifier = Modifier.size(20.dp))
              }
              DropdownMenu(expanded = showAttachMenu, onDismissRequest = onAttachMenuDismiss) {
                DropdownMenuItem(
                  text = { Text("Photo / Video") },
                  leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                  onClick = onPickPhotoVideo,
                )
                DropdownMenuItem(
                  text = { Text("Sticker (.webp)") },
                  leadingIcon = { Icon(Icons.Rounded.StickyNote2, contentDescription = null) },
                  onClick = onPickSticker,
                )
                DropdownMenuItem(
                  text = { Text("Audio / File") },
                  leadingIcon = { Icon(Icons.Rounded.AudioFile, contentDescription = null) },
                  onClick = onPickAudioOrDoc,
                )
              }
            }
          },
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
          onClick = {
            if (hasText) onSend() else onStartVoiceRecord()
          },
          enabled = enabled,
          shape = RoundedCornerShape(18.dp),
          colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .size(50.dp)
            .scale(sendScale)
            .testTag(if (hasText) "send_message_button" else "record_voice_button"),
        ) {
          Icon(
            imageVector = if (hasText) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.Mic,
            contentDescription = stringResource(if (hasText) R.string.action_send else R.string.action_record_voice),
            modifier = Modifier.size(21.dp),
          )
        }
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
