package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AnalysisFileType
import com.example.data.DuplicateFileGroup
import com.example.data.FileFormatUtils
import com.example.data.StorageAnalysisChartMode
import com.example.data.StorageAnalysisReport
import com.example.data.StorageItem
import com.example.ui.components.ExtensionBarChart
import com.example.ui.components.StorageChartSegment
import com.example.ui.components.StorageDonutPieChart
import com.example.ui.components.StorageItemBadge
import com.example.ui.components.extensionChartPaletteColor

@Composable
fun LargeFilesContent(
  files: List<StorageItem>,
  onOpenFile: (StorageItem) -> Unit,
  onFileDetails: (StorageItem) -> Unit,
  onMoveToTrash: (List<StorageItem>) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var minThresholdBytes by remember { mutableLongStateOf(0L) }

  val filteredFiles =
    remember(files, minThresholdBytes) {
      if (minThresholdBytes <= 0L) files
      else files.filter { (it.sizeBytes ?: 0L) >= minThresholdBytes }
    }

  val filterOptions =
    listOf(
      0L to stringResource(R.string.storage_analysis_filter_all),
      10L * 1024L * 1024L to stringResource(R.string.storage_analysis_filter_10mb),
      50L * 1024L * 1024L to stringResource(R.string.storage_analysis_filter_50mb),
      100L * 1024L * 1024L to stringResource(R.string.storage_analysis_filter_100mb),
    )

  Column(modifier = Modifier.fillMaxSize().testTag("storage_large_files_screen")) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      filterOptions.forEach { (threshold, label) ->
        FilterChip(
          selected = minThresholdBytes == threshold,
          onClick = { minThresholdBytes = threshold },
          label = { Text(label) },
          modifier = Modifier.testTag("large_files_filter_$threshold"),
        )
      }
    }

    if (filteredFiles.isEmpty()) {
      AnalysisEmptyState(
        icon = Icons.Rounded.Storage,
        title = stringResource(R.string.storage_analysis_large_empty_title),
        subtitle = stringResource(R.string.storage_analysis_large_empty_subtitle),
      )
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("storage_large_files_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(filteredFiles, key = { it.path }) { item ->
          AnalysisFileCardRow(
            item = item,
            onOpenFile = { onOpenFile(item) },
            onFileDetails = { onFileDetails(item) },
            onMoveToTrash = { onMoveToTrash(listOf(item)) },
            badgeText = FileFormatUtils.formatFileSize(item.sizeBytes ?: 0L),
            subtitle = item.parentPath.ifBlank { item.path },
          )
        }
      }
    }
  }
}

@Composable
fun DuplicateFilesContent(
  groups: List<DuplicateFileGroup>,
  reclaimableBytes: Long,
  onOpenFile: (StorageItem) -> Unit,
  onFileDetails: (StorageItem) -> Unit,
  onMoveToTrash: (List<StorageItem>) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = Modifier.fillMaxSize().testTag("storage_duplicates_screen")) {
    if (groups.isEmpty()) {
      AnalysisEmptyState(
        icon = Icons.Rounded.CheckCircleOutline,
        title = stringResource(R.string.storage_analysis_duplicates_empty_title),
        subtitle = stringResource(R.string.storage_analysis_duplicates_empty_subtitle),
      )
    } else {
      Surface(
        color = colors.tertiaryContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.FileCopy,
            contentDescription = null,
            tint = colors.onTertiaryContainer,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text =
              stringResource(
                R.string.storage_analysis_duplicates_banner_format,
                groups.size,
                FileFormatUtils.formatFileSize(reclaimableBytes),
              ),
            style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = colors.onTertiaryContainer,
          )
        }
      }

      LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("storage_duplicates_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        items(groups, key = { it.contentHash }) { group ->
          DuplicateGroupCard(
            group = group,
            onOpenFile = onOpenFile,
            onFileDetails = onFileDetails,
            onMoveToTrash = onMoveToTrash,
          )
        }
      }
    }
  }
}

