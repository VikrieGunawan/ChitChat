package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppConfig
import com.example.data.UiState
import com.example.data.UserPrivate
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
  currentUserId: String,
  usersState: UiState<List<UserPrivate>>,
  totalConversations: Int,
  appConfig: AppConfig?,
  isBusy: Boolean,
  onBack: () -> Unit,
  onSaveConfig: (String, Boolean) -> Unit,
  onToggleUserSuspended: (String, Boolean) -> Unit,
) {
  var announcement by remember { mutableStateOf("") }
  var maintenanceMode by remember { mutableStateOf(false) }

  LaunchedEffect(appConfig?.announcement, appConfig?.maintenanceMode) {
    if (appConfig != null) {
      announcement = appConfig.announcement
      maintenanceMode = appConfig.maintenanceMode
    }
  }

  val userCount = (usersState as? UiState.Success)?.data?.size ?: 0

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
            modifier = Modifier.testTag("admin_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        title = {
          Text(
            text = stringResource(R.string.admin_title),
            style = MaterialTheme.typography.titleLarge,
          )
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
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          StatCard(
            icon = Icons.Rounded.Group,
            label = stringResource(R.string.admin_stats_users),
            value = userCount.toString(),
            modifier = Modifier.weight(1f),
          )
          StatCard(
            icon = Icons.Rounded.Forum,
            label = stringResource(R.string.admin_stats_chats),
            value = totalConversations.toString(),
            modifier = Modifier.weight(1f),
          )
        }
      }

      item {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(18.dp)) {
            OutlinedTextField(
              value = announcement,
              onValueChange = { if (it.length <= 300) announcement = it },
              label = { Text(stringResource(R.string.admin_announcement_label)) },
              maxLines = 3,
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_announcement_input"),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.admin_maintenance_label),
                style = MaterialTheme.typography.bodyLarge,
              )
              Switch(
                checked = maintenanceMode,
                onCheckedChange = { maintenanceMode = it },
                modifier = Modifier.testTag("admin_maintenance_switch"),
              )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Button(
              onClick = { onSaveConfig(announcement, maintenanceMode) },
              enabled = !isBusy,
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("admin_save_config_button"),
            ) {
              Text(stringResource(R.string.action_save))
            }
          }
        }
      }

      item {
        Text(
          text = stringResource(R.string.admin_users_header),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(top = 6.dp, start = 4.dp),
        )
      }

      when (usersState) {
        UiState.Loading -> item {
          ExpressiveLoadingBox(modifier = Modifier.height(160.dp))
        }
        is UiState.Error -> item {
          Text(
            text = usersState.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
          )
        }
        is UiState.Success -> {
          items(
            items = usersState.data,
            key = { it.uid },
          ) { account ->
            AdminAccountRow(
              account = account,
              isSelf = account.uid == currentUserId,
              onToggleSuspended = {
                onToggleUserSuspended(account.uid, !account.suspended)
              },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun StatCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.primaryContainer,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(18.dp)) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(22.dp),
      )
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
      )
    }
  }
}

@Composable
private fun AdminAccountRow(
  account: UserPrivate,
  isSelf: Boolean,
  onToggleSuspended: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      UserAvatar(
        name = account.displayName,
        photoUrl = null,
        size = 44.dp,
        cornerRadius = 16.dp,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = account.displayName,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = account.email,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = if (account.suspended) Icons.Rounded.Block else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (account.suspended) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(
              if (account.suspended) R.string.admin_suspended_badge else R.string.admin_active_badge
            ),
            style = MaterialTheme.typography.labelSmall,
            color = if (account.suspended) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
          )
        }
      }
      if (!isSelf) {
        TextButton(
          onClick = onToggleSuspended,
          modifier = Modifier.testTag("toggle_suspend_${account.uid}"),
        ) {
          Text(
            text = if (account.suspended) "Restore" else "Suspend",
            color = if (account.suspended) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
          )
        }
      }
    }
  }
}
