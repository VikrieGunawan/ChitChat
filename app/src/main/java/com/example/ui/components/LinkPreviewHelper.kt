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

data class DetectedLinkMatch(
  val range: IntRange,
  val link: DetectedLink,
)

private val UrlPattern = Regex(
  pattern = """(https?://[^\s<>"]+|www\.[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+(?:[/?#][^\s<>"]*)?|(?:youtu\.be|youtube\.com|m\.youtube\.com|music\.youtube\.com|tiktok\.com|vm\.tiktok\.com|vt\.tiktok\.com|instagram\.com|x\.com|twitter\.com|facebook\.com|fb\.watch|threads\.net|github\.com|open\.spotify\.com|soundcloud\.com|reddit\.com|redd\.it|vimeo\.com|dailymotion\.com|dai\.ly|whatsapp\.com/channel|wa\.me|api\.whatsapp\.com/send)(?:/[^\s<>"]*)?(?:\?[^\s<>"]*)?|tel:\+?\d+)""",
  option = RegexOption.IGNORE_CASE,
)
private val WaChannelRegex = Regex("""whatsapp\.com/channel/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
private val WaMeRegex = Regex("""wa\.me/(\d+)""", RegexOption.IGNORE_CASE)
private val WaApiPhoneRegex = Regex("""api\.whatsapp\.com/send\?[^#\s]*phone=(\+?\d+)""", RegexOption.IGNORE_CASE)
private val TelRegex = Regex("""^tel:(\+?\d+)$""", RegexOption.IGNORE_CASE)
private val YouTubeIdRegex = Regex("""^[A-Za-z0-9_-]{11}$""")

private fun buildDetectedLink(raw: String): DetectedLink {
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

fun findAllLinkMatches(text: String): List<DetectedLinkMatch> {
  if (text.isBlank()) return emptyList()
  val results = mutableListOf<DetectedLinkMatch>()
  for (match in UrlPattern.findAll(text)) {
    val start = match.range.first
    if (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '@')) {
      continue
    }
    val raw = match.value.trimEnd('.', ',', '!', '?', ';', ':', ')', '"', '\'', ']')
    if (raw.isBlank()) continue
    val endInclusive = start + raw.length - 1
    if (endInclusive < start) continue
    results.add(DetectedLinkMatch(range = start..endInclusive, link = buildDetectedLink(raw)))
  }
  return results
}

fun extractSupportedLink(text: String): DetectedLink? {
  return findAllLinkMatches(text).firstOrNull {
    !it.link.url.contains("chat.whatsapp.com/", ignoreCase = true)
  }?.link
}

fun extractYouTubeVideoId(url: String): String? {
  return try {
    val uri = Uri.parse(url)
    val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("music.") ?: return null
    if (host == "youtu.be") {
      val seg = uri.pathSegments.firstOrNull().orEmpty()
      return seg.takeIf { YouTubeIdRegex.matches(it) }
    }
    if (host == "youtube.com" || host == "youtube-nocookie.com") {
      val v = uri.getQueryParameter("v").orEmpty()
      if (YouTubeIdRegex.matches(v)) return v
      val segs = uri.pathSegments
      if (segs.size >= 2 && segs[0] in listOf("shorts", "embed", "live", "v")) {
        return segs[1].takeIf { YouTubeIdRegex.matches(it) }
      }
    }
    null
  } catch (_: Exception) {
    null
  }
}

fun isVideoPlatformUrl(url: String): Boolean {
  if (extractYouTubeVideoId(url) != null) return true
  val host = extractLinkHost(url).lowercase()
  return host.contains("tiktok.com") || host.contains("vimeo.com") || host.contains("dailymotion.com") || host == "dai.ly"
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
