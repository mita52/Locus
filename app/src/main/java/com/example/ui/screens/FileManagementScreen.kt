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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.example.data.AppSettings
import com.example.data.CategoryFolderGroup
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.FileFormatUtils
import com.example.data.FileViewMode
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.StorageItem
import com.example.data.TrashedEntry
import com.example.data.ViewerType
import com.example.ui.LocusUiState
import com.example.ui.components.RefreshIconButton
import com.example.ui.components.FileGridCard
import com.example.ui.components.FileListRow
import com.example.ui.components.MediaGridTile
import com.example.ui.components.SelectionIndicator
import com.example.ui.components.StorageCategoryBadge
import com.example.ui.components.StorageItemBadge
import com.example.ui.components.StorageItemGridPreview

@Composable
fun FileManagementScreen(
  uiState: LocusUiState,
  onOpenStorageSelector: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenCategory: (ManagementCategory) -> Unit,
  onCloseCategory: () -> Unit,
  onOpenCategoryFolder: (String) -> Unit = {},
  onCloseCategoryFolder: () -> Unit = {},
  onRefreshSummary: () -> Unit,
  onRefreshInstalledApps: () -> Unit,
  onRefreshCategoryItems: () -> Unit = {},
  onCategorySearchChange: (String) -> Unit,
  onFileClick: (StorageItem) -> Unit,
  onFileLongClick: (StorageItem) -> Unit,
  onToggleItemSelection: (StorageItem) -> Unit,
  onOpenFileDetails: (StorageItem) -> Unit,
  onShowContextMenu: (StorageItem) -> Unit,
  onDismissContextMenu: () -> Unit,
  onStartCopy: (StorageItem) -> Unit,
  onOpenRename: (StorageItem) -> Unit,
  onStartMove: (StorageItem) -> Unit,
  onOpenWithExternal: (StorageItem) -> Unit,
  onShareItem: (StorageItem) -> Unit,
  onMoveToTrash: (StorageItem) -> Unit,
  onLaunchApp: (InstalledAppInfo) -> Unit,
  onOpenAppSystemSettings: (InstalledAppInfo) -> Unit,
  onOpenAppDetails: (InstalledAppInfo) -> Unit,
  onDismissAppDetails: () -> Unit,
  onTrashItemClick: (TrashedEntry) -> Unit,
  onTrashItemLongClick: (TrashedEntry) -> Unit,
  onRestoreTrash: (List<TrashedEntry>) -> Unit,
  onRequestPermanentDelete: (List<TrashedEntry>) -> Unit,
  onConfirmPermanentDelete: () -> Unit,
  onDismissPermanentDelete: () -> Unit,
  onOpenCollections: () -> Unit = {},
  onAddToCollection: (StorageItem) -> Unit = {},
  onEditItem: (StorageItem) -> Unit = {},
  onExtractItem: (StorageItem) -> Unit = {},
  onConvertItem: (StorageItem) -> Unit = {},
  isActive: Boolean = true,
) {
  val selectedCategory = uiState.selectedCategory

  BackHandler(
    enabled = isActive && selectedCategory != null && !uiState.isSelectionMode && !uiState.isTrashSelectionMode,
  ) {
    if (selectedCategory != null && selectedCategory.isFolderGrouped && uiState.selectedCategoryFolderPath != null) {
      onCloseCategoryFolder()
    } else {
      onCloseCategory()
    }
  }

  AnimatedContent(
    targetState = selectedCategory,
    transitionSpec = {
      if (targetState != null && initialState == null) {
        (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(220))) togetherWith
          (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(180)))
      } else if (targetState == null && initialState != null) {
        (slideInHorizontally(tween(240)) { -it / 6 } + fadeIn(tween(220))) togetherWith
          (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(180)))
      } else {
        fadeIn(tween(200)) togetherWith fadeOut(tween(160))
      }
    },
    label = "CategoryDetailTransition",
  ) { category ->
    if (category == null) {
      CategoryOverviewGrid(
        uiState = uiState,
        onOpenStorageSelector = onOpenStorageSelector,
        onOpenCollections = onOpenCollections,
        onOpenCategory = onOpenCategory,
        onRefreshSummary = onRefreshSummary,
      )
    } else if (category == ManagementCategory.TRASH) {
      TrashListScreen(
        uiState = uiState,
        onBack = onCloseCategory,
        onRefresh = onRefreshCategoryItems,
        onTrashItemClick = onTrashItemClick,
        onTrashItemLongClick = onTrashItemLongClick,
        onRestoreTrash = onRestoreTrash,
        onRequestPermanentDelete = onRequestPermanentDelete,
      )
    } else if (category == ManagementCategory.APPS) {
      InstalledAppsScreen(
        uiState = uiState,
        onBack = onCloseCategory,
        onRefresh = onRefreshInstalledApps,
        onOpenSettings = onOpenSettings,
        onSearchChange = onCategorySearchChange,
        onLaunchApp = onLaunchApp,
        onOpenAppSystemSettings = onOpenAppSystemSettings,
        onOpenAppDetails = onOpenAppDetails,
        onDismissAppDetails = onDismissAppDetails,
      )
    } else {
      CategoryFilesScreen(
        category = category,
        uiState = uiState,
        onBack = onCloseCategory,
        onRefresh = onRefreshCategoryItems,
        onOpenCategoryFolder = onOpenCategoryFolder,
        onCloseCategoryFolder = onCloseCategoryFolder,
        onSearchChange = onCategorySearchChange,
        onFileClick = onFileClick,
        onFileLongClick = onFileLongClick,
        onToggleItemSelection = onToggleItemSelection,
        onOpenFileDetails = onOpenFileDetails,
        onShowContextMenu = onShowContextMenu,
        onDismissContextMenu = onDismissContextMenu,
        onStartCopy = onStartCopy,
        onOpenRename = onOpenRename,
        onStartMove = onStartMove,
        onOpenWithExternal = onOpenWithExternal,
        onShareItem = onShareItem,
        onMoveToTrash = onMoveToTrash,
        onAddToCollection = onAddToCollection,
        onEditItem = onEditItem,
        onExtractItem = onExtractItem,
        onConvertItem = onConvertItem,
      )
    }
  }

  val pendingDelete = uiState.pendingPermanentDelete
  if (pendingDelete != null) {
    PermanentDeleteConfirmDialog(
      entries = pendingDelete,
      onConfirm = onConfirmPermanentDelete,
      onDismiss = onDismissPermanentDelete,
    )
  }
}

