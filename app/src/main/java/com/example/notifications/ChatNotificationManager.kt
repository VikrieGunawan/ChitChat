package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

object ChatNotificationManager {
  const val CHANNEL_ID = "chitchat_messages"
  const val SERVICE_CHANNEL_ID = "chitchat_bg_sync_silent"
  private const val LEGACY_SERVICE_CHANNEL_ID = "chitchat_background_sync"
  const val GROUP_KEY_MESSAGES = "com.example.chitchat.MESSAGES"
  const val SUMMARY_NOTIFICATION_ID = 1001
  const val SERVICE_NOTIFICATION_ID = 1002
  const val KEY_TEXT_REPLY = "key_text_reply"
  const val ACTION_REPLY = "com.example.action.NOTIFICATION_REPLY"
  const val ACTION_MARK_READ = "com.example.action.NOTIFICATION_MARK_READ"
  const val ACTION_MUTE = "com.example.action.NOTIFICATION_MUTE"
  const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
  const val EXTRA_PEER_UID = "extra_peer_uid"
  const val EXTRA_PEER_NAME = "extra_peer_name"
  const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

  private const val MAX_MESSAGES_PER_CONVERSATION = 5
  private val notifyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val avatarClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(15, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  private val avatarCache = LruCache<String, Bitmap>(48)

  private data class CachedLine(
    val senderName: String,
    val text: String,
    val timestampMillis: Long,
    val senderAvatarUrl: String? = null,
  )

  private data class ActiveConversation(
    val conversationId: String,
    val peerName: String,
    val isGroup: Boolean,
    val isChannel: Boolean,
    val isMuted: Boolean,
    val unreadCount: Int,
    val lines: MutableList<CachedLine>,
  )

  private val historyLock = Any()
  private val activeConversations = LinkedHashMap<String, ActiveConversation>()
  private val fallbackAvatarCache = HashMap<String, Bitmap>()
  @Volatile
  private var channelReady = false

  fun ensureChannel(context: Context, vibrate: Boolean = true) {
    if (channelReady) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) == null) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.notification_channel_name),
        NotificationManager.IMPORTANCE_HIGH,
      ).apply {
        description = context.getString(R.string.notification_channel_desc)
        enableVibration(vibrate)
      }
      manager.createNotificationChannel(channel)
    }
    if (manager.getNotificationChannel(LEGACY_SERVICE_CHANNEL_ID) != null) {
      manager.deleteNotificationChannel(LEGACY_SERVICE_CHANNEL_ID)
    }
    if (manager.getNotificationChannel(SERVICE_CHANNEL_ID) == null) {
      val serviceChannel = NotificationChannel(
        SERVICE_CHANNEL_ID,
        context.getString(R.string.notification_service_channel_name),
        NotificationManager.IMPORTANCE_MIN,
      ).apply {
        description = context.getString(R.string.notification_service_channel_desc)
        setShowBadge(false)
        enableVibration(false)
        enableLights(false)
        setSound(null, null)
        lockscreenVisibility = Notification.VISIBILITY_SECRET
      }
      manager.createNotificationChannel(serviceChannel)
    }
    channelReady = true
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
  }

  fun notificationIdFor(conversationId: String): Int =
    (conversationId.hashCode() and 0x7fffffff).let { if (it < 2000) it + 2000 else it }

  fun showMessageNotification(
    context: Context,
    conversationId: String,
    peerUid: String,
    peerName: String,
    senderName: String = "",
    messageText: String,
    showPreview: Boolean,
    enableDirectReply: Boolean,
    vibrate: Boolean,
    timestampMillis: Long = System.currentTimeMillis(),
    avatarUrl: String? = null,
    senderAvatarUrl: String? = null,
    isGroup: Boolean = conversationId.endsWith("@g.us"),
    isChannel: Boolean = conversationId.endsWith("@newsletter"),
    isMuted: Boolean = false,
    unreadCount: Int = 0,
  ) {
    if (!hasNotificationPermission(context)) return
    ensureChannel(context, vibrate)

    val appContext = context.applicationContext
    val resolvedTitle = peerName.ifBlank { appContext.getString(R.string.app_name) }
    val resolvedSender = when {
      isGroup && senderName.isNotBlank() -> senderName
      else -> resolvedTitle
    }
    val lineAvatarUrl = if (isGroup) senderAvatarUrl ?: avatarUrl else avatarUrl
    val contentBody = if (showPreview && messageText.isNotBlank()) {
      messageText
    } else {
      appContext.getString(R.string.notification_new_message)
    }

    val snapshotLines: List<CachedLine>
    synchronized(historyLock) {
      val entry = activeConversations.getOrPut(conversationId) {
        ActiveConversation(
          conversationId = conversationId,
          peerName = resolvedTitle,
          isGroup = isGroup,
          isChannel = isChannel,
          isMuted = isMuted,
          unreadCount = unreadCount,
          lines = mutableListOf(),
        )
      }
      val updated = entry.copy(
        peerName = resolvedTitle,
        isGroup = isGroup,
        isChannel = isChannel,
        isMuted = isMuted,
        unreadCount = maxOf(unreadCount, entry.lines.size + 1),
      )
      updated.lines.add(CachedLine(resolvedSender, contentBody, timestampMillis, lineAvatarUrl))
      if (updated.lines.size > MAX_MESSAGES_PER_CONVERSATION) {
        while (updated.lines.size > MAX_MESSAGES_PER_CONVERSATION) {
          updated.lines.removeAt(0)
        }
      }
      activeConversations[conversationId] = updated
      snapshotLines = updated.lines.toList()
    }

    val primaryAvatarUrl = if (isGroup) (senderAvatarUrl ?: avatarUrl) else avatarUrl
    val cachedAvatar = primaryAvatarUrl?.let { avatarCache.get(it) }
    val displayAvatar = cachedAvatar ?: getFallbackAvatarBitmap(
      seed = if (isGroup && resolvedSender.isNotBlank()) resolvedSender else conversationId,
      isGroup = isGroup && senderAvatarUrl.isNullOrBlank(),
      isChannel = isChannel,
    )
    postConversationNotification(
      context = appContext,
      conversationId = conversationId,
      peerUid = peerUid,
      title = resolvedTitle,
      lines = snapshotLines,
      enableDirectReply = enableDirectReply && !isChannel,
      vibrate = vibrate,
      avatarBitmap = displayAvatar,
      isGroup = isGroup,
      isChannel = isChannel,
      isMuted = isMuted,
    )
    postSummaryNotification(appContext)

    val urlsToFetch = buildList {
      if (cachedAvatar == null && !primaryAvatarUrl.isNullOrBlank()) add(primaryAvatarUrl)
      if (!avatarUrl.isNullOrBlank() && avatarUrl != primaryAvatarUrl && avatarCache.get(avatarUrl) == null) {
        add(avatarUrl)
      }
    }
    if (urlsToFetch.isNotEmpty()) {
      notifyScope.launch {
        var loadedAny: Bitmap? = null
        for (url in urlsToFetch) {
          val bmp = loadRoundedAvatar(url)
          if (bmp != null && url == primaryAvatarUrl) {
            loadedAny = bmp
          } else if (bmp != null && loadedAny == null) {
            loadedAny = bmp
          }
        }
        val latestLines = synchronized(historyLock) {
          activeConversations[conversationId]?.lines?.toList()
        } ?: return@launch
        val finalAvatar = loadedAny ?: primaryAvatarUrl?.let { avatarCache.get(it) } ?: displayAvatar
        postConversationNotification(
          context = appContext,
          conversationId = conversationId,
          peerUid = peerUid,
          title = resolvedTitle,
          lines = latestLines,
          enableDirectReply = enableDirectReply && !isChannel,
          vibrate = false,
          avatarBitmap = finalAvatar,
          isGroup = isGroup,
          isChannel = isChannel,
          isMuted = isMuted,
        )
      }
    }
  }

  private fun postConversationNotification(
    context: Context,
    conversationId: String,
    peerUid: String,
    title: String,
    lines: List<CachedLine>,
    enableDirectReply: Boolean,
    vibrate: Boolean,
    avatarBitmap: Bitmap?,
    isGroup: Boolean,
    isChannel: Boolean,
    isMuted: Boolean,
  ) {
    val notificationId = notificationIdFor(conversationId)
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_CONVERSATION_ID, conversationId)
      putExtra(EXTRA_PEER_UID, peerUid)
    }
    val openPendingIntent = PendingIntent.getActivity(
      context,
      notificationId,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val selfPerson = Person.Builder().setName("You").setKey("self").build()
    val fallbackBmp = avatarBitmap ?: getFallbackAvatarBitmap(conversationId, isGroup && !isChannel, isChannel)
    val avatarIcon = IconCompat.createWithBitmap(fallbackBmp)
    val conversationPerson = Person.Builder()
      .setName(title)
      .setKey(conversationId)
      .setIcon(avatarIcon)
      .build()

    runCatching {
      val shortcutIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        putExtra(EXTRA_CONVERSATION_ID, conversationId)
        putExtra(EXTRA_PEER_UID, peerUid)
      }
      val shortcut = ShortcutInfoCompat.Builder(context, conversationId)
        .setShortLabel(title.take(24).ifBlank { "Chat" })
        .setLongLabel(title.take(40).ifBlank { "Chat" })
        .setIcon(avatarIcon)
        .setIntent(shortcutIntent)
        .setLongLived(true)
        .setPerson(conversationPerson)
        .build()
      ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
    }

    val channelLabel = context.getString(R.string.notification_channel_label)
    val style = NotificationCompat.MessagingStyle(selfPerson)
      .setConversationTitle(
        when {
          isChannel -> "$title · $channelLabel"
          isGroup -> title
          else -> null
        },
      )
      .setGroupConversation(isGroup)

    lines.forEach { line ->
      val lineBmp = if (isGroup) {
        line.senderAvatarUrl?.let { avatarCache.get(it) }
          ?: avatarBitmap
          ?: getFallbackAvatarBitmap(line.senderName.ifBlank { conversationId }, isGroup = false, isChannel = false)
      } else {
        fallbackBmp
      }
      val personBuilder = Person.Builder()
        .setName(line.senderName.ifBlank { title })
        .setKey(if (isGroup) "${conversationId}:${line.senderName}" else conversationId)
        .setIcon(IconCompat.createWithBitmap(lineBmp))
      style.addMessage(line.text, line.timestampMillis, personBuilder.build())
    }

    val latestTimestamp = lines.lastOrNull()?.timestampMillis ?: System.currentTimeMillis()
    val latestText = lines.lastOrNull()?.text.orEmpty()
    val builder = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_chitchat)
      .setContentTitle(title)
      .setContentText(latestText)
      .setWhen(latestTimestamp)
      .setShowWhen(true)
      .setStyle(style)
      .setShortcutId(conversationId)
      .setLocusId(LocusIdCompat(conversationId))
      .setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setGroup(GROUP_KEY_MESSAGES)
      .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
      .setOnlyAlertOnce(false)
      .setAutoCancel(true)
      .setContentIntent(openPendingIntent)
    if (isChannel) {
      builder.setSubText(channelLabel)
    } else if (isGroup) {
      builder.setSubText(context.getString(R.string.notification_group_label))
    }

    if (!vibrate) {
      builder.setSilent(true)
    }

    if (enableDirectReply) {
      val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
        .setLabel(context.getString(R.string.notification_reply_hint))
        .build()
      val replyIntent = Intent(context, ReplyReceiver::class.java).apply {
        action = ACTION_REPLY
        `package` = context.packageName
        putExtra(EXTRA_CONVERSATION_ID, conversationId)
        putExtra(EXTRA_PEER_UID, peerUid)
        putExtra(EXTRA_PEER_NAME, title)
        putExtra(EXTRA_NOTIFICATION_ID, notificationId)
      }
      val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PendingIntent.FLAG_MUTABLE
      } else {
        0
      }
      val replyPendingIntent = PendingIntent.getBroadcast(
        context,
        notificationId + 2,
        replyIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
      )
      val replyAction = NotificationCompat.Action.Builder(
        android.R.drawable.ic_menu_send,
        context.getString(R.string.action_reply),
        replyPendingIntent,
      )
        .addRemoteInput(remoteInput)
        .setAllowGeneratedReplies(true)
        .build()
      builder.addAction(replyAction)
    }

    val markReadIntent = Intent(context, ReplyReceiver::class.java).apply {
      action = ACTION_MARK_READ
      `package` = context.packageName
      putExtra(EXTRA_CONVERSATION_ID, conversationId)
      putExtra(EXTRA_NOTIFICATION_ID, notificationId)
    }
    val markReadPendingIntent = PendingIntent.getBroadcast(
      context,
      notificationId + 1,
      markReadIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    builder.addAction(
      NotificationCompat.Action.Builder(
        android.R.drawable.ic_menu_view,
        context.getString(R.string.action_mark_read),
        markReadPendingIntent,
      ).build(),
    )

    if (!isMuted) {
      val muteIntent = Intent(context, ReplyReceiver::class.java).apply {
        action = ACTION_MUTE
        `package` = context.packageName
        putExtra(EXTRA_CONVERSATION_ID, conversationId)
        putExtra(EXTRA_NOTIFICATION_ID, notificationId)
      }
      val mutePendingIntent = PendingIntent.getBroadcast(
        context,
        notificationId + 3,
        muteIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      builder.addAction(
        NotificationCompat.Action.Builder(
          android.R.drawable.ic_lock_silent_mode,
          context.getString(R.string.action_mute),
          mutePendingIntent,
        ).build(),
      )
    }

    try {
      NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    } catch (_: SecurityException) {
    }
  }

  private fun postSummaryNotification(context: Context) {
    val conversations = synchronized(historyLock) {
      activeConversations.values.toList()
    }
    if (conversations.isEmpty()) {
      NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFICATION_ID)
      return
    }
    val totalMessages = conversations.sumOf { maxOf(it.unreadCount, it.lines.size) }
    val inbox = NotificationCompat.InboxStyle()
    conversations.takeLast(6).asReversed().forEach { conv ->
      val last = conv.lines.lastOrNull() ?: return@forEach
      val convCount = maxOf(conv.unreadCount, conv.lines.size)
      val header = if (convCount > 1) "${conv.peerName} ($convCount)" else conv.peerName
      val preview = when {
        conv.isChannel -> "${context.getString(R.string.notification_channel_label)} · ${last.text}"
        conv.isGroup && last.senderName.isNotBlank() && last.senderName != conv.peerName ->
          "${last.senderName}: ${last.text}"
        else -> last.text
      }
      val formatted = SpannableStringBuilder(header).apply {
        setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        append("  ")
        append(preview)
      }
      inbox.addLine(formatted)
    }
    val summaryText = if (totalMessages == 1) {
      context.getString(R.string.notification_summary_one, totalMessages)
    } else {
      context.getString(R.string.notification_summary_many, totalMessages, conversations.size)
    }
    inbox.setSummaryText(summaryText)

    val openAppIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openAppPending = PendingIntent.getActivity(
      context,
      SUMMARY_NOTIFICATION_ID,
      openAppIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val latestTime = conversations.maxOfOrNull { it.lines.lastOrNull()?.timestampMillis ?: 0L } ?: System.currentTimeMillis()
    val summary = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_chitchat)
      .setContentTitle(context.getString(R.string.notification_summary_title))
      .setContentText(summaryText)
      .setWhen(latestTime)
      .setShowWhen(true)
      .setStyle(inbox)
      .setNumber(totalMessages)
      .setGroup(GROUP_KEY_MESSAGES)
      .setGroupSummary(true)
      .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
      .setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .setAutoCancel(true)
      .setContentIntent(openAppPending)
      .build()

    try {
      NotificationManagerCompat.from(context).notify(SUMMARY_NOTIFICATION_ID, summary)
    } catch (_: SecurityException) {
    }
  }

  fun showReplyConfirmation(
    context: Context,
    conversationId: String,
    peerName: String,
    replyText: String,
  ) {
    if (!hasNotificationPermission(context)) return
    val notificationId = notificationIdFor(conversationId)
    val selfPerson = Person.Builder().setName("You").build()
    val style = NotificationCompat.MessagingStyle(selfPerson)
      .addMessage(replyText, System.currentTimeMillis(), selfPerson)
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_chitchat)
      .setContentTitle(peerName.ifBlank { context.getString(R.string.app_name) })
      .setContentText("You: $replyText")
      .setStyle(style)
      .setGroup(GROUP_KEY_MESSAGES)
      .setSilent(true)
      .setAutoCancel(true)
      .setTimeoutAfter(2500L)
      .build()
    try {
      NotificationManagerCompat.from(context).notify(notificationId, notification)
    } catch (_: SecurityException) {
    }
    synchronized(historyLock) {
      activeConversations.remove(conversationId)
    }
    postSummaryNotification(context)
  }

  fun cancelConversation(context: Context, conversationId: String) {
    synchronized(historyLock) {
      activeConversations.remove(conversationId)
    }
    NotificationManagerCompat.from(context).cancel(notificationIdFor(conversationId))
    postSummaryNotification(context)
  }

  private fun getFallbackAvatarBitmap(seed: String, isGroup: Boolean, isChannel: Boolean = false): Bitmap {
    val key = "$seed:$isGroup:$isChannel"
    synchronized(fallbackAvatarCache) {
      fallbackAvatarCache[key]?.let { return it }
    }
    val palettes = listOf(
      0xFF0E3A2A.toInt() to 0xFF34D399.toInt(),
      0xFF3C1C2E.toInt() to 0xFFF48FB1.toInt(),
      0xFF103642.toInt() to 0xFF4DD0E1.toInt(),
      0xFF28284A.toInt() to 0xFFA5B4FC.toInt(),
      0xFF3B2B16.toInt() to 0xFFFBBF24.toInt(),
    )
    val idx = (seed.hashCode() and 0x7fffffff) % palettes.size
    val (bgColor, fgColor) = palettes[idx]
    val size = 144
    val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
    val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
    canvas.drawRoundRect(rect, size * 0.28f, size * 0.28f, paint)
    paint.color = fgColor
    when {
      isChannel -> {
        val body = android.graphics.Path().apply {
          moveTo(size * 0.26f, size * 0.44f)
          lineTo(size * 0.42f, size * 0.44f)
          lineTo(size * 0.72f, size * 0.28f)
          lineTo(size * 0.72f, size * 0.72f)
          lineTo(size * 0.42f, size * 0.56f)
          lineTo(size * 0.26f, size * 0.56f)
          close()
        }
        canvas.drawPath(body, paint)
        canvas.drawRoundRect(RectF(size * 0.34f, size * 0.56f, size * 0.43f, size * 0.76f), 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.045f
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(RectF(size * 0.66f, size * 0.38f, size * 0.84f, size * 0.62f), -50f, 100f, false, paint)
        paint.style = Paint.Style.FILL
      }
      isGroup -> {
        canvas.drawCircle(size * 0.37f, size * 0.39f, size * 0.11f, paint)
        canvas.drawCircle(size * 0.63f, size * 0.39f, size * 0.11f, paint)
        canvas.drawArc(RectF(size * 0.17f, size * 0.54f, size * 0.57f, size * 0.86f), 180f, 180f, true, paint)
        canvas.drawArc(RectF(size * 0.43f, size * 0.54f, size * 0.83f, size * 0.86f), 180f, 180f, true, paint)
      }
      else -> {
        canvas.drawCircle(size * 0.5f, size * 0.36f, size * 0.15f, paint)
        canvas.drawArc(RectF(size * 0.22f, size * 0.56f, size * 0.78f, size * 0.94f), 180f, 180f, true, paint)
      }
    }
    synchronized(fallbackAvatarCache) {
      fallbackAvatarCache[key] = out
    }
    return out
  }

  private fun loadRoundedAvatar(url: String): Bitmap? {
    return runCatching {
      val req = Request.Builder()
        .url(url)
        .header("ngrok-skip-browser-warning", "1")
        .build()
      avatarClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return null
        val bytes = resp.body?.bytes() ?: return null
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val targetSize = 144
        val cropSize = minOf(raw.width, raw.height)
        val srcLeft = (raw.width - cropSize) / 2
        val srcTop = (raw.height - cropSize) / 2
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cornerRadius = targetSize * 0.28f
        val dstRect = RectF(0f, 0f, targetSize.toFloat(), targetSize.toFloat())
        canvas.drawRoundRect(dstRect, cornerRadius, cornerRadius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val srcRect = Rect(srcLeft, srcTop, srcLeft + cropSize, srcTop + cropSize)
        canvas.drawBitmap(raw, srcRect, dstRect, paint)
        if (raw != out) raw.recycle()
        avatarCache.put(url, out)
        out
      }
    }.getOrNull()
  }
}
