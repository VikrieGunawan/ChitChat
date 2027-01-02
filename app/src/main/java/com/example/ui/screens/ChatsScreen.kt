package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.BridgeConnectionState
import com.example.bridge.WaChat
import com.example.bridge.WaStatusGroup
import com.example.data.AppConfig
import com.example.data.ChatFilter
import com.example.data.ConversationFlag
import com.example.ui.components.AppBannerCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.FullscreenImageViewerDialog
import com.example.ui.components.StatusRingAvatar
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatMillisRelativeTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
  chats: List<WaChat>,
  allChatsCount: Int,
  chatsLoaded: Boolean,
  bridgeState: BridgeConnectionState,
  appConfig: AppConfig?,
  isSuspended: Boolean,
  chatFilter: ChatFilter,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  onFilterChange: (ChatFilter) -> Unit,
  onOpenChat: (WaChat) -> Unit,
  onOpenLinkedDevice: () -> Unit,
  onToggleFlag: (String, ConversationFlag, Boolean) -> Unit,
  onMarkRead: (String) -> Unit,
  onDeleteChat: (String, Boolean) -> Unit = { _, _ -> },
  onOpenContactInfo: (String) -> Unit = {},
  resumeTick: Int = 0,
  activeStatusByJid: Map<String, WaStatusGroup> = emptyMap(),
  viewedStatusIds: Set<String> = emptySet(),
  onOpenStatus: (String) -> Unit = {},
  resolveMediaUrl: (String?) -> String? = { it },
  modifier: Modifier = Modifier,
) {
  var actionTarget by remember { mutableStateOf<WaChat?>(null) }
  var deleteTarget by remember { mutableStateOf<WaChat?>(null) }
  var deleteOnWhatsApp by remember { mutableStateOf(false) }
  var previewAvatar by remember { mutableStateOf<Pair<String, String>?>(null) }
  val listState = rememberLazyListState()
  var lastTopJid by remember { mutableStateOf(chats.firstOrNull()?.jid) }
  var lastTopTimestamp by remember { mutableLongStateOf(chats.firstOrNull()?.lastMessageAt ?: 0L) }
  var lastResumeTick by remember { mutableStateOf(resumeTick) }

  LaunchedEffect(chatFilter, searchQuery) {
    listState.scrollToItem(0)
  }

  val currentTop = chats.firstOrNull()
  LaunchedEffect(currentTop?.jid, currentTop?.lastMessageAt, resumeTick) {
    val top = currentTop ?: return@LaunchedEffect
    val changed = top.jid != lastTopJid || top.lastMessageAt > lastTopTimestamp
    val resumed = resumeTick != lastResumeTick
    if (changed || (resumed && top.unreadCount > 0)) {
      listState.animateScrollToItem(0)
    }
    lastTopJid = top.jid
    lastTopTimestamp = top.lastMessageAt
    lastResumeTick = resumeTick
  }

  val toDelete = deleteTarget
  if (toDelete != null) {
    AlertDialog(
      onDismissRequest = {
        deleteTarget = null
        deleteOnWhatsApp = false
      },
      icon = {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
        )
      },
      title = { Text(stringResource(R.string.chat_delete_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(stringResource(R.string.chat_delete_body, toDelete.name))
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            onClick = { deleteOnWhatsApp = !deleteOnWhatsApp },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = deleteOnWhatsApp,
                onCheckedChange = { deleteOnWhatsApp = it },
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = stringResource(R.string.chat_delete_whatsapp_checkbox),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteChat(toDelete.jid, deleteOnWhatsApp)
            deleteTarget = null
            deleteOnWhatsApp = false
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.testTag("confirm_delete_chat_button"),
        ) {
          Text(stringResource(R.string.chat_delete_action))
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            deleteTarget = null
            deleteOnWhatsApp = false
          },
        ) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  val target = actionTarget
  if (target != null) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { actionTarget = null },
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
          shape = RoundedCornerShape(24.dp),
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
              name = target.name,
              photoUrl = resolveMediaUrl(target.avatarUrl),
              size = 54.dp,
              cornerRadius = 20.dp,
              isGroup = target.isGroup,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = target.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = when {
                  target.isGroup -> "WhatsApp group"
                  target.phone.isNotBlank() -> "+${target.phone}"
                  else -> target.jid.substringBefore("@")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (target.online && !target.isGroup) {
                  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                      text = stringResource(R.string.status_online),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
                if (target.pinned) {
                  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                      text = stringResource(R.string.filter_pinned),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
                if (target.muted) {
                  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text(
                      text = stringResource(R.string.channel_muted_badge),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onTertiaryContainer,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
                if (target.unreadCount > 0) {
                  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primary) {
                    Text(
                      text = "${target.unreadCount} unread",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimary,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          QuickChatActionPill(
            icon = Icons.Rounded.PushPin,
            label = stringResource(if (target.pinned) R.string.action_unpin else R.string.action_pin),
            active = target.pinned,
            modifier = Modifier.weight(1f),
            onClick = {
              onToggleFlag(target.jid, ConversationFlag.PINNED, !target.pinned)
              actionTarget = null
            },
          )
          QuickChatActionPill(
            icon = if (target.muted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
            label = stringResource(if (target.muted) R.string.action_unmute else R.string.action_mute),
            active = target.muted,
            modifier = Modifier.weight(1f),
            onClick = {
              onToggleFlag(target.jid, ConversationFlag.MUTED, !target.muted)
              actionTarget = null
            },
          )
          QuickChatActionPill(
            icon = if (target.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
            label = stringResource(if (target.archived) R.string.action_unarchive else R.string.action_archive),
            active = target.archived,
            modifier = Modifier.weight(1f),
            onClick = {
              onToggleFlag(target.jid, ConversationFlag.ARCHIVED, !target.archived)
              actionTarget = null
            },
          )
          QuickChatActionPill(
            icon = Icons.Rounded.Info,
            label = "Info",
            active = false,
            modifier = Modifier.weight(1f),
            onClick = {
              onOpenContactInfo(target.jid)
              actionTarget = null
            },
          )
        }

        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(vertical = 4.dp)) {
            SheetActionRow(
              icon = Icons.Rounded.ChatBubbleOutline,
              label = "Open chat",
              onClick = {
                onOpenChat(target)
                actionTarget = null
              },
            )
            SheetActionRow(
              icon = Icons.Rounded.Info,
              label = stringResource(R.string.action_contact_info),
              onClick = {
                onOpenContactInfo(target.jid)
                actionTarget = null
              },
            )
            if (target.unreadCount > 0) {
              SheetActionRow(
                icon = Icons.Rounded.MarkChatRead,
                label = stringResource(R.string.action_mark_read),
                onClick = {
                  onMarkRead(target.jid)
                  actionTarget = null
                },
              )
            }
            HorizontalDivider(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
            SheetActionRow(
              icon = Icons.Rounded.ContentCopy,
              label = "Copy name",
              onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ChitChat", target.name))
                android.widget.Toast.makeText(context, "Name copied", android.widget.Toast.LENGTH_SHORT).show()
                actionTarget = null
              },
            )
            if (target.phone.isNotBlank() && !target.isGroup) {
              SheetActionRow(
                icon = Icons.Rounded.Call,
                label = "Copy phone number",
                onClick = {
                  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  cm.setPrimaryClip(ClipData.newPlainText("ChitChat", "+${target.phone}"))
                  android.widget.Toast.makeText(context, "Number copied", android.widget.Toast.LENGTH_SHORT).show()
                  actionTarget = null
                },
              )
              SheetActionRow(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.chat_share_contact),
                onClick = {
                  val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "${target.name} (+${target.phone})")
                  }
                  runCatching { context.startActivity(Intent.createChooser(share, target.name)) }
                  actionTarget = null
                },
              )
            }
            SheetActionRow(
              icon = Icons.Rounded.Tag,
              label = stringResource(R.string.chat_copy_jid),
              onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ChitChat", target.jid))
                android.widget.Toast.makeText(context, "Chat ID copied", android.widget.Toast.LENGTH_SHORT).show()
                actionTarget = null
              },
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          SheetActionRow(
            icon = Icons.Rounded.DeleteOutline,
            label = stringResource(R.string.chat_delete_action),
            tint = MaterialTheme.colorScheme.error,
            onClick = {
              deleteTarget = target
              deleteOnWhatsApp = false
              actionTarget = null
            },
          )
        }
      }
    }
  }

  val avatarTarget = previewAvatar
  if (avatarTarget != null) {
    FullscreenImageViewerDialog(
      imageUrl = avatarTarget.second,
      contentDescription = avatarTarget.first,
      onDismiss = { previewAvatar = null },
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

    if (bridgeState != BridgeConnectionState.CONNECTED) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Devices,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.chats_bridge_banner),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
          )
          TextButton(
            onClick = onOpenLinkedDevice,
            modifier = Modifier.testTag("banner_link_device_button"),
          ) {
            Text(stringResource(R.string.action_link_device))
          }
        }
      }
    }

    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text(stringResource(R.string.search_chats_placeholder)) },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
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

    when {
      !chatsLoaded -> ExpressiveLoadingBox()
      chats.isEmpty() && bridgeState != BridgeConnectionState.CONNECTED -> {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(horizontal = 24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          EmptyStateView(
            icon = Icons.Rounded.Devices,
            title = stringResource(R.string.bridge_not_linked_title),
            body = stringResource(R.string.bridge_not_linked_body),
          )
          Button(
            onClick = onOpenLinkedDevice,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.testTag("empty_link_device_button"),
          ) {
            Text(stringResource(R.string.action_link_device))
          }
        }
      }
      chats.isEmpty() -> {
        val noFilter = allChatsCount == 0 && chatFilter == ChatFilter.ALL && searchQuery.isBlank()
        EmptyStateView(
          icon = Icons.Rounded.ChatBubbleOutline,
          title = stringResource(if (noFilter) R.string.empty_chats_title else R.string.empty_filtered_chats_title),
          body = stringResource(if (noFilter) R.string.empty_chats_body else R.string.empty_filtered_chats_body),
          modifier = Modifier.weight(1f),
        )
      }
      else -> {
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(items = chats, key = { it.jid }) { chat ->
            val statusGroup = if (chat.isGroup) null else activeStatusByJid[chat.jid]
            val viewedCount = statusGroup?.items?.count { it.viewed || it.id in viewedStatusIds } ?: 0
            val resolvedAvatar = resolveMediaUrl(chat.avatarUrl)
            WaChatRow(
              chat = chat,
              avatarUrl = resolvedAvatar,
              statusTotal = statusGroup?.items?.size ?: 0,
              statusViewed = viewedCount,
              onAvatarClick = when {
                statusGroup != null -> ({ onOpenStatus(statusGroup.senderJid) })
                !resolvedAvatar.isNullOrBlank() -> ({ previewAvatar = chat.name to resolvedAvatar })
                else -> null
              },
              onClick = { onOpenChat(chat) },
              onLongClick = { actionTarget = chat },
              modifier = Modifier.animateItem(),
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WaChatRow(
  chat: WaChat,
  avatarUrl: String?,
  statusTotal: Int,
  statusViewed: Int,
  onAvatarClick: (() -> Unit)?,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val preview = when {
    chat.typing -> stringResource(R.string.status_typing)
    chat.lastMessage.isNotBlank() -> chat.lastMessage
    else -> chat.phone.ifBlank { chat.jid.substringBefore("@") }
  }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(22.dp))
      .combinedClickable(onClick = onClick, onLongClick = onLongClick)
      .testTag("conversation_row_${chat.jid}"),
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(22.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (statusTotal > 0 && onAvatarClick != null) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .clickable(onClick = onAvatarClick)
            .testTag("chat_status_ring_${chat.jid}"),
        ) {
          StatusRingAvatar(
            name = chat.name,
            photoUrl = avatarUrl,
            totalSegments = statusTotal,
            viewedSegments = statusViewed,
            size = 54.dp,
            ringWidth = 2.6.dp,
          )
        }
      } else {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(20.dp))
            .then(
              if (onAvatarClick != null) {
                Modifier
                  .clickable(onClick = onAvatarClick)
                  .testTag("chat_avatar_${chat.jid}")
              } else {
                Modifier
              }
            ),
        ) {
          UserAvatar(
            name = chat.name,
            photoUrl = avatarUrl,
            size = 52.dp,
            cornerRadius = 26.dp,
            isGroup = chat.isGroup,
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
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.weight(1f),
          ) {
            if (chat.isGroup) {
              Icon(
                imageVector = Icons.Rounded.Group,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
            }
            Text(
              text = chat.name,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = if (chat.unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = formatMillisRelativeTime(chat.lastMessageAt),
            style = MaterialTheme.typography.labelSmall,
            color = if (chat.unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (chat.lastFromMe && !chat.typing) {
              when (chat.lastMessageStatus) {
                "pending" -> Icon(
                  imageVector = Icons.Rounded.Schedule,
                  contentDescription = stringResource(R.string.message_pending),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(15.dp),
                )
                "failed" -> Icon(
                  imageVector = Icons.Rounded.ErrorOutline,
                  contentDescription = stringResource(R.string.message_failed_retry),
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(15.dp),
                )
                else -> {
                  val isRead = chat.lastMessageStatus == "read"
                  val isDelivered = chat.lastMessageStatus == "delivered" || isRead
                  Icon(
                    imageVector = if (isDelivered) Icons.Rounded.DoneAll else Icons.Rounded.Done,
                    contentDescription = null,
                    tint = if (isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
              Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
              text = preview,
              style = MaterialTheme.typography.bodyMedium,
              fontStyle = if (chat.typing) FontStyle.Italic else FontStyle.Normal,
              fontWeight = if (chat.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
              color = if (chat.typing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.width(10.dp))
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (chat.muted || chat.archived) {
              Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
            }
            if (chat.pinned) {
              Icon(Icons.Rounded.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
            }
            if (chat.unreadCount > 0) {
              Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                Text(
                  text = if (chat.unreadCount > 99) "99+" else chat.unreadCount.toString(),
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
private fun QuickChatActionPill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  active: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    onClick = onClick,
    modifier = modifier,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SheetActionRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = androidx.compose.ui.graphics.Color.Transparent,
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}
