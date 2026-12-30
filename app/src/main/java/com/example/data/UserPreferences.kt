package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.bridge.BridgeConfig
import com.example.bridge.BridgeSecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
  private val viewedStatusIdsKey = stringSetPreferencesKey("viewed_status_ids")
  private val bridgeUrlKey = stringPreferencesKey("bridge_server_url")
  private val bridgeTokenEncKey = stringPreferencesKey("bridge_api_token_enc")

  private fun draftKey(chatId: String) = stringPreferencesKey("draft_$chatId")

  val dynamicColor: Flow<Boolean> = context.chitchatPrefs.data.map { prefs ->
    prefs[dynamicColorKey] ?: true
  }

  val bridgeConfig: Flow<BridgeConfig> = context.chitchatPrefs.data.map { prefs ->
    BridgeConfig(
      serverUrl = prefs[bridgeUrlKey].orEmpty(),
      apiToken = BridgeSecretStore.decrypt(prefs[bridgeTokenEncKey].orEmpty()),
    )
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
      viewedStatusIds = prefs[viewedStatusIdsKey] ?: emptySet(),
    )
  }

  suspend fun getBridgeConfigSnapshot(): BridgeConfig = bridgeConfig.first()

  suspend fun saveBridgeConfig(serverUrl: String, apiToken: String) {
    val cleanUrl = serverUrl.trim().trimEnd('/')
    val encryptedToken = BridgeSecretStore.encrypt(apiToken.trim())
    context.chitchatPrefs.edit { prefs ->
      prefs[bridgeUrlKey] = cleanUrl
      if (encryptedToken.isEmpty()) prefs.remove(bridgeTokenEncKey) else prefs[bridgeTokenEncKey] = encryptedToken
    }
  }

  suspend fun clearBridgeConfig() {
    context.chitchatPrefs.edit { prefs ->
      prefs.remove(bridgeUrlKey)
      prefs.remove(bridgeTokenEncKey)
    }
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

  suspend fun markStatusViewed(statusId: String) {
    if (statusId.isBlank()) return
    context.chitchatPrefs.edit { prefs ->
      val current = prefs[viewedStatusIdsKey] ?: emptySet()
      if (statusId !in current) {
        val next = (current + statusId).toList().takeLast(500).toSet()
        prefs[viewedStatusIdsKey] = next
      }
    }
  }

  fun draftFor(chatId: String): Flow<String> = context.chitchatPrefs.data.map { prefs ->
    prefs[draftKey(chatId)] ?: ""
  }

  suspend fun saveDraft(chatId: String, text: String) {
    context.chitchatPrefs.edit { prefs ->
      val key = draftKey(chatId)
      if (text.isEmpty()) prefs.remove(key) else prefs[key] = text.take(4000)
    }
  }
}
