package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AllFilesRepository
import com.example.data.AppThemeMode
import com.example.data.DataStoreSettingsRepository
import com.example.data.FileOpener
import com.example.data.InstalledAppsHelper
import com.example.data.LocusCollectionsDatabase
import com.example.data.RoomActivityRepository
import com.example.data.RoomCollectionRepository
import com.example.data.SeasonalEventManager
import com.example.data.SharedPreferencesSeasonalEventStore
import com.example.ui.LocusEvent
import com.example.ui.LocusViewModel
import com.example.ui.LocusViewModelFactory
import com.example.ui.screens.LocusBrowserScreen
import com.example.ui.theme.LocusTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val repository = AllFilesRepository(applicationContext)
    val settingsRepository = DataStoreSettingsRepository(applicationContext)
    val collectionsDatabase = LocusCollectionsDatabase.getInstance(applicationContext)
    val collectionRepository = RoomCollectionRepository(collectionsDatabase.collectionDao())
    val activityRepository = RoomActivityRepository(collectionsDatabase.activityDao())
    val seasonalEventStore = SharedPreferencesSeasonalEventStore(applicationContext)

    setContent {
      val context = LocalContext.current
      val lifecycleOwner = LocalLifecycleOwner.current
      val coroutineScope = rememberCoroutineScope()
      val viewModel: LocusViewModel =
        viewModel(
          factory =
            LocusViewModelFactory(
              repository = repository,
              settingsRepository = settingsRepository,
              collectionRepository = collectionRepository,
              activityRepository = activityRepository,
            ),
        )
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      val snackbarHostState = remember { SnackbarHostState() }

      val useDarkTheme =
        when (uiState.appSettings.themeMode) {
          AppThemeMode.SYSTEM -> isSystemInDarkTheme()
          AppThemeMode.LIGHT -> false
          AppThemeMode.DARK -> true
        }

      val legacyStorageLauncher =
        rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestMultiplePermissions(),
        ) { grants ->
          val allGranted = grants.values.isNotEmpty() && grants.values.all { it }
          viewModel.onLegacyPermissionResult(allGranted)
        }

      val allFilesSettingsLauncher =
        rememberLauncherForActivityResult(
          contract = ActivityResultContracts.StartActivityForResult(),
        ) {
          viewModel.refreshAccessStatus()
        }

      val safTreeLauncher =
        rememberLauncherForActivityResult(
          contract = ActivityResultContracts.OpenDocumentTree(),
        ) { uri ->
          if (uri != null) {
            viewModel.onSafTreeSelected(uri.toString())
          }
        }

      DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
          if (event == Lifecycle.Event.ON_RESUME) {
            viewModel.refreshAccessStatus()
          }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
      }

      LaunchedEffect(uiState.isBootstrappingSettings, uiState.showOnboarding) {
        if (!uiState.isBootstrappingSettings && !uiState.showOnboarding) {
          val greeting = SeasonalEventManager.consumeLaunchGreeting(store = seasonalEventStore)
          if (greeting != null) {
            snackbarHostState.showSnackbar(message = context.getString(greeting.messageResId))
          }
        }
      }

      LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
          when (event) {
            is LocusEvent.ShowSnackbar -> {
              snackbarHostState.showSnackbar(message = event.message)
            }
            is LocusEvent.OpenExternalApp -> {
              val resolvedUri = FileOpener.resolveShareableUri(context, event.item)
              when (
                val res =
                  if (resolvedUri == null && !event.item.isDirectory) {
                    FileOpener.OpenResult.Error("ファイルが見つかりません")
                  } else {
                    FileOpener.openWithSystemApp(
                      context = context,
                      item = event.item,
                      forceChooser = event.forceChooser,
                      preResolvedUri = resolvedUri,
                    )
                  }
              ) {
                FileOpener.OpenResult.Launched -> Unit
                is FileOpener.OpenResult.NoHandler -> {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.open_file_no_app, res.mimeType),
                  )
                }
                is FileOpener.OpenResult.Error -> {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.open_file_error, res.message),
                  )
                }
              }
            }
            is LocusEvent.ShareFile -> {
              val resolvedUri = FileOpener.resolveShareableUri(context, event.item)
              when (
                val res =
                  if (resolvedUri == null && !event.item.isDirectory) {
                    FileOpener.OpenResult.Error("共有対象のファイルが見つかりません")
                  } else {
                    FileOpener.shareItem(
                      context = context,
                      item = event.item,
                      preResolvedUri = resolvedUri,
                    )
                  }
              ) {
                FileOpener.OpenResult.Launched -> Unit
                is FileOpener.OpenResult.NoHandler -> {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.open_file_no_app, res.mimeType),
                  )
                }
                is FileOpener.OpenResult.Error -> {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.open_file_error, res.message),
                  )
                }
              }
            }
            is LocusEvent.LaunchApp -> {
              if (!InstalledAppsHelper.launchApp(context, event.packageName)) {
                snackbarHostState.showSnackbar(
                  context.getString(R.string.apps_launch_error),
                )
              }
            }
            is LocusEvent.OpenAppSystemSettings -> {
              if (!InstalledAppsHelper.openAppSystemSettings(context, event.packageName)) {
                snackbarHostState.showSnackbar(
                  context.getString(R.string.apps_launch_error),
                )
              }
            }
            is LocusEvent.SearchWithGoogleLens -> {
              val resolvedUri = FileOpener.resolveShareableUri(context, event.item)
              when (
                val res =
                  if (resolvedUri == null) {
                    FileOpener.OpenResult.Error("画像ファイルが見つかりません")
                  } else {
                    FileOpener.searchWithGoogleLens(
                      context = context,
                      item = event.item,
                      preResolvedUri = resolvedUri,
                    )
                  }
              ) {
                FileOpener.OpenResult.Launched -> Unit
                is FileOpener.OpenResult.NoHandler -> {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.image_lens_not_found),
                  )
                }
                is FileOpener.OpenResult.Error -> {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.image_lens_open_failed, res.message),
                  )
                }
              }
            }
          }
        }
      }

      val requestAllFilesPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          val packageIntent =
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
              data = Uri.parse("package:${context.packageName}")
            }
          try {
            allFilesSettingsLauncher.launch(packageIntent)
          } catch (_: Exception) {
            allFilesSettingsLauncher.launch(
              Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            )
          }
        } else {
          legacyStorageLauncher.launch(
            arrayOf(
              Manifest.permission.READ_EXTERNAL_STORAGE,
              Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ),
          )
        }
      }

      LocusTheme(
        darkTheme = useDarkTheme,
        uiScalePreset = uiState.appSettings.uiScalePreset,
      ) {
        LocusBrowserHost(
          uiState = uiState,
          snackbarHostState = snackbarHostState,
          viewModel = viewModel,
          onRequestAllFilesPermission = requestAllFilesPermission,
          onLaunchSafTreePicker = { safTreeLauncher.launch(null) },
          onRequestUsageAccess = {
            val intent =
              Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
              }
            try {
              allFilesSettingsLauncher.launch(intent)
            } catch (_: Exception) {
              runCatching {
                allFilesSettingsLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
              }.onFailure {
                coroutineScope.launch {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.storage_analysis_usage_access_subtitle),
                  )
                }
              }
            }
          },
        )
      }
    }
  }
}

