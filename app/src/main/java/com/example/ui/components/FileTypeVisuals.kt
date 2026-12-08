package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileCategory
import com.example.data.FileFormatUtils
import com.example.data.FileThumbnailLoader
import com.example.data.StorageItem
import java.util.Locale

@Composable
fun StorageItemBadge(
  item: StorageItem,
  modifier: Modifier = Modifier,
  containerSize: Dp = 44.dp,
  iconSize: Dp = 22.dp,
) {
  val thumbnail = rememberItemThumbnail(item = item, requestedDp = maxOf(containerSize, 72.dp))
  val category = FileFormatUtils.categorizeFile(item.isDirectory, item.extension, item.mimeType)

  if (thumbnail != null) {
    ThumbnailBox(
      bitmap = thumbnail,
      item = item,
      category = category,
      modifier = modifier.size(containerSize),
      cornerRadius = 12.dp,
      playBadgeSize = (containerSize * 0.44f).coerceIn(18.dp, 28.dp),
      showPdfPill = containerSize >= 46.dp,
    )
  } else {
    StorageCategoryBadge(
      isDirectory = item.isDirectory,
      extension = item.extension,
      mimeType = item.mimeType,
      modifier = modifier,
      containerSize = containerSize,
      iconSize = iconSize,
    )
  }
}

