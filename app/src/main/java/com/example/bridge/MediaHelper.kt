package com.example.bridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PickedMediaPayload(
  val base64: String,
  val mimeType: String,
  val fileName: String,
  val mediaType: String,
  val width: Int = 0,
  val height: Int = 0,
  val durationSeconds: Int = 0,
  val thumbnailBase64: String? = null,
)

object MediaIoHelper {
  private const val MAX_MEDIA_BYTES = 18 * 1024 * 1024
  private const val MAX_THUMB_SIDE = 160

  suspend fun readUriPayload(
    context: Context,
    uri: Uri,
    fallbackMediaType: String,
  ): Result<PickedMediaPayload> = withContext(Dispatchers.IO) {
    runCatching {
      val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
      var fileName = "file"
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) fileName = c.getString(idx)?.takeIf { it.isNotBlank() } ?: fileName
        }
      }
      val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
        val out = stream.readBytes()
        if (out.size > MAX_MEDIA_BYTES) {
          throw IllegalStateException("File is too large (max 18 MB).")
        }
        out
      } ?: throw IllegalStateException("Unable to read selected file.")

      val detectedType = when {
        fallbackMediaType == "sticker" || mimeType.contains("webp", ignoreCase = true) -> "sticker"
        mimeType.startsWith("image/", ignoreCase = true) -> "image"
        mimeType.startsWith("video/", ignoreCase = true) -> "video"
        mimeType.startsWith("audio/", ignoreCase = true) -> "audio"
        else -> fallbackMediaType
      }
      var width = 0
      var height = 0
      var durationSec = 0
      var thumbB64: String? = null

      if (detectedType == "image") {
        val meta = extractImageMeta(bytes)
        width = meta.first
        height = meta.second
        thumbB64 = meta.third
      } else if (detectedType == "video") {
        val meta = extractVideoMeta(context, uri)
        width = meta.width
        height = meta.height
        durationSec = meta.durationSeconds
        thumbB64 = meta.thumbnailBase64
      }

      PickedMediaPayload(
        base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
        mimeType = mimeType,
        fileName = fileName,
        mediaType = detectedType,
        width = width,
        height = height,
        durationSeconds = durationSec,
        thumbnailBase64 = thumbB64,
      )
    }
  }

  private data class VideoMeta(
    val width: Int = 0,
    val height: Int = 0,
    val durationSeconds: Int = 0,
    val thumbnailBase64: String? = null,
  )

  private fun extractImageMeta(bytes: ByteArray): Triple<Int, Int, String?> {
    return runCatching {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
      var rawW = bounds.outWidth
      var rawH = bounds.outHeight
      val rotation = runCatching {
        val exif = ExifInterface(ByteArrayInputStream(bytes))
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
          ExifInterface.ORIENTATION_ROTATE_90 -> 90
          ExifInterface.ORIENTATION_ROTATE_180 -> 180
          ExifInterface.ORIENTATION_ROTATE_270 -> 270
          else -> 0
        }
      }.getOrDefault(0)
      if (rotation == 90 || rotation == 270) {
        val tmp = rawW
        rawW = rawH
        rawH = tmp
      }
      var sample = 1
      val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
      while (maxSide / sample > MAX_THUMB_SIDE * 2) sample *= 2
      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
      val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
      val thumbB64 = decoded?.let { bmp ->
        val rotated = if (rotation != 0) {
          val m = Matrix().apply { postRotate(rotation.toFloat()) }
          Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also {
            if (it != bmp) bmp.recycle()
          }
        } else {
          bmp
        }
        encodeThumbnail(rotated)
      }
      Triple(rawW.coerceAtLeast(0), rawH.coerceAtLeast(0), thumbB64)
    }.getOrDefault(Triple(0, 0, null))
  }

  private fun extractVideoMeta(context: Context, uri: Uri): VideoMeta {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(context, uri)
      var rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
      var rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
      val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
      if (rot == 90 || rot == 270) {
        val tmp = rawW
        rawW = rawH
        rawH = tmp
      }
      val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      val durSec = (durMs / 1000L).toInt().coerceAtLeast(0)
      val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        ?: retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
      val thumbB64 = frame?.let { encodeThumbnail(it) }
      if (rawW == 0 && frame != null && !frame.isRecycled) {
        rawW = frame.width
        rawH = frame.height
      }
      VideoMeta(
        width = rawW.coerceAtLeast(0),
        height = rawH.coerceAtLeast(0),
        durationSeconds = durSec,
        thumbnailBase64 = thumbB64,
      )
    } catch (_: Exception) {
      VideoMeta()
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun encodeThumbnail(bitmap: Bitmap): String? {
    return runCatching {
      val maxDim = maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)
      val scale = (MAX_THUMB_SIDE.toFloat() / maxDim.toFloat()).coerceAtMost(1f)
      val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
      val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
      val scaled = if (targetW != bitmap.width || targetH != bitmap.height) {
        Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
      } else {
        bitmap
      }
      val out = ByteArrayOutputStream()
      scaled.compress(Bitmap.CompressFormat.JPEG, 76, out)
      if (scaled != bitmap) scaled.recycle()
      bitmap.recycle()
      Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
  }

  fun encodeFileBase64(file: File): String {
    return Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
  }
}

