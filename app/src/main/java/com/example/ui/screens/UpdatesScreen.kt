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
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UiState
import com.example.data.UserDirectory
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatRelativeTime

private val storyPalette = listOf(
  "teal" to Color(0xFF006874),
  "indigo" to Color(0xFF3949AB),
  "coral" to Color(0xFFB34124),
  "forest" to Color(0xFF2E6F40),
  "slate" to Color(0xFF37474F),
)

private fun storyColorFor(key: String?): Color {
  return storyPalette.firstOrNull { it.first == key }?.second ?: storyPalette.first().second
}

@Composable
fun UpdatesScreen(
  ownDirectory: UserDirectory?,
  directoryState: UiState<List<UserDirectory>>,
  currentUserId: String,
  onPublishStory: (String, String) -> Unit,
  onClearStory: () -> Unit,
  onMessagePeer: (UserDirectory) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showComposeDialog by remember { mutableStateOf(false) }
  var viewingUser by remember { mutableStateOf<UserDirectory?>(null) }

  if (showComposeDialog) {
    var draft by remember { mutableStateOf(ownDirectory?.storyText.orEmpty()) }
    var selectedColor by remember { mutableStateOf(ownDirectory?.storyColor ?: "teal") }
    AlertDialog(
      onDismissRequest = { showComposeDialog = false },
      title = { Text(stringResource(R.string.updates_dialog_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= 200) draft = it },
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
            storyPalette.forEach { (key, color) ->
              val selected = key == selectedColor
              Surface(
                shape = CircleShape,
                color = color,
                border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
                modifier = Modifier
                  .size(34.dp)
                  .clip(CircleShape)
                  .clickable { selectedColor = key }
                  .testTag("story_color_$key"),
              ) {}
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (draft.trim().isNotEmpty()) {
              onPublishStory(draft.trim(), selectedColor)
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
        Row {
          if (!ownDirectory?.storyText.isNullOrBlank()) {
            TextButton(
              onClick = {
                onClearStory()
                showComposeDialog = false
              },
            ) {
              Text(
                text = stringResource(R.string.updates_remove_button),
                color = MaterialTheme.colorScheme.error,
              )
            }
          }
          TextButton(onClick = { showComposeDialog = false }) {
            Text(stringResource(R.string.action_cancel))
          }
        }
      },
    )
  }

  val viewing = viewingUser
  if (viewing != null) {
    val bg = storyColorFor(viewing.storyColor)
    AlertDialog(
      onDismissRequest = { viewingUser = null },
      containerColor = bg,
      titleContentColor = Color.White,
      textContentColor = Color.White,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          UserAvatar(
            name = viewing.displayName,
            photoUrl = viewing.photoUrl,
            size = 38.dp,
            cornerRadius = 14.dp,
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(text = viewing.displayName, style = MaterialTheme.typography.titleMedium)
            Text(
              text = formatRelativeTime(viewing.storyUpdatedAt),
              style = MaterialTheme.typography.labelSmall,
              color = Color.White.copy(alpha = 0.8f),
            )
          }
        }
      },
      text = {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = viewing.storyText.orEmpty(),
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            textAlign = TextAlign.Center,
          )
        }
      },
      confirmButton = {
        if (viewing.uid != currentUserId) {
          TextButton(
            onClick = {
              viewingUser = null
              onMessagePeer(viewing)
            },
          ) {
            Icon(
              imageVector = Icons.Rounded.ChatBubbleOutline,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.action_reply), color = Color.White)
          }
        } else {
          TextButton(
            onClick = {
              onClearStory()
              viewingUser = null
            },
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.updates_remove_button), color = Color.White)
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { viewingUser = null }) {
          Text(text = stringResource(R.string.action_close), color = Color.White.copy(alpha = 0.85f))
        }
      },
    )
  }

  Column(modifier = modifier.fillMaxSize()) {
    when (directoryState) {
      UiState.Loading -> ExpressiveLoadingBox()
      is UiState.Error -> EmptyStateView(
        icon = Icons.Rounded.AutoAwesome,
        title = stringResource(R.string.error_generic),
        body = directoryState.message,
      )
      is UiState.Success -> {
        val recentStories = directoryState.data
          .filter { it.uid != currentUserId && !it.storyText.isNullOrBlank() }
          .sortedByDescending { it.storyUpdatedAt?.toDate()?.time ?: 0L }

        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item {
            Surface(
              shape = RoundedCornerShape(22.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable {
                  if (!ownDirectory?.storyText.isNullOrBlank()) {
                    viewingUser = ownDirectory
                  } else {
                    showComposeDialog = true
                  }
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
                    border = if (!ownDirectory?.storyText.isNullOrBlank()) {
                      BorderStroke(2.5.dp, storyColorFor(ownDirectory?.storyColor))
                    } else null,
                  ) {
                    UserAvatar(
                      name = ownDirectory?.displayName ?: "You",
                      photoUrl = ownDirectory?.photoUrl,
                      size = 54.dp,
                      cornerRadius = 18.dp,
                    )
                  }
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
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = stringResource(R.string.updates_my_status),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = ownDirectory?.storyText?.takeIf { it.isNotBlank() }
                      ?: stringResource(R.string.updates_add_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                TextButton(
                  onClick = { showComposeDialog = true },
                  modifier = Modifier.testTag("edit_story_button"),
                ) {
                  Text(if (ownDirectory?.storyText.isNullOrBlank()) "Add" else "Edit")
                }
              }
            }
          }

          item {
            Text(
              text = stringResource(R.string.updates_recent_header),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
          }

          if (recentStories.isEmpty()) {
            item {
              EmptyStateView(
                icon = Icons.Rounded.AutoAwesome,
                title = stringResource(R.string.empty_updates_title),
                body = stringResource(R.string.empty_updates_body),
              )
            }
          } else {
            items(items = recentStories, key = { it.uid }) { user ->
              Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(20.dp))
                  .clickable { viewingUser = user }
                  .testTag("story_row_${user.uid}"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Surface(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(2.5.dp, storyColorFor(user.storyColor)),
                  ) {
                    UserAvatar(
                      name = user.displayName,
                      photoUrl = user.photoUrl,
                      size = 50.dp,
                      cornerRadius = 18.dp,
                    )
                  }
                  Spacer(modifier = Modifier.width(14.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = user.displayName,
                      style = MaterialTheme.typography.titleMedium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = user.storyText.orEmpty(),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = formatRelativeTime(user.storyUpdatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
