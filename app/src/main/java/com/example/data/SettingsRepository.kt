package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.locusSettingsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "locus_settings")

interface SettingsRepository {
  val settingsFlow: Flow<AppSettings>

  suspend fun setThemeMode(mode: AppThemeMode)

  suspend fun setViewMode(mode: FileViewMode)

  suspend fun setShowExtensions(show: Boolean)

  suspend fun setShowSystemApps(show: Boolean)
}

class DataStoreSettingsRepository(private val context: Context) : SettingsRepository {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val VIEW_MODE = stringPreferencesKey("view_mode")
    val SHOW_EXTENSIONS = booleanPreferencesKey("show_extensions")
    val SHOW_SYSTEM_APPS = booleanPreferencesKey("show_system_apps")
  }

  override val settingsFlow: Flow<AppSettings> =
    context.locusSettingsDataStore.data.map { prefs ->
      val theme =
        prefs[Keys.THEME_MODE]?.let { raw ->
          runCatching { AppThemeMode.valueOf(raw) }.getOrNull()
        } ?: AppThemeMode.SYSTEM
      val view =
        prefs[Keys.VIEW_MODE]?.let { raw ->
          runCatching { FileViewMode.valueOf(raw) }.getOrNull()
        } ?: FileViewMode.LIST
      val showExt = prefs[Keys.SHOW_EXTENSIONS] ?: true
      val showSystemApps = prefs[Keys.SHOW_SYSTEM_APPS] ?: false
      AppSettings(
        themeMode = theme,
        viewMode = view,
        showExtensions = showExt,
        showSystemApps = showSystemApps,
      )
    }

  override suspend fun setThemeMode(mode: AppThemeMode) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
  }

  override suspend fun setViewMode(mode: FileViewMode) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.VIEW_MODE] = mode.name }
  }

  override suspend fun setShowExtensions(show: Boolean) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.SHOW_EXTENSIONS] = show }
  }

  override suspend fun setShowSystemApps(show: Boolean) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.SHOW_SYSTEM_APPS] = show }
  }
}
