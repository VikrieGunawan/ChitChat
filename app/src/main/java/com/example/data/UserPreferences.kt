package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.chitchatPrefs by preferencesDataStore(name = "chitchat_settings")

class UserPreferences(private val context: Context) {
  private val dynamicColorKey = booleanPreferencesKey("dynamic_color")
  private val themeModeKey = stringPreferencesKey("theme_mode")
  private val chatWallpaperKey = stringPreferencesKey("chat_wallpaper")
  private val fontSizeKey = stringPreferencesKey("font_size")
  private val enterToSendKey = booleanPreferencesKey("enter_to_send")
  private val readReceiptsKey = booleanPreferencesKey("read_receipts")
  private val showOnlineStatusKey = booleanPreferencesKey("show_online_status")
  private val screenPrivacyKey = booleanPreferencesKey("screen_privacy")
  private val notificationsEnabledKey = booleanPreferencesKey("notifications_enabled")
  private val directReplyEnabledKey = booleanPreferencesKey("direct_reply_enabled")
  private val showNotificationPreviewKey = booleanPreferencesKey("show_notification_preview")
  private val vibrateOnMessageKey = booleanPreferencesKey("vibrate_on_message")
  private val starredMessageIdsKey = stringSetPreferencesKey("starred_message_ids")

  private fun draftKey(conversationId: String) = stringPreferencesKey("draft_$conversationId")

  val dynamicColor: Flow<Boolean> = context.chitchatPrefs.data.map { prefs ->
    prefs[dynamicColorKey] ?: true
  }

  val chatPreferences: Flow<ChatPreferences> = context.chitchatPrefs.data.map { prefs ->
    ChatPreferences(
      dynamicColor = prefs[dynamicColorKey] ?: true,
      themeMode = prefs[themeModeKey] ?: "system",
      chatWallpaper = prefs[chatWallpaperKey] ?: "default",
      fontSize = prefs[fontSizeKey] ?: "normal",
      enterToSend = prefs[enterToSendKey] ?: false,
      readReceipts = prefs[readReceiptsKey] ?: true,
      showOnlineStatus = prefs[showOnlineStatusKey] ?: true,
      screenPrivacy = prefs[screenPrivacyKey] ?: false,
      notificationsEnabled = prefs[notificationsEnabledKey] ?: true,
      directReplyEnabled = prefs[directReplyEnabledKey] ?: true,
      showNotificationPreview = prefs[showNotificationPreviewKey] ?: true,
      vibrateOnMessage = prefs[vibrateOnMessageKey] ?: true,
      starredMessageIds = prefs[starredMessageIdsKey] ?: emptySet(),
    )
  }

  suspend fun setDynamicColor(enabled: Boolean) {
    context.chitchatPrefs.edit { it[dynamicColorKey] = enabled }
  }

  suspend fun setThemeMode(mode: String) {
    context.chitchatPrefs.edit { it[themeModeKey] = mode }
  }

  suspend fun setChatWallpaper(wallpaper: String) {
    context.chitchatPrefs.edit { it[chatWallpaperKey] = wallpaper }
  }

  suspend fun setFontSize(size: String) {
    context.chitchatPrefs.edit { it[fontSizeKey] = size }
  }

  suspend fun setEnterToSend(enabled: Boolean) {
    context.chitchatPrefs.edit { it[enterToSendKey] = enabled }
  }

  suspend fun setReadReceipts(enabled: Boolean) {
    context.chitchatPrefs.edit { it[readReceiptsKey] = enabled }
  }

  suspend fun setShowOnlineStatus(enabled: Boolean) {
    context.chitchatPrefs.edit { it[showOnlineStatusKey] = enabled }
  }

  suspend fun setScreenPrivacy(enabled: Boolean) {
    context.chitchatPrefs.edit { it[screenPrivacyKey] = enabled }
  }

  suspend fun setNotificationsEnabled(enabled: Boolean) {
    context.chitchatPrefs.edit { it[notificationsEnabledKey] = enabled }
  }

  suspend fun setDirectReplyEnabled(enabled: Boolean) {
    context.chitchatPrefs.edit { it[directReplyEnabledKey] = enabled }
  }

  suspend fun setShowNotificationPreview(enabled: Boolean) {
    context.chitchatPrefs.edit { it[showNotificationPreviewKey] = enabled }
  }

  suspend fun setVibrateOnMessage(enabled: Boolean) {
    context.chitchatPrefs.edit { it[vibrateOnMessageKey] = enabled }
  }

  suspend fun toggleStarredMessage(key: String) {
    context.chitchatPrefs.edit { prefs ->
      val current = prefs[starredMessageIdsKey] ?: emptySet()
      prefs[starredMessageIdsKey] = if (key in current) current - key else current + key
    }
  }

  fun draftFor(conversationId: String): Flow<String> = context.chitchatPrefs.data.map { prefs ->
    prefs[draftKey(conversationId)] ?: ""
  }

  suspend fun saveDraft(conversationId: String, text: String) {
    context.chitchatPrefs.edit { prefs ->
      val key = draftKey(conversationId)
      if (text.isEmpty()) prefs.remove(key) else prefs[key] = text.take(2000)
    }
  }
}