@Composable
fun StorageItemGridPreview(
  item: StorageItem,
  modifier: Modifier = Modifier,
  height: Dp = 120.dp,
  isSelected: Boolean = false,
  overlayTopEnd: (@Composable () -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val category = FileFormatUtils.categorizeFile(item.isDirectory, item.extension, item.mimeType)
  val thumbnail = rememberItemThumbnail(item = item, requestedDp = 160.dp)
  val (icon, badgeBgColor, tintColor) = resolveBadgeVisuals(category)

  val containerBg =
    when {
      item.isDirectory -> colors.primaryContainer.copy(alpha = 0.62f)
      thumbnail != null -> colors.surfaceContainerHighest
      else -> colors.surfaceContainerHigh
    }
  val containerBorder =
    when {
      isSelected -> colors.primary.copy(alpha = 0.7f)
      item.isDirectory -> colors.primary.copy(alpha = 0.25f)
      else -> colors.outlineVariant.copy(alpha = 0.7f)
    }

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(height)
        .clip(RoundedCornerShape(12.dp))
        .background(containerBg)
        .border(0.75.dp, containerBorder, RoundedCornerShape(12.dp)),
    contentAlignment = Alignment.Center,
  ) {
    if (thumbnail != null) {
      ThumbnailBox(
        bitmap = thumbnail,
        item = item,
        category = category,
        modifier = Modifier.fillMaxSize(),
        cornerRadius = 12.dp,
        playBadgeSize = 36.dp,
        showPdfPill = true,
      )
    } else {
      Box(
        modifier =
          Modifier.size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
              if (item.isDirectory) {
                colors.primary.copy(alpha = 0.14f)
              } else {
                badgeBgColor.copy(alpha = 0.9f)
              },
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription =
            stringResource(if (item.isDirectory) R.string.cd_folder_icon else R.string.cd_file_icon),
          tint = tintColor,
          modifier = Modifier.size(32.dp),
        )
      }

      if (!item.isDirectory && !item.extension.isNullOrBlank()) {
        Text(
          text = item.extension.uppercase(Locale.ROOT),
          style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = colors.onSecondaryContainer,
          modifier =
            Modifier.align(Alignment.BottomStart)
              .padding(6.dp)
              .clip(RoundedCornerShape(6.dp))
              .background(colors.secondaryContainer.copy(alpha = 0.92f))
              .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }

    if (overlayTopEnd != null) {
      Box(
        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
      ) {
        overlayTopEnd()
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGridTile(
  item: StorageItem,
  isSelectionMode: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val colors = MaterialTheme.colorScheme
  val category = FileFormatUtils.categorizeFile(item.isDirectory, item.extension, item.mimeType)
  val thumbnail = rememberItemThumbnail(item = item, requestedDp = 180.dp)
  val (icon, badgeBgColor, tintColor) = resolveBadgeVisuals(category)
  val insetPadding by
    animateDpAsState(
      targetValue = if (isSelected) 4.dp else 0.dp,
      animationSpec = tween(durationMillis = 150),
      label = "MediaTileSelectionInset",
    )
  val tileShape = RoundedCornerShape(8.dp)

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .aspectRatio(1f)
        .clip(tileShape)
        .background(if (isSelected) colors.primaryContainer.copy(alpha = 0.4f) else colors.surfaceContainerHigh)
        .combinedClickable(
          onClick = onClick,
          onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongClick()
          },
        )
        .testTag("media_grid_${item.displayName}"),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(insetPadding)
          .clip(RoundedCornerShape(if (isSelected) 6.dp else 8.dp))
          .background(colors.surfaceContainerHigh)
          .then(
            if (isSelected) {
              Modifier.border(
                width = 2.dp,
                color = colors.primary,
                shape = RoundedCornerShape(6.dp),
              )
            } else {
              Modifier
            },
          ),
      contentAlignment = Alignment.Center,
    ) {
      if (thumbnail != null) {
        Image(
          bitmap = thumbnail,
          contentDescription = item.displayName,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        if (category == FileCategory.VIDEO) {
          Box(
            modifier =
              Modifier.fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.34f)),
                  ),
                ),
          )
          Box(
            modifier =
              Modifier.size(28.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.58f))
                .border(1.dp, Color.White.copy(alpha = 0.78f), CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      } else {
        Box(
          modifier =
            Modifier.size(36.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(badgeBgColor.copy(alpha = 0.9f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = item.displayName,
            tint = tintColor,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (isSelected) {
        Box(
          modifier =
            Modifier.fillMaxSize().background(colors.primary.copy(alpha = 0.14f)),
        )
      }
    }

    if (isSelectionMode) {
      Box(
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(5.dp)
            .clip(CircleShape)
            .background(colors.surface.copy(alpha = 0.9f))
            .padding(2.dp),
      ) {
        SelectionIndicator(isSelected = isSelected)
      }
    }
  }
}

@Composable
fun InstalledAppIconBadge(
  packageName: String,
  appName: String,
  modifier: Modifier = Modifier,
  containerSize: Dp = 44.dp,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val colors = MaterialTheme.colorScheme
  val targetPx = remember(containerSize, density) { with(density) { 64.dp.roundToPx() } }

  val initialCached =
    remember(packageName, targetPx) { FileThumbnailLoader.getCachedAppIcon(packageName, targetPx) }

  val iconBitmap by
    produceState<ImageBitmap?>(
      initialValue = initialCached,
      key1 = packageName,
      key2 = targetPx,
    ) {
      if (value == null) {
        value = FileThumbnailLoader.loadAppIcon(context, packageName, targetPx)
      }
    }

  if (iconBitmap != null) {
    Image(
      bitmap = iconBitmap!!,
      contentDescription = appName,
      contentScale = ContentScale.Fit,
      modifier = modifier.size(containerSize).clip(RoundedCornerShape(12.dp)),
    )
  } else {
    Box(
      modifier =
        modifier
          .size(containerSize)
          .clip(RoundedCornerShape(12.dp))
          .background(colors.primaryContainer.copy(alpha = 0.55f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Outlined.Android,
        contentDescription = appName,
        tint = colors.primary,
        modifier = Modifier.size(containerSize * 0.52f),
      )
    }
  }
}

@Composable
private fun rememberItemThumbnail(item: StorageItem, requestedDp: Dp): ImageBitmap? {
  val context = LocalContext.current
  val density = LocalDensity.current
  val targetPx =
    remember(requestedDp, density) {
      with(density) { requestedDp.roundToPx().coerceIn(96, 256) }
    }

  val supported =
    remember(item.path, item.extension, item.mimeType, item.isDirectory) {
      FileThumbnailLoader.isThumbnailSupported(item)
    }
  if (!supported) return null

  val initialCached =
    remember(item.path, item.lastModifiedMillis, item.sizeBytes, targetPx) {
      FileThumbnailLoader.getCached(item, targetPx)
    }

  val loaded by
    produceState<ImageBitmap?>(
      initialValue = initialCached,
      key1 = item.path,
      key2 = item.lastModifiedMillis,
      key3 = targetPx,
    ) {
      if (value == null && !FileThumbnailLoader.isKnownUnavailable(item, targetPx)) {
        value = FileThumbnailLoader.loadThumbnail(context, item, targetPx)
      }
    }

  return loaded
}

@Composable
private fun ThumbnailBox(
  bitmap: ImageBitmap,
  item: StorageItem,
  category: FileCategory,
  modifier: Modifier,
  cornerRadius: Dp,
  playBadgeSize: Dp,
  showPdfPill: Boolean,
) {
  val colors = MaterialTheme.colorScheme
  val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
  val isPdf = ext == "pdf" || item.mimeType.equals("application/pdf", ignoreCase = true)

  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(cornerRadius))
        .background(colors.surfaceContainerHigh)
        .border(0.5.dp, colors.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(cornerRadius)),
    contentAlignment = Alignment.Center,
  ) {
    Image(
      bitmap = bitmap,
      contentDescription = item.displayName,
      contentScale = if (category == FileCategory.APK) ContentScale.Fit else ContentScale.Crop,
      modifier = Modifier.fillMaxSize(),
    )

    if (category == FileCategory.VIDEO || (isPdf && showPdfPill)) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(
              Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
              ),
            ),
      )
    }

    if (category == FileCategory.VIDEO) {
      Box(
        modifier =
          Modifier.size(playBadgeSize)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.65f))
            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.PlayArrow,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(playBadgeSize * 0.65f),
        )
      }
    } else if (isPdf && showPdfPill) {
      Box(
        modifier =
          Modifier.align(Alignment.BottomEnd)
            .padding(5.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFFD32F2F).copy(alpha = 0.94f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
      ) {
        Text(
          text = "PDF",
          color = Color.White,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
          lineHeight = 10.sp,
        )
      }
    }
  }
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
      Triple(Icons.AutoMirrored.Outlined.InsertDriveFile, colors.surfaceContainerHigh, colors.onSurfaceVariant)
  }
}