@Composable
private fun DuplicateGroupCard(
  group: DuplicateFileGroup,
  onOpenFile: (StorageItem) -> Unit,
  onFileDetails: (StorageItem) -> Unit,
  onMoveToTrash: (List<StorageItem>) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    color = colors.surfaceContainerLow,
    shape = RoundedCornerShape(18.dp),
    border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.65f)),
    modifier = Modifier.fillMaxWidth().testTag("duplicate_group_${group.contentHash}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            stringResource(
              R.string.storage_analysis_duplicate_group_format,
              group.files.size,
              FileFormatUtils.formatFileSize(group.sizeBytes),
              FileFormatUtils.formatFileSize(group.wastedBytes),
            ),
          style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = colors.primary,
          modifier = Modifier.weight(1f),
        )
        if (group.files.size > 1) {
          TextButton(
            onClick = { onMoveToTrash(group.files.drop(1)) },
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("trash_duplicate_group_${group.contentHash}"),
          ) {
            Text(
              text = stringResource(R.string.storage_analysis_trash_duplicates_except_first),
              style = typography.labelMedium,
              color = colors.error,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      group.files.forEachIndexed { index, item ->
        if (index > 0) {
          HorizontalDivider(
            color = colors.outlineVariant.copy(alpha = 0.4f),
            modifier = Modifier.padding(vertical = 4.dp),
          )
        }
        AnalysisFileInlineRow(
          item = item,
          onOpenFile = { onOpenFile(item) },
          onFileDetails = { onFileDetails(item) },
          onMoveToTrash = { onMoveToTrash(listOf(item)) },
        )
      }
    }
  }
}

@Composable
fun FormatTypePickerContent(
  report: StorageAnalysisReport,
  onSelectType: (AnalysisFileType) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("storage_format_picker_screen"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Text(
        text = stringResource(R.string.storage_analysis_format_picker_subtitle),
        style = typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
      )
    }

    items(AnalysisFileType.entries, key = { it.name }) { type ->
      val summary = report.fileTypeSummaries[type]
      val count = summary?.fileCount ?: 0
      val totalBytes = summary?.totalBytes ?: 0L
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.55f)),
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onSelectType(type) }
            .minimumInteractiveComponentSize()
            .testTag("analysis_type_card_${type.name.lowercase()}"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.primaryContainer.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = analysisTypeIcon(type),
              contentDescription = null,
              tint = colors.primary,
              modifier = Modifier.size(22.dp),
            )
          }
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = analysisTypeLabel(type),
              style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text =
                stringResource(
                  R.string.storage_analysis_type_summary_format,
                  count,
                  FileFormatUtils.formatFileSize(totalBytes),
                ),
              style = typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatExtensionChartContent(
  fileType: AnalysisFileType,
  report: StorageAnalysisReport,
  chartMode: StorageAnalysisChartMode,
  onSelectChartMode: (StorageAnalysisChartMode) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val summary = report.fileTypeSummaries[fileType]
  val extensions = summary?.extensions.orEmpty()
  val totalBytes = summary?.totalBytes ?: 0L
  val fileCount = summary?.fileCount ?: 0

  val pieSegments =
    remember(extensions, colors) {
      extensions.mapIndexed { idx, stat ->
        StorageChartSegment(
          key = stat.extensionLabel,
          label = stat.extensionLabel,
          bytes = stat.totalBytes,
          count = stat.fileCount,
          percentage = stat.sizePercentage,
          color = extensionChartPaletteColor(idx, colors),
          subtitle = "${stat.fileCount} 件",
        )
      }
    }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("storage_format_chart_screen"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth(),
      ) {
        SegmentedButton(
          selected = chartMode == StorageAnalysisChartMode.PIE,
          onClick = { onSelectChartMode(StorageAnalysisChartMode.PIE) },
          shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
          icon = {
            Icon(
              imageVector = Icons.Rounded.PieChart,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          },
          modifier = Modifier.testTag("format_chart_mode_pie"),
        ) {
          Text(stringResource(R.string.storage_analysis_chart_pie))
        }
        SegmentedButton(
          selected = chartMode == StorageAnalysisChartMode.BAR,
          onClick = { onSelectChartMode(StorageAnalysisChartMode.BAR) },
          shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
          icon = {
            Icon(
              imageVector = Icons.Rounded.BarChart,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          },
          modifier = Modifier.testTag("format_chart_mode_bar"),
        ) {
          Text(stringResource(R.string.storage_analysis_chart_bar))
        }
      }
    }

    if (extensions.isEmpty()) {
      item {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp)) {
          AnalysisEmptyState(
            icon = analysisTypeIcon(fileType),
            title = stringResource(R.string.storage_analysis_extension_empty_title),
            subtitle = stringResource(R.string.storage_analysis_extension_empty_subtitle),
          )
        }
      }
    } else {
      item {
        Surface(
          color = colors.surfaceContainerLow,
          shape = RoundedCornerShape(20.dp),
          border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            if (chartMode == StorageAnalysisChartMode.PIE) {
              StorageDonutPieChart(
                segments = pieSegments,
                centerTitle = FileFormatUtils.formatFileSize(totalBytes),
                centerSubtitle = stringResource(R.string.storage_analysis_file_count_format, fileCount),
                chartTag = "storage_extension_pie_chart",
              )
            } else {
              Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column {
                  Text(
                    text = stringResource(R.string.storage_analysis_total_size_label),
                    style = typography.labelMedium,
                    color = colors.onSurfaceVariant,
                  )
                  Text(
                    text = FileFormatUtils.formatFileSize(totalBytes),
                    style = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                  )
                }
                Surface(
                  color = colors.primaryContainer,
                  shape = RoundedCornerShape(999.dp),
                ) {
                  Text(
                    text = stringResource(R.string.storage_analysis_file_count_format, fileCount),
                    style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  )
                }
              }
              ExtensionBarChart(stats = extensions)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AnalysisFileCardRow(
  item: StorageItem,
  subtitle: String,
  badgeText: String,
  onOpenFile: () -> Unit,
  onFileDetails: () -> Unit,
  onMoveToTrash: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var menuExpanded by remember { mutableStateOf(false) }

  Surface(
    color = colors.surfaceContainerLow,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.55f)),
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onOpenFile),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      StorageItemBadge(item = item)
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.displayName,
          style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Surface(
        color = colors.secondaryContainer,
        shape = RoundedCornerShape(8.dp),
      ) {
        Text(
          text = badgeText,
          style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = colors.onSecondaryContainer,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
      Box {
        IconButton(
          onClick = { menuExpanded = true },
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = stringResource(R.string.cd_more_actions),
            tint = colors.onSurfaceVariant,
          )
        }
        DropdownMenu(
          expanded = menuExpanded,
          onDismissRequest = { menuExpanded = false },
        ) {
          DropdownMenuItem(
            text = { Text(stringResource(R.string.action_open_with)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onOpenFile()
            },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.action_view_details)) },
            leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onFileDetails()
            },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.action_move_to_trash), color = colors.error) },
            leadingIcon = {
              Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = colors.error,
              )
            },
            onClick = {
              menuExpanded = false
              onMoveToTrash()
            },
          )
        }
      }
    }
  }
}

