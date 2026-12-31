package com.example

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import coil.ImageLoader
import coil.decode.ImageDecoderDecoder
import com.example.notifications.ActiveChatTracker
import com.example.notifications.ChatNotificationManager
import com.example.ui.ChitChatRoot
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
  private val pendingTargetFlow = MutableStateFlow<Pair<String, String>?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    Coil.setImageLoader(
      ImageLoader.Builder(this)
        .components { add(ImageDecoderDecoder.Factory()) }
        .crossfade(false)
        .build(),
    )
    enableEdgeToEdge()
    ChatNotificationManager.ensureChannel(this)
    handleNotificationIntent(intent)
    setContent {
      val pendingTarget by pendingTargetFlow.collectAsStateWithLifecycle()
      ChitChatRoot(
        pendingConversationTarget = pendingTarget,
        onPendingTargetConsumed = { pendingTargetFlow.value = null },
        onScreenPrivacyChanged = { enabled ->
          if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
          } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
          }
        },
      )
    }
  }

  override fun onResume() {
    super.onResume()
    ActiveChatTracker.isAppInForeground = true
  }

  override fun onPause() {
    ActiveChatTracker.isAppInForeground = false
    super.onPause()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleNotificationIntent(intent)
  }

  private fun handleNotificationIntent(intent: Intent?) {
    val convId = intent?.getStringExtra(ChatNotificationManager.EXTRA_CONVERSATION_ID)
    val peerUid = intent?.getStringExtra(ChatNotificationManager.EXTRA_PEER_UID)
    if (!convId.isNullOrBlank() && !peerUid.isNullOrBlank()) {
      pendingTargetFlow.value = convId to peerUid
    }
  }
}
