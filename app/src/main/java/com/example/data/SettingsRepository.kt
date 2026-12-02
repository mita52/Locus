package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

  suspend fun setImageCategoryViewMode(mode: FileViewMode)

  suspend fun setVideoCategoryViewMode(mode: FileViewMode)

  suspend fun setOtherCategoryViewMode(mode: FileViewMode)

  suspend fun setShowExtensions(show: Boolean)

  suspend fun setShowSystemApps(show: Boolean)

  suspend fun setVideoLoopEnabled(enabled: Boolean)

  suspend fun setVideoSeekSeconds(seconds: Int)

  suspend fun setVideoQuality(quality: VideoQualityPreset)

  suspend fun setVideoOrientationMode(mode: VideoOrientationMode)
}

class DataStoreSettingsRepository(private val context: Context) : SettingsRepository {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val VIEW_MODE = stringPreferencesKey("view_mode")
    val IMAGE_CATEGORY_VIEW_MODE = stringPreferencesKey("image_category_view_mode")
    val VIDEO_CATEGORY_VIEW_MODE = stringPreferencesKey("video_category_view_mode")
    val OTHER_CATEGORY_VIEW_MODE = stringPreferencesKey("other_category_view_mode")
    val SHOW_EXTENSIONS = booleanPreferencesKey("show_extensions")
    val SHOW_SYSTEM_APPS = booleanPreferencesKey("show_system_apps")
    val VIDEO_LOOP_ENABLED = booleanPreferencesKey("video_loop_enabled")
    val VIDEO_SEEK_SECONDS = intPreferencesKey("video_seek_seconds")
    val VIDEO_QUALITY = stringPreferencesKey("video_quality")
    val VIDEO_ORIENTATION_MODE = stringPreferencesKey("video_orientation_mode")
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
      val imageCategoryView =
        prefs[Keys.IMAGE_CATEGORY_VIEW_MODE]?.let { raw ->
          runCatching { FileViewMode.valueOf(raw) }.getOrNull()
        } ?: FileViewMode.GRID
      val videoCategoryView =
        prefs[Keys.VIDEO_CATEGORY_VIEW_MODE]?.let { raw ->
          runCatching { FileViewMode.valueOf(raw) }.getOrNull()
        } ?: FileViewMode.GRID
      val otherCategoryView =
        prefs[Keys.OTHER_CATEGORY_VIEW_MODE]?.let { raw ->
          runCatching { FileViewMode.valueOf(raw) }.getOrNull()
        } ?: FileViewMode.LIST
      val showExt = prefs[Keys.SHOW_EXTENSIONS] ?: true
      val showSystemApps = prefs[Keys.SHOW_SYSTEM_APPS] ?: false
      val videoLoopEnabled = prefs[Keys.VIDEO_LOOP_ENABLED] ?: false
      val rawSeek = prefs[Keys.VIDEO_SEEK_SECONDS] ?: AppSettings.DEFAULT_VIDEO_SEEK_SECONDS
      val videoSeekSeconds =
        if (rawSeek in AppSettings.VIDEO_SEEK_SECONDS_OPTIONS) {
          rawSeek
        } else {
          AppSettings.DEFAULT_VIDEO_SEEK_SECONDS
        }
      val videoQuality =
        prefs[Keys.VIDEO_QUALITY]?.let { raw ->
          runCatching { VideoQualityPreset.valueOf(raw) }.getOrNull()
        } ?: VideoQualityPreset.AUTO
      val videoOrientationMode =
        prefs[Keys.VIDEO_ORIENTATION_MODE]?.let { raw ->
          runCatching { VideoOrientationMode.valueOf(raw) }.getOrNull()
        } ?: VideoOrientationMode.AUTO

      AppSettings(
        themeMode = theme,
        viewMode = view,
        imageCategoryViewMode = imageCategoryView,
        videoCategoryViewMode = videoCategoryView,
        otherCategoryViewMode = otherCategoryView,
        showExtensions = showExt,
        showSystemApps = showSystemApps,
        videoLoopEnabled = videoLoopEnabled,
        videoSeekSeconds = videoSeekSeconds,
        videoQuality = videoQuality,
        videoOrientationMode = videoOrientationMode,
      )
    }

  override suspend fun setThemeMode(mode: AppThemeMode) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
  }

  override suspend fun setViewMode(mode: FileViewMode) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.VIEW_MODE] = mode.name }
  }

  override suspend fun setImageCategoryViewMode(mode: FileViewMode) {
    context.locusSettingsDataStore.edit { prefs ->
      prefs[Keys.IMAGE_CATEGORY_VIEW_MODE] = mode.name
    }
  }

  override suspend fun setVideoCategoryViewMode(mode: FileViewMode) {
    context.locusSettingsDataStore.edit { prefs ->
      prefs[Keys.VIDEO_CATEGORY_VIEW_MODE] = mode.name
    }
  }

  override suspend fun setOtherCategoryViewMode(mode: FileViewMode) {
    context.locusSettingsDataStore.edit { prefs ->
      prefs[Keys.OTHER_CATEGORY_VIEW_MODE] = mode.name
    }
  }

  override suspend fun setShowExtensions(show: Boolean) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.SHOW_EXTENSIONS] = show }
  }

  override suspend fun setShowSystemApps(show: Boolean) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.SHOW_SYSTEM_APPS] = show }
  }

  override suspend fun setVideoLoopEnabled(enabled: Boolean) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.VIDEO_LOOP_ENABLED] = enabled }
  }

  override suspend fun setVideoSeekSeconds(seconds: Int) {
    val sanitized =
      if (seconds in AppSettings.VIDEO_SEEK_SECONDS_OPTIONS) {
        seconds
      } else {
        AppSettings.DEFAULT_VIDEO_SEEK_SECONDS
      }
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.VIDEO_SEEK_SECONDS] = sanitized }
  }

  override suspend fun setVideoQuality(quality: VideoQualityPreset) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.VIDEO_QUALITY] = quality.name }
  }

  override suspend fun setVideoOrientationMode(mode: VideoOrientationMode) {
    context.locusSettingsDataStore.edit { prefs -> prefs[Keys.VIDEO_ORIENTATION_MODE] = mode.name }
  }
}
