package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileCategory
import com.example.data.FileFormatUtils
import com.example.data.StorageItem

@Composable
fun StorageItemBadge(
  item: StorageItem,
  modifier: Modifier = Modifier,
  containerSize: Dp = 44.dp,
  iconSize: Dp = 22.dp,
) {
  StorageCategoryBadge(
    isDirectory = item.isDirectory,
    extension = item.extension,
    mimeType = item.mimeType,
    modifier = modifier,
    containerSize = containerSize,
    iconSize = iconSize,
  )
}

@Composable
fun StorageCategoryBadge(
  isDirectory: Boolean,
  extension: String?,
  mimeType: String?,
  modifier: Modifier = Modifier,
  containerSize: Dp = 44.dp,
  iconSize: Dp = 22.dp,
) {
  val category = FileFormatUtils.categorizeFile(isDirectory, extension, mimeType)
  val (icon, containerColor, tintColor) = resolveBadgeVisuals(category)
  val description =
    if (isDirectory) {
      stringResource(R.string.cd_folder_icon)
    } else {
      stringResource(R.string.cd_file_icon)
    }

  Box(
    modifier =
      modifier
        .size(containerSize)
        .clip(RoundedCornerShape(12.dp))
        .background(containerColor),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = description,
      tint = tintColor,
      modifier = Modifier.size(iconSize),
    )
  }
}

@Composable
private fun resolveBadgeVisuals(category: FileCategory): Triple<ImageVector, Color, Color> {
  val colors = MaterialTheme.colorScheme
  return when (category) {
    FileCategory.FOLDER ->
      Triple(Icons.Rounded.Folder, colors.primaryContainer, colors.primary)
    FileCategory.IMAGE ->
      Triple(Icons.Outlined.Image, colors.surfaceContainerHigh, colors.onSurface)
    FileCategory.VIDEO ->
      Triple(Icons.Outlined.VideoFile, colors.surfaceContainerHigh, colors.onSurface)
    FileCategory.AUDIO ->
      Triple(Icons.Outlined.AudioFile, colors.surfaceContainerHigh, colors.onSurface)
    FileCategory.DOCUMENT ->
      Triple(Icons.Outlined.Description, colors.surfaceContainerHigh, colors.onSurface)
    FileCategory.APK ->
      Triple(Icons.Outlined.Android, colors.primaryContainer.copy(alpha = 0.55f), colors.primary)
    FileCategory.ARCHIVE ->
      Triple(Icons.Outlined.FolderZip, colors.surfaceContainerHigh, colors.onSurface)
    FileCategory.CODE ->
      Triple(Icons.Outlined.Code, colors.surfaceContainerHigh, colors.onSurface)
    FileCategory.OTHER ->
      Triple(Icons.Outlined.InsertDriveFile, colors.surfaceContainerHigh, colors.onSurfaceVariant)
  }
}