@Composable
private fun CategoryOverviewGrid(
  uiState: LocusUiState,
  onOpenStorageSelector: () -> Unit,
  onOpenCollections: () -> Unit,
  onOpenCategory: (ManagementCategory) -> Unit,
  onRefreshSummary: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val categories = remember {
    listOf(
      ManagementCategory.IMAGES,
      ManagementCategory.VIDEOS,
      ManagementCategory.AUDIO,
      ManagementCategory.DOCUMENTS,
      ManagementCategory.DOWNLOADS,
      ManagementCategory.APPS,
      ManagementCategory.ARCHIVES,
      ManagementCategory.RECENT,
      ManagementCategory.TRASH,
      ManagementCategory.OTHER,
    )
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.file_management_subtitle),
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
      RefreshIconButton(
        isRefreshing = uiState.isLoadingCategorySummary,
        onClick = onRefreshSummary,
        modifier = Modifier.testTag("refresh_categories_button"),
      )
    }

    AnimatedVisibility(
      visible = uiState.isLoadingCategorySummary,
      enter = expandVertically(tween(160)) + fadeIn(tween(140)),
      exit = shrinkVertically(tween(140)) + fadeOut(tween(120)),
    ) {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(2.dp),
      )
    }

    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = 156.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.fillMaxSize().testTag("category_grid"),
    ) {
      item(span = { GridItemSpan(maxLineSpan) }, key = "external_storage_banner") {
        val externalCount = uiState.storageRoots.count { it.isSaf || it.path != uiState.storageRoots.firstOrNull()?.path }
        val unmountedCount = uiState.unmountedExternalVolumes.size
        val summaryText =
          buildString {
            append("${uiState.storageRoots.size} 件のストレージが利用可能")
            if (externalCount > 0) append("（外部 $externalCount 件）")
            if (unmountedCount > 0) append(" • 未許可メディア $unmountedCount 件")
          }

        Surface(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(18.dp))
              .clickable(onClick = onOpenStorageSelector)
              .testTag("manage_storages_card"),
          shape = RoundedCornerShape(18.dp),
          color = colors.surfaceContainerLow,
          border = BorderStroke(0.5.dp, colors.outlineVariant),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(44.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(colors.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector =
                  if (externalCount > 0 || unmountedCount > 0) {
                    Icons.Rounded.SdStorage
                  } else {
                    Icons.Rounded.Storage
                  },
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(22.dp),
              )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.storage_manage_action),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = summaryText,
                style = typography.bodySmall,
                color = if (unmountedCount > 0) colors.primary else colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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

      item(span = { GridItemSpan(maxLineSpan) }, key = "collections_overview_banner") {
        Surface(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(18.dp))
              .clickable(onClick = onOpenCollections)
              .testTag("manage_collections_card"),
          shape = RoundedCornerShape(18.dp),
          color = colors.surfaceContainerLow,
          border = BorderStroke(0.5.dp, colors.outlineVariant),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(44.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(colors.secondaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.CollectionsBookmark,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(22.dp),
              )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.collections_title),
                style = typography.titleSmall,
                color = colors.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text =
                  stringResource(R.string.collections_count_format, uiState.collections.size) +
                    " • " +
                    stringResource(R.string.collections_subtitle),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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

      items(categories, key = { it.name }) { category ->
        val count = uiState.categoryCounts[category] ?: 0
        CategoryCard(
          category = category,
          count = count,
          isLoading = uiState.isLoadingCategorySummary,
          onClick = { onOpenCategory(category) },
        )
      }
    }
  }
}

