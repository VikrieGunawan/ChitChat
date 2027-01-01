package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.bridge.WaChannel
import com.example.bridge.WaChat
import com.example.bridge.WaContactInfo
import com.example.bridge.WaSharedMedia
import com.example.data.ConversationFlag
import com.example.ui.components.DocumentHelper
import com.example.ui.components.FullscreenImageViewerDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatLastSeenMillis
import com.example.ui.components.formatMillisRelativeTime

private val URL_REGEX = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactInfoScreen(
  chatJid: String,
  chat: WaChat?,
  channel: WaChannel?,
  contactInfo: WaContactInfo?,
  isLoading: Boolean,
  starredCount: Int,
  resolveMediaUrl: (String?) -> String?,
  onLoadInfo: (String) -> Unit,
  onBack: () -> Unit,
  onOpenChat: (String) -> Unit,
  onToggleFlag: (ConversationFlag, Boolean) -> Unit,
  onToggleFollowChannel: ((WaChannel) -> Unit)? = null,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var previewImageUrl by remember { mutableStateOf<Pair<String, String>?>(null) }
  var selectedMediaTab by remember { mutableIntStateOf(0) }

  LaunchedEffect(chatJid) {
    if (chatJid.isNotBlank()) onLoadInfo(chatJid)
  }

  val isChannel = chatJid.endsWith("@newsletter") || channel != null || contactInfo?.isChannel == true
  val isGroup = !isChannel && (chatJid.endsWith("@g.us") || chat?.isGroup == true || contactInfo?.isGroup == true)
  val title = contactInfo?.name?.takeIf { it.isNotBlank() }
    ?: channel?.name?.takeIf { it.isNotBlank() }
    ?: chat?.name?.takeIf { it.isNotBlank() }
    ?: chatJid.substringBefore("@")
  val avatarUrl = resolveMediaUrl(contactInfo?.avatarUrl ?: channel?.avatarUrl ?: chat?.avatarUrl)
  val phone = contactInfo?.phone?.takeIf { it.isNotBlank() } ?: chat?.phone.orEmpty()
  val formattedPhone = if (phone.isNotBlank() && !isGroup && !isChannel) "+$phone" else ""
  val isPinned = chat?.pinned ?: contactInfo?.pinned ?: false
  val isMuted = chat?.muted ?: contactInfo?.muted ?: false
  val isArchived = chat?.archived ?: contactInfo?.archived ?: false
  val online = contactInfo?.online ?: chat?.online ?: false
  val lastSeen = maxOf(contactInfo?.lastSeen ?: 0L, chat?.lastSeen ?: 0L)
  val rawAbout = contactInfo?.about?.takeIf { it.isNotBlank() }
    ?: channel?.description.orEmpty()
  val aboutText = if (!isGroup && !isChannel && isDefaultWhatsAppBio(rawAbout)) "" else rawAbout
  val membersCount = contactInfo?.groupParticipantsCount ?: 0
  val followersCount = maxOf(contactInfo?.channelSubscribers ?: 0L, channel?.subscribers ?: 0L)

  val allShared = contactInfo?.sharedMedia.orEmpty()
  val visualMedia = remember(allShared) {
    allShared.filter { it.mediaType == "image" || it.mediaType == "video" || it.mediaType == "sticker" }
  }
  val docMedia = remember(allShared) {
    allShared.filter { it.mediaType == "document" }
  }
  val sharedLinks = remember(allShared) {
    allShared
      .flatMap { item -> URL_REGEX.findAll(item.text).map { it.value.trimEnd('.', ',', ')') to item.timestamp } }
      .distinctBy { it.first }
  }

  val topBarTitleRes = when {
    isChannel -> R.string.channel_info_title
    isGroup -> R.string.group_info_title
    else -> R.string.contact_info_title
  }
  val copyToast = stringResource(R.string.contact_info_copied)

  val viewerTarget = previewImageUrl
  if (viewerTarget != null) {
    FullscreenImageViewerDialog(
      imageUrl = viewerTarget.second,
      contentDescription = viewerTarget.first,
      onDismiss = { previewImageUrl = null },
    )
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("contact_info_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
          }
        },
        title = { Text(stringResource(topBarTitleRes)) },
        actions = {
          IconButton(
            onClick = { onLoadInfo(chatJid) },
            modifier = Modifier.testTag("contact_info_refresh_button"),
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_retry))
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
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (isLoading) {
        item {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp)),
          )
        }
      }

      item {
        Surface(
          shape = RoundedCornerShape(30.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .background(
                Brush.verticalGradient(
                  colors = listOf(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    MaterialTheme.colorScheme.surfaceContainerLow,
                  ),
                ),
              )
              .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .then(
                  if (!avatarUrl.isNullOrBlank()) {
                    Modifier
                      .clickable { previewImageUrl = title to avatarUrl }
                      .testTag("contact_info_avatar")
                  } else {
                    Modifier
                  },
                ),
            ) {
              UserAvatar(
                name = title,
                photoUrl = avatarUrl,
                size = 112.dp,
                cornerRadius = 56.dp,
                isGroup = isGroup,
                isChannel = isChannel,
              )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
              text = title,
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
            )
            if (contactInfo?.isBusiness == true && !isGroup && !isChannel) {
              Spacer(modifier = Modifier.height(6.dp))
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.testTag("contact_info_business_badge"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = stringResource(R.string.contact_info_business_badge),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                  )
                }
              }
            }
            val heroSubtitle = when {
              isChannel && followersCount > 0L -> stringResource(R.string.contact_info_followers_format, followersCount.toString())
              isGroup && membersCount > 0 -> stringResource(R.string.contact_info_members_format, membersCount)
              formattedPhone.isNotBlank() -> formattedPhone
              else -> ""
            }
            if (heroSubtitle.isNotBlank()) {
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = heroSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (!isGroup && !isChannel) FontFamily.Monospace else FontFamily.Default,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            val presenceLabel = when {
              isGroup || isChannel -> null
              online -> stringResource(R.string.status_online)
              lastSeen > 0L -> "${stringResource(R.string.status_last_seen_prefix)} ${formatLastSeenMillis(lastSeen)}"
              else -> null
            }
            if (!presenceLabel.isNullOrBlank()) {
              Spacer(modifier = Modifier.height(6.dp))
              Surface(
                shape = CircleShape,
                color = if (online) {
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                  MaterialTheme.colorScheme.surfaceContainerHighest
                },
              ) {
                Text(
                  text = presenceLabel,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (online) FontWeight.SemiBold else FontWeight.Normal,
                  color = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
              ExpressiveHeroAction(
                icon = Icons.AutoMirrored.Rounded.Chat,
                label = stringResource(R.string.contact_info_message),
                onClick = onBack,
                modifier = Modifier
                  .weight(1f)
                  .testTag("contact_info_message_button"),
              )
              if (formattedPhone.isNotBlank()) {
                ExpressiveHeroAction(
                  icon = Icons.Rounded.ContentCopy,
                  label = stringResource(R.string.action_copy),
                  onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Phone", formattedPhone))
                    Toast.makeText(context, copyToast, Toast.LENGTH_SHORT).show()
                  },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("contact_info_copy_button"),
                )
              }
              if (!isChannel) {
                ExpressiveHeroAction(
                  icon = Icons.Rounded.PushPin,
                  label = stringResource(if (isPinned) R.string.action_unpin else R.string.action_pin),
                  highlighted = isPinned,
                  onClick = { onToggleFlag(ConversationFlag.PINNED, !isPinned) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("contact_info_pin_button"),
                )
                ExpressiveHeroAction(
                  icon = Icons.Rounded.NotificationsOff,
                  label = stringResource(if (isMuted) R.string.action_unmute else R.string.action_mute),
                  highlighted = isMuted,
                  onClick = { onToggleFlag(ConversationFlag.MUTED, !isMuted) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("contact_info_mute_button"),
                )
              }
            }

            if (isChannel && channel != null && onToggleFollowChannel != null) {
              Spacer(modifier = Modifier.height(14.dp))
              if (channel.following) {
                OutlinedButton(
                  onClick = { onToggleFollowChannel(channel) },
                  shape = RoundedCornerShape(18.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("contact_info_unfollow_button"),
                ) {
                  Text(stringResource(R.string.channel_unfollow))
                }
              } else {
                Button(
                  onClick = { onToggleFollowChannel(channel) },
                  shape = RoundedCornerShape(18.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("contact_info_follow_button"),
                ) {
                  Text(stringResource(R.string.channel_follow))
                }
              }
            }
          }
        }
      }

      if (contactInfo?.isBlocked == true) {
        item {
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("contact_info_blocked_banner"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Block,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Text(
                text = stringResource(R.string.contact_info_blocked_banner),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        }
      }

      val showAboutCard = aboutText.isNotBlank() || (isChannel && channel != null)
      if (showAboutCard) {
        item {
          Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = stringResource(if (isGroup || isChannel) R.string.contact_info_description else R.string.contact_info_about),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
              if (aboutText.isNotBlank()) {
                Text(
                  text = aboutText,
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              val updatedAt = contactInfo?.aboutUpdatedAt ?: 0L
              if (updatedAt > 0L && aboutText.isNotBlank()) {
                Text(
                  text = formatMillisRelativeTime(updatedAt),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (isChannel && channel != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      Icons.Rounded.Campaign,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSecondaryContainer,
                      modifier = Modifier.size(16.dp),
                    )
                    Text(
                      text = if (channel.isAdmin) "Admin · Can post updates" else "Follower · Read-only",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                  }
                }
              }
            }
          }
        }
      }

      if (contactInfo?.isBusiness == true && !isGroup && !isChannel) {
        val bCategory = contactInfo.businessCategory
        val bDesc = contactInfo.businessDescription
        val bWeb = contactInfo.businessWebsite
        val bEmail = contactInfo.businessEmail
        val bAddress = contactInfo.businessAddress
        if (bCategory.isNotBlank() || bDesc.isNotBlank() || bWeb.isNotBlank() || bEmail.isNotBlank() || bAddress.isNotBlank()) {
          item {
            Surface(
              shape = RoundedCornerShape(26.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("contact_info_business_card"),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    Icons.Rounded.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                  )
                  Text(
                    text = stringResource(R.string.contact_info_business_section),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                if (bCategory.isNotBlank()) {
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                  ) {
                    Text(
                      text = bCategory,
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                  }
                }
                if (bDesc.isNotBlank() && bDesc != aboutText) {
                  Text(
                    text = bDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
                if (bWeb.isNotBlank()) {
                  BusinessInfoRow(
                    icon = Icons.Rounded.Language,
                    label = stringResource(R.string.contact_info_business_website),
                    value = bWeb,
                    onClick = { openSafeExternalUrl(context, bWeb) },
                  )
                }
                if (bEmail.isNotBlank()) {
                  BusinessInfoRow(
                    icon = Icons.Rounded.Email,
                    label = stringResource(R.string.contact_info_business_email),
                    value = bEmail,
                    onClick = {
                      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                      cm.setPrimaryClip(ClipData.newPlainText("Email", bEmail))
                      Toast.makeText(context, copyToast, Toast.LENGTH_SHORT).show()
                    },
                  )
                }
                if (bAddress.isNotBlank()) {
                  BusinessInfoRow(
                    icon = Icons.Rounded.LocationOn,
                    label = stringResource(R.string.contact_info_business_address),
                    value = bAddress,
                    onClick = {
                      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                      cm.setPrimaryClip(ClipData.newPlainText("Address", bAddress))
                      Toast.makeText(context, copyToast, Toast.LENGTH_SHORT).show()
                    },
                  )
                }
              }
            }
          }
        }
      }

      if (formattedPhone.isNotBlank()) {
        item {
          Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(26.dp))
              .clickable {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Phone", formattedPhone))
                Toast.makeText(context, copyToast, Toast.LENGTH_SHORT).show()
              },
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    Icons.Rounded.Phone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
              Spacer(modifier = Modifier.width(14.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.contact_info_phone),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = formattedPhone,
                  style = MaterialTheme.typography.bodyLarge,
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Medium,
                )
              }
              Icon(
                Icons.Rounded.ContentCopy,
                contentDescription = stringResource(R.string.contact_info_copy_number),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }

      item {
        val tabs = listOf(
          "${stringResource(R.string.contact_info_tab_media)} (${visualMedia.size})",
          "${stringResource(R.string.contact_info_tab_docs)} (${docMedia.size})",
          "${stringResource(R.string.contact_info_tab_links)} (${sharedLinks.size})",
        )
        Surface(
          shape = RoundedCornerShape(26.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = stringResource(R.string.contact_info_media),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = (contactInfo?.mediaCount ?: allShared.size).toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              tabs.forEachIndexed { idx, label ->
                SegmentedButton(
                  selected = selectedMediaTab == idx,
                  onClick = { selectedMediaTab = idx },
                  shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size),
                  label = {
                    Text(
                      text = label,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      style = MaterialTheme.typography.labelMedium,
                    )
                  },
                )
              }
            }

            AnimatedContent(
              targetState = selectedMediaTab,
              transitionSpec = { fadeIn() togetherWith fadeOut() },
              label = "shared_media_tab",
            ) { tab ->
              when (tab) {
                0 -> {
                  if (visualMedia.isEmpty()) {
                    Text(
                      text = stringResource(R.string.contact_info_no_media),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.padding(vertical = 8.dp),
                    )
                  } else {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      visualMedia.forEach { mediaItem ->
                        val fullUrl = resolveMediaUrl(mediaItem.mediaUrl)
                        SharedMediaThumb(
                          item = mediaItem,
                          fullUrl = fullUrl,
                          onClick = if ((mediaItem.mediaType == "image" || mediaItem.mediaType == "sticker") && !fullUrl.isNullOrBlank()) {
                            { previewImageUrl = mediaItem.text.ifBlank { "Image" } to fullUrl }
                          } else null,
                        )
                      }
                    }
                  }
                }
                1 -> {
                  if (docMedia.isEmpty()) {
                    Text(
                      text = stringResource(R.string.contact_info_no_docs),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.padding(vertical = 8.dp),
                    )
                  } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                      docMedia.take(10).forEach { docItem ->
                        val fileName = docItem.text.ifBlank { "Document" }
                        val style = DocumentHelper.styleFor(fileName, null)
                        val docUrl = resolveMediaUrl(docItem.mediaUrl)
                        Surface(
                          shape = RoundedCornerShape(16.dp),
                          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                          modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .then(
                              if (!docUrl.isNullOrBlank()) {
                                Modifier.clickable {
                                  scope.launch {
                                    val result = DocumentHelper.ensureLocalDocument(context, docItem.id, docUrl, fileName)
                                    result.onSuccess { file ->
                                      if (!DocumentHelper.openFile(context, file, null)) {
                                        Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
                                      }
                                    }.onFailure {
                                      Toast.makeText(context, "Unable to open document", Toast.LENGTH_SHORT).show()
                                    }
                                  }
                                }
                              } else {
                                Modifier
                              },
                            ),
                        ) {
                          Row(
                            modifier = Modifier
                              .fillMaxWidth()
                              .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                          ) {
                            Surface(
                              shape = RoundedCornerShape(12.dp),
                              color = style.containerColor,
                              modifier = Modifier.size(40.dp),
                            ) {
                              Box(contentAlignment = Alignment.Center) {
                                Icon(
                                  imageVector = style.icon,
                                  contentDescription = null,
                                  tint = style.accentColor,
                                  modifier = Modifier.size(20.dp),
                                )
                              }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                              Text(
                                text = fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                              )
                              Text(
                                text = "${style.badgeLabel} · ${formatMillisRelativeTime(docItem.timestamp)}",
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
                else -> {
                  if (sharedLinks.isEmpty()) {
                    Text(
                      text = stringResource(R.string.contact_info_no_links),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.padding(vertical = 8.dp),
                    )
                  } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                      sharedLinks.take(10).forEach { (url, ts) ->
                        Surface(
                          shape = RoundedCornerShape(16.dp),
                          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                          modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { openSafeExternalUrl(context, url) },
                        ) {
                          Row(
                            modifier = Modifier
                              .fillMaxWidth()
                              .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                          ) {
                            Surface(
                              shape = RoundedCornerShape(12.dp),
                              color = MaterialTheme.colorScheme.primaryContainer,
                              modifier = Modifier.size(38.dp),
                            ) {
                              Box(contentAlignment = Alignment.Center) {
                                Icon(
                                  imageVector = Icons.Rounded.Link,
                                  contentDescription = null,
                                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                  modifier = Modifier.size(18.dp),
                                )
                              }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                              Text(
                                text = url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                              )
                              if (ts > 0L) {
                                Text(
                                  text = formatMillisRelativeTime(ts),
                                  style = MaterialTheme.typography.labelSmall,
                                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
                    }
                  }
                }
              }
            }
          }
        }
      }

      if (!isChannel) {
        item {
          Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              Text(
                text = stringResource(R.string.contact_info_chat_settings),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
              )
              SwitchControlRow(
                icon = Icons.Rounded.PushPin,
                label = stringResource(R.string.action_pin),
                checked = isPinned,
                onCheckedChange = { onToggleFlag(ConversationFlag.PINNED, it) },
              )
              HorizontalDivider(
                modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
              )
              SwitchControlRow(
                icon = Icons.Rounded.NotificationsOff,
                label = stringResource(R.string.action_mute),
                checked = isMuted,
                onCheckedChange = { onToggleFlag(ConversationFlag.MUTED, it) },
              )
              HorizontalDivider(
                modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
              )
              SwitchControlRow(
                icon = if (isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                label = stringResource(R.string.action_archive),
                checked = isArchived,
                onCheckedChange = { onToggleFlag(ConversationFlag.ARCHIVED, it) },
              )
              HorizontalDivider(
                modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
              )
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable(onClick = onBack)
                  .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Surface(
                  shape = RoundedCornerShape(13.dp),
                  color = MaterialTheme.colorScheme.secondaryContainer,
                  modifier = Modifier.size(38.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      Icons.Rounded.Star,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSecondaryContainer,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                  text = stringResource(R.string.settings_starred_messages),
                  style = MaterialTheme.typography.bodyLarge,
                  modifier = Modifier.weight(1f),
                )
                Surface(
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                  Text(
                    text = starredCount.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                  )
                }
              }
            }
          }
        }
      }

      val commonGroups = contactInfo?.commonGroups.orEmpty()
      if (!isGroup && !isChannel && commonGroups.isNotEmpty()) {
        item {
          Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            ) {
              Text(
                text = "${stringResource(R.string.contact_info_common_groups)} (${commonGroups.size})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
              )
              commonGroups.forEachIndexed { idx, group ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenChat(group.jid) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  UserAvatar(
                    name = group.name,
                    photoUrl = resolveMediaUrl(group.avatarUrl),
                    size = 44.dp,
                    cornerRadius = 22.dp,
                    isGroup = true,
                  )
                  Spacer(modifier = Modifier.width(12.dp))
                  Text(
                    text = group.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Icon(
                    Icons.Rounded.Group,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                }
                if (idx < commonGroups.lastIndex) {
                  HorizontalDivider(
                    modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                  )
                }
              }
            }
          }
        }
      }

      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.contact_info_encryption_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    }
  }
}

@Composable
private fun ExpressiveHeroAction(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  highlighted: Boolean = false,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    onClick = onClick,
    modifier = modifier.height(70.dp),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp))
      Spacer(modifier = Modifier.height(5.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SwitchControlRow(
  icon: ImageVector,
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) }
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      shape = RoundedCornerShape(13.dp),
      color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
      modifier = Modifier.size(38.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }
    Spacer(modifier = Modifier.width(14.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier.weight(1f),
    )
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun BusinessInfoRow(
  icon: ImageVector,
  label: String,
  value: String,
  onClick: () -> Unit,
) {
  Row(
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 4.dp),
  ) {
    Icon(
      icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier
        .padding(top = 2.dp)
        .size(18.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun SharedMediaThumb(
  item: WaSharedMedia,
  fullUrl: String?,
  onClick: (() -> Unit)? = null,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    modifier = Modifier
      .size(92.dp)
      .clip(RoundedCornerShape(16.dp))
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
  ) {
    when (item.mediaType) {
      "image", "sticker" -> {
        if (!fullUrl.isNullOrBlank()) {
          AsyncImage(
            model = fullUrl,
            contentDescription = item.text,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
      "video" -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.PlayCircle, contentDescription = "Video", tint = Color.White, modifier = Modifier.size(32.dp))
        }
      }
    }
  }
}

private fun openSafeExternalUrl(context: Context, rawUrl: String) {
  val normalized = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
    rawUrl
  } else {
    "https://$rawUrl"
  }
  runCatching {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized))
    context.startActivity(intent)
  }
}

private fun isDefaultWhatsAppBio(raw: String): Boolean {
  val normalized = raw.trim().lowercase().replace('\u2019', '\'')
  return normalized.isBlank() ||
    normalized == "hey there! i am using whatsapp." ||
    normalized == "hey there! i'm using whatsapp." ||
    normalized == "hey there! i am using whatsapp" ||
    normalized == "hey there! i'm using whatsapp"
}