@Composable
private fun AnalysisFileInlineRow(
  item: StorageItem,
  onOpenFile: () -> Unit,
  onFileDetails: () -> Unit,
  onMoveToTrash: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var menuExpanded by remember { mutableStateOf(false) }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onOpenFile)
        .padding(vertical = 6.dp, horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    StorageItemBadge(item = item, containerSize = 40.dp, iconSize = 20.dp)
    Spacer(modifier = Modifier.width(10.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = item.displayName,
        style = typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = item.parentPath.ifBlank { item.path },
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Box {
      IconButton(
        onClick = { menuExpanded = true },
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Icon(
          imageVector = Icons.Rounded.MoreVert,
          contentDescription = stringResource(R.string.cd_more_actions),
          tint = colors.onSurfaceVariant,
        )
      }
      DropdownMenu(
        expanded = menuExpanded,
        onDismissRequest = { menuExpanded = false },
      ) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.action_view_details)) },
          leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
          onClick = {
            menuExpanded = false
            onFileDetails()
          },
        )
        DropdownMenuItem(
          text = { Text(stringResource(R.string.action_move_to_trash), color = colors.error) },
          leadingIcon = {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.error)
          },
          onClick = {
            menuExpanded = false
            onMoveToTrash()
          },
        )
      }
    }
  }
}

@Composable
fun AnalysisEmptyState(
  icon: ImageVector,
  title: String,
  subtitle: String,
) {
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
        imageVector = icon,
        contentDescription = null,
        tint = colors.primary,
        modifier = Modifier.size(30.dp),
      )
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = title,
      style = typography.titleMedium,
      color = colors.onSurface,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = subtitle,
      style = typography.bodyMedium,
      color = colors.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
fun analysisTypeLabel(type: AnalysisFileType): String =
  when (type) {
    AnalysisFileType.VIDEO -> stringResource(R.string.analysis_type_video)
    AnalysisFileType.IMAGE -> stringResource(R.string.analysis_type_image)
    AnalysisFileType.AUDIO -> stringResource(R.string.analysis_type_audio)
    AnalysisFileType.DOCUMENT -> stringResource(R.string.analysis_type_document)
    AnalysisFileType.ARCHIVE -> stringResource(R.string.analysis_type_archive)
    AnalysisFileType.OTHER -> stringResource(R.string.analysis_type_other)
  }

fun analysisTypeIcon(type: AnalysisFileType): ImageVector =
  when (type) {
    AnalysisFileType.VIDEO -> Icons.Outlined.VideoFile
    AnalysisFileType.IMAGE -> Icons.Outlined.Image
    AnalysisFileType.AUDIO -> Icons.Outlined.AudioFile
    AnalysisFileType.DOCUMENT -> Icons.Outlined.Description
    AnalysisFileType.ARCHIVE -> Icons.Outlined.FolderZip
    AnalysisFileType.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
  }