@androidx.compose.runtime.Composable
private fun LocusBrowserHost(
  uiState: com.example.ui.LocusUiState,
  snackbarHostState: SnackbarHostState,
  viewModel: LocusViewModel,
  onRequestAllFilesPermission: () -> Unit,
  onLaunchSafTreePicker: () -> Unit,
  onRequestUsageAccess: () -> Unit,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val core = remember(viewModel) { CoreCallbacks(viewModel) }
  val ops = remember(viewModel) { FileOpsCallbacks(viewModel) }
  val extra =
    remember(viewModel, context, coroutineScope, snackbarHostState) {
      FeatureCallbacks(viewModel, context, coroutineScope, snackbarHostState)
    }

  LocusBrowserScreen(
    uiState = uiState,
    snackbarHostState = snackbarHostState,
    onSelectTab = core.onSelectTab,
    onOpenSettings = core.onOpenSettings,
    onCloseSettings = core.onCloseSettings,
    onSelectThemeMode = core.onSelectThemeMode,
    onSelectUiScalePreset = core.onSelectUiScalePreset,
    onSelectMediaGridColumns = core.onSelectMediaGridColumns,
    onSelectViewMode = core.onSelectViewMode,
    onSelectImageCategoryViewMode = core.onSelectImageCategoryViewMode,
    onSelectVideoCategoryViewMode = core.onSelectVideoCategoryViewMode,
    onSelectOtherCategoryViewMode = core.onSelectOtherCategoryViewMode,
    onToggleShowExtensions = core.onToggleShowExtensions,
    onToggleShowSystemApps = core.onToggleShowSystemApps,
    onToggleVideoLoop = core.onToggleVideoLoop,
    onSelectVideoSeekSeconds = core.onSelectVideoSeekSeconds,
    onSelectVideoQuality = core.onSelectVideoQuality,
    onSelectVideoOrientationMode = core.onSelectVideoOrientationMode,
    onSelectSort = core.onSelectSort,
    onToggleShowHiddenFolders = core.onToggleShowHiddenFolders,
    onRequestAllFilesPermission = onRequestAllFilesPermission,
    onOpenStorageSelector = core.onOpenStorageSelector,
    onCloseStorageSelector = core.onCloseStorageSelector,
    onSwitchRoot = core.onSwitchRoot,
    onLaunchSafTreePicker = onLaunchSafTreePicker,
    onReleaseSafRoot = core.onReleaseSafRoot,
    onNavigateUp = core.onNavigateUp,
    onNavigateBreadcrumb = core.onNavigateBreadcrumb,
    onSearchQueryChange = core.onSearchQueryChange,
    onFolderClick = ops.onFolderClick,
    onFileClick = ops.onFileClick,
    onFileDetailsClick = ops.onFileDetailsClick,
    onOpenWithExternal = ops.onOpenWithExternal,
    onShareItem = ops.onShareItem,
    onEnterSelectionMode = ops.onEnterSelectionMode,
    onToggleItemSelection = ops.onToggleItemSelection,
    onToggleSelectAllItems = ops.onToggleSelectAllItems,
    onClearSelection = ops.onClearSelection,
    onMoveSelectedItems = ops.onMoveSelectedItems,
    onCopySelectedItems = ops.onCopySelectedItems,
    onTrashSelectedItems = ops.onTrashSelectedItems,
    onMoveToTrash = ops.onMoveToTrash,
    onShowContextMenu = ops.onShowContextMenu,
    onDismissContextMenu = ops.onDismissContextMenu,
    onStartCopy = ops.onStartCopy,
    onOpenRename = ops.onOpenRename,
    onConfirmRename = ops.onConfirmRename,
    onDismissRename = ops.onDismissRename,
    onOpenCreateDialog = ops.onOpenCreateDialog,
    onConfirmCreateEntry = ops.onConfirmCreateEntry,
    onDismissCreateDialog = ops.onDismissCreateDialog,
    onRetry = ops.onRetry,
    onDismissDetails = ops.onDismissDetails,
    onStartMove = ops.onStartMove,
    onDismissMoveFlow = ops.onDismissMoveFlow,
    onSwitchPickerRoot = ops.onSwitchPickerRoot,
    onOpenPickerFolder = ops.onOpenPickerFolder,
    onNavigatePickerBreadcrumb = ops.onNavigatePickerBreadcrumb,
    onSelectMoveDestination = ops.onSelectMoveDestination,
    onBackFromMoveConfirm = ops.onBackFromMoveConfirm,
    onExecuteMove = ops.onExecuteMove,
    onDismissConflictDialog = ops.onDismissConflictDialog,
    onOpenCategory = ops.onOpenCategory,
    onCloseCategory = ops.onCloseCategory,
    onOpenCategoryFolder = ops.onOpenCategoryFolder,
    onCloseCategoryFolder = ops.onCloseCategoryFolder,
    onRefreshCategorySummary = ops.onRefreshCategorySummary,
    onRefreshInstalledApps = ops.onRefreshInstalledApps,
    onRefreshCategoryItems = ops.onRefreshCategoryItems,
    onCategorySearchChange = ops.onCategorySearchChange,
    onLaunchApp = ops.onLaunchApp,
    onOpenAppSystemSettings = ops.onOpenAppSystemSettings,
    onOpenAppDetails = ops.onOpenAppDetails,
    onDismissAppDetails = ops.onDismissAppDetails,
    onEnterTrashSelection = ops.onEnterTrashSelection,
    onToggleTrashSelection = ops.onToggleTrashSelection,
    onToggleSelectAllTrash = ops.onToggleSelectAllTrash,
    onClearTrashSelection = ops.onClearTrashSelection,
    onRestoreTrash = ops.onRestoreTrash,
    onRequestPermanentDelete = ops.onRequestPermanentDelete,
    onConfirmPermanentDelete = ops.onConfirmPermanentDelete,
    onDismissPermanentDelete = ops.onDismissPermanentDelete,
    onCloseViewer = extra.onCloseViewer,
    onDeleteImageFromViewer = extra.onDeleteImageFromViewer,
    onOpenImageEditor = extra.onOpenImageEditor,
    onCloseImageEditor = extra.onCloseImageEditor,
    onSaveEditedImageAsCopy = extra.onSaveEditedImageAsCopy,
    onSaveEditedImageOverwrite = extra.onSaveEditedImageOverwrite,
    onOpenVideoEditor = extra.onOpenVideoEditor,
    onCloseVideoEditor = extra.onCloseVideoEditor,
    onSaveEditedVideoAsCopy = extra.onSaveEditedVideoAsCopy,
    onSaveEditedVideoOverwrite = extra.onSaveEditedVideoOverwrite,
    onChangeTextViewerCharset = extra.onChangeTextViewerCharset,
    onSaveTextViewerContent = extra.onSaveTextViewerContent,
    onShowCopiedNotice = extra.onShowCopiedNotice,
    onOpenCollections = extra.onOpenCollections,
    onCloseCollections = extra.onCloseCollections,
    onOpenCollectionDetail = extra.onOpenCollectionDetail,
    onCloseCollectionDetail = extra.onCloseCollectionDetail,
    onCollectionSearchChange = extra.onCollectionSearchChange,
    onOpenCreateCollection = extra.onOpenCreateCollection,
    onDismissCreateCollection = extra.onDismissCreateCollection,
    onConfirmCreateCollection = extra.onConfirmCreateCollection,
    onOpenRenameCollection = extra.onOpenRenameCollection,
    onDismissRenameCollection = extra.onDismissRenameCollection,
    onConfirmRenameCollection = extra.onConfirmRenameCollection,
    onRequestDeleteCollection = extra.onRequestDeleteCollection,
    onDismissDeleteCollection = extra.onDismissDeleteCollection,
    onConfirmDeleteCollection = extra.onConfirmDeleteCollection,
    onOpenAddToCollection = extra.onOpenAddToCollection,
    onAddSelectedToCollection = extra.onAddSelectedToCollection,
    onDismissAddToCollectionSheet = extra.onDismissAddToCollectionSheet,
    onToggleTargetsInCollection = extra.onToggleTargetsInCollection,
    onRemoveSingleFromCollection = extra.onRemoveSingleFromCollection,
    onEnterCollectionEntrySelection = extra.onEnterCollectionEntrySelection,
    onToggleCollectionEntrySelection = extra.onToggleCollectionEntrySelection,
    onToggleSelectAllCollectionEntries = extra.onToggleSelectAllCollectionEntries,
    onClearCollectionEntrySelection = extra.onClearCollectionEntrySelection,
    onRemoveSelectedFromCollection = extra.onRemoveSelectedFromCollection,
    onRemoveMissingFromCollection = extra.onRemoveMissingFromCollection,
    onOpenCollectionEntryLocation = extra.onOpenCollectionEntryLocation,
    onTogglePinCollection = extra.onTogglePinCollection,
    onOpenStorageAnalysis = extra.onOpenStorageAnalysis,
    onCloseStorageAnalysis = extra.onCloseStorageAnalysis,
    onRefreshStorageAnalysis = extra.onRefreshStorageAnalysis,
    onNavigateStorageAnalysis = extra.onNavigateStorageAnalysis,
    onSelectStorageAnalysisChartMode = extra.onSelectStorageAnalysisChartMode,
    onMoveItemsToTrash = extra.onMoveItemsToTrash,
    onOpenTrashFromDrawer = extra.onOpenTrashFromDrawer,
    onOpenActivity = extra.onOpenActivity,
    onCloseActivity = extra.onCloseActivity,
    onClearActivityLogs = extra.onClearActivityLogs,
    onOpenAboutApp = extra.onOpenAboutApp,
    onCloseAboutApp = extra.onCloseAboutApp,
    onGlobalSearchQueryChange = extra.onGlobalSearchQueryChange,
    onOpenGlobalSearch = extra.onOpenGlobalSearch,
    onCloseGlobalSearch = extra.onCloseGlobalSearch,
    onOpenItemLocation = extra.onOpenItemLocation,
    onCompleteOnboarding = extra.onCompleteOnboarding,
    onSearchWithGoogleLens = extra.onSearchWithGoogleLens,
    onOpenCompressSelected = extra.onOpenCompressSelected,
    onDismissCompressDialog = extra.onDismissCompressDialog,
    onConfirmCompressArchive = extra.onConfirmCompressArchive,
    onOpenExtractArchive = extra.onOpenExtractArchive,
    onDismissExtractDialog = extra.onDismissExtractDialog,
    onConfirmExtractZip = extra.onConfirmExtractZip,
    onAddFilesToZip = extra.onAddFilesToZip,
    onCreateFolderInZip = extra.onCreateFolderInZip,
    onRenameZipEntry = extra.onRenameZipEntry,
    onDeleteZipEntry = extra.onDeleteZipEntry,
    onOpenConvertDialog = extra.onOpenConvertDialog,
    onDismissConvertDialog = extra.onDismissConvertDialog,
    onSelectConvertWorkspaceItems = extra.onSelectConvertWorkspaceItems,
    onLoadPickerDirectory = extra.onLoadPickerDirectory,
    onLoadPickerCategoryFiles = extra.onLoadPickerCategoryFiles,
    onSearchPickerAllStorage = extra.onSearchPickerAllStorage,
    onRemoveConvertWorkspaceItem = extra.onRemoveConvertWorkspaceItem,
    onClearConvertWorkspaceItems = extra.onClearConvertWorkspaceItems,
    onStartConversion = extra.onStartConversion,
    onCancelConversion = extra.onCancelConversion,
    onRequestUsageAccess = onRequestUsageAccess,
  )
}

