package com.example.notifications

import java.util.LinkedHashSet

object ActiveChatTracker {
  @Volatile
  var activeChatJid: String? = null

  @Volatile
  var isAppInForeground: Boolean = false

  private val seenLock = Any()
  private val seenMessageKeys = LinkedHashSet<String>()
  private const val MAX_SEEN = 500

  fun shouldNotifyMessage(jid: String, messageId: String): Boolean {
    if (jid.isBlank() || messageId.isBlank()) return false
    if (isAppInForeground && activeChatJid == jid) return false
    val key = "$jid:$messageId"
    synchronized(seenLock) {
      if (key in seenMessageKeys) return false
      seenMessageKeys.add(key)
      if (seenMessageKeys.size > MAX_SEEN) {
        val it = seenMessageKeys.iterator()
        while (seenMessageKeys.size > MAX_SEEN / 2 && it.hasNext()) {
          it.next()
          it.remove()
        }
      }
      return true
    }
  }

  fun markMessageSeen(jid: String, messageId: String) {
    if (jid.isBlank() || messageId.isBlank()) return
    val key = "$jid:$messageId"
    synchronized(seenLock) {
      seenMessageKeys.add(key)
    }
  }
}
