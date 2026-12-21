package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.StorageAnalysisChartMode
import com.example.data.StorageAnalysisDestination
import com.example.data.StorageAnalysisReport
import com.example.data.StorageItem
import com.example.data.StorageSliceCategory
import com.example.ui.components.RefreshIconButton
import com.example.ui.components.StorageChartSegment
import com.example.ui.components.StorageDonutPieChart
import com.example.ui.components.storageSliceChartColor
import kotlin.math.roundToInt

@Composable
fun StorageAnalysisScreen(
  hasPermission: Boolean,
  report: StorageAnalysisReport?,
  isLoading: Boolean,
  errorMessage: String?,
  destination: StorageAnalysisDestination,
  chartMode: StorageAnalysisChartMode,
  backHandlerEnabled: Boolean = true,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onRequestPermission: () -> Unit,
  onRequestUsageAccess: () -> Unit = {},
  onNavigate: (StorageAnalysisDestination) -> Unit,
  onSelectChartMode: (StorageAnalysisChartMode) -> Unit,
  onOpenFile: (StorageItem) -> Unit,
  onFileDetails: (StorageItem) -> Unit,
  onMoveToTrash: (List<StorageItem>) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(enabled = backHandlerEnabled) { onBack() }

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val titleText =
    when (destination) {
      StorageAnalysisDestination.Overview -> stringResource(R.string.storage_analysis_title)
      StorageAnalysisDestination.LargeFiles -> stringResource(R.string.storage_analysis_large_files_title)
      StorageAnalysisDestination.DuplicateFiles -> stringResource(R.string.storage_analysis_duplicates_title)
      StorageAnalysisDestination.FormatTypePicker ->
        stringResource(R.string.storage_analysis_format_picker_title)
      is StorageAnalysisDestination.FormatExtensionChart ->
        stringResource(
          R.string.storage_analysis_chart_title_format,
          analysisTypeLabel(destination.fileType),
        )
    }

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("storage_analysis_screen"),
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBack,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("storage_analysis_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_up),
              tint = colors.onSurface,
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = titleText,
            style = typography.titleLarge,
            color = colors.onBackground,
            modifier = Modifier.weight(1f),
          )
          RefreshIconButton(
            isRefreshing = isLoading,
            onClick = onRefresh,
            contentDescription = stringResource(R.string.storage_analysis_refresh_cd),
            modifier = Modifier.testTag("storage_analysis_refresh_button"),
          )
        }

        AnimatedVisibility(
          visible = isLoading && report != null,
          enter = expandVertically(tween(160)) + fadeIn(tween(140)),
          exit = shrinkVertically(tween(140)) + fadeOut(tween(120)),
        ) {
          LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(2.dp),
          )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          when {
            isLoading && report == null -> {
              Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                  text = stringResource(R.string.storage_analysis_scanning),
                  style = typography.bodyMedium,
                  color = colors.onSurfaceVariant,
                )
              }
            }
            errorMessage != null && report == null -> {
              Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = errorMessage,
                  style = typography.bodyMedium,
                  color = colors.error,
                  textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onRefresh, shape = RoundedCornerShape(12.dp)) {
                  Text(stringResource(R.string.retry_action))
                }
              }
            }
            !hasPermission && (report == null || report.totalBytes == 0L) -> {
              StorageAnalysisPermissionState(onRequestPermission = onRequestPermission)
            }
            else -> {
              val activeReport = report ?: StorageAnalysisReport.EMPTY
              AnimatedContent(
                targetState = destination,
                transitionSpec = {
                  val depthTarget = destinationDepth(targetState)
                  val depthInitial = destinationDepth(initialState)
                  if (depthTarget >= depthInitial) {
                    (slideInHorizontally(tween(220)) { it / 5 } + fadeIn(tween(180))) togetherWith
                      (slideOutHorizontally(tween(180)) { -it / 6 } + fadeOut(tween(140)))
                  } else {
                    (slideInHorizontally(tween(220)) { -it / 5 } + fadeIn(tween(180))) togetherWith
                      (slideOutHorizontally(tween(180)) { it / 6 } + fadeOut(tween(140)))
                  }
                },
                label = "StorageAnalysisDestinationTransition",
                modifier = Modifier.fillMaxSize(),
              ) { dest ->
                when (dest) {
                  StorageAnalysisDestination.Overview -> {
                    StorageAnalysisOverviewContent(
                      hasPermission = hasPermission,
                      report = activeReport,
                      onRequestPermission = onRequestPermission,
                      onRequestUsageAccess = onRequestUsageAccess,
                      onNavigate = onNavigate,
                    )
                  }
                  StorageAnalysisDestination.LargeFiles -> {
                    LargeFilesContent(
                      files = activeReport.largeFiles,
                      onOpenFile = onOpenFile,
                      onFileDetails = onFileDetails,
                      onMoveToTrash = onMoveToTrash,
                    )
                  }
                  StorageAnalysisDestination.DuplicateFiles -> {
                    DuplicateFilesContent(
                      groups = activeReport.duplicateGroups,
                      reclaimableBytes = activeReport.totalReclaimableDuplicateBytes,
                      onOpenFile = onOpenFile,
                      onFileDetails = onFileDetails,
                      onMoveToTrash = onMoveToTrash,
                    )
                  }
                  StorageAnalysisDestination.FormatTypePicker -> {
                    FormatTypePickerContent(
                      report = activeReport,
                      onSelectType = { fileType ->
                        onNavigate(StorageAnalysisDestination.FormatExtensionChart(fileType))
                      },
                    )
                  }
                  is StorageAnalysisDestination.FormatExtensionChart -> {
                    FormatExtensionChartContent(
                      fileType = dest.fileType,
                      report = activeReport,
                      chartMode = chartMode,
                      onSelectChartMode = onSelectChartMode,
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
}

private fun destinationDepth(destination: StorageAnalysisDestination): Int =
  when (destination) {
    StorageAnalysisDestination.Overview -> 0
    StorageAnalysisDestination.LargeFiles,
    StorageAnalysisDestination.DuplicateFiles,
    StorageAnalysisDestination.FormatTypePicker -> 1
    is StorageAnalysisDestination.FormatExtensionChart -> 2
  }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageAnalysisOverviewContent(
  hasPermission: Boolean,
  report: StorageAnalysisReport,
  onRequestPermission: () -> Unit,
  onRequestUsageAccess: () -> Unit,
  onNavigate: (StorageAnalysisDestination) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val systemLabel = stringResource(R.string.storage_slice_system)
  val appsLabel = stringResource(R.string.storage_slice_apps)
  val videoLabel = stringResource(R.string.storage_slice_video)
  val imageLabel = stringResource(R.string.storage_slice_image)
  val audioLabel = stringResource(R.string.storage_slice_audio)
  val documentLabel = stringResource(R.string.storage_slice_document)
  val otherLabel = stringResource(R.string.storage_slice_other)
  val freeLabel = stringResource(R.string.storage_slice_free)

  val segments =
    remember(report, colors) {
      report.slices.map { slice ->
        val label =
          when (slice.category) {
            StorageSliceCategory.SYSTEM -> systemLabel
            StorageSliceCategory.APPS -> appsLabel
            StorageSliceCategory.VIDEO -> videoLabel
            StorageSliceCategory.IMAGE -> imageLabel
            StorageSliceCategory.AUDIO -> audioLabel
            StorageSliceCategory.DOCUMENT -> documentLabel
            StorageSliceCategory.OTHER -> otherLabel
            StorageSliceCategory.FREE -> freeLabel
          }
        val subtitle =
          if (slice.fileCount > 0) "${slice.fileCount} 件"
          else ""
        StorageChartSegment(
          key = slice.category.name,
          label = label,
          bytes = slice.bytes,
          count = slice.fileCount,
          percentage = slice.percentage,
          color = storageSliceChartColor(slice.category, colors),
          subtitle = subtitle,
        )
      }
    }

  val usedPercent =
    if (report.totalBytes > 0L) {
      ((report.usedBytes.toDouble() / report.totalBytes.toDouble()) * 100.0).roundToInt()
    } else {
      0
    }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("storage_analysis_overview"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    if (!hasPermission) {
      item {
        Surface(
          color = colors.errorContainer.copy(alpha = 0.72f),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.AdminPanelSettings,
              contentDescription = null,
              tint = colors.onErrorContainer,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = stringResource(R.string.storage_analysis_permission_subtitle),
              style = typography.labelMedium,
              color = colors.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onRequestPermission,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Text(stringResource(R.string.storage_grant_short), color = colors.onErrorContainer)
            }
          }
        }
      }
    }

    if (!report.hasUsageStatsPermission) {
      item {
        Surface(
          color = colors.secondaryContainer.copy(alpha = 0.72f),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("storage_usage_access_card"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.AdminPanelSettings,
              contentDescription = null,
              tint = colors.onSecondaryContainer,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.storage_analysis_usage_access_title),
                style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSecondaryContainer,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = stringResource(R.string.storage_analysis_usage_access_subtitle),
                style = typography.labelSmall,
                color = colors.onSecondaryContainer.copy(alpha = 0.85f),
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
              onClick = onRequestUsageAccess,
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("storage_usage_access_button"),
            ) {
              Text(
                text = stringResource(R.string.storage_analysis_usage_access_cta),
                color = colors.onSecondaryContainer,
              )
            }
          }
        }
      }
    }

    item {
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = stringResource(R.string.storage_analysis_overview_pie_title),
              style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = colors.onSurface,
            )
            Text(
              text =
                stringResource(
                  R.string.storage_analysis_used_summary_format,
                  FileFormatUtils.formatFileSize(report.usedBytes),
                  FileFormatUtils.formatFileSize(report.totalBytes),
                ),
              style = typography.labelMedium,
              color = colors.onSurfaceVariant,
            )
          }

          Spacer(modifier = Modifier.height(16.dp))

          StorageDonutPieChart(
            segments = segments,
            centerTitle = "$usedPercent%",
            centerSubtitle =
              stringResource(
                R.string.storage_analysis_free_format,
                FileFormatUtils.formatFileSize(report.availableBytes),
              ),
            chartTag = "storage_overview_pie_chart",
          )

          Spacer(modifier = Modifier.height(14.dp))

          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              color = colors.surfaceContainerHighest.copy(alpha = 0.65f),
              shape = RoundedCornerShape(10.dp),
            ) {
              Text(
                text =
                  stringResource(
                    R.string.storage_analysis_scanned_files_format,
                    report.scannedFileCount,
                    FileFormatUtils.formatFileSize(report.scannedFilesTotalBytes),
                  ),
                style = typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
            if (report.trashCount > 0) {
              Surface(
                color = colors.surfaceContainerHighest.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("storage_analysis_trash_summary"),
              ) {
                Text(
                  text =
                    stringResource(
                      R.string.storage_analysis_trash_format,
                      report.trashCount,
                      FileFormatUtils.formatFileSize(report.trashBytes),
                    ),
                  style = typography.labelSmall,
                  color = colors.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }
          }
        }
      }
    }

    item {
      Text(
        text = stringResource(R.string.storage_analysis_tools_section),
        style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
      )
    }

    item {
      AnalysisActionCard(
        icon = Icons.Outlined.Storage,
        accentColor = colors.primary,
        title = stringResource(R.string.storage_analysis_large_files_title),
        subtitle = stringResource(R.string.storage_analysis_large_files_desc),
        badge =
          stringResource(
            R.string.storage_analysis_large_files_count_format,
            report.largeFiles.size,
          ),
        onClick = { onNavigate(StorageAnalysisDestination.LargeFiles) },
        testTag = "storage_analysis_large_files_button",
      )
    }

    item {
      AnalysisActionCard(
        icon = Icons.Outlined.FileCopy,
        accentColor = colors.tertiary,
        title = stringResource(R.string.storage_analysis_duplicates_title),
        subtitle = stringResource(R.string.storage_analysis_duplicates_desc),
        badge =
          stringResource(
            R.string.storage_analysis_duplicates_summary_format,
            report.duplicateGroups.size,
            FileFormatUtils.formatFileSize(report.totalReclaimableDuplicateBytes),
          ),
        onClick = { onNavigate(StorageAnalysisDestination.DuplicateFiles) },
        testTag = "storage_analysis_duplicates_button",
      )
    }

    item {
      AnalysisActionCard(
        icon = Icons.Outlined.DonutLarge,
        accentColor = colors.secondary,
        title = stringResource(R.string.storage_analysis_format_ratio_title),
        subtitle = stringResource(R.string.storage_analysis_format_ratio_desc),
        badge = null,
        onClick = { onNavigate(StorageAnalysisDestination.FormatTypePicker) },
        testTag = "storage_analysis_format_ratio_button",
      )
    }
  }
}

