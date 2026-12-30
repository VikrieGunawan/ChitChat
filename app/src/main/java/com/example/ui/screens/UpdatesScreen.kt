package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.bridge.BridgeConnectionState
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.MediaIoHelper
import com.example.bridge.PickedMediaPayload
import com.example.bridge.VoiceNoteRecorder
import com.example.bridge.WaChannel
import com.example.bridge.WaStatus
import com.example.ui.components.EmptyStateView
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatDuration
import com.example.ui.components.formatMillisRelativeTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val waStatusColors = listOf(
  "#006874" to Color(0xFF006874),
  "#3949AB" to Color(0xFF3949AB),
  "#B34124" to Color(0xFFB34124),
  "#2E6F40" to Color(0xFF2E6F40),
  "#37474F" to Color(0xFF37474F),
)

private val waStatusFonts = listOf(
  1 to "Sans",
  2 to "Serif",
  3 to "Mono",
  4 to "Bold",
)

private enum class StatusComposeMode(val label: String, val mediaType: String) {
  TEXT("Text", "text"),
  PHOTO("Photo", "image"),
  VIDEO("Video", "video"),
  VOICE("Voice", "voice"),
  AUDIO("Music", "audio"),
}

private fun parseStatusColor(hex: String): Color {
  return try {
    Color(android.graphics.Color.parseColor(hex))
  } catch (_: Exception) {
    Color(0xFF006874)
  }
}

