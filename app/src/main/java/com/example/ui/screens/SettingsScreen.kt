package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.ViewList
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.FileViewMode

@Composable
fun SettingsScreen(
  settings: AppSettings,
  onSelectThemeMode: (AppThemeMode) -> Unit,
  onSelectViewMode: (FileViewMode) -> Unit,
  onToggleShowExtensions: (Boolean) -> Unit,
  onToggleShowSystemApps: (Boolean) -> Unit,
  onBack: () -> Unit,
) {
  BackHandler { onBack() }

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

              // File list view mode
              Text(
                text = stringResource(R.string.settings_view_mode_label),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(10.dp))
              val viewOptions =
                listOf(
                  Triple(
                    FileViewMode.LIST,
                    stringResource(R.string.settings_view_list),
                    Icons.Outlined.ViewList,
                  ),
                  Triple(
                    FileViewMode.GRID,
                    stringResource(R.string.settings_view_grid),
                    Icons.Outlined.GridView,
                  ),
                )
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                viewOptions.forEachIndexed { index, (mode, label, icon) ->
                  SegmentedButton(
                    selected = settings.viewMode == mode,
                    onClick = { onSelectViewMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = viewOptions.size),
                    icon = {
                      SegmentedButtonDefaults.Icon(active = settings.viewMode == mode) {
                        Icon(imageVector = icon, contentDescription = null)
                      }
                    },
                    modifier = Modifier.testTag("view_mode_option_${mode.name}"),
                  ) {
                    Text(label, style = typography.bodyMedium)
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
            text = stringResource(R.string.settings_section_about),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )

          Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
              AboutInfoRow(
                label = stringResource(R.string.settings_app_name_label),
                value = stringResource(R.string.app_name),
              )
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              AboutInfoRow(
                label = stringResource(R.string.settings_version_label),
                value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
              )
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              AboutInfoRow(
                label = stringResource(R.string.settings_storage_mode_label),
                value = stringResource(R.string.settings_storage_mode_value),
              )
            }
          }
        }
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
