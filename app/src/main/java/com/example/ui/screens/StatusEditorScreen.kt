package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface as AndroidSurface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.MediaIoHelper
import com.example.bridge.PickedMediaPayload
import com.example.bridge.VoiceNoteRecorder
import com.example.ui.components.formatDuration
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class StatusPaletteTheme(
  val hex: String,
  val top: Color,
  val bottom: Color,
)

internal val statusPaletteThemes = listOf(
  StatusPaletteTheme("#006874", Color(0xFF007B89), Color(0xFF004750)),
  StatusPaletteTheme("#3949AB", Color(0xFF536DFE), Color(0xFF283593)),
  StatusPaletteTheme("#B34124", Color(0xFFD85A36), Color(0xFF7D2712)),
  StatusPaletteTheme("#2E6F40", Color(0xFF3E8E55), Color(0xFF1E4C2B)),
  StatusPaletteTheme("#6A1B9A", Color(0xFF8E24AA), Color(0xFF4A148C)),
  StatusPaletteTheme("#37474F", Color(0xFF546E7A), Color(0xFF263238)),
)

internal fun statusGradientForHex(hex: String): Brush {
  val found = statusPaletteThemes.firstOrNull { it.hex.equals(hex, ignoreCase = true) }
  if (found != null) return Brush.verticalGradient(listOf(found.top, found.bottom))
  val parsed = try {
    Color(android.graphics.Color.parseColor(hex))
  } catch (_: Exception) {
    Color(0xFF006874)
  }
  return Brush.verticalGradient(listOf(parsed, parsed.copy(alpha = 0.78f)))
}

internal fun statusTextStyleForFont(fontId: Int): Pair<FontFamily, FontWeight> = when (fontId) {
  2 -> FontFamily.Serif to FontWeight.Medium
  3 -> FontFamily.Monospace to FontWeight.Medium
  4 -> FontFamily.SansSerif to FontWeight.ExtraBold
  else -> FontFamily.SansSerif to FontWeight.SemiBold
}

private enum class EditorMode(val labelRes: Int, val mediaType: String) {
  TEXT(R.string.status_mode_text, "text"),
  PHOTO(R.string.status_mode_photo, "image"),
  VIDEO(R.string.status_mode_video, "video"),
  VOICE(R.string.status_mode_voice, "voice"),
  MUSIC(R.string.status_mode_music, "audio"),
}

