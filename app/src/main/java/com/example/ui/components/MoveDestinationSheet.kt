package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.MoveConflictResolution
import com.example.data.StorageItem
import com.example.data.StorageRoot
import com.example.data.TransferMode
import com.example.ui.MoveConflictState
import com.example.ui.MovePickerUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveDestinationSheet(
  state: MovePickerUiState,
  storageRoots: List<StorageRoot>,
  onDismiss: () -> Unit,
  onSwitchRoot: (StorageRoot) -> Unit,
  onOpenFolder: (StorageItem) -> Unit,
  onNavigateBreadcrumb: (Int) -> Unit,
  onSelectDestination: () -> Unit,
  onBackFromConfirm: () -> Unit,
  onExecuteMove: (MoveConflictResolution) -> Unit,
  onDismissConflict: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val isCopy = state.mode == TransferMode.COPY

  val sourceSummary =
    if (state.sourceFiles.size == 1) {
      state.sourceFiles.first().displayName
    } else {
      stringResource(R.string.move_batch_count_format, state.sourceFiles.size)
    }

  ModalBottomSheet(
    onDismissRequest = { if (!state.isMoving) onDismiss() },
    sheetState = sheetState,
    containerColor = colors.surface,
    contentColor = colors.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 20.dp)
          .navigationBarsPadding(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (state.showConfirmStep && !state.isMoving) {
          IconButton(
            onClick = onBackFromConfirm,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back_to_picker),
            )
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              when {
                state.showConfirmStep && isCopy -> stringResource(R.string.copy_confirm_title)
                state.showConfirmStep -> stringResource(R.string.move_confirm_title)
                isCopy -> stringResource(R.string.copy_picker_title)
                else -> stringResource(R.string.move_picker_title)
              },
            style = typography.titleMedium,
            color = colors.onSurface,
          )
          val sourceLabel =
            if (isCopy) stringResource(R.string.copy_source_label)
            else stringResource(R.string.move_source_label)
          Text(
            text = "$sourceLabel: $sourceSummary",
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      AnimatedContent(
        targetState = Triple(state.isMoving, state.showConfirmStep, state.currentTargetNode.path),
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "MoveSheetStepTransition",
      ) { (isMoving, showConfirm, _) ->
        when {
          isMoving -> {
            MovingProgressSection(isCopy = isCopy, progress = state.moveProgress)
          }
          showConfirm -> {
            MoveConfirmationSection(
              state = state,
              isCopy = isCopy,
              sourceSummary = sourceSummary,
              onBack = onBackFromConfirm,
              onConfirmMove = { onExecuteMove(MoveConflictResolution.ASK) },
            )
          }
          else -> {
            FolderPickerSection(
              state = state,
              storageRoots = storageRoots,
              onSwitchRoot = onSwitchRoot,
              onOpenFolder = onOpenFolder,
              onNavigateBreadcrumb = onNavigateBreadcrumb,
              onSelectDestination = onSelectDestination,
              onDismiss = onDismiss,
            )
          }
        }
      }
    }
  }

  val conflict = state.conflictState
  if (conflict != null) {
    MoveConflictDialog(
      conflict = conflict,
      isCopy = isCopy,
      onAutoRename = { onExecuteMove(MoveConflictResolution.AUTO_RENAME) },
      onOverwrite = { onExecuteMove(MoveConflictResolution.OVERWRITE) },
      onCancel = onDismissConflict,
    )
  }
}

