package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LooksOne
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.R

enum class DetectedLinkKind {
  WEB,
  CONTACT,
  CHANNEL,
}

data class DetectedLink(
  val url: String,
  val kind: DetectedLinkKind,
  val contactPhone: String? = null,
  val channelCode: String? = null,
)

private val UrlPattern = Regex(
  pattern = """(https?://[^\s<>"]+|(?:www\.)?whatsapp\.com/channel/[A-Za-z0-9_-]+|wa\.me/\d+|api\.whatsapp\.com/send\?[^\s<>"]+|tel:\+?\d+)""",
  option = RegexOption.IGNORE_CASE,
)
private val WaChannelRegex = Regex("""whatsapp\.com/channel/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
private val WaMeRegex = Regex("""wa\.me/(\d+)""", RegexOption.IGNORE_CASE)
private val WaApiPhoneRegex = Regex("""api\.whatsapp\.com/send\?[^#\s]*phone=(\+?\d+)""", RegexOption.IGNORE_CASE)
private val TelRegex = Regex("""^tel:(\+?\d+)$""", RegexOption.IGNORE_CASE)

fun extractSupportedLink(text: String): DetectedLink? {
  if (text.isBlank()) return null
  for (match in UrlPattern.findAll(text)) {
    val raw = match.value.trimEnd('.', ',', '!', '?', ';', ':', ')', '"', '\'', ']')
    if (raw.contains("chat.whatsapp.com/", ignoreCase = true)) continue
    val normalized = when {
      raw.startsWith("http://", ignoreCase = true) ||
        raw.startsWith("https://", ignoreCase = true) ||
        raw.startsWith("tel:", ignoreCase = true) -> raw
      else -> "https://$raw"
    }
    WaChannelRegex.find(normalized)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { code ->
      return DetectedLink(url = normalized, kind = DetectedLinkKind.CHANNEL, channelCode = code)
    }
    WaMeRegex.find(normalized)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { digits ->
      return DetectedLink(url = normalized, kind = DetectedLinkKind.CONTACT, contactPhone = digits)
    }
    WaApiPhoneRegex.find(normalized)?.groupValues?.getOrNull(1)?.filter { it.isDigit() }?.takeIf { it.isNotBlank() }?.let { digits ->
      return DetectedLink(url = normalized, kind = DetectedLinkKind.CONTACT, contactPhone = digits)
    }
    TelRegex.find(normalized)?.groupValues?.getOrNull(1)?.filter { it.isDigit() }?.takeIf { it.isNotBlank() }?.let { digits ->
      return DetectedLink(url = normalized, kind = DetectedLinkKind.CONTACT, contactPhone = digits)
    }
    return DetectedLink(url = normalized, kind = DetectedLinkKind.WEB)
  }
  return null
}

fun extractLinkHost(url: String): String {
  return try {
    Uri.parse(url).host?.removePrefix("www.").orEmpty().ifBlank { url }
  } catch (_: Exception) {
    url
  }
}

fun formatFollowerCount(count: Long): String {
  return when {
    count >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(java.util.Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
  }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
