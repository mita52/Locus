package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.FileViewMode
import com.example.data.UiScalePreset
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset

@Composable
fun SettingsScreen(
  settings: AppSettings,
  backHandlerEnabled: Boolean = true,
  onSelectThemeMode: (AppThemeMode) -> Unit,
  onSelectUiScalePreset: (UiScalePreset) -> Unit = {},
  onSelectViewMode: (FileViewMode) -> Unit,
  onSelectImageCategoryViewMode: (FileViewMode) -> Unit = {},
  onSelectVideoCategoryViewMode: (FileViewMode) -> Unit = {},
  onSelectOtherCategoryViewMode: (FileViewMode) -> Unit = {},
  onSelectMediaGridColumns: (Int) -> Unit = {},
  onToggleShowExtensions: (Boolean) -> Unit,
  onToggleShowHiddenFolders: (Boolean) -> Unit = {},
  onToggleShowSystemApps: (Boolean) -> Unit,
  onToggleVideoLoop: (Boolean) -> Unit = {},
  onSelectVideoSeekSeconds: (Int) -> Unit = {},
  onSelectVideoQuality: (VideoQualityPreset) -> Unit = {},
  onSelectVideoOrientationMode: (VideoOrientationMode) -> Unit = {},
  onBack: () -> Unit,
) {
  var showAboutApp by rememberSaveable { mutableStateOf(false) }

  AnimatedContent(
    targetState = showAboutApp,
    transitionSpec = {
      if (targetState) {
        (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(220))) togetherWith
          (slideOutHorizontally(tween(240)) { -it / 6 } + fadeOut(tween(180)))
      } else {
        (slideInHorizontally(tween(240)) { -it / 6 } + fadeIn(tween(220))) togetherWith
          (slideOutHorizontally(tween(240)) { it / 4 } + fadeOut(tween(180)))
      }
    },
    label = "settings_about_transition",
  ) { isAboutVisible ->
    if (isAboutVisible) {
      AboutAppScreen(
        backHandlerEnabled = backHandlerEnabled && isAboutVisible,
        onBack = { showAboutApp = false },
      )
      return@AnimatedContent
    }

    BackHandler(enabled = backHandlerEnabled) { onBack() }

    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .widthIn(max = 760.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
      ) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_up),
              tint = colors.onSurface,
            )
          }
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.settings_title),
            style = typography.titleLarge,
            color = colors.onBackground,
          )
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
          Text(
            text = stringResource(R.string.settings_section_appearance),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )

          Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp)) {
              // Theme setting
              Text(
                text = stringResource(R.string.settings_theme_label),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(10.dp))
              val themeOptions =
                listOf(
                  Triple(
                    AppThemeMode.SYSTEM,
                    stringResource(R.string.settings_theme_system),
                    Icons.Outlined.PhoneAndroid,
                  ),
                  Triple(
                    AppThemeMode.LIGHT,
                    stringResource(R.string.settings_theme_light),
                    Icons.Outlined.LightMode,
                  ),
                  Triple(
                    AppThemeMode.DARK,
                    stringResource(R.string.settings_theme_dark),
                    Icons.Outlined.DarkMode,
                  ),
                )
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                themeOptions.forEachIndexed { index, (mode, label, icon) ->
                  SegmentedButton(
                    selected = settings.themeMode == mode,
                    onClick = { onSelectThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = themeOptions.size),
                    icon = {
                      SegmentedButtonDefaults.Icon(active = settings.themeMode == mode) {
                        Icon(imageVector = icon, contentDescription = null)
                      }
                    },
                    modifier = Modifier.testTag("theme_option_${mode.name}"),
                  ) {
                    Text(label, style = typography.bodySmall, maxLines = 1)
                  }
                }
              }

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(18.dp))

              // UI scale ratio setting (Default + 2 smaller levels)
              Text(
                text = stringResource(R.string.settings_ui_scale_label),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = stringResource(R.string.settings_ui_scale_desc),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(10.dp))
              val scaleOptions =
                listOf(
                  UiScalePreset.DEFAULT to stringResource(R.string.settings_ui_scale_default),
                  UiScalePreset.COMPACT to stringResource(R.string.settings_ui_scale_compact),
                  UiScalePreset.SMALL to stringResource(R.string.settings_ui_scale_small),
                )
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                scaleOptions.forEachIndexed { index, (preset, label) ->
                  SegmentedButton(
                    selected = settings.uiScalePreset == preset,
                    onClick = { onSelectUiScalePreset(preset) },
                    shape =
                      SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = scaleOptions.size,
                      ),
                    icon = {},
                    modifier = Modifier.testTag("ui_scale_option_${preset.name}"),
                  ) {
                    Text(label, style = typography.labelMedium, maxLines = 1)
                  }
                }
              }

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(18.dp))

              // Main Storage view mode
              ViewModeSegmentedSelector(
                label = stringResource(R.string.settings_view_mode_label),
                selectedMode = settings.viewMode,
                onSelectMode = onSelectViewMode,
                testTagPrefix = "view_mode_option",
              )

              Spacer(modifier = Modifier.height(16.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(16.dp))

              // File Management: Images view mode (default GRID)
              ViewModeSegmentedSelector(
                label = stringResource(R.string.settings_view_mode_image_label),
                selectedMode = settings.imageCategoryViewMode,
                onSelectMode = onSelectImageCategoryViewMode,
                testTagPrefix = "image_view_mode_option",
              )

              Spacer(modifier = Modifier.height(16.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(16.dp))

              // File Management: Videos view mode (default GRID)
              ViewModeSegmentedSelector(
                label = stringResource(R.string.settings_view_mode_video_label),
                selectedMode = settings.videoCategoryViewMode,
                onSelectMode = onSelectVideoCategoryViewMode,
                testTagPrefix = "video_view_mode_option",
              )

              Spacer(modifier = Modifier.height(16.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(16.dp))

              // File Management: Other categories view mode (default LIST)
              ViewModeSegmentedSelector(
                label = stringResource(R.string.settings_view_mode_other_label),
                description = stringResource(R.string.settings_view_mode_other_desc),
                selectedMode = settings.otherCategoryViewMode,
                onSelectMode = onSelectOtherCategoryViewMode,
                testTagPrefix = "other_view_mode_option",
              )

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(16.dp))

              // Media (Images & Videos) grid column count (default 4)
              Text(
                text = stringResource(R.string.settings_media_grid_columns_label),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = stringResource(R.string.settings_media_grid_columns_desc),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(10.dp))
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                AppSettings.MEDIA_GRID_COLUMNS_OPTIONS.forEachIndexed { index, cols ->
                  SegmentedButton(
                    selected = settings.mediaGridColumns == cols,
                    onClick = { onSelectMediaGridColumns(cols) },
                    shape =
                      SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = AppSettings.MEDIA_GRID_COLUMNS_OPTIONS.size,
                      ),
                    icon = {},
                    modifier = Modifier.testTag("media_grid_columns_option_$cols"),
                  ) {
                    Text(
                      text = stringResource(R.string.settings_media_grid_columns_option_format, cols),
                      style = typography.labelMedium,
                      maxLines = 1,
                    )
                  }
                }
              }

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(12.dp))

              // Show extensions toggle
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                  Text(
                    text = stringResource(R.string.settings_show_extensions_label),
                    style = typography.titleSmall,
                    color = colors.onSurface,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = stringResource(R.string.settings_show_extensions_desc),
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = settings.showExtensions,
                  onCheckedChange = onToggleShowExtensions,
                  modifier = Modifier.testTag("show_extensions_switch"),
                )
              }

              Spacer(modifier = Modifier.height(14.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(14.dp))

              // Show hidden folders toggle
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                  Text(
                    text = stringResource(R.string.settings_show_hidden_folders_label),
                    style = typography.titleSmall,
                    color = colors.onSurface,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = stringResource(R.string.settings_show_hidden_folders_desc),
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = settings.showHiddenFolders,
                  onCheckedChange = onToggleShowHiddenFolders,
                  modifier = Modifier.testTag("show_hidden_folders_switch"),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(24.dp))

          Text(
            text = stringResource(R.string.settings_section_apps),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )

          Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                  text = stringResource(R.string.settings_show_system_apps_label),
                  style = typography.titleSmall,
                  color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                  text = stringResource(R.string.settings_show_system_apps_desc),
                  style = typography.bodySmall,
                  color = colors.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.showSystemApps,
                onCheckedChange = onToggleShowSystemApps,
                modifier = Modifier.testTag("show_system_apps_switch"),
              )
            }
          }

          Spacer(modifier = Modifier.height(24.dp))

          Text(
            text = stringResource(R.string.settings_section_video),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )

          Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp)) {
              // Loop playback toggle
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                  Text(
                    text = stringResource(R.string.settings_video_loop_label),
                    style = typography.titleSmall,
                    color = colors.onSurface,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = stringResource(R.string.settings_video_loop_desc),
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = settings.videoLoopEnabled,
                  onCheckedChange = onToggleVideoLoop,
                  modifier = Modifier.testTag("video_loop_switch"),
                )
              }

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(16.dp))

              // Rewind / Forward step seconds
              Text(
                text = stringResource(R.string.settings_video_seek_seconds_label),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = stringResource(R.string.settings_video_seek_seconds_desc),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(10.dp))
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                AppSettings.VIDEO_SEEK_SECONDS_OPTIONS.forEachIndexed { index, sec ->
                  SegmentedButton(
                    selected = settings.videoSeekSeconds == sec,
                    onClick = { onSelectVideoSeekSeconds(sec) },
                    shape =
                      SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = AppSettings.VIDEO_SEEK_SECONDS_OPTIONS.size,
                      ),
                    icon = {},
                    modifier = Modifier.testTag("video_seek_option_$sec"),
                  ) {
                    Text(
                      text = stringResource(R.string.settings_video_seek_seconds_option_format, sec),
                      style = typography.labelMedium,
                      maxLines = 1,
                    )
                  }
                }
              }

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(16.dp))

              // Playback quality preset
              Text(
                text = stringResource(R.string.settings_video_quality_label),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = stringResource(R.string.settings_video_quality_desc),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(10.dp))
              val qualityOptions =
                listOf(
                  VideoQualityPreset.AUTO to stringResource(R.string.settings_video_quality_auto),
                  VideoQualityPreset.HIGH_1080P to stringResource(R.string.settings_video_quality_1080p),
                  VideoQualityPreset.STANDARD_720P to stringResource(R.string.settings_video_quality_720p),
                  VideoQualityPreset.LOW_480P to stringResource(R.string.settings_video_quality_480p),
                )
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                qualityOptions.forEachIndexed { index, (preset, label) ->
                  SegmentedButton(
                    selected = settings.videoQuality == preset,
                    onClick = { onSelectVideoQuality(preset) },
                    shape =
                      SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = qualityOptions.size,
                      ),
                    icon = {},
                    modifier = Modifier.testTag("video_quality_option_${preset.name}"),
                  ) {
                    Text(label, style = typography.labelMedium, maxLines = 1)
                  }
                }
              }

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              Spacer(modifier = Modifier.height(16.dp))

              // Screen orientation preference
              Text(
                text = stringResource(R.string.settings_video_orientation_label),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = stringResource(R.string.settings_video_orientation_desc),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(10.dp))
              val orientationOptions =
                listOf(
                  VideoOrientationMode.AUTO to stringResource(R.string.settings_video_orientation_auto),
                  VideoOrientationMode.PORTRAIT to stringResource(R.string.settings_video_orientation_portrait),
                  VideoOrientationMode.LANDSCAPE to stringResource(R.string.settings_video_orientation_landscape),
                )
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                orientationOptions.forEachIndexed { index, (mode, label) ->
                  SegmentedButton(
                    selected = settings.videoOrientationMode == mode,
                    onClick = { onSelectVideoOrientationMode(mode) },
                    shape =
                      SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = orientationOptions.size,
                      ),
                    icon = {},
                    modifier = Modifier.testTag("video_orientation_option_${mode.name}"),
                  ) {
                    Text(label, style = typography.bodySmall, maxLines = 1)
                  }
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(24.dp))

          Text(
            text = stringResource(R.string.settings_section_about),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )

          Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)),
          ) {
            Column(modifier = Modifier.padding(top = 6.dp)) {
              Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                AboutInfoRow(
                  label = stringResource(R.string.settings_app_name_label),
                  value = stringResource(R.string.app_name),
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
                AboutInfoRow(
                  label = stringResource(R.string.settings_version_label),
                  value = BuildConfig.VERSION_NAME,
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
                AboutInfoRow(
                  label = stringResource(R.string.settings_storage_mode_label),
                  value = stringResource(R.string.settings_storage_mode_value),
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              }

              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { showAboutApp = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("settings_about_app_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  modifier = Modifier.weight(1f),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                  )
                  Spacer(modifier = Modifier.width(12.dp))
                  Column {
                    Text(
                      text = stringResource(R.string.settings_about_app_button),
                      style = typography.titleSmall,
                      color = colors.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = stringResource(R.string.settings_about_app_desc),
                      style = typography.bodySmall,
                      color = colors.onSurfaceVariant,
                    )
                  }
                }
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                  contentDescription = stringResource(R.string.settings_about_app_button),
                  tint = colors.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
    }
  }
}

@Composable
private fun ViewModeSegmentedSelector(
  label: String,
  selectedMode: FileViewMode,
  onSelectMode: (FileViewMode) -> Unit,
  testTagPrefix: String,
  description: String? = null,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Text(
    text = label,
    style = typography.titleSmall,
    color = colors.onSurface,
  )
  if (!description.isNullOrBlank()) {
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = description,
      style = typography.bodySmall,
      color = colors.onSurfaceVariant,
    )
  }
  Spacer(modifier = Modifier.height(10.dp))
  val viewOptions =
    listOf(
      Triple(
        FileViewMode.LIST,
        stringResource(R.string.settings_view_list),
        Icons.AutoMirrored.Outlined.ViewList,
      ),
      Triple(
        FileViewMode.GRID,
        stringResource(R.string.settings_view_grid),
        Icons.Outlined.GridView,
      ),
    )
  SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
    viewOptions.forEachIndexed { index, (mode, optionLabel, icon) ->
      SegmentedButton(
        selected = selectedMode == mode,
        onClick = { onSelectMode(mode) },
        shape = SegmentedButtonDefaults.itemShape(index = index, count = viewOptions.size),
        icon = {
          SegmentedButtonDefaults.Icon(active = selectedMode == mode) {
            Icon(imageVector = icon, contentDescription = null)
          }
        },
        modifier = Modifier.testTag("${testTagPrefix}_${mode.name}"),
      ) {
        Text(optionLabel, style = typography.bodyMedium, maxLines = 1)
      }
    }
  }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = typography.bodyMedium,
      color = colors.onSurfaceVariant,
    )
    Text(
      text = value,
      style = typography.labelMedium,
      color = colors.onSurface,
    )
  }
}
