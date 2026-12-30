package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.BridgeConnectionState
import com.example.bridge.WaCallLog
import com.example.data.CallFilter
import com.example.ui.components.EmptyStateView
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatMillisRelativeTime

@Composable
fun CallsScreen(
  calls: List<WaCallLog>,
  callFilter: CallFilter,
  bridgeState: BridgeConnectionState,
  onFilterChange: (CallFilter) -> Unit,
  onOpenChat: (WaCallLog) -> Unit,
  onOpenLinkedDevice: () -> Unit,
  resolveMediaUrl: (String?) -> String? = { it },
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = callFilter == CallFilter.ALL,
        onClick = { onFilterChange(CallFilter.ALL) },
        label = { Text(stringResource(R.string.filter_all)) },
        modifier = Modifier.testTag("call_filter_all"),
      )
      FilterChip(
        selected = callFilter == CallFilter.MISSED,
        onClick = { onFilterChange(CallFilter.MISSED) },
        label = { Text(stringResource(R.string.filter_missed)) },
        modifier = Modifier.testTag("call_filter_missed"),
      )
    }

    if (bridgeState != BridgeConnectionState.CONNECTED && calls.isEmpty()) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        EmptyStateView(
          icon = Icons.Rounded.Devices,
          title = stringResource(R.string.bridge_not_linked_title),
          body = stringResource(R.string.calls_not_linked_body),
        )
        Button(
          onClick = onOpenLinkedDevice,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.testTag("calls_link_device_button"),
        ) {
          Text(stringResource(R.string.action_link_device))
        }
      }
    } else if (calls.isEmpty()) {
      EmptyStateView(
        icon = Icons.Rounded.Call,
        title = stringResource(R.string.empty_calls_title),
        body = stringResource(R.string.empty_calls_body),
      )
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(items = calls, key = { it.id }) { call ->
          val isMissed = call.status.equals("missed", ignoreCase = true) ||
            call.status.equals("reject", ignoreCase = true)
          val isOutgoing = call.direction.equals("outgoing", ignoreCase = true)
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(20.dp))
              .clickable(enabled = call.jid.isNotBlank()) { onOpenChat(call) }
              .testTag("call_row_${call.id}"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              UserAvatar(
                name = call.name,
                photoUrl = resolveMediaUrl(call.avatarUrl),
                size = 48.dp,
                cornerRadius = 18.dp,
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = call.name,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Medium,
                  color = if (isMissed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = when {
                      isMissed -> Icons.AutoMirrored.Rounded.CallMissed
                      isOutgoing -> Icons.AutoMirrored.Rounded.CallMade
                      else -> Icons.AutoMirrored.Rounded.CallReceived
                    },
                    contentDescription = null,
                    tint = if (isMissed) MaterialTheme.colorScheme.error else Color(0xFF2E7D32),
                    modifier = Modifier.size(15.dp),
                  )
                  Text(
                    text = buildString {
                      append(
                        when {
                          isMissed -> "Missed"
                          isOutgoing -> "Outgoing"
                          else -> "Incoming"
                        }
                      )
                      val ts = formatMillisRelativeTime(call.timestamp)
                      if (ts.isNotBlank()) append(" · $ts")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Icon(
                imageVector = if (call.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}
