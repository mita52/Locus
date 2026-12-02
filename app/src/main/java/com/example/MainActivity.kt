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

    setContent {
      val context = LocalContext.current
      val lifecycleOwner = LocalLifecycleOwner.current
      val coroutineScope = rememberCoroutineScope()
      val viewModel: LocusViewModel =
        viewModel(factory = LocusViewModelFactory(repository, settingsRepository))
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

      LocusTheme(darkTheme = useDarkTheme) {
        LocusBrowserScreen(
          uiState = uiState,
          snackbarHostState = snackbarHostState,
          onSelectTab = viewModel::selectTab,
          onOpenSettings = viewModel::openSettings,
          onCloseSettings = viewModel::closeSettings,
          onSelectThemeMode = viewModel::updateThemeMode,
          onSelectViewMode = viewModel::updateViewMode,
          onSelectImageCategoryViewMode = viewModel::updateImageCategoryViewMode,
          onSelectVideoCategoryViewMode = viewModel::updateVideoCategoryViewMode,
          onSelectOtherCategoryViewMode = viewModel::updateOtherCategoryViewMode,
          onToggleShowExtensions = viewModel::updateShowExtensions,
          onToggleShowSystemApps = viewModel::updateShowSystemApps,
          onToggleVideoLoop = viewModel::updateVideoLoopEnabled,
          onSelectVideoSeekSeconds = viewModel::updateVideoSeekSeconds,
          onSelectVideoQuality = viewModel::updateVideoQuality,
          onSelectVideoOrientationMode = viewModel::updateVideoOrientationMode,
          onRequestAllFilesPermission = requestAllFilesPermission,
          onOpenStorageSelector = viewModel::openStorageSelector,
          onCloseStorageSelector = viewModel::closeStorageSelector,
          onSwitchRoot = viewModel::switchRoot,
          onLaunchSafTreePicker = { safTreeLauncher.launch(null) },
          onReleaseSafRoot = viewModel::releaseSafStorage,
          onNavigateUp = { viewModel.navigateUp() },
          onNavigateBreadcrumb = viewModel::navigateToBreadcrumb,
          onSearchQueryChange = viewModel::onSearchQueryChange,
          onFolderClick = viewModel::openFolder,
          onFileClick = viewModel::requestOpenFile,
          onFileDetailsClick = viewModel::openFileDetails,
          onOpenWithExternal = viewModel::openWithExternalApp,
          onShareItem = viewModel::shareItem,
          onEnterSelectionMode = viewModel::enterSelectionMode,
          onToggleItemSelection = viewModel::toggleItemSelection,
          onToggleSelectAllItems = viewModel::toggleSelectAllCurrentItems,
          onClearSelection = viewModel::clearSelection,
          onMoveSelectedItems = viewModel::moveSelectedItems,
          onCopySelectedItems = viewModel::copySelectedItems,
          onTrashSelectedItems = viewModel::trashSelectedItems,
          onMoveToTrash = { item -> viewModel.moveItemsToTrash(listOf(item)) },
          onShowContextMenu = viewModel::showContextMenu,
          onDismissContextMenu = viewModel::dismissContextMenu,
          onStartCopy = viewModel::startCopyFlow,
          onOpenRename = viewModel::openRenameDialog,
          onConfirmRename = viewModel::confirmRename,
          onDismissRename = viewModel::dismissRenameDialog,
          onOpenCreateDialog = viewModel::openCreateDialog,
          onConfirmCreateEntry = viewModel::createNewEntry,
          onDismissCreateDialog = viewModel::dismissCreateDialog,
          onRetry = viewModel::retryCurrentFolder,
          onDismissDetails = viewModel::dismissFileDetails,
          onStartMove = viewModel::startMoveFlow,
          onDismissMoveFlow = viewModel::dismissMoveFlow,
          onSwitchPickerRoot = viewModel::switchPickerRoot,
          onOpenPickerFolder = viewModel::openPickerFolder,
          onNavigatePickerBreadcrumb = viewModel::navigatePickerBreadcrumb,
          onSelectMoveDestination = viewModel::requestMoveConfirmation,
          onBackFromMoveConfirm = viewModel::backFromMoveConfirmation,
          onExecuteMove = viewModel::executeMove,
          onDismissConflictDialog = viewModel::dismissConflictDialog,
          onOpenCategory = viewModel::openCategory,
          onCloseCategory = viewModel::closeCategory,
          onRefreshCategorySummary = viewModel::loadCategorySummary,
          onRefreshInstalledApps = { viewModel.loadInstalledApps() },
          onCategorySearchChange = viewModel::onCategorySearchQueryChange,
          onLaunchApp = viewModel::launchInstalledApp,
          onOpenAppSystemSettings = viewModel::openInstalledAppSystemSettings,
          onOpenAppDetails = viewModel::openInstalledAppDetails,
          onDismissAppDetails = viewModel::dismissInstalledAppDetails,
          onEnterTrashSelection = viewModel::enterTrashSelection,
          onToggleTrashSelection = viewModel::toggleTrashSelection,
          onToggleSelectAllTrash = viewModel::toggleSelectAllTrash,
          onClearTrashSelection = viewModel::clearTrashSelection,
          onRestoreTrash = viewModel::restoreTrashEntries,
          onRequestPermanentDelete = viewModel::requestPermanentDelete,
          onConfirmPermanentDelete = viewModel::confirmPermanentDelete,
          onDismissPermanentDelete = viewModel::dismissPermanentDeleteDialog,
          onCloseViewer = viewModel::closeViewer,
          onChangeTextViewerCharset = viewModel::changeTextViewerCharset,
          onSaveTextViewerContent = viewModel::saveTextViewerContent,
          onShowCopiedNotice = {
            coroutineScope.launch {
              snackbarHostState.showSnackbar(context.getString(R.string.viewer_text_copied))
            }
          },
        )
      }
    }
  }
}
