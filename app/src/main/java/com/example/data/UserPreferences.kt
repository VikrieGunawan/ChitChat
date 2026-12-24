package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.chitchatPrefs by preferencesDataStore(name = "chitchat_settings")

class UserPreferences(private val context: Context) {
  private val dynamicColorKey = booleanPreferencesKey("dynamic_color")

  val dynamicColor: Flow<Boolean> = context.chitchatPrefs.data.map { prefs ->
    prefs[dynamicColorKey] ?: false
  }

  suspend fun setDynamicColor(enabled: Boolean) {
    context.chitchatPrefs.edit { prefs ->
      prefs[dynamicColorKey] = enabled
    }
  }
}
