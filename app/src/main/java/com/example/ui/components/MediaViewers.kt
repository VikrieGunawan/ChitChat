package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.util.Log
import android.util.LruCache
import android.view.Surface as AndroidSurface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import com.example.R
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private val videoHttpClient: OkHttpClient by lazy {
  OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()
}

private const val VIDEO_TAG = "ChitChatVideo"
private val videoThumbCache = LruCache<String, Bitmap>(48)

suspend fun getCachedVideoThumbnail(context: Context, url: String): Bitmap? = withContext(Dispatchers.IO) {
  val cleanKey = url.substringBefore("&r=").substringBefore("?r=")
  videoThumbCache.get(cleanKey)?.let { if (!it.isRecycled) return@withContext it }
  val cachedFile = runCatching {
    val dir = File(context.cacheDir, "chitchat_videos")
    val hash = MessageDigest.getInstance("SHA-256")
      .digest(cleanKey.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
      .take(24)
    File(dir, "$hash.mp4").takeIf { it.exists() && it.length() > 1024L }
  }.getOrNull()
  val retriever = MediaMetadataRetriever()
  try {
    if (cachedFile != null) {
      retriever.setDataSource(cachedFile.absolutePath)
    } else {
      retriever.setDataSource(url, hashMapOf("ngrok-skip-browser-warning" to "1"))
    }
    val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
      ?: retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    if (frame != null) {
      val maxDim = maxOf(frame.width, frame.height).coerceAtLeast(1)
      val scaled = if (maxDim > 720) {
        val ratio = 720f / maxDim.toFloat()
        Bitmap.createScaledBitmap(
          frame,
          (frame.width * ratio).toInt().coerceAtLeast(1),
          (frame.height * ratio).toInt().coerceAtLeast(1),
          true,
        ).also { if (it != frame) frame.recycle() }
      } else {
        frame
      }
      videoThumbCache.put(cleanKey, scaled)
      scaled
    } else {
      null
    }
  } catch (_: Exception) {
    null
  } finally {
    runCatching { retriever.release() }
  }
}

@Composable
fun FullscreenImageViewerDialog(
  imageUrl: String,
  contentDescription: String,
  onDismiss: () -> Unit,
) {
  var scale by remember(imageUrl) { mutableFloatStateOf(1f) }
  var offset by remember(imageUrl) { mutableStateOf(Offset.Zero) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black)
        .pointerInput(imageUrl) {
          detectTapGestures(
            onDoubleTap = {
              if (scale > 1.2f) {
                scale = 1f
                offset = Offset.Zero
              } else {
                scale = 2.5f
              }
            },
          )
        }
        .pointerInput(imageUrl) {
          detectTransformGestures { _, pan, zoom, _ ->
            val newScale = (scale * zoom).coerceIn(1f, 5f)
            scale = newScale
            if (newScale <= 1.01f) {
              offset = Offset.Zero
            } else {
              val maxX = (size.width * (newScale - 1f)) / 2f
              val maxY = (size.height * (newScale - 1f)) / 2f
              offset = Offset(
                x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                y = (offset.y + pan.y).coerceIn(-maxY, maxY),
              )
            }
          }
        },
      contentAlignment = Alignment.Center,
    ) {
      SubcomposeAsyncImage(
        model = imageUrl,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        loading = {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
              color = Color.White,
              trackColor = Color.Transparent,
              strokeWidth = 3.dp,
              modifier = Modifier.size(38.dp),
            )
          }
        },
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer(
            scaleX = scale,
            scaleY = scale,
            translationX = offset.x,
            translationY = offset.y,
          ),
      )
      IconButton(
        onClick = onDismiss,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .statusBarsPadding()
          .padding(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(R.string.action_close),
          tint = Color.White,
        )
      }
    }
  }
}

