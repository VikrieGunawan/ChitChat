package com.example.bridge

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PickedMediaPayload(
  val base64: String,
  val mimeType: String,
  val fileName: String,
  val mediaType: String,
)

object MediaIoHelper {
  private const val MAX_MEDIA_BYTES = 18 * 1024 * 1024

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
      PickedMediaPayload(
        base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
        mimeType = mimeType,
        fileName = fileName,
        mediaType = detectedType,
      )
    }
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
