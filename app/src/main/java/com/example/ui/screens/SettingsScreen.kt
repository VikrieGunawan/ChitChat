package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.BridgeConnectionState
import com.example.bridge.BridgeSessionStatus
import com.example.data.ChatPreferences
import com.example.data.UserDirectory
import com.example.data.UserPrivate
import com.example.notifications.ChatNotificationManager
import com.example.ui.components.UserAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  directory: UserDirectory?,
  privateProfile: UserPrivate?,
  keyFingerprint: String,
  bridgeStatus: BridgeSessionStatus,
  preferences: ChatPreferences,
  isBusy: Boolean,
  onOpenLinkedDevice: () -> Unit,
  onRefreshAvatars: () -> Unit = {},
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
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var showKeyDetail by remember { mutableStateOf(false) }
  var showSignOutDialog by remember { mutableStateOf(false) }

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    onNotificationsEnabledChange(granted)
  }

  val isConnected = bridgeStatus.state == BridgeConnectionState.CONNECTED
  val accountName = bridgeStatus.user?.name?.takeIf { it.isNotBlank() }
    ?: directory?.displayName?.takeIf { it.isNotBlank() }
    ?: "WhatsApp User"
  val accountSubtitle = when {
    bridgeStatus.user != null && bridgeStatus.user.phone.isNotBlank() -> "+${bridgeStatus.user.phone}"
    !privateProfile?.email.isNullOrBlank() -> privateProfile?.email.orEmpty()
    else -> stringResource(R.string.linked_device_settings_desc)
  }

  if (showSignOutDialog) {
    AlertDialog(
      onDismissRequest = { showSignOutDialog = false },
      icon = {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Logout,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
        )
      },
      title = { Text(stringResource(R.string.settings_sign_out_confirm_title)) },
      text = { Text(stringResource(R.string.settings_sign_out_confirm_body)) },
      confirmButton = {
        FilledTonalButton(
          onClick = {
            showSignOutDialog = false
            onSignOut()
          },
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
          ),
          modifier = Modifier.testTag("confirm_sign_out_button"),
        ) {
          Text(stringResource(R.string.action_sign_out))
        }
      },
      dismissButton = {
        TextButton(onClick = { showSignOutDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    AnimatedVisibility(visible = isBusy) {
      LinearProgressIndicator(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp)),
      )
    }

    Surface(
      shape = RoundedCornerShape(30.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(30.dp))
        .clickable(onClick = onOpenLinkedDevice)
        .testTag("settings_open_linked_device"),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.linearGradient(
              colors = listOf(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
              ),
            ),
          )
          .padding(horizontal = 18.dp, vertical = 20.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          UserAvatar(
            name = accountName,
            photoUrl = directory?.photoUrl,
            size = 64.dp,
            cornerRadius = 32.dp,
          )
          Spacer(modifier = Modifier.width(16.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = accountName,
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = accountSubtitle,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
              shape = CircleShape,
              color = if (isConnected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
              } else {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
              },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                      if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    ),
                )
                Text(
                  text = when (bridgeStatus.state) {
                    BridgeConnectionState.CONNECTED -> stringResource(R.string.settings_connected_badge)
                    BridgeConnectionState.CONNECTING -> stringResource(R.string.bridge_state_connecting)
                    BridgeConnectionState.QR -> stringResource(R.string.bridge_state_qr)
                    BridgeConnectionState.PAIRING_CODE -> stringResource(R.string.bridge_state_code)
                    BridgeConnectionState.DISCONNECTED -> stringResource(R.string.settings_disconnected_badge)
                  },
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onErrorContainer,
                )
              }
            }
          }
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    ExpressiveSettingsGroup(title = stringResource(R.string.settings_account_section)) {
      ExpressiveActionRow(
        icon = Icons.Rounded.Devices,
        iconBg = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
        title = stringResource(R.string.linked_device_title),
        subtitle = stringResource(R.string.linked_device_settings_desc),
        onClick = onOpenLinkedDevice,
        testTag = "settings_linked_device_row",
      )
      GroupDivider()
      ExpressiveActionRow(
        icon = Icons.Rounded.Refresh,
        iconBg = MaterialTheme.colorScheme.secondaryContainer,
        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
        title = stringResource(R.string.settings_refresh_avatars),
        subtitle = stringResource(R.string.settings_refresh_avatars_desc),
        onClick = onRefreshAvatars,
        enabled = !isBusy && isConnected,
        testTag = "settings_refresh_avatars_row",
      )
      GroupDivider()
      ExpressiveActionRow(
        icon = Icons.Rounded.Fingerprint,
        iconBg = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        title = stringResource(R.string.settings_public_key),
        subtitle = keyFingerprint.take(18) + if (keyFingerprint.length > 18) "..." else "",
        onClick = { showKeyDetail = !showKeyDetail },
        testTag = "settings_key_fingerprint_row",
      )
      AnimatedVisibility(
        visible = showKeyDetail,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
      ) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = keyFingerprint,
              style = MaterialTheme.typography.labelMedium,
              fontFamily = FontFamily.Monospace,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ChitChat Key", keyFingerprint))
                Toast.makeText(context, context.getString(R.string.contact_info_copied), Toast.LENGTH_SHORT).show()
              },
              modifier = Modifier.testTag("settings_copy_key_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = stringResource(R.string.action_copy),
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }

    ExpressiveSettingsGroup(title = stringResource(R.string.settings_privacy_section)) {
      ExpressiveToggleRow(
        icon = Icons.Rounded.DoneAll,
        iconBg = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
        title = stringResource(R.string.settings_read_receipts),
        subtitle = stringResource(R.string.settings_read_receipts_desc),
        checked = preferences.readReceipts,
        onCheckedChange = onReadReceiptsChange,
        testTag = "read_receipts_switch",
      )
      GroupDivider()
      ExpressiveToggleRow(
        icon = Icons.Rounded.Visibility,
        iconBg = MaterialTheme.colorScheme.secondaryContainer,
        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
        title = stringResource(R.string.settings_online_status),
        subtitle = stringResource(R.string.settings_online_status_desc),
        checked = preferences.showOnlineStatus,
        onCheckedChange = onShowOnlineStatusChange,
        testTag = "online_status_switch",
      )
      GroupDivider()
      ExpressiveToggleRow(
        icon = Icons.Rounded.PrivacyTip,
        iconBg = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        title = stringResource(R.string.settings_screen_privacy),
        subtitle = stringResource(R.string.settings_screen_privacy_desc),
        checked = preferences.screenPrivacy,
        onCheckedChange = onScreenPrivacyChange,
        testTag = "screen_privacy_switch",
      )
    }

    ExpressiveSettingsGroup(title = stringResource(R.string.settings_chats_section)) {
      ExpressiveChipRow(
        icon = Icons.Rounded.Wallpaper,
        iconBg = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
        label = stringResource(R.string.settings_wallpaper),
        options = listOf("default" to "Default", "ocean" to "Ocean", "sand" to "Sand", "graphite" to "Slate"),
        selected = preferences.chatWallpaper,
        onSelect = onChatWallpaperChange,
      )
      GroupDivider()
      ExpressiveChipRow(
        icon = Icons.Rounded.FormatSize,
        iconBg = MaterialTheme.colorScheme.secondaryContainer,
        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
        label = stringResource(R.string.settings_font_size),
        options = listOf("small" to "Small", "normal" to "Normal", "large" to "Large"),
        selected = preferences.fontSize,
        onSelect = onFontSizeChange,
      )
      GroupDivider()
      ExpressiveToggleRow(
        icon = Icons.Rounded.ChatBubbleOutline,
        iconBg = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        title = stringResource(R.string.settings_enter_to_send),
        subtitle = stringResource(R.string.settings_enter_to_send_desc),
        checked = preferences.enterToSend,
        onCheckedChange = onEnterToSendChange,
        testTag = "enter_to_send_switch",
      )
      GroupDivider()
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconBadge(
          icon = Icons.Rounded.Star,
          background = MaterialTheme.colorScheme.surfaceContainerHighest,
          tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
          text = stringResource(R.string.settings_starred_messages),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.weight(1f),
        )
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = preferences.starredMessageIds.size.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          )
        }
      }
    }

    ExpressiveSettingsGroup(title = stringResource(R.string.settings_notifications_section)) {
      ExpressiveToggleRow(
        icon = Icons.Rounded.Notifications,
        iconBg = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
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
      GroupDivider()
      ExpressiveToggleRow(
        icon = Icons.AutoMirrored.Rounded.Reply,
        iconBg = MaterialTheme.colorScheme.secondaryContainer,
        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
        title = stringResource(R.string.settings_direct_reply),
        subtitle = stringResource(R.string.settings_direct_reply_desc),
        checked = preferences.directReplyEnabled,
        onCheckedChange = onDirectReplyEnabledChange,
        testTag = "direct_reply_switch",
      )
      GroupDivider()
      ExpressiveToggleRow(
        icon = Icons.Rounded.Lock,
        iconBg = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        title = stringResource(R.string.settings_notification_preview),
        subtitle = stringResource(R.string.settings_notification_preview_desc),
        checked = preferences.showNotificationPreview,
        onCheckedChange = onShowNotificationPreviewChange,
        testTag = "notification_preview_switch",
      )
      GroupDivider()
      ExpressiveToggleRow(
        icon = Icons.Rounded.Vibration,
        iconBg = MaterialTheme.colorScheme.surfaceContainerHighest,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(R.string.settings_vibrate),
        subtitle = stringResource(R.string.settings_vibrate_desc),
        checked = preferences.vibrateOnMessage,
        onCheckedChange = onVibrateOnMessageChange,
        testTag = "vibrate_switch",
      )
      GroupDivider()
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.AlternateEmail,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = stringResource(R.string.settings_mentions_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    ExpressiveSettingsGroup(title = stringResource(R.string.settings_appearance_section)) {
      val themeOptions = listOf("system" to "System", "light" to "Light", "dark" to "Dark")
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconBadge(
            icon = Icons.Rounded.Palette,
            background = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          Spacer(modifier = Modifier.width(14.dp))
          Text(
            text = stringResource(R.string.settings_theme_mode),
            style = MaterialTheme.typography.bodyLarge,
          )
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          themeOptions.forEachIndexed { index, (key, title) ->
            SegmentedButton(
              selected = preferences.themeMode == key,
              onClick = { onThemeModeChange(key) },
              shape = SegmentedButtonDefaults.itemShape(index = index, count = themeOptions.size),
              label = { Text(title, maxLines = 1) },
            )
          }
        }
      }
      GroupDivider()
      ExpressiveToggleRow(
        icon = Icons.Rounded.Palette,
        iconBg = MaterialTheme.colorScheme.secondaryContainer,
        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
        title = stringResource(R.string.settings_dynamic_color),
        subtitle = stringResource(R.string.settings_dynamic_color_desc),
        checked = preferences.dynamicColor,
        onCheckedChange = onDynamicColorChange,
        testTag = "dynamic_color_switch",
      )
    }

    ExpressiveSettingsGroup(title = stringResource(R.string.settings_about_section)) {
      ExpressiveInfoLine(
        icon = Icons.Rounded.Info,
        label = stringResource(R.string.settings_version_label),
        value = stringResource(R.string.settings_version_value),
      )
      GroupDivider()
      ExpressiveInfoLine(
        icon = Icons.Rounded.Lock,
        label = stringResource(R.string.settings_protocol_label),
        value = stringResource(R.string.settings_protocol_value),
      )
    }

    FilledTonalButton(
      onClick = { showSignOutDialog = true },
      shape = RoundedCornerShape(22.dp),
      colors = ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .height(54.dp)
        .testTag("sign_out_button"),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.Logout,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = stringResource(R.string.action_sign_out),
        fontWeight = FontWeight.SemiBold,
      )
    }

    Spacer(modifier = Modifier.height(18.dp))
  }
}

