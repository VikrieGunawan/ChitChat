package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppConfig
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
  appConfig: AppConfig?,
  isSuspended: Boolean,
  onOpenConversation: (ConversationListItem) -> Unit,
  modifier: Modifier = Modifier,
) {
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
          EmptyStateView(
            icon = Icons.Rounded.ChatBubbleOutline,
            title = stringResource(R.string.empty_chats_title),
            body = stringResource(R.string.empty_chats_body),
            modifier = Modifier.weight(1f),
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(
              items = items,
              key = { it.conversation.id },
            ) { item ->
              ConversationRow(
                item = item,
                onClick = { onOpenConversation(item) },
                modifier = Modifier.animateItem(),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ConversationRow(
  item: ConversationListItem,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val name = item.peer?.displayName ?: item.conversation.lastSenderName.ifBlank { "Member" }
  val preview = when {
    item.previewText.isNotBlank() -> item.previewText
    item.previewEncryptedFallback -> stringResource(R.string.encrypted_preview)
    else -> stringResource(R.string.empty_messages_title)
  }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(22.dp))
      .clickable(onClick = onClick)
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
      UserAvatar(
        name = name,
        photoUrl = item.peer?.photoUrl,
        size = 52.dp,
        cornerRadius = 20.dp,
      )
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
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = formatRelativeTime(item.conversation.lastMessageAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (item.previewEncryptedFallback || item.previewText.isBlank()) {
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
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
