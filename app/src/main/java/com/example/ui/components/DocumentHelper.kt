package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class DocumentVisualStyle(
  val badgeLabel: String,
  val icon: ImageVector,
  val accentColor: Color,
  val containerColor: Color,
)

object DocumentHelper {

  fun styleFor(fileName: String?, mimeType: String?): DocumentVisualStyle {
    val ext = fileName.orEmpty().substringAfterLast('.', "").lowercase()
    val mime = mimeType.orEmpty().lowercase()
    return when {
      ext == "pdf" || mime == "application/pdf" -> DocumentVisualStyle(
        badgeLabel = "PDF",
        icon = Icons.Rounded.PictureAsPdf,
        accentColor = Color(0xFFD32F2F),
        containerColor = Color(0xFFFFEBEE),
      )
      ext in setOf("doc", "docx", "rtf", "odt") || mime.contains("word") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "DOC" },
        icon = Icons.Rounded.Description,
        accentColor = Color(0xFF1565C0),
        containerColor = Color(0xFFE3F2FD),
      )
      ext in setOf("xls", "xlsx", "csv", "ods") || mime.contains("sheet") || mime.contains("excel") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "XLS" },
        icon = Icons.Rounded.TableChart,
        accentColor = Color(0xFF2E7D32),
        containerColor = Color(0xFFE8F5E9),
      )
      ext in setOf("ppt", "pptx", "odp") || mime.contains("presentation") || mime.contains("powerpoint") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "PPT" },
        icon = Icons.Rounded.Slideshow,
        accentColor = Color(0xFFE65100),
        containerColor = Color(0xFFFFF3E0),
      )
      ext in setOf("zip", "rar", "7z", "tar", "gz") || mime.contains("zip") || mime.contains("compressed") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "ZIP" },
        icon = Icons.Rounded.FolderZip,
        accentColor = Color(0xFF6A1B9A),
        containerColor = Color(0xFFF3E5F5),
      )
      ext == "apk" || mime == "application/vnd.android.package-archive" -> DocumentVisualStyle(
        badgeLabel = "APK",
        icon = Icons.Rounded.Android,
        accentColor = Color(0xFF00796B),
        containerColor = Color(0xFFE0F2F1),
      )
      ext in setOf("txt", "md", "log", "json", "xml", "kt", "js", "py", "html", "css") || mime.startsWith("text/") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "TXT" },
        icon = Icons.Rounded.Code,
        accentColor = Color(0xFF455A64),
        containerColor = Color(0xFFECEFF1),
      )
      mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "ogg", "wav", "flac") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "AUDIO" },
        icon = Icons.Rounded.AudioFile,
        accentColor = Color(0xFFAD1457),
        containerColor = Color(0xFFFCE4EC),
      )
      mime.startsWith("video/") || ext in setOf("mp4", "mkv", "mov", "webm") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "VIDEO" },
        icon = Icons.Rounded.VideoFile,
        accentColor = Color(0xFF283593),
        containerColor = Color(0xFFE8EAF6),
      )
      mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif") -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().ifBlank { "IMG" },
        icon = Icons.Rounded.Image,
        accentColor = Color(0xFF00838F),
        containerColor = Color(0xFFE0F7FA),
      )
      else -> DocumentVisualStyle(
        badgeLabel = ext.uppercase().take(5).ifBlank { "FILE" },
        icon = Icons.Rounded.InsertDriveFile,
        accentColor = Color(0xFF546E7A),
        containerColor = Color(0xFFECEFF1),
      )
    }
  }

  fun isPdf(fileName: String?, mimeType: String?): Boolean {
    val ext = fileName.orEmpty().substringAfterLast('.', "").lowercase()
    val mime = mimeType.orEmpty().lowercase()
    return ext == "pdf" || mime == "application/pdf"
  }

  private fun cacheFileFor(context: Context, id: String, fileName: String?): File {
    val dir = File(context.cacheDir, "docs").apply { mkdirs() }
    val safeName = fileName.orEmpty()
      .replace(Regex("[^a-zA-Z0-9._-]"), "_")
      .trim('_')
      .ifBlank { "document" }
    val hash = MessageDigest.getInstance("SHA-256")
      .digest(id.toByteArray())
      .take(6)
      .joinToString("") { "%02x".format(it) }
    return File(dir, "${hash}_$safeName")
  }

  suspend fun ensureLocalDocument(
    context: Context,
    messageId: String,
    url: String,
    fileName: String?,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val target = cacheFileFor(context, messageId, fileName)
      if (target.exists() && target.length() > 0L) {
        return@runCatching target
      }
      val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        instanceFollowRedirects = true
      }
      try {
        val code = conn.responseCode
        if (code !in 200..299) {
          throw IllegalStateException("Download failed ($code)")
        }
        val tmp = File(target.parentFile, "${target.name}.part")
        conn.inputStream.use { input ->
          tmp.outputStream().use { output ->
            input.copyTo(output)
          }
        }
        if (tmp.length() <= 0L) {
          tmp.delete()
          throw IllegalStateException("Downloaded file is empty")
        }
        tmp.renameTo(target)
        target
      } finally {
        conn.disconnect()
      }
    }
  }

  suspend fun renderPdfFirstPage(
    context: Context,
    messageId: String,
    url: String,
    fileName: String?,
    maxWidthPx: Int = 560,
  ): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
      val file = ensureLocalDocument(context, messageId, url, fileName).getOrNull() ?: return@runCatching null
      val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
      pfd.use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
          if (renderer.pageCount <= 0) return@runCatching null
          renderer.openPage(0).use { page ->
            val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
            val width = maxWidthPx.coerceAtMost(720)
            val height = (width * ratio).toInt().coerceIn(220, 640)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
          }
        }
      }
    }.getOrNull()
  }

  fun openFile(context: Context, file: File, mimeType: String?): Boolean {
    val authority = "${context.packageName}.fileprovider"
    val uri = runCatching { FileProvider.getUriForFile(context, authority, file) }.getOrNull() ?: return false
    val resolvedMime = mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
      ?: guessMimeFromFileName(file.name)
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, resolvedMime)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  private fun guessMimeFromFileName(name: String): String {
    return when (name.substringAfterLast('.', "").lowercase()) {
      "pdf" -> "application/pdf"
      "doc" -> "application/msword"
      "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
      "xls" -> "application/vnd.ms-excel"
      "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
      "ppt" -> "application/vnd.ms-powerpoint"
      "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
      "zip" -> "application/zip"
      "rar" -> "application/vnd.rar"
      "txt", "md", "log" -> "text/plain"
      "json" -> "application/json"
      "csv" -> "text/csv"
      "apk" -> "application/vnd.android.package-archive"
      "mp3" -> "audio/mpeg"
      "m4a" -> "audio/mp4"
      "ogg" -> "audio/ogg"
      "wav" -> "audio/wav"
      "mp4" -> "video/mp4"
      "png" -> "image/png"
      "jpg", "jpeg" -> "image/jpeg"
      "webp" -> "image/webp"
      else -> "*/*"
    }
  }
}