@Composable
private fun ExpressiveSettingsGroup(
  title: String,
  content: @Composable () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(horizontal = 8.dp),
    )
    Surface(
      shape = RoundedCornerShape(26.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        content()
      }
    }
  }
}

@Composable
private fun GroupDivider() {
  HorizontalDivider(
    modifier = Modifier.padding(start = 68.dp, end = 16.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
  )
}

@Composable
private fun IconBadge(
  icon: ImageVector,
  background: Color,
  tint: Color,
) {
  Surface(
    shape = RoundedCornerShape(13.dp),
    color = background,
    modifier = Modifier.size(38.dp),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun ExpressiveActionRow(
  icon: ImageVector,
  iconBg: Color,
  iconTint: Color,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  testTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 14.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconBadge(icon = icon, background = iconBg, tint = iconTint)
    Spacer(modifier = Modifier.width(14.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.55f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Icon(
      imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.45f),
    )
  }
}

@Composable
private fun ExpressiveToggleRow(
  icon: ImageVector,
  iconBg: Color,
  iconTint: Color,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) }
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconBadge(icon = icon, background = iconBg, tint = iconTint)
    Spacer(modifier = Modifier.width(14.dp))
    Column(
      modifier = Modifier
        .weight(1f)
        .padding(end = 10.dp),
    ) {
      Text(text = title, style = MaterialTheme.typography.bodyLarge)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun ExpressiveChipRow(
  icon: ImageVector,
  iconBg: Color,
  iconTint: Color,
  label: String,
  options: List<Pair<String, String>>,
  selected: String,
  onSelect: (String) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconBadge(icon = icon, background = iconBg, tint = iconTint)
      Spacer(modifier = Modifier.width(14.dp))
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
          shape = RoundedCornerShape(14.dp),
        )
      }
    }
  }
}

@Composable
private fun ExpressiveInfoLine(
  icon: ImageVector,
  label: String,
  value: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconBadge(
        icon = icon,
        background = MaterialTheme.colorScheme.surfaceContainerHighest,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.width(14.dp))
      Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
