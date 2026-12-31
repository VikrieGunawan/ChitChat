package com.example.ui.components

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.view.Surface as AndroidSurface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.WaMessage

@Composable
fun WaMediaContent(
  message: WaMessage,
  fullMediaUrl: String?,
  textColor: Color,
  isDownloading: Boolean,
  onDownloadClick: () -> Unit,
  audioPlayer: InlineAudioPlayer,
  playingUrl: String?,
  onPlayingUrlChange: (String?) -> Unit,
  fullBleedOverlay: (@Composable () -> Unit)? = null,
) {
  var openImageViewer by remember { mutableStateOf(false) }
  var openVideoViewer by remember { mutableStateOf(false) }
  val needsDownload = !message.mediaDownloaded && !message.fromMe
  val isPendingUpload = message.fromMe && message.status == "pending"

  if (openImageViewer && !fullMediaUrl.isNullOrBlank()) {
    Dialog(
      onDismissRequest = { openImageViewer = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.96f)),
      ) {
        AsyncImage(
          model = fullMediaUrl,
          contentDescription = message.text,
          contentScale = ContentScale.Fit,
          modifier = Modifier
            .fillMaxSize()
            .align(Alignment.Center),
        )
        IconButton(
          onClick = { openImageViewer = false },
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 16.dp, end = 12.dp),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = Color.White)
        }
      }
    }
  }

  if (openVideoViewer && !fullMediaUrl.isNullOrBlank()) {
    Dialog(
      onDismissRequest = { openVideoViewer = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      var videoBuffering by remember(fullMediaUrl) { mutableStateOf(true) }
      var videoError by remember(fullMediaUrl) { mutableStateOf(false) }
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black),
        contentAlignment = Alignment.Center,
      ) {
        if (videoError) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(48.dp))
            Text(stringResource(R.string.status_video_error), color = Color.White, style = MaterialTheme.typography.bodyMedium)
          }
        } else {
          InlineDialogTextureVideoPlayer(
            url = fullMediaUrl,
            onReady = { videoBuffering = false },
            onBuffering = { videoBuffering = it },
            onError = {
              videoBuffering = false
              videoError = true
            },
            modifier = Modifier.fillMaxSize(),
          )
          if (videoBuffering) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(44.dp))
          }
        }
        IconButton(
          onClick = { openVideoViewer = false },
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 16.dp, end = 12.dp),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = Color.White)
        }
      }
    }
  }

  val aspectRatio = remember(message.width, message.height) {
    if (message.width > 0 && message.height > 0) {
      (message.width.toFloat() / message.height.toFloat()).coerceIn(0.65f, 1.8f)
    } else {
      4f / 3f
    }
  }

  when (message.mediaType) {
    "sticker" -> {
      var loadFailed by remember(fullMediaUrl, message.mediaDownloaded) { mutableStateOf(false) }
      if (needsDownload || isDownloading) {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
          modifier = Modifier
            .size(144.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = !isDownloading, onClick = onDownloadClick),
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(12.dp),
          ) {
            if (isDownloading) {
              CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
            } else {
              Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.media_tap_download), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = if (isDownloading) stringResource(R.string.media_downloading) else formatMediaSize(message.mediaSize, "Sticker"),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else if (!fullMediaUrl.isNullOrBlank() && !loadFailed) {
        SubcomposeAsyncImage(
          model = fullMediaUrl,
          contentDescription = "Sticker",
          contentScale = ContentScale.Fit,
          loading = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            }
          },
          error = {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDownloadClick),
              contentAlignment = Alignment.Center,
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_retry), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.sticker_load_error), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          },
          onError = { loadFailed = true },
          modifier = Modifier
            .size(164.dp)
            .clickable { openImageViewer = true },
        )
      } else {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
          modifier = Modifier
            .size(124.dp)
            .clickable(onClick = onDownloadClick),
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(12.dp),
          ) {
            Icon(
              imageVector = if (loadFailed) Icons.Rounded.Refresh else Icons.Rounded.StickyNote2,
              contentDescription = stringResource(R.string.sticker_load_error),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(28.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = if (loadFailed) stringResource(R.string.action_retry) else "Sticker",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    "image" -> {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(aspectRatio)
          .background(Color.Black.copy(alpha = 0.14f))
          .clickable(enabled = !isDownloading) {
            if (needsDownload || fullMediaUrl.isNullOrBlank()) {
              onDownloadClick()
            } else {
              openImageViewer = true
            }
          },
        contentAlignment = Alignment.Center,
      ) {
        if (needsDownload || isDownloading) {
          DownloadMediaOverlay(
            label = if (isDownloading) stringResource(R.string.media_downloading) else formatMediaSize(message.mediaSize, stringResource(R.string.media_tap_download)),
            isDownloading = isDownloading,
            isVideo = false,
          )
        } else if (!fullMediaUrl.isNullOrBlank()) {
          SubcomposeAsyncImage(
            model = fullMediaUrl,
            contentDescription = message.text,
            contentScale = ContentScale.Crop,
            loading = {
              Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
              }
            },
            error = {
              DownloadMediaOverlay(
                label = stringResource(R.string.action_retry),
                isDownloading = false,
                isVideo = false,
                isRetry = true,
              )
            },
            modifier = Modifier.fillMaxSize(),
          )
        }
        if (isPendingUpload) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
          }
        }
        if (fullBleedOverlay != null) {
          Box(
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .fillMaxWidth()
              .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
              .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.CenterEnd,
          ) {
            fullBleedOverlay()
          }
        }
      }
    }
    "video" -> {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(aspectRatio)
          .background(Color(0xFF14181C))
          .clickable(enabled = !isDownloading) {
            if (needsDownload || fullMediaUrl.isNullOrBlank()) {
              onDownloadClick()
            } else {
              openVideoViewer = true
            }
          },
        contentAlignment = Alignment.Center,
      ) {
        if (needsDownload || isDownloading) {
          DownloadMediaOverlay(
            label = if (isDownloading) stringResource(R.string.media_downloading) else formatMediaSize(message.mediaSize, stringResource(R.string.media_tap_download)),
            isDownloading = isDownloading,
            isVideo = true,
          )
        } else {
          Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(52.dp)) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = "Play video", tint = Color.Black, modifier = Modifier.size(32.dp))
            }
          }
        }
        if (isPendingUpload) {
          LinearProgressIndicator(
            modifier = Modifier
              .align(Alignment.TopCenter)
              .fillMaxWidth(),
          )
        }
        if (message.durationSeconds > 0) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = 0.6f),
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(8.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              Icon(Icons.Rounded.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
              Text(
                text = formatDuration(message.durationSeconds),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
              )
            }
          }
        }
        if (fullBleedOverlay != null) {
          Box(
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(horizontal = 8.dp, vertical = 5.dp),
          ) {
            fullBleedOverlay()
          }
        }
      }
    }
    "voice", "audio" -> {
      val isPlaying = playingUrl != null && playingUrl == fullMediaUrl
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = textColor.copy(alpha = 0.12f),
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp)),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            shape = CircleShape,
            color = textColor.copy(alpha = 0.2f),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(40.dp)
              .clip(CircleShape)
              .clickable(enabled = !isDownloading) {
                if (needsDownload || fullMediaUrl.isNullOrBlank()) {
                  onDownloadClick()
                } else {
                  val nowPlaying = audioPlayer.toggle(fullMediaUrl) { onPlayingUrlChange(null) }
                  onPlayingUrlChange(if (nowPlaying) fullMediaUrl else null)
                }
              },
          ) {
            Box(contentAlignment = Alignment.Center) {
              when {
                isDownloading -> CircularProgressIndicator(color = textColor, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                needsDownload -> Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.media_tap_download), tint = textColor, modifier = Modifier.size(22.dp))
                else -> Icon(
                  imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = if (isPlaying) "Pause" else "Play",
                  tint = textColor,
                  modifier = Modifier.size(22.dp),
                )
              }
            }
          }
          Icon(
            imageVector = if (message.mediaType == "voice") Icons.Rounded.Mic else Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = textColor.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (message.mediaType == "voice") "Voice note" else "Audio",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = textColor,
            )
            val meta = when {
              isDownloading -> stringResource(R.string.media_downloading)
              needsDownload -> formatMediaSize(message.mediaSize, stringResource(R.string.media_tap_download))
              message.durationSeconds > 0 -> formatDuration(message.durationSeconds)
              else -> ""
            }
            if (meta.isNotBlank()) {
              Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.78f),
              )
            }
          }
        }
      }
      if (isPendingUpload) {
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
          color = textColor,
          trackColor = textColor.copy(alpha = 0.25f),
          modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
    }
    "document" -> {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = textColor.copy(alpha = 0.12f),
        modifier = Modifier
          .fillMaxWidth()
          .clickable(enabled = needsDownload && !isDownloading, onClick = onDownloadClick),
      ) {
        Row(
          modifier = Modifier.padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = if (needsDownload) Icons.Rounded.Download else Icons.Rounded.Description,
            contentDescription = null,
            tint = textColor,
            modifier = Modifier.size(24.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = message.fileName ?: message.text,
              style = MaterialTheme.typography.bodySmall,
              color = textColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (message.mediaSize > 0L) {
              Text(
                text = formatMediaSize(message.mediaSize, ""),
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.72f),
              )
            }
          }
        }
      }
      Spacer(modifier = Modifier.height(4.dp))
    }
  }
}

