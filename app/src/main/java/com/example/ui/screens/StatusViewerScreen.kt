package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.WaChannelPreview
import com.example.bridge.WaLinkPreview
import com.example.bridge.WaStatus
import com.example.bridge.WaStatusGroup
import com.example.ui.components.CachedVideoTexturePlayer
import com.example.ui.components.DetectedLink
import com.example.ui.components.DetectedLinkKind
import com.example.ui.components.UserAvatar
import com.example.ui.components.extractLinkHost
import com.example.ui.components.extractSupportedLink
import com.example.ui.components.formatDuration
import com.example.ui.components.formatFollowerCount
import com.example.ui.components.formatMillisRelativeTime
import kotlinx.coroutines.delay

private val CustomAudiencePurple = Color(0xFF9C4DF4)
private const val CUSTOM_AUDIENCE_FAQ_URL =
  "https://faq.whatsapp.com/2086758242102995/?cms_platform=android&locale=en_US"

internal fun statusTextFontSize(length: Int): TextUnit = when {
  length > 200 -> 17.sp
  length > 80 -> 20.sp
  else -> 24.sp
}

internal fun statusTextLineHeight(length: Int): TextUnit = when {
  length > 200 -> 24.sp
  length > 80 -> 29.sp
  else -> 34.sp
}