@Composable
private fun CategoryCard(
  category: ManagementCategory,
  count: Int,
  isLoading: Boolean,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val (titleRes, icon) = categoryMeta(category)
  val isTrash = category == ManagementCategory.TRASH

  Surface(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .clickable(onClick = onClick)
        .testTag("category_card_${category.name}"),
    shape = RoundedCornerShape(18.dp),
    color = colors.surfaceContainerLow,
    border = BorderStroke(0.5.dp, colors.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(
                if (isTrash) colors.errorContainer.copy(alpha = 0.65f) else colors.primaryContainer,
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isTrash) colors.error else colors.primary,
            modifier = Modifier.size(22.dp),
          )
        }

        if (isLoading) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
          Text(
            text = count.toString(),
            style = typography.labelMedium,
            color = colors.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      Text(
        text = stringResource(titleRes),
        style = typography.titleSmall,
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun CategoryFilesScreen(
  category: ManagementCategory,
  uiState: LocusUiState,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onOpenCategoryFolder: (String) -> Unit,
  onCloseCategoryFolder: () -> Unit,
  onSearchChange: (String) -> Unit,
  onFileClick: (StorageItem) -> Unit,
  onFileLongClick: (StorageItem) -> Unit,
  onToggleItemSelection: (StorageItem) -> Unit,
  onOpenFileDetails: (StorageItem) -> Unit,
  onShowContextMenu: (StorageItem) -> Unit,
  onDismissContextMenu: () -> Unit,
  onStartCopy: (StorageItem) -> Unit,
  onOpenRename: (StorageItem) -> Unit,
  onStartMove: (StorageItem) -> Unit,
  onOpenWithExternal: (StorageItem) -> Unit,
  onShareItem: (StorageItem) -> Unit,
  onMoveToTrash: (StorageItem) -> Unit,
  onAddToCollection: (StorageItem) -> Unit,
  onEditItem: (StorageItem) -> Unit,
  onExtractItem: (StorageItem) -> Unit = {},
  onConvertItem: (StorageItem) -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val (titleRes, _) = categoryMeta(category)
  val isInsideCategoryFolder =
    category.isFolderGrouped && uiState.selectedCategoryFolderPath != null
  val isFolderOverview =
    category.isFolderGrouped &&
      uiState.selectedCategoryFolderPath == null &&
      uiState.categorySearchQuery.isBlank()
  val currentFolderGroup =
    remember(uiState.categoryFolderGroups, uiState.selectedCategoryFolderPath) {
      uiState.selectedCategoryFolderPath?.let { path ->
        uiState.categoryFolderGroups.firstOrNull { it.folderPath == path }
      }
    }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = {
          if (isInsideCategoryFolder) {
            onCloseCategoryFolder()
          } else {
            onBack()
          }
        },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("category_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_navigate_up),
        )
      }
      if (currentFolderGroup != null) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = currentFolderGroup.folderName,
            style = typography.titleMedium,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${stringResource(titleRes)} • ${currentFolderGroup.parentLocationHint}",
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      } else {
        Text(
          text = stringResource(titleRes),
          style = typography.titleMedium,
          color = colors.onBackground,
          modifier = Modifier.weight(1f),
        )
      }
      Text(
        text =
          if (isFolderOverview) {
            stringResource(R.string.category_folders_count_format, uiState.categoryFolderGroups.size)
          } else {
            stringResource(R.string.item_count_format, uiState.filteredCategoryItems.size)
          },
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(end = 4.dp),
      )
      RefreshIconButton(
        isRefreshing = uiState.isLoadingCategoryItems,
        onClick = onRefresh,
        modifier = Modifier.testTag("refresh_category_items_button"),
      )
    }

    SearchBarInput(
      query = uiState.categorySearchQuery,
      onQueryChange = onSearchChange,
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      val categoryViewMode = uiState.appSettings.viewModeForCategory(category)
      val contentState =
        when {
          uiState.isLoadingCategoryItems -> "loading"
          uiState.categoryErrorMessage != null -> "error"
          isFolderOverview && uiState.categoryFolderGroups.isEmpty() -> "empty"
          isFolderOverview && categoryViewMode == FileViewMode.GRID -> "folder_grid"
          isFolderOverview -> "folder_list"
          uiState.filteredCategoryItems.isEmpty() -> "empty"
          categoryViewMode == FileViewMode.GRID -> "grid"
          else -> "list"
        }

      AnimatedContent(
        targetState = contentState,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "CategoryFilesContentTransition",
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
            CategoryEmptyState(
              title =
                stringResource(
                  if (uiState.categorySearchQuery.isNotBlank()) {
                    R.string.empty_search_title
                  } else {
                    R.string.category_empty_title
                  },
                ),
              subtitle =
                stringResource(
                  if (uiState.categorySearchQuery.isNotBlank()) {
                    R.string.empty_search_subtitle
                  } else {
                    R.string.category_empty_subtitle
                  },
                ),
              icon = Icons.AutoMirrored.Outlined.InsertDriveFile,
            )
          }
          "folder_grid" -> {
            val isMediaGallery =
              category == ManagementCategory.IMAGES || category == ManagementCategory.VIDEOS
            if (isMediaGallery) {
              BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val baseCols =
                  uiState.appSettings.mediaGridColumns.coerceIn(
                    AppSettings.MEDIA_GRID_COLUMNS_OPTIONS.first(),
                    AppSettings.MEDIA_GRID_COLUMNS_OPTIONS.last(),
                  )
                val columns =
                  if (maxWidth >= 600.dp) (baseCols + 2).coerceAtLeast(4) else baseCols
                LazyVerticalGrid(
                  columns = GridCells.Fixed(columns),
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.spacedBy(if (columns >= 4) 6.dp else 8.dp),
                  verticalArrangement = Arrangement.spacedBy(if (columns >= 4) 6.dp else 8.dp),
                  modifier = Modifier.fillMaxSize().testTag("category_folder_grid"),
                ) {
                  items(uiState.categoryFolderGroups, key = { it.folderPath }) { group ->
                    CategoryFolderGridCard(
                      group = group,
                      compact = columns >= 3,
                      dense = columns >= 4,
                      onClick = { onOpenCategoryFolder(group.folderPath) },
                      modifier = Modifier.animateItem(),
                    )
                  }
                }
              }
            } else {
              LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().testTag("category_folder_grid"),
              ) {
                items(uiState.categoryFolderGroups, key = { it.folderPath }) { group ->
                  CategoryFolderGridCard(
                    group = group,
                    compact = false,
                    dense = false,
                    onClick = { onOpenCategoryFolder(group.folderPath) },
                    modifier = Modifier.animateItem(),
                  )
                }
              }
            }
          }
          "folder_list" -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("category_folder_list"),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
              itemsIndexed(
                items = uiState.categoryFolderGroups,
                key = { _, group -> group.folderPath },
              ) { index, group ->
                CategoryFolderListRow(
                  group = group,
                  showDivider = index < uiState.categoryFolderGroups.lastIndex,
                  onClick = { onOpenCategoryFolder(group.folderPath) },
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
          "grid" -> {
            val isMediaGallery =
              category == ManagementCategory.IMAGES || category == ManagementCategory.VIDEOS
            if (isMediaGallery) {
              BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val baseCols = uiState.appSettings.mediaGridColumns
                val columns =
                  if (maxWidth >= 600.dp) (baseCols + 2).coerceAtLeast(4) else baseCols
                LazyVerticalGrid(
                  columns = GridCells.Fixed(columns),
                  contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                  verticalArrangement = Arrangement.spacedBy(3.dp),
                  modifier = Modifier.fillMaxSize().testTag("category_file_grid"),
                ) {
                  items(uiState.filteredCategoryItems, key = { it.path }) { item ->
                    val isSelected = item.path in uiState.selectedItemPaths
                    MediaGridTile(
                      item = item,
                      isSelectionMode = uiState.isSelectionMode,
                      isSelected = isSelected,
                      onClick = {
                        if (uiState.isSelectionMode) onToggleItemSelection(item) else onFileClick(item)
                      },
                      onLongClick = { onFileLongClick(item) },
                      modifier = Modifier.animateItem(),
                    )
                  }
                }
              }
            } else {
              LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().testTag("category_file_grid"),
              ) {
                items(uiState.filteredCategoryItems, key = { it.path }) { item ->
                  val isSelected = item.path in uiState.selectedItemPaths
                  FileGridCard(
                    item = item,
                    showExtension = uiState.appSettings.showExtensions,
                    isSelectionMode = uiState.isSelectionMode,
                    isSelected = isSelected,
                    isContextMenuExpanded = uiState.contextMenuFile?.path == item.path,
                    onClick = {
                      if (uiState.isSelectionMode) onToggleItemSelection(item) else onFileClick(item)
                    },
                    onLongClick = { onFileLongClick(item) },
                    onMoreClick = { onShowContextMenu(item) },
                    onDismissContextMenu = onDismissContextMenu,
                    onActionCopy = { onStartCopy(item) },
                    onActionRename = { onOpenRename(item) },
                    onActionMove = { onStartMove(item) },
                    onActionMoveToTrash = { onMoveToTrash(item) },
                    onActionOpenWith = { onOpenWithExternal(item) },
                    onActionViewDetails = { onOpenFileDetails(item) },
                    onActionShare = { onShareItem(item) },
                    onActionAddToCollection = { onAddToCollection(item) },
                    onActionEdit =
                      if (FileFormatUtils.detectViewerType(item).let { it == ViewerType.IMAGE || it == ViewerType.VIDEO }) {
                        { onEditItem(item) }
                      } else {
                        null
                      },
                    onActionExtract =
                      if (!item.isDirectory && FileFormatUtils.detectViewerType(item) == ViewerType.ZIP) {
                        { onExtractItem(item) }
                      } else {
                        null
                      },
                    onActionConvert =
                      if (!item.isDirectory && ConversionCapabilityAnalyzer.isConvertible(item)) {
                        { onConvertItem(item) }
                      } else {
                        null
                      },
                    modifier = Modifier.animateItem(),
                  )
                }
              }
            }
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("category_file_list"),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
              itemsIndexed(
                items = uiState.filteredCategoryItems,
                key = { _, item -> item.path },
              ) { index, item ->
                val isSelected = item.path in uiState.selectedItemPaths
                FileListRow(
                  item = item,
                  showExtension = uiState.appSettings.showExtensions,
                  isSelectionMode = uiState.isSelectionMode,
                  isSelected = isSelected,
                  isContextMenuExpanded = uiState.contextMenuFile?.path == item.path,
                  onClick = {
                    if (uiState.isSelectionMode) onToggleItemSelection(item) else onFileClick(item)
                  },
                  onLongClick = { onFileLongClick(item) },
                  onMoreClick = { onShowContextMenu(item) },
                  onDismissContextMenu = onDismissContextMenu,
                  onActionCopy = { onStartCopy(item) },
                  onActionRename = { onOpenRename(item) },
                  onActionMove = { onStartMove(item) },
                  onActionMoveToTrash = { onMoveToTrash(item) },
                  onActionOpenWith = { onOpenWithExternal(item) },
                  onActionViewDetails = { onOpenFileDetails(item) },
                  onActionShare = { onShareItem(item) },
                  onActionAddToCollection = { onAddToCollection(item) },
                  onActionEdit =
                    if (FileFormatUtils.detectViewerType(item).let { it == ViewerType.IMAGE || it == ViewerType.VIDEO }) {
                      { onEditItem(item) }
                    } else {
                      null
                    },
                  onActionExtract =
                    if (!item.isDirectory && FileFormatUtils.detectViewerType(item) == ViewerType.ZIP) {
                      { onExtractItem(item) }
                    } else {
                      null
                    },
                  onActionConvert =
                    if (!item.isDirectory && ConversionCapabilityAnalyzer.isConvertible(item)) {
                      { onConvertItem(item) }
                    } else {
                      null
                    },
                  showDivider = index < uiState.filteredCategoryItems.lastIndex,
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CategoryFolderGridCard(
  group: CategoryFolderGroup,
  compact: Boolean = false,
  dense: Boolean = false,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val cardCorner = if (dense) 12.dp else if (compact) 14.dp else 16.dp
  val cardPadding = if (dense) 5.dp else if (compact) 6.dp else 8.dp

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(cardCorner))
        .clickable(onClick = onClick)
        .testTag("category_folder_grid_${group.folderName}"),
    shape = RoundedCornerShape(cardCorner),
    color = colors.surfaceContainer,
    tonalElevation = 1.dp,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f)),
  ) {
    Column(modifier = Modifier.padding(cardPadding)) {
      Box(
        modifier =
          Modifier.fillMaxWidth().aspectRatio(if (compact) 1f else 1.1f),
      ) {
        val preview = group.previewItem
        if (preview != null) {
          StorageItemGridPreview(
            item = preview,
            height = if (dense) 96.dp else 148.dp,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Box(
            modifier =
              Modifier.fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.primaryContainer.copy(alpha = 0.62f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Folder,
              contentDescription = stringResource(R.string.cd_folder_icon),
              tint = colors.primary,
              modifier = Modifier.size(if (dense) 28.dp else 36.dp),
            )
          }
        }

        Row(
          modifier =
            Modifier.align(Alignment.TopStart)
              .padding(if (dense) 4.dp else 6.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(colors.surface.copy(alpha = 0.90f))
              .border(0.5.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
              .padding(
                horizontal = if (dense) 5.dp else 7.dp,
                vertical = if (dense) 2.dp else 3.dp,
              ),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(if (dense) 11.dp else 13.dp),
          )
          Text(
            text = group.itemCount.toString(),
            style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
          )
        }
      }

      Spacer(modifier = Modifier.height(if (dense) 5.dp else if (compact) 7.dp else 10.dp))

      Text(
        text = group.folderName,
        style =
          if (dense) {
            typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
          } else if (compact) {
            typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
          } else {
            typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 19.sp)
          },
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      if (!dense) {
        Spacer(modifier = Modifier.height(2.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = group.parentLocationHint,
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 4.dp),
          )
          if (!compact) {
            Text(
              text = stringResource(R.string.item_count_format, group.itemCount),
              style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = colors.primary,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CategoryFolderListRow(
  group: CategoryFolderGroup,
  showDivider: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(14.dp))
          .clickable(onClick = onClick)
          .padding(horizontal = 12.dp, vertical = 12.dp)
          .testTag("category_folder_row_${group.folderName}"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Folder,
          contentDescription = stringResource(R.string.cd_folder_icon),
          tint = colors.primary,
          modifier = Modifier.size(24.dp),
        )
      }

      Spacer(modifier = Modifier.width(14.dp))

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text(
          text = group.folderName,
          style = typography.titleSmall,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            "${group.parentLocationHint} • ${stringResource(R.string.item_count_format, group.itemCount)}",
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
    }

    if (showDivider) {
      HorizontalDivider(
        modifier = Modifier.padding(start = 74.dp, end = 12.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )
    }
  }
}

@Composable
private fun TrashListScreen(
  uiState: LocusUiState,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onTrashItemClick: (TrashedEntry) -> Unit,
  onTrashItemLongClick: (TrashedEntry) -> Unit,
  onRestoreTrash: (List<TrashedEntry>) -> Unit,
  onRequestPermanentDelete: (List<TrashedEntry>) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("trash_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_navigate_up),
        )
      }
      Text(
        text = stringResource(R.string.category_trash),
        style = typography.titleMedium,
        color = colors.onBackground,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = stringResource(R.string.item_count_format, uiState.trashItems.size),
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(end = 4.dp),
      )
      RefreshIconButton(
        isRefreshing = uiState.isLoadingTrash,
        onClick = onRefresh,
        modifier = Modifier.testTag("refresh_trash_button"),
      )
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      val trashState =
        when {
          uiState.isLoadingTrash -> "loading"
          uiState.trashItems.isEmpty() -> "empty"
          else -> "list"
        }
      AnimatedContent(
        targetState = trashState,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "TrashContentTransition",
      ) { state ->
        when (state) {
          "loading" -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(color = colors.primary, strokeWidth = 2.5.dp)
            }
          }
          "empty" -> {
            CategoryEmptyState(
              title = stringResource(R.string.trash_empty_title),
              subtitle = stringResource(R.string.trash_empty_subtitle),
              icon = Icons.Outlined.DeleteOutline,
            )
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("trash_list"),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
              itemsIndexed(
                items = uiState.trashItems,
                key = { _, entry -> entry.id },
              ) { index, entry ->
                TrashItemRow(
                  entry = entry,
                  showExtension = uiState.appSettings.showExtensions,
                  isSelectionMode = uiState.isTrashSelectionMode,
                  isSelected = entry.id in uiState.selectedTrashIds,
                  onClick = { onTrashItemClick(entry) },
                  onLongClick = { onTrashItemLongClick(entry) },
                  onRestore = { onRestoreTrash(listOf(entry)) },
                  onPermanentDelete = { onRequestPermanentDelete(listOf(entry)) },
                  showDivider = index < uiState.trashItems.lastIndex,
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrashItemRow(
  entry: TrashedEntry,
  showExtension: Boolean,
  isSelectionMode: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  onRestore: () -> Unit,
  onPermanentDelete: () -> Unit,
  showDivider: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var menuExpanded by remember { mutableStateOf(false) }

  val shownName =
    FileFormatUtils.formatDisplayName(entry.originalName, entry.isDirectory, showExtension)

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(14.dp))
          .background(if (isSelected) colors.primaryContainer.copy(alpha = 0.35f) else Color.Transparent)
          .then(
            if (isSelected) {
              Modifier.border(1.dp, colors.primary.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            } else {
              Modifier
            },
          )
          .combinedClickable(
            onClick = { if (isSelectionMode) onClick() else menuExpanded = true },
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onLongClick()
            },
          )
          .padding(horizontal = 12.dp, vertical = 12.dp)
          .testTag("trash_row_${entry.originalName}"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isSelectionMode) {
        SelectionIndicator(isSelected = isSelected)
        Spacer(modifier = Modifier.width(12.dp))
      }

      if (!entry.isDirectory) {
        val trashPreviewItem =
          remember(entry.id, entry.trashedPath) {
            StorageItem(
              path = entry.trashedPath,
              parentPath = entry.originalParentPath,
              displayName = entry.originalName,
              extension = entry.extension,
              mimeType = entry.mimeType,
              sizeBytes = entry.sizeBytes,
              lastModifiedMillis = entry.trashedAtMillis,
              isDirectory = false,
            )
          }
        StorageItemBadge(item = trashPreviewItem, containerSize = 46.dp, iconSize = 22.dp)
      } else {
        StorageCategoryBadge(
          isDirectory = true,
          extension = entry.extension,
          mimeType = entry.mimeType,
        )
      }

      Spacer(modifier = Modifier.width(14.dp))

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = shownName,
          style = typography.titleSmall,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = stringResource(R.string.trash_original_location_format, entry.originalParentPath),
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (!entry.isDirectory) {
            Text(
              text = FileFormatUtils.formatFileSize(entry.sizeBytes),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
          val trashedDate = FileFormatUtils.formatDateTime(entry.trashedAtMillis)
          if (trashedDate != null) {
            Text(
              text = trashedDate,
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }

      if (!isSelectionMode) {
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
              text = { Text(stringResource(R.string.action_restore)) },
              leadingIcon = { Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onRestore()
              },
            )
            DropdownMenuItem(
              text = {
                Text(
                  text = stringResource(R.string.action_delete_permanently),
                  color = colors.error,
                )
              },
              leadingIcon = {
                Icon(
                  Icons.Outlined.DeleteForever,
                  contentDescription = null,
                  tint = colors.error,
                )
              },
              onClick = {
                menuExpanded = false
                onPermanentDelete()
              },
            )
          }
        }
      }
    }

    if (showDivider && !isSelected) {
      HorizontalDivider(
        modifier = Modifier.padding(start = 70.dp, end = 12.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )
    }
  }
}

@Composable
private fun PermanentDeleteConfirmDialog(
  entries: List<TrashedEntry>,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val message =
    if (entries.size == 1) {
      stringResource(R.string.permanent_delete_message_single, entries.first().originalName)
    } else {
      stringResource(R.string.permanent_delete_message_batch, entries.size)
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Outlined.DeleteForever,
        contentDescription = null,
        tint = colors.error,
      )
    },
    title = { Text(stringResource(R.string.permanent_delete_title)) },
    text = { Text(message) },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
        modifier = Modifier.testTag("confirm_permanent_delete_button"),
      ) {
        Text(stringResource(R.string.action_delete_permanently))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("cancel_permanent_delete_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
private fun CategoryEmptyState(
  title: String,
  subtitle: String,
  icon: ImageVector,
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
        tint = colors.onSurfaceVariant,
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

private fun categoryMeta(category: ManagementCategory): Pair<Int, ImageVector> {
  return when (category) {
    ManagementCategory.IMAGES -> R.string.category_images to Icons.Outlined.Image
    ManagementCategory.VIDEOS -> R.string.category_videos to Icons.Outlined.VideoFile
    ManagementCategory.AUDIO -> R.string.category_audio to Icons.Outlined.AudioFile
    ManagementCategory.DOCUMENTS -> R.string.category_documents to Icons.Outlined.Description
    ManagementCategory.DOWNLOADS -> R.string.category_downloads to Icons.Outlined.Download
    ManagementCategory.APPS -> R.string.category_apps to Icons.Outlined.Android
    ManagementCategory.ARCHIVES -> R.string.category_archives to Icons.Outlined.FolderZip
    ManagementCategory.RECENT -> R.string.category_recent to Icons.Outlined.Schedule
    ManagementCategory.TRASH -> R.string.category_trash to Icons.Outlined.DeleteOutline
    ManagementCategory.OTHER -> R.string.category_other to Icons.AutoMirrored.Outlined.InsertDriveFile
  }
}
