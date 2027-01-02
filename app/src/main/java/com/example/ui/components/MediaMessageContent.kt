package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.WaMessage

@OptIn(ExperimentalFoundationApi::class)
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
  fullHdMediaUrl: String? = null,
  isDownloadingHd: Boolean = false,
  onDownloadHdClick: () -> Unit = {},
  onLongPress: () -> Unit = {},
) {
  var openImageViewer by remember { mutableStateOf(false) }
  var openVideoViewer by remember { mutableStateOf(false) }
  val needsDownload = !message.mediaDownloaded && !message.fromMe
  val isPendingUpload = message.fromMe && message.status == "pending"
  val activeImageUrl = if (message.hasHd && message.hdMediaDownloaded && !fullHdMediaUrl.isNullOrBlank()) {
    fullHdMediaUrl
  } else {
    fullMediaUrl
  }
  val activeVideoUrl = if (message.hasHd && message.hdMediaDownloaded && !fullHdMediaUrl.isNullOrBlank()) {
    fullHdMediaUrl
  } else {
    fullMediaUrl
  }

  if (openImageViewer && !activeImageUrl.isNullOrBlank()) {
    FullscreenImageViewerDialog(
      imageUrl = activeImageUrl,
      contentDescription = message.text.ifBlank { "Image" },
      onDismiss = { openImageViewer = false },
    )
  }

  if (openVideoViewer && !activeVideoUrl.isNullOrBlank()) {
    Dialog(
      onDismissRequest = { openVideoViewer = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      var videoBuffering by remember(activeVideoUrl) { mutableStateOf(true) }
      var videoProgress by remember(activeVideoUrl) { mutableFloatStateOf(0f) }
      var videoError by remember(activeVideoUrl) { mutableStateOf(false) }
      var videoErrorDetail by remember(activeVideoUrl) { mutableStateOf("") }
      var videoRetryNonce by remember(activeVideoUrl) { mutableIntStateOf(0) }
      var isPaused by remember(activeVideoUrl) { mutableStateOf(false) }
      var isMuted by remember(activeVideoUrl) { mutableStateOf(false) }
      var showControls by remember(activeVideoUrl) { mutableStateOf(true) }
      var durationMs by remember(activeVideoUrl) { mutableLongStateOf((message.durationSeconds * 1000L).coerceAtLeast(0L)) }
      var positionMs by remember(activeVideoUrl) { mutableLongStateOf(0L) }
      var isSeeking by remember(activeVideoUrl) { mutableStateOf(false) }
      var sliderMs by remember(activeVideoUrl) { mutableFloatStateOf(0f) }
      var seekNonce by remember(activeVideoUrl) { mutableIntStateOf(0) }
      var seekTargetMs by remember(activeVideoUrl) { mutableLongStateOf(0L) }

      LaunchedEffect(showControls, isPaused, isSeeking, videoBuffering) {
        if (showControls && !isPaused && !isSeeking && !videoBuffering) {
          kotlinx.coroutines.delay(3500L)
          showControls = false
        }
      }

      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black)
          .clickable { showControls = !showControls },
        contentAlignment = Alignment.Center,
      ) {
        if (videoError) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 24.dp),
          ) {
            Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(48.dp))
            Text(stringResource(R.string.chat_video_error), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            if (videoErrorDetail.isNotBlank()) {
              Text(
                text = videoErrorDetail,
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Button(
              onClick = {
                videoError = false
                videoErrorDetail = ""
                videoBuffering = true
                isPaused = false
                videoRetryNonce += 1
              },
              shape = RoundedCornerShape(18.dp),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(stringResource(R.string.action_retry))
            }
          }
        } else {
          val playUrl = if (videoRetryNonce > 0) {
            val sep = if (activeVideoUrl.contains("?")) "&" else "?"
            "${activeVideoUrl}${sep}r=$videoRetryNonce"
          } else {
            activeVideoUrl
          }
          CachedVideoTexturePlayer(
            url = playUrl,
            paused = isPaused,
            looping = false,
            muted = isMuted,
            seekRequest = if (seekNonce > 0) seekNonce to seekTargetMs else null,
            onPositionChanged = { pos ->
              if (!isSeeking) {
                positionMs = pos
                sliderMs = pos.toFloat()
              }
            },
            onPrepared = { dur ->
              if (dur > 0L) durationMs = dur
            },
            onDownloadProgress = { videoProgress = it },
            onBufferingChanged = { videoBuffering = it },
            onCompleted = {
              isPaused = true
              positionMs = durationMs
              sliderMs = durationMs.toFloat()
              showControls = true
            },
            onError = { reason ->
              videoBuffering = false
              videoErrorDetail = reason
              videoError = true
            },
            modifier = Modifier.fillMaxSize(),
          )
          if (videoBuffering) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
              if (videoProgress in 0.01f..0.99f) {
                CircularProgressIndicator(
                  progress = { videoProgress },
                  color = Color.White,
                  trackColor = Color.Transparent,
                  strokeWidth = 3.dp,
                  modifier = Modifier.size(44.dp),
                )
                Text(
                  text = "${(videoProgress * 100).toInt()}%",
                  color = Color.White.copy(alpha = 0.9f),
                  style = MaterialTheme.typography.labelMedium,
                )
              } else {
                CircularProgressIndicator(
                  color = Color.White,
                  trackColor = Color.Transparent,
                  strokeWidth = 3.dp,
                  modifier = Modifier.size(44.dp),
                )
              }
            }
          }
        }

        AnimatedVisibility(
          visible = showControls || videoError,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.fillMaxSize(),
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            Box(
              modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
                .padding(horizontal = 12.dp, vertical = 18.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(onClick = { isMuted = !isMuted }) {
                  Icon(
                    imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    contentDescription = if (isMuted) "Unmute" else "Mute",
                    tint = Color.White,
                  )
                }
                if (message.hasHd && !fullHdMediaUrl.isNullOrBlank()) {
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = if (message.hdMediaDownloaded) 0.24f else 0.16f),
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(12.dp))
                      .clickable(enabled = !message.hdMediaDownloaded && !isDownloadingHd, onClick = onDownloadHdClick),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      when {
                        isDownloadingHd -> CircularProgressIndicator(
                          color = Color.White,
                          trackColor = Color.Transparent,
                          strokeWidth = 1.8.dp,
                          modifier = Modifier.size(12.dp),
                        )
                        !message.hdMediaDownloaded -> Icon(
                          imageVector = Icons.Rounded.Download,
                          contentDescription = stringResource(R.string.media_hd_download),
                          tint = Color.White,
                          modifier = Modifier.size(13.dp),
                        )
                      }
                      Text(
                        text = if (!message.hdMediaDownloaded && message.hdMediaSize > 0L) {
                          "${stringResource(R.string.media_hd_badge)} · ${formatMediaSize(message.hdMediaSize, "")}"
                        } else {
                          stringResource(R.string.media_hd_badge)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                      )
                    }
                  }
                }
                IconButton(onClick = { openVideoViewer = false }) {
                  Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = Color.White,
                  )
                }
              }
            }

            if (!videoError && !videoBuffering) {
              Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
                onClick = {
                  if (durationMs > 0L && positionMs >= durationMs - 250L && isPaused) {
                    seekTargetMs = 0L
                    positionMs = 0L
                    sliderMs = 0f
                    seekNonce += 1
                    isPaused = false
                  } else {
                    isPaused = !isPaused
                  }
                },
                modifier = Modifier
                  .align(Alignment.Center)
                  .size(64.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (isPaused) "Play" else "Pause",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp),
                  )
                }
              }
            }

            if (!videoError && durationMs > 0L) {
              Column(
                modifier = Modifier
                  .align(Alignment.BottomCenter)
                  .fillMaxWidth()
                  .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                  .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                val maxDur = durationMs.toFloat().coerceAtLeast(1f)
                Slider(
                  value = sliderMs.coerceIn(0f, maxDur),
                  onValueChange = { value ->
                    isSeeking = true
                    sliderMs = value
                  },
                  onValueChangeFinished = {
                    val target = sliderMs.toLong().coerceIn(0L, durationMs)
                    seekTargetMs = target
                    positionMs = target
                    seekNonce += 1
                    isSeeking = false
                  },
                  valueRange = 0f..maxDur,
                  colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                  ),
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = formatDuration((if (isSeeking) sliderMs.toLong() else positionMs).toInt() / 1000),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                  )
                  Text(
                    text = formatDuration((durationMs / 1000L).toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  val aspectRatio = remember(message.width, message.height) {
    if (message.width > 0 && message.height > 0) {
      (message.width.toFloat() / message.height.toFloat()).coerceIn(0.45f, 2.2f)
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
            .combinedClickable(
              enabled = true,
              onClick = { if (!isDownloading) onDownloadClick() },
              onLongClick = onLongPress,
            ),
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
            .combinedClickable(
              onClick = { openImageViewer = true },
              onLongClick = onLongPress,
            ),
        )
      } else {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
          modifier = Modifier
            .size(124.dp)
            .combinedClickable(
              onClick = onDownloadClick,
              onLongClick = onLongPress,
            ),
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
          .combinedClickable(
            onClick = {
              if (!isDownloading) {
                if (needsDownload || fullMediaUrl.isNullOrBlank()) {
                  onDownloadClick()
                } else {
                  openImageViewer = true
                }
              }
            },
            onLongClick = onLongPress,
          ),
        contentAlignment = Alignment.Center,
      ) {
        if (needsDownload || isDownloading) {
          DownloadMediaOverlay(
            label = if (isDownloading) stringResource(R.string.media_downloading) else formatMediaSize(message.mediaSize, stringResource(R.string.media_tap_download)),
            isDownloading = isDownloading,
            isVideo = false,
          )
        } else if (!activeImageUrl.isNullOrBlank()) {
          SubcomposeAsyncImage(
            model = activeImageUrl,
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
        if (message.hasHd && !fullHdMediaUrl.isNullOrBlank() && !needsDownload) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = if (message.hdMediaDownloaded) 0.55f else 0.72f),
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(8.dp)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .clickable(enabled = !message.hdMediaDownloaded && !isDownloadingHd, onClick = onDownloadHdClick),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              when {
                isDownloadingHd -> CircularProgressIndicator(
                  color = Color.White,
                  trackColor = Color.Transparent,
                  strokeWidth = 1.8.dp,
                  modifier = Modifier.size(12.dp),
                )
                !message.hdMediaDownloaded -> Icon(
                  imageVector = Icons.Rounded.Download,
                  contentDescription = stringResource(R.string.media_hd_download),
                  tint = Color.White,
                  modifier = Modifier.size(13.dp),
                )
              }
              Text(
                text = if (!message.hdMediaDownloaded && message.hdMediaSize > 0L) {
                  "${stringResource(R.string.media_hd_badge)} · ${formatMediaSize(message.hdMediaSize, "")}"
                } else {
                  stringResource(R.string.media_hd_badge)
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
              )
            }
          }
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
      val context = LocalContext.current
      var videoThumb by remember(fullMediaUrl, message.mediaDownloaded) { mutableStateOf<android.graphics.Bitmap?>(null) }
      LaunchedEffect(fullMediaUrl, message.mediaDownloaded) {
        if (!needsDownload && !fullMediaUrl.isNullOrBlank()) {
          videoThumb = getCachedVideoThumbnail(context, fullMediaUrl)
        }
      }
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(aspectRatio)
          .background(Color(0xFF14181C))
          .combinedClickable(
            onClick = {
              if (!isDownloading) {
                if (needsDownload || fullMediaUrl.isNullOrBlank()) {
                  onDownloadClick()
                } else {
                  openVideoViewer = true
                }
              }
            },
            onLongClick = onLongPress,
          ),
        contentAlignment = Alignment.Center,
      ) {
        val thumbBmp = videoThumb
        if (thumbBmp != null && !thumbBmp.isRecycled && !needsDownload) {
          Image(
            bitmap = thumbBmp.asImageBitmap(),
            contentDescription = message.text.ifBlank { "Video" },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(Color.Black.copy(alpha = 0.22f)),
          )
        }
        if (needsDownload || isDownloading) {
          DownloadMediaOverlay(
            label = if (isDownloading) stringResource(R.string.media_downloading) else formatMediaSize(message.mediaSize, stringResource(R.string.media_tap_download)),
            isDownloading = isDownloading,
            isVideo = true,
          )
        } else {
          Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(54.dp)) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = "Play video", tint = Color.Black, modifier = Modifier.size(34.dp))
            }
          }
        }
        if (message.hasHd && !fullHdMediaUrl.isNullOrBlank() && !needsDownload) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = if (message.hdMediaDownloaded) 0.55f else 0.72f),
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(8.dp)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .clickable(enabled = !message.hdMediaDownloaded && !isDownloadingHd, onClick = onDownloadHdClick),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              when {
                isDownloadingHd -> CircularProgressIndicator(
                  color = Color.White,
                  trackColor = Color.Transparent,
                  strokeWidth = 1.8.dp,
                  modifier = Modifier.size(12.dp),
                )
                !message.hdMediaDownloaded -> Icon(
                  imageVector = Icons.Rounded.Download,
                  contentDescription = stringResource(R.string.media_hd_download),
                  tint = Color.White,
                  modifier = Modifier.size(13.dp),
                )
              }
              Text(
                text = if (!message.hdMediaDownloaded && message.hdMediaSize > 0L) {
                  "${stringResource(R.string.media_hd_badge)} · ${formatMediaSize(message.hdMediaSize, "")}"
                } else {
                  stringResource(R.string.media_hd_badge)
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
              )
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
          .widthIn(min = 216.dp, max = 264.dp)
          .clip(RoundedCornerShape(14.dp)),
      ) {
        Row(
          modifier = Modifier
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
                isDownloading -> CircularProgressIndicator(
                  color = textColor,
                  trackColor = Color.Transparent,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(20.dp),
                )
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
          Column(modifier = Modifier.weight(1f, fill = false)) {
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
          modifier = Modifier.widthIn(min = 216.dp, max = 264.dp).clip(RoundedCornerShape(4.dp)),
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
    }
    "document" -> {
      val context = LocalContext.current
      val scope = rememberCoroutineScope()
      val style = remember(message.fileName, message.mimeType) {
        DocumentHelper.styleFor(message.fileName, message.mimeType)
      }
      val isPdf = remember(message.fileName, message.mimeType) {
        DocumentHelper.isPdf(message.fileName, message.mimeType)
      }
      var pdfPreview by remember(message.id, fullMediaUrl) { mutableStateOf<android.graphics.Bitmap?>(null) }
      var isOpening by remember(message.id) { mutableStateOf(false) }

      LaunchedEffect(isPdf, fullMediaUrl, message.mediaDownloaded) {
        if (isPdf && !needsDownload && !fullMediaUrl.isNullOrBlank()) {
          pdfPreview = DocumentHelper.renderPdfFirstPage(
            context = context,
            messageId = message.id,
            url = fullMediaUrl,
            fileName = message.fileName ?: message.text,
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = textColor.copy(alpha = 0.09f),
        modifier = Modifier
          .widthIn(min = 228.dp, max = 276.dp)
          .clip(RoundedCornerShape(14.dp))
          .combinedClickable(
            onClick = {
              if (!isDownloading && !isOpening) {
                when {
                  needsDownload || fullMediaUrl.isNullOrBlank() -> onDownloadClick()
                  else -> {
                    isOpening = true
                    scope.launch {
                      val res = DocumentHelper.ensureLocalDocument(
                        context = context,
                        messageId = message.id,
                        url = fullMediaUrl,
                        fileName = message.fileName ?: message.text,
                      )
                      isOpening = false
                      res.onSuccess { file ->
                        val opened = DocumentHelper.openFile(context, file, message.mimeType)
                        if (!opened) {
                          android.widget.Toast.makeText(
                            context,
                            "No app found to open ${style.badgeLabel} files.",
                            android.widget.Toast.LENGTH_SHORT,
                          ).show()
                        }
                      }.onFailure { err ->
                        android.widget.Toast.makeText(
                          context,
                          err.localizedMessage ?: "Failed to open document.",
                          android.widget.Toast.LENGTH_SHORT,
                        ).show()
                      }
                    }
                  }
                }
              }
            },
            onLongClick = onLongPress,
          ),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          if (isPdf && pdfPreview != null) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
                .background(Color.White),
            ) {
              Image(
                bitmap = pdfPreview!!.asImageBitmap(),
                contentDescription = message.fileName ?: "PDF preview",
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
              )
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = style.accentColor,
                modifier = Modifier
                  .align(Alignment.TopStart)
                  .padding(8.dp),
              ) {
                Text(
                  text = "PDF",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = style.containerColor,
              modifier = Modifier.size(44.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = style.icon,
                  contentDescription = style.badgeLabel,
                  tint = style.accentColor,
                  modifier = Modifier.size(24.dp),
                )
              }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = message.fileName ?: message.text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(modifier = Modifier.height(2.dp))
              val meta = buildString {
                append(style.badgeLabel)
                if (message.mediaSize > 0L) {
                  append(" • ")
                  append(formatMediaSize(message.mediaSize, ""))
                }
                if (needsDownload) {
                  append(" • Tap to download")
                }
              }
              Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            when {
              isDownloading || isOpening -> CircularProgressIndicator(
                color = style.accentColor,
                strokeWidth = 2.dp,
                modifier = Modifier.size(20.dp),
              )
              needsDownload -> Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = stringResource(R.string.media_tap_download),
                tint = textColor.copy(alpha = 0.8f),
                modifier = Modifier.size(20.dp),
              )
              else -> Icon(
                imageVector = Icons.Rounded.OpenInNew,
                contentDescription = "Open document",
                tint = textColor.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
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