private fun extractPhoneDigits(jid: String): String =
  jid.substringBefore("@").filter { it.isDigit() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusViewerScreen(
  group: WaStatusGroup?,
  viewedStatusIds: Set<String> = emptySet(),
  resolveMediaUrl: (String?) -> String?,
  onMarkViewed: (String) -> Unit,
  onDeleteStatus: (String, () -> Unit) -> Unit = { _, _ -> },
  onDownloadStatusMedia: (WaStatus, (Boolean) -> Unit) -> Unit = { _, _ -> },
  onReply: (WaStatus, String, () -> Unit) -> Unit,
  onToggleLove: (WaStatus) -> Unit = {},
  onOpenChat: (String) -> Unit = {},
  onOpenContactInfo: (String) -> Unit = {},
  onOpenContactByPhone: (String) -> Unit = {},
  onHideSender: (String, () -> Unit) -> Unit = { _, _ -> },
  onNotify: (String) -> Unit = {},
  onFetchLinkPreview: (String, (WaLinkPreview?) -> Unit) -> Unit = { _, _ -> },
  onFetchChannelPreview: (String, (WaChannelPreview?) -> Unit) -> Unit = { _, _ -> },
  onOpenChannel: (String) -> Unit = {},
  onNextGroup: () -> Unit = {},
  onAddMoreStatus: () -> Unit,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val groupKey = group?.groupKey.orEmpty()
  var didPop by remember(groupKey) { mutableStateOf(false) }
  val audioPlayer = remember { InlineAudioPlayer() }

  val safeExit = {
    if (!didPop) {
      didPop = true
      audioPlayer.stop()
      onBack()
    }
  }
  val advanceToNextGroup = {
    if (!didPop) {
      didPop = true
      audioPlayer.stop()
      onNextGroup()
    }
  }
  BackHandler(onBack = safeExit)

  if (group == null || group.items.isEmpty()) {
    LaunchedEffect(Unit) { safeExit() }
    return
  }

  val items = group.items
  var currentIndex by remember(group.groupKey) {
    val startIdx = if (group.fromMe) {
      0
    } else {
      items.indexOfFirst { !it.viewed && it.id !in viewedStatusIds }.takeIf { it >= 0 } ?: 0
    }
    mutableIntStateOf(startIdx)
  }
  val safeIndex = currentIndex.coerceIn(0, items.lastIndex)
  val status = items[safeIndex]
  val mediaUrl = resolveMediaUrl(status.mediaUrl)
  val isMediaType = status.mediaType in listOf("image", "video", "voice", "audio")
  val hasEmbeddedMusic = !status.musicTitle.isNullOrBlank() || !status.musicArtist.isNullOrBlank()
  val musicAudioUrl = resolveMediaUrl(status.musicAudioUrl)
  val musicArtworkUrl = resolveMediaUrl(status.musicArtworkUrl)
  val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

  val detectedLink = remember(status.id, status.text) { extractSupportedLink(status.text) }
  var linkPreview by remember(status.id, detectedLink?.url) { mutableStateOf<WaLinkPreview?>(null) }
  var channelPreview by remember(status.id, detectedLink?.channelCode) { mutableStateOf<WaChannelPreview?>(null) }

  var isPaused by remember { mutableStateOf(false) }
  var progress by remember(status.id) { mutableFloatStateOf(0f) }
  var mediaDurationMs by remember(status.id) { mutableLongStateOf(6000L) }
  var isMediaDownloading by remember(status.id) { mutableStateOf(isMediaType && !status.mediaDownloaded) }
  var mediaDownloadFailed by remember(status.id) { mutableStateOf(false) }
  var retryNonce by remember(status.id) { mutableIntStateOf(0) }
  var isImageLoading by remember(status.id) { mutableStateOf(status.mediaType == "image") }
  var isVideoBuffering by remember(status.id) { mutableStateOf(status.mediaType == "video") }
  var videoDownloadProgress by remember(status.id) { mutableFloatStateOf(0f) }
  var videoError by remember(status.id) { mutableStateOf(false) }
  var videoErrorDetail by remember(status.id) { mutableStateOf("") }
  var audioPlaying by remember(status.id) { mutableStateOf(false) }
  var replyText by remember(status.id) { mutableStateOf("") }
  var isTypingReply by remember { mutableStateOf(false) }
  var showDeleteDialog by remember { mutableStateOf(false) }
  var showHideDialog by remember { mutableStateOf(false) }
  var showOverflowMenu by remember { mutableStateOf(false) }
  var showAudienceSheet by remember { mutableStateOf(false) }
  var showAudioSheet by remember { mutableStateOf(false) }

  val audienceName = status.audienceName?.takeIf { it.isNotBlank() } ?: "Friend"
  val audienceEmoji = status.audienceEmoji?.takeIf { it.isNotBlank() } ?: "💚"
  val senderPhoneDigits = remember(group.senderJid) { extractPhoneDigits(group.senderJid) }

  LaunchedEffect(status.id, detectedLink?.url) {
    linkPreview = null
    channelPreview = null
    val link = detectedLink ?: return@LaunchedEffect
    when (link.kind) {
      DetectedLinkKind.WEB -> onFetchLinkPreview(link.url) { preview ->
        linkPreview = preview
      }
      DetectedLinkKind.CHANNEL -> {
        val code = link.channelCode ?: return@LaunchedEffect
        onFetchChannelPreview(code) { preview ->
          channelPreview = preview
        }
      }
      DetectedLinkKind.CONTACT -> Unit
    }
  }

  LaunchedEffect(status.id, retryNonce) {
    onMarkViewed(status.id)
    audioPlayer.stop()
    audioPlaying = false
    videoError = false
    videoErrorDetail = ""
    mediaDownloadFailed = false
    mediaDurationMs = when {
      status.mediaType in listOf("video", "voice", "audio") -> {
        if (status.durationSeconds > 0) status.durationSeconds * 1000L else 15_000L
      }
      hasEmbeddedMusic && status.musicDurationSeconds > 0 -> {
        (status.musicDurationSeconds * 1000L).coerceIn(6000L, 30_000L)
      }
      else -> 6000L
    }
    if (isMediaType && !status.mediaDownloaded) {
      isMediaDownloading = true
      onDownloadStatusMedia(status) { ok ->
        isMediaDownloading = false
        if (!ok) mediaDownloadFailed = true
      }
    } else {
      isMediaDownloading = false
      val playableAudio = when {
        status.mediaType == "voice" || status.mediaType == "audio" -> mediaUrl
        hasEmbeddedMusic && status.mediaType != "video" -> musicAudioUrl
        else -> null
      }
      if (!playableAudio.isNullOrBlank()) {
        val started = audioPlayer.toggle(playableAudio) { audioPlaying = false }
        audioPlaying = started
      }
    }
  }

  LaunchedEffect(status.id, status.mediaDownloaded, mediaUrl, musicAudioUrl) {
    val playableAudio = when {
      (status.mediaType == "voice" || status.mediaType == "audio") && status.mediaDownloaded -> mediaUrl
      hasEmbeddedMusic && status.mediaType != "video" -> musicAudioUrl
      else -> null
    }
    if (!playableAudio.isNullOrBlank() && !audioPlaying && audioPlayer.activeUrl == null) {
      val started = audioPlayer.toggle(playableAudio) { audioPlaying = false }
      audioPlaying = started
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      audioPlayer.stop()
    }
  }

  val holdForModalOrInput = showDeleteDialog ||
    showHideDialog ||
    showAudienceSheet ||
    showAudioSheet ||
    showOverflowMenu ||
    isKeyboardOpen ||
    isTypingReply ||
    replyText.isNotBlank()

  val holdTimer = isPaused ||
    holdForModalOrInput ||
    isMediaDownloading ||
    (status.mediaType == "image" && isImageLoading && !mediaDownloadFailed) ||
    (status.mediaType == "video" && isVideoBuffering && !videoError && !mediaDownloadFailed)

  LaunchedEffect(holdTimer) {
    audioPlayer.setPaused(holdTimer)
  }

  val latestAllowTapNavigation by rememberUpdatedState(!holdForModalOrInput)
  val latestSafeIndex by rememberUpdatedState(safeIndex)
  val latestLastIndex by rememberUpdatedState(items.lastIndex)

  if (showDeleteDialog) {
    AlertDialog(
      onDismissRequest = { showDeleteDialog = false },
      title = { Text(stringResource(R.string.status_delete_title)) },
      text = { Text(stringResource(R.string.status_delete_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            showDeleteDialog = false
            audioPlayer.stop()
            val targetId = status.id
            val lastItem = items.size <= 1
            onDeleteStatus(targetId) {
              if (lastItem) safeExit()
              else if (safeIndex >= items.lastIndex) currentIndex = (items.lastIndex - 1).coerceAtLeast(0)
            }
          },
          modifier = Modifier.testTag("confirm_delete_status_button"),
        ) {
          Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  if (showHideDialog) {
    AlertDialog(
      onDismissRequest = { showHideDialog = false },
      title = { Text(stringResource(R.string.status_hide_title, group.senderName)) },
      text = { Text(stringResource(R.string.status_hide_body, group.senderName)) },
      confirmButton = {
        TextButton(
          onClick = {
            showHideDialog = false
            audioPlayer.stop()
            onHideSender(group.senderJid) { safeExit() }
          },
          modifier = Modifier.testTag("confirm_hide_status_button"),
        ) {
          Text(stringResource(R.string.status_menu_hide))
        }
      },
      dismissButton = {
        TextButton(onClick = { showHideDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  if (showAudienceSheet) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showAudienceSheet = false },
      sheetState = sheetState,
      containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp, vertical = 12.dp)
          .padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(contentAlignment = Alignment.BottomCenter) {
          Box(
            modifier = Modifier
              .size(98.dp)
              .clip(CircleShape)
              .border(BorderStroke(3.dp, CustomAudiencePurple), CircleShape)
              .padding(4.dp),
            contentAlignment = Alignment.Center,
          ) {
            UserAvatar(
              name = group.senderName,
              photoUrl = resolveMediaUrl(group.avatarUrl),
              size = 86.dp,
              cornerRadius = 43.dp,
            )
          }
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF1F2428),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier.offset(y = 14.dp),
          ) {
            Text(
              text = "$audienceEmoji $audienceName",
              style = MaterialTheme.typography.labelLarge,
              color = Color.White,
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
          }
        }
        Spacer(modifier = Modifier.height(30.dp))
        Text(
          text = stringResource(R.string.status_audience_title, group.senderName),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.SemiBold,
          textAlign = TextAlign.Center,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(10.dp))
        val bodyText = buildAnnotatedString {
          append(stringResource(R.string.status_audience_body, group.senderName, audienceName))
          withStyle(
            SpanStyle(
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Medium,
              textDecoration = TextDecoration.None,
            ),
          ) {
            append(stringResource(R.string.status_audience_learn_more))
          }
        }
        Text(
          text = bodyText,
          style = MaterialTheme.typography.bodyMedium,
          textAlign = TextAlign.Center,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable {
              runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CUSTOM_AUDIENCE_FAQ_URL)))
              }
            }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("status_audience_learn_more"),
        )
      }
    }
  }

  if (showAudioSheet && hasEmbeddedMusic) {
    val audioSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showAudioSheet = false },
      sheetState = audioSheetState,
      containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp)
          .padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier = Modifier.fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          IconButton(
            onClick = { showAudioSheet = false },
            modifier = Modifier
              .align(Alignment.CenterStart)
              .testTag("status_audio_sheet_close"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.action_close),
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text = stringResource(R.string.status_audio_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        Spacer(modifier = Modifier.height(20.dp))
        if (!musicArtworkUrl.isNullOrBlank()) {
          SubcomposeAsyncImage(
            model = musicArtworkUrl,
            contentDescription = status.musicTitle ?: stringResource(R.string.status_music_preview),
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .size(112.dp)
              .clip(RoundedCornerShape(16.dp)),
          )
        } else {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.size(112.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp),
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
          text = status.musicTitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.status_music_preview),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (!status.musicArtist.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = status.musicArtist,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }

  LaunchedEffect(status.id, holdTimer, mediaDurationMs) {
    val stepMs = 50L
    while (progress < 1f) {
      if (!holdTimer) {
        progress = (progress + stepMs.toFloat() / mediaDurationMs.coerceAtLeast(3000L)).coerceAtMost(1f)
      }
      delay(stepMs)
    }
    if (safeIndex < items.lastIndex) {
      currentIndex = safeIndex + 1
    } else {
      advanceToNextGroup()
    }
  }

  val backgroundModifier = when (status.mediaType) {
    "image", "video" -> Modifier.background(Color.Black)
    else -> Modifier.background(statusGradientForHex(status.backgroundColor))
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .then(backgroundModifier)
      .statusBarsPadding()
      .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .pointerInput(group.groupKey) {
          detectTapGestures(
            onPress = { offset ->
              val pressStartedAt = System.currentTimeMillis()
              isPaused = true
              val released = tryAwaitRelease()
              val heldMs = System.currentTimeMillis() - pressStartedAt
              isPaused = false
              if (released && heldMs < 220L && latestAllowTapNavigation) {
                val idx = latestSafeIndex
                val lastIdx = latestLastIndex
                if (offset.x < size.width * 0.3f) {
                  if (idx > 0) currentIndex = idx - 1
                } else {
                  if (idx < lastIdx) currentIndex = idx + 1 else advanceToNextGroup()
                }
              }
            },
          )
        },
      contentAlignment = Alignment.Center,
    ) {
      when {
        isMediaDownloading -> {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator(
              color = Color.White,
              trackColor = Color.Transparent,
              strokeWidth = 3.dp,
              modifier = Modifier.size(44.dp),
            )
            Text(
              text = stringResource(R.string.status_downloading_media),
              style = MaterialTheme.typography.bodyMedium,
              color = Color.White.copy(alpha = 0.88f),
            )
          }
        }
        mediaDownloadFailed -> {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(48.dp))
            Text(
              text = if (status.mediaType == "video") stringResource(R.string.status_video_error) else "Media unavailable",
              color = Color.White.copy(alpha = 0.88f),
              style = MaterialTheme.typography.bodyMedium,
            )
            Button(
              onClick = { retryNonce += 1 },
              shape = RoundedCornerShape(18.dp),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(stringResource(R.string.action_retry))
            }
          }
        }
        status.mediaType == "image" && !mediaUrl.isNullOrBlank() -> {
          SubcomposeAsyncImage(
            model = "$mediaUrl${if (retryNonce > 0) "&r=$retryNonce" else ""}",
            contentDescription = status.senderName,
            contentScale = ContentScale.Fit,
            onLoading = { isImageLoading = true },
            onSuccess = { isImageLoading = false },
            onError = { isImageLoading = false },
            loading = {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize(),
              ) {
                CircularProgressIndicator(
                  color = Color.White,
                  trackColor = Color.Transparent,
                  strokeWidth = 3.dp,
                  modifier = Modifier.size(42.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                  text = stringResource(R.string.status_downloading_media),
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White.copy(alpha = 0.85f),
                )
              }
            },
            error = {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize(),
              ) {
                Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = { retryNonce += 1 }) {
                  Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(stringResource(R.string.action_retry))
                }
              }
            },
            modifier = Modifier.fillMaxSize(),
          )
        }
        status.mediaType == "video" && !mediaUrl.isNullOrBlank() -> {
          if (videoError) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.padding(horizontal = 24.dp),
            ) {
              Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(48.dp))
              Text(stringResource(R.string.status_video_error), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
              if (videoErrorDetail.isNotBlank()) {
                Text(
                  text = videoErrorDetail,
                  color = Color.White.copy(alpha = 0.7f),
                  style = MaterialTheme.typography.labelSmall,
                  textAlign = TextAlign.Center,
                )
              }
              Button(onClick = {
                videoError = false
                videoErrorDetail = ""
                isVideoBuffering = true
                retryNonce += 1
              }) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_retry))
              }
            }
          } else {
            val playUrl = if (retryNonce > 0) {
              val sep = if (mediaUrl.contains("?")) "&" else "?"
              "${mediaUrl}${sep}r=$retryNonce"
            } else {
              mediaUrl
            }
            key(status.id, retryNonce) {
              CachedVideoTexturePlayer(
                url = playUrl,
                paused = holdTimer,
                looping = false,
                onDownloadProgress = { videoDownloadProgress = it },
                onPrepared = { durationMs ->
                  isVideoBuffering = false
                  if (durationMs > 1000L) mediaDurationMs = durationMs
                },
                onBufferingChanged = { isVideoBuffering = it },
                onError = { reason ->
                  isVideoBuffering = false
                  videoErrorDetail = reason
                  videoError = true
                },
                onCompleted = {
                  if (safeIndex < items.lastIndex) currentIndex = safeIndex + 1 else advanceToNextGroup()
                },
                modifier = Modifier.fillMaxSize(),
              )
            }
            if (isVideoBuffering) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 40.dp),
              ) {
                if (videoDownloadProgress in 0.01f..0.99f) {
                  CircularProgressIndicator(
                    progress = { videoDownloadProgress },
                    color = Color.White,
                    trackColor = Color.Transparent,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(46.dp),
                  )
                  LinearProgressIndicator(
                    progress = { videoDownloadProgress },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(4.dp)),
                  )
                  Text(
                    text = "${stringResource(R.string.status_downloading_media)} ${(videoDownloadProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.9f),
                  )
                } else {
                  CircularProgressIndicator(
                    color = Color.White,
                    trackColor = Color.Transparent,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(44.dp),
                  )
                  Text(
                    text = stringResource(R.string.status_downloading_media),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                  )
                }
              }
            }
          }
        }
        (status.mediaType == "voice" || status.mediaType == "audio") && !mediaUrl.isNullOrBlank() -> {
          val pulseTransition = rememberInfiniteTransition(label = "status_audio_pulse")
          val pulse by pulseTransition.animateFloat(
            initialValue = 1f,
            targetValue = if (audioPlaying && !holdTimer) 1.14f else 1f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "audio_pulse",
          )
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.padding(horizontal = 28.dp),
          ) {
            Surface(
              shape = CircleShape,
              color = Color.White.copy(alpha = 0.22f),
              modifier = Modifier
                .size(104.dp)
                .scale(pulse),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = if (status.mediaType == "voice") Icons.Rounded.Mic else Icons.Rounded.GraphicEq,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(46.dp),
                )
              }
            }
            if (status.text.isNotBlank()) {
              Text(
                text = status.text,
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                textAlign = TextAlign.Center,
              )
            }
            if (status.durationSeconds > 0) {
              Text(
                text = formatDuration(status.durationSeconds),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.85f),
              )
            }
            FilledIconButton(
              onClick = {
                val now = audioPlayer.toggle(mediaUrl) { audioPlaying = false }
                audioPlaying = now
              },
              colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black),
              modifier = Modifier.size(56.dp),
            ) {
              Icon(
                imageVector = if (audioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (audioPlaying) "Pause" else "Play",
                modifier = Modifier.size(30.dp),
              )
            }
          }
        }
        else -> {
          val (fontFamily, fontWeight) = statusTextStyleForFont(status.font)
          val display = status.text.ifBlank {
            if (hasEmbeddedMusic) {
              status.musicTitle ?: status.musicArtist ?: stringResource(R.string.status_music_preview)
            } else {
              "Status"
            }
          }
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 32.dp),
          ) {
            if (hasEmbeddedMusic && !musicArtworkUrl.isNullOrBlank()) {
              SubcomposeAsyncImage(
                model = musicArtworkUrl,
                contentDescription = status.musicTitle ?: stringResource(R.string.status_music_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .size(160.dp)
                  .clip(RoundedCornerShape(20.dp)),
              )
            }
            Text(
              text = display,
              color = Color.White,
              fontSize = statusTextFontSize(display.length),
              lineHeight = statusTextLineHeight(display.length),
              letterSpacing = 0.2.sp,
              fontFamily = fontFamily,
              fontWeight = fontWeight,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }
    }

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(130.dp)
        .align(Alignment.TopCenter)
        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.58f), Color.Transparent))),
    )

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.TopCenter)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        items.indices.forEach { idx ->
          val segProgress = when {
            idx < safeIndex -> 1f
            idx == safeIndex -> progress
            else -> 0f
          }
          Box(
            modifier = Modifier
              .weight(1f)
              .height(3.dp)
              .clip(RoundedCornerShape(2.dp))
              .background(Color.White.copy(alpha = 0.35f)),
          ) {
            Box(
              modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(segProgress.coerceIn(0f, 1f))
                .background(Color.White),
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = safeExit, modifier = Modifier.testTag("status_viewer_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = Color.White)
        }
        UserAvatar(
          name = group.senderName,
          photoUrl = resolveMediaUrl(group.avatarUrl),
          size = 40.dp,
          cornerRadius = 20.dp,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = group.senderName,
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (status.isCustomAudience && !group.fromMe) {
              Box(
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(16.dp))
                  .clickable { showAudienceSheet = true }
                  .testTag("status_audience_pill"),
                contentAlignment = Alignment.Center,
              ) {
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = Color.White.copy(alpha = 0.24f),
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  ) {
                    Text(text = audienceEmoji, fontSize = 12.sp)
                    Icon(
                      imageVector = Icons.Rounded.KeyboardArrowDown,
                      contentDescription = audienceName,
                      tint = Color.White,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                }
              }
            }
          }
          Text(
            text = "${formatMillisRelativeTime(status.timestamp)} · ${safeIndex + 1}/${items.size}",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f),
          )
        }
        if (group.fromMe) {
          IconButton(
            onClick = { showDeleteDialog = true },
            modifier = Modifier.testTag("status_viewer_delete_button"),
          ) {
            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete), tint = Color.White)
          }
        } else {
          Box {
            IconButton(
              onClick = { showOverflowMenu = true },
              modifier = Modifier.testTag("status_viewer_menu_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options",
                tint = Color.White,
              )
            }
            DropdownMenu(
              expanded = showOverflowMenu,
              onDismissRequest = { showOverflowMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.status_menu_message)) },
                leadingIcon = { Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  audioPlayer.stop()
                  onOpenChat(group.senderJid)
                },
                modifier = Modifier.testTag("status_menu_message"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.status_menu_voice_call)) },
                leadingIcon = { Icon(Icons.Rounded.Call, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  if (senderPhoneDigits.isNotEmpty()) {
                    val launched = runCatching {
                      context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$senderPhoneDigits")))
                    }.isSuccess
                    if (!launched) onNotify("Unable to open dialer.")
                  } else {
                    onNotify("Phone number unavailable.")
                  }
                },
                modifier = Modifier.testTag("status_menu_voice_call"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.status_menu_video_call)) },
                leadingIcon = { Icon(Icons.Rounded.Videocam, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  if (senderPhoneDigits.isNotEmpty()) {
                    val launched = runCatching {
                      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$senderPhoneDigits")))
                    }.isSuccess
                    if (!launched) onNotify("Unable to start video call.")
                  } else {
                    onNotify("Phone number unavailable.")
                  }
                },
                modifier = Modifier.testTag("status_menu_video_call"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.status_menu_view_contact)) },
                leadingIcon = { Icon(Icons.Rounded.PersonOutline, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  audioPlayer.stop()
                  onOpenContactInfo(group.senderJid)
                },
                modifier = Modifier.testTag("status_menu_view_contact"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.status_menu_hide)) },
                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  showHideDialog = true
                },
                modifier = Modifier.testTag("status_menu_hide"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.status_menu_report)) },
                leadingIcon = { Icon(Icons.Rounded.Flag, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  onNotify(context.getString(R.string.status_menu_report_soon))
                },
                modifier = Modifier.testTag("status_menu_report"),
              )
            }
          }
        }
      }

      if (hasEmbeddedMusic) {
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
          onClick = { showAudioSheet = true },
          shape = RoundedCornerShape(22.dp),
          color = Color.Black.copy(alpha = 0.52f),
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
          modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .padding(horizontal = 12.dp)
            .testTag("status_music_pill"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 8.dp, end = if (!musicAudioUrl.isNullOrBlank()) 4.dp else 12.dp, top = 5.dp, bottom = 5.dp),
          ) {
            if (!musicArtworkUrl.isNullOrBlank()) {
              SubcomposeAsyncImage(
                model = musicArtworkUrl,
                contentDescription = status.musicTitle ?: stringResource(R.string.status_music_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .size(30.dp)
                  .clip(RoundedCornerShape(8.dp)),
              )
            } else {
              Box(
                modifier = Modifier
                  .size(30.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.MusicNote,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
              Text(
                text = status.musicTitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.status_music_preview),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (!status.musicArtist.isNullOrBlank()) {
                Text(
                  text = status.musicArtist,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White.copy(alpha = 0.78f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            if (!musicAudioUrl.isNullOrBlank()) {
              IconButton(
                onClick = {
                  val now = audioPlayer.toggle(musicAudioUrl) { audioPlaying = false }
                  audioPlaying = now
                },
                modifier = Modifier.testTag("status_music_toggle_button"),
              ) {
                Icon(
                  imageVector = if (audioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = if (audioPlaying) "Pause" else "Play",
                  tint = Color.White,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
        }
      }
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter)
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))))
        .padding(horizontal = 14.dp, vertical = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      if (detectedLink != null) {
        StatusLinkPreviewCard(
          link = detectedLink,
          preview = linkPreview,
          channelPreview = channelPreview,
          resolveMediaUrl = resolveMediaUrl,
          onClick = {
            audioPlayer.stop()
            when (detectedLink.kind) {
              DetectedLinkKind.CONTACT -> {
                detectedLink.contactPhone?.let { onOpenContactByPhone(it) }
              }
              DetectedLinkKind.CHANNEL -> {
                val jid = channelPreview?.jid
                if (!jid.isNullOrBlank()) {
                  onOpenChannel(jid)
                } else {
                  val launched = runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(detectedLink.url)))
                  }.isSuccess
                  if (!launched) onNotify("Unable to open channel link.")
                }
              }
              DetectedLinkKind.WEB -> {
                val launched = runCatching {
                  context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(detectedLink.url)))
                }.isSuccess
                if (!launched) onNotify("Unable to open link.")
              }
            }
          },
        )
        Spacer(modifier = Modifier.height(10.dp))
      }

      val isPlaceholderCaption =
        (status.mediaType == "image" && status.text.trim().equals("Photo", ignoreCase = true)) ||
          (status.mediaType == "video" && status.text.trim().equals("Video", ignoreCase = true))
      if ((status.mediaType == "image" || status.mediaType == "video") && status.text.isNotBlank() && !isPlaceholderCaption) {
        Text(
          text = status.text,
          style = MaterialTheme.typography.bodyLarge,
          color = Color.White,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(bottom = 12.dp, start = 12.dp, end = 12.dp),
        )
      }

      if (group.fromMe) {
        Button(
          onClick = {
            audioPlayer.stop()
            onAddMoreStatus()
          },
          shape = RoundedCornerShape(22.dp),
          modifier = Modifier.testTag("status_viewer_add_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.status_add_another))
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = replyText,
            onValueChange = {
              replyText = it
              isTypingReply = it.isNotBlank()
            },
            placeholder = { Text(stringResource(R.string.status_reply_hint), color = Color.White.copy(alpha = 0.72f)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = Color.Black.copy(alpha = 0.45f),
              unfocusedContainerColor = Color.Black.copy(alpha = 0.35f),
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
              focusedBorderColor = Color.White.copy(alpha = 0.85f),
              unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
              cursorColor = Color.White,
            ),
            modifier = Modifier
              .weight(1f)
              .testTag("status_reply_input"),
          )
          FilledIconButton(
            onClick = { onToggleLove(status) },
            colors = IconButtonDefaults.filledIconButtonColors(
              containerColor = if (status.likedByMe) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                Color.Black.copy(alpha = 0.45f)
              },
              contentColor = if (status.likedByMe) {
                MaterialTheme.colorScheme.primary
              } else {
                Color.White
              },
            ),
            modifier = Modifier
              .size(50.dp)
              .testTag("status_love_button"),
          ) {
            Icon(
              imageVector = if (status.likedByMe) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
              contentDescription = stringResource(R.string.status_react_love),
            )
          }
          FilledIconButton(
            onClick = {
              val outgoing = replyText.trim()
              if (outgoing.isNotEmpty()) {
                onReply(status, outgoing) {
                  replyText = ""
                  isTypingReply = false
                }
              }
            },
            enabled = replyText.trim().isNotEmpty(),
            colors = IconButtonDefaults.filledIconButtonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
              .size(50.dp)
              .testTag("status_reply_send_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.action_send))
          }
        }
      }
    }
  }
}