class VoiceNoteRecorder(private val context: Context) {
  private var recorder: MediaRecorder? = null
  private var outputFile: File? = null
  private var currentMimeType: String = "audio/ogg; codecs=opus"
  private var startedAt: Long = 0L

  fun start(): Boolean {
    stopAndDiscard()
    return tryStart(useOpus = true, sampleRate = 16_000, bitRate = 24_000) ||
      tryStart(useOpus = true, sampleRate = 48_000, bitRate = 32_000) ||
      tryStart(useOpus = false, sampleRate = 16_000, bitRate = 48_000)
  }

  private fun tryStart(useOpus: Boolean, sampleRate: Int, bitRate: Int): Boolean {
    val ext = if (useOpus) "ogg" else "m4a"
    val mime = if (useOpus) "audio/ogg; codecs=opus" else "audio/mp4"
    val file = File(context.cacheDir, "vn_${System.currentTimeMillis()}.$ext")
    return try {
      val instance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
      } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
      }
      instance.setAudioSource(MediaRecorder.AudioSource.MIC)
      instance.setAudioChannels(1)
      if (useOpus) {
        instance.setOutputFormat(MediaRecorder.OutputFormat.OGG)
        instance.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
        instance.setAudioEncodingBitRate(bitRate)
        instance.setAudioSamplingRate(sampleRate)
      } else {
        instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        instance.setAudioEncodingBitRate(bitRate)
        instance.setAudioSamplingRate(sampleRate)
      }
      instance.setOutputFile(file.absolutePath)
      instance.prepare()
      instance.start()
      recorder = instance
      outputFile = file
      currentMimeType = mime
      startedAt = System.currentTimeMillis()
      true
    } catch (_: Exception) {
      stopAndDiscard()
      try {
        file.delete()
      } catch (_: Exception) {
      }
      false
    }
  }

  fun stopAndGetFile(): Triple<File, Int, String>? {
    val file = outputFile ?: return null
    val mime = currentMimeType
    val elapsedSec = ((System.currentTimeMillis() - startedAt) / 1000L).toInt().coerceAtLeast(1)
    return try {
      recorder?.stop()
      recorder?.release()
      recorder = null
      outputFile = null
      if (file.exists() && file.length() > 256) Triple(file, elapsedSec, mime) else null
    } catch (_: Exception) {
      stopAndDiscard()
      null
    }
  }

  fun stopAndDiscard() {
    try {
      recorder?.stop()
    } catch (_: Exception) {
    }
    try {
      recorder?.release()
    } catch (_: Exception) {
    }
    recorder = null
    try {
      outputFile?.delete()
    } catch (_: Exception) {
    }
    outputFile = null
  }
}

class InlineAudioPlayer {
  private var player: MediaPlayer? = null
  private var prepared = false
  private var paused = false
  var activeUrl: String? = null
    private set

  fun toggle(url: String, onFinished: () -> Unit): Boolean {
    if (activeUrl == url && player != null && !paused) {
      stop()
      return false
    }
    stop()
    return try {
      val mp = MediaPlayer()
      prepared = false
      paused = false
      mp.setDataSource(url)
      mp.setOnPreparedListener {
        prepared = true
        if (!paused) {
          try {
            it.start()
          } catch (_: Exception) {
          }
        }
      }
      mp.setOnCompletionListener {
        stop()
        onFinished()
      }
      mp.setOnErrorListener { _, _, _ ->
        stop()
        onFinished()
        true
      }
      mp.prepareAsync()
      player = mp
      activeUrl = url
      true
    } catch (_: Exception) {
      stop()
      false
    }
  }

  fun setPaused(shouldPause: Boolean) {
    if (paused == shouldPause) return
    paused = shouldPause
    val mp = player ?: return
    if (!prepared) return
    try {
      if (shouldPause) {
        if (mp.isPlaying) mp.pause()
      } else {
        if (!mp.isPlaying) mp.start()
      }
    } catch (_: Exception) {
    }
  }

  fun stop() {
    prepared = false
    paused = false
    try {
      player?.stop()
    } catch (_: Exception) {
    }
    try {
      player?.release()
    } catch (_: Exception) {
    }
    player = null
    activeUrl = null
  }
}
