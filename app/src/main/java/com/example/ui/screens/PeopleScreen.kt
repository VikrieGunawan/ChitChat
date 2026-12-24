package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UiState
import com.example.data.UserDirectory
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar

@Composable
fun PeopleScreen(
  peersState: UiState<List<UserDirectory>>,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  onUserClick: (UserDirectory) -> Unit,
  modifier: Modifier = Modifier,
) {
  var infoPeer by remember { mutableStateOf<UserDirectory?>(null) }

  val selectedPeer = infoPeer
  if (selectedPeer != null) {
    AlertDialog(
      onDismissRequest = { infoPeer = null },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          UserAvatar(
            name = selectedPeer.displayName,
            photoUrl = selectedPeer.photoUrl,
            size = 44.dp,
            cornerRadius = 16.dp,
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column {
            Text(selectedPeer.displayName, style = MaterialTheme.typography.titleMedium)
            Text(
              "@${selectedPeer.handle}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = selectedPeer.statusText?.takeIf { it.isNotBlank() } ?: "Available",
            style = MaterialTheme.typography.bodyMedium,
          )
          Text(
            text = if (selectedPeer.online) stringResource(R.string.status_online) else "Offline",
            style = MaterialTheme.typography.labelMedium,
            color = if (selectedPeer.online) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (selectedPeer.publicKey.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
              Text(
                text = "Key: ${selectedPeer.publicKey.take(24)}...",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(10.dp),
              )
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            infoPeer = null
            onUserClick(selectedPeer)
          },
        ) {
          Text("Message")
        }
      },
      dismissButton = {
        TextButton(onClick = { infoPeer = null }) {
          Text(stringResource(R.string.action_close))
        }
      },
    )
  }

  Column(modifier = modifier.fillMaxSize()) {
    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text(stringResource(R.string.search_people_placeholder)) },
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
        .padding(horizontal = 16.dp, vertical = 10.dp)
        .testTag("search_people_input"),
    )

    when (peersState) {
      UiState.Loading -> ExpressiveLoadingBox()
      is UiState.Error -> EmptyStateView(
        icon = Icons.Rounded.WarningAmber,
        title = stringResource(R.string.error_generic),
        body = peersState.message,
      )
      is UiState.Success -> {
        val peers = peersState.data
        if (peers.isEmpty()) {
          EmptyStateView(
            icon = Icons.Rounded.PeopleOutline,
            title = stringResource(R.string.empty_people_title),
            body = stringResource(R.string.empty_people_body),
            modifier = Modifier.weight(1f),
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(
              items = peers,
              key = { it.uid },
            ) { user ->
              PersonRow(
                user = user,
                onClick = { onUserClick(user) },
                onInfoClick = { infoPeer = user },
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
private fun PersonRow(
  user: UserDirectory,
  onClick: () -> Unit,
  onInfoClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(22.dp))
      .clickable(onClick = onClick)
      .testTag("person_row_${user.uid}"),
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
          name = user.displayName,
          photoUrl = user.photoUrl,
          size = 48.dp,
          cornerRadius = 18.dp,
        )
        if (user.online) {
          Box(
            modifier = Modifier
              .size(13.dp)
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
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = user.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (user.suspended) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.errorContainer,
            ) {
              Text(
                text = stringResource(R.string.admin_suspended_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = "@${user.handle}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (!user.statusText.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = user.statusText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      IconButton(
        onClick = onInfoClick,
        modifier = Modifier.testTag("person_info_${user.uid}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Info,
          contentDescription = stringResource(R.string.action_contact_info),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
