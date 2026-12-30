package com.example.ui.components

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.bridge.InlineAudioPlayer
import com.example.bridge.WaMessage

@Composable
fun WaMediaContent(
  message: WaMessage,
  fullMediaUrl: String?,
  textColor: Color,
  audioPlayer: InlineAudioPlayer,
  playingUrl: String?,
  onPlayingUrlChange: (String?) -> Unit,
) {
  var openImageViewer by remember { mutableStateOf(false) }
  var openVideoViewer by remember { mutableStateOf(false) }

  if (openImageViewer && !fullMediaUrl.isNullOrBlank()) {
    Dialog(
      onDismissRequest = { openImageViewer = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(Color.Black.copy(alpha = 0.94f))
          .padding(12.dp),
      ) {
        AsyncImage(
          model = fullMediaUrl,
          contentDescription = message.text,
          contentScale = ContentScale.Fit,
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.Center),
        )
        IconButton(
          onClick = { openImageViewer = false },
          modifier = Modifier.align(Alignment.TopEnd),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
        }
      }
    }
  }

  if (openVideoViewer && !fullMediaUrl.isNullOrBlank()) {
    Dialog(
      onDismissRequest = { openVideoViewer = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(420.dp)
          .background(Color.Black),
      ) {
        AndroidView(
          factory = { ctx ->
            VideoView(ctx).apply {
              val mc = MediaController(ctx)
              mc.setAnchorView(this)
              setMediaController(mc)
              setVideoURI(Uri.parse(fullMediaUrl))
              setOnPreparedListener { it.start() }
            }
          },
          modifier = Modifier.fillMaxWidth().align(Alignment.Center),
        )
        IconButton(
          onClick = { openVideoViewer = false },
          modifier = Modifier.align(Alignment.TopEnd),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
        }
      }
    }
  }

  when (message.mediaType) {
    "sticker" -> {
      var loadFailed by remember(fullMediaUrl) { mutableStateOf(false) }
      if (!fullMediaUrl.isNullOrBlank() && !loadFailed) {
        AsyncImage(
          model = fullMediaUrl,
          contentDescription = "Sticker",
          contentScale = ContentScale.Fit,
          onError = { loadFailed = true },
          modifier = Modifier
            .size(164.dp)
            .clickable { openImageViewer = true },
        )
      } else {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
          modifier = Modifier.size(120.dp),
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.StickyNote2,
              contentDescription = "Sticker unavailable",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(30.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Sticker",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    "image" -> {
      if (!fullMediaUrl.isNullOrBlank()) {
        AsyncImage(
          model = fullMediaUrl,
          contentDescription = message.text,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { openImageViewer = true },
        )
        Spacer(modifier = Modifier.height(6.dp))
      }
    }
    "video" -> {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Black.copy(alpha = 0.72f),
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp)
          .clip(RoundedCornerShape(14.dp))
          .clickable(enabled = !fullMediaUrl.isNullOrBlank()) { openVideoViewer = true },
      ) {
        Box(contentAlignment = Alignment.Center) {
          Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = "Play video", tint = Color.Black, modifier = Modifier.size(30.dp))
            }
          }
          if (message.durationSeconds > 0) {
            Text(
              text = formatDuration(message.durationSeconds),
              style = MaterialTheme.typography.labelSmall,
              color = Color.White,
              modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(6.dp))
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
              .clickable(enabled = !fullMediaUrl.isNullOrBlank()) {
                val url = fullMediaUrl ?: return@clickable
                val nowPlaying = audioPlayer.toggle(url) { onPlayingUrlChange(null) }
                onPlayingUrlChange(if (nowPlaying) url else null)
              },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = textColor,
                modifier = Modifier.size(22.dp),
              )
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
            if (message.durationSeconds > 0) {
              Text(
                text = formatDuration(message.durationSeconds),
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.78f),
              )
            }
          }
        }
      }
      Spacer(modifier = Modifier.height(4.dp))
    }
    "document" -> {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = textColor.copy(alpha = 0.12f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Description, contentDescription = null, tint = textColor, modifier = Modifier.size(24.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = message.fileName ?: message.text,
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Spacer(modifier = Modifier.height(4.dp))
    }
  }
}

fun formatDuration(seconds: Int): String {
  val mins = seconds / 60
  val secs = seconds % 60
  return "%d:%02d".format(mins, secs)
}
