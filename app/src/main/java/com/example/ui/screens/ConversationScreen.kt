package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DecryptedMessage
import com.example.data.UiState
import com.example.data.UserDirectory
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatMessageTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
  peer: UserDirectory?,
  currentUserId: String,
  messagesState: UiState<List<DecryptedMessage>>,
  onBack: () -> Unit,
  onSendMessage: (String) -> Unit,
  onDeleteMessage: (String) -> Unit,
) {
  var draft by remember { mutableStateOf("") }
  var pendingDeleteId by remember { mutableStateOf<String?>(null) }
  val listState = rememberLazyListState()
  val messages = (messagesState as? UiState.Success)?.data.orEmpty()

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  if (pendingDeleteId != null) {
    val targetId = pendingDeleteId!!
    AlertDialog(
      onDismissRequest = { pendingDeleteId = null },
      title = { Text(stringResource(R.string.action_delete)) },
      text = { Text("Delete this encrypted message from the conversation?") },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteMessage(targetId)
            pendingDeleteId = null
          },
          modifier = Modifier.testTag("confirm_delete_message_button"),
        ) {
          Text(
            text = stringResource(R.string.action_delete),
            color = MaterialTheme.colorScheme.error,
          )
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteId = null }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("conversation_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        title = {
          Row(verticalAlignment = Alignment.CenterVertically) {
            UserAvatar(
              name = peer?.displayName ?: "Member",
              photoUrl = peer?.photoUrl,
              size = 38.dp,
              cornerRadius = 14.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text(
                text = peer?.displayName ?: "Member",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Rounded.Lock,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(12.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = stringResource(R.string.e2ee_badge),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
        },
      )
    },
    bottomBar = {
      MessageComposerBar(
        value = draft,
        onValueChange = { if (it.length <= 2000) draft = it },
        enabled = peer != null && !peer.suspended,
        onSend = {
          val outgoing = draft.trim()
          if (outgoing.isNotEmpty()) {
            onSendMessage(outgoing)
            draft = ""
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      when (messagesState) {
        UiState.Loading -> ExpressiveLoadingBox()
        is UiState.Error -> EmptyStateView(
          icon = Icons.Rounded.WarningAmber,
          title = stringResource(R.string.error_generic),
          body = messagesState.message,
        )
        is UiState.Success -> {
          if (messages.isEmpty()) {
            EmptyStateView(
              icon = Icons.Rounded.Lock,
              title = stringResource(R.string.empty_messages_title),
              body = stringResource(R.string.empty_messages_body),
            )
          } else {
            LazyColumn(
              state = listState,
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              items(
                items = messages,
                key = { it.id },
              ) { message ->
                val isMine = message.senderId == currentUserId
                MessageBubble(
                  message = message,
                  isMine = isMine,
                  onLongPress = {
                    if (isMine) pendingDeleteId = message.id
                  },
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
  message: DecryptedMessage,
  isMine: Boolean,
  onLongPress: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bubbleColor = when {
    message.decryptionFailed -> MaterialTheme.colorScheme.surfaceVariant
    isMine -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.surfaceContainerHigh
  }
  val textColor = when {
    message.decryptionFailed -> MaterialTheme.colorScheme.onSurfaceVariant
    isMine -> MaterialTheme.colorScheme.onPrimary
    else -> MaterialTheme.colorScheme.onSurface
  }
  val shape = if (isMine) {
    RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp)
  } else {
    RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 22.dp)
  }

  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      shape = shape,
      color = bubbleColor,
      modifier = Modifier
        .widthIn(max = 300.dp)
        .clip(shape)
        .combinedClickable(
          onClick = {},
          onLongClick = onLongPress,
        )
        .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (message.decryptionFailed) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              tint = textColor,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.encryption_warning),
              style = MaterialTheme.typography.bodyMedium,
              color = textColor,
            )
          }
        } else {
          Text(
            text = message.text,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
          )
        }
        val time = formatMessageTime(message.createdAt)
        if (time.isNotEmpty()) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = time,
            style = MaterialTheme.typography.labelSmall,
            color = textColor.copy(alpha = 0.72f),
            modifier = Modifier.align(Alignment.End),
          )
        }
      }
    }
  }
}

@Composable
private fun MessageComposerBar(
  value: String,
  onValueChange: (String) -> Unit,
  enabled: Boolean,
  onSend: () -> Unit,
) {
  val canSend = enabled && value.trim().isNotEmpty()
  val sendScale by animateFloatAsState(
    targetValue = if (canSend) 1f else 0.9f,
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessMedium,
    ),
    label = "send_scale",
  )

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 2.dp,
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .imePadding(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        placeholder = { Text(stringResource(R.string.message_placeholder)) },
        maxLines = 5,
        shape = RoundedCornerShape(26.dp),
        colors = OutlinedTextFieldDefaults.colors(
          focusedContainerColor = MaterialTheme.colorScheme.surface,
          unfocusedContainerColor = MaterialTheme.colorScheme.surface,
          focusedBorderColor = MaterialTheme.colorScheme.primary,
          unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
          .weight(1f)
          .testTag("message_input_field"),
      )
      Spacer(modifier = Modifier.width(8.dp))
      FilledIconButton(
        onClick = onSend,
        enabled = canSend,
        shape = RoundedCornerShape(18.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = Modifier
          .size(52.dp)
          .scale(sendScale)
          .testTag("send_message_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Send,
          contentDescription = stringResource(R.string.action_send),
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}