@Composable
private fun FolderPickerSection(
  state: MovePickerUiState,
  storageRoots: List<StorageRoot>,
  onSwitchRoot: (StorageRoot) -> Unit,
  onOpenFolder: (StorageItem) -> Unit,
  onNavigateBreadcrumb: (Int) -> Unit,
  onSelectDestination: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = Modifier.fillMaxWidth()) {
    if (storageRoots.size > 1) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        storageRoots.forEach { root ->
          val rootIcon =
            when {
              root.isCloud -> Icons.Rounded.Cloud
              root.isSaf -> Icons.Rounded.SdStorage
              else -> Icons.Rounded.PhoneAndroid
            }
          FilterChip(
            selected = root.path == state.pickerRoot.path,
            onClick = { onSwitchRoot(root) },
            leadingIcon = {
              Icon(
                imageVector = rootIcon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            label = { Text(root.displayName, style = typography.labelSmall) },
          )
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
    }

    Surface(
      color = colors.surfaceContainerLow,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        state.pickerBreadcrumbs.forEachIndexed { index, node ->
          val isCurrent = index == state.pickerBreadcrumbs.lastIndex
          Text(
            text = node.displayName,
            style = typography.labelLarge,
            color = if (isCurrent) colors.primary else colors.onSurfaceVariant,
            modifier =
              Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(enabled = !isCurrent) { onNavigateBreadcrumb(index) }
                .padding(horizontal = 8.dp, vertical = 6.dp),
          )
          if (!isCurrent) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              contentDescription = null,
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Box(
      modifier =
        Modifier.fillMaxWidth()
          .heightIn(min = 180.dp, max = 300.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(colors.surfaceContainerLow),
    ) {
      when {
        state.isLoadingFolders -> {
          CircularProgressIndicator(
            modifier = Modifier.align(Alignment.Center).size(28.dp),
            strokeWidth = 2.5.dp,
          )
        }
        state.pickerError != null -> {
          Text(
            text = state.pickerError,
            style = typography.bodyMedium,
            color = colors.error,
            modifier = Modifier.align(Alignment.Center).padding(16.dp),
          )
        }
        state.pickerFolders.isEmpty() -> {
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.Outlined.FolderOff,
              contentDescription = null,
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(32.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = stringResource(R.string.move_empty_subfolders),
              style = typography.bodyMedium,
              color = colors.onSurfaceVariant,
            )
          }
        }
        else -> {
          LazyColumn(
            contentPadding = PaddingValues(vertical = 6.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            items(state.pickerFolders, key = { it.path }) { folder ->
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { onOpenFolder(folder) }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("picker_folder_${folder.displayName}"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier =
                    Modifier.size(36.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .background(colors.primaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                  )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                  text = folder.displayName,
                  style = typography.titleSmall,
                  color = colors.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                  contentDescription = null,
                  tint = colors.onSurfaceVariant,
                )
              }
              HorizontalDivider(
                modifier = Modifier.padding(start = 62.dp, end = 14.dp),
                thickness = 0.5.dp,
                color = colors.outlineVariant,
              )
            }
          }
        }
      }
    }

    if (state.isInvalidTarget) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = stringResource(R.string.move_same_folder_hint),
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
    }

    Spacer(modifier = Modifier.height(16.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedButton(
        onClick = onDismiss,
        modifier = Modifier.weight(1f).height(48.dp).testTag("cancel_move_picker_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(stringResource(R.string.action_cancel))
      }

      Button(
        onClick = onSelectDestination,
        enabled = !state.isInvalidTarget && !state.isLoadingFolders,
        modifier = Modifier.weight(1.4f).height(48.dp).testTag("confirm_destination_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(stringResource(R.string.action_select_this_folder))
      }
    }
  }
}

@Composable
private fun MoveConfirmationSection(
  state: MovePickerUiState,
  isCopy: Boolean,
  sourceSummary: String,
  onBack: () -> Unit,
  onConfirmMove: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = Modifier.fillMaxWidth()) {
    Surface(
      color = colors.surfaceContainerLow,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
          Text(
            text =
              if (isCopy) stringResource(R.string.copy_confirm_from)
              else stringResource(R.string.move_confirm_from),
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "${state.sourceFolderName} / $sourceSummary",
            style = typography.bodyMedium,
            color = colors.onSurface,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          HorizontalDivider(modifier = Modifier.weight(1f), color = colors.outlineVariant)
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.padding(horizontal = 10.dp).size(18.dp),
          )
          HorizontalDivider(modifier = Modifier.weight(1f), color = colors.outlineVariant)
        }

        Column {
          Text(
            text =
              if (isCopy) stringResource(R.string.copy_confirm_to)
              else stringResource(R.string.move_confirm_to),
            style = typography.labelSmall,
            color = colors.primary,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = state.targetPathDisplay,
            style = typography.titleSmall,
            color = colors.onSurface,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(20.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedButton(
        onClick = onBack,
        modifier = Modifier.weight(1f).height(48.dp).testTag("back_to_picker_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(stringResource(R.string.action_back_to_picker))
      }

      Button(
        onClick = onConfirmMove,
        modifier = Modifier.weight(1.3f).height(48.dp).testTag("execute_move_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
          ),
      ) {
        Icon(
          imageVector =
            if (isCopy) Icons.Outlined.ContentCopy else Icons.AutoMirrored.Rounded.DriveFileMove,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            if (isCopy) stringResource(R.string.action_execute_copy)
            else stringResource(R.string.action_execute_move),
        )
      }
    }
  }
}

@Composable
private fun MovingProgressSection(isCopy: Boolean, progress: Float?) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
      text =
        if (isCopy) stringResource(R.string.copy_in_progress)
        else stringResource(R.string.move_in_progress),
      style = typography.titleSmall,
      color = colors.onSurface,
    )
    Spacer(modifier = Modifier.height(16.dp))
    if (progress != null) {
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = colors.primary,
        trackColor = colors.surfaceContainerHigh,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = "${(progress * 100).toInt()}%",
        style = typography.labelMedium,
        color = colors.onSurfaceVariant,
      )
    } else {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = colors.primary,
        trackColor = colors.surfaceContainerHigh,
      )
    }
  }
}

@Composable
private fun MoveConflictDialog(
  conflict: MoveConflictState,
  isCopy: Boolean,
  onAutoRename: () -> Unit,
  onOverwrite: () -> Unit,
  onCancel: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  AlertDialog(
    onDismissRequest = onCancel,
    icon = {
      Icon(
        imageVector = Icons.Rounded.WarningAmber,
        contentDescription = null,
        tint = colors.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.conflict_dialog_title),
        style = typography.titleMedium,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.conflict_dialog_message, conflict.existingFileName),
          style = typography.bodyMedium,
          color = colors.onSurfaceVariant,
        )

        Button(
          onClick = onAutoRename,
          modifier = Modifier.fillMaxWidth().testTag("conflict_auto_rename_button"),
          shape = RoundedCornerShape(12.dp),
        ) {
          Text(
            text = stringResource(R.string.conflict_action_auto_rename, conflict.suggestedRename),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        OutlinedButton(
          onClick = onOverwrite,
          modifier = Modifier.fillMaxWidth().testTag("conflict_overwrite_button"),
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
        ) {
          Text(
            text =
              if (isCopy) stringResource(R.string.conflict_action_overwrite_copy)
              else stringResource(R.string.conflict_action_overwrite),
          )
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(
        onClick = onCancel,
        modifier = Modifier.testTag("conflict_cancel_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
