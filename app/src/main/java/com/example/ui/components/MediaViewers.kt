package com.example.ui.components

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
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
  onDownloadProgress: (Float) -> Unit = {},
  onBufferingChanged: (Boolean) -> Unit = {},
  onPrepared: (Long) -> Unit = {},
  onError: (String) -> Unit = {},
  onCompleted: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val currentPaused by rememberUpdatedState(paused)
  var localFile by remember(url) { mutableStateOf<File?>(null) }
  var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
  var surfaceRef by remember(url) { mutableStateOf<AndroidSurface?>(null) }
  var surfaceTextureReady by remember(url) { mutableStateOf<SurfaceTexture?>(null) }
  var textureViewRef by remember(url) { mutableStateOf<TextureView?>(null) }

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

  LaunchedEffect(paused, player) {
    val mp = player ?: return@LaunchedEffect
    runCatching {
      if (paused && mp.isPlaying) mp.pause()
      else if (!paused && !mp.isPlaying) mp.start()
    }
  }

  LaunchedEffect(localFile, surfaceTextureReady) {
    val file = localFile ?: return@LaunchedEffect
    val st = surfaceTextureReady ?: return@LaunchedEffect
    val tv = textureViewRef ?: return@LaunchedEffect
    if (player != null) return@LaunchedEffect
    runCatching {
      val androidSurface = AndroidSurface(st)
      surfaceRef = androidSurface
      val mp = MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        )
        setDataSource(file.absolutePath)
        setSurface(androidSurface)
        isLooping = looping
        setOnVideoSizeChangedListener { _, vw, vh ->
          applyVideoCenterFit(tv, vw, vh)
        }
        setOnPreparedListener { ready ->
          onBufferingChanged(false)
          onPrepared(ready.duration.toLong())
          if (!currentPaused) ready.start()
        }
        setOnCompletionListener { onCompleted() }
        setOnErrorListener { _, what, extra ->
          val reason = "MediaPlayer error ($what, $extra)"
          Log.e(VIDEO_TAG, "$reason file=${file.name} size=${file.length()}")
          runCatching { file.delete() }
          onBufferingChanged(false)
          onError(reason)
          true
        }
        prepareAsync()
      }
      player = mp
    }.onFailure { err ->
      val reason = err.message ?: "Player init failed"
      Log.e(VIDEO_TAG, "MediaPlayer init failed for ${file.name}: $reason", err)
      runCatching { file.delete() }
      onBufferingChanged(false)
      onError(reason)
    }
  }

  DisposableEffect(url) {
    onDispose {
      runCatching { player?.stop() }
      runCatching { player?.release() }
      runCatching { surfaceRef?.release() }
      player = null
      surfaceRef = null
      surfaceTextureReady = null
      textureViewRef = null
    }
  }

  AndroidView(
    factory = { ctx ->
      TextureView(ctx).apply {
        textureViewRef = this
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
          override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
            surfaceTextureReady = st
          }

          override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
            val mp = player ?: return
            if (mp.videoWidth > 0 && mp.videoHeight > 0) {
              applyVideoCenterFit(this@apply, mp.videoWidth, mp.videoHeight)
            }
          }

          override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            runCatching { surfaceRef?.release() }
            player = null
            surfaceRef = null
            surfaceTextureReady = null
            return true
          }

          override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
      }
    },
    modifier = modifier,
  )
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
