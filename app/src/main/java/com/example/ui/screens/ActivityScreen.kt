package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ActivityActionType
import com.example.data.ActivityCategory
import com.example.data.ActivityLogEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ActivityFilterTab {
  ALL,
  FILE_OPS,
  EDITS,
  COLLECTIONS,
}

@Composable
fun ActivityScreen(
  logs: List<ActivityLogEntry>,
  backHandlerEnabled: Boolean = true,
  onClearLogs: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(enabled = backHandlerEnabled) { onBack() }

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var selectedFilter by remember { mutableStateOf(ActivityFilterTab.ALL) }
  var showClearConfirm by remember { mutableStateOf(false) }

  val filteredLogs =
    remember(logs, selectedFilter) {
      when (selectedFilter) {
        ActivityFilterTab.ALL -> logs
        ActivityFilterTab.FILE_OPS ->
          logs.filter {
            it.actionType.category == ActivityCategory.FILE_OPS ||
              it.actionType.category == ActivityCategory.STORAGE
          }
        ActivityFilterTab.EDITS -> logs.filter { it.actionType.category == ActivityCategory.EDIT }
        ActivityFilterTab.COLLECTIONS ->
          logs.filter { it.actionType.category == ActivityCategory.COLLECTION }
      }
    }

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("activity_screen"),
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
            modifier = Modifier.minimumInteractiveComponentSize().testTag("activity_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_up),
              tint = colors.onSurface,
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.activity_title),
              style = typography.titleLarge,
              color = colors.onBackground,
            )
            Text(
              text = stringResource(R.string.activity_subtitle),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
          if (logs.isNotEmpty()) {
            IconButton(
              onClick = { showClearConfirm = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("activity_clear_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteSweep,
                contentDescription = stringResource(R.string.activity_clear_action),
                tint = colors.onSurfaceVariant,
              )
            }
          }
        }

        Row(
          modifier =
            Modifier.fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = selectedFilter == ActivityFilterTab.ALL,
            onClick = { selectedFilter = ActivityFilterTab.ALL },
            label = { Text(stringResource(R.string.activity_filter_all)) },
            modifier = Modifier.testTag("activity_filter_all"),
          )
          FilterChip(
            selected = selectedFilter == ActivityFilterTab.FILE_OPS,
            onClick = { selectedFilter = ActivityFilterTab.FILE_OPS },
            label = { Text(stringResource(R.string.activity_filter_file_ops)) },
            modifier = Modifier.testTag("activity_filter_file_ops"),
          )
          FilterChip(
            selected = selectedFilter == ActivityFilterTab.EDITS,
            onClick = { selectedFilter = ActivityFilterTab.EDITS },
            label = { Text(stringResource(R.string.activity_filter_edits)) },
            modifier = Modifier.testTag("activity_filter_edits"),
          )
          FilterChip(
            selected = selectedFilter == ActivityFilterTab.COLLECTIONS,
            onClick = { selectedFilter = ActivityFilterTab.COLLECTIONS },
            label = { Text(stringResource(R.string.activity_filter_collections)) },
            modifier = Modifier.testTag("activity_filter_collections"),
          )
        }

        if (filteredLogs.isEmpty()) {
          Column(
            modifier = Modifier.fillMaxSize().padding(32.dp).testTag("activity_empty_state"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(
              modifier =
                Modifier.size(72.dp)
                  .clip(RoundedCornerShape(20.dp))
                  .background(colors.surfaceContainerHigh),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
              )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
              text = stringResource(R.string.activity_empty_title),
              style = typography.titleMedium,
              color = colors.onSurface,
              textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = stringResource(R.string.activity_empty_subtitle),
              style = typography.bodyMedium,
              color = colors.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("activity_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            items(filteredLogs, key = { it.id }) { entry ->
              ActivityLogRow(entry = entry)
            }
          }
        }
      }
    }
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text(stringResource(R.string.activity_clear_confirm_title)) },
      text = { Text(stringResource(R.string.activity_clear_confirm_message)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearConfirm = false
            onClearLogs()
          },
          colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
          modifier = Modifier.testTag("activity_clear_confirm_button"),
        ) {
          Text(stringResource(R.string.activity_clear_action))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirm = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
private fun ActivityLogRow(entry: ActivityLogEntry) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val (icon, tint, labelRes) = activityVisuals(entry.actionType)
  val formattedTime =
    remember(entry.timestampMillis) {
      SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(entry.timestampMillis))
    }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = colors.surfaceContainerLow,
    border = BorderStroke(0.5.dp, colors.outlineVariant),
    modifier = Modifier.fillMaxWidth().testTag("activity_item_${entry.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = tint,
          modifier = Modifier.size(21.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(labelRes),
            style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tint,
          )
          Text(
            text = formattedTime,
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }

        Text(
          text = entry.title,
          style = typography.titleSmall,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        if (entry.detail.isNotBlank()) {
          Text(
            text = entry.detail,
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun activityVisuals(
  actionType: ActivityActionType,
): Triple<ImageVector, Color, Int> {
  val colors = MaterialTheme.colorScheme
  return when (actionType) {
    ActivityActionType.CREATE_FILE ->
      Triple(Icons.Outlined.NoteAdd, colors.primary, R.string.activity_type_create_file)
    ActivityActionType.CREATE_FOLDER ->
      Triple(Icons.Outlined.CreateNewFolder, colors.primary, R.string.activity_type_create_folder)
    ActivityActionType.RENAME ->
      Triple(Icons.Outlined.DriveFileRenameOutline, colors.secondary, R.string.activity_type_rename)
    ActivityActionType.MOVE ->
      Triple(Icons.AutoMirrored.Rounded.DriveFileMove, colors.primary, R.string.activity_type_move)
    ActivityActionType.COPY ->
      Triple(Icons.Outlined.ContentCopy, colors.primary, R.string.activity_type_copy)
    ActivityActionType.MOVE_TO_TRASH ->
      Triple(Icons.Outlined.DeleteOutline, colors.error, R.string.activity_type_trash)
    ActivityActionType.RESTORE_FROM_TRASH ->
      Triple(Icons.Outlined.RestoreFromTrash, colors.tertiary, R.string.activity_type_restore)
    ActivityActionType.DELETE_PERMANENTLY ->
      Triple(Icons.Outlined.DeleteForever, colors.error, R.string.activity_type_delete)
    ActivityActionType.COMPRESS_ARCHIVE ->
      Triple(Icons.Outlined.FolderZip, colors.primary, R.string.activity_type_compress)
    ActivityActionType.EXTRACT_ARCHIVE ->
      Triple(Icons.Outlined.Unarchive, colors.primary, R.string.activity_type_extract)
    ActivityActionType.CONVERT_FILE ->
      Triple(Icons.Rounded.Transform, colors.primary, R.string.activity_type_convert)
    ActivityActionType.EDIT_IMAGE ->
      Triple(Icons.Outlined.Edit, colors.tertiary, R.string.activity_type_edit_image)
    ActivityActionType.EDIT_VIDEO ->
      Triple(Icons.Outlined.Edit, colors.tertiary, R.string.activity_type_edit_video)
    ActivityActionType.EDIT_TEXT ->
      Triple(Icons.Outlined.Edit, colors.tertiary, R.string.activity_type_edit_text)
    ActivityActionType.COLLECTION_CREATED ->
      Triple(
        Icons.Outlined.CollectionsBookmark,
        colors.primary,
        R.string.activity_type_collection_created,
      )
    ActivityActionType.COLLECTION_DELETED ->
      Triple(
        Icons.Outlined.DeleteOutline,
        colors.error,
        R.string.activity_type_collection_deleted,
      )
    ActivityActionType.COLLECTION_PINNED ->
      Triple(Icons.Rounded.PushPin, colors.primary, R.string.activity_type_collection_pinned)
    ActivityActionType.COLLECTION_UNPINNED ->
      Triple(Icons.Rounded.PushPin, colors.secondary, R.string.activity_type_collection_unpinned)
    ActivityActionType.COLLECTION_ITEM_ADDED ->
      Triple(Icons.Outlined.BookmarkAdd, colors.primary, R.string.activity_type_collection_added)
    ActivityActionType.COLLECTION_ITEM_REMOVED ->
      Triple(
        Icons.Outlined.BookmarkRemove,
        colors.secondary,
        R.string.activity_type_collection_removed,
      )
    ActivityActionType.STORAGE_CONNECTED ->
      Triple(Icons.Outlined.SdStorage, colors.tertiary, R.string.activity_type_storage_connected)
  }
}