suspend fun downloadVideoToCache(
  context: Context,
  url: String,
  forceRefresh: Boolean = false,
  onProgress: (Float) -> Unit,
): Result<File> = withContext(Dispatchers.IO) {
  runCatching {
    val dir = File(context.cacheDir, "chitchat_videos").apply { mkdirs() }
    val cleanKey = url.substringBefore("&r=").substringBefore("?r=")
    val hash = MessageDigest.getInstance("SHA-256")
      .digest(cleanKey.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
      .take(24)
    val target = File(dir, "$hash.mp4")
    val shouldRefresh = forceRefresh || url.contains("&r=")
    if (!shouldRefresh && target.exists() && target.length() > 1024L) {
      Log.d(VIDEO_TAG, "Using cached video ${target.name} (${target.length()} bytes)")
      onProgress(1f)
      return@runCatching target
    }
    if (shouldRefresh && target.exists()) {
      target.delete()
    }
    val tmp = File(dir, "$hash.tmp")
    val request = Request.Builder()
      .url(url)
      .header("ngrok-skip-browser-warning", "1")
      .build()
    videoHttpClient.newCall(request).execute().use { response ->
      val contentType = response.header("Content-Type").orEmpty().lowercase()
      Log.d(VIDEO_TAG, "HTTP ${response.code} ct=$contentType len=${response.body?.contentLength()} url=${cleanKey.take(100)}")
      if (!response.isSuccessful) {
        val errText = runCatching { response.body?.string()?.take(120) }.getOrNull().orEmpty()
        throw IllegalStateException("HTTP ${response.code}${if (errText.isNotBlank()) ": $errText" else ""}")
      }
      if (contentType.contains("text/html") || contentType.contains("application/json")) {
        throw IllegalStateException("Invalid response type: $contentType")
      }
      val body = response.body ?: throw IllegalStateException("Empty video response")
      val total = body.contentLength()
      body.byteStream().use { input ->
        FileOutputStream(tmp).use { output ->
          val buffer = ByteArray(16 * 1024)
          var copied = 0L
          while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            copied += read
            if (total > 0L) {
              onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
            }
          }
          output.flush()
        }
      }
    }
    if (tmp.length() <= 1024L) {
      tmp.delete()
      throw IllegalStateException("Downloaded video file is empty (${tmp.length()}B)")
    }
    if (target.exists()) target.delete()
    if (!tmp.renameTo(target)) {
      tmp.copyTo(target, overwrite = true)
      tmp.delete()
    }
    Log.d(VIDEO_TAG, "Downloaded video ${target.name} (${target.length()} bytes)")
    onProgress(1f)
    target
  }.onFailure { err ->
    Log.e(VIDEO_TAG, "downloadVideoToCache failed: ${err.message}", err)
  }
}

