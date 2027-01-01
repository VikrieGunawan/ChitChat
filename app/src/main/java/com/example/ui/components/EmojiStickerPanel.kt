package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.bridge.WaSticker

private val emojiPalette = listOf(
  "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
  "🙂", "🙃", "😉", "😊", "😇", "🥰", "😍", "🤩",
  "😘", "😗", "😚", "😋", "😛", "😜", "🤪", "😝",
  "🤗", "🤭", "🤫", "🤔", "🤐", "🤨", "😐", "😑",
  "😶", "😏", "😒", "🙄", "😬", "😌", "😔", "😪",
  "😴", "😷", "🤒", "🤕", "🤢", "🤮", "🤧", "🥵",
  "🥶", "🥴", "😵", "🤯", "🤠", "🥳", "😎", "🤓",
  "🧐", "😕", "😟", "🙁", "😮", "😯", "😲", "😳",
  "🥺", "😦", "😧", "😨", "😰", "😥", "😢", "😭",
  "😱", "😖", "😣", "😞", "😓", "😩", "😫", "😤",
  "😡", "😠", "🤬", "😈", "👿", "💀", "🤡", "👻",
  "👍", "👎", "👌", "🤌", "🤏", "✌️", "🤞", "🤟",
  "🤘", "🤙", "👈", "👉", "👆", "👇", "✋", "👋",
  "🤝", "🙏", "👏", "🙌", "💪", "🫶", "❤️", "🧡",
  "💛", "💚", "💙", "💜", "🖤", "🤍", "💔", "❣️",
  "💕", "💞", "💓", "💗", "💖", "💘", "💝", "🔥",
  "✨", "🌟", "⭐", "🎉", "🎊", "🎁", "🎈", "💯",
  "🎵", "🎶", "☕", "🍔", "🍕", "🍜", "🍩", "🎂",
  "🚀", "✈️", "🚗", "🏠", "📱", "💻", "📷", "🎧",
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EmojiStickerPanel(
  stickers: List<WaSticker>,
  resolveUrl: (String?) -> String?,
  onEmojiPicked: (String) -> Unit,
  onStickerPicked: (WaSticker) -> Unit,
  onAddStickerClick: () -> Unit,
  onDeleteSticker: ((WaSticker) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  var selectedSticker by remember { mutableStateOf<WaSticker?>(null) }

  val activeSticker = selectedSticker
  if (activeSticker != null) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val previewUrl = resolveUrl(activeSticker.url)
    ModalBottomSheet(
      onDismissRequest = { selectedSticker = null },
      sheetState = sheetState,
      shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          modifier = Modifier.size(112.dp),
        ) {
          if (!previewUrl.isNullOrBlank()) {
            AsyncImage(
              model = previewUrl,
              contentDescription = "Sticker preview",
              contentScale = ContentScale.Fit,
              modifier = Modifier.padding(10.dp),
            )
          } else {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.StickyNote2, contentDescription = null, modifier = Modifier.size(36.dp))
            }
          }
        }
        Text(
          text = "Saved sticker",
          style = MaterialTheme.typography.titleMedium,
        )
        Surface(
          onClick = {
            selectedSticker = null
            onStickerPicked(activeSticker)
          },
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("sticker_sheet_send"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.Send,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "Send sticker",
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
        if (onDeleteSticker != null) {
          Surface(
            onClick = {
              selectedSticker = null
              onDeleteSticker(activeSticker)
            },
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("sticker_sheet_remove"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
              )
              Text(
                text = "Remove from stickers",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        }
      }
    }
  }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 1.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilterChip(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          leadingIcon = { Icon(Icons.Rounded.Mood, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text("Emoji") },
          modifier = Modifier.testTag("panel_tab_emoji"),
        )
        FilterChip(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          leadingIcon = { Icon(Icons.Rounded.StickyNote2, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text("Stickers (${stickers.size})") },
          modifier = Modifier.testTag("panel_tab_stickers"),
        )
        Spacer(modifier = Modifier.weight(1f))
        if (selectedTab == 1) {
          TextButton(
            onClick = onAddStickerClick,
            modifier = Modifier.testTag("add_sticker_webp_button"),
          ) {
            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(".webp")
          }
        }
      }

      if (selectedTab == 0) {
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 48.dp),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
        ) {
          items(emojiPalette) { emoji ->
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onEmojiPicked(emoji) },
            ) {
              Text(text = emoji, fontSize = 23.sp)
            }
          }
        }
      } else {
        if (stickers.isEmpty()) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .fillMaxWidth()
              .height(220.dp)
              .padding(horizontal = 24.dp),
          ) {
            Text(
              text = "Long-press any static or animated sticker in chat and tap Save sticker, or tap .webp above to add files manually.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        } else {
          LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 76.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(220.dp),
          ) {
            items(stickers, key = { it.id }) { sticker ->
              val fullUrl = resolveUrl(sticker.url)
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                modifier = Modifier
                  .aspectRatio(1f)
                  .clip(RoundedCornerShape(12.dp))
                  .combinedClickable(
                    onClick = { onStickerPicked(sticker) },
                    onLongClick = { selectedSticker = sticker },
                  )
                  .testTag("sticker_item_${sticker.id}"),
              ) {
                var failed by remember(fullUrl) { mutableStateOf(false) }
                if (!fullUrl.isNullOrBlank() && !failed) {
                  AsyncImage(
                    model = fullUrl,
                    contentDescription = "Sticker",
                    contentScale = ContentScale.Fit,
                    onError = { failed = true },
                    modifier = Modifier.padding(6.dp),
                  )
                } else {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Rounded.BrokenImage,
                      contentDescription = "Sticker unavailable",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(24.dp),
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