private class CoreCallbacks(viewModel: LocusViewModel) {
  val onSelectTab = viewModel::selectTab
  val onOpenSettings = viewModel::openSettings
  val onCloseSettings = viewModel::closeSettings
  val onSelectThemeMode = viewModel::updateThemeMode
  val onSelectUiScalePreset = viewModel::updateUiScalePreset
  val onSelectMediaGridColumns = viewModel::updateMediaGridColumns
  val onSelectViewMode = viewModel::updateViewMode
  val onSelectImageCategoryViewMode = viewModel::updateImageCategoryViewMode
  val onSelectVideoCategoryViewMode = viewModel::updateVideoCategoryViewMode
  val onSelectOtherCategoryViewMode = viewModel::updateOtherCategoryViewMode
  val onToggleShowExtensions = viewModel::updateShowExtensions
  val onToggleShowSystemApps = viewModel::updateShowSystemApps
  val onToggleVideoLoop = viewModel::updateVideoLoopEnabled
  val onSelectVideoSeekSeconds = viewModel::updateVideoSeekSeconds
  val onSelectVideoQuality = viewModel::updateVideoQuality
  val onSelectVideoOrientationMode = viewModel::updateVideoOrientationMode
  val onSelectSort = viewModel::updateSort
  val onToggleShowHiddenFolders = viewModel::updateShowHiddenFolders
  val onOpenStorageSelector = viewModel::openStorageSelector
  val onCloseStorageSelector = viewModel::closeStorageSelector
  val onSwitchRoot = viewModel::switchRoot
  val onReleaseSafRoot = viewModel::releaseSafStorage
  val onNavigateUp: () -> Unit = { viewModel.navigateUp() }
  val onNavigateBreadcrumb = viewModel::navigateToBreadcrumb
  val onSearchQueryChange = viewModel::onSearchQueryChange
}