@Composable
private fun AnalysisActionCard(
  icon: ImageVector,
  accentColor: Color,
  title: String,
  subtitle: String,
  badge: String?,
  onClick: () -> Unit,
  testTag: String,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    color = colors.surfaceContainerLow,
    shape = RoundedCornerShape(18.dp),
    border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.55f)),
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .clickable(onClick = onClick)
        .minimumInteractiveComponentSize()
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.size(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accentColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(24.dp),
        )
      }
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = colors.onSurface,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
        if (!badge.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(6.dp))
          Surface(
            color = accentColor.copy(alpha = 0.12f),
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = badge,
              style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = accentColor,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
          }
        }
      }
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun StorageAnalysisPermissionState(onRequestPermission: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier =
        Modifier.size(72.dp)
          .clip(RoundedCornerShape(20.dp))
          .background(colors.primaryContainer),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Outlined.PieChart,
        contentDescription = null,
        tint = colors.primary,
        modifier = Modifier.size(34.dp),
      )
    }
    Spacer(modifier = Modifier.height(18.dp))
    Text(
      text = stringResource(R.string.storage_analysis_permission_title),
      style = typography.titleLarge,
      color = colors.onBackground,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = stringResource(R.string.storage_analysis_permission_subtitle),
      style = typography.bodyMedium,
      color = colors.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(22.dp))
    Button(
      onClick = onRequestPermission,
      shape = RoundedCornerShape(14.dp),
      modifier =
        Modifier.height(48.dp).testTag("storage_analysis_grant_permission_button"),
    ) {
      Text(stringResource(R.string.action_grant_all_files))
    }
  }
}
