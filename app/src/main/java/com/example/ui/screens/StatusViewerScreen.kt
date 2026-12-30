package com.example.ui.screens

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.view.Surface as AndroidSurface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.WaStatus
import com.example.bridge.WaStatusGroup
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatDuration
import com.example.ui.components.formatMillisRelativeTime
import kotlinx.coroutines.delay

@Composable
fun StatusViewerScreen(
  group: WaStatusGroup?,
  resolveMediaUrl: (String?) -> String?,
  onMarkViewed: (String) -> Unit,
  onReply: (WaStatus, String, () -> Unit) -> Unit,
  onAddMoreStatus: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  if (group == null || group.items.isEmpty()) {
    LaunchedEffect(Unit) { onBack() }
    return
  }

  val items = group.items
  var currentIndex by remember(group.groupKey) { mutableIntStateOf(0) }
  val safeIndex = currentIndex.coerceIn(0, items.lastIndex)
  val status = items[safeIndex]
  val mediaUrl = resolveMediaUrl(status.mediaUrl)

  var isPaused by remember { mutableStateOf(false) }
  var progress by remember(status.id) { mutableFloatStateOf(0f) }
  var mediaDurationMs by remember(status.id) { mutableLongStateOf(6000L) }
  var isVideoBuffering by remember(status.id) { mutableStateOf(status.mediaType == "video") }
  var videoError by remember(status.id) { mutableStateOf(false) }
  var audioPlaying by remember(status.id) { mutableStateOf(false) }
  var replyText by remember(status.id) { mutableStateOf("") }
  var isTypingReply by remember { mutableStateOf(false) }

  val audioPlayer = remember { InlineAudioPlayer() }

  LaunchedEffect(status.id) {
    onMarkViewed(status.id)
    audioPlayer.stop()
    audioPlaying = false
    mediaDurationMs = when (status.mediaType) {
      "video", "voice", "audio" -> if (status.durationSeconds > 0) status.durationSeconds * 1000L else 15_000L
      else -> 6000L
    }
    if ((status.mediaType == "voice" || status.mediaType == "audio") && !mediaUrl.isNullOrBlank()) {
      val started = audioPlayer.toggle(mediaUrl) { audioPlaying = false }
      audioPlaying = started
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      audioPlayer.stop()
    }
  }

  val holdTimer = isPaused || isTypingReply || replyText.isNotBlank() || (status.mediaType == "video" && isVideoBuffering && !videoError)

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
      onBack()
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
        .pointerInput(safeIndex, items.size) {
          detectTapGestures(
            onPress = {
              isPaused = true
              tryAwaitRelease()
              isPaused = false
            },
            onTap = { offset ->
              if (offset.x < size.width * 0.3f) {
                if (safeIndex > 0) currentIndex = safeIndex - 1
              } else {
                if (safeIndex < items.lastIndex) currentIndex = safeIndex + 1 else onBack()
              }
            },
          )
        },
      contentAlignment = Alignment.Center,
    ) {
      when {
        status.mediaType == "image" && !mediaUrl.isNullOrBlank() -> {
          AsyncImage(
            model = mediaUrl,
            contentDescription = status.senderName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
          )
        }
        status.mediaType == "video" && !mediaUrl.isNullOrBlank() -> {
          if (videoError) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(48.dp))
              Text(stringResource(R.string.status_video_error), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
            }
          } else {
            StatusTextureVideoPlayer(
              url = mediaUrl,
              paused = isPaused || isTypingReply || replyText.isNotBlank(),
              onPrepared = { durationMs ->
                isVideoBuffering = false
                if (durationMs > 1000L) mediaDurationMs = durationMs
              },
              onBufferingChanged = { isVideoBuffering = it },
              onError = {
                isVideoBuffering = false
                videoError = true
              },
              onCompleted = {
                if (safeIndex < items.lastIndex) currentIndex = safeIndex + 1 else onBack()
              },
              modifier = Modifier.fillMaxSize(),
            )
            if (isVideoBuffering) {
              CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(40.dp))
            }
          }
        }
        (status.mediaType == "voice" || status.mediaType == "audio") && !mediaUrl.isNullOrBlank() -> {
          val pulseTransition = rememberInfiniteTransition(label = "status_audio_pulse")
          val pulse by pulseTransition.animateFloat(
            initialValue = 1f,
            targetValue = if (audioPlaying) 1.14f else 1f,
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
          Text(
            text = status.text.ifBlank { "Status" },
            color = Color.White,
            fontSize = if (status.text.length > 140) 22.sp else 30.sp,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            textAlign = TextAlign.Center,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 28.dp),
          )
        }
      }
    }

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(110.dp)
        .align(Alignment.TopCenter)
        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))),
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
        IconButton(onClick = onBack, modifier = Modifier.testTag("status_viewer_back_button")) {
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
          Text(
            text = group.senderName,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${formatMillisRelativeTime(status.timestamp)} · ${safeIndex + 1}/${items.size}",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f),
          )
        }
      }
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter)
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
        .padding(horizontal = 14.dp, vertical = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      if ((status.mediaType == "image" || status.mediaType == "video") && status.text.isNotBlank()) {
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
private fun StatusTextureVideoPlayer(
  url: String,
  paused: Boolean,
  onPrepared: (Long) -> Unit,
  onBufferingChanged: (Boolean) -> Unit,
  onError: () -> Unit,
  onCompleted: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }

  LaunchedEffect(paused, player) {
    val mp = player ?: return@LaunchedEffect
    runCatching {
      if (paused && mp.isPlaying) mp.pause()
      else if (!paused && !mp.isPlaying) mp.start()
    }
  }

  DisposableEffect(url) {
    onDispose {
      runCatching { player?.stop() }
      runCatching { player?.release() }
      player = null
    }
  }

  AndroidView(
    factory = { ctx ->
      TextureView(ctx).apply {
        val textureView = this
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
          override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
            onBufferingChanged(true)
            runCatching {
              val mp = MediaPlayer().apply {
                setAudioAttributes(
                  AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
                )
                setDataSource(url)
                setSurface(AndroidSurface(st))
                isLooping = false
                setOnVideoSizeChangedListener { _, vw, vh ->
                  applyCenterFitTransform(textureView, vw, vh)
                }
                setOnInfoListener { _, what, _ ->
                  when (what) {
                    MediaPlayer.MEDIA_INFO_BUFFERING_START -> onBufferingChanged(true)
                    MediaPlayer.MEDIA_INFO_BUFFERING_END,
                    MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> onBufferingChanged(false)
                  }
                  false
                }
                setOnPreparedListener { ready ->
                  onPrepared(ready.duration.toLong())
                  if (!paused) ready.start()
                }
                setOnCompletionListener { onCompleted() }
                setOnErrorListener { _, _, _ ->
                  onError()
                  true
                }
                prepareAsync()
              }
              player = mp
            }.onFailure {
              onError()
            }
          }

          override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
            val mp = player ?: return
            if (mp.videoWidth > 0 && mp.videoHeight > 0) {
              applyCenterFitTransform(textureView, mp.videoWidth, mp.videoHeight)
            }
          }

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
    modifier = modifier,
  )
}

private fun applyCenterFitTransform(view: TextureView, videoWidth: Int, videoHeight: Int) {
  val viewWidth = view.width.toFloat()
  val viewHeight = view.height.toFloat()
  if (viewWidth <= 0f || viewHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) return
  val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
  val viewAspect = viewWidth / viewHeight
  val scaleX: Float
  val scaleY: Float
  if (videoAspect > viewAspect) {
    scaleX = 1f
    scaleY = viewAspect / videoAspect
  } else {
    scaleX = videoAspect / viewAspect
    scaleY = 1f
  }
  val matrix = Matrix()
  matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
  view.setTransform(matrix)
}