@Composable
fun CachedVideoTexturePlayer(
  url: String,
  paused: Boolean,
  looping: Boolean = false,
  muted: Boolean = false,
  seekRequest: Pair<Int, Long>? = null,
  onPositionChanged: (Long) -> Unit = {},
  onDownloadProgress: (Float) -> Unit = {},
  onBufferingChanged: (Boolean) -> Unit = {},
  onPrepared: (Long) -> Unit = {},
  onError: (String) -> Unit = {},
  onCompleted: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val currentPaused by rememberUpdatedState(paused)
  val currentMuted by rememberUpdatedState(muted)
  var localFile by remember(url) { mutableStateOf<File?>(null) }
  var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
  var isPrepared by remember(url) { mutableStateOf(false) }
  var surfaceRef by remember(url) { mutableStateOf<AndroidSurface?>(null) }
  var surfaceTextureReady by remember(url) { mutableStateOf<SurfaceTexture?>(null) }
  var textureViewRef by remember(url) { mutableStateOf<TextureView?>(null) }
  var released by remember(url) { mutableStateOf(false) }

  LaunchedEffect(url) {
    onBufferingChanged(true)
    onDownloadProgress(0f)
    val result = downloadVideoToCache(context, url) { p ->
      onDownloadProgress(p)
    }
    result
      .onSuccess { file -> localFile = file }
      .onFailure { err ->
        onBufferingChanged(false)
        onError(err.message ?: "Download failed")
      }
  }

  LaunchedEffect(paused, isPrepared, player) {
    val mp = player ?: return@LaunchedEffect
    if (!isPrepared || released) return@LaunchedEffect
    runCatching {
      if (paused && mp.isPlaying) mp.pause()
      else if (!paused && !mp.isPlaying) mp.start()
    }.onFailure { err ->
      Log.w(VIDEO_TAG, "Playback toggle skipped: ${err.message}")
    }
  }

  LaunchedEffect(muted, isPrepared, player) {
    val mp = player ?: return@LaunchedEffect
    if (!isPrepared || released) return@LaunchedEffect
    val vol = if (muted) 0f else 1f
    runCatching { mp.setVolume(vol, vol) }
  }

  LaunchedEffect(seekRequest?.first, isPrepared, player) {
    val req = seekRequest ?: return@LaunchedEffect
    val mp = player ?: return@LaunchedEffect
    if (!isPrepared || released) return@LaunchedEffect
    runCatching { mp.seekTo(req.second.toInt().coerceAtLeast(0)) }
  }

  LaunchedEffect(isPrepared, player, paused) {
    val mp = player ?: return@LaunchedEffect
    if (!isPrepared || released) return@LaunchedEffect
    while (isPrepared && !released) {
      val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(-1L)
      if (pos >= 0L) onPositionChanged(pos)
      kotlinx.coroutines.delay(if (paused) 400L else 180L)
    }
  }

  LaunchedEffect(localFile, surfaceTextureReady) {
    val file = localFile ?: return@LaunchedEffect
    val st = surfaceTextureReady ?: return@LaunchedEffect
    val tv = textureViewRef ?: return@LaunchedEffect
    if (player != null || released) return@LaunchedEffect
    runCatching {
      val androidSurface = AndroidSurface(st)
      surfaceRef = androidSurface
      val mp = MediaPlayer()
      player = mp
      mp.setAudioAttributes(
        AudioAttributes.Builder()
          .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .build()
      )
      mp.setDataSource(file.absolutePath)
      mp.setSurface(androidSurface)
      mp.isLooping = looping
      mp.setOnVideoSizeChangedListener { _, vw, vh ->
        if (!released && vw > 0 && vh > 0) {
          if (tv.width > 0 && tv.height > 0) {
            applyVideoCenterFit(tv, vw, vh)
          } else {
            tv.post { if (!released) applyVideoCenterFit(tv, vw, vh) }
          }
        }
      }
      mp.setOnPreparedListener { ready ->
        if (released) return@setOnPreparedListener
        isPrepared = true
        onBufferingChanged(false)
        val dur = runCatching { ready.duration.toLong() }.getOrDefault(0L)
        onPrepared(dur)
        val vw = runCatching { ready.videoWidth }.getOrDefault(0)
        val vh = runCatching { ready.videoHeight }.getOrDefault(0)
        if (vw > 0 && vh > 0) {
          if (tv.width > 0 && tv.height > 0) {
            applyVideoCenterFit(tv, vw, vh)
          } else {
            tv.post { if (!released) applyVideoCenterFit(tv, vw, vh) }
          }
        }
        val initialVol = if (currentMuted) 0f else 1f
        runCatching { ready.setVolume(initialVol, initialVol) }
        if (!currentPaused) {
          runCatching { ready.start() }.onFailure { err ->
            Log.e(VIDEO_TAG, "start() failed after prepare: ${err.message}", err)
          }
        }
      }
      mp.setOnCompletionListener {
        if (!released) onCompleted()
      }
      mp.setOnErrorListener { _, what, extra ->
        if (released) return@setOnErrorListener true
        val reason = "MediaPlayer error ($what, $extra)"
        Log.e(VIDEO_TAG, "$reason file=${file.name} size=${file.length()} prepared=$isPrepared")
        isPrepared = false
        if (what != -38 && extra != -38) {
          runCatching { file.delete() }
        }
        onBufferingChanged(false)
        onError(reason)
        true
      }
      mp.prepareAsync()
    }.onFailure { err ->
      val reason = err.message ?: "Player init failed"
      Log.e(VIDEO_TAG, "MediaPlayer init failed for ${file.name}: $reason", err)
      isPrepared = false
      runCatching { player?.release() }
      runCatching { surfaceRef?.release() }
      player = null
      surfaceRef = null
      onBufferingChanged(false)
      onError(reason)
    }
  }

  DisposableEffect(url) {
    onDispose {
      released = true
      isPrepared = false
      val mp = player
      val sf = surfaceRef
      player = null
      surfaceRef = null
      surfaceTextureReady = null
      textureViewRef = null
      runCatching { if (mp != null && mp.isPlaying) mp.stop() }
      runCatching { mp?.release() }
      runCatching { sf?.release() }
    }
  }

  key(url) {
    AndroidView(
      factory = { ctx ->
        TextureView(ctx).apply {
          textureViewRef = this
          surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
              released = false
              surfaceTextureReady = st
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
              val mp = player ?: return
              if (!isPrepared || released) return
              val vw = runCatching { mp.videoWidth }.getOrDefault(0)
              val vh = runCatching { mp.videoHeight }.getOrDefault(0)
              if (vw > 0 && vh > 0) {
                applyVideoCenterFit(this@apply, vw, vh)
              }
            }

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
              released = true
              isPrepared = false
              val mp = player
              val sf = surfaceRef
              player = null
              surfaceRef = null
              surfaceTextureReady = null
              runCatching { if (mp != null && mp.isPlaying) mp.stop() }
              runCatching { mp?.release() }
              runCatching { sf?.release() }
              return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
          }
        }
      },
      modifier = modifier,
    )
  }
}

private fun applyVideoCenterFit(view: TextureView, videoWidth: Int, videoHeight: Int) {
  val viewWidth = view.width.toFloat()
  val viewHeight = view.height.toFloat()
  if (viewWidth <= 0f || viewHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) return
  val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
  val viewAspect = viewWidth / viewHeight
  val scaleX: Float
  val scaleY: Float
  if (videoAspect > viewAspect) {
    scaleX = 1f
    scaleY = viewAspect / videoAspect
  } else {
    scaleX = videoAspect / viewAspect
    scaleY = 1f
  }
  val matrix = Matrix()
  matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
  view.setTransform(matrix)
}
