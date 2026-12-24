package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.R
import com.example.crypto.E2eeCryptoManager
import com.example.data.ChitChatRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReplyReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val conversationId = intent.getStringExtra(ChatNotificationManager.EXTRA_CONVERSATION_ID).orEmpty()
    if (conversationId.isBlank()) return

    val pendingResult = goAsync()
    val appContext = context.applicationContext

    CoroutineScope(Dispatchers.IO).launch {
      try {
        val currentUser = Firebase.auth.currentUser ?: return@launch
        val db = FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
        val repository = ChitChatRepository(db, E2eeCryptoManager(appContext))

        when (intent.action) {
          ChatNotificationManager.ACTION_MARK_READ -> {
            repository.markConversationRead(conversationId, sendReadReceipt = true)
            ChatNotificationManager.cancelConversation(appContext, conversationId)
          }
          ChatNotificationManager.ACTION_REPLY -> {
            val replyText = RemoteInput.getResultsFromIntent(intent)
              ?.getCharSequence(ChatNotificationManager.KEY_TEXT_REPLY)
              ?.toString()
              ?.trim()
              .orEmpty()
            val peerUid = intent.getStringExtra(ChatNotificationManager.EXTRA_PEER_UID).orEmpty()
            val peerName = intent.getStringExtra(ChatNotificationManager.EXTRA_PEER_NAME).orEmpty()
            if (replyText.isNotEmpty() && peerUid.isNotBlank()) {
              val peer = repository.getPeerDirectory(peerUid)
              if (peer != null && !peer.suspended) {
                val senderName = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "Member"
                val result = repository.sendMessage(
                  conversationId = conversationId,
                  peer = peer,
                  senderDisplayName = senderName,
                  plaintext = replyText,
                )
                if (result.isSuccess) {
                  ChatNotificationManager.showReplyConfirmation(
                    context = appContext,
                    conversationId = conversationId,
                    peerName = peerName.ifBlank { peer.displayName },
                    replyText = replyText,
                  )
                }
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
