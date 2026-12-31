package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.bridge.BridgeClient
import com.example.data.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReplyReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val chatJid = intent.getStringExtra(ChatNotificationManager.EXTRA_CONVERSATION_ID).orEmpty()
    if (chatJid.isBlank()) return

    val pendingResult = goAsync()
    val appContext = context.applicationContext

    CoroutineScope(Dispatchers.IO).launch {
      try {
        val preferences = UserPreferences(appContext)
        val bridgeConfig = preferences.getBridgeConfigSnapshot()
        if (!bridgeConfig.isConfigured) return@launch
        val client = BridgeClient()

        when (intent.action) {
          ChatNotificationManager.ACTION_MARK_READ -> {
            client.markChatRead(bridgeConfig, chatJid)
            ChatNotificationManager.cancelConversation(appContext, chatJid)
          }
          ChatNotificationManager.ACTION_MUTE -> {
            client.updateChatFlag(bridgeConfig, chatJid, muted = true)
            ChatNotificationManager.cancelConversation(appContext, chatJid)
          }
          ChatNotificationManager.ACTION_REPLY -> {
            val replyText = RemoteInput.getResultsFromIntent(intent)
              ?.getCharSequence(ChatNotificationManager.KEY_TEXT_REPLY)
              ?.toString()
              ?.trim()
              .orEmpty()
            val peerName = intent.getStringExtra(ChatNotificationManager.EXTRA_PEER_NAME).orEmpty()
            if (replyText.isNotEmpty()) {
              val result = client.sendMessage(bridgeConfig, chatJid, replyText)
              if (result.isSuccess) {
                ChatNotificationManager.showReplyConfirmation(
                  context = appContext,
                  conversationId = chatJid,
                  peerName = peerName.ifBlank { chatJid.substringBefore("@") },
                  replyText = replyText,
                )
              }
            }
          }
        }
      } finally {
        pendingResult.finish()
      }
    }
  }
}
