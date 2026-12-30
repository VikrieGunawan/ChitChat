package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.bridge.WaChannel
import com.example.bridge.WaChat
import com.example.bridge.WaContactInfo
import com.example.bridge.WaSharedMedia
import com.example.data.ConversationFlag
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatLastSeenMillis
import com.example.ui.components.formatMillisRelativeTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactInfoScreen(
  chatJid: String,
  chat: WaChat?,
  channel: WaChannel?,
  contactInfo: WaContactInfo?,
  isLoading: Boolean,
  starredCount: Int,
  resolveMediaUrl: (String?) -> String?,
  onLoadInfo: (String) -> Unit,
  onBack: () -> Unit,
  onOpenChat: (String) -> Unit,
  onToggleFlag: (ConversationFlag, Boolean) -> Unit,
  onToggleFollowChannel: ((WaChannel) -> Unit)? = null,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current

  LaunchedEffect(chatJid) {
    if (chatJid.isNotBlank()) onLoadInfo(chatJid)
  }

  val isChannel = chatJid.endsWith("@newsletter") || channel != null || contactInfo?.isChannel == true
  val isGroup = !isChannel && (chatJid.endsWith("@g.us") || chat?.isGroup == true || contactInfo?.isGroup == true)
  val title = contactInfo?.name?.takeIf { it.isNotBlank() }
    ?: channel?.name?.takeIf { it.isNotBlank() }
    ?: chat?.name?.takeIf { it.isNotBlank() }
    ?: chatJid.substringBefore("@")
  val avatarUrl = resolveMediaUrl(contactInfo?.avatarUrl ?: channel?.avatarUrl ?: chat?.avatarUrl)
  val phone = contactInfo?.phone?.takeIf { it.isNotBlank() } ?: chat?.phone.orEmpty()
  val formattedPhone = if (phone.isNotBlank() && !isGroup && !isChannel) "+$phone" else ""
  val isPinned = chat?.pinned ?: contactInfo?.pinned ?: false
  val isMuted = chat?.muted ?: contactInfo?.muted ?: false
  val isArchived = chat?.archived ?: contactInfo?.archived ?: false
  val online = contactInfo?.online ?: chat?.online ?: false
  val lastSeen = maxOf(contactInfo?.lastSeen ?: 0L, chat?.lastSeen ?: 0L)
  val aboutText = contactInfo?.about?.takeIf { it.isNotBlank() }
    ?: channel?.description.orEmpty()
  val membersCount = contactInfo?.groupParticipantsCount ?: 0
  val followersCount = maxOf(contactInfo?.channelSubscribers ?: 0L, channel?.subscribers ?: 0L)

  val topBarTitleRes = when {
    isChannel -> R.string.channel_info_title
    isGroup -> R.string.group_info_title
    else -> R.string.contact_info_title
  }

  val copyToast = stringResource(R.string.contact_info_copied)

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("contact_info_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
          }
        },
        title = { Text(stringResource(topBarTitleRes)) },
        actions = {
          IconButton(
            onClick = { onLoadInfo(chatJid) },
            modifier = Modifier.testTag("contact_info_refresh_button"),
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_retry))
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .navigationBarsPadding(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (isLoading) {
        item {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp)),
          )
        }
      }

      item {
        Surface(
          shape = RoundedCornerShape(26.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            UserAvatar(
              name = title,
              photoUrl = avatarUrl,
              size = 104.dp,
              cornerRadius = 36.dp,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
              text = title,
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
            )
            val heroSubtitle = when {
              isChannel && followersCount > 0L -> stringResource(R.string.contact_info_followers_format, followersCount.toString())
              isGroup && membersCount > 0 -> stringResource(R.string.contact_info_members_format, membersCount)
              formattedPhone.isNotBlank() -> formattedPhone
              else -> ""
            }
            if (heroSubtitle.isNotBlank()) {
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = heroSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (!isGroup && !isChannel) FontFamily.Monospace else FontFamily.Default,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            val presenceLabel = when {
              isGroup || isChannel -> null
              online -> stringResource(R.string.status_online)
              lastSeen > 0L -> "${stringResource(R.string.status_last_seen_prefix)} ${formatLastSeenMillis(lastSeen)}"
              else -> null
            }
            if (!presenceLabel.isNullOrBlank()) {
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = presenceLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
              QuickActionPill(
                icon = Icons.AutoMirrored.Rounded.Chat,
                label = stringResource(R.string.contact_info_message),
                onClick = onBack,
                modifier = Modifier
                  .weight(1f)
                  .testTag("contact_info_message_button"),
              )
              if (formattedPhone.isNotBlank()) {
                QuickActionPill(
                  icon = Icons.Rounded.ContentCopy,
                  label = stringResource(R.string.action_copy),
                  onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Phone", formattedPhone))
                    Toast.makeText(context, copyToast, Toast.LENGTH_SHORT).show()
                  },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("contact_info_copy_button"),
                )
              }
              if (!isChannel) {
                QuickActionPill(
                  icon = Icons.Rounded.PushPin,
                  label = stringResource(if (isPinned) R.string.action_unpin else R.string.action_pin),
                  highlighted = isPinned,
                  onClick = { onToggleFlag(ConversationFlag.PINNED, !isPinned) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("contact_info_pin_button"),
                )
                QuickActionPill(
                  icon = Icons.Rounded.NotificationsOff,
                  label = stringResource(if (isMuted) R.string.action_unmute else R.string.action_mute),
                  highlighted = isMuted,
                  onClick = { onToggleFlag(ConversationFlag.MUTED, !isMuted) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("contact_info_mute_button"),
                )
              }
            }

            if (isChannel && channel != null && onToggleFollowChannel != null) {
              Spacer(modifier = Modifier.height(14.dp))
              if (channel.following) {
                OutlinedButton(
                  onClick = { onToggleFollowChannel(channel) },
                  shape = RoundedCornerShape(16.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_info_unfollow_button"),
                ) {
                  Text(stringResource(R.string.channel_unfollow))
                }
              } else {
                Button(
                  onClick = { onToggleFollowChannel(channel) },
                  shape = RoundedCornerShape(16.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_info_follow_button"),
                ) {
                  Text(stringResource(R.string.channel_follow))
                }
              }
            }
          }
        }
      }

      if (contactInfo?.isBlocked == true) {
        item {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("contact_info_blocked_banner"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Block,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Text(
                text = stringResource(R.string.contact_info_blocked_banner),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        }
      }

      item {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = stringResource(if (isGroup || isChannel) R.string.contact_info_description else R.string.contact_info_about),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = aboutText.ifBlank { stringResource(R.string.contact_info_no_about) },
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            val updatedAt = contactInfo?.aboutUpdatedAt ?: 0L
            if (updatedAt > 0L) {
              Text(
                text = formatMillisRelativeTime(updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (isChannel && channel != null) {
              Spacer(modifier = Modifier.height(4.dp))
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Text(
                  text = if (channel.isAdmin) "Admin · Can post updates" else "Follower · Read-only",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      if (formattedPhone.isNotBlank()) {
        item {
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(22.dp))
              .clickable {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Phone", formattedPhone))
                Toast.makeText(context, copyToast, Toast.LENGTH_SHORT).show()
              },
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
              Spacer(modifier = Modifier.width(14.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.contact_info_phone), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formattedPhone, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
              }
              Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.contact_info_copy_number), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
          }
        }
      }

      item {
        val mediaList = contactInfo?.sharedMedia.orEmpty()
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = stringResource(R.string.contact_info_media),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = (contactInfo?.mediaCount ?: 0).toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (mediaList.isEmpty()) {
              Text(
                text = stringResource(R.string.contact_info_no_media),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                mediaList.forEach { item ->
                  SharedMediaThumb(
                    item = item,
                    fullUrl = resolveMediaUrl(item.mediaUrl),
                  )
                }
              }
            }
          }
        }
      }

      val commonGroups = contactInfo?.commonGroups.orEmpty()
      if (!isGroup && !isChannel && commonGroups.isNotEmpty()) {
        item {
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            ) {
              Text(
                text = "${stringResource(R.string.contact_info_common_groups)} (${commonGroups.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
              )
              commonGroups.forEachIndexed { idx, group ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenChat(group.jid) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  UserAvatar(
                    name = group.name,
                    photoUrl = resolveMediaUrl(group.avatarUrl),
                    size = 42.dp,
                    cornerRadius = 15.dp,
                  )
                  Spacer(modifier = Modifier.width(12.dp))
                  Text(
                    text = group.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Icon(Icons.Rounded.Group, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                if (idx < commonGroups.lastIndex) {
                  HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
              }
            }
          }
        }
      }

      if (!isChannel) {
        item {
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              OptionRow(
                icon = if (isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                label = stringResource(if (isArchived) R.string.action_unarchive else R.string.action_archive),
                trailing = if (isArchived) "On" else "Off",
                onClick = { onToggleFlag(ConversationFlag.ARCHIVED, !isArchived) },
              )
              HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
              OptionRow(
                icon = Icons.Rounded.Star,
                label = stringResource(R.string.settings_starred_messages),
                trailing = starredCount.toString(),
                onClick = onBack,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun QuickActionPill(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  highlighted: Boolean = false,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    onClick = onClick,
    modifier = modifier.height(66.dp),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.height(4.dp))
      Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun SharedMediaThumb(item: WaSharedMedia, fullUrl: String?) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    modifier = Modifier.size(84.dp),
  ) {
    when (item.mediaType) {
      "image", "sticker" -> {
        if (!fullUrl.isNullOrBlank()) {
          AsyncImage(
            model = fullUrl,
            contentDescription = item.text,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
      "video" -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.PlayCircle, contentDescription = "Video", tint = Color.White, modifier = Modifier.size(30.dp))
        }
      }
      else -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.Description, contentDescription = item.text, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
      }
    }
  }
}

@Composable
private fun OptionRow(
  icon: ImageVector,
  label: String,
  trailing: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
    Spacer(modifier = Modifier.width(14.dp))
    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    Text(trailing, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