private class FileOpsCallbacks(viewModel: LocusViewModel) {
  val onFolderClick = viewModel::openFolder
  val onFileClick = viewModel::requestOpenFile
  val onFileDetailsClick = viewModel::openFileDetails
  val onOpenWithExternal = viewModel::openWithExternalApp
  val onShareItem = viewModel::shareItem
  val onEnterSelectionMode = viewModel::enterSelectionMode
  val onToggleItemSelection = viewModel::toggleItemSelection
  val onToggleSelectAllItems = viewModel::toggleSelectAllCurrentItems
  val onClearSelection = viewModel::clearSelection
  val onMoveSelectedItems = viewModel::moveSelectedItems
  val onCopySelectedItems = viewModel::copySelectedItems
  val onTrashSelectedItems = viewModel::trashSelectedItems
  val onMoveToTrash: (com.example.data.StorageItem) -> Unit = { item -> viewModel.moveItemsToTrash(listOf(item)) }
  val onShowContextMenu = viewModel::showContextMenu
  val onDismissContextMenu = viewModel::dismissContextMenu
  val onStartCopy = viewModel::startCopyFlow
  val onOpenRename = viewModel::openRenameDialog
  val onConfirmRename = viewModel::confirmRename
  val onDismissRename = viewModel::dismissRenameDialog
  val onOpenCreateDialog = viewModel::openCreateDialog
  val onConfirmCreateEntry = viewModel::createNewEntry
  val onDismissCreateDialog = viewModel::dismissCreateDialog
  val onRetry = viewModel::retryCurrentFolder
  val onDismissDetails = viewModel::dismissFileDetails
  val onStartMove = viewModel::startMoveFlow
  val onDismissMoveFlow = viewModel::dismissMoveFlow
  val onSwitchPickerRoot = viewModel::switchPickerRoot
  val onOpenPickerFolder = viewModel::openPickerFolder
  val onNavigatePickerBreadcrumb = viewModel::navigatePickerBreadcrumb
  val onSelectMoveDestination = viewModel::requestMoveConfirmation
  val onBackFromMoveConfirm = viewModel::backFromMoveConfirmation
  val onExecuteMove = viewModel::executeMove
  val onDismissConflictDialog = viewModel::dismissConflictDialog
  val onOpenCategory = viewModel::openCategory
  val onCloseCategory = viewModel::closeCategory
  val onOpenCategoryFolder = viewModel::openCategoryFolder
  val onCloseCategoryFolder = viewModel::closeCategoryFolder
  val onRefreshCategorySummary: () -> Unit = { viewModel.loadCategorySummary(forceRefresh = true) }
  val onRefreshInstalledApps: () -> Unit = { viewModel.loadInstalledApps(forceRefresh = true) }
  val onRefreshCategoryItems: () -> Unit = viewModel::refreshActiveCategory
  val onCategorySearchChange = viewModel::onCategorySearchQueryChange
  val onLaunchApp = viewModel::launchInstalledApp
  val onOpenAppSystemSettings = viewModel::openInstalledAppSystemSettings
  val onOpenAppDetails = viewModel::openInstalledAppDetails
  val onDismissAppDetails = viewModel::dismissInstalledAppDetails
  val onEnterTrashSelection = viewModel::enterTrashSelection
  val onToggleTrashSelection = viewModel::toggleTrashSelection
  val onToggleSelectAllTrash = viewModel::toggleSelectAllTrash
  val onClearTrashSelection = viewModel::clearTrashSelection
  val onRestoreTrash = viewModel::restoreTrashEntries
  val onRequestPermanentDelete = viewModel::requestPermanentDelete
  val onConfirmPermanentDelete = viewModel::confirmPermanentDelete
  val onDismissPermanentDelete = viewModel::dismissPermanentDeleteDialog
}

