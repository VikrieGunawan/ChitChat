package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UserDirectory
import com.example.data.UserPrivate
import com.example.ui.components.UserAvatar

@Composable
fun SettingsScreen(
  directory: UserDirectory?,
  privateProfile: UserPrivate?,
  keyFingerprint: String,
  dynamicColor: Boolean,
  isAdmin: Boolean,
  isBusy: Boolean,
  onSaveProfile: (String, String, String) -> Unit,
  onDynamicColorChange: (Boolean) -> Unit,
  onToggleAdminPanel: (Boolean) -> Unit,
  onOpenAdminPanel: () -> Unit,
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var displayName by remember { mutableStateOf("") }
  var handle by remember { mutableStateOf("") }
  var statusText by remember { mutableStateOf("") }
  val adminPanelEnabled = isAdmin && (privateProfile?.adminPanelEnabled == true)

  LaunchedEffect(directory?.displayName, directory?.handle, directory?.statusText) {
    if (directory != null) {
      displayName = directory.displayName
      handle = directory.handle
      statusText = directory.statusText.orEmpty()
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    SettingsCard {
      Row(verticalAlignment = Alignment.CenterVertically) {
        UserAvatar(
          name = directory?.displayName ?: "Member",
          photoUrl = directory?.photoUrl,
          size = 56.dp,
          cornerRadius = 22.dp,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = directory?.displayName ?: "Member",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          if (!privateProfile?.email.isNullOrBlank()) {
            Text(
              text = privateProfile?.email.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      OutlinedTextField(
        value = displayName,
        onValueChange = { if (it.length <= 60) displayName = it },
        label = { Text(stringResource(R.string.settings_display_name)) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("settings_display_name_input"),
      )
      Spacer(modifier = Modifier.height(10.dp))
      OutlinedTextField(
        value = handle,
        onValueChange = { if (it.length <= 40) handle = it },
        label = { Text(stringResource(R.string.settings_handle)) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("settings_handle_input"),
      )
      Spacer(modifier = Modifier.height(10.dp))
      OutlinedTextField(
        value = statusText,
        onValueChange = { if (it.length <= 120) statusText = it },
        label = { Text(stringResource(R.string.settings_status)) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("settings_status_input"),
      )
      Spacer(modifier = Modifier.height(14.dp))
      Button(
        onClick = { onSaveProfile(displayName, handle, statusText) },
        enabled = !isBusy && displayName.trim().isNotEmpty() && handle.trim().length >= 2,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("save_profile_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    }

    SettingsCard(title = stringResource(R.string.settings_security_section)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Rounded.Key,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = stringResource(R.string.settings_public_key),
          style = MaterialTheme.typography.titleSmall,
        )
      }
      Spacer(modifier = Modifier.height(8.dp))
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = keyFingerprint,
          style = MaterialTheme.typography.labelMedium,
          fontFamily = FontFamily.Monospace,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
      }
    }

    SettingsCard(title = stringResource(R.string.settings_appearance_section)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Palette,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column {
            Text(
              text = stringResource(R.string.settings_dynamic_color),
              style = MaterialTheme.typography.bodyLarge,
            )
            Text(
              text = stringResource(R.string.settings_dynamic_color_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Switch(
          checked = dynamicColor,
          onCheckedChange = onDynamicColorChange,
          modifier = Modifier.testTag("dynamic_color_switch"),
        )
      }
    }

    if (isAdmin) {
      SettingsCard(title = stringResource(R.string.admin_title)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = Icons.Rounded.AdminPanelSettings,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text(
                text = stringResource(R.string.settings_admin_toggle),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = stringResource(R.string.settings_admin_toggle_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Switch(
            checked = adminPanelEnabled,
            onCheckedChange = onToggleAdminPanel,
            modifier = Modifier.testTag("admin_panel_toggle_switch"),
          )
        }

        AnimatedVisibility(
          visible = adminPanelEnabled,
          enter = expandVertically() + fadeIn(),
          exit = shrinkVertically(),
        ) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 12.dp)
              .clip(RoundedCornerShape(16.dp))
              .clickable(onClick = onOpenAdminPanel)
              .testTag("open_admin_panel_button"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.settings_open_admin),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
          }
        }
      }
    }

    SettingsCard(title = stringResource(R.string.settings_about_section)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(12.dp))
          Text(
            text = stringResource(R.string.settings_version_label),
            style = MaterialTheme.typography.bodyLarge,
          )
        }
        Text(
          text = stringResource(R.string.settings_version_value),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    OutlinedButton(
      onClick = onSignOut,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .fillMaxWidth()
        .height(52.dp)
        .testTag("sign_out_button"),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.Logout,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(stringResource(R.string.action_sign_out))
    }

    Spacer(modifier = Modifier.height(16.dp))
  }
}

@Composable
private fun SettingsCard(
  title: String? = null,
  content: @Composable () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(18.dp)) {
      if (!title.isNullOrBlank()) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(bottom = 12.dp),
        )
      }
      content()
    }
  }
}
