package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.ConversionOptions
import com.example.data.ConversionSourceCategory
import com.example.data.ConversionTargetFormat
import com.example.data.FileFormatUtils
import com.example.data.ManagementCategory
import com.example.data.StorageItem
import com.example.ui.LocusUiState
import com.example.ui.components.ConversionConfiguratorPanel
import com.example.ui.components.ConvertPickerFilter
import com.example.ui.components.InAppConvertFilePickerSheet
import com.example.ui.theme.LocusMonoFamily

private data class PickerLaunchRequest(
  val initialFilter: ConvertPickerFilter,
  val replaceExisting: Boolean,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConvertScreen(
  uiState: LocusUiState,
  onRemoveWorkspaceItem: (StorageItem) -> Unit,
  onClearWorkspaceItems: () -> Unit,
  onStartConversion: (List<StorageItem>, ConversionTargetFormat, ConversionOptions) -> Unit,
  onCancelConversion: () -> Unit,
  onOpenOutputFile: (StorageItem) -> Unit,
  onOpenOutputLocation: (StorageItem) -> Unit,
  onSelectWorkspaceItems: (List<StorageItem>, Boolean) -> Unit = { _, _ -> },
  onLoadPickerDirectory: suspend (String) -> Result<List<StorageItem>> = { Result.success(emptyList()) },
  onLoadPickerCategoryFiles: suspend (ManagementCategory) -> Result<List<StorageItem>> = {
    Result.success(emptyList())
  },
  onSearchPickerAllStorage: (suspend (String) -> Result<List<StorageItem>>)? = null,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var pickerRequest by remember { mutableStateOf<PickerLaunchRequest?>(null) }

  val selectedTargets = uiState.convertWorkspaceTargets
  val lastResult = uiState.lastConversionResult

  Box(
    modifier = modifier.fillMaxSize().testTag("convert_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.fillMaxSize()
          .widthIn(max = 680.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Modern Hero Header Card
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(0.75.dp, colors.primary.copy(alpha = 0.24f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .background(
                Brush.linearGradient(
                  listOf(
                    colors.primaryContainer.copy(alpha = 0.68f),
                    colors.surfaceContainerLow,
                  ),
                ),
              )
              .padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier =
                Modifier.size(48.dp)
                  .clip(RoundedCornerShape(15.dp))
                  .background(colors.primary),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.Transform,
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(26.dp),
              )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = stringResource(R.string.convert_title),
                style = typography.titleLarge,
                color = colors.onSurface,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = stringResource(R.string.convert_screen_subtitle),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
            }
          }

          Button(
            onClick = {
              pickerRequest =
                PickerLaunchRequest(
                  initialFilter = ConvertPickerFilter.ALL,
                  replaceExisting = true,
                )
            },
            enabled = !uiState.isConverting,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("convert_pick_files_button"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.convert_pick_files_button),
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }

      if (selectedTargets.isNotEmpty()) {
        val totalSize = remember(selectedTargets) { selectedTargets.sumOf { it.sizeBytes ?: 0L } }
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = colors.surface,
          border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.7f)),
          modifier = Modifier.fillMaxWidth().testTag("convert_selected_card"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    stringResource(
                      R.string.convert_selected_files_header,
                      selectedTargets.size,
                      FileFormatUtils.formatFileSize(totalSize),
                    ),
                  style = typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = colors.onSurface,
                )
              }
              Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(
                  onClick = {
                    val inferredFilter =
                      when (selectedTargets.firstOrNull()?.let {
                        ConversionCapabilityAnalyzer.detectSourceCategory(it)
                      }) {
                        ConversionSourceCategory.IMAGE -> ConvertPickerFilter.IMAGE
                        ConversionSourceCategory.PDF,
                        ConversionSourceCategory.TEXT -> ConvertPickerFilter.DOCUMENT
                        ConversionSourceCategory.AUDIO -> ConvertPickerFilter.AUDIO
                        ConversionSourceCategory.VIDEO -> ConvertPickerFilter.VIDEO
                        null -> ConvertPickerFilter.ALL
                      }
                    pickerRequest =
                      PickerLaunchRequest(
                        initialFilter = inferredFilter,
                        replaceExisting = false,
                      )
                  },
                  enabled = !uiState.isConverting,
                  modifier = Modifier.testTag("convert_pick_more_button"),
                ) {
                  Text(stringResource(R.string.viewer_zip_add_files))
                }
                TextButton(
                  onClick = onClearWorkspaceItems,
                  enabled = !uiState.isConverting,
                  modifier = Modifier.testTag("convert_clear_button"),
                ) {
                  Text(stringResource(R.string.convert_clear_selection))
                }
              }
            }

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              selectedTargets.take(6).forEach { item ->
                InputChip(
                  selected = false,
                  onClick = {},
                  enabled = !uiState.isConverting,
                  label = {
                    Text(
                      text = item.displayName,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  trailingIcon = {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = stringResource(R.string.image_action_delete),
                      modifier =
                        Modifier.size(16.dp).clickable(enabled = !uiState.isConverting) {
                          onRemoveWorkspaceItem(item)
                        },
                    )
                  },
                )
              }
              if (selectedTargets.size > 6) {
                Text(
                  text = "+${selectedTargets.size - 6} 件",
                  style = typography.labelMedium,
                  color = colors.onSurfaceVariant,
                  modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 6.dp),
                )
              }
            }

            ConversionConfiguratorPanel(
              targets = selectedTargets,
              isConverting = uiState.isConverting,
              conversionProgress = uiState.conversionProgress,
              onStartConversion = { targetFormat, options ->
                onStartConversion(selectedTargets, targetFormat, options)
              },
              onCancelConversion = onCancelConversion,
              confirmButtonTestTag = "convert_workspace_start_button",
            )
          }
        }
      } else {
        // Clear 3-step guidance strip
        ConvertStepGuidanceRow()

        // Category quick-pick cards
        Text(
          text = stringResource(R.string.convert_category_cards_title),
          style = typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = colors.onBackground,
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ConvertCategoryQuickCard(
              title = stringResource(R.string.category_images),
              subtitle = stringResource(R.string.convert_cat_image_desc),
              formatTag = "IMG",
              icon = Icons.Outlined.Image,
              enabled = !uiState.isConverting,
              onClick = {
                pickerRequest =
                  PickerLaunchRequest(
                    initialFilter = ConvertPickerFilter.IMAGE,
                    replaceExisting = true,
                  )
              },
              modifier = Modifier.weight(1f).testTag("convert_quick_card_image"),
            )
            ConvertCategoryQuickCard(
              title = stringResource(R.string.category_documents),
              subtitle = stringResource(R.string.convert_cat_doc_desc),
              formatTag = "DOC",
              icon = Icons.Outlined.Description,
              enabled = !uiState.isConverting,
              onClick = {
                pickerRequest =
                  PickerLaunchRequest(
                    initialFilter = ConvertPickerFilter.DOCUMENT,
                    replaceExisting = true,
                  )
              },
              modifier = Modifier.weight(1f).testTag("convert_quick_card_doc"),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ConvertCategoryQuickCard(
              title = stringResource(R.string.category_audio),
              subtitle = stringResource(R.string.convert_cat_audio_desc),
              formatTag = "AUD",
              icon = Icons.Outlined.AudioFile,
              enabled = !uiState.isConverting,
              onClick = {
                pickerRequest =
                  PickerLaunchRequest(
                    initialFilter = ConvertPickerFilter.AUDIO,
                    replaceExisting = true,
                  )
              },
              modifier = Modifier.weight(1f).testTag("convert_quick_card_audio"),
            )
            ConvertCategoryQuickCard(
              title = stringResource(R.string.category_videos),
              subtitle = stringResource(R.string.convert_cat_video_desc),
              formatTag = "VID",
              icon = Icons.Outlined.VideoFile,
              enabled = !uiState.isConverting,
              onClick = {
                pickerRequest =
                  PickerLaunchRequest(
                    initialFilter = ConvertPickerFilter.VIDEO,
                    replaceExisting = true,
                  )
              },
              modifier = Modifier.weight(1f).testTag("convert_quick_card_video"),
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = colors.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = stringResource(R.string.convert_empty_hint),
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          )
        }
      }

      if (lastResult != null && lastResult.createdItems.isNotEmpty()) {
        val firstCreated = lastResult.createdItems.first()
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = colors.surfaceContainerLow,
          border = BorderStroke(0.75.dp, colors.primary.copy(alpha = 0.28f)),
          modifier = Modifier.fillMaxWidth().testTag("convert_last_result_card"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Surface(
                shape = CircleShape,
                color = colors.primaryContainer,
                modifier = Modifier.size(32.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              Text(
                text = stringResource(R.string.convert_last_result_title),
                style = typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
              )
            }

            val summary =
              when {
                lastResult.failedReasons.isNotEmpty() ->
                  stringResource(
                    R.string.convert_partial_failure_format,
                    lastResult.succeededCount,
                    lastResult.failedReasons.size,
                    lastResult.failedReasons.first(),
                  )
                lastResult.succeededCount == 1 ->
                  stringResource(R.string.convert_success_single_format, firstCreated.displayName)
                else ->
                  stringResource(
                    R.string.convert_success_batch_format,
                    lastResult.succeededCount,
                    lastResult.destinationFolderLabel,
                  )
              }
            Text(
              text = summary,
              style = typography.bodyMedium,
              color = colors.onSurface,
            )
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = colors.surface,
            ) {
              Text(
                text = lastResult.destinationFolderLabel,
                style = typography.labelSmall,
                fontFamily = LocusMonoFamily,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = { onOpenOutputFile(firstCreated) },
                modifier = Modifier.weight(1f).height(48.dp).testTag("convert_open_output_button"),
                shape = RoundedCornerShape(12.dp),
              ) {
                Text(
                  text = stringResource(R.string.convert_open_output_button),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (firstCreated.parentPath.isNotBlank()) {
                OutlinedButton(
                  onClick = { onOpenOutputLocation(firstCreated) },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("convert_open_folder_button"),
                  shape = RoundedCornerShape(12.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = stringResource(R.string.convert_open_folder_button),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }

  val activePickerRequest = pickerRequest
  if (activePickerRequest != null) {
    InAppConvertFilePickerSheet(
      storageRoots = uiState.storageRoots,
      initialRoot = uiState.activeRoot,
      initialBreadcrumbs = uiState.breadcrumbs,
      initialFilter = activePickerRequest.initialFilter,
      existingSelectedItems = selectedTargets,
      replaceExisting = activePickerRequest.replaceExisting,
      hasAllFilesAccess = uiState.hasPermission,
      onLoadDirectory = onLoadPickerDirectory,
      onLoadCategoryFiles = onLoadPickerCategoryFiles,
      onSearchAllStorage = onSearchPickerAllStorage,
      onConfirmSelection = { chosenItems ->
        pickerRequest = null
        onSelectWorkspaceItems(chosenItems, activePickerRequest.replaceExisting)
      },
      onDismiss = { pickerRequest = null },
    )
  }
}

@Composable
private fun ConvertStepGuidanceRow() {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = colors.surfaceContainerLow,
    border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      StepPill(number = "1", label = stringResource(R.string.convert_step_1_pick))
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
      )
      StepPill(number = "2", label = stringResource(R.string.convert_step_2_preview))
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
      )
      StepPill(number = "3", label = stringResource(R.string.convert_step_3_convert))
    }
  }
}

@Composable
private fun StepPill(
  number: String,
  label: String,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(
      modifier =
        Modifier.size(20.dp)
          .clip(CircleShape)
          .background(colors.primaryContainer),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = number,
        style = typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = colors.onPrimaryContainer,
      )
    }
    Text(
      text = label,
      style = typography.labelSmall,
      color = colors.onSurface,
      maxLines = 1,
    )
  }
}

@Composable
private fun ConvertCategoryQuickCard(
  title: String,
  subtitle: String,
  formatTag: String,
  icon: ImageVector,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    modifier =
      modifier
        .clip(RoundedCornerShape(20.dp))
        .clickable(enabled = enabled, onClick = onClick),
    shape = RoundedCornerShape(20.dp),
    color = colors.surfaceContainerLow,
    border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.65f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(40.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(colors.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(20.dp),
          )
        }
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = colors.surfaceContainerHigh,
        ) {
          Text(
            text = formatTag,
            style = typography.labelSmall,
            fontFamily = LocusMonoFamily,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
          )
        }
      }
      Text(
        text = title,
        style = typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subtitle,
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
        minLines = 2,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
