package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.BridgeConnectionState
import com.example.bridge.WaChannel
import com.example.bridge.WaStatusGroup
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusRingAvatar
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatMillisRelativeTime

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun UpdatesScreen(
  statusGroups: List<WaStatusGroup>,
  viewedStatusIds: Set<String>,
  channels: List<WaChannel>,
  ownDisplayName: String,
  bridgeState: BridgeConnectionState,
  onOpenStatusEditor: () -> Unit,
  onOpenStatusViewer: (String) -> Unit,
  onToggleFollowChannel: (WaChannel) -> Unit,
  onToggleMuteChannel: (WaChannel) -> Unit = {},
  onOpenChannel: (WaChannel) -> Unit,
  onOpenLinkedDevice: () -> Unit,
  resolveMediaUrl: (String?) -> String? = { it },
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var channelActionTarget by remember { mutableStateOf<WaChannel?>(null) }
  val myGroup = statusGroups.firstOrNull { it.fromMe }
  val others = statusGroups.filterNot { it.fromMe }
  val mutedGroups = others.filter { group -> group.items.all { it.muted } }
  val unmutedOthers = others.filterNot { group -> group.items.all { it.muted } }
  val recentGroups = unmutedOthers.filter { group -> group.items.any { !it.viewed && it.id !in viewedStatusIds } }
  val viewedGroups = unmutedOthers.filter { group -> group.items.all { it.viewed || it.id in viewedStatusIds } }

  val targetChannel = channelActionTarget
  if (targetChannel != null) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { channelActionTarget = null },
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
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            UserAvatar(
              name = targetChannel.name,
              photoUrl = resolveMediaUrl(targetChannel.avatarUrl),
              size = 50.dp,
              cornerRadius = 18.dp,
              isChannel = true,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = targetChannel.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${targetChannel.subscribers} followers" + if (targetChannel.muted) " · Muted" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Surface(
              color = Color.Transparent,
              onClick = {
                onToggleMuteChannel(targetChannel)
                channelActionTarget = null
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = if (targetChannel.muted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                  text = stringResource(if (targetChannel.muted) R.string.channel_unmute_action else R.string.channel_mute_action),
                  style = MaterialTheme.typography.bodyLarge,
                )
              }
            }
            Surface(
              color = Color.Transparent,
              onClick = {
                onOpenChannel(targetChannel)
                channelActionTarget = null
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.OpenInNew,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(text = "Open channel", style = MaterialTheme.typography.bodyLarge)
              }
            }
            Surface(
              color = Color.Transparent,
              onClick = {
                onToggleFollowChannel(targetChannel)
                channelActionTarget = null
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Campaign,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                  text = stringResource(if (targetChannel.following) R.string.channel_unfollow else R.string.channel_follow),
                  style = MaterialTheme.typography.bodyLarge,
                )
              }
            }
            Surface(
              color = Color.Transparent,
              onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ChitChat", targetChannel.name))
                android.widget.Toast.makeText(context, "Channel name copied", android.widget.Toast.LENGTH_SHORT).show()
                channelActionTarget = null
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.ContentCopy,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(text = "Copy name", style = MaterialTheme.typography.bodyLarge)
              }
            }
          }
        }
      }
    }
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
      val myCount = myGroup?.items?.size ?: 0
      val myLatest = myGroup?.items?.lastOrNull()
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(22.dp))
          .clickable {
            if (myGroup != null) onOpenStatusViewer("__me__") else onOpenStatusEditor()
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
            StatusRingAvatar(
              name = ownDisplayName.ifBlank { "You" },
              photoUrl = resolveMediaUrl(myGroup?.avatarUrl),
              totalSegments = myCount,
              viewedSegments = 0,
              size = 56.dp,
            )
            if (myCount == 0) {
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                  )
                }
              }
            }
          }
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.updates_my_status),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            val subtitle = when {
              myCount > 1 -> "${stringResource(R.string.status_updates_count_format, myCount)} · ${formatMillisRelativeTime(myGroup?.latestTimestamp ?: 0L)}"
              myLatest != null -> myLatest.text.ifBlank { myLatest.mediaType }.ifBlank { formatMillisRelativeTime(myLatest.timestamp) }
              else -> stringResource(R.string.updates_add_hint)
            }
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          FilledTonalIconButton(
            onClick = onOpenStatusEditor,
            enabled = bridgeState == BridgeConnectionState.CONNECTED,
            modifier = Modifier.testTag("edit_story_button"),
          ) {
            Icon(
              imageVector = if (myCount > 0) Icons.Rounded.Add else Icons.Rounded.Edit,
              contentDescription = stringResource(R.string.status_editor_title),
            )
          }
        }
      }
    }

    if (others.isEmpty()) {
      item {
        Text(
          text = stringResource(R.string.empty_updates_body),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
      }
    } else {
      if (recentGroups.isNotEmpty()) {
        item {
          Text(
            text = stringResource(R.string.updates_recent_header),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
          )
        }
        items(items = recentGroups, key = { "recent_${it.groupKey}" }) { group ->
          StatusGroupRow(
            group = group,
            viewedCount = group.items.count { it.viewed || it.id in viewedStatusIds },
            avatarUrl = resolveMediaUrl(group.avatarUrl),
            onClick = { onOpenStatusViewer(group.senderJid) },
            modifier = Modifier.animateItem(),
          )
        }
      }

      if (viewedGroups.isNotEmpty()) {
        item {
          Text(
            text = stringResource(R.string.status_viewed_header),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
          )
        }
        items(items = viewedGroups, key = { "viewed_${it.groupKey}" }) { group ->
          StatusGroupRow(
            group = group,
            viewedCount = group.items.size,
            avatarUrl = resolveMediaUrl(group.avatarUrl),
            onClick = { onOpenStatusViewer(group.senderJid) },
            modifier = Modifier.animateItem(),
          )
        }
      }

      if (mutedGroups.isNotEmpty()) {
        item {
          Text(
            text = stringResource(R.string.status_muted_header),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
          )
        }
        items(items = mutedGroups, key = { "muted_${it.groupKey}" }) { group ->
          StatusGroupRow(
            group = group,
            viewedCount = group.items.size,
            avatarUrl = resolveMediaUrl(group.avatarUrl),
            onClick = { onOpenStatusViewer(group.senderJid) },
            modifier = Modifier.animateItem(),
          )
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
            .combinedClickable(
              onClick = { onOpenChannel(channel) },
              onLongClick = { channelActionTarget = channel },
            )
            .testTag("channel_row_${channel.jid}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            UserAvatar(name = channel.name, photoUrl = resolveMediaUrl(channel.avatarUrl), size = 48.dp, cornerRadius = 18.dp, isChannel = true)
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
                if (channel.muted) {
                  Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = stringResource(R.string.channel_muted_badge),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                  )
                }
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

@Composable
private fun StatusGroupRow(
  group: WaStatusGroup,
  viewedCount: Int,
  avatarUrl: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val latest = group.items.lastOrNull()
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .clickable(onClick = onClick)
      .testTag("story_group_${group.groupKey}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      StatusRingAvatar(
        name = group.senderName,
        photoUrl = avatarUrl,
        totalSegments = group.items.size,
        viewedSegments = viewedCount,
        size = 54.dp,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = group.senderName,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = if (viewedCount < group.items.size) FontWeight.SemiBold else FontWeight.Normal,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val meta = buildString {
          if (group.items.size > 1) {
            append("${group.items.size} updates · ")
          }
          val preview = latest?.text?.takeIf { it.isNotBlank() } ?: latest?.mediaType.orEmpty()
          if (preview.isNotBlank()) append(preview)
        }
        Text(
          text = meta.ifBlank { formatMillisRelativeTime(group.latestTimestamp) },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = formatMillisRelativeTime(group.latestTimestamp),
        style = MaterialTheme.typography.labelSmall,
        color = if (viewedCount < group.items.size) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