@Composable
fun StatusEditorScreen(
  isPosting: Boolean,
  onBack: () -> Unit,
  onPostStatus: (
    text: String,
    backgroundColor: String,
    mediaType: String,
    base64: String?,
    mimeType: String?,
    font: Int,
    durationSeconds: Int,
    onDone: () -> Unit,
  ) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val voiceRecorder = remember(context) { VoiceNoteRecorder(context) }
  val audioPlayer = remember { InlineAudioPlayer() }

  var mode by remember { mutableStateOf(EditorMode.TEXT) }
  var paletteIndex by remember { mutableIntStateOf(0) }
  var selectedFont by remember { mutableIntStateOf(1) }
  var text by remember { mutableStateOf("") }
  var pickedPayload by remember { mutableStateOf<PickedMediaPayload?>(null) }
  var pickedUri by remember { mutableStateOf<Uri?>(null) }
  var isRecording by remember { mutableStateOf(false) }
  var recordSec by remember { mutableIntStateOf(0) }
  var recordedFile by remember { mutableStateOf<File?>(null) }
  var recordedBase64 by remember { mutableStateOf<String?>(null) }
  var recordedMime by remember { mutableStateOf<String?>(null) }
  var recordedDuration by remember { mutableIntStateOf(0) }
  var previewPlaying by remember { mutableStateOf(false) }
  var mediaError by remember { mutableStateOf<String?>(null) }

  fun cleanupVoiceFile() {
    audioPlayer.stop()
    previewPlaying = false
    recordedFile?.let { runCatching { it.delete() } }
    recordedFile = null
    recordedBase64 = null
    recordedMime = null
    recordedDuration = 0
  }

  BackHandler {
    voiceRecorder.stopAndDiscard()
    cleanupVoiceFile()
    onBack()
  }

  DisposableEffect(Unit) {
    onDispose {
      voiceRecorder.stopAndDiscard()
      audioPlayer.stop()
      recordedFile?.let { runCatching { it.delete() } }
    }
  }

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
          val (file, sec, mime) = res
          recordedFile = file
          recordedBase64 = MediaIoHelper.encodeFileBase64(file)
          recordedMime = mime
          recordedDuration = sec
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
            if (text.isBlank()) text = it.fileName.substringBeforeLast('.')
            mediaError = null
          }
          .onFailure { mediaError = it.localizedMessage ?: "Failed to load audio." }
      }
    }
  }

  val micPermission = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      cleanupVoiceFile()
      isRecording = voiceRecorder.start()
    } else {
      mediaError = "Microphone permission is required for voice status."
    }
  }

  val activeTheme = statusPaletteThemes[paletteIndex % statusPaletteThemes.size]
  val (fontFamily, fontWeight) = statusTextStyleForFont(selectedFont)
  val canPost = !isPosting && when (mode) {
    EditorMode.TEXT -> text.trim().isNotEmpty()
    EditorMode.PHOTO, EditorMode.VIDEO, EditorMode.MUSIC -> pickedPayload != null
    EditorMode.VOICE -> !isRecording && !recordedBase64.isNullOrBlank()
  }

  val bgModifier = when (mode) {
    EditorMode.PHOTO, EditorMode.VIDEO -> Modifier.background(Color.Black)
    else -> Modifier.background(statusGradientForHex(activeTheme.hex))
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .then(bgModifier)
      .statusBarsPadding()
      .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = {
            voiceRecorder.stopAndDiscard()
            cleanupVoiceFile()
            onBack()
          },
          modifier = Modifier.testTag("status_editor_close_button"),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = Color.White)
        }
        Spacer(modifier = Modifier.weight(1f))
        if (mode == EditorMode.TEXT) {
          IconButton(
            onClick = { selectedFont = if (selectedFont >= 4) 1 else selectedFont + 1 },
            modifier = Modifier.testTag("status_editor_font_button"),
          ) {
            Icon(Icons.Rounded.TextFields, contentDescription = stringResource(R.string.status_font_style), tint = Color.White)
          }
        }
        if (mode == EditorMode.TEXT || mode == EditorMode.VOICE || mode == EditorMode.MUSIC) {
          IconButton(
            onClick = { paletteIndex = (paletteIndex + 1) % statusPaletteThemes.size },
            modifier = Modifier.testTag("status_editor_palette_button"),
          ) {
            Icon(Icons.Rounded.Palette, contentDescription = "Background color", tint = Color.White)
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        EditorMode.entries.forEach { entry ->
          val selected = mode == entry
          FilterChip(
            selected = selected,
            onClick = {
              if (isRecording) {
                isRecording = false
                voiceRecorder.stopAndDiscard()
              }
              audioPlayer.stop()
              previewPlaying = false
              mode = entry
              pickedPayload = null
              pickedUri = null
              mediaError = null
            },
            label = { Text(stringResource(entry.labelRes), color = Color.White) },
            colors = FilterChipDefaults.filterChipColors(
              containerColor = Color.White.copy(alpha = 0.14f),
              selectedContainerColor = Color.White.copy(alpha = 0.34f),
            ),
            border = FilterChipDefaults.filterChipBorder(
              enabled = true,
              selected = selected,
              borderColor = Color.White.copy(alpha = 0.25f),
              selectedBorderColor = Color.White,
            ),
            modifier = Modifier.testTag("status_editor_mode_${entry.mediaType}"),
          )
        }
      }

      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
      ) {
        when (mode) {
          EditorMode.TEXT -> {
            BasicTextField(
              value = text,
              onValueChange = { if (it.length <= 700) text = it },
              textStyle = TextStyle(
                color = Color.White,
                fontSize = statusTextFontSize(text.length),
                lineHeight = statusTextLineHeight(text.length),
                letterSpacing = 0.2.sp,
                fontFamily = fontFamily,
                fontWeight = fontWeight,
                textAlign = TextAlign.Center,
              ),
              cursorBrush = SolidColor(Color.White),
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
              decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                  if (text.isEmpty()) {
                    Text(
                      text = stringResource(R.string.status_text_hint),
                      style = TextStyle(
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 24.sp,
                        lineHeight = 34.sp,
                        letterSpacing = 0.2.sp,
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        textAlign = TextAlign.Center,
                      ),
                    )
                  }
                  inner()
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .testTag("story_input_field"),
            )
          }
          EditorMode.PHOTO -> {
            if (pickedUri != null) {
              AsyncImage(
                model = pickedUri,
                contentDescription = "Selected photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxSize()
                  .clip(RoundedCornerShape(18.dp))
                  .clickable {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
              )
            } else {
              OutlinedButton(
                onClick = {
                  photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("status_pick_photo_button"),
              ) {
                Icon(Icons.Rounded.Image, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.status_pick_photo), color = Color.White)
              }
            }
          }
          EditorMode.VIDEO -> {
            val uri = pickedUri
            if (uri != null) {
              TextureVideoPreview(
                uri = uri,
                modifier = Modifier
                  .fillMaxSize()
                  .clip(RoundedCornerShape(18.dp)),
              )
            } else {
              OutlinedButton(
                onClick = {
                  videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                },
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("status_pick_video_button"),
              ) {
                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.status_pick_video), color = Color.White)
              }
            }
          }
          EditorMode.VOICE -> {
            val pulseTransition = rememberInfiniteTransition(label = "voice_pulse")
            val pulse by pulseTransition.animateFloat(
              initialValue = 1f,
              targetValue = if (isRecording) 1.18f else 1f,
              animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
              label = "pulse",
            )
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
              Text(
                text = formatDuration(if (isRecording) recordSec else recordedDuration),
                color = Color.White,
                fontSize = 42.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = when {
                  isRecording -> stringResource(R.string.status_voice_recording)
                  !recordedBase64.isNullOrBlank() -> "Ready to post"
                  else -> stringResource(R.string.status_voice_tap_record)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.85f),
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FilledIconButton(
                  onClick = {
                    if (isRecording) {
                      isRecording = false
                      val res = voiceRecorder.stopAndGetFile()
                      if (res != null) {
                        val (file, sec, mime) = res
                        recordedFile = file
                        recordedBase64 = MediaIoHelper.encodeFileBase64(file)
                        recordedMime = mime
                        recordedDuration = sec
                      }
                    } else {
                      val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                      if (granted) {
                        cleanupVoiceFile()
                        isRecording = voiceRecorder.start()
                      } else {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                      }
                    }
                  },
                  colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isRecording) MaterialTheme.colorScheme.error else Color.White,
                    contentColor = if (isRecording) Color.White else activeTheme.bottom,
                  ),
                  modifier = Modifier
                    .size(72.dp)
                    .scale(pulse)
                    .testTag("status_record_voice_button"),
                ) {
                  Icon(
                    imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (isRecording) "Stop recording" else "Record voice status",
                    modifier = Modifier.size(34.dp),
                  )
                }

                val file = recordedFile
                if (!isRecording && file != null && file.exists()) {
                  FilledIconButton(
                    onClick = {
                      val playing = audioPlayer.toggle(file.absolutePath) { previewPlaying = false }
                      previewPlaying = playing
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                      containerColor = Color.White.copy(alpha = 0.25f),
                      contentColor = Color.White,
                    ),
                    modifier = Modifier
                      .size(56.dp)
                      .testTag("status_voice_preview_button"),
                  ) {
                    Icon(
                      imageVector = if (previewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                      contentDescription = if (previewPlaying) "Pause preview" else "Play preview",
                      modifier = Modifier.size(28.dp),
                    )
                  }
                }
              }
            }
          }
          EditorMode.MUSIC -> {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.2f),
                modifier = Modifier.size(92.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
                }
              }
              if (pickedPayload != null) {
                Text(
                  text = pickedPayload?.fileName.orEmpty(),
                  style = MaterialTheme.typography.titleMedium,
                  color = Color.White,
                  textAlign = TextAlign.Center,
                )
              }
              Button(
                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("status_pick_audio_button"),
              ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (pickedPayload != null) "Change audio" else stringResource(R.string.status_pick_audio))
              }
            }
          }
        }
      }

      if (!mediaError.isNullOrBlank()) {
        Text(
          text = mediaError.orEmpty(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.errorContainer,
          textAlign = TextAlign.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        )
      }

      if (mode == EditorMode.TEXT || mode == EditorMode.VOICE || mode == EditorMode.MUSIC) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
          statusPaletteThemes.forEachIndexed { idx, theme ->
            val selected = idx == paletteIndex
            Surface(
              shape = CircleShape,
              color = theme.top,
              border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.4f)),
              modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable { paletteIndex = idx }
                .testTag("story_color_${theme.hex.removePrefix("#")}"),
            ) {}
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (mode != EditorMode.TEXT) {
          OutlinedTextField(
            value = text,
            onValueChange = { if (it.length <= 700) text = it },
            placeholder = { Text(stringResource(R.string.status_caption_hint), color = Color.White.copy(alpha = 0.7f)) },
            maxLines = 2,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = Color.Black.copy(alpha = 0.35f),
              unfocusedContainerColor = Color.Black.copy(alpha = 0.35f),
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
              focusedBorderColor = Color.White.copy(alpha = 0.8f),
              unfocusedBorderColor = Color.White.copy(alpha = 0.35f),
              cursorColor = Color.White,
            ),
            modifier = Modifier.weight(1f),
          )
        } else {
          Spacer(modifier = Modifier.weight(1f))
        }

        FloatingActionButton(
          onClick = {
            if (!canPost) return@FloatingActionButton
            when (mode) {
              EditorMode.TEXT -> onPostStatus(text.trim(), activeTheme.hex, "text", null, null, selectedFont, 0, onBack)
              EditorMode.PHOTO -> {
                val p = pickedPayload ?: return@FloatingActionButton
                onPostStatus(text.trim(), activeTheme.hex, "image", p.base64, p.mimeType, selectedFont, 0, onBack)
              }
              EditorMode.VIDEO -> {
                val p = pickedPayload ?: return@FloatingActionButton
                onPostStatus(text.trim(), activeTheme.hex, "video", p.base64, p.mimeType, selectedFont, 0, onBack)
              }
              EditorMode.VOICE -> {
                val b64 = recordedBase64 ?: return@FloatingActionButton
                val mime = recordedMime ?: "audio/ogg; codecs=opus"
                val isOgg = mime.contains("ogg", ignoreCase = true)
                onPostStatus(
                  text.trim().ifBlank { "Voice status" },
                  activeTheme.hex,
                  if (isOgg) "voice" else "audio",
                  b64,
                  mime,
                  selectedFont,
                  recordedDuration,
                ) {
                  cleanupVoiceFile()
                  onBack()
                }
              }
              EditorMode.MUSIC -> {
                val p = pickedPayload ?: return@FloatingActionButton
                onPostStatus(text.trim(), activeTheme.hex, "audio", p.base64, p.mimeType, selectedFont, 0, onBack)
              }
            }
          },
          containerColor = if (canPost || isPosting) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.25f),
          contentColor = Color.White,
          shape = CircleShape,
          elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            focusedElevation = 0.dp,
            hoveredElevation = 0.dp,
          ),
          modifier = Modifier.testTag("post_story_button"),
        ) {
          if (isPosting) {
            CircularProgressIndicator(
              color = Color.White,
              trackColor = Color.Transparent,
              strokeWidth = 2.5.dp,
              modifier = Modifier.size(22.dp),
            )
          } else {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.updates_post_button))
          }
        }
      }
    }
  }
}

@Composable
private fun TextureVideoPreview(
  uri: Uri,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var player by remember(uri) { mutableStateOf<MediaPlayer?>(null) }

  DisposableEffect(uri) {
    onDispose {
      runCatching { player?.stop() }
      runCatching { player?.release() }
      player = null
    }
  }

  Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
    AndroidView(
      factory = { ctx ->
        TextureView(ctx).apply {
          surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
              runCatching {
                val mp = MediaPlayer()
                mp.setDataSource(context, uri)
                mp.setSurface(AndroidSurface(st))
                mp.isLooping = true
                mp.setOnPreparedListener { it.start() }
                mp.prepareAsync()
                player = mp
              }
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
              runCatching { player?.stop() }
              runCatching { player?.release() }
              player = null
              return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
          }
        }
      },
      modifier = Modifier.fillMaxSize(),
    )
  }
}
