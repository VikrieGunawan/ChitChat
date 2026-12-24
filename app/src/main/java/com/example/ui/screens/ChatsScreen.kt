package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppConfig
import com.example.data.ChatFilter
import com.example.data.ConversationFlag
import com.example.data.ConversationListItem
import com.example.data.UiState
import com.example.ui.components.AppBannerCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatRelativeTime

@Composable
fun ChatsScreen(
  conversationsState: UiState<List<ConversationListItem>>,
  allConversationsCount: Int,
  appConfig: AppConfig?,
  isSuspended: Boolean,
  currentUserId: String,
  chatFilter: ChatFilter,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  onFilterChange: (ChatFilter) -> Unit,
  onOpenConversation: (ConversationListItem) -> Unit,
  onToggleFlag: (String, ConversationFlag, Boolean) -> Unit,
  onMarkRead: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var actionTarget by remember { mutableStateOf<ConversationListItem?>(null) }

  val target = actionTarget
  if (target != null) {
    val name = target.peer?.displayName ?: target.conversation.lastSenderName.ifBlank { "Member" }
    AlertDialog(
      onDismissRequest = { actionTarget = null },
      title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          SheetActionRow(
            icon = Icons.Rounded.PushPin,
            label = stringResource(if (target.pinned) R.string.action_unpin else R.string.action_pin),
            onClick = {
              onToggleFlag(target.conversation.id, ConversationFlag.PINNED, !target.pinned)
              actionTarget = null
            },
          )
          SheetActionRow(
            icon = Icons.Rounded.NotificationsOff,
            label = stringResource(if (target.muted) R.string.action_unmute else R.string.action_mute),
            onClick = {
              onToggleFlag(target.conversation.id, ConversationFlag.MUTED, !target.muted)
              actionTarget = null
            },
          )
          SheetActionRow(
            icon = if (target.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
            label = stringResource(if (target.archived) R.string.action_unarchive else R.string.action_archive),
            onClick = {
              onToggleFlag(target.conversation.id, ConversationFlag.ARCHIVED, !target.archived)
              actionTarget = null
            },
          )
          if (target.unreadCount > 0) {
            SheetActionRow(
              icon = Icons.Rounded.MarkChatRead,
              label = stringResource(R.string.action_mark_read),
              onClick = {
                onMarkRead(target.conversation.id)
                actionTarget = null
              },
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { actionTarget = null }) {
          Text(stringResource(R.string.action_close))
        }
      },
    )
  }

  Column(modifier = modifier.fillMaxSize()) {
    AppBannerCard(
      visible = isSuspended,
      icon = Icons.Rounded.Block,
      text = stringResource(R.string.suspended_notice),
      containerColor = MaterialTheme.colorScheme.errorContainer,
      contentColor = MaterialTheme.colorScheme.onErrorContainer,
    )
    AppBannerCard(
      visible = appConfig?.maintenanceMode == true,
      icon = Icons.Rounded.WarningAmber,
      text = stringResource(R.string.maintenance_notice),
      containerColor = MaterialTheme.colorScheme.tertiaryContainer,
      contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    )
    AppBannerCard(
      visible = !appConfig?.announcement.isNullOrBlank(),
      icon = Icons.Rounded.Campaign,
      text = appConfig?.announcement.orEmpty(),
      containerColor = MaterialTheme.colorScheme.secondaryContainer,
      contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text(stringResource(R.string.search_chats_placeholder)) },
      leadingIcon = {
        Icon(
          imageVector = Icons.Rounded.Search,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
      },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.action_close),
              modifier = Modifier.size(18.dp),
            )
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(24.dp),
      colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp)
        .testTag("search_chats_input"),
    )

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      val chips = listOf(
        ChatFilter.ALL to R.string.filter_all,
        ChatFilter.UNREAD to R.string.filter_unread,
        ChatFilter.PINNED to R.string.filter_pinned,
        ChatFilter.ARCHIVED to R.string.filter_archived,
      )
      chips.forEach { (filter, labelRes) ->
        FilterChip(
          selected = chatFilter == filter,
          onClick = { onFilterChange(filter) },
          label = { Text(stringResource(labelRes)) },
          modifier = Modifier.testTag("chat_filter_${filter.name.lowercase()}"),
        )
      }
    }

    when (conversationsState) {
      UiState.Loading -> ExpressiveLoadingBox()
      is UiState.Error -> EmptyStateView(
        icon = Icons.Rounded.WarningAmber,
        title = stringResource(R.string.error_generic),
        body = conversationsState.message,
      )
      is UiState.Success -> {
        val items = conversationsState.data
        if (items.isEmpty()) {
          val noFilter = allConversationsCount == 0 && chatFilter == ChatFilter.ALL && searchQuery.isBlank()
          EmptyStateView(
            icon = Icons.Rounded.ChatBubbleOutline,
            title = stringResource(if (noFilter) R.string.empty_chats_title else R.string.empty_filtered_chats_title),
            body = stringResource(if (noFilter) R.string.empty_chats_body else R.string.empty_filtered_chats_body),
            modifier = Modifier.weight(1f),
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(
              items = items,
              key = { it.conversation.id },
            ) { item ->
              ConversationRow(
                item = item,
                currentUserId = currentUserId,
                onClick = { onOpenConversation(item) },
                onLongClick = { actionTarget = item },
                modifier = Modifier.animateItem(),
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
  item: ConversationListItem,
  currentUserId: String,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val name = item.peer?.displayName ?: item.conversation.lastSenderName.ifBlank { "Member" }
  val isLastMine = item.conversation.lastSenderId == currentUserId && item.conversation.lastSenderId.isNotBlank()
  val preview = when {
    item.peerTyping -> stringResource(R.string.status_typing)
    item.previewText.isNotBlank() -> item.previewText
    item.previewEncryptedFallback -> stringResource(R.string.encrypted_preview)
    else -> stringResource(R.string.empty_messages_title)
  }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(22.dp))
      .combinedClickable(onClick = onClick, onLongClick = onLongClick)
      .testTag("conversation_row_${item.conversation.id}"),
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(22.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(contentAlignment = Alignment.BottomEnd) {
        UserAvatar(
          name = name,
          photoUrl = item.peer?.photoUrl,
          size = 52.dp,
          cornerRadius = 20.dp,
        )
        if (item.peer?.online == true) {
          Box(
            modifier = Modifier
              .size(14.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.surface)
              .padding(2.dp)
              .clip(CircleShape)
              .background(Color(0xFF2E7D32)),
          )
        }
      }
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (item.unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = formatRelativeTime(item.conversation.lastMessageAt),
            style = MaterialTheme.typography.labelSmall,
            color = if (item.unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
          ) {
            if (isLastMine && !item.peerTyping) {
              Icon(
                imageVector = Icons.Rounded.DoneAll,
                contentDescription = null,
                tint = if (item.lastMessageReadByPeer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
            } else if (!item.peerTyping && (item.previewEncryptedFallback || item.previewText.isBlank())) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
              text = preview,
              style = MaterialTheme.typography.bodyMedium,
              fontStyle = if (item.peerTyping) FontStyle.Italic else FontStyle.Normal,
              fontWeight = if (item.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
              color = if (item.peerTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (item.muted) {
              Icon(
                imageVector = Icons.Rounded.NotificationsOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
              )
            }
            if (item.pinned) {
              Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
              )
            }
            if (item.unreadCount > 0) {
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
              ) {
                Text(
                  text = if (item.unreadCount > 99) "99+" else item.unreadCount.toString(),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimary,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SheetActionRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
  }
}
