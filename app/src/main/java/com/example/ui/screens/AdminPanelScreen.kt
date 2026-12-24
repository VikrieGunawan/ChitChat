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
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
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
import com.example.data.AdminMember
import com.example.data.AppConfig
import com.example.data.OWNER_ADMIN_EMAIL
import com.example.data.UiState
import com.example.data.UserPrivate
import com.example.ui.components.ExpressiveLoadingBox
import com.example.ui.components.UserAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
  currentUserId: String,
  isOwner: Boolean,
  adminsState: UiState<List<AdminMember>>,
  usersState: UiState<List<UserPrivate>>,
  totalConversations: Int,
  appConfig: AppConfig?,
  isBusy: Boolean,
  onBack: () -> Unit,
  onSaveConfig: (String, Boolean) -> Unit,
  onToggleUserSuspended: (String, Boolean) -> Unit,
  onAddAdmin: (UserPrivate) -> Unit,
  onRemoveAdmin: (String, String) -> Unit,
) {
  var announcement by remember { mutableStateOf("") }
  var maintenanceMode by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf("") }

  LaunchedEffect(appConfig?.announcement, appConfig?.maintenanceMode) {
    if (appConfig != null) {
      announcement = appConfig.announcement
      maintenanceMode = appConfig.maintenanceMode
    }
  }

  val admins = (adminsState as? UiState.Success)?.data.orEmpty()
  val adminUids = remember(admins) { admins.map { it.uid }.toSet() }
  val allUsers = (usersState as? UiState.Success)?.data.orEmpty()
  val filteredUsers = remember(allUsers, searchQuery) {
    val needle = searchQuery.trim().lowercase()
    if (needle.isEmpty()) allUsers
    else allUsers.filter {
      it.displayName.lowercase().contains(needle) || it.email.lowercase().contains(needle)
    }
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
            modifier = Modifier.testTag("admin_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        title = {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = stringResource(R.string.admin_title),
              style = MaterialTheme.typography.titleLarge,
            )
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = if (isOwner) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
            ) {
              Text(
                text = stringResource(if (isOwner) R.string.admin_owner_badge else R.string.admin_role_badge),
                style = MaterialTheme.typography.labelSmall,
                color = if (isOwner) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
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
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          StatCard(
            icon = Icons.Rounded.Group,
            label = stringResource(R.string.admin_stats_users),
            value = allUsers.size.toString(),
            modifier = Modifier.weight(1f),
          )
          StatCard(
            icon = Icons.Rounded.Forum,
            label = stringResource(R.string.admin_stats_chats),
            value = totalConversations.toString(),
            modifier = Modifier.weight(1f),
          )
          StatCard(
            icon = Icons.Rounded.AdminPanelSettings,
            label = stringResource(R.string.admin_stats_admins),
            value = (admins.size + 1).toString(),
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

      if (admins.isNotEmpty()) {
        item {
          Text(
            text = stringResource(R.string.admin_admins_header),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp, start = 4.dp),
          )
        }
        items(items = admins, key = { "admin_${it.uid}" }) { member ->
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.AdminPanelSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(text = member.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                  text = member.email,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (isOwner) {
                TextButton(
                  onClick = { onRemoveAdmin(member.uid, member.displayName) },
                  enabled = !isBusy,
                  modifier = Modifier.testTag("remove_admin_${member.uid}"),
                ) {
                  Text(
                    text = stringResource(R.string.admin_demote_button),
                    color = MaterialTheme.colorScheme.error,
                  )
                }
              }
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

      item {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text(stringResource(R.string.admin_search_placeholder)) },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
              }
            }
          },
          singleLine = true,
          shape = RoundedCornerShape(18.dp),
          modifier = Modifier.fillMaxWidth(),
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
            items = filteredUsers,
            key = { it.uid },
          ) { account ->
            val targetIsOwner = account.email.equals(OWNER_ADMIN_EMAIL, ignoreCase = true)
            val targetIsAdmin = account.uid in adminUids
            val canSuspend = !targetIsOwner && account.uid != currentUserId && (isOwner || !targetIsAdmin)
            val canChangeAdmin = isOwner && !targetIsOwner
            AdminAccountRow(
              account = account,
              targetIsOwner = targetIsOwner,
              targetIsAdmin = targetIsAdmin,
              canSuspend = canSuspend,
              canChangeAdmin = canChangeAdmin,
              isBusy = isBusy,
              onToggleSuspended = { onToggleUserSuspended(account.uid, !account.suspended) },
              onToggleAdmin = {
                if (targetIsAdmin) onRemoveAdmin(account.uid, account.displayName)
                else onAddAdmin(account)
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
    shape = RoundedCornerShape(22.dp),
    color = MaterialTheme.colorScheme.primaryContainer,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun AdminAccountRow(
  account: UserPrivate,
  targetIsOwner: Boolean,
  targetIsAdmin: Boolean,
  canSuspend: Boolean,
  canChangeAdmin: Boolean,
  isBusy: Boolean,
  onToggleSuspended: () -> Unit,
  onToggleAdmin: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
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
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = account.displayName,
              style = MaterialTheme.typography.titleSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (targetIsOwner) {
              RoleChip(stringResource(R.string.admin_owner_badge), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            } else if (targetIsAdmin) {
              RoleChip(stringResource(R.string.admin_role_badge), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            }
          }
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
              imageVector = when {
                targetIsOwner -> Icons.Rounded.Shield
                account.suspended -> Icons.Rounded.Block
                else -> Icons.Rounded.CheckCircle
              },
              contentDescription = null,
              tint = when {
                targetIsOwner -> MaterialTheme.colorScheme.primary
                account.suspended -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
              },
              modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(
                when {
                  targetIsOwner -> R.string.admin_protected_badge
                  account.suspended -> R.string.admin_suspended_badge
                  else -> R.string.admin_active_badge
                }
              ),
              style = MaterialTheme.typography.labelSmall,
              color = if (account.suspended && !targetIsOwner) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      if (canChangeAdmin || canSuspend) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
          horizontalArrangement = Arrangement.End,
        ) {
          if (canChangeAdmin) {
            TextButton(
              onClick = onToggleAdmin,
              enabled = !isBusy,
              modifier = Modifier.testTag("toggle_admin_${account.uid}"),
            ) {
              Text(
                text = stringResource(if (targetIsAdmin) R.string.admin_demote_button else R.string.admin_promote_button),
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
          if (canSuspend) {
            TextButton(
              onClick = onToggleSuspended,
              enabled = !isBusy,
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
  }
}

@Composable
private fun RoleChip(
  text: String,
  containerColor: androidx.compose.ui.graphics.Color,
  contentColor: androidx.compose.ui.graphics.Color,
) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = containerColor,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = contentColor,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
    )
  }
}
