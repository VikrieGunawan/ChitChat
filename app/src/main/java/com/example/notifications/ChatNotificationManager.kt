package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object ChatNotificationManager {
  const val CHANNEL_ID = "chitchat_messages"
  const val KEY_TEXT_REPLY = "key_text_reply"
  const val ACTION_REPLY = "com.example.action.NOTIFICATION_REPLY"
  const val ACTION_MARK_READ = "com.example.action.NOTIFICATION_MARK_READ"
  const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
  const val EXTRA_PEER_UID = "extra_peer_uid"
  const val EXTRA_PEER_NAME = "extra_peer_name"
  const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

  fun ensureChannel(context: Context, vibrate: Boolean = true) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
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

  fun notificationIdFor(conversationId: String): Int = conversationId.hashCode() and 0x7fffffff

  fun showMessageNotification(
    context: Context,
    conversationId: String,
    peerUid: String,
    peerName: String,
    messageText: String,
    showPreview: Boolean,
    enableDirectReply: Boolean,
    vibrate: Boolean,
    timestampMillis: Long = System.currentTimeMillis(),
  ) {
    if (!hasNotificationPermission(context)) return
    ensureChannel(context, vibrate)

    val notificationId = notificationIdFor(conversationId)
    val contentBody = if (showPreview && messageText.isNotBlank()) {
      messageText
    } else {
      context.getString(R.string.notification_new_message)
    }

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

    val selfPerson = Person.Builder().setName("You").build()
    val peerPerson = Person.Builder().setName(peerName.ifBlank { "Member" }).build()
    val style = NotificationCompat.MessagingStyle(selfPerson)
      .addMessage(contentBody, timestampMillis, peerPerson)

    val builder = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(peerName.ifBlank { context.getString(R.string.app_name) })
      .setContentText(contentBody)
      .setStyle(style)
      .setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(openPendingIntent)

    if (!vibrate) {
      builder.setSilent(true)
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
      ).build()
    )

    if (enableDirectReply) {
      val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
        .setLabel(context.getString(R.string.notification_reply_hint))
        .build()
      val replyIntent = Intent(context, ReplyReceiver::class.java).apply {
        action = ACTION_REPLY
        `package` = context.packageName
        putExtra(EXTRA_CONVERSATION_ID, conversationId)
        putExtra(EXTRA_PEER_UID, peerUid)
        putExtra(EXTRA_PEER_NAME, peerName)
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

    try {
      NotificationManagerCompat.from(context).notify(notificationId, builder.build())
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
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(peerName.ifBlank { context.getString(R.string.app_name) })
      .setContentText("You: $replyText")
      .setStyle(style)
      .setSilent(true)
      .setAutoCancel(true)
      .setTimeoutAfter(2500L)
      .build()
    try {
      NotificationManagerCompat.from(context).notify(notificationId, notification)
    } catch (_: SecurityException) {
    }
  }

  fun cancelConversation(context: Context, conversationId: String) {
    NotificationManagerCompat.from(context).cancel(notificationIdFor(conversationId))
  }
}
