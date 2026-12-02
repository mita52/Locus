package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.FileViewMode
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.ui.LocusUiState
import com.example.ui.components.InstalledAppIconBadge

@Composable
fun InstalledAppsScreen(
  uiState: LocusUiState,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onOpenSettings: () -> Unit,
  onSearchChange: (String) -> Unit,
  onLaunchApp: (InstalledAppInfo) -> Unit,
  onOpenAppSystemSettings: (InstalledAppInfo) -> Unit,
  onOpenAppDetails: (InstalledAppInfo) -> Unit,
  onDismissAppDetails: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = Modifier.fillMaxSize().testTag("installed_apps_screen")) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("apps_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_navigate_up),
        )
      }
      Text(
        text = stringResource(R.string.category_apps),
        style = typography.titleMedium,
        color = colors.onBackground,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = stringResource(R.string.item_count_format, uiState.filteredInstalledApps.size),
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
      )
      IconButton(
        onClick = onRefresh,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("apps_refresh_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = stringResource(R.string.cd_refresh),
          tint = colors.onSurfaceVariant,
        )
      }
    }

    SearchBarInput(
      query = uiState.categorySearchQuery,
      onQueryChange = onSearchChange,
      placeholderText = stringResource(R.string.apps_search_placeholder),
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )

    // System apps filter status strip linking to Settings
    Surface(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp)
          .clip(RoundedCornerShape(12.dp))
          .clickable(onClick = onOpenSettings)
          .testTag("apps_system_filter_banner"),
      color = colors.surfaceContainerLow,
      shape = RoundedCornerShape(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            stringResource(
              if (uiState.appSettings.showSystemApps) {
                R.string.apps_system_shown_hint
              } else {
                R.string.apps_system_hidden_hint
              },
            ),
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        TextButton(
          onClick = onOpenSettings,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(stringResource(R.string.cd_settings), style = typography.labelMedium)
        }
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      val appsViewMode = uiState.appSettings.viewModeForCategory(ManagementCategory.APPS)
      val contentState =
        when {
          uiState.isLoadingInstalledApps -> "loading"
          uiState.categoryErrorMessage != null -> "error"
          uiState.filteredInstalledApps.isEmpty() -> "empty"
          appsViewMode == FileViewMode.GRID -> "grid"
          else -> "list"
        }
      AnimatedContent(
        targetState = contentState,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "InstalledAppsContentTransition",
      ) { state ->
        when (state) {
          "loading" -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(color = colors.primary, strokeWidth = 2.5.dp)
            }
          }
          "error" -> {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
              Text(
                text = uiState.categoryErrorMessage.orEmpty(),
                style = typography.bodyMedium,
                color = colors.error,
                textAlign = TextAlign.Center,
              )
            }
          }
          "empty" -> {
            AppsEmptyState(
              isSearch = uiState.categorySearchQuery.isNotBlank(),
            )
          }
          "grid" -> {
            LazyVerticalGrid(
              columns = GridCells.Adaptive(minSize = 156.dp),
              contentPadding = PaddingValues(12.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxSize().testTag("installed_apps_grid"),
            ) {
              items(uiState.filteredInstalledApps, key = { it.packageName }) { app ->
                InstalledAppGridCard(
                  app = app,
                  onClick = { onLaunchApp(app) },
                  onLaunch = { onLaunchApp(app) },
                  onOpenSystemSettings = { onOpenAppSystemSettings(app) },
                  onOpenDetails = { onOpenAppDetails(app) },
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("installed_apps_list"),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
              itemsIndexed(
                items = uiState.filteredInstalledApps,
                key = { _, app -> app.packageName },
              ) { index, app ->
                InstalledAppListRow(
                  app = app,
                  onClick = { onLaunchApp(app) },
                  onLaunch = { onLaunchApp(app) },
                  onOpenSystemSettings = { onOpenAppSystemSettings(app) },
                  onOpenDetails = { onOpenAppDetails(app) },
                  showDivider = index < uiState.filteredInstalledApps.lastIndex,
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
        }
      }
    }
  }

  val detailsApp = uiState.selectedAppDetails
  if (detailsApp != null) {
    InstalledAppDetailsBottomSheet(
      app = detailsApp,
      onDismiss = onDismissAppDetails,
      onLaunch = {
        onDismissAppDetails()
        onLaunchApp(detailsApp)
      },
      onOpenSystemSettings = {
        onDismissAppDetails()
        onOpenAppSystemSettings(detailsApp)
      },
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InstalledAppListRow(
  app: InstalledAppInfo,
  onClick: () -> Unit,
  onLaunch: () -> Unit,
  onOpenSystemSettings: () -> Unit,
  onOpenDetails: () -> Unit,
  showDivider: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var menuExpanded by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(14.dp))
          .combinedClickable(
            onClick = onClick,
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              menuExpanded = true
            },
          )
          .padding(horizontal = 12.dp, vertical = 12.dp)
          .testTag("installed_app_row_${app.packageName}"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      InstalledAppIconBadge(
        packageName = app.packageName,
        appName = app.appName,
        containerSize = 46.dp,
      )

      Spacer(modifier = Modifier.width(14.dp))

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = app.appName,
            style = typography.titleSmall,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (app.isSystemApp) {
            Text(
              text = stringResource(R.string.apps_badge_system),
              style = typography.labelSmall,
              color = colors.onSecondaryContainer,
              modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                  .background(colors.secondaryContainer)
                  .padding(horizontal = 6.dp, vertical = 1.dp),
            )
          }
        }

        Text(
          text = app.packageName,
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (!app.versionName.isNullOrBlank()) {
            Text(
              text = "v${app.versionName}",
              style = typography.labelSmall,
              color = colors.primary,
            )
          }
          if (app.apkSizeBytes != null) {
            Text(
              text = FileFormatUtils.formatFileSize(app.apkSizeBytes),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }

      AppOverflowMenu(
        app = app,
        expanded = menuExpanded,
        onOpenMenu = { menuExpanded = true },
        onDismiss = { menuExpanded = false },
        onLaunch = onLaunch,
        onOpenSystemSettings = onOpenSystemSettings,
        onOpenDetails = onOpenDetails,
      )
    }

    if (showDivider) {
      HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 12.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InstalledAppGridCard(
  app: InstalledAppInfo,
  onClick: () -> Unit,
  onLaunch: () -> Unit,
  onOpenSystemSettings: () -> Unit,
  onOpenDetails: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var menuExpanded by remember { mutableStateOf(false) }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .combinedClickable(
          onClick = onClick,
          onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            menuExpanded = true
          },
        )
        .testTag("installed_app_grid_${app.packageName}"),
    shape = RoundedCornerShape(16.dp),
    color = colors.surfaceContainer,
    tonalElevation = 1.dp,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f)),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        InstalledAppIconBadge(
          packageName = app.packageName,
          appName = app.appName,
          containerSize = 52.dp,
        )
        AppOverflowMenu(
          app = app,
          expanded = menuExpanded,
          onOpenMenu = { menuExpanded = true },
          onDismiss = { menuExpanded = false },
          onLaunch = onLaunch,
          onOpenSystemSettings = onOpenSystemSettings,
          onOpenDetails = onOpenDetails,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = app.appName,
        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 19.sp),
        color = colors.onSurface,
        maxLines = 2,
        minLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(modifier = Modifier.height(2.dp))

      Text(
        text = app.packageName,
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(modifier = Modifier.height(6.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (app.isSystemApp) {
          Text(
            text = stringResource(R.string.apps_badge_system),
            style = typography.labelSmall,
            color = colors.onSecondaryContainer,
            modifier =
              Modifier.clip(RoundedCornerShape(5.dp))
                .background(colors.secondaryContainer)
                .padding(horizontal = 5.dp, vertical = 1.dp),
          )
        } else if (!app.versionName.isNullOrBlank()) {
          Text(
            text = "v${app.versionName}",
            style = typography.labelSmall,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (app.apkSizeBytes != null) {
          Text(
            text = FileFormatUtils.formatFileSize(app.apkSizeBytes),
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun AppOverflowMenu(
  app: InstalledAppInfo,
  expanded: Boolean,
  onOpenMenu: () -> Unit,
  onDismiss: () -> Unit,
  onLaunch: () -> Unit,
  onOpenSystemSettings: () -> Unit,
  onOpenDetails: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Box {
    IconButton(
      onClick = onOpenMenu,
      modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
      Icon(
        imageVector = Icons.Rounded.MoreVert,
        contentDescription = stringResource(R.string.cd_more_actions),
        tint = colors.onSurfaceVariant,
      )
    }
    DropdownMenu(
      expanded = expanded,
      onDismissRequest = onDismiss,
    ) {
      if (app.hasLaunchIntent) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.apps_action_launch)) },
          leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
          onClick = {
            onDismiss()
            onLaunch()
          },
        )
      }
      DropdownMenuItem(
        text = { Text(stringResource(R.string.apps_action_system_info)) },
        leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
        onClick = {
          onDismiss()
          onOpenSystemSettings()
        },
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.action_view_details)) },
        leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
        onClick = {
          onDismiss()
          onOpenDetails()
        },
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstalledAppDetailsBottomSheet(
  app: InstalledAppInfo,
  onDismiss: () -> Unit,
  onLaunch: () -> Unit,
  onOpenSystemSettings: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val unavailable = stringResource(R.string.value_unavailable)

  val versionDisplay =
    if (!app.versionName.isNullOrBlank()) {
      "${app.versionName} (${app.versionCode})"
    } else {
      app.versionCode.toString()
    }
  val sizeDisplay =
    if (app.apkSizeBytes != null) {
      FileFormatUtils.formatFileSize(app.apkSizeBytes)
    } else {
      unavailable
    }
  val typeDisplay =
    stringResource(if (app.isSystemApp) R.string.apps_badge_system else R.string.apps_badge_user)
  val installedDate = FileFormatUtils.formatDateTime(app.installedTimeMillis) ?: unavailable
  val updatedDate = FileFormatUtils.formatDateTime(app.lastUpdateTimeMillis) ?: unavailable

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.surface,
    contentColor = colors.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding(),
    ) {
      Text(
        text = stringResource(R.string.apps_details_title),
        style = typography.labelMedium,
        color = colors.primary,
      )
      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        InstalledAppIconBadge(
          packageName = app.packageName,
          appName = app.appName,
          containerSize = 52.dp,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = app.appName,
            style = typography.titleMedium,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = app.packageName,
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(modifier = Modifier.height(20.dp))

      Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
          AppMetaRow(stringResource(R.string.apps_detail_package), app.packageName, mono = true)
          HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
          AppMetaRow(stringResource(R.string.apps_detail_version), versionDisplay, mono = true)
          HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
          AppMetaRow(stringResource(R.string.apps_detail_size), sizeDisplay, mono = true)
          HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
          AppMetaRow(stringResource(R.string.apps_detail_type), typeDisplay, mono = false)
          HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
          AppMetaRow(stringResource(R.string.apps_detail_installed), installedDate, mono = true)
          HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
          AppMetaRow(stringResource(R.string.apps_detail_updated), updatedDate, mono = true)
          if (!app.sourceApkPath.isNullOrBlank()) {
            HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
            AppMetaRow(stringResource(R.string.apps_detail_apk_path), app.sourceApkPath, mono = false)
          }
        }
      }

      Spacer(modifier = Modifier.height(20.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onOpenSystemSettings,
          modifier = Modifier.weight(1f).height(50.dp),
          shape = RoundedCornerShape(14.dp),
        ) {
          Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.apps_action_system_info), maxLines = 1)
        }

        if (app.hasLaunchIntent) {
          Button(
            onClick = onLaunch,
            modifier = Modifier.weight(1f).height(50.dp),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.OpenInNew,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.apps_action_launch), maxLines = 1)
          }
        }
      }
    }
  }
}

@Composable
private fun AppMetaRow(label: String, value: String, mono: Boolean) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = label,
      style = typography.bodySmall,
      color = colors.onSurfaceVariant,
      modifier = Modifier.width(104.dp),
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style = if (mono) typography.labelMedium else typography.bodyMedium,
      color = colors.onSurface,
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun AppsEmptyState(isSearch: Boolean) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier =
        Modifier.size(64.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(colors.surfaceContainerLow),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Outlined.Android,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(30.dp),
      )
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text =
        stringResource(
          if (isSearch) R.string.empty_search_title else R.string.apps_empty_title,
        ),
      style = typography.titleMedium,
      color = colors.onSurface,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text =
        stringResource(
          if (isSearch) R.string.empty_search_subtitle else R.string.apps_empty_subtitle,
        ),
      style = typography.bodyMedium,
      color = colors.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}
