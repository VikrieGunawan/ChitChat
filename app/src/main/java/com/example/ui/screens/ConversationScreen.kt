package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.MediaIoHelper
import com.example.bridge.VoiceNoteRecorder
import com.example.bridge.WaChannel
import androidx.compose.ui.layout.ContentScale
import coil.compose.SubcomposeAsyncImage
import com.example.bridge.WaChannelPreview
import com.example.bridge.WaChat
import com.example.bridge.WaLinkPreview
import com.example.bridge.WaMessage
import com.example.bridge.WaSticker
import com.example.data.ChatPreferences
import com.example.data.ConversationFlag
import com.example.ui.components.DetectedLink
import com.example.ui.components.DetectedLinkKind
import com.example.ui.components.EmojiStickerPanel
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.FullscreenImageViewerDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.extractYouTubeVideoId
import com.example.ui.components.findAllLinkMatches
import com.example.ui.components.isVideoPlatformUrl
import com.example.ui.components.WaMediaContent
import com.example.ui.components.extractLinkHost
import com.example.ui.components.extractSupportedLink
import com.example.ui.components.formatDuration
import com.example.ui.components.formatFollowerCount
import com.example.ui.components.formatLastSeenMillis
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
  onSendMedia: (mediaType: String, base64: String?, stickerId: String?, mimeType: String?, caption: String?, fileName: String?, ptt: Boolean, replyTo: WaMessage?, durationSeconds: Int, width: Int, height: Int, thumbnailBase64: String?) -> Unit,
  onUploadAndSendSticker: (base64: String, replyTo: WaMessage?) -> Unit,
  onDeleteSticker: ((WaSticker) -> Unit)? = null,
  onDeleteMessage: (String) -> Unit,
  onReact: (WaMessage, String) -> Unit,
  onToggleStar: (String) -> Unit,
  onOpenContactInfo: () -> Unit,
  downloadingMediaIds: Set<String> = emptySet(),
  onDownloadMedia: (WaMessage) -> Unit = {},
  onDownloadHdMedia: (WaMessage) -> Unit = {},
  initialUnreadCount: Int = 0,
  onRetryPending: (WaMessage) -> Unit = {},
  onFetchLinkPreview: (String, (WaLinkPreview?) -> Unit) -> Unit = { _, _ -> },
  onFetchChannelPreview: (String, (WaChannelPreview?) -> Unit) -> Unit = { _, _ -> },
  onOpenChannel: (String) -> Unit = {},
  onOpenContactByPhone: (String) -> Unit = {},
  onSaveSticker: (WaMessage) -> Unit = {},
  onToggleMuteChannel: () -> Unit = {},
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val isChannel = chatJid.endsWith("@newsletter") || channel != null
  val canCompose = !isChannel || channel?.isAdmin == true

  var draft by remember(chatJid) { mutableStateOf(initialDraft) }
  var replyTarget by remember { mutableStateOf<WaMessage?>(null) }
  var selectedMessage by remember { mutableStateOf<WaMessage?>(null) }
  var infoMessage by remember { mutableStateOf<WaMessage?>(null) }
  var pendingDeleteId by remember { mutableStateOf<String?>(null) }
  var showSearch by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf("") }
  var showEmojiPanel by remember { mutableStateOf(false) }
  var showAttachMenu by remember { mutableStateOf(false) }
  var playingAudioUrl by remember { mutableStateOf<String?>(null) }
  var isRecording by remember { mutableStateOf(false) }
  var recordingSeconds by remember { mutableIntStateOf(0) }
  var openHeaderAvatar by remember { mutableStateOf(false) }
  var highlightedMessageId by remember(chatJid) { mutableStateOf<String?>(null) }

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

  var unreadAnchorKey by remember(chatJid) { mutableStateOf<String?>(null) }
  var unreadAnchorCount by remember(chatJid) { mutableIntStateOf(0) }
  val clearUnreadDivider = {
    unreadAnchorKey = null
    unreadAnchorCount = 0
  }

  val visualMediaPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        MediaIoHelper.readUriPayload(context, uri, "image").onSuccess { payload ->
          onSendMedia(
            payload.mediaType,
            payload.base64,
            null,
            payload.mimeType,
            draft.trim().ifBlank { null },
            payload.fileName,
            false,
            replyTarget,
            payload.durationSeconds,
            payload.width,
            payload.height,
            payload.thumbnailBase64,
          )
          clearUnreadDivider()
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
          clearUnreadDivider()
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
          onSendMedia(
            payload.mediaType,
            payload.base64,
            null,
            payload.mimeType,
            draft.trim().ifBlank { null },
            payload.fileName,
            false,
            replyTarget,
            payload.durationSeconds,
            payload.width,
            payload.height,
            payload.thumbnailBase64,
          )
          clearUnreadDivider()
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
    val filtered = if (needle.isEmpty()) messages else messages.filter { it.text.lowercase().contains(needle) }
    filtered.distinctBy { it.localKey.ifBlank { it.id } }
  }
  val reversedMessages = remember(visibleMessages) { visibleMessages.asReversed() }
  var didInitialScroll by remember(chatJid) { mutableStateOf(false) }

  LaunchedEffect(chatJid, visibleMessages.size, initialUnreadCount, searchQuery) {
    if (searchQuery.isNotBlank() || visibleMessages.isEmpty()) return@LaunchedEffect
    if (!didInitialScroll) {
      if (initialUnreadCount > 0) {
        val incomingIndices = visibleMessages.indices.filter { !visibleMessages[it].fromMe }
        val targetOriginalIdx = if (incomingIndices.isNotEmpty()) {
          val pickFrom = (incomingIndices.size - initialUnreadCount).coerceAtLeast(0)
          incomingIndices[pickFrom]
        } else {
          (visibleMessages.size - initialUnreadCount).coerceIn(0, visibleMessages.lastIndex)
        }
        val targetMsg = visibleMessages[targetOriginalIdx]
        unreadAnchorKey = targetMsg.localKey.ifBlank { targetMsg.id }
        unreadAnchorCount = initialUnreadCount
        val revIdx = (visibleMessages.lastIndex - targetOriginalIdx).coerceIn(0, reversedMessages.lastIndex)
        listState.scrollToItem(revIdx)
      }
      didInitialScroll = true
    }
  }

  val showScrollDown by remember {
    derivedStateOf {
      listState.firstVisibleItemIndex > 1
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
  if (openHeaderAvatar && !headerAvatar.isNullOrBlank()) {
    FullscreenImageViewerDialog(
      imageUrl = headerAvatar,
      contentDescription = chatTitle,
      onDismiss = { openHeaderAvatar = false },
    )
  }
  val prevCount = remember(chatJid) { mutableIntStateOf(messages.size) }
  val prevLatestId = remember(chatJid) { mutableStateOf(messages.lastOrNull()?.id) }
  LaunchedEffect(messages.size, messages.lastOrNull()?.id) {
    val latestId = messages.lastOrNull()?.id
    val hasNewMessage = messages.size > prevCount.intValue || (latestId != null && latestId != prevLatestId.value)
    if (didInitialScroll && hasNewMessage && listState.firstVisibleItemIndex <= 2 && searchQuery.isBlank()) {
      listState.animateScrollToItem(0)
    }
    prevCount.intValue = messages.size
    prevLatestId.value = latestId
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

  val detailMessage = infoMessage
  if (detailMessage != null) {
    val fullDate = remember(detailMessage.timestamp) {
      if (detailMessage.timestamp > 0L) {
        SimpleDateFormat("EEE, MMM d, yyyy · HH:mm:ss", Locale.getDefault()).format(Date(detailMessage.timestamp))
      } else {
        "-"
      }
    }
    AlertDialog(
      onDismissRequest = { infoMessage = null },
      icon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
      title = { Text(stringResource(R.string.message_info_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              MessageInfoLine("Sender", if (detailMessage.fromMe) "You" else detailMessage.senderName.ifBlank { chatTitle })
              MessageInfoLine("Time", fullDate)
              MessageInfoLine("Type", detailMessage.mediaType.replaceFirstChar { it.uppercase() })
              if (detailMessage.fromMe) {
                MessageInfoLine("Status", detailMessage.status.replaceFirstChar { it.uppercase() })
              }
              if (detailMessage.width > 0 && detailMessage.height > 0) {
                MessageInfoLine("Resolution", "${detailMessage.width} × ${detailMessage.height}")
              }
              if (detailMessage.durationSeconds > 0) {
                MessageInfoLine("Duration", formatDuration(detailMessage.durationSeconds))
              }
              if (detailMessage.mediaSize > 0L) {
                val kb = detailMessage.mediaSize / 1024.0
                val sizeLabel = if (kb >= 1024.0) "%.2f MB".format(kb / 1024.0) else "%.0f KB".format(kb)
                MessageInfoLine("Size", sizeLabel)
              }
              if (!detailMessage.fileName.isNullOrBlank()) {
                MessageInfoLine("File", detailMessage.fileName)
              }
              if (!detailMessage.mimeType.isNullOrBlank()) {
                MessageInfoLine("MIME", detailMessage.mimeType)
              }
              if (detailMessage.reactions.isNotEmpty()) {
                MessageInfoLine("Reactions", detailMessage.reactions.values.distinct().joinToString(" "))
              }
              MessageInfoLine("ID", detailMessage.id.take(24))
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { infoMessage = null }) {
          Text(stringResource(R.string.action_close))
        }
      },
    )
  }

  val activeMessage = selectedMessage
  if (activeMessage != null) {
    val starKey = "$chatJid:${activeMessage.id}"
    val isStarred = starKey in preferences.starredMessageIds || activeMessage.starred
    val detectedLink = remember(activeMessage.id, activeMessage.text) {
      extractSupportedLink(activeMessage.text)
    }
    val hasCopyableText = !activeMessage.isEncryptedNotice && !activeMessage.isViewOnce &&
      activeMessage.text.isNotBlank() && !isMediaPlaceholderText(activeMessage)
    val needsMediaDownload = activeMessage.mediaType != "text" &&
      !activeMessage.mediaDownloaded && !activeMessage.fromMe
    val needsHdDownload = activeMessage.hasHd && !activeMessage.hdMediaDownloaded &&
      !activeMessage.hdMediaId.isNullOrBlank()
    val snippetText = when {
      activeMessage.isEncryptedNotice || activeMessage.isViewOnce -> activeMessage.text.ifBlank { "Open in WhatsApp" }
      hasCopyableText -> activeMessage.text
      activeMessage.mediaType == "sticker" -> "Sticker"
      activeMessage.mediaType == "image" -> "Photo"
      activeMessage.mediaType == "video" -> "Video"
      activeMessage.mediaType == "voice" -> "Voice note"
      activeMessage.mediaType == "audio" -> "Audio"
      activeMessage.mediaType == "document" -> activeMessage.fileName ?: "Document"
      else -> activeMessage.mediaType.replaceFirstChar { it.uppercase() }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { selectedMessage = null },
      sheetState = sheetState,
      shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp)
          .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier = Modifier
                .width(3.5.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.primary),
            )
            Column(modifier = Modifier.weight(1f)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = if (activeMessage.fromMe) "You" else activeMessage.senderName.ifBlank { chatTitle },
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = formatMillisMessageTime(activeMessage.timestamp),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = snippetText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Surface(
          shape = RoundedCornerShape(26.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
          ) {
            reactionOptions.forEach { emoji ->
              val picked = activeMessage.reactions[myLinkedId] == emoji
              Surface(
                shape = CircleShape,
                color = if (picked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .size(44.dp)
                  .clip(CircleShape)
                  .clickable {
                    onReact(activeMessage, emoji)
                    selectedMessage = null
                  },
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(text = emoji, fontSize = 23.sp)
                }
              }
            }
          }
        }

        if (activeMessage.mediaType == "sticker") {
          Surface(
            onClick = {
              onSaveSticker(activeMessage)
              selectedMessage = null
            },
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("message_action_save_sticker"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                modifier = Modifier.size(42.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.StickyNote2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.action_save_sticker),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                  text = "Save static or animated .webp sticker to ChitChat",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (canCompose) {
            MessageQuickPill(
              icon = Icons.AutoMirrored.Rounded.Reply,
              label = stringResource(R.string.action_reply),
              active = false,
              modifier = Modifier.weight(1f),
              onClick = {
                replyTarget = activeMessage
                selectedMessage = null
              },
            )
          }
          if (hasCopyableText) {
            MessageQuickPill(
              icon = Icons.Rounded.ContentCopy,
              label = stringResource(R.string.action_copy),
              active = false,
              modifier = Modifier.weight(1f),
              onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ChitChat", activeMessage.text))
                android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                selectedMessage = null
              },
            )
          }
          MessageQuickPill(
            icon = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            label = stringResource(if (isStarred) R.string.action_unstar else R.string.action_star),
            active = isStarred,
            modifier = Modifier.weight(1f),
            onClick = {
              onToggleStar(activeMessage.id)
              selectedMessage = null
            },
          )
          MessageQuickPill(
            icon = Icons.Rounded.Info,
            label = "Info",
            active = false,
            modifier = Modifier.weight(1f),
            onClick = {
              infoMessage = activeMessage
              selectedMessage = null
            },
          )
        }

        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(vertical = 4.dp)) {
            if (hasCopyableText) {
              WaMessageActionItem(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.message_action_share),
                onClick = {
                  val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, activeMessage.text)
                  }
                  runCatching { context.startActivity(Intent.createChooser(share, "Share message")) }
                  selectedMessage = null
                },
              )
            }
            if (detectedLink != null) {
              WaMessageActionItem(
                icon = Icons.Rounded.Link,
                label = stringResource(R.string.message_action_copy_link),
                onClick = {
                  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  cm.setPrimaryClip(ClipData.newPlainText("ChitChat", detectedLink.url))
                  android.widget.Toast.makeText(context, "Link copied", android.widget.Toast.LENGTH_SHORT).show()
                  selectedMessage = null
                },
              )
            }
            if (needsMediaDownload) {
              WaMessageActionItem(
                icon = Icons.Rounded.Download,
                label = stringResource(R.string.message_action_download),
                onClick = {
                  onDownloadMedia(activeMessage)
                  selectedMessage = null
                },
              )
            }
            if (needsHdDownload) {
              WaMessageActionItem(
                icon = Icons.Rounded.Hd,
                label = stringResource(R.string.message_action_download_hd),
                onClick = {
                  onDownloadHdMedia(activeMessage)
                  selectedMessage = null
                },
              )
            }
            WaMessageActionItem(
              icon = Icons.Rounded.Info,
              label = stringResource(R.string.message_action_info),
              onClick = {
                infoMessage = activeMessage
                selectedMessage = null
              },
            )
            if (activeMessage.status == "failed" && activeMessage.fromMe) {
              WaMessageActionItem(
                icon = Icons.Rounded.ErrorOutline,
                label = stringResource(R.string.action_retry),
                onClick = {
                  onRetryPending(activeMessage)
                  selectedMessage = null
                },
              )
            }
            if (activeMessage.fromMe && canCompose && !activeMessage.id.startsWith("pending_")) {
              HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
              )
              WaMessageActionItem(
                icon = Icons.Rounded.Delete,
                label = "Delete for everyone",
                tint = MaterialTheme.colorScheme.error,
                onClick = {
                  pendingDeleteId = activeMessage.id
                  selectedMessage = null
                },
              )
            }
          }
        }
      }
    }
  }

  if (showAttachMenu) {
    val attachSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showAttachMenu = false },
      sheetState = attachSheetState,
      shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
          text = "Share attachment",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
          AttachSheetTile(
            icon = Icons.Rounded.PhotoLibrary,
            label = "Gallery",
            containerColor = Color(0xFFE3F2FD),
            iconColor = Color(0xFF1565C0),
            testTag = "attach_gallery_tile",
            onClick = {
              showAttachMenu = false
              visualMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
          )
          AttachSheetTile(
            icon = Icons.Rounded.Description,
            label = "Document",
            containerColor = Color(0xFFEDE7F6),
            iconColor = Color(0xFF5E35B1),
            testTag = "attach_document_tile",
            onClick = {
              showAttachMenu = false
              filePicker.launch(arrayOf("*/*"))
            },
          )
          AttachSheetTile(
            icon = Icons.Rounded.AudioFile,
            label = "Audio",
            containerColor = Color(0xFFFFF3E0),
            iconColor = Color(0xFFE65100),
            testTag = "attach_audio_tile",
            onClick = {
              showAttachMenu = false
              filePicker.launch(arrayOf("audio/*"))
            },
          )
          AttachSheetTile(
            icon = Icons.Rounded.StickyNote2,
            label = "Sticker",
            containerColor = Color(0xFFE0F2F1),
            iconColor = Color(0xFF00796B),
            testTag = "attach_sticker_tile",
            onClick = {
              showAttachMenu = false
              stickerPicker.launch(arrayOf("image/webp", "image/*"))
            },
          )
        }
      }
    }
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
            modifier = Modifier.clip(RoundedCornerShape(12.dp)),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(14.dp))
                .then(
                  if (!headerAvatar.isNullOrBlank()) {
                    Modifier
                      .clickable { openHeaderAvatar = true }
                      .testTag("conversation_header_avatar")
                  } else {
                    Modifier.clickable { onOpenContactInfo() }
                  }
                ),
            ) {
              UserAvatar(
                name = chatTitle,
                photoUrl = headerAvatar,
                size = 38.dp,
                cornerRadius = 14.dp,
                isGroup = chat?.isGroup == true,
                isChannel = isChannel,
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenContactInfo() }
                .padding(vertical = 2.dp, horizontal = 2.dp)
                .testTag("conversation_header_profile"),
            ) {
            val subtitle: String? = when {
              isChannel -> if (channel?.isAdmin == true) {
                "Channel · Admin"
              } else {
                if ((channel?.subscribers ?: 0L) > 0L) "${channel?.subscribers} followers" else "WhatsApp Channel"
              }
              chat?.typing == true -> stringResource(R.string.status_typing)
              !isConnected -> stringResource(R.string.bridge_state_disconnected)
              chat?.isGroup == true -> "WhatsApp group"
              chat?.online == true -> stringResource(R.string.status_online)
              (chat?.lastSeen ?: 0L) > 0L -> "${stringResource(R.string.status_last_seen_prefix)} ${formatLastSeenMillis(chat?.lastSeen ?: 0L)}"
              else -> null
            }
            Column(verticalArrangement = Arrangement.Center) {
              Text(
                text = chatTitle,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (!subtitle.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  if (isChannel) {
                    Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                  }
                  Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontStyle = if (chat?.typing == true) FontStyle.Italic else FontStyle.Normal,
                    color = when {
                      !isConnected -> MaterialTheme.colorScheme.error
                      chat?.online == true || chat?.typing == true -> MaterialTheme.colorScheme.primary
                      else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
            }
          }
        },
        actions = {
          if (isChannel && channel != null) {
            IconButton(
              onClick = onToggleMuteChannel,
              modifier = Modifier.testTag("channel_mute_button"),
            ) {
              Icon(
                imageVector = if (channel.muted) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsActive,
                contentDescription = stringResource(if (channel.muted) R.string.channel_unmute_action else R.string.channel_mute_action),
                tint = if (channel.muted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          IconButton(
            onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" },
            modifier = Modifier.testTag("conversation_search_button"),
          ) {
            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.action_search))
          }
          IconButton(
            onClick = { onOpenContactInfo() },
            modifier = Modifier.testTag("conversation_info_button"),
          ) {
            Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.action_contact_info))
          }
        },
      )
    },
    bottomBar = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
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
                onSendMedia("sticker", null, sticker.id, sticker.mimeType, null, null, false, replyTarget, 0, 0, 0, null)
                clearUnreadDivider()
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
            onToggleAttach = { showAttachMenu = true },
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
              val (file, durationSec, mimeType) = result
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
                  durationSec,
                  0,
                  0,
                  null,
                )
                clearUnreadDivider()
                replyTarget = null
              }
            },
            onSend = {
              val outgoing = draft.trim()
              if (outgoing.isNotEmpty()) {
                onSendMessage(outgoing, replyTarget)
                clearUnreadDivider()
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
              reverseLayout = true,
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              items(
                items = reversedMessages.indices.toList(),
                key = { idx -> reversedMessages[idx].localKey.ifBlank { reversedMessages[idx].id } },
              ) { revIndex ->
                val message = reversedMessages[revIndex]
                val originalIndex = visibleMessages.lastIndex - revIndex
                val prev = if (originalIndex > 0) visibleMessages[originalIndex - 1] else null
                val currentDay = dayLabelMillis(message.timestamp)
                val showDateHeader = currentDay.isNotEmpty() && currentDay != dayLabelMillis(prev?.timestamp ?: 0L)
                val isStarred = "$chatJid:${message.id}" in preferences.starredMessageIds || message.starred
                val msgKey = message.localKey.ifBlank { message.id }
                val showUnreadDivider = searchQuery.isBlank() && unreadAnchorKey != null && unreadAnchorKey == msgKey

                Column {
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
                  if (showUnreadDivider) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                      Box(
                        modifier = Modifier
                          .weight(1f)
                          .height(1.dp)
                          .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                      )
                      Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                      ) {
                        Text(
                          text = if (unreadAnchorCount <= 1) {
                            stringResource(R.string.unread_divider_one)
                          } else {
                            stringResource(R.string.unread_divider_many, unreadAnchorCount)
                          },
                          style = MaterialTheme.typography.labelMedium,
                          fontWeight = FontWeight.SemiBold,
                          color = MaterialTheme.colorScheme.onPrimaryContainer,
                          modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                      }
                      Box(
                        modifier = Modifier
                          .weight(1f)
                          .height(1.dp)
                          .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                      )
                    }
                  }
                  WaMessageBubble(
                    message = message,
                    fullMediaUrl = resolveMediaUrl(message.mediaUrl),
                    fullHdMediaUrl = resolveMediaUrl(message.hdMediaUrl),
                    showSenderLabel = (chat?.isGroup == true || isChannel) && !message.fromMe,
                    allowLinkPreview = true,
                    isStarred = isStarred,
                    isDownloading = message.id in downloadingMediaIds,
                    isDownloadingHd = !message.hdMediaId.isNullOrBlank() && message.hdMediaId in downloadingMediaIds,
                    textSize = messageTextSize,
                    showReadTicks = preferences.readReceipts,
                    audioPlayer = audioPlayer,
                    playingUrl = playingAudioUrl,
                    onPlayingUrlChange = { playingAudioUrl = it },
                    resolveMediaUrl = resolveMediaUrl,
                    isHighlighted = highlightedMessageId == message.id,
                    onDownloadClick = { onDownloadMedia(message) },
                    onDownloadHdClick = { onDownloadHdMedia(message) },
                    onReplyBoxClick = { targetId ->
                      val targetIdx = reversedMessages.indexOfFirst { it.id == targetId }
                      if (targetIdx >= 0) {
                        scope.launch {
                          listState.animateScrollToItem(targetIdx)
                          highlightedMessageId = targetId
                          delay(1300L)
                          if (highlightedMessageId == targetId) {
                            highlightedMessageId = null
                          }
                        }
                      }
                    },
                    onFetchLinkPreview = onFetchLinkPreview,
                    onFetchChannelPreview = onFetchChannelPreview,
                    onOpenChannel = onOpenChannel,
                    onOpenContactByPhone = onOpenContactByPhone,
                    onRetryClick = { onRetryPending(message) },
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
              if (reversedMessages.isNotEmpty()) listState.animateScrollToItem(0)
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
  fullHdMediaUrl: String?,
  showSenderLabel: Boolean,
  allowLinkPreview: Boolean = false,
  isStarred: Boolean,
  isDownloading: Boolean,
  isDownloadingHd: Boolean,
  textSize: androidx.compose.ui.unit.TextUnit,
  showReadTicks: Boolean,
  audioPlayer: InlineAudioPlayer,
  playingUrl: String?,
  onPlayingUrlChange: (String?) -> Unit,
  resolveMediaUrl: (String?) -> String? = { it },
  onDownloadClick: () -> Unit,
  onDownloadHdClick: () -> Unit,
  isHighlighted: Boolean = false,
  onReplyBoxClick: (String) -> Unit = {},
  onFetchLinkPreview: (String, (WaLinkPreview?) -> Unit) -> Unit = { _, _ -> },
  onFetchChannelPreview: (String, (WaChannelPreview?) -> Unit) -> Unit = { _, _ -> },
  onOpenChannel: (String) -> Unit = {},
  onOpenContactByPhone: (String) -> Unit = {},
  onRetryClick: () -> Unit,
  onLongPress: () -> Unit,
) {
  val context = LocalContext.current
  val isStickerOnly = message.mediaType == "sticker"
  val isWhatsappOnlyNotice = message.isEncryptedNotice || message.isViewOnce || message.mediaType == "encrypted_notice"
  val isVisualMedia = !isWhatsappOnlyNotice && (message.mediaType == "image" || message.mediaType == "video")
  val hasCaption = !isWhatsappOnlyNotice && message.text.isNotBlank() && (message.mediaType == "unknown" || !isMediaPlaceholderText(message))
  val isCompletelyBlank = !isStickerOnly && !isWhatsappOnlyNotice && message.mediaType == "text" && message.text.isBlank()
  val fullBleedNoFooter = isVisualMedia && !hasCaption
  val detectedLink = remember(message.id, message.text, allowLinkPreview, hasCaption) {
    if (allowLinkPreview && hasCaption) extractSupportedLink(message.text) else null
  }
  var linkPreview by remember(message.id, detectedLink?.url) { mutableStateOf<WaLinkPreview?>(null) }
  var channelPreview by remember(message.id, detectedLink?.channelCode) { mutableStateOf<WaChannelPreview?>(null) }
  LaunchedEffect(message.id, detectedLink?.url) {
    linkPreview = null
    channelPreview = null
    val link = detectedLink ?: return@LaunchedEffect
    when (link.kind) {
      DetectedLinkKind.WEB -> onFetchLinkPreview(link.url) { linkPreview = it }
      DetectedLinkKind.CHANNEL -> link.channelCode?.let { code ->
        onFetchChannelPreview(code) { channelPreview = it }
      }
      DetectedLinkKind.CONTACT -> Unit
    }
  }
  val highlightAlpha by animateFloatAsState(
    targetValue = if (isHighlighted) 0.24f else 0f,
    label = "reply_highlight",
  )
  val bubbleColor = when {
    isStickerOnly -> Color.Transparent
    message.fromMe -> MaterialTheme.colorScheme.primaryContainer
    else -> MaterialTheme.colorScheme.surfaceContainerHigh
  }
  val textColor = when {
    isStickerOnly -> MaterialTheme.colorScheme.onSurfaceVariant
    message.fromMe -> MaterialTheme.colorScheme.onPrimaryContainer
    else -> MaterialTheme.colorScheme.onSurface
  }
  val mentionColor = MaterialTheme.colorScheme.primary
  val bubbleReadTint = MaterialTheme.colorScheme.primary
  val shape = if (message.fromMe) {
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
  } else {
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
  }
  val hasReplyBox = !message.replyToText.isNullOrBlank() && !isStickerOnly

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(MaterialTheme.colorScheme.primary.copy(alpha = highlightAlpha), RoundedCornerShape(16.dp)),
    horizontalAlignment = if (message.fromMe) Alignment.End else Alignment.Start,
  ) {
    Surface(
      shape = shape,
      color = bubbleColor,
      modifier = Modifier
        .widthIn(min = if (hasReplyBox) 196.dp else 0.dp, max = if (isVisualMedia) 268.dp else 304.dp)
        .clip(shape)
        .combinedClickable(
          onClick = { if (message.status == "failed" && message.fromMe) onRetryClick() },
          onLongClick = onLongPress,
        ),
    ) {
      Column(
        modifier = when {
          isVisualMedia -> Modifier.width(268.dp)
          isStickerOnly -> Modifier
          else -> Modifier
            .width(IntrinsicSize.Max)
            .padding(horizontal = 12.dp, vertical = 8.dp)
        },
      ) {
        if (showSenderLabel && !isStickerOnly && message.senderName.isNotBlank()) {
          Text(
            text = message.senderName,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (message.fromMe) textColor else MaterialTheme.colorScheme.primary,
            modifier = if (isVisualMedia) {
              Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
            } else {
              Modifier.padding(bottom = 2.dp)
            },
          )
        }
        if (hasReplyBox) {
          val replyTargetId = message.replyToId
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = textColor.copy(alpha = 0.11f),
            modifier = (if (isVisualMedia) {
              Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 4.dp)
            } else {
              Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
            })
              .clip(RoundedCornerShape(12.dp))
              .clickable(enabled = !replyTargetId.isNullOrBlank()) {
                if (!replyTargetId.isNullOrBlank()) onReplyBoxClick(replyTargetId)
              }
              .testTag("quoted_reply_box"),
          ) {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
              Box(
                modifier = Modifier
                  .width(3.5.dp)
                  .fillMaxSize()
                  .background(mentionColor),
              )
              Column(
                modifier = Modifier
                  .weight(1f)
                  .padding(horizontal = 8.dp, vertical = 5.dp),
              ) {
                Text(
                  text = message.replyToSender.orEmpty().ifBlank { "Quoted" },
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = mentionColor,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = message.replyToText.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = textColor.copy(alpha = 0.85f),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
        if (isWhatsappOnlyNotice || isCompletelyBlank) {
          val noticeIcon = when (message.noticeKind) {
            "view_once_voice" -> Icons.Rounded.Mic
            "view_once_photo", "view_once_video", "view_once_media" -> Icons.Rounded.VisibilityOff
            else -> Icons.Rounded.Lock
          }
          val noticeLabel = when {
            message.text.isNotBlank() -> message.text
            message.noticeKind == "view_once_voice" -> "View once voice message — open WhatsApp to listen"
            message.noticeKind == "view_once_photo" -> "View once photo — open WhatsApp to view"
            else -> "This message can only be viewed in WhatsApp"
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(textColor.copy(alpha = 0.08f))
              .padding(horizontal = 10.dp, vertical = 8.dp)
              .testTag("whatsapp_only_notice_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = noticeIcon,
              contentDescription = null,
              tint = textColor.copy(alpha = 0.78f),
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = noticeLabel,
              style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
              color = textColor.copy(alpha = 0.84f),
              modifier = Modifier.weight(1f),
            )
          }
        } else if (message.mediaType != "text" && message.mediaType != "location" && message.mediaType != "contact") {
          WaMediaContent(
            message = message,
            fullMediaUrl = fullMediaUrl,
            fullHdMediaUrl = fullHdMediaUrl,
            textColor = textColor,
            isDownloading = isDownloading,
            isDownloadingHd = isDownloadingHd,
            onDownloadClick = onDownloadClick,
            onDownloadHdClick = onDownloadHdClick,
            audioPlayer = audioPlayer,
            playingUrl = playingUrl,
            onPlayingUrlChange = onPlayingUrlChange,
            onLongPress = onLongPress,
            fullBleedOverlay = if (fullBleedNoFooter) {
              {
                WaMessageStatusRow(
                  message = message,
                  isStarred = isStarred,
                  showReadTicks = showReadTicks,
                  tint = Color.White,
                  readTint = MaterialTheme.colorScheme.primaryContainer,
                )
              }
            } else null,
          )
        }
        if (detectedLink != null && !isStickerOnly && !isWhatsappOnlyNotice) {
          ChatLinkPreviewCard(
            link = detectedLink,
            preview = linkPreview,
            channelPreview = channelPreview,
            textColor = textColor,
            resolveMediaUrl = resolveMediaUrl,
            onClick = {
              when (detectedLink.kind) {
                DetectedLinkKind.CONTACT -> detectedLink.contactPhone?.let { onOpenContactByPhone(it) }
                DetectedLinkKind.CHANNEL -> {
                  val jid = channelPreview?.jid
                  if (!jid.isNullOrBlank()) {
                    onOpenChannel(jid)
                  } else {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(detectedLink.url))) }
                  }
                }
                DetectedLinkKind.WEB -> {
                  runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(detectedLink.url))) }
                }
              }
            },
          )
          Spacer(modifier = Modifier.height(6.dp))
        }
        if (!isStickerOnly && !fullBleedNoFooter) {
          Column(
            modifier = if (isVisualMedia) {
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
            } else {
              Modifier.fillMaxWidth()
            },
          ) {
            if (hasCaption) {
              val isDarkBubble = bubbleColor.luminance() < 0.5f
              val linkBlueColor = if (isDarkBubble) Color(0xFF64B5F6) else Color(0xFF1A73E8)
              val styledText = remember(message.text, mentionColor, linkBlueColor) {
                val linkMatches = findAllLinkMatches(message.text)
                val mentionRegex = Regex("@[A-Za-z0-9_.-]+")
                buildAnnotatedString {
                  data class StyledToken(
                    val range: IntRange,
                    val isLink: Boolean,
                    val linkMatch: com.example.ui.components.DetectedLinkMatch? = null,
                  )
                  val tokens = mutableListOf<StyledToken>()
                  for (lm in linkMatches) {
                    tokens.add(StyledToken(range = lm.range, isLink = true, linkMatch = lm))
                  }
                  for (mm in mentionRegex.findAll(message.text)) {
                    val overlapsLink = linkMatches.any { lm ->
                      mm.range.first <= lm.range.last && mm.range.last >= lm.range.first
                    }
                    if (!overlapsLink) {
                      tokens.add(StyledToken(range = mm.range, isLink = false))
                    }
                  }
                  tokens.sortBy { it.range.first }
                  var cursor = 0
                  for (token in tokens) {
                    if (token.range.first < cursor) continue
                    if (token.range.first > cursor) {
                      append(message.text.substring(cursor, token.range.first))
                    }
                    val snippet = message.text.substring(token.range.first, token.range.last + 1)
                    if (token.isLink && token.linkMatch != null) {
                      val target = token.linkMatch.link
                      val startIdx = length
                      append(snippet)
                      addLink(
                        clickable = LinkAnnotation.Clickable(
                          tag = "chat_link",
                          styles = TextLinkStyles(
                            style = SpanStyle(
                              color = linkBlueColor,
                              textDecoration = TextDecoration.Underline,
                              fontWeight = FontWeight.Medium,
                            ),
                          ),
                          linkInteractionListener = {
                            when (target.kind) {
                              DetectedLinkKind.CONTACT -> target.contactPhone?.let { onOpenContactByPhone(it) }
                              DetectedLinkKind.CHANNEL -> {
                                val jid = channelPreview?.jid
                                if (!jid.isNullOrBlank() && detectedLink?.channelCode == target.channelCode) {
                                  onOpenChannel(jid)
                                } else {
                                  runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.url))) }
                                }
                              }
                              DetectedLinkKind.WEB -> {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.url))) }
                              }
                            }
                          },
                        ),
                        start = startIdx,
                        end = length,
                      )
                    } else {
                      withStyle(
                        SpanStyle(
                          color = mentionColor,
                          fontWeight = FontWeight.SemiBold,
                        ),
                      ) {
                        append(snippet)
                      }
                    }
                    cursor = token.range.last + 1
                  }
                  if (cursor < message.text.length) {
                    append(message.text.substring(cursor))
                  }
                }
              }
              Text(
                text = styledText,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = textSize),
                color = textColor,
                modifier = Modifier.fillMaxWidth(),
              )
            }
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 3.dp),
              contentAlignment = Alignment.CenterEnd,
            ) {
              WaMessageStatusRow(
                message = message,
                isStarred = isStarred,
                showReadTicks = showReadTicks,
                tint = textColor.copy(alpha = 0.65f),
                readTint = bubbleReadTint,
              )
            }
          }
        }
        if (isStickerOnly) {
          Box(
            modifier = Modifier
              .align(Alignment.End)
              .padding(top = 2.dp, end = 4.dp),
          ) {
            WaMessageStatusRow(
              message = message,
              isStarred = isStarred,
              showReadTicks = showReadTicks,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              readTint = MaterialTheme.colorScheme.primary,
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
private fun ChatLinkPreviewCard(
  link: DetectedLink,
  preview: WaLinkPreview?,
  channelPreview: WaChannelPreview?,
  textColor: Color,
  resolveMediaUrl: (String?) -> String?,
  onClick: () -> Unit,
) {
  val ytId = remember(link.url) { extractYouTubeVideoId(link.url) }
  val isVideoSite = remember(link.url) { isVideoPlatformUrl(link.url) }
  val fallbackThumb = ytId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
  val thumbUrl = when (link.kind) {
    DetectedLinkKind.CHANNEL -> resolveMediaUrl(channelPreview?.avatarUrl)
    DetectedLinkKind.WEB -> resolveMediaUrl(preview?.imageUrl) ?: fallbackThumb
    DetectedLinkKind.CONTACT -> null
  }
  val title = when (link.kind) {
    DetectedLinkKind.CONTACT -> "+${link.contactPhone.orEmpty()}"
    DetectedLinkKind.CHANNEL -> channelPreview?.name?.takeIf { it.isNotBlank() } ?: "WhatsApp Channel"
    DetectedLinkKind.WEB -> preview?.title?.takeIf { it.isNotBlank() } ?: extractLinkHost(link.url)
  }
  val subtitle = when (link.kind) {
    DetectedLinkKind.CONTACT -> stringResource(R.string.status_link_open_contact)
    DetectedLinkKind.CHANNEL -> when {
      (channelPreview?.subscribers ?: 0L) > 0L ->
        "${formatFollowerCount(channelPreview!!.subscribers)} followers"
      !channelPreview?.description.isNullOrBlank() -> channelPreview!!.description
      else -> stringResource(R.string.status_link_open_channel)
    }
    DetectedLinkKind.WEB -> preview?.description?.takeIf { it.isNotBlank() } ?: link.url
  }
  val siteLabel = when (link.kind) {
    DetectedLinkKind.CONTACT -> null
    DetectedLinkKind.CHANNEL -> stringResource(R.string.status_link_channel_label)
    DetectedLinkKind.WEB -> preview?.siteName?.takeIf { it.isNotBlank() } ?: if (ytId != null) "YouTube" else extractLinkHost(link.url)
  }
  val useLargeBanner = link.kind == DetectedLinkKind.WEB && !thumbUrl.isNullOrBlank() && (isVideoSite || preview?.imageUrl != null)

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = textColor.copy(alpha = 0.08f),
    modifier = Modifier
      .fillMaxWidth()
      .padding(bottom = 2.dp)
      .testTag("chat_link_preview_card"),
  ) {
    if (useLargeBanner) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .background(Color.Black.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          SubcomposeAsyncImage(
            model = thumbUrl,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          if (isVideoSite) {
            Surface(
              shape = CircleShape,
              color = Color.Black.copy(alpha = 0.62f),
              modifier = Modifier.size(44.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.PlayArrow,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(28.dp),
                )
              }
            }
          }
        }
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          if (!siteLabel.isNullOrBlank()) {
            Text(
              text = siteLabel,
              style = MaterialTheme.typography.labelSmall,
              color = textColor.copy(alpha = 0.65f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (subtitle.isNotBlank()) {
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = textColor.copy(alpha = 0.78f),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    } else {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when {
          link.kind == DetectedLinkKind.CONTACT -> {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
          }
          !thumbUrl.isNullOrBlank() -> {
            SubcomposeAsyncImage(
              model = thumbUrl,
              contentDescription = title,
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(8.dp)),
            )
          }
          link.kind == DetectedLinkKind.CHANNEL -> {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
          }
          else -> {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(textColor.copy(alpha = 0.12f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Link, contentDescription = null, tint = textColor, modifier = Modifier.size(20.dp))
            }
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          if (!siteLabel.isNullOrBlank()) {
            Text(
              text = siteLabel,
              style = MaterialTheme.typography.labelSmall,
              color = textColor.copy(alpha = 0.65f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = textColor.copy(alpha = 0.78f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun WaMessageStatusRow(
  message: WaMessage,
  isStarred: Boolean,
  showReadTicks: Boolean,
  tint: Color,
  readTint: Color,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    if (isStarred) {
      Icon(Icons.Rounded.Star, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
    }
    val time = formatMillisMessageTime(message.timestamp)
    if (time.isNotEmpty()) {
      Text(text = time, style = MaterialTheme.typography.labelSmall, color = tint)
    }
    if (message.fromMe) {
      Box(
        modifier = Modifier.size(15.dp),
        contentAlignment = Alignment.Center,
      ) {
        when (message.status) {
          "pending" -> Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = stringResource(R.string.message_pending),
            tint = tint,
            modifier = Modifier.size(13.dp),
          )
          "failed" -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = stringResource(R.string.message_failed_retry),
            tint = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.size(14.dp),
          )
          else -> {
            val isRead = message.status == "read"
            val isDelivered = message.status == "delivered" || isRead
            Icon(
              imageVector = if (isDelivered) Icons.Rounded.DoneAll else Icons.Rounded.Done,
              contentDescription = if (isRead) "Read" else if (isDelivered) "Delivered" else "Sent",
              tint = if (showReadTicks && isRead) readTint else tint,
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }
    }
  }
}

private fun isMediaPlaceholderText(message: WaMessage): Boolean {
  if (message.mediaType == "text" || message.mediaType == "location" || message.mediaType == "contact") return false
  val raw = message.text.trim()
  if (raw.isEmpty()) return true
  if (!message.fileName.isNullOrBlank() && raw.equals(message.fileName.trim(), ignoreCase = true)) return true
  val normalized = raw.removeSurrounding("[", "]").trim().lowercase()
  return normalized in setOf(
    "photo", "image", "picture", "gambar", "foto",
    "video",
    "audio", "voice", "voice note", "voice message", "ptt", "pesan suara",
    "sticker", "stiker",
    "document", "file", "dokumen",
    "gif", "animation",
    "media",
  )
}

@Composable
private fun AttachSheetTile(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  containerColor: Color,
  iconColor: Color,
  testTag: String,
  onClick: () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
      .padding(8.dp)
      .testTag(testTag),
  ) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = containerColor,
      modifier = Modifier.size(60.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = label,
          tint = iconColor,
          modifier = Modifier.size(28.dp),
        )
      }
    }
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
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
  onToggleAttach: () -> Unit,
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
            IconButton(onClick = onToggleAttach, enabled = enabled, modifier = Modifier.testTag("attach_media_button")) {
              Icon(Icons.Rounded.AttachFile, contentDescription = stringResource(R.string.action_attach_media), modifier = Modifier.size(20.dp))
            }
          },
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default,
          ),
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
private fun MessageQuickPill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  active: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    onClick = onClick,
    modifier = modifier,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(5.dp),
      modifier = Modifier.padding(vertical = 11.dp, horizontal = 6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun MessageInfoLine(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun WaMessageActionItem(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tint: Color = MaterialTheme.colorScheme.primary,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = Color.Transparent,
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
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
