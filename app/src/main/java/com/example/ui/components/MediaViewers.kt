package com.example.ui.components

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.view.Surface as AndroidSurface
import android.view.TextureView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import com.example.R
import java.io.File
import java.io.FileInputStream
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

@Composable
fun CrispCircleSpinner(
  color: Color = Color.White,
  strokeWidth: Dp = 2.5.dp,
  modifier: Modifier = Modifier.size(22.dp),
) {
  val transition = rememberInfiniteTransition(label = "crisp_spinner")
  val angle by transition.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 850, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "spinner_angle",
  )
  Canvas(modifier = modifier) {
    drawArc(
      color = color.copy(alpha = 0.25f),
      startAngle = 0f,
      sweepAngle = 360f,
      useCenter = false,
      style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round),
    )
    drawArc(
      color = color,
      startAngle = angle,
      sweepAngle = 100f,
      useCenter = false,
      style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round),
    )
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
            CrispCircleSpinner(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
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
  onProgress: (Float) -> Unit,
): Result<File> = withContext(Dispatchers.IO) {
  runCatching {
    val dir = File(context.cacheDir, "chitchat_videos").apply { mkdirs() }
    val cleanKey = url.substringBefore("&r=")
    val hash = MessageDigest.getInstance("SHA-256")
      .digest(cleanKey.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
      .take(24)
    val target = File(dir, "$hash.mp4")
    if (target.exists() && target.length() > 1024L) {
      onProgress(1f)
      return@runCatching target
    }
    val tmp = File(dir, "$hash.tmp")
    val request = Request.Builder().url(url).build()
    videoHttpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        throw IllegalStateException("Video HTTP ${response.code}")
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
      throw IllegalStateException("Downloaded video file is empty")
    }
    if (target.exists()) target.delete()
    if (!tmp.renameTo(target)) {
      tmp.copyTo(target, overwrite = true)
      tmp.delete()
    }
    onProgress(1f)
    target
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
  onError: () -> Unit = {},
  onCompleted: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var localFile by remember(url) { mutableStateOf<File?>(null) }
  var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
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
      .onFailure {
        onBufferingChanged(false)
        onError()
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
      FileInputStream(file).use { fis ->
        val mp = MediaPlayer().apply {
          setAudioAttributes(
            AudioAttributes.Builder()
              .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .build()
          )
          setDataSource(fis.fd)
          setSurface(AndroidSurface(st))
          isLooping = looping
          setOnVideoSizeChangedListener { _, vw, vh ->
            applyVideoCenterFit(tv, vw, vh)
          }
          setOnPreparedListener { ready ->
            onBufferingChanged(false)
            onPrepared(ready.duration.toLong())
            if (!paused) ready.start()
          }
          setOnCompletionListener { onCompleted() }
          setOnErrorListener { _, _, _ ->
            onBufferingChanged(false)
            onError()
            true
          }
          prepareAsync()
        }
        player = mp
      }
    }.onFailure {
      onBufferingChanged(false)
      onError()
    }
  }

  DisposableEffect(url) {
    onDispose {
      runCatching { player?.stop() }
      runCatching { player?.release() }
      player = null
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
            player = null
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
