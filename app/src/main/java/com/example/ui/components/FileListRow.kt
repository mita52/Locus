package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.data.ViewerType

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListRow(
  item: StorageItem,
  showExtension: Boolean,
  isSelectionMode: Boolean,
  isSelected: Boolean,
  isContextMenuExpanded: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  onMoreClick: () -> Unit,
  onDismissContextMenu: () -> Unit,
  onActionCopy: () -> Unit,
  onActionRename: () -> Unit,
  onActionMove: () -> Unit,
  onActionMoveToTrash: () -> Unit,
  onActionOpenWith: () -> Unit,
  onActionViewDetails: () -> Unit,
  onActionShare: () -> Unit,
  onActionAddToCollection: () -> Unit = {},
  onActionEdit: (() -> Unit)? = null,
  onActionExtract: (() -> Unit)? = null,
  onActionConvert: (() -> Unit)? = null,
  onActionOpenLocation: (() -> Unit)? = null,
  locationHint: String? = null,
  showDivider: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val shownName = FileFormatUtils.formatDisplayName(item.displayName, item.isDirectory, showExtension)

  val rowBackground =
    if (isSelected) colors.primaryContainer.copy(alpha = 0.35f) else Color.Transparent
  val borderModifier =
    if (isSelected) {
      Modifier.border(1.dp, colors.primary.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
    } else {
      Modifier
    }

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(14.dp))
          .background(rowBackground)
          .then(borderModifier)
          .combinedClickable(
            onClick = onClick,
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onLongClick()
            },
          )
          .padding(horizontal = 12.dp, vertical = 12.dp)
          .testTag("file_row_${item.displayName}"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isSelectionMode) {
        SelectionIndicator(isSelected = isSelected)
        Spacer(modifier = Modifier.width(12.dp))
      }

      StorageItemBadge(item = item, containerSize = 48.dp, iconSize = 22.dp)

      Spacer(modifier = Modifier.width(14.dp))

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = shownName,
          style = typography.titleSmall,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (item.isDirectory) {
            Text(
              text = stringResource(R.string.folder_label),
              style = typography.labelSmall,
              color = colors.primary,
              modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                  .background(colors.primaryContainer.copy(alpha = 0.65f))
                  .padding(horizontal = 6.dp, vertical = 2.dp),
            )
          } else {
            if (showExtension && !item.extension.isNullOrBlank()) {
              Text(
                text = item.extension.uppercase(),
                style = typography.labelSmall,
                color = colors.onSecondaryContainer,
                modifier =
                  Modifier.clip(RoundedCornerShape(6.dp))
                    .background(colors.secondaryContainer)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            Text(
              text = FileFormatUtils.formatFileSize(item.sizeBytes),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
        }

        if (!locationHint.isNullOrBlank()) {
          Text(
            text = locationHint,
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (!isSelectionMode) {
        FileOverflowMenuButton(
          item = item,
          expanded = isContextMenuExpanded,
          onOpenMenu = onMoreClick,
          onDismiss = onDismissContextMenu,
          onActionCopy = onActionCopy,
          onActionRename = onActionRename,
          onActionMove = onActionMove,
          onActionMoveToTrash = onActionMoveToTrash,
          onActionOpenWith = onActionOpenWith,
          onActionViewDetails = onActionViewDetails,
          onActionShare = onActionShare,
          onActionAddToCollection = onActionAddToCollection,
          onActionEdit = onActionEdit,
          onActionExtract = onActionExtract,
          onActionConvert = onActionConvert,
          onActionOpenLocation = onActionOpenLocation,
        )
        if (item.isDirectory) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }

    if (showDivider && !isSelected) {
      HorizontalDivider(
        modifier = Modifier.padding(start = if (isSelectionMode) 102.dp else 70.dp, end = 12.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridCard(
  item: StorageItem,
  showExtension: Boolean,
  isSelectionMode: Boolean,
  isSelected: Boolean,
  isContextMenuExpanded: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  onMoreClick: () -> Unit,
  onDismissContextMenu: () -> Unit,
  onActionCopy: () -> Unit,
  onActionRename: () -> Unit,
  onActionMove: () -> Unit,
  onActionMoveToTrash: () -> Unit,
  onActionOpenWith: () -> Unit,
  onActionViewDetails: () -> Unit,
  onActionShare: () -> Unit,
  onActionAddToCollection: () -> Unit = {},
  onActionEdit: (() -> Unit)? = null,
  onActionExtract: (() -> Unit)? = null,
  onActionConvert: (() -> Unit)? = null,
  onActionOpenLocation: (() -> Unit)? = null,
  locationHint: String? = null,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val shownName = FileFormatUtils.formatDisplayName(item.displayName, item.isDirectory, showExtension)

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .combinedClickable(
          onClick = onClick,
          onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongClick()
          },
        )
        .testTag("file_grid_${item.displayName}"),
    shape = RoundedCornerShape(16.dp),
    color = if (isSelected) colors.primaryContainer.copy(alpha = 0.35f) else colors.surfaceContainer,
    tonalElevation = if (isSelected) 2.dp else 1.dp,
    border =
      if (isSelected) {
        BorderStroke(1.5.dp, colors.primary)
      } else {
        BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f))
      },
  ) {
    Column(modifier = Modifier.padding(10.dp)) {
      StorageItemGridPreview(
        item = item,
        height = 120.dp,
        isSelected = isSelected,
        overlayTopEnd =
          if (isSelectionMode) {
            {
              Box(
                modifier =
                  Modifier.clip(CircleShape)
                    .background(colors.surface.copy(alpha = 0.92f))
                    .padding(3.dp),
              ) {
                SelectionIndicator(isSelected = isSelected)
              }
            }
          } else {
            null
          },
      )

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = shownName,
        style =
          typography.titleSmall.copy(
            fontWeight = FontWeight.SemiBold,
            lineHeight = 19.sp,
          ),
        color = colors.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        minLines = 2,
      )

      Spacer(modifier = Modifier.height(4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (item.isDirectory) {
            Text(
              text = stringResource(R.string.folder_label),
              style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = colors.primary,
              modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                  .background(colors.primaryContainer.copy(alpha = 0.7f))
                  .padding(horizontal = 6.dp, vertical = 2.dp),
            )
          } else {
            if (showExtension && !item.extension.isNullOrBlank()) {
              Text(
                text = item.extension.uppercase(),
                style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = colors.onSecondaryContainer,
                maxLines = 1,
                modifier =
                  Modifier.clip(RoundedCornerShape(5.dp))
                    .background(colors.secondaryContainer)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            Text(
              text = FileFormatUtils.formatFileSize(item.sizeBytes),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (!isSelectionMode) {
          FileOverflowMenuButton(
            item = item,
            expanded = isContextMenuExpanded,
            onOpenMenu = onMoreClick,
            onDismiss = onDismissContextMenu,
            onActionCopy = onActionCopy,
            onActionRename = onActionRename,
            onActionMove = onActionMove,
            onActionMoveToTrash = onActionMoveToTrash,
            onActionOpenWith = onActionOpenWith,
            onActionViewDetails = onActionViewDetails,
            onActionShare = onActionShare,
            onActionAddToCollection = onActionAddToCollection,
            onActionEdit = onActionEdit,
            onActionExtract = onActionExtract,
            onActionConvert = onActionConvert,
            onActionOpenLocation = onActionOpenLocation,
          )
        }
      }

      if (!locationHint.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = locationHint,
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
fun SelectionIndicator(isSelected: Boolean, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  Box(
    modifier =
      modifier
        .size(22.dp)
        .clip(CircleShape)
        .background(if (isSelected) colors.primary else Color.Transparent)
        .border(
          width = 1.5.dp,
          color = if (isSelected) colors.primary else colors.outline,
          shape = CircleShape,
        ),
    contentAlignment = Alignment.Center,
  ) {
    if (isSelected) {
      Icon(
        imageVector = Icons.Rounded.Check,
        contentDescription = null,
        tint = colors.onPrimary,
        modifier = Modifier.size(14.dp),
      )
    }
  }
}

@Composable
private fun FileOverflowMenuButton(
  item: StorageItem,
  expanded: Boolean,
  onOpenMenu: () -> Unit,
  onDismiss: () -> Unit,
  onActionCopy: () -> Unit,
  onActionRename: () -> Unit,
  onActionMove: () -> Unit,
  onActionMoveToTrash: () -> Unit,
  onActionOpenWith: () -> Unit,
  onActionViewDetails: () -> Unit,
  onActionShare: () -> Unit,
  onActionAddToCollection: () -> Unit,
  onActionEdit: (() -> Unit)? = null,
  onActionExtract: (() -> Unit)? = null,
  onActionConvert: (() -> Unit)? = null,
  onActionOpenLocation: (() -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  var othersExpanded by remember(expanded) { mutableStateOf(false) }

  Box {
    IconButton(
      onClick = onOpenMenu,
      modifier =
        Modifier.minimumInteractiveComponentSize()
          .testTag("file_more_button_${item.displayName}"),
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
      val viewerType = FileFormatUtils.detectViewerType(item)
      if (onActionEdit != null && !item.isDirectory && (viewerType == ViewerType.IMAGE || viewerType == ViewerType.VIDEO)) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.action_edit)) },
          leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
          onClick = onActionEdit,
          modifier = Modifier.testTag("context_edit_${item.displayName}"),
        )
      }
      if (onActionExtract != null && !item.isDirectory && viewerType == ViewerType.ZIP) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.action_extract)) },
          leadingIcon = { Icon(Icons.Outlined.Unarchive, contentDescription = null) },
          onClick = onActionExtract,
          modifier = Modifier.testTag("context_extract_${item.displayName}"),
        )
      }
      if (onActionConvert != null && !item.isDirectory && ConversionCapabilityAnalyzer.isConvertible(item)) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.action_convert)) },
          leadingIcon = { Icon(Icons.Rounded.Transform, contentDescription = null) },
          onClick = onActionConvert,
          modifier = Modifier.testTag("context_convert_${item.displayName}"),
        )
      }
      if (onActionOpenLocation != null) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.action_open_folder_location)) },
          leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
          onClick = onActionOpenLocation,
          modifier = Modifier.testTag("context_open_location_${item.displayName}"),
        )
      }
      DropdownMenuItem(
        text = { Text(stringResource(R.string.action_copy)) },
        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
        onClick = onActionCopy,
        modifier = Modifier.testTag("context_copy_${item.displayName}"),
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.action_rename)) },
        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
        onClick = onActionRename,
        modifier = Modifier.testTag("context_rename_${item.displayName}"),
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.action_move)) },
        leadingIcon = {
          Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null)
        },
        onClick = onActionMove,
        modifier = Modifier.testTag("context_move_${item.displayName}"),
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.action_add_to_collection)) },
        leadingIcon = { Icon(Icons.Outlined.BookmarkAdd, contentDescription = null) },
        onClick = onActionAddToCollection,
        modifier = Modifier.testTag("context_collection_${item.displayName}"),
      )
      if (!item.isDirectory) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.action_others)) },
          leadingIcon = { Icon(Icons.Rounded.MoreHoriz, contentDescription = null) },
          trailingIcon = {
            Icon(
              imageVector = if (othersExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = null,
            )
          },
          onClick = { othersExpanded = !othersExpanded },
          modifier = Modifier.testTag("context_others_${item.displayName}"),
        )
        if (othersExpanded) {
          DropdownMenuItem(
            text = { Text(stringResource(R.string.action_open_with)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
            onClick = onActionOpenWith,
            modifier = Modifier.padding(start = 12.dp).testTag("context_open_${item.displayName}"),
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.action_view_details)) },
            leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
            onClick = onActionViewDetails,
            modifier = Modifier.padding(start = 12.dp).testTag("context_details_${item.displayName}"),
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.action_share)) },
            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
            onClick = onActionShare,
            modifier = Modifier.padding(start = 12.dp).testTag("context_share_${item.displayName}"),
          )
        }
      }
      HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
      DropdownMenuItem(
        text = {
          Text(
            text = stringResource(R.string.action_move_to_trash),
            color = colors.error,
          )
        },
        leadingIcon = {
          Icon(
            Icons.Outlined.DeleteOutline,
            contentDescription = null,
            tint = colors.error,
          )
        },
        onClick = onActionMoveToTrash,
        modifier = Modifier.testTag("context_trash_${item.displayName}"),
      )
    }
  }
}