@Composable
private fun DownloadMediaOverlay(
  label: String,
  isDownloading: Boolean,
  isVideo: Boolean,
  isRetry: Boolean = false,
) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = Color.Black.copy(alpha = 0.62f),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      when {
        isDownloading -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
        isRetry -> Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        isVideo -> Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        else -> Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
      )
    }
  }
}

@Composable
private fun InlineDialogTextureVideoPlayer(
  url: String,
  onReady: () -> Unit,
  onBuffering: (Boolean) -> Unit,
  onError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }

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
        val tv = this
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
          override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
            onBuffering(true)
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
                isLooping = true
                setOnVideoSizeChangedListener { _, vw, vh ->
                  fitVideoCenter(tv, vw, vh)
                }
                setOnInfoListener { _, what, _ ->
                  when (what) {
                    MediaPlayer.MEDIA_INFO_BUFFERING_START -> onBuffering(true)
                    MediaPlayer.MEDIA_INFO_BUFFERING_END,
                    MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> onBuffering(false)
                  }
                  false
                }
                setOnPreparedListener { ready ->
                  onReady()
                  ready.start()
                }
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
            if (mp.videoWidth > 0 && mp.videoHeight > 0) fitVideoCenter(tv, mp.videoWidth, mp.videoHeight)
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

private fun fitVideoCenter(view: TextureView, videoWidth: Int, videoHeight: Int) {
  val vw = view.width.toFloat()
  val vh = view.height.toFloat()
  if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return
  val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
  val viewAspect = vw / vh
  val sx: Float
  val sy: Float
  if (videoAspect > viewAspect) {
    sx = 1f
    sy = viewAspect / videoAspect
  } else {
    sx = videoAspect / viewAspect
    sy = 1f
  }
  val matrix = Matrix()
  matrix.setScale(sx, sy, vw / 2f, vh / 2f)
  view.setTransform(matrix)
}

fun formatDuration(seconds: Int): String {
  val mins = seconds / 60
  val secs = seconds % 60
  return "%d:%02d".format(mins, secs)
}

fun formatMediaSize(bytes: Long, fallback: String): String {
  if (bytes <= 0L) return fallback
  val kb = bytes / 1024.0
  return if (kb >= 1024.0) "%.1f MB".format(kb / 1024.0) else "%.0f KB".format(kb)
}