private class FeatureCallbacks(
  viewModel: LocusViewModel,
  context: android.content.Context,
  coroutineScope: kotlinx.coroutines.CoroutineScope,
  snackbarHostState: SnackbarHostState,
) {
  val onCloseViewer = viewModel::closeViewer
  val onDeleteImageFromViewer = viewModel::deleteImageFromViewer
  val onOpenImageEditor = viewModel::openImageEditor
  val onCloseImageEditor = viewModel::closeImageEditor
  val onSaveEditedImageAsCopy = viewModel::saveEditedImageAsCopy
  val onSaveEditedImageOverwrite = viewModel::saveEditedImageOverwrite
  val onOpenVideoEditor = viewModel::openVideoEditor
  val onCloseVideoEditor = viewModel::closeVideoEditor
  val onSaveEditedVideoAsCopy = viewModel::saveEditedVideoAsCopy
  val onSaveEditedVideoOverwrite = viewModel::saveEditedVideoOverwrite
  val onChangeTextViewerCharset = viewModel::changeTextViewerCharset
  val onSaveTextViewerContent = viewModel::saveTextViewerContent
  val onShowCopiedNotice: () -> Unit = {
    coroutineScope.launch {
      snackbarHostState.showSnackbar(context.getString(R.string.viewer_text_copied))
    }
  }
  val onOpenCollections = viewModel::openCollections
  val onCloseCollections = viewModel::closeCollections
  val onOpenCollectionDetail = viewModel::openCollectionDetail
  val onCloseCollectionDetail = viewModel::closeCollectionDetail
  val onCollectionSearchChange = viewModel::onCollectionSearchQueryChange
  val onOpenCreateCollection = viewModel::openCreateCollectionDialog
  val onDismissCreateCollection = viewModel::dismissCreateCollectionDialog
  val onConfirmCreateCollection = viewModel::createCollection
  val onOpenRenameCollection = viewModel::openRenameCollectionDialog
  val onDismissRenameCollection = viewModel::dismissRenameCollectionDialog
  val onConfirmRenameCollection = viewModel::updateCollection
  val onRequestDeleteCollection = viewModel::requestDeleteCollection
  val onDismissDeleteCollection = viewModel::dismissDeleteCollectionDialog
  val onConfirmDeleteCollection = viewModel::confirmDeleteCollection
  val onOpenAddToCollection = viewModel::openAddToCollectionSheet
  val onAddSelectedToCollection = viewModel::addSelectedToCollection
  val onDismissAddToCollectionSheet = viewModel::dismissAddToCollectionSheet
  val onToggleTargetsInCollection = viewModel::toggleTargetsInCollection
  val onRemoveSingleFromCollection: (String) -> Unit = { itemPath ->
    viewModel.removeItemsFromActiveCollection(listOf(itemPath))
  }
  val onEnterCollectionEntrySelection = viewModel::enterCollectionItemSelection
  val onToggleCollectionEntrySelection = viewModel::toggleCollectionItemSelection
  val onToggleSelectAllCollectionEntries = viewModel::toggleSelectAllCollectionItems
  val onClearCollectionEntrySelection = viewModel::clearCollectionSelection
  val onRemoveSelectedFromCollection = viewModel::removeSelectedCollectionItems
  val onRemoveMissingFromCollection = viewModel::removeMissingFromActiveCollection
  val onOpenCollectionEntryLocation = viewModel::openLocationInMainStorage
  val onTogglePinCollection = viewModel::toggleCollectionPinned
  val onOpenStorageAnalysis = viewModel::openStorageAnalysis
  val onCloseStorageAnalysis: () -> Unit = { viewModel.navigateStorageAnalysisBack() }
  val onRefreshStorageAnalysis: () -> Unit = { viewModel.refreshStorageAnalysis(forceRefresh = true) }
  val onNavigateStorageAnalysis = viewModel::navigateStorageAnalysis
  val onSelectStorageAnalysisChartMode = viewModel::setStorageAnalysisChartMode
  val onMoveItemsToTrash = viewModel::moveItemsToTrash
  val onOpenTrashFromDrawer = viewModel::openTrashFromDrawer
  val onOpenActivity = viewModel::openActivity
  val onCloseActivity = viewModel::closeActivity
  val onClearActivityLogs = viewModel::clearActivityLogs
  val onOpenAboutApp = viewModel::openAboutApp
  val onCloseAboutApp = viewModel::closeAboutApp
  val onGlobalSearchQueryChange = viewModel::onGlobalSearchQueryChange
  val onOpenGlobalSearch = viewModel::openGlobalSearch
  val onCloseGlobalSearch = viewModel::closeGlobalSearch
  val onOpenItemLocation = viewModel::openLocationInMainStorage
  val onCompleteOnboarding = viewModel::completeOnboarding
  val onSearchWithGoogleLens = viewModel::searchWithGoogleLens
  val onOpenCompressSelected = viewModel::openCompressDialogForSelected
  val onDismissCompressDialog = viewModel::dismissCompressDialog
  val onConfirmCompressArchive = viewModel::confirmCompressArchive
  val onOpenExtractArchive = viewModel::openExtractDialog
  val onDismissExtractDialog = viewModel::dismissExtractDialog
  val onConfirmExtractZip = viewModel::confirmExtractZip
  val onAddFilesToZip = viewModel::addFilesToActiveZip
  val onCreateFolderInZip = viewModel::createFolderInActiveZip
  val onRenameZipEntry = viewModel::renameEntryInActiveZip
  val onDeleteZipEntry = viewModel::deleteEntryFromActiveZip
  val onOpenConvertDialog = viewModel::openConvertDialog
  val onDismissConvertDialog = viewModel::dismissConvertDialog
  val onSelectConvertWorkspaceItems = viewModel::selectConvertWorkspaceItems
  val onLoadPickerDirectory: suspend (String) -> Result<List<com.example.data.StorageItem>> =
    viewModel::loadPickerDirectory
  val onLoadPickerCategoryFiles: suspend (com.example.data.ManagementCategory) -> Result<List<com.example.data.StorageItem>> =
    viewModel::loadPickerCategoryFiles
  val onSearchPickerAllStorage: suspend (String) -> Result<List<com.example.data.StorageItem>> =
    viewModel::searchPickerAllStorage
  val onRemoveConvertWorkspaceItem = viewModel::removeConvertWorkspaceItem
  val onClearConvertWorkspaceItems = viewModel::clearConvertWorkspaceItems
  val onStartConversion = viewModel::startConversion
  val onCancelConversion = viewModel::cancelConversion
}
