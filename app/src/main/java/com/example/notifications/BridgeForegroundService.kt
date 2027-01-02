package com.example.notifications

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.bridge.BridgeClient
import com.example.bridge.BridgeEvent
import com.example.bridge.WaChannel
import com.example.bridge.WaChat
import com.example.data.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BridgeForegroundService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val bridgeClient = BridgeClient()
  private var listenJob: Job? = null
  private val chatsCache = HashMap<String, WaChat>()
  private val channelsCache = HashMap<String, WaChannel>()
  @Volatile
  private var cachedPrefs: com.example.data.ChatPreferences? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    ChatNotificationManager.ensureChannel(this)
    startAsForeground()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }
    startAsForeground()
    if (listenJob?.isActive != true) {
      listenJob = serviceScope.launch { runListenerLoop() }
    }
    return START_STICKY
  }

  private fun startAsForeground() {
    val openIntent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingOpen = PendingIntent.getActivity(
      this,
      ChatNotificationManager.SERVICE_NOTIFICATION_ID,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(this, ChatNotificationManager.SERVICE_CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_chitchat)
      .setContentTitle(getString(R.string.notification_service_title))
      .setContentText(getString(R.string.notification_service_text))
      .setPriority(NotificationCompat.PRIORITY_MIN)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setVisibility(NotificationCompat.VISIBILITY_SECRET)
      .setBadgeIconType(NotificationCompat.BADGE_ICON_NONE)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
      .setOngoing(true)
      .setSilent(true)
      .setShowWhen(false)
      .setContentIntent(pendingOpen)
      .build()

    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    } else {
      0
    }
    runCatching {
      ServiceCompat.startForeground(
        this,
        ChatNotificationManager.SERVICE_NOTIFICATION_ID,
        notification,
        type,
      )
    }
  }

  private suspend fun runListenerLoop() {
    val prefsStore = UserPreferences(applicationContext)
    cachedPrefs = runCatching { prefsStore.chatPreferences.first() }.getOrNull()
    val prefsJob = serviceScope.launch {
      prefsStore.chatPreferences.collect { latest ->
        cachedPrefs = latest
      }
    }
    var backoffMs = 1000L
    try {
      while (true) {
        val cfg = runCatching { prefsStore.getBridgeConfigSnapshot() }.getOrNull()
        val prefs = cachedPrefs
        if (cfg == null || !cfg.isConfigured || prefs?.notificationsEnabled != true) {
          stopSelf()
          return
        }
        serviceScope.launch {
          bridgeClient.fetchChats(cfg).onSuccess { list ->
            synchronized(chatsCache) {
              list.forEach { chatsCache[it.jid] = it }
            }
          }
          bridgeClient.fetchChannels(cfg).onSuccess { list ->
            synchronized(channelsCache) {
              list.forEach { channelsCache[it.jid] = it }
            }
          }
        }
        runCatching {
          bridgeClient.observeEvents(cfg).collect { event ->
            backoffMs = 1000L
            when (event) {
              is BridgeEvent.ChatsSynced -> synchronized(chatsCache) {
                event.chats.forEach { chatsCache[it.jid] = it }
              }
              is BridgeEvent.ChatUpdated -> synchronized(chatsCache) {
                chatsCache[event.chat.jid] = event.chat
              }
              is BridgeEvent.ChatDeleted -> synchronized(chatsCache) {
                chatsCache.remove(event.jid)
              }
              is BridgeEvent.ChannelUpdated -> synchronized(channelsCache) {
                channelsCache[event.channel.jid] = event.channel
              }
              is BridgeEvent.MessageReceived -> {
                val msg = event.message
                if (msg.fromMe) return@collect
                val latestPrefs = cachedPrefs ?: return@collect
                if (!latestPrefs.notificationsEnabled) return@collect
                val chat = synchronized(chatsCache) { chatsCache[msg.jid] }
                val isGroup = msg.jid.endsWith("@g.us")
                val isChannel = msg.jid.endsWith("@newsletter")
                val channel = if (isChannel) synchronized(channelsCache) { channelsCache[msg.jid] } else null
                val isUrgentMention = msg.mentionsMe || msg.mentionsAll
                val isEffectivelyMuted = chat?.muted == true || chat?.archived == true || channel?.muted == true
                if (isEffectivelyMuted && !isUrgentMention) return@collect
                if (!ActiveChatTracker.shouldNotifyMessage(msg.jid, msg.id)) return@collect
                val avatarPath = when {
                  isChannel -> msg.channelAvatarUrl ?: channel?.avatarUrl ?: chat?.avatarUrl ?: "/api/avatar/${java.net.URLEncoder.encode(msg.jid, "UTF-8")}"
                  isGroup -> chat?.avatarUrl
                  else -> msg.senderAvatarUrl ?: chat?.avatarUrl
                }
                val senderAvatarPath = if (isGroup) msg.senderAvatarUrl else null
                val previewText = when {
                  isUrgentMention && msg.text.isNotBlank() -> "@ ${msg.text}"
                  msg.isEncryptedNotice || msg.isViewOnce -> msg.text.ifBlank { "Open WhatsApp to view this message" }
                  else -> msg.text
                }
                ChatNotificationManager.showMessageNotification(
                  context = applicationContext,
                  conversationId = msg.jid,
                  peerUid = msg.jid,
                  peerName = chat?.name?.takeIf { it.isNotBlank() }
                    ?: channel?.name?.takeIf { it.isNotBlank() }
                    ?: msg.senderName,
                  senderName = msg.senderName,
                  messageText = previewText,
                  showPreview = latestPrefs.showNotificationPreview,
                  enableDirectReply = latestPrefs.directReplyEnabled && !isChannel,
                  vibrate = latestPrefs.vibrateOnMessage,
                  timestampMillis = msg.timestamp,
                  avatarUrl = cfg.resolveMediaUrl(avatarPath),
                  senderAvatarUrl = cfg.resolveMediaUrl(senderAvatarPath),
                  isGroup = isGroup,
                  isChannel = isChannel,
                  isMuted = if (isUrgentMention) false else isEffectivelyMuted,
                  unreadCount = chat?.unreadCount ?: 1,
                )
              }
              else -> Unit
            }
          }
        }
        delay(backoffMs)
        backoffMs = (backoffMs * 2).coerceAtMost(15_000L)
      }
    } finally {
      prefsJob.cancel()
    }
  }

  override fun onTimeout(startId: Int, fgsType: Int) {
    stopSelf(startId)
  }

  override fun onDestroy() {
    listenJob?.cancel()
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    const val ACTION_STOP = "com.example.action.STOP_BRIDGE_SERVICE"

    fun start(context: Context) {
      val intent = Intent(context, BridgeForegroundService::class.java)
      runCatching {
        ContextCompat.startForegroundService(context, intent)
      }
    }

    fun stop(context: Context) {
      runCatching {
        context.stopService(Intent(context, BridgeForegroundService::class.java))
      }
    }
  }
}
