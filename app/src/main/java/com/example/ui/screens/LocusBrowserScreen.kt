package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppThemeMode
import com.example.data.BreadcrumbNode
import com.example.data.FileViewMode
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.StorageItem
import com.example.data.StorageRoot
import com.example.data.TrashedEntry
import com.example.ui.LocusUiState
import com.example.ui.MainTab
import com.example.ui.components.FileDetailsBottomSheet
import com.example.ui.components.FileGridCard
import com.example.ui.components.FileListRow
import com.example.ui.components.MoveDestinationSheet

@Composable
fun LocusBrowserScreen(
  uiState: LocusUiState,
  snackbarHostState: SnackbarHostState,
  onSelectTab: (MainTab) -> Unit,
  onOpenSettings: () -> Unit,
  onCloseSettings: () -> Unit,
  onSelectThemeMode: (AppThemeMode) -> Unit,
  onSelectViewMode: (FileViewMode) -> Unit,
  onToggleShowExtensions: (Boolean) -> Unit,
  onRequestAllFilesPermission: () -> Unit,
  onSwitchRoot: (StorageRoot) -> Unit,
  onNavigateUp: () -> Unit,
  onNavigateBreadcrumb: (Int) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onFolderClick: (StorageItem) -> Unit,
  onFileClick: (StorageItem) -> Unit,
  onFileDetailsClick: (StorageItem) -> Unit,
  onEnterSelectionMode: (StorageItem) -> Unit,
  onToggleItemSelection: (StorageItem) -> Unit,
  onToggleSelectAllItems: () -> Unit,
  onClearSelection: () -> Unit,
  onMoveSelectedItems: () -> Unit,
  onTrashSelectedItems: () -> Unit,
  onMoveToTrash: (StorageItem) -> Unit,
  onShowContextMenu: (StorageItem) -> Unit,
  onDismissContextMenu: () -> Unit,
  onRetry: () -> Unit,
  onDismissDetails: () -> Unit,
  onStartMove: (StorageItem) -> Unit,
  onDismissMoveFlow: () -> Unit,
  onSwitchPickerRoot: (StorageRoot) -> Unit,
  onOpenPickerFolder: (StorageItem) -> Unit,
  onNavigatePickerBreadcrumb: (Int) -> Unit,
  onSelectMoveDestination: () -> Unit,
  onBackFromMoveConfirm: () -> Unit,
  onExecuteMove: (MoveConflictResolution) -> Unit,
  onDismissConflictDialog: () -> Unit,
  onOpenCategory: (ManagementCategory) -> Unit,
  onCloseCategory: () -> Unit,
  onRefreshCategorySummary: () -> Unit,
  onCategorySearchChange: (String) -> Unit,
  onEnterTrashSelection: (TrashedEntry) -> Unit,
  onToggleTrashSelection: (TrashedEntry) -> Unit,
  onToggleSelectAllTrash: () -> Unit,
  onClearTrashSelection: () -> Unit,
  onRestoreTrash: (List<TrashedEntry>) -> Unit,
  onRequestPermanentDelete: (List<TrashedEntry>) -> Unit,
  onConfirmPermanentDelete: () -> Unit,
  onDismissPermanentDelete: () -> Unit,
) {
  if (uiState.isSettingsOpen) {
    SettingsScreen(
      settings = uiState.appSettings,
      onSelectThemeMode = onSelectThemeMode,
      onSelectViewMode = onSelectViewMode,
      onToggleShowExtensions = onToggleShowExtensions,
      onBack = onCloseSettings,
    )
    return
  }

  // Handle Back cleanly for selection mode and folder hierarchy
  BackHandler(
    enabled =
      uiState.isSelectionMode ||
        uiState.isTrashSelectionMode ||
        (uiState.selectedTab == MainTab.MAIN_STORAGE && uiState.canNavigateUp),
  ) {
    when {
      uiState.isSelectionMode -> onClearSelection()
      uiState.isTrashSelectionMode -> onClearTrashSelection()
      else -> onNavigateUp()
    }
  }

  val colors = MaterialTheme.colorScheme

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    bottomBar = {
      when {
        uiState.isSelectionMode -> {
          SelectionBatchBar(
            onMoveSelected = onMoveSelectedItems,
            onTrashSelected = onTrashSelectedItems,
          )
        }
        uiState.isTrashSelectionMode -> {
          val selectedEntries = uiState.trashItems.filter { it.id in uiState.selectedTrashIds }
          TrashSelectionBatchBar(
            onRestoreSelected = { onRestoreTrash(selectedEntries) },
            onDeleteSelected = { onRequestPermanentDelete(selectedEntries) },
          )
        }
        else -> {
          LocusBottomNavigationBar(
            selectedTab = uiState.selectedTab,
            onSelectTab = onSelectTab,
          )
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
        when {
          uiState.isSelectionMode -> {
            SelectionTopBar(
              selectedCount = uiState.selectedItemPaths.size,
              onExitSelection = onClearSelection,
              onToggleSelectAll = onToggleSelectAllItems,
            )
          }
          uiState.isTrashSelectionMode -> {
            SelectionTopBar(
              selectedCount = uiState.selectedTrashIds.size,
              onExitSelection = onClearTrashSelection,
              onToggleSelectAll = onToggleSelectAllTrash,
            )
          }
          else -> {
            LocusTopHeader(
              uiState = uiState,
              onRefresh = onRetry,
              onSwitchRoot = onSwitchRoot,
              onNavigateUp = onNavigateUp,
              onOpenSettings = onOpenSettings,
            )
          }
        }

        AnimatedContent(
          targetState = uiState.selectedTab,
          transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
          label = "MainTabTransition",
          modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { tab ->
          when (tab) {
            MainTab.MAIN_STORAGE -> {
              MainStorageContent(
                uiState = uiState,
                onRequestAllFilesPermission = onRequestAllFilesPermission,
                onNavigateBreadcrumb = onNavigateBreadcrumb,
                onSearchQueryChange = onSearchQueryChange,
                onFolderClick = onFolderClick,
                onFileClick = onFileClick,
                onFileDetailsClick = onFileDetailsClick,
                onEnterSelectionMode = onEnterSelectionMode,
                onToggleItemSelection = onToggleItemSelection,
                onShowContextMenu = onShowContextMenu,
                onDismissContextMenu = onDismissContextMenu,
                onStartMove = onStartMove,
                onMoveToTrash = onMoveToTrash,
                onRetry = onRetry,
              )
            }
            MainTab.FILE_MANAGEMENT -> {
              FileManagementScreen(
                uiState = uiState,
                onOpenCategory = onOpenCategory,
                onCloseCategory = onCloseCategory,
                onRefreshSummary = onRefreshCategorySummary,
                onCategorySearchChange = onCategorySearchChange,
                onFileClick = onFileClick,
                onFileLongClick = onEnterSelectionMode,
                onToggleItemSelection = onToggleItemSelection,
                onOpenFileDetails = onFileDetailsClick,
                onShowContextMenu = onShowContextMenu,
                onDismissContextMenu = onDismissContextMenu,
                onStartMove = onStartMove,
                onMoveToTrash = onMoveToTrash,
                onTrashItemClick = { entry -> onToggleTrashSelection(entry) },
                onTrashItemLongClick = { entry -> onEnterTrashSelection(entry) },
                onRestoreTrash = onRestoreTrash,
                onRequestPermanentDelete = onRequestPermanentDelete,
                onConfirmPermanentDelete = onConfirmPermanentDelete,
                onDismissPermanentDelete = onDismissPermanentDelete,
              )
            }
            MainTab.CONVERT -> {
              ConvertPlaceholderScreen()
            }
          }
        }
      }
    }
  }

  val details = uiState.selectedFileDetails
  if (details != null) {
    FileDetailsBottomSheet(
      details = details,
      onDismiss = onDismissDetails,
      onMoveClick = { onStartMove(details.item) },
    )
  }

  val moveState = uiState.movePickerState
  if (moveState != null) {
    MoveDestinationSheet(
      state = moveState,
      storageRoots = uiState.storageRoots,
      onDismiss = onDismissMoveFlow,
      onSwitchRoot = onSwitchPickerRoot,
      onOpenFolder = onOpenPickerFolder,
      onNavigateBreadcrumb = onNavigatePickerBreadcrumb,
      onSelectDestination = onSelectMoveDestination,
      onBackFromConfirm = onBackFromMoveConfirm,
      onExecuteMove = onExecuteMove,
      onDismissConflict = onDismissConflictDialog,
    )
  }
}

@Composable
private fun LocusTopHeader(
  uiState: LocusUiState,
  onRefresh: () -> Unit,
  onSwitchRoot: (StorageRoot) -> Unit,
  onNavigateUp: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var rootMenuExpanded by remember { mutableStateOf(false) }

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AnimatedVisibility(
      visible = uiState.selectedTab == MainTab.MAIN_STORAGE && uiState.canNavigateUp,
    ) {
      IconButton(
        onClick = onNavigateUp,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("navigate_up_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_navigate_up),
          tint = colors.onSurface,
        )
      }
    }

    Column(modifier = Modifier.weight(1f)) {
      val titleText =
        when (uiState.selectedTab) {
          MainTab.MAIN_STORAGE -> stringResource(R.string.app_name)
          MainTab.FILE_MANAGEMENT -> stringResource(R.string.file_management_title)
          MainTab.CONVERT -> stringResource(R.string.convert_title)
        }
      Text(
        text = titleText,
        style = typography.titleLarge,
        color = colors.onBackground,
      )
      val activeRoot = uiState.activeRoot
      if (uiState.selectedTab == MainTab.MAIN_STORAGE && uiState.hasPermission && activeRoot != null) {
        Box {
          Row(
            modifier =
              Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(enabled = uiState.storageRoots.size > 1) { rootMenuExpanded = true }
                .padding(vertical = 2.dp, horizontal = 2.dp)
                .testTag("root_switcher_button"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Storage,
              contentDescription = stringResource(R.string.cd_switch_storage),
              tint = colors.primary,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = activeRoot.displayName,
              style = typography.labelMedium,
              color = colors.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (uiState.storageRoots.size > 1) {
              Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
              )
            }
          }

          DropdownMenu(
            expanded = rootMenuExpanded,
            onDismissRequest = { rootMenuExpanded = false },
          ) {
            uiState.storageRoots.forEach { root ->
              DropdownMenuItem(
                text = { Text(root.displayName) },
                onClick = {
                  rootMenuExpanded = false
                  onSwitchRoot(root)
                },
              )
            }
          }
        }
      }
    }

    if (uiState.selectedTab == MainTab.MAIN_STORAGE && uiState.hasPermission) {
      IconButton(
        onClick = onRefresh,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("refresh_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = stringResource(R.string.cd_refresh),
          tint = colors.onSurfaceVariant,
        )
      }
    }

    IconButton(
      onClick = onOpenSettings,
      modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.Settings,
        contentDescription = stringResource(R.string.cd_settings),
        tint = colors.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun SelectionTopBar(
  selectedCount: Int,
  onExitSelection: () -> Unit,
  onToggleSelectAll: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    color = colors.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().testTag("selection_top_bar"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onExitSelection,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("exit_selection_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(R.string.cd_exit_selection),
          tint = colors.onSurface,
        )
      }
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = stringResource(R.string.selection_count_format, selectedCount),
        style = typography.titleMedium,
        color = colors.onSurface,
        modifier = Modifier.weight(1f).testTag("selection_count_text"),
      )
      TextButton(
        onClick = onToggleSelectAll,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("select_all_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.DoneAll,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_select_all))
      }
    }
  }
}

@Composable
private fun SelectionBatchBar(
  onMoveSelected: () -> Unit,
  onTrashSelected: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Surface(
    color = colors.surface,
    tonalElevation = 4.dp,
    modifier = Modifier.fillMaxWidth().testTag("selection_batch_bar"),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedButton(
        onClick = onMoveSelected,
        modifier = Modifier.weight(1f).height(48.dp).testTag("batch_move_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.action_move_selected))
      }

      Button(
        onClick = onTrashSelected,
        modifier = Modifier.weight(1f).height(48.dp).testTag("batch_trash_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
      ) {
        Icon(
          imageVector = Icons.Outlined.DeleteOutline,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.action_trash_selected))
      }
    }
  }
}

@Composable
private fun TrashSelectionBatchBar(
  onRestoreSelected: () -> Unit,
  onDeleteSelected: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Surface(
    color = colors.surface,
    tonalElevation = 4.dp,
    modifier = Modifier.fillMaxWidth().testTag("trash_selection_batch_bar"),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedButton(
        onClick = onRestoreSelected,
        modifier = Modifier.weight(1f).height(48.dp).testTag("batch_restore_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.RestoreFromTrash,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_restore))
      }

      Button(
        onClick = onDeleteSelected,
        modifier = Modifier.weight(1f).height(48.dp).testTag("batch_permanent_delete_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
      ) {
        Icon(
          imageVector = Icons.Outlined.DeleteForever,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_delete_permanently))
      }
    }
  }
}

@Composable
private fun LocusBottomNavigationBar(
  selectedTab: MainTab,
  onSelectTab: (MainTab) -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  NavigationBar(
    containerColor = colors.surface,
    tonalElevation = 2.dp,
    modifier = Modifier.testTag("bottom_navigation_bar"),
  ) {
    NavigationBarItem(
      selected = selectedTab == MainTab.MAIN_STORAGE,
      onClick = { onSelectTab(MainTab.MAIN_STORAGE) },
      icon = {
        Icon(
          imageVector =
            if (selectedTab == MainTab.MAIN_STORAGE) Icons.Rounded.Folder else Icons.Outlined.Folder,
          contentDescription = null,
        )
      },
      label = { Text(stringResource(R.string.nav_main_storage), maxLines = 1) },
      modifier = Modifier.testTag("nav_tab_main_storage"),
    )
    NavigationBarItem(
      selected = selectedTab == MainTab.FILE_MANAGEMENT,
      onClick = { onSelectTab(MainTab.FILE_MANAGEMENT) },
      icon = {
        Icon(
          imageVector =
            if (selectedTab == MainTab.FILE_MANAGEMENT) {
              Icons.Rounded.Category
            } else {
              Icons.Outlined.Category
            },
          contentDescription = null,
        )
      },
      label = { Text(stringResource(R.string.nav_file_management), maxLines = 1) },
      modifier = Modifier.testTag("nav_tab_file_management"),
    )
    NavigationBarItem(
      selected = selectedTab == MainTab.CONVERT,
      onClick = { onSelectTab(MainTab.CONVERT) },
      icon = {
        Icon(
          imageVector =
            if (selectedTab == MainTab.CONVERT) Icons.Rounded.Transform else Icons.Outlined.Transform,
          contentDescription = null,
        )
      },
      label = { Text(stringResource(R.string.nav_convert), maxLines = 1) },
      modifier = Modifier.testTag("nav_tab_convert"),
    )
  }
}

@Composable
private fun MainStorageContent(
  uiState: LocusUiState,
  onRequestAllFilesPermission: () -> Unit,
  onNavigateBreadcrumb: (Int) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onFolderClick: (StorageItem) -> Unit,
  onFileClick: (StorageItem) -> Unit,
  onFileDetailsClick: (StorageItem) -> Unit,
  onEnterSelectionMode: (StorageItem) -> Unit,
  onToggleItemSelection: (StorageItem) -> Unit,
  onShowContextMenu: (StorageItem) -> Unit,
  onDismissContextMenu: () -> Unit,
  onStartMove: (StorageItem) -> Unit,
  onMoveToTrash: (StorageItem) -> Unit,
  onRetry: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  if (!uiState.hasPermission && !uiState.isLoading) {
    PermissionOnboardingState(
      showDeniedHint = uiState.permissionDeniedNotice,
      onRequestPermission = onRequestAllFilesPermission,
      modifier = Modifier.fillMaxSize(),
    )
    return
  }

  Column(modifier = Modifier.fillMaxSize()) {
    SearchBarInput(
      query = uiState.searchQuery,
      onQueryChange = onSearchQueryChange,
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )

    BreadcrumbStrip(
      breadcrumbs = uiState.breadcrumbs,
      itemCount = uiState.filteredItems.size,
      onNavigateBreadcrumb = onNavigateBreadcrumb,
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )

    Spacer(modifier = Modifier.height(4.dp))

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      val folderKey = uiState.currentFolderNode?.path ?: "root"
      AnimatedContent(
        targetState = folderKey,
        transitionSpec = {
          val direction = uiState.navigationDirection
          (slideInHorizontally(tween(220)) { w -> if (direction >= 0) w / 4 else -w / 4 } +
            fadeIn(tween(200))) togetherWith
            (slideOutHorizontally(tween(180)) { w -> if (direction >= 0) -w / 4 else w / 4 } +
              fadeOut(tween(160)))
        },
        label = "FolderNavigationTransition",
      ) { _ ->
        when {
          uiState.isLoading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(
                color = colors.primary,
                strokeWidth = 2.5.dp,
              )
            }
          }
          uiState.errorMessage != null -> {
            FolderErrorState(
              message = uiState.errorMessage,
              onRetry = onRetry,
            )
          }
          uiState.filteredItems.isEmpty() -> {
            EmptyListState(isSearchActive = uiState.searchQuery.isNotBlank())
          }
          uiState.appSettings.viewMode == FileViewMode.GRID -> {
            LazyVerticalGrid(
              columns = GridCells.Adaptive(minSize = 156.dp),
              contentPadding = PaddingValues(12.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxSize().testTag("file_grid"),
            ) {
              items(uiState.filteredItems, key = { it.path }) { item ->
                val isSelected = item.path in uiState.selectedItemPaths
                FileGridCard(
                  item = item,
                  showExtension = uiState.appSettings.showExtensions,
                  isSelectionMode = uiState.isSelectionMode,
                  isSelected = isSelected,
                  isContextMenuExpanded = uiState.contextMenuFile?.path == item.path,
                  onClick = {
                    when {
                      uiState.isSelectionMode -> onToggleItemSelection(item)
                      item.isDirectory -> onFolderClick(item)
                      else -> onFileClick(item)
                    }
                  },
                  onLongClick = {
                    if (uiState.isSelectionMode) {
                      onToggleItemSelection(item)
                    } else {
                      onEnterSelectionMode(item)
                    }
                  },
                  onMoreClick = { onShowContextMenu(item) },
                  onDismissContextMenu = onDismissContextMenu,
                  onActionOpenWith = { onFileClick(item) },
                  onActionViewDetails = { onFileDetailsClick(item) },
                  onActionMove = { onStartMove(item) },
                  onActionMoveToTrash = { onMoveToTrash(item) },
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("file_list"),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
              itemsIndexed(
                items = uiState.filteredItems,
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
                    when {
                      uiState.isSelectionMode -> onToggleItemSelection(item)
                      item.isDirectory -> onFolderClick(item)
                      else -> onFileClick(item)
                    }
                  },
                  onLongClick = {
                    if (uiState.isSelectionMode) {
                      onToggleItemSelection(item)
                    } else {
                      onEnterSelectionMode(item)
                    }
                  },
                  onMoreClick = { onShowContextMenu(item) },
                  onDismissContextMenu = onDismissContextMenu,
                  onActionOpenWith = { onFileClick(item) },
                  onActionViewDetails = { onFileDetailsClick(item) },
                  onActionMove = { onStartMove(item) },
                  onActionMoveToTrash = { onMoveToTrash(item) },
                  showDivider = index < uiState.filteredItems.lastIndex,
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
fun SearchBarInput(
  query: String,
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    modifier = modifier.fillMaxWidth().height(48.dp),
    color = colors.surfaceContainerLow,
    shape = RoundedCornerShape(14.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Rounded.Search,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
        if (query.isEmpty()) {
          Text(
            text = stringResource(R.string.search_placeholder),
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
          )
        }
        BasicTextField(
          value = query,
          onValueChange = onQueryChange,
          singleLine = true,
          textStyle = typography.bodyMedium.copy(color = colors.onSurface),
          cursorBrush = SolidColor(colors.primary),
          modifier = Modifier.fillMaxWidth().testTag("search_input"),
        )
      }
      if (query.isNotEmpty()) {
        IconButton(
          onClick = { onQueryChange("") },
          modifier = Modifier.size(36.dp).testTag("clear_search_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_clear_search),
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun BreadcrumbStrip(
  breadcrumbs: List<BreadcrumbNode>,
  itemCount: Int,
  onNavigateBreadcrumb: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      breadcrumbs.forEachIndexed { index, node ->
        val isCurrent = index == breadcrumbs.lastIndex
        Text(
          text = node.displayName,
          style = typography.labelLarge,
          color = if (isCurrent) colors.onBackground else colors.onSurfaceVariant,
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .clickable(enabled = !isCurrent) { onNavigateBreadcrumb(index) }
              .padding(horizontal = 6.dp, vertical = 4.dp)
              .testTag("breadcrumb_$index"),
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

    Spacer(modifier = Modifier.width(8.dp))

    Text(
      text = stringResource(R.string.item_count_format, itemCount),
      style = typography.labelSmall,
      color = colors.onSurfaceVariant,
      modifier =
        Modifier.clip(RoundedCornerShape(8.dp))
          .background(colors.surfaceContainerLow)
          .padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun PermissionOnboardingState(
  showDeniedHint: Boolean,
  onRequestPermission: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = modifier.padding(horizontal = 32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Image(
      painter = painterResource(id = R.drawable.img_empty_storage),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier =
        Modifier.width(220.dp)
          .height(165.dp)
          .clip(RoundedCornerShape(24.dp)),
    )

    Spacer(modifier = Modifier.height(28.dp))

    Text(
      text = stringResource(R.string.permission_title),
      style = typography.titleLarge,
      color = colors.onBackground,
      textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(10.dp))

    Text(
      text =
        stringResource(
          if (showDeniedHint) R.string.permission_denied_hint else R.string.permission_subtitle,
        ),
      style = typography.bodyMedium,
      color = if (showDeniedHint) colors.error else colors.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(28.dp))

    Button(
      onClick = onRequestPermission,
      modifier = Modifier.height(52.dp).testTag("grant_permission_button"),
      shape = RoundedCornerShape(14.dp),
      colors =
        ButtonDefaults.buttonColors(
          containerColor = colors.primary,
          contentColor = colors.onPrimary,
        ),
    ) {
      Icon(
        imageVector = Icons.Rounded.AdminPanelSettings,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Text(
        text = stringResource(R.string.action_grant_all_files),
        style = typography.labelLarge,
      )
    }
  }
}

@Composable
private fun EmptyListState(isSearchActive: Boolean) {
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
        imageVector =
          if (isSearchActive) Icons.Outlined.SearchOff else Icons.Outlined.FolderOpen,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(30.dp),
      )
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text =
        stringResource(
          if (isSearchActive) R.string.empty_search_title else R.string.empty_folder_title,
        ),
      style = typography.titleMedium,
      color = colors.onSurface,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text =
        stringResource(
          if (isSearchActive) R.string.empty_search_subtitle else R.string.empty_folder_subtitle,
        ),
      style = typography.bodyMedium,
      color = colors.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
private fun FolderErrorState(
  message: String,
  onRetry: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
      text = stringResource(R.string.load_error_generic, message),
      style = typography.bodyMedium,
      color = colors.error,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(18.dp))
    Button(onClick = onRetry, shape = RoundedCornerShape(12.dp)) {
      Text(stringResource(R.string.retry_action))
    }
  }
}
