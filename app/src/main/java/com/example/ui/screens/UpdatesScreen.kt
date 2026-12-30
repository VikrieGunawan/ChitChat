package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.bridge.BridgeConnectionState
import com.example.bridge.WaChannel
import com.example.bridge.WaStatus
import com.example.ui.components.EmptyStateView
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatMillisRelativeTime

private val waStatusColors = listOf(
  "#006874" to Color(0xFF006874),
  "#3949AB" to Color(0xFF3949AB),
  "#B34124" to Color(0xFFB34124),
  "#2E6F40" to Color(0xFF2E6F40),
  "#37474F" to Color(0xFF37474F),
)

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
  onPostStatus: (String, String) -> Unit,
  onReplyToStatus: (WaStatus) -> Unit,
  onToggleFollowChannel: (WaChannel) -> Unit,
  onOpenChannel: (WaChannel) -> Unit,
  onOpenLinkedDevice: () -> Unit,
  resolveMediaUrl: (String?) -> String? = { it },
  modifier: Modifier = Modifier,
) {
  var showComposeDialog by remember { mutableStateOf(false) }
  var viewingStatus by remember { mutableStateOf<WaStatus?>(null) }

  val myLatestStatus = statuses.firstOrNull { it.fromMe }
  val recentStatuses = statuses.filterNot { it.fromMe }

  if (showComposeDialog) {
    var draft by remember { mutableStateOf("") }
    var selectedHex by remember { mutableStateOf(waStatusColors.first().first) }
    AlertDialog(
      onDismissRequest = { showComposeDialog = false },
      title = { Text(stringResource(R.string.updates_dialog_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
      },
      confirmButton = {
        Button(
          onClick = {
            if (draft.trim().isNotEmpty()) {
              onPostStatus(draft.trim(), selectedHex)
              showComposeDialog = false
            }
          },
          enabled = draft.trim().isNotEmpty(),
          modifier = Modifier.testTag("post_story_button"),
        ) {
          Text(stringResource(R.string.updates_post_button))
        }
      },
      dismissButton = {
        TextButton(onClick = { showComposeDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  val viewing = viewingStatus
  if (viewing != null) {
    val bg = parseStatusColor(viewing.backgroundColor)
    AlertDialog(
      onDismissRequest = { viewingStatus = null },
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
            .padding(vertical = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (viewing.mediaType == "image" && !statusMediaUrl.isNullOrBlank()) {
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
          if (viewing.text.isNotBlank()) {
            Text(
              text = viewing.text,
              style = if (viewing.mediaType == "image") MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineSmall,
              color = Color.White,
              textAlign = TextAlign.Center,
            )
          } else if (viewing.mediaType != "image") {
            Text(
              text = viewing.mediaType.replaceFirstChar { it.uppercase() },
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
        TextButton(onClick = { viewingStatus = null }) {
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