@Composable
private fun StatusLinkPreviewCard(
  link: DetectedLink,
  preview: WaLinkPreview?,
  channelPreview: WaChannelPreview?,
  resolveMediaUrl: (String?) -> String?,
  onClick: () -> Unit,
) {
  val thumbUrl = when (link.kind) {
    DetectedLinkKind.CHANNEL -> resolveMediaUrl(channelPreview?.avatarUrl)
    DetectedLinkKind.WEB -> resolveMediaUrl(preview?.imageUrl)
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
        "${formatFollowerCount(channelPreview!!.subscribers)} followers · ${stringResource(R.string.status_link_open_channel)}"
      !channelPreview?.description.isNullOrBlank() -> channelPreview!!.description
      else -> stringResource(R.string.status_link_open_channel)
    }
    DetectedLinkKind.WEB -> preview?.description?.takeIf { it.isNotBlank() } ?: link.url
  }
  val siteLabel = when (link.kind) {
    DetectedLinkKind.CONTACT -> null
    DetectedLinkKind.CHANNEL -> stringResource(R.string.status_link_channel_label)
    DetectedLinkKind.WEB -> preview?.siteName?.takeIf { it.isNotBlank() } ?: extractLinkHost(link.url)
  }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(16.dp),
    color = Color.Black.copy(alpha = 0.56f),
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("status_link_preview_card"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      when {
        link.kind == DetectedLinkKind.CONTACT -> {
          Box(
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Person,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(26.dp),
            )
          }
        }
        !thumbUrl.isNullOrBlank() -> {
          SubcomposeAsyncImage(
            model = thumbUrl,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .size(56.dp)
              .clip(RoundedCornerShape(if (link.kind == DetectedLinkKind.CHANNEL) 14.dp else 10.dp)),
          )
        }
        link.kind == DetectedLinkKind.CHANNEL -> {
          Box(
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.GraphicEq,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(24.dp),
            )
          }
        }
        else -> {
          Box(
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(Color.White.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Link,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        if (!siteLabel.isNullOrBlank()) {
          Text(
            text = siteLabel,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          color = Color.White,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = Color.White.copy(alpha = 0.82f),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
