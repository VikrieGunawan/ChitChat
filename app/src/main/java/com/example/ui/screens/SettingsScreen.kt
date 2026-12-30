package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ChatPreferences
import com.example.data.UserDirectory
import com.example.data.UserPrivate
import com.example.notifications.ChatNotificationManager
import com.example.ui.components.UserAvatar

@Composable
fun SettingsScreen(
  directory: UserDirectory?,
  privateProfile: UserPrivate?,
  keyFingerprint: String,
  bridgeStatus: com.example.bridge.BridgeSessionStatus,
  preferences: ChatPreferences,
  isOwner: Boolean,
  isAdmin: Boolean,
  isBusy: Boolean,
  onOpenLinkedDevice: () -> Unit,
  onSaveProfile: (String, String, String) -> Unit,
  onDynamicColorChange: (Boolean) -> Unit,
  onThemeModeChange: (String) -> Unit,
  onChatWallpaperChange: (String) -> Unit,
  onFontSizeChange: (String) -> Unit,
  onEnterToSendChange: (Boolean) -> Unit,
  onReadReceiptsChange: (Boolean) -> Unit,
  onShowOnlineStatusChange: (Boolean) -> Unit,
  onScreenPrivacyChange: (Boolean) -> Unit,
  onNotificationsEnabledChange: (Boolean) -> Unit,
  onDirectReplyEnabledChange: (Boolean) -> Unit,
  onShowNotificationPreviewChange: (Boolean) -> Unit,
  onVibrateOnMessageChange: (Boolean) -> Unit,
  onToggleAdminPanel: (Boolean) -> Unit,
  onOpenAdminPanel: () -> Unit,
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var displayName by remember { mutableStateOf("") }
  var handle by remember { mutableStateOf("") }
  var statusText by remember { mutableStateOf("") }
  val adminPanelEnabled = isAdmin && (privateProfile?.adminPanelEnabled == true)

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    onNotificationsEnabledChange(granted)
  }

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
    SettingsCard(title = stringResource(R.string.linked_device_title)) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .clickable(onClick = onOpenLinkedDevice)
          .testTag("settings_open_linked_device"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
              imageVector = Icons.Rounded.Key,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text(
                text = when (bridgeStatus.state) {
                  com.example.bridge.BridgeConnectionState.CONNECTED ->
                    bridgeStatus.user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.bridge_state_connected)
                  com.example.bridge.BridgeConnectionState.CONNECTING -> stringResource(R.string.bridge_state_connecting)
                  com.example.bridge.BridgeConnectionState.QR -> stringResource(R.string.bridge_state_qr)
                  com.example.bridge.BridgeConnectionState.PAIRING_CODE -> stringResource(R.string.bridge_state_code)
                  com.example.bridge.BridgeConnectionState.DISCONNECTED -> stringResource(R.string.action_link_device)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Text(
                text = if (bridgeStatus.user != null) "+${bridgeStatus.user.phone}" else stringResource(R.string.linked_device_settings_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
              )
            }
          }
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }
    }

    SettingsCard(title = stringResource(R.string.settings_profile_section)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        UserAvatar(
          name = directory?.displayName ?: "Member",
          photoUrl = directory?.photoUrl,
          size = 56.dp,
          cornerRadius = 22.dp,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = directory?.displayName ?: "Member",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (isOwner || isAdmin) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isOwner) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
              ) {
                Text(
                  text = stringResource(if (isOwner) R.string.admin_owner_badge else R.string.admin_role_badge),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = if (isOwner) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          if (!privateProfile?.email.isNullOrBlank()) {
            Text(
              text = privateProfile?.email.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))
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

    SettingsCard(title = stringResource(R.string.settings_privacy_section)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Rounded.Key,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(stringResource(R.string.settings_public_key), style = MaterialTheme.typography.titleSmall)
        }
        IconButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ChitChat Key", keyFingerprint))
          },
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.action_copy), modifier = Modifier.size(18.dp))
        }
      }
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
      Spacer(modifier = Modifier.height(12.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.Rounded.DoneAll,
        title = stringResource(R.string.settings_read_receipts),
        subtitle = stringResource(R.string.settings_read_receipts_desc),
        checked = preferences.readReceipts,
        onCheckedChange = onReadReceiptsChange,
        testTag = "read_receipts_switch",
      )
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.Rounded.Visibility,
        title = stringResource(R.string.settings_online_status),
        subtitle = stringResource(R.string.settings_online_status_desc),
        checked = preferences.showOnlineStatus,
        onCheckedChange = onShowOnlineStatusChange,
        testTag = "online_status_switch",
      )
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.Rounded.PrivacyTip,
        title = stringResource(R.string.settings_screen_privacy),
        subtitle = stringResource(R.string.settings_screen_privacy_desc),
        checked = preferences.screenPrivacy,
        onCheckedChange = onScreenPrivacyChange,
        testTag = "screen_privacy_switch",
      )
    }

    SettingsCard(title = stringResource(R.string.settings_chats_section)) {
      ChipSelectorRow(
        icon = Icons.Rounded.Wallpaper,
        label = stringResource(R.string.settings_wallpaper),
        options = listOf("default" to "Default", "ocean" to "Ocean", "sand" to "Sand", "graphite" to "Slate"),
        selected = preferences.chatWallpaper,
        onSelect = onChatWallpaperChange,
      )
      Spacer(modifier = Modifier.height(12.dp))
      ChipSelectorRow(
        icon = Icons.Rounded.FormatSize,
        label = stringResource(R.string.settings_font_size),
        options = listOf("small" to "Small", "normal" to "Normal", "large" to "Large"),
        selected = preferences.fontSize,
        onSelect = onFontSizeChange,
      )
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.Rounded.ChatBubbleOutline,
        title = stringResource(R.string.settings_enter_to_send),
        subtitle = stringResource(R.string.settings_enter_to_send_desc),
        checked = preferences.enterToSend,
        onCheckedChange = onEnterToSendChange,
        testTag = "enter_to_send_switch",
      )
      Spacer(modifier = Modifier.height(12.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(12.dp))
          Text(stringResource(R.string.settings_starred_messages), style = MaterialTheme.typography.bodyLarge)
        }
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
          Text(
            text = preferences.starredMessageIds.size.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }
    }

    SettingsCard(title = stringResource(R.string.settings_notifications_section)) {
      SettingsToggleRow(
        icon = Icons.Rounded.Notifications,
        title = stringResource(R.string.settings_notifications_enabled),
        subtitle = stringResource(R.string.settings_notifications_enabled_desc),
        checked = preferences.notificationsEnabled,
        onCheckedChange = { enable ->
          if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ChatNotificationManager.hasNotificationPermission(context)
          ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          } else {
            onNotificationsEnabledChange(enable)
          }
        },
        testTag = "notifications_enabled_switch",
      )
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.AutoMirrored.Rounded.Reply,
        title = stringResource(R.string.settings_direct_reply),
        subtitle = stringResource(R.string.settings_direct_reply_desc),
        checked = preferences.directReplyEnabled,
        onCheckedChange = onDirectReplyEnabledChange,
        testTag = "direct_reply_switch",
      )
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.Rounded.Lock,
        title = stringResource(R.string.settings_notification_preview),
        subtitle = stringResource(R.string.settings_notification_preview_desc),
        checked = preferences.showNotificationPreview,
        onCheckedChange = onShowNotificationPreviewChange,
        testTag = "notification_preview_switch",
      )
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.Rounded.Vibration,
        title = stringResource(R.string.settings_vibrate),
        subtitle = stringResource(R.string.settings_vibrate_desc),
        checked = preferences.vibrateOnMessage,
        onCheckedChange = onVibrateOnMessageChange,
        testTag = "vibrate_switch",
      )
    }

    SettingsCard(title = stringResource(R.string.settings_appearance_section)) {
      ChipSelectorRow(
        icon = Icons.Rounded.Palette,
        label = stringResource(R.string.settings_theme_mode),
        options = listOf("system" to "System", "light" to "Light", "dark" to "Dark"),
        selected = preferences.themeMode,
        onSelect = onThemeModeChange,
      )
      Spacer(modifier = Modifier.height(12.dp))
      SettingsToggleRow(
        icon = Icons.Rounded.Palette,
        title = stringResource(R.string.settings_dynamic_color),
        subtitle = stringResource(R.string.settings_dynamic_color_desc),
        checked = preferences.dynamicColor,
        onCheckedChange = onDynamicColorChange,
        testTag = "dynamic_color_switch",
      )
    }

    if (isAdmin) {
      SettingsCard(title = stringResource(R.string.admin_title)) {
        SettingsToggleRow(
          icon = Icons.Rounded.AdminPanelSettings,
          title = stringResource(R.string.settings_admin_toggle),
          subtitle = stringResource(R.string.settings_admin_toggle_desc),
          checked = adminPanelEnabled,
          onCheckedChange = onToggleAdminPanel,
          testTag = "admin_panel_toggle_switch",
        )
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
      InfoLine(
        icon = Icons.Rounded.Info,
        label = stringResource(R.string.settings_version_label),
        value = stringResource(R.string.settings_version_value),
      )
      Spacer(modifier = Modifier.height(10.dp))
      InfoLine(
        icon = Icons.Rounded.Lock,
        label = stringResource(R.string.settings_protocol_label),
        value = stringResource(R.string.settings_protocol_value),
      )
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
private fun SettingsToggleRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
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
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.padding(end = 8.dp)) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun ChipSelectorRow(
  icon: ImageVector,
  label: String,
  options: List<Pair<String, String>>,
  selected: String,
  onSelect: (String) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      options.forEach { (key, title) ->
        FilterChip(
          selected = selected == key,
          onClick = { onSelect(key) },
          label = { Text(title) },
        )
      }
    }
  }
}

@Composable
private fun InfoLine(
  icon: ImageVector,
  label: String,
  value: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