@Composable
fun UpdatesScreen(
  statuses: List<WaStatus>,
  channels: List<WaChannel>,
  ownDisplayName: String,
  bridgeState: BridgeConnectionState,
  onPostStatus: (text: String, backgroundColor: String, mediaType: String, base64: String?, mimeType: String?, font: Int) -> Unit,
  onReplyToStatus: (WaStatus) -> Unit,
  onToggleFollowChannel: (WaChannel) -> Unit,
  onOpenChannel: (WaChannel) -> Unit,
  onOpenLinkedDevice: () -> Unit,
  resolveMediaUrl: (String?) -> String? = { it },
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var showComposeDialog by remember { mutableStateOf(false) }
  var viewingStatus by remember { mutableStateOf<WaStatus?>(null) }
  var playingStatusUrl by remember { mutableStateOf<String?>(null) }

  val audioPlayer = remember { InlineAudioPlayer() }
  val voiceRecorder = remember(context) { VoiceNoteRecorder(context) }

  DisposableEffect(Unit) {
    onDispose {
      audioPlayer.stop()
      voiceRecorder.stopAndDiscard()
    }
  }

  val myLatestStatus = statuses.firstOrNull { it.fromMe }
  val recentStatuses = statuses.filterNot { it.fromMe }

  if (showComposeDialog) {
    var mode by remember { mutableStateOf(StatusComposeMode.TEXT) }
    var draft by remember { mutableStateOf("") }
    var selectedHex by remember { mutableStateOf(waStatusColors.first().first) }
    var selectedFont by remember { mutableIntStateOf(1) }
    var pickedPayload by remember { mutableStateOf<PickedMediaPayload?>(null) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordSec by remember { mutableIntStateOf(0) }
    var recordedBase64 by remember { mutableStateOf<String?>(null) }
    var recordedMime by remember { mutableStateOf<String?>(null) }
    var mediaError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isRecording) {
      if (isRecording) {
        recordSec = 0
        while (isRecording && recordSec < 30) {
          delay(1000L)
          recordSec += 1
        }
        if (isRecording && recordSec >= 30) {
          isRecording = false
          val res = voiceRecorder.stopAndGetFile()
          if (res != null) {
            val (file, _, mime) = res
            recordedBase64 = MediaIoHelper.encodeFileBase64(file)
            recordedMime = mime
            file.delete()
          }
        }
      }
    }

    val photoPicker = rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
      if (uri != null) {
        pickedUri = uri
        scope.launch {
          MediaIoHelper.readUriPayload(context, uri, "image")
            .onSuccess {
              pickedPayload = it
              mediaError = null
            }
            .onFailure { mediaError = it.localizedMessage ?: "Failed to load image." }
        }
      }
    }

    val videoPicker = rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
      if (uri != null) {
        pickedUri = uri
        scope.launch {
          MediaIoHelper.readUriPayload(context, uri, "video")
            .onSuccess {
              pickedPayload = it
              mediaError = null
            }
            .onFailure { mediaError = it.localizedMessage ?: "Failed to load video." }
        }
      }
    }

    val audioPicker = rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
      if (uri != null) {
        pickedUri = uri
        scope.launch {
          MediaIoHelper.readUriPayload(context, uri, "audio")
            .onSuccess {
              pickedPayload = it
              if (draft.isBlank()) draft = it.fileName.substringBeforeLast('.')
              mediaError = null
            }
            .onFailure { mediaError = it.localizedMessage ?: "Failed to load audio file." }
        }
      }
    }

    val micPermission = rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
      if (granted) {
        isRecording = voiceRecorder.start()
      } else {
        mediaError = "Microphone permission is required for voice status."
      }
    }

    val canPost = when (mode) {
      StatusComposeMode.TEXT -> draft.trim().isNotEmpty()
      StatusComposeMode.PHOTO, StatusComposeMode.VIDEO, StatusComposeMode.AUDIO -> pickedPayload != null
      StatusComposeMode.VOICE -> !isRecording && !recordedBase64.isNullOrBlank()
    }

    AlertDialog(
      onDismissRequest = {
        if (isRecording) {
          isRecording = false
          voiceRecorder.stopAndDiscard()
        }
        showComposeDialog = false
      },
      title = { Text(stringResource(R.string.updates_dialog_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            StatusComposeMode.entries.forEach { item ->
              FilterChip(
                selected = mode == item,
                onClick = {
                  if (isRecording) {
                    isRecording = false
                    voiceRecorder.stopAndDiscard()
                  }
                  mode = item
                  pickedPayload = null
                  pickedUri = null
                  recordedBase64 = null
                  recordedMime = null
                  mediaError = null
                },
                label = { Text(item.label) },
                modifier = Modifier.testTag("status_mode_${item.mediaType}"),
              )
            }
          }

          when (mode) {
            StatusComposeMode.TEXT -> {
              OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 700) draft = it },
                placeholder = { Text(stringResource(R.string.updates_placeholder)) },
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("story_input_field"),
              )
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                waStatusFonts.forEach { (id, label) ->
                  FilterChip(
                    selected = selectedFont == id,
                    onClick = { selectedFont = id },
                    label = { Text(label) },
                  )
                }
              }
            }
            StatusComposeMode.PHOTO -> {
              if (pickedUri != null) {
                AsyncImage(
                  model = pickedUri,
                  contentDescription = "Selected status photo",
                  contentScale = ContentScale.Crop,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(14.dp)),
                )
              }
              OutlinedButton(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("status_pick_photo_button"),
              ) {
                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (pickedPayload != null) "Change photo" else "Choose photo")
              }
              OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 700) draft = it },
                placeholder = { Text("Add caption (optional)") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
              )
            }
            StatusComposeMode.VIDEO -> {
              OutlinedButton(
                onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("status_pick_video_button"),
              ) {
                Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(pickedPayload?.fileName ?: "Choose video (up to 18 MB)")
              }
              OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 700) draft = it },
                placeholder = { Text("Add caption (optional)") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
              )
            }
            StatusComposeMode.VOICE -> {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = parseStatusColor(selectedHex),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column {
                    Text(
                      text = when {
                        isRecording -> "Recording voice status..."
                        !recordedBase64.isNullOrBlank() -> "Voice status ready"
                        else -> "Tap mic to record (max 30s)"
                      },
                      style = MaterialTheme.typography.bodyMedium,
                      color = Color.White,
                    )
                    Text(
                      text = formatDuration(recordSec),
                      style = MaterialTheme.typography.labelLarge,
                      fontFamily = FontFamily.Monospace,
                      color = Color.White.copy(alpha = 0.85f),
                    )
                  }
                  Button(
                    onClick = {
                      if (isRecording) {
                        isRecording = false
                        val res = voiceRecorder.stopAndGetFile()
                        if (res != null) {
                          val (file, _, mime) = res
                          recordedBase64 = MediaIoHelper.encodeFileBase64(file)
                          recordedMime = mime
                          file.delete()
                        }
                      } else {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                          recordedBase64 = null
                          recordedMime = null
                          isRecording = voiceRecorder.start()
                        } else {
                          micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                      }
                    },
                    modifier = Modifier.testTag("status_record_voice_button"),
                  ) {
                    Icon(
                      imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRecording) "Stop" else "Record")
                  }
                }
              }
            }
            StatusComposeMode.AUDIO -> {
              Text(
                text = "Pick an audio or song file from your phone (WhatsApp's built-in licensed music catalog is only available in the official app).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedButton(
                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("status_pick_audio_button"),
              ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(pickedPayload?.fileName ?: "Choose music / audio file")
              }
              OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 120) draft = it },
                placeholder = { Text("Song title / caption (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }

          if (mode == StatusComposeMode.TEXT || mode == StatusComposeMode.VOICE || mode == StatusComposeMode.AUDIO) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              waStatusColors.forEach { (hex, color) ->
                val selected = hex == selectedHex
                Surface(
                  shape = CircleShape,
                  color = color,
                  border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
                  modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable { selectedHex = hex }
                    .testTag("story_color_${hex.removePrefix("#")}"),
                ) {}
              }
            }
          }

          if (!mediaError.isNullOrBlank()) {
            Text(
              text = mediaError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            when (mode) {
              StatusComposeMode.TEXT -> {
                onPostStatus(draft.trim(), selectedHex, "text", null, null, selectedFont)
              }
              StatusComposeMode.PHOTO -> {
                val p = pickedPayload ?: return@Button
                onPostStatus(draft.trim(), selectedHex, "image", p.base64, p.mimeType, selectedFont)
              }
              StatusComposeMode.VIDEO -> {
                val p = pickedPayload ?: return@Button
                onPostStatus(draft.trim(), selectedHex, "video", p.base64, p.mimeType, selectedFont)
              }
              StatusComposeMode.VOICE -> {
                val b64 = recordedBase64 ?: return@Button
                val mime = recordedMime ?: "audio/ogg; codecs=opus"
                val isOgg = mime.contains("ogg", ignoreCase = true)
                onPostStatus(
                  if (draft.isNotBlank()) draft.trim() else "Voice status",
                  selectedHex,
                  if (isOgg) "voice" else "audio",
                  b64,
                  mime,
                  selectedFont,
                )
              }
              StatusComposeMode.AUDIO -> {
                val p = pickedPayload ?: return@Button
                onPostStatus(draft.trim(), selectedHex, "audio", p.base64, p.mimeType, selectedFont)
              }
            }
            showComposeDialog = false
          },
          enabled = canPost,
          modifier = Modifier.testTag("post_story_button"),
        ) {
          Text(stringResource(R.string.updates_post_button))
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            if (isRecording) {
              isRecording = false
              voiceRecorder.stopAndDiscard()
            }
            showComposeDialog = false
          },
        ) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  val viewing = viewingStatus
  if (viewing != null) {
    val bg = parseStatusColor(viewing.backgroundColor)
    AlertDialog(
      onDismissRequest = {
        audioPlayer.stop()
        playingStatusUrl = null
        viewingStatus = null
      },
      containerColor = bg,
      titleContentColor = Color.White,
      textContentColor = Color.White,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          UserAvatar(
            name = viewing.senderName,
            photoUrl = resolveMediaUrl(viewing.avatarUrl),
            size = 38.dp,
            cornerRadius = 14.dp,
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(text = viewing.senderName, style = MaterialTheme.typography.titleMedium)
            Text(
              text = formatMillisRelativeTime(viewing.timestamp),
              style = MaterialTheme.typography.labelSmall,
              color = Color.White.copy(alpha = 0.8f),
            )
          }
        }
      },
      text = {
        val statusMediaUrl = resolveMediaUrl(viewing.mediaUrl)
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          when {
            viewing.mediaType == "image" && !statusMediaUrl.isNullOrBlank() -> {
              AsyncImage(
                model = statusMediaUrl,
                contentDescription = viewing.senderName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(260.dp)
                  .clip(RoundedCornerShape(16.dp)),
              )
            }
            viewing.mediaType == "video" && !statusMediaUrl.isNullOrBlank() -> {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(240.dp)
                  .clip(RoundedCornerShape(16.dp))
                  .background(Color.Black),
              ) {
                AndroidView(
                  factory = { ctx ->
                    VideoView(ctx).apply {
                      val mc = MediaController(ctx)
                      mc.setAnchorView(this)
                      setMediaController(mc)
                      setVideoURI(Uri.parse(statusMediaUrl))
                      setOnPreparedListener { it.start() }
                    }
                  },
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }
            (viewing.mediaType == "voice" || viewing.mediaType == "audio") && !statusMediaUrl.isNullOrBlank() -> {
              val isPlaying = playingStatusUrl == statusMediaUrl
              Button(
                onClick = {
                  val nowPlaying = audioPlayer.toggle(statusMediaUrl) { playingStatusUrl = null }
                  playingStatusUrl = if (nowPlaying) statusMediaUrl else null
                },
                shape = RoundedCornerShape(18.dp),
              ) {
                Icon(
                  imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = null,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = if (isPlaying) "Pause" else if (viewing.mediaType == "voice") "Play voice status" else "Play audio status",
                )
              }
            }
          }

          if (viewing.text.isNotBlank()) {
            Text(
              text = viewing.text,
              style = if (viewing.mediaType == "text") MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge,
              color = Color.White,
              textAlign = TextAlign.Center,
            )
          } else if (viewing.mediaType == "text") {
            Text(
              text = "Status",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              textAlign = TextAlign.Center,
            )
          }
        }
      },
      confirmButton = {
        if (!viewing.fromMe) {
          TextButton(
            onClick = {
              audioPlayer.stop()
              playingStatusUrl = null
              viewingStatus = null
              onReplyToStatus(viewing)
            },
          ) {
            Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.action_reply), color = Color.White)
          }
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            audioPlayer.stop()
            playingStatusUrl = null
            viewingStatus = null
          },
        ) {
          Text(text = stringResource(R.string.action_close), color = Color.White.copy(alpha = 0.85f))
        }
      },
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (bridgeState != BridgeConnectionState.CONNECTED) {
      item {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Devices,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
              text = stringResource(R.string.updates_not_linked_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenLinkedDevice) {
              Text(stringResource(R.string.action_link_device))
            }
          }
        }
      }
    }

    item {
      Text(
        text = stringResource(R.string.updates_status_section),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp),
      )
    }

    item {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(22.dp))
          .clickable {
            if (myLatestStatus != null) viewingStatus = myLatestStatus else showComposeDialog = true
          }
          .testTag("my_status_card"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(contentAlignment = Alignment.BottomEnd) {
            Surface(
              shape = RoundedCornerShape(20.dp),
              border = if (myLatestStatus != null) BorderStroke(2.5.dp, parseStatusColor(myLatestStatus.backgroundColor)) else null,
            ) {
              UserAvatar(
                name = ownDisplayName.ifBlank { "You" },
                photoUrl = resolveMediaUrl(myLatestStatus?.avatarUrl),
                size = 54.dp,
                cornerRadius = 18.dp,
              )
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp)) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
              }
            }
          }
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.updates_my_status), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
              text = myLatestStatus?.text ?: stringResource(R.string.updates_add_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          TextButton(
            onClick = { showComposeDialog = true },
            enabled = bridgeState == BridgeConnectionState.CONNECTED,
            modifier = Modifier.testTag("edit_story_button"),
          ) {
            Text(stringResource(R.string.updates_post_button))
          }
        }
      }
    }

    if (recentStatuses.isEmpty()) {
      item {
        Text(
          text = stringResource(R.string.empty_updates_body),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
      }
    } else {
      items(items = recentStatuses, key = { it.id }) { status ->
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { viewingStatus = status }
            .testTag("story_row_${status.id}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              shape = RoundedCornerShape(20.dp),
              border = BorderStroke(2.5.dp, parseStatusColor(status.backgroundColor)),
            ) {
              UserAvatar(
                name = status.senderName,
                photoUrl = resolveMediaUrl(status.avatarUrl),
                size = 48.dp,
                cornerRadius = 18.dp,
              )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(status.senderName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                text = status.text.ifBlank { status.mediaType },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = formatMillisRelativeTime(status.timestamp),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    item {
      Spacer(modifier = Modifier.height(8.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(
          text = stringResource(R.string.updates_channels_section),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }

    if (channels.isEmpty()) {
      item {
        EmptyStateView(
          icon = Icons.Rounded.AutoAwesome,
          title = stringResource(R.string.empty_channels_title),
          body = stringResource(R.string.empty_channels_body),
        )
      }
    } else {
      items(items = channels, key = { it.jid }) { channel ->
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { onOpenChannel(channel) }
            .testTag("channel_row_${channel.jid}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            UserAvatar(name = channel.name, photoUrl = resolveMediaUrl(channel.avatarUrl), size = 48.dp, cornerRadius = 18.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = channel.name,
                  style = MaterialTheme.typography.titleMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
                if (channel.isAdmin) {
                  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                      text = stringResource(R.string.channel_admin_badge),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
              }
              Text(
                text = channel.lastPost.ifBlank { channel.description.ifBlank { "${channel.subscribers} followers" } },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (channel.following) {
              OutlinedButton(
                onClick = { onToggleFollowChannel(channel) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
              ) {
                Text(stringResource(R.string.channel_following), style = MaterialTheme.typography.labelMedium)
              }
            } else {
              Button(
                onClick = { onToggleFollowChannel(channel) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
              ) {
                Text(stringResource(R.string.channel_follow), style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
      }
    }
  }
}
