package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.bridge.BridgeConfig
import com.example.bridge.BridgeConnectionState
import com.example.bridge.BridgeSessionStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkedDeviceScreen(
  bridgeConfig: BridgeConfig,
  bridgeStatus: BridgeSessionStatus,
  isBusy: Boolean,
  onBack: () -> Unit,
  onSaveBridgeConfig: (String, String) -> Unit,
  onStartQrPairing: () -> Unit,
  onRequestPairingCode: (String) -> Unit,
  onSyncNow: () -> Unit,
  onUnlink: () -> Unit,
) {
  val context = LocalContext.current
  var serverUrl by remember { mutableStateOf(bridgeConfig.serverUrl) }
  var apiToken by remember { mutableStateOf(bridgeConfig.apiToken) }
  var showToken by remember { mutableStateOf(false) }
  var pairingMethod by remember { mutableStateOf("qr") }
  var phoneInput by remember { mutableStateOf("") }

  LaunchedEffect(bridgeConfig.serverUrl, bridgeConfig.apiToken) {
    if (serverUrl.isEmpty() && bridgeConfig.serverUrl.isNotEmpty()) serverUrl = bridgeConfig.serverUrl
    if (apiToken.isEmpty() && bridgeConfig.apiToken.isNotEmpty()) apiToken = bridgeConfig.apiToken
  }

  val qrBitmap = remember(bridgeStatus.qrDataUrl) {
    decodeQrDataUrl(bridgeStatus.qrDataUrl)
  }

  val statusColor = when (bridgeStatus.state) {
    BridgeConnectionState.CONNECTED -> Color(0xFF2E7D32)
    BridgeConnectionState.QR, BridgeConnectionState.PAIRING_CODE, BridgeConnectionState.CONNECTING ->
      MaterialTheme.colorScheme.primary
    BridgeConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.error
  }

  val statusLabel = when (bridgeStatus.state) {
    BridgeConnectionState.CONNECTED -> stringResource(R.string.bridge_state_connected)
    BridgeConnectionState.CONNECTING -> stringResource(R.string.bridge_state_connecting)
    BridgeConnectionState.QR -> stringResource(R.string.bridge_state_qr)
    BridgeConnectionState.PAIRING_CODE -> stringResource(R.string.bridge_state_code)
    BridgeConnectionState.DISCONNECTED -> stringResource(R.string.bridge_state_disconnected)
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
            modifier = Modifier.testTag("linked_device_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        title = { Text(stringResource(R.string.linked_device_title)) },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .navigationBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.Devices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                  )
                }
              }
              Spacer(modifier = Modifier.width(12.dp))
              Column {
                Text(
                  text = bridgeStatus.user?.name?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.linked_device_subtitle),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Box(
                    modifier = Modifier
                      .size(8.dp)
                      .clip(CircleShape)
                      .background(statusColor),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                  )
                }
              }
            }
            if (isBusy) {
              CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
          }

          if (bridgeStatus.user != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "+${bridgeStatus.user.phone}",
              style = MaterialTheme.typography.bodyMedium,
              fontFamily = FontFamily.Monospace,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MiniStatChip("Chats", bridgeStatus.chatsCount)
              MiniStatChip("Status", bridgeStatus.statusesCount)
              MiniStatChip("Channels", bridgeStatus.channelsCount)
              MiniStatChip("Calls", bridgeStatus.callsCount)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = onSyncNow,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .weight(1f)
                  .testTag("bridge_sync_now_button"),
              ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_sync_now))
              }
              OutlinedButton(
                onClick = onUnlink,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .weight(1f)
                  .testTag("bridge_unlink_button"),
              ) {
                Icon(
                  Icons.Rounded.LinkOff,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_unlink), color = MaterialTheme.colorScheme.error)
              }
            }
          }

          if (bridgeStatus.lastError.isNotBlank() && bridgeStatus.state != BridgeConnectionState.CONNECTED) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = bridgeStatus.lastError,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Text(
            text = stringResource(R.string.bridge_server_section),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.height(10.dp))
          OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            label = { Text(stringResource(R.string.bridge_server_url_label)) },
            placeholder = { Text("https://your-bridge.example.com") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("bridge_url_input"),
          )
          Spacer(modifier = Modifier.height(10.dp))
          OutlinedTextField(
            value = apiToken,
            onValueChange = { apiToken = it },
            label = { Text(stringResource(R.string.bridge_api_token_label)) },
            singleLine = true,
            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
              IconButton(onClick = { showToken = !showToken }) {
                Icon(
                  imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("bridge_token_input"),
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.bridge_https_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(12.dp))
          Button(
            onClick = { onSaveBridgeConfig(serverUrl, apiToken) },
            enabled = !isBusy && serverUrl.isNotBlank(),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("bridge_save_connect_button"),
          ) {
            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.bridge_save_connect))
          }
        }
      }

      AnimatedVisibility(visible = bridgeConfig.isConfigured && bridgeStatus.state != BridgeConnectionState.CONNECTED) {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(18.dp)) {
            Text(
              text = stringResource(R.string.bridge_pair_section),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = pairingMethod == "qr",
                onClick = { pairingMethod = "qr" },
                leadingIcon = { Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text(stringResource(R.string.bridge_pair_qr_tab)) },
                modifier = Modifier.testTag("pair_tab_qr"),
              )
              FilterChip(
                selected = pairingMethod == "code",
                onClick = { pairingMethod = "code" },
                leadingIcon = { Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text(stringResource(R.string.bridge_pair_code_tab)) },
                modifier = Modifier.testTag("pair_tab_code"),
              )
            }
            Spacer(modifier = Modifier.height(14.dp))
            if (pairingMethod == "qr") {
              if (qrBitmap != null) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    tonalElevation = 2.dp,
                  ) {
                    Image(
                      bitmap = qrBitmap.asImageBitmap(),
                      contentDescription = "WhatsApp QR Code",
                      contentScale = ContentScale.Fit,
                      modifier = Modifier
                        .size(220.dp)
                        .padding(12.dp),
                    )
                  }
                }
                Text(
                  text = stringResource(R.string.bridge_qr_instruction),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
              Spacer(modifier = Modifier.height(10.dp))
              Button(
                onClick = onStartQrPairing,
                enabled = !isBusy,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("generate_qr_button"),
              ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(if (qrBitmap != null) R.string.bridge_refresh_qr else R.string.bridge_generate_qr))
              }
            } else {
              OutlinedTextField(
                value = phoneInput,
                onValueChange = { phoneInput = it },
                label = { Text(stringResource(R.string.bridge_phone_label)) },
                placeholder = { Text("6281234567890") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("pair_phone_input"),
              )
              Spacer(modifier = Modifier.height(10.dp))
              Button(
                onClick = { onRequestPairingCode(phoneInput) },
                enabled = !isBusy && phoneInput.count { it.isDigit() } >= 8,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("request_pairing_code_button"),
              ) {
                Text(stringResource(R.string.bridge_get_code))
              }
              if (bridgeStatus.pairingCode.isNotBlank()) {
                val formatted = bridgeStatus.pairingCode.chunked(4).joinToString("-")
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = MaterialTheme.colorScheme.primaryContainer,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = formatted,
                      fontSize = 24.sp,
                      fontFamily = FontFamily.Monospace,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    IconButton(
                      onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Pairing Code", bridgeStatus.pairingCode))
                      },
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.action_copy),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                      )
                    }
                  }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text = stringResource(R.string.bridge_code_instruction),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = stringResource(R.string.bridge_guide_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          GuideLine("1", stringResource(R.string.bridge_guide_step_1))
          GuideLine("2", stringResource(R.string.bridge_guide_step_2))
          GuideLine("3", stringResource(R.string.bridge_guide_step_3))
        }
      }
    }
  }
}

@Composable
private fun MiniStatChip(label: String, count: Int) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
  ) {
    Text(
      text = "$label: $count",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun GuideLine(number: String, text: String) {
  Row(verticalAlignment = Alignment.Top) {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.secondaryContainer,
      modifier = Modifier.size(22.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Text(
          text = number,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
      }
    }
    Spacer(modifier = Modifier.width(10.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

private fun decodeQrDataUrl(dataUrl: String): android.graphics.Bitmap? {
  if (dataUrl.isBlank()) return null
  return try {
    val base64Part = dataUrl.substringAfter("base64,", "")
    if (base64Part.isBlank()) return null
    val bytes = Base64.decode(base64Part, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
  } catch (_: Exception) {
    null
  }
}
