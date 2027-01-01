package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun UserAvatar(
  name: String,
  photoUrl: String?,
  size: Dp = 48.dp,
  cornerRadius: Dp = 18.dp,
  isGroup: Boolean = false,
  isChannel: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(cornerRadius)
  val placeholderIcon = when {
    isChannel -> Icons.Rounded.Campaign
    isGroup -> Icons.Rounded.Group
    else -> Icons.Rounded.Person
  }
  Box(
    modifier = modifier
      .size(size)
      .clip(shape)
      .background(MaterialTheme.colorScheme.primaryContainer),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = placeholderIcon,
      contentDescription = name,
      tint = MaterialTheme.colorScheme.onPrimaryContainer,
      modifier = Modifier.size(size * 0.54f),
    )
    if (!photoUrl.isNullOrBlank()) {
      AsyncImage(
        model = photoUrl,
        contentDescription = name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Composable
fun ExpressiveLoadingBox(modifier: Modifier = Modifier) {
  val primary = MaterialTheme.colorScheme.primary
  val transition = rememberInfiniteTransition(label = "expressive_loader")
  val rotation by transition.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1600, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "rotation",
  )
  val pulse by transition.animateFloat(
    initialValue = 0.78f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 700),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "pulse",
  )

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.size(34.dp)) {
      val s = size.minDimension * pulse
      val topLeft = Offset((size.width - s) / 2f, (size.height - s) / 2f)
      rotate(rotation) {
        drawRoundRect(
          color = primary,
          topLeft = topLeft,
          size = Size(s, s),
          cornerRadius = CornerRadius(s * 0.36f, s * 0.36f),
        )
      }
    }
  }
}

@Composable
fun EmptyStateView(
  icon: ImageVector,
  title: String,
  body: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 32.dp, vertical = 48.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.primaryContainer,
      modifier = Modifier.size(72.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.size(32.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(20.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      color = MaterialTheme.colorScheme.onBackground,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = body,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
fun AppBannerCard(
  visible: Boolean,
  icon: ImageVector,
  text: String,
  containerColor: Color,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible && text.isNotBlank(),
    enter = expandVertically() + fadeIn(),
    exit = shrinkVertically() + fadeOut(),
  ) {
    Surface(
      modifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp),
      shape = RoundedCornerShape(18.dp),
      color = containerColor,
      contentColor = contentColor,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
          text = text,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
        )
      }
    }
  }
}

fun formatRelativeTime(timestamp: Timestamp?): String {
  if (timestamp == null) return ""
  val date = timestamp.toDate()
  val now = Calendar.getInstance()
  val target = Calendar.getInstance().apply { time = date }
  return if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
    now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
  ) {
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
  } else {
    SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
  }
}

fun formatMessageTime(timestamp: Timestamp?): String {
  if (timestamp == null) return ""
  return SimpleDateFormat("HH:mm", Locale.getDefault()).format(timestamp.toDate())
}

fun formatMillisRelativeTime(millis: Long): String {
  if (millis <= 0L) return ""
  val date = java.util.Date(millis)
  val now = Calendar.getInstance()
  val target = Calendar.getInstance().apply { time = date }
  return if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
    now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
  ) {
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
  } else {
    SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
  }
}

fun formatMillisMessageTime(millis: Long): String {
  if (millis <= 0L) return ""
  return SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(millis))
}

fun formatLastSeenMillis(millis: Long): String {
  if (millis <= 0L) return ""
  val date = java.util.Date(millis)
  val now = Calendar.getInstance()
  val target = Calendar.getInstance().apply { time = date }
  val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
  return when {
    now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
      now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) -> "today at $timeStr"
    now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
      now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 -> "yesterday at $timeStr"
    else -> "${SimpleDateFormat("MMM d", Locale.getDefault()).format(date)} at $timeStr"
  }
}

@Composable
fun StatusRingAvatar(
  name: String,
  photoUrl: String?,
  totalSegments: Int,
  viewedSegments: Int,
  size: Dp = 54.dp,
  ringWidth: Dp = 2.8.dp,
  isGroup: Boolean = false,
  isChannel: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val primary = MaterialTheme.colorScheme.primary
  val tertiary = MaterialTheme.colorScheme.tertiary
  val viewedColor = MaterialTheme.colorScheme.outlineVariant
  val safeTotal = totalSegments.coerceAtLeast(0)
  val safeViewed = viewedSegments.coerceIn(0, safeTotal)
  val ringAlpha by animateFloatAsState(
    targetValue = if (safeTotal > 0) 1f else 0f,
    animationSpec = tween(durationMillis = 360),
    label = "status_ring_alpha",
  )
  val innerSize by animateDpAsState(
    targetValue = if (safeTotal > 0) size - ringWidth * 2 - 5.dp else size,
    animationSpec = spring(),
    label = "status_ring_inner_size",
  )
  val arcReveal by animateFloatAsState(
    targetValue = if (safeTotal > 0) 1f else 0f,
    animationSpec = tween(durationMillis = 420),
    label = "status_ring_sweep",
  )

  Box(
    modifier = modifier.size(size),
    contentAlignment = Alignment.Center,
  ) {
    if (ringAlpha > 0.01f && safeTotal > 0) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val strokePx = ringWidth.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
        val gap = if (safeTotal <= 1) 0f else 8f
        val fullSweep = (360f - gap * safeTotal) / safeTotal
        val animatedSweep = fullSweep * arcReveal
        val activeBrush = Brush.sweepGradient(listOf(primary, tertiary, primary))
        for (i in 0 until safeTotal) {
          val startAngle = -90f + i * (fullSweep + gap)
          val isViewed = i < safeViewed
          if (isViewed) {
            drawArc(
              color = viewedColor.copy(alpha = viewedColor.alpha * ringAlpha),
              startAngle = startAngle,
              sweepAngle = animatedSweep,
              useCenter = false,
              topLeft = Offset(inset, inset),
              size = arcSize,
              style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
          } else {
            drawArc(
              brush = activeBrush,
              alpha = ringAlpha,
              startAngle = startAngle,
              sweepAngle = animatedSweep,
              useCenter = false,
              topLeft = Offset(inset, inset),
              size = arcSize,
              style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
          }
        }
      }
    }
    UserAvatar(
      name = name,
      photoUrl = photoUrl,
      size = innerSize,
      cornerRadius = innerSize / 2f,
      isGroup = isGroup,
      isChannel = isChannel,
    )
  }
}
