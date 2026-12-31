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
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EmojiStickerPanel(
  stickers: List<WaSticker>,
  resolveUrl: (String?) -> String?,
  onEmojiPicked: (String) -> Unit,
  onStickerPicked: (WaSticker) -> Unit,
  onAddStickerClick: () -> Unit,
  onSyncStickers: (() -> Unit)? = null,
  onDeleteSticker: ((WaSticker) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  var stickerToDelete by remember { mutableStateOf<WaSticker?>(null) }

  val pending = stickerToDelete
  if (pending != null && onDeleteSticker != null) {
    AlertDialog(
      onDismissRequest = { stickerToDelete = null },
      title = { Text("Remove sticker") },
      text = { Text("Remove this saved sticker from your phone collection?") },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteSticker(pending)
            stickerToDelete = null
          },
        ) {
          Text("Remove", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { stickerToDelete = null }) {
          Text("Cancel")
        }
      },
    )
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
          if (onSyncStickers != null) {
            IconButton(
              onClick = onSyncStickers,
              modifier = Modifier.testTag("sync_stickers_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Sync,
                contentDescription = "Sync stickers",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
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
              text = "Star a sticker message in WhatsApp or ChitChat and tap Sync, long-press any sticker in chat and tap Save sticker, or tap .webp above to add files.",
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
                    onLongClick = { if (onDeleteSticker != null) stickerToDelete = sticker },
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
