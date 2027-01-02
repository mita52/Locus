package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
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
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AppThemeMode
import com.example.data.ArchiveFormat
import com.example.data.BreadcrumbNode
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.ConversionOptions
import com.example.data.ConversionTargetFormat
import com.example.data.FileCollectionSummary
import com.example.data.FileFormatUtils
import com.example.data.FileViewMode
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageAnalysisChartMode
import com.example.data.StorageAnalysisDestination
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.data.ViewerType
import com.example.data.ZipArchiveEntryItem
import com.example.media.AudioPlaybackService
import com.example.media.AudioPlaybackState
import com.example.media.AudioPlaybackStateHolder
import com.example.ui.ActiveViewerState
import com.example.ui.LocusUiState
import com.example.ui.MainTab
import com.example.ui.components.AddToCollectionSheet
import com.example.ui.components.CompressArchiveDialog
import com.example.ui.components.ConvertFilesDialog
import com.example.ui.components.CreateEntryDialog
import com.example.ui.components.CreateOrEditCollectionDialog
import com.example.ui.components.DeleteCollectionConfirmDialog
import com.example.ui.components.RefreshIconButton
import com.example.ui.components.ExtractZipDialog
import com.example.ui.components.FileDetailsBottomSheet
import com.example.ui.components.FileGridCard
import com.example.ui.components.FileListRow
import com.example.ui.components.LocusNavigationDrawerSheet
import com.example.transfer.ui.TransferScreen
import com.example.ui.components.MoveDestinationSheet
import com.example.ui.components.RenameItemDialog
import com.example.ui.components.SortMenuPopup
import com.example.ui.components.StorageSelectorSheet
import com.example.ui.editor.ImageEditorScreen
import com.example.ui.editor.VideoEditorScreen
import com.example.ui.viewers.AudioPlayerScreen
import com.example.ui.viewers.ImageViewerScreen
import com.example.ui.viewers.PdfViewerScreen
import com.example.ui.viewers.TextViewerScreen
import com.example.ui.viewers.VideoPlayerScreen
import com.example.ui.viewers.ZipViewerScreen
import java.io.File

@Composable
fun LocusBrowserScreen(
  uiState: LocusUiState,
  snackbarHostState: SnackbarHostState,
  onSelectTab: (MainTab) -> Unit,
  onOpenSettings: () -> Unit,
  onCloseSettings: () -> Unit,
  onSelectThemeMode: (AppThemeMode) -> Unit,
  onSelectUiScalePreset: (UiScalePreset) -> Unit = {},
  onSelectMediaGridColumns: (Int) -> Unit = {},
  onSelectViewMode: (FileViewMode) -> Unit,
  onSelectImageCategoryViewMode: (FileViewMode) -> Unit = {},
  onSelectVideoCategoryViewMode: (FileViewMode) -> Unit = {},
  onSelectOtherCategoryViewMode: (FileViewMode) -> Unit = {},
  onToggleShowExtensions: (Boolean) -> Unit,
  onToggleShowSystemApps: (Boolean) -> Unit,
  onToggleVideoLoop: (Boolean) -> Unit = {},
  onSelectVideoSeekSeconds: (Int) -> Unit = {},
  onSelectVideoQuality: (VideoQualityPreset) -> Unit = {},
  onSelectVideoOrientationMode: (VideoOrientationMode) -> Unit = {},
  onSelectSort: (SortBy, SortOrder) -> Unit = { _, _ -> },
  onToggleShowHiddenFolders: (Boolean) -> Unit = {},
  onRequestAllFilesPermission: () -> Unit,
  onOpenStorageSelector: () -> Unit,
  onCloseStorageSelector: () -> Unit,
  onSwitchRoot: (StorageRoot) -> Unit,
  onLaunchSafTreePicker: () -> Unit,
  onReleaseSafRoot: (StorageRoot) -> Unit,
  onNavigateUp: () -> Unit,
  onNavigateBreadcrumb: (Int) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onFolderClick: (StorageItem) -> Unit,
  onFileClick: (StorageItem) -> Unit,
  onFileDetailsClick: (StorageItem) -> Unit,
  onOpenWithExternal: (StorageItem) -> Unit,
  onShareItem: (StorageItem) -> Unit,
  onEnterSelectionMode: (StorageItem) -> Unit,
  onToggleItemSelection: (StorageItem) -> Unit,
  onToggleSelectAllItems: () -> Unit,
  onClearSelection: () -> Unit,
  onMoveSelectedItems: () -> Unit,
  onCopySelectedItems: () -> Unit,
  onTrashSelectedItems: () -> Unit,
  onMoveToTrash: (StorageItem) -> Unit,
  onShowContextMenu: (StorageItem) -> Unit,
  onDismissContextMenu: () -> Unit,
  onStartCopy: (StorageItem) -> Unit,
  onOpenRename: (StorageItem) -> Unit,
  onConfirmRename: (String) -> Unit,
  onDismissRename: () -> Unit,
  onOpenCreateDialog: () -> Unit,
  onConfirmCreateEntry: (String, Boolean) -> Unit,
  onDismissCreateDialog: () -> Unit,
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
  onOpenCategoryFolder: (String) -> Unit = {},
  onCloseCategoryFolder: () -> Unit = {},
  onRefreshCategorySummary: () -> Unit,
  onRefreshInstalledApps: () -> Unit,
  onRefreshCategoryItems: () -> Unit = {},
  onCategorySearchChange: (String) -> Unit,
  onLaunchApp: (InstalledAppInfo) -> Unit,
  onOpenAppSystemSettings: (InstalledAppInfo) -> Unit,
  onOpenAppDetails: (InstalledAppInfo) -> Unit,
  onDismissAppDetails: () -> Unit,
  onEnterTrashSelection: (TrashedEntry) -> Unit,
  onToggleTrashSelection: (TrashedEntry) -> Unit,
  onToggleSelectAllTrash: () -> Unit,
  onClearTrashSelection: () -> Unit,
  onRestoreTrash: (List<TrashedEntry>) -> Unit,
  onRequestPermanentDelete: (List<TrashedEntry>) -> Unit,
  onConfirmPermanentDelete: () -> Unit,
  onDismissPermanentDelete: () -> Unit,
  onCloseViewer: () -> Unit,
  onDeleteImageFromViewer: (StorageItem) -> Unit = {},
  onOpenImageEditor: (StorageItem) -> Unit = {},
  onCloseImageEditor: () -> Unit = {},
  onSaveEditedImageAsCopy: suspend (StorageItem, String, ByteArray) -> Boolean = { _, _, _ -> false },
  onSaveEditedImageOverwrite: suspend (StorageItem, ByteArray) -> Boolean = { _, _ -> false },
  onOpenVideoEditor: (StorageItem) -> Unit = {},
  onCloseVideoEditor: () -> Unit = {},
  onSaveEditedVideoAsCopy: suspend (StorageItem, String, File) -> Boolean = { _, _, _ -> false },
  onSaveEditedVideoOverwrite: suspend (StorageItem, File) -> Boolean = { _, _ -> false },
  onChangeTextViewerCharset: (String) -> Unit,
  onSaveTextViewerContent: (String) -> Unit,
  onShowCopiedNotice: () -> Unit,
  onOpenCollections: (String?) -> Unit = {},
  onCloseCollections: () -> Unit = {},
  onOpenCollectionDetail: (String) -> Unit = {},
  onCloseCollectionDetail: () -> Unit = {},
  onCollectionSearchChange: (String) -> Unit = {},
  onOpenCreateCollection: () -> Unit = {},
  onDismissCreateCollection: () -> Unit = {},
  onConfirmCreateCollection: (String, Int) -> Unit = { _, _ -> },
  onOpenRenameCollection: (FileCollectionSummary) -> Unit = {},
  onDismissRenameCollection: () -> Unit = {},
  onConfirmRenameCollection: (String, String, Int) -> Unit = { _, _, _ -> },
  onRequestDeleteCollection: (FileCollectionSummary) -> Unit = {},
  onDismissDeleteCollection: () -> Unit = {},
  onConfirmDeleteCollection: () -> Unit = {},
  onOpenAddToCollection: (List<StorageItem>) -> Unit = {},
  onAddSelectedToCollection: () -> Unit = {},
  onDismissAddToCollectionSheet: () -> Unit = {},
  onToggleTargetsInCollection: (FileCollectionSummary) -> Unit = {},
  onRemoveSingleFromCollection: (String) -> Unit = {},
  onEnterCollectionEntrySelection: (String) -> Unit = {},
  onToggleCollectionEntrySelection: (String) -> Unit = {},
  onToggleSelectAllCollectionEntries: () -> Unit = {},
  onClearCollectionEntrySelection: () -> Unit = {},
  onRemoveSelectedFromCollection: () -> Unit = {},
  onRemoveMissingFromCollection: () -> Unit = {},
  onOpenCollectionEntryLocation: (StorageItem) -> Unit = {},
  onTogglePinCollection: (FileCollectionSummary) -> Unit = {},
  onOpenStorageAnalysis: () -> Unit = {},
  onCloseStorageAnalysis: () -> Unit = {},
  onRefreshStorageAnalysis: () -> Unit = {},
  onNavigateStorageAnalysis: (StorageAnalysisDestination) -> Unit = {},
  onSelectStorageAnalysisChartMode: (StorageAnalysisChartMode) -> Unit = {},
  onMoveItemsToTrash: (List<StorageItem>) -> Unit = { items -> items.forEach(onMoveToTrash) },
  onOpenTrashFromDrawer: () -> Unit = {},
  onOpenActivity: () -> Unit = {},
  onCloseActivity: () -> Unit = {},
  onClearActivityLogs: () -> Unit = {},
  onOpenAboutApp: () -> Unit = {},
  onCloseAboutApp: () -> Unit = {},
  onGlobalSearchQueryChange: (String) -> Unit = {},
  onOpenGlobalSearch: () -> Unit = {},
  onCloseGlobalSearch: () -> Unit = {},
  onOpenItemLocation: (StorageItem) -> Unit = {},
  onCompleteOnboarding: () -> Unit = {},
  onSearchWithGoogleLens: (StorageItem) -> Unit = {},
  onOpenCompressSelected: () -> Unit = {},
  onDismissCompressDialog: () -> Unit = {},
  onConfirmCompressArchive: (String, ArchiveFormat, String?, com.example.data.ZipEncryptionMode) -> Unit = { _, _, _, _ -> },
  onOpenExtractArchive: (StorageItem, ZipArchiveEntryItem?, String?, Boolean) -> Unit = { _, _, _, _ -> },
  onDismissExtractDialog: () -> Unit = {},
  onConfirmExtractZip: (Boolean, String, String?) -> Unit = { _, _, _ -> },
  onAddFilesToZip: (List<Uri>, String, String) -> Unit = { _, _, _ -> },
  onCreateFolderInZip: (String, String, String) -> Unit = { _, _, _ -> },
  onRenameZipEntry: (ZipArchiveEntryItem, String, String) -> Unit = { _, _, _ -> },
  onDeleteZipEntry: (ZipArchiveEntryItem, String) -> Unit = { _, _ -> },
  onOpenConvertDialog: (List<StorageItem>) -> Unit = {},
  onDismissConvertDialog: () -> Unit = {},
  onSelectConvertWorkspaceItems: (List<StorageItem>, Boolean) -> Unit = { _, _ -> },
  onLoadPickerDirectory: suspend (String) -> Result<List<StorageItem>> = { Result.success(emptyList()) },
  onLoadPickerCategoryFiles: suspend (ManagementCategory) -> Result<List<StorageItem>> = {
    Result.success(emptyList())
  },
  onSearchPickerAllStorage: (suspend (String) -> Result<List<StorageItem>>)? = null,
  onRemoveConvertWorkspaceItem: (StorageItem) -> Unit = {},
  onClearConvertWorkspaceItems: () -> Unit = {},
  onStartConversion: (List<StorageItem>, ConversionTargetFormat, ConversionOptions, Boolean) -> Unit = { _, _, _, _ -> },
  onCancelConversion: () -> Unit = {},
  onRequestUsageAccess: () -> Unit = {},
) {
  val activeViewer = uiState.activeViewer
  val viewerSlotCache = remember { mutableStateMapOf<String, ActiveViewerState>() }
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
  val drawerScope = rememberCoroutineScope()

  var isTransferOpen by rememberSaveable { mutableStateOf(false) }

  val screenKey =
    when {
      uiState.isBootstrappingSettings -> "bootstrapping"
      uiState.showOnboarding -> "onboarding"
      uiState.isSettingsOpen -> "settings"
      isTransferOpen -> "local_transfer"
      activeViewer != null -> "viewer:${activeViewer::class.simpleName}:${activeViewer.primaryItem.path}"
      uiState.isStorageAnalysisOpen -> "storage_analysis"
      uiState.isActivityOpen -> "activity"
      uiState.isAboutAppOpen -> "about"
      uiState.isCollectionsOpen -> "collections"
      uiState.isGlobalSearchOpen -> "global_search"
      else -> "browser"
    }

  if (activeViewer != null) {
    val activeKey = "viewer:${activeViewer::class.simpleName}:${activeViewer.primaryItem.path}"
    viewerSlotCache[activeKey] = activeViewer
  }

  LaunchedEffect(screenKey) {
    delay(400)
    val staleKeys = viewerSlotCache.keys.filter { it != screenKey }
    staleKeys.forEach { viewerSlotCache.remove(it) }
  }

  Box(modifier = Modifier.fillMaxSize()) {
  AnimatedContent(
    targetState = screenKey,
    transitionSpec = {
      val fromOnboardingToBrowser = initialState == "onboarding" && targetState == "browser"
      val fromBootstrap = initialState == "bootstrapping"
      val goingToBrowser = targetState == "browser" && initialState != "browser"
      val leavingBrowser = initialState == "browser" && targetState != "browser"
      when {
        fromOnboardingToBrowser ->
          (fadeIn(tween(380)) + scaleIn(tween(380), initialScale = 0.97f)) togetherWith
            (fadeOut(tween(260)) + scaleOut(tween(260), targetScale = 1.03f))
        fromBootstrap -> fadeIn(tween(280)) togetherWith fadeOut(tween(180))
        leavingBrowser ->
          (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(180)))
        goingToBrowser ->
          (slideInHorizontally(tween(240)) { -it / 6 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(180)))
        else -> fadeIn(tween(200)) togetherWith fadeOut(tween(160))
      }
    },
    label = "TopScreenTransition",
  ) { currentKey ->
    val isCurrentScreen = currentKey == screenKey
    if (currentKey == "bootstrapping") {
      Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
      return@AnimatedContent
    }

    if (currentKey == "onboarding") {
      OnboardingScreen(
        hasPermission = uiState.hasPermission,
        currentThemeMode = uiState.appSettings.themeMode,
        onRequestAllFilesPermission = onRequestAllFilesPermission,
        onSelectThemeMode = onSelectThemeMode,
        onCompleteOnboarding = onCompleteOnboarding,
      )
      return@AnimatedContent
    }

    if (currentKey == "settings") {
      SettingsScreen(
        settings = uiState.appSettings,
        backHandlerEnabled = isCurrentScreen,
        onSelectThemeMode = onSelectThemeMode,
        onSelectUiScalePreset = onSelectUiScalePreset,
        onSelectMediaGridColumns = onSelectMediaGridColumns,
        onSelectViewMode = onSelectViewMode,
        onSelectImageCategoryViewMode = onSelectImageCategoryViewMode,
        onSelectVideoCategoryViewMode = onSelectVideoCategoryViewMode,
        onSelectOtherCategoryViewMode = onSelectOtherCategoryViewMode,
        onToggleShowExtensions = onToggleShowExtensions,
        onToggleShowHiddenFolders = onToggleShowHiddenFolders,
        onToggleShowSystemApps = onToggleShowSystemApps,
        onToggleVideoLoop = onToggleVideoLoop,
        onSelectVideoSeekSeconds = onSelectVideoSeekSeconds,
        onSelectVideoQuality = onSelectVideoQuality,
        onSelectVideoOrientationMode = onSelectVideoOrientationMode,
        onBack = onCloseSettings,
      )
      return@AnimatedContent
    }

    if (currentKey == "storage_analysis") {
      StorageAnalysisScreen(
        hasPermission = uiState.hasPermission,
        report = uiState.storageAnalysisReport,
        isLoading = uiState.isLoadingStorageAnalysis,
        errorMessage = uiState.storageAnalysisError,
        destination = uiState.storageAnalysisDestination,
        chartMode = uiState.storageAnalysisChartMode,
        backHandlerEnabled = isCurrentScreen,
        onBack = onCloseStorageAnalysis,
        onRefresh = onRefreshStorageAnalysis,
        onRequestPermission = onRequestAllFilesPermission,
        onRequestUsageAccess = onRequestUsageAccess,
        onNavigate = onNavigateStorageAnalysis,
        onSelectChartMode = onSelectStorageAnalysisChartMode,
        onOpenFile = onFileClick,
        onFileDetails = onFileDetailsClick,
        onMoveToTrash = onMoveItemsToTrash,
      )
      val details = uiState.selectedFileDetails
      if (isCurrentScreen && details != null) {
        FileDetailsBottomSheet(
          details = details,
          onDismiss = onDismissDetails,
          onMoveClick = { onStartMove(details.item) },
        )
      }
      return@AnimatedContent
    }

    if (currentKey == "activity") {
      ActivityScreen(
        logs = uiState.activityLogs,
        backHandlerEnabled = isCurrentScreen,
        onClearLogs = onClearActivityLogs,
        onBack = onCloseActivity,
      )
      return@AnimatedContent
    }

    if (currentKey == "local_transfer") {
      TransferScreen(
        backHandlerEnabled = isCurrentScreen,
        onBack = { isTransferOpen = false },
      )
      return@AnimatedContent
    }

    if (currentKey == "about") {
      AboutAppScreen(
        backHandlerEnabled = isCurrentScreen,
        onBack = onCloseAboutApp,
      )
      return@AnimatedContent
    }

    if (currentKey.startsWith("viewer:")) {
      val slotViewer =
        if (isCurrentScreen && activeViewer != null) activeViewer else viewerSlotCache[currentKey]
      if (slotViewer != null) {
        when (slotViewer) {
          is ActiveViewerState.ImageViewer -> {
            ImageViewerScreen(
              items = slotViewer.items,
              initialIndex = slotViewer.initialIndex,
              isActive = isCurrentScreen,
              onBack = onCloseViewer,
              onOpenExternal = onOpenWithExternal,
              onViewDetails = onFileDetailsClick,
              onShare = onShareItem,
              onEdit = onOpenImageEditor,
              onDelete = onDeleteImageFromViewer,
              onAddToCollection = { item -> onOpenAddToCollection(listOf(item)) },
              onGoogleLens = onSearchWithGoogleLens,
            )
          }
          is ActiveViewerState.ImageEditor -> {
            ImageEditorScreen(
              item = slotViewer.primaryItem,
              backHandlerEnabled = isCurrentScreen,
              onClose = onCloseImageEditor,
              onSaveAsCopy = onSaveEditedImageAsCopy,
              onSaveOverwrite = onSaveEditedImageOverwrite,
            )
          }
          is ActiveViewerState.VideoViewer -> {
            VideoPlayerScreen(
              items = slotViewer.items,
              initialIndex = slotViewer.initialIndex,
              appSettings = uiState.appSettings,
              isActive = isCurrentScreen,
              onToggleLoopSetting = onToggleVideoLoop,
              onBack = onCloseViewer,
              onOpenExternal = onOpenWithExternal,
              onViewDetails = onFileDetailsClick,
              onShare = onShareItem,
              onEdit = onOpenVideoEditor,
            )
          }
          is ActiveViewerState.VideoEditor -> {
            VideoEditorScreen(
              item = slotViewer.primaryItem,
              backHandlerEnabled = isCurrentScreen,
              onClose = onCloseVideoEditor,
              onSaveAsCopy = onSaveEditedVideoAsCopy,
              onSaveOverwrite = onSaveEditedVideoOverwrite,
            )
          }
          is ActiveViewerState.AudioViewer -> {
            AudioPlayerScreen(
              item = slotViewer.primaryItem,
              isActive = isCurrentScreen,
              onBack = onCloseViewer,
              onOpenExternal = onOpenWithExternal,
              onViewDetails = onFileDetailsClick,
              onShare = onShareItem,
            )
          }
          is ActiveViewerState.TextViewer -> {
            TextViewerScreen(
              state = slotViewer,
              isActive = isCurrentScreen,
              onBack = onCloseViewer,
              onOpenExternal = onOpenWithExternal,
              onViewDetails = onFileDetailsClick,
              onShare = onShareItem,
              onChangeCharset = onChangeTextViewerCharset,
              onSaveContent = onSaveTextViewerContent,
              onShowCopiedNotice = onShowCopiedNotice,
            )
          }
          is ActiveViewerState.PdfViewer -> {
            PdfViewerScreen(
              item = slotViewer.primaryItem,
              isActive = isCurrentScreen,
              onBack = onCloseViewer,
              onOpenExternal = onOpenWithExternal,
              onViewDetails = onFileDetailsClick,
              onShare = onShareItem,
            )
          }
          is ActiveViewerState.ZipViewer -> {
            ZipViewerScreen(
              item = slotViewer.primaryItem,
              isActive = isCurrentScreen,
              canEdit = slotViewer.canEdit,
              reloadKey = uiState.zipReloadCounter,
              isMutating = uiState.isMutatingZip,
              onBack = onCloseViewer,
              onOpenExternal = onOpenWithExternal,
              onViewDetails = onFileDetailsClick,
              onShare = onShareItem,
              onShowCopiedNotice = onShowCopiedNotice,
              onExtractArchive = { archive, password, knownEncrypted ->
                onOpenExtractArchive(archive, null, password, knownEncrypted)
              },
              onExtractEntry = { entry, password, knownEncrypted ->
                onOpenExtractArchive(slotViewer.primaryItem, entry, password, knownEncrypted)
              },
              onAddFiles = onAddFilesToZip,
              onCreateFolder = onCreateFolderInZip,
              onRenameEntry = onRenameZipEntry,
              onDeleteEntry = onDeleteZipEntry,
            )
          }
        }

        val details = uiState.selectedFileDetails
        if (isCurrentScreen && details != null) {
          FileDetailsBottomSheet(
            details = details,
            onDismiss = onDismissDetails,
            onMoveClick = {
              onCloseViewer()
              onStartMove(details.item)
            },
          )
        }

        if (isCurrentScreen) {
          val addTargets = uiState.addToCollectionTargets
          if (addTargets != null) {
            AddToCollectionSheet(
              targets = addTargets,
              collections = uiState.collections,
              memberships = uiState.allCollectionMemberships,
              onToggleCollection = onToggleTargetsInCollection,
              onCreateNewCollection = onOpenCreateCollection,
              onDismiss = onDismissAddToCollectionSheet,
            )
          }

          if (uiState.isCreateCollectionDialogOpen) {
            CreateOrEditCollectionDialog(
              onConfirm = onConfirmCreateCollection,
              onDismiss = onDismissCreateCollection,
            )
          }
        }
      }
      return@AnimatedContent
    }

    if (currentKey == "collections") {
      CollectionsScreen(
        uiState = uiState,
        onCloseCollections = onCloseCollections,
        onOpenCollectionDetail = onOpenCollectionDetail,
        onCloseCollectionDetail = onCloseCollectionDetail,
        onSearchQueryChange = onCollectionSearchChange,
        onOpenCreateCollection = onOpenCreateCollection,
        onOpenRenameCollection = onOpenRenameCollection,
        onRequestDeleteCollection = onRequestDeleteCollection,
        onEntryClick = { entry ->
          if (entry.existsOnStorage) {
            onFileClick(entry.item)
          }
        },
        onEntryLongClick = { entry -> onEnterCollectionEntrySelection(entry.item.path) },
        onToggleEntrySelection = onToggleCollectionEntrySelection,
        onToggleSelectAllEntries = onToggleSelectAllCollectionEntries,
        onClearEntrySelection = onClearCollectionEntrySelection,
        onRemoveSelectedEntries = onRemoveSelectedFromCollection,
        onRemoveSingleEntry = onRemoveSingleFromCollection,
        onRemoveMissingEntries = onRemoveMissingFromCollection,
        onOpenOriginalLocation = onOpenCollectionEntryLocation,
        onOpenWithExternal = onOpenWithExternal,
        onViewDetails = onFileDetailsClick,
        onShareItem = onShareItem,
        onTogglePinCollection = onTogglePinCollection,
        backHandlerEnabled = isCurrentScreen,
      )
      return@AnimatedContent
    }

    if (currentKey == "global_search") {
      GlobalSearchScreen(
        uiState = uiState,
        backHandlerEnabled = isCurrentScreen,
        onBack = onCloseGlobalSearch,
        onQueryChange = onGlobalSearchQueryChange,
        onSelectSort = onSelectSort,
        onToggleShowHiddenFolders = onToggleShowHiddenFolders,
        onRequestAllFilesPermission = onRequestAllFilesPermission,
        onFileClick = onFileClick,
        onOpenLocation = onOpenItemLocation,
        onFileDetailsClick = onFileDetailsClick,
        onOpenWithExternal = onOpenWithExternal,
        onShareItem = onShareItem,
        onShowContextMenu = onShowContextMenu,
        onDismissContextMenu = onDismissContextMenu,
        onStartCopy = onStartCopy,
        onOpenRename = onOpenRename,
        onStartMove = onStartMove,
        onMoveToTrash = onMoveToTrash,
        onAddToCollection = { item -> onOpenAddToCollection(listOf(item)) },
        onEditItem = { item ->
          when (FileFormatUtils.detectViewerType(item)) {
            ViewerType.VIDEO -> onOpenVideoEditor(item)
            ViewerType.IMAGE -> onOpenImageEditor(item)
            else -> Unit
          }
        },
        onExtractItem = { item -> onOpenExtractArchive(item, null, null, false) },
        onConvertItem = { item -> onOpenConvertDialog(listOf(item)) },
      )
      return@AnimatedContent
    }

    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme

    BackHandler(enabled = isCurrentScreen && drawerState.isOpen) {
      drawerScope.launch { drawerState.close() }
    }

    BackHandler(
      enabled =
        isCurrentScreen &&
          !drawerState.isOpen &&
          (uiState.isSelectionMode ||
            uiState.isTrashSelectionMode ||
            (uiState.selectedTab == MainTab.MAIN_STORAGE && uiState.canNavigateUp)),
    ) {
      when {
        uiState.isSelectionMode -> onClearSelection()
        uiState.isTrashSelectionMode -> onClearTrashSelection()
        else -> onNavigateUp()
      }
    }

    val audioPlaybackState by AudioPlaybackStateHolder.state.collectAsStateWithLifecycle()
    val canCreateHere =
      uiState.selectedTab == MainTab.MAIN_STORAGE &&
        !uiState.isSelectionMode &&
        (uiState.hasPermission || uiState.storageRoots.isNotEmpty()) &&
        uiState.currentFolderNode != null

    ModalNavigationDrawer(
      drawerState = drawerState,
      gesturesEnabled = isCurrentScreen && !uiState.isSelectionMode && !uiState.isTrashSelectionMode,
      drawerContent = {
        LocusNavigationDrawerSheet(
          pinnedCollections = uiState.pinnedCollections,
          isTrashSelected =
            uiState.selectedTab == MainTab.FILE_MANAGEMENT &&
              uiState.selectedCategory == ManagementCategory.TRASH,
          onOpenCollections = {
            drawerScope.launch { drawerState.close() }
            onOpenCollections(null)
          },
          onOpenPinnedCollection = { collectionId ->
            drawerScope.launch { drawerState.close() }
            onOpenCollections(collectionId)
          },
          onOpenStorageAnalysis = {
            drawerScope.launch { drawerState.close() }
            onOpenStorageAnalysis()
          },
          onOpenTrash = {
            drawerScope.launch { drawerState.close() }
            onOpenTrashFromDrawer()
          },
          onOpenActivity = {
            drawerScope.launch { drawerState.close() }
            onOpenActivity()
          },
          onOpenLocalTransfer = {
            drawerScope.launch { drawerState.close() }
            isTransferOpen = true
          },
          onOpenSettings = {
            drawerScope.launch { drawerState.close() }
            onOpenSettings()
          },
          onOpenAboutApp = {
            drawerScope.launch { drawerState.close() }
            onOpenAboutApp()
          },
          globalSearchQuery = uiState.globalSearchQuery,
          globalSearchResults = uiState.globalSearchResults,
          isSearchingGlobal = uiState.isSearchingGlobal,
          globalSearchError = uiState.globalSearchError,
          storageRoots = uiState.storageRoots,
          showExtensions = uiState.appSettings.showExtensions,
          hasSearchableStorage = uiState.hasPermission || uiState.storageRoots.isNotEmpty(),
          onGlobalSearchQueryChange = onGlobalSearchQueryChange,
          onOpenGlobalSearchScreen = {
            drawerScope.launch { drawerState.close() }
            onOpenGlobalSearch()
          },
          onOpenGlobalSearchResult = { item ->
            drawerScope.launch { drawerState.close() }
            if (item.isDirectory) {
              onOpenItemLocation(item)
            } else {
              onFileClick(item)
            }
          },
          isDrawerOpen = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open,
        )
      },
    ) {
    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = colors.background,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      floatingActionButton = {
        AnimatedVisibility(
          visible = canCreateHere,
          enter = scaleIn(tween(180)) + fadeIn(tween(180)),
          exit = scaleOut(tween(140)) + fadeOut(tween(140)),
        ) {
          FloatingActionButton(
            onClick = onOpenCreateDialog,
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.testTag("create_new_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = stringResource(R.string.cd_create_new),
            )
          }
        }
      },
      bottomBar = {
        val barMode =
          when {
            uiState.isSelectionMode -> "selection"
            uiState.isTrashSelectionMode -> "trash"
            else -> "nav"
          }
        AnimatedContent(
          targetState = barMode,
          transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
          label = "BottomBarTransition",
        ) { mode ->
          when (mode) {
            "selection" -> {
              SelectionBatchBar(
                onCompressSelected = onOpenCompressSelected,
                onCopySelected = onCopySelectedItems,
                onMoveSelected = onMoveSelectedItems,
                onTrashSelected = onTrashSelectedItems,
              )
            }
            "trash" -> {
              val selectedEntries = uiState.trashItems.filter { it.id in uiState.selectedTrashIds }
              TrashSelectionBatchBar(
                onRestoreSelected = { onRestoreTrash(selectedEntries) },
                onDeleteSelected = { onRequestPermanentDelete(selectedEntries) },
              )
            }
            else -> {
              Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                  visible = audioPlaybackState.activeItem != null,
                  enter =
                    expandVertically(
                      expandFrom = Alignment.Bottom,
                      animationSpec = tween(220),
                    ) + fadeIn(tween(180)),
                  exit =
                    shrinkVertically(
                      shrinkTowards = Alignment.Bottom,
                      animationSpec = tween(180),
                    ) + fadeOut(tween(140)),
                ) {
                  audioPlaybackState.activeItem?.let { activeAudio ->
                    MiniAudioPlayerBar(
                      state = audioPlaybackState,
                      onOpenPlayer = { onFileClick(activeAudio) },
                      onTogglePlayPause = { AudioPlaybackService.togglePlayPause(context) },
                      onStop = { AudioPlaybackService.stopPlayback(context) },
                    )
                  }
                }
                LocusBottomNavigationBar(
                  selectedTab = uiState.selectedTab,
                  onSelectTab = onSelectTab,
                )
              }
            }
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
            val selectedItemsForConvert =
              remember(
                uiState.selectedItemPaths,
                uiState.allItems,
                uiState.filteredItems,
                uiState.categoryItems,
                uiState.globalSearchResults,
                uiState.selectedTab,
                uiState.selectedCategory,
                uiState.isGlobalSearchOpen,
                uiState.searchQuery,
              ) {
                val pool =
                  when {
                    uiState.isGlobalSearchOpen -> uiState.globalSearchResults
                    uiState.selectedTab == MainTab.FILE_MANAGEMENT && uiState.selectedCategory != null ->
                      uiState.categoryItems
                    uiState.searchQuery.isNotBlank() ->
                      (uiState.filteredItems + uiState.allItems).distinctBy { it.path }
                    else -> uiState.allItems
                  }
                pool.filter { it.path in uiState.selectedItemPaths }
              }
            val convertibleSelected =
              remember(selectedItemsForConvert) {
                selectedItemsForConvert.filter {
                  !it.isDirectory && ConversionCapabilityAnalyzer.isConvertible(it)
                }
              }
            SelectionTopBar(
              selectedCount = uiState.selectedItemPaths.size,
              singleSelectedItem = uiState.singleSelectedItem,
              onExitSelection = onClearSelection,
              onToggleSelectAll = onToggleSelectAllItems,
              onAddSelectedToCollection = onAddSelectedToCollection,
              onConvertSelected =
                if (convertibleSelected.isNotEmpty()) {
                  { onOpenConvertDialog(convertibleSelected) }
                } else {
                  null
                },
              onSingleRename = { item ->
                onClearSelection()
                onOpenRename(item)
              },
              onSingleOpenWith = { item ->
                onClearSelection()
                onOpenWithExternal(item)
              },
              onSingleDetails = { item ->
                onClearSelection()
                onFileDetailsClick(item)
              },
              onSingleShare = { item ->
                onClearSelection()
                onShareItem(item)
              },
            )
          }
          uiState.isTrashSelectionMode -> {
            SelectionTopBar(
              selectedCount = uiState.selectedTrashIds.size,
              singleSelectedItem = null,
              onExitSelection = onClearTrashSelection,
              onToggleSelectAll = onToggleSelectAllTrash,
              onSingleRename = {},
              onSingleOpenWith = {},
              onSingleDetails = {},
              onSingleShare = {},
            )
          }
          else -> {
            LocusTopHeader(
              uiState = uiState,
              onOpenDrawer = { drawerScope.launch { drawerState.open() } },
              onRefresh = onRetry,
              onOpenStorageSelector = onOpenStorageSelector,
              onNavigateUp = onNavigateUp,
              onSelectSort = onSelectSort,
              onToggleShowHiddenFolders = onToggleShowHiddenFolders,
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
                onOpenStorageSelector = onOpenStorageSelector,
                onNavigateBreadcrumb = onNavigateBreadcrumb,
                onSearchQueryChange = onSearchQueryChange,
                onFolderClick = onFolderClick,
                onFileClick = onFileClick,
                onFileDetailsClick = onFileDetailsClick,
                onOpenWithExternal = onOpenWithExternal,
                onShareItem = onShareItem,
                onEnterSelectionMode = onEnterSelectionMode,
                onToggleItemSelection = onToggleItemSelection,
                onShowContextMenu = onShowContextMenu,
                onDismissContextMenu = onDismissContextMenu,
                onStartCopy = onStartCopy,
                onOpenRename = onOpenRename,
                onStartMove = onStartMove,
                onMoveToTrash = onMoveToTrash,
                onAddToCollection = { item -> onOpenAddToCollection(listOf(item)) },
                onEditItem = { item ->
                  when (FileFormatUtils.detectViewerType(item)) {
                    ViewerType.VIDEO -> onOpenVideoEditor(item)
                    ViewerType.IMAGE -> onOpenImageEditor(item)
                    else -> Unit
                  }
                },
                onExtractItem = { item -> onOpenExtractArchive(item, null, null, false) },
                onConvertItem = { item -> onOpenConvertDialog(listOf(item)) },
                onOpenItemLocation = onOpenItemLocation,
                onRetry = onRetry,
              )
            }
            MainTab.FILE_MANAGEMENT -> {
              FileManagementScreen(
                uiState = uiState,
                onOpenStorageSelector = onOpenStorageSelector,
                onOpenSettings = onOpenSettings,
                onOpenCategory = onOpenCategory,
                onCloseCategory = onCloseCategory,
                onOpenCategoryFolder = onOpenCategoryFolder,
                onCloseCategoryFolder = onCloseCategoryFolder,
                onRefreshSummary = onRefreshCategorySummary,
                onRefreshInstalledApps = onRefreshInstalledApps,
                onRefreshCategoryItems = onRefreshCategoryItems,
                onCategorySearchChange = onCategorySearchChange,
                onFileClick = onFileClick,
                onFileLongClick = onEnterSelectionMode,
                onToggleItemSelection = onToggleItemSelection,
                onOpenFileDetails = onFileDetailsClick,
                onShowContextMenu = onShowContextMenu,
                onDismissContextMenu = onDismissContextMenu,
                onStartCopy = onStartCopy,
                onOpenRename = onOpenRename,
                onStartMove = onStartMove,
                onOpenWithExternal = onOpenWithExternal,
                onShareItem = onShareItem,
                onMoveToTrash = onMoveToTrash,
                onLaunchApp = onLaunchApp,
                onOpenAppSystemSettings = onOpenAppSystemSettings,
                onOpenAppDetails = onOpenAppDetails,
                onDismissAppDetails = onDismissAppDetails,
                onTrashItemClick = { entry -> onToggleTrashSelection(entry) },
                onTrashItemLongClick = { entry -> onEnterTrashSelection(entry) },
                onRestoreTrash = onRestoreTrash,
                onRequestPermanentDelete = onRequestPermanentDelete,
                onConfirmPermanentDelete = onConfirmPermanentDelete,
                onDismissPermanentDelete = onDismissPermanentDelete,
                onOpenCollections = { onOpenCollections(null) },
                onAddToCollection = { item -> onOpenAddToCollection(listOf(item)) },
                onEditItem = { item ->
                  when (FileFormatUtils.detectViewerType(item)) {
                    ViewerType.VIDEO -> onOpenVideoEditor(item)
                    ViewerType.IMAGE -> onOpenImageEditor(item)
                    else -> Unit
                  }
                },
                onExtractItem = { item -> onOpenExtractArchive(item, null, null, false) },
                onConvertItem = { item -> onOpenConvertDialog(listOf(item)) },
                isActive = isCurrentScreen && uiState.selectedTab == MainTab.FILE_MANAGEMENT && !drawerState.isOpen,
              )
            }
            MainTab.CONVERT -> {
              ConvertScreen(
                uiState = uiState,
                onRemoveWorkspaceItem = onRemoveConvertWorkspaceItem,
                onClearWorkspaceItems = onClearConvertWorkspaceItems,
                onStartConversion = { items, format, options ->
                  onStartConversion(items, format, options, false)
                },
                onCancelConversion = onCancelConversion,
                onOpenOutputFile = onFileClick,
                onOpenOutputLocation = onOpenItemLocation,
                onSelectWorkspaceItems = onSelectConvertWorkspaceItems,
                onLoadPickerDirectory = onLoadPickerDirectory,
                onLoadPickerCategoryFiles = onLoadPickerCategoryFiles,
                onSearchPickerAllStorage = onSearchPickerAllStorage,
              )
            }
          }
        }
      }
    }
    }
    }

  if (screenKey == "browser" || screenKey == "global_search") {
    if (uiState.isStorageSelectorOpen) {
      StorageSelectorSheet(
        storageRoots = uiState.storageRoots,
        activeRoot = uiState.activeRoot,
        unmountedVolumes = uiState.unmountedExternalVolumes,
        onSelectRoot = onSwitchRoot,
        onAddExternalSaf = onLaunchSafTreePicker,
        onReleaseSafRoot = onReleaseSafRoot,
        onDismiss = onCloseStorageSelector,
      )
    }

    val renameTarget = uiState.renameTarget
    if (renameTarget != null) {
      val existingNames =
        remember(uiState.allItems, uiState.filteredItems, uiState.categoryItems, uiState.globalSearchResults, uiState.selectedTab, uiState.isGlobalSearchOpen) {
          val pool =
            when {
              uiState.isGlobalSearchOpen -> uiState.globalSearchResults
              uiState.selectedTab == MainTab.FILE_MANAGEMENT -> uiState.categoryItems
              uiState.searchQuery.isNotBlank() -> (uiState.filteredItems + uiState.allItems).distinctBy { it.path }
              else -> uiState.allItems
            }
          pool.filter { it.parentPath == renameTarget.parentPath }.map { it.displayName }.toSet()
        }
      RenameItemDialog(
        item = renameTarget,
        existingNamesInFolder = existingNames,
        onConfirmRename = onConfirmRename,
        onDismiss = onDismissRename,
      )
    }

    if (uiState.isCreateDialogOpen) {
      val existingNames = remember(uiState.allItems) { uiState.allItems.map { it.displayName }.toSet() }
      CreateEntryDialog(
        existingNamesInFolder = existingNames,
        onConfirmCreate = onConfirmCreateEntry,
        onDismiss = onDismissCreateDialog,
      )
    }
  }
  }

  if (!uiState.isBootstrappingSettings &&
    !uiState.showOnboarding &&
    !uiState.isSettingsOpen &&
    !uiState.isActivityOpen &&
    !uiState.isAboutAppOpen &&
    activeViewer == null
  ) {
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

  if (!uiState.isBootstrappingSettings &&
    !uiState.showOnboarding &&
    !uiState.isSettingsOpen &&
    !uiState.isStorageAnalysisOpen &&
    !uiState.isActivityOpen &&
    !uiState.isAboutAppOpen &&
    activeViewer == null
  ) {
    val details = uiState.selectedFileDetails
    if (details != null) {
      FileDetailsBottomSheet(
        details = details,
        onDismiss = onDismissDetails,
        onMoveClick = { onStartMove(details.item) },
      )
    }

    val addTargets = uiState.addToCollectionTargets
    if (addTargets != null) {
      AddToCollectionSheet(
        targets = addTargets,
        collections = uiState.collections,
        memberships = uiState.allCollectionMemberships,
        onToggleCollection = onToggleTargetsInCollection,
        onCreateNewCollection = onOpenCreateCollection,
        onDismiss = onDismissAddToCollectionSheet,
      )
    }

    if (uiState.isCreateCollectionDialogOpen) {
      CreateOrEditCollectionDialog(
        onConfirm = onConfirmCreateCollection,
        onDismiss = onDismissCreateCollection,
      )
    }

    val renameCollection = uiState.renameCollectionTarget
    if (renameCollection != null) {
      CreateOrEditCollectionDialog(
        initialName = renameCollection.name,
        initialColorIndex = renameCollection.colorIndex,
        isEditing = true,
        onConfirm = { newName, newColor ->
          onConfirmRenameCollection(renameCollection.id, newName, newColor)
        },
        onDismiss = onDismissRenameCollection,
      )
    }

    val deleteCollection = uiState.deleteCollectionTarget
    if (deleteCollection != null) {
      DeleteCollectionConfirmDialog(
        collection = deleteCollection,
        onConfirm = onConfirmDeleteCollection,
        onDismiss = onDismissDeleteCollection,
      )
    }
  }

  if (!uiState.isBootstrappingSettings &&
    !uiState.showOnboarding &&
    !uiState.isSettingsOpen &&
    !uiState.isActivityOpen &&
    !uiState.isAboutAppOpen
  ) {
    val compressTargets = uiState.compressTargets
    if (compressTargets != null && compressTargets.isNotEmpty()) {
      val defaultBaseName =
        remember(compressTargets, uiState.currentFolderNode) {
          if (compressTargets.size == 1) {
            val single = compressTargets.first()
            if (single.isDirectory) {
              single.displayName
            } else {
              FileFormatUtils.splitStemAndExtension(single.displayName, false)
                .first
                .ifBlank { "archive" }
            }
          } else {
            uiState.currentFolderNode?.displayName
              ?.takeIf { it.isNotBlank() && it != "内部ストレージ" }
              ?: "archive"
          }
        }
      val existingNames =
        remember(uiState.allItems, uiState.selectedTab, uiState.isGlobalSearchOpen) {
          if (uiState.selectedTab == MainTab.MAIN_STORAGE && !uiState.isGlobalSearchOpen) {
            uiState.allItems.map { it.displayName }.toSet()
          } else {
            emptySet()
          }
        }
      CompressArchiveDialog(
        selectedCount = compressTargets.size,
        defaultBaseName = defaultBaseName,
        existingNamesInFolder = existingNames,
        isCompressing = uiState.isCompressing,
        onConfirm = onConfirmCompressArchive,
        onDismiss = onDismissCompressDialog,
      )
    }

    val extractTarget = uiState.extractTarget
    if (extractTarget != null) {
      val (archiveItem, targetEntry) = extractTarget
      val defaultFolderName =
        remember(archiveItem.path, targetEntry?.fullPath) {
          when {
            targetEntry != null && targetEntry.isDirectory -> targetEntry.name
            targetEntry != null ->
              targetEntry.name.substringBeforeLast('.').ifBlank { targetEntry.name }
            else -> com.example.data.ZipArchiveHelper.stripArchiveExtension(archiveItem.displayName)
          }
        }
      ExtractZipDialog(
        archiveItem = archiveItem,
        targetEntry = targetEntry,
        defaultFolderName = defaultFolderName,
        isExtracting = uiState.isExtracting,
        needsPassword = uiState.extractNeedsPassword,
        passwordError = uiState.extractPasswordError,
        initialPassword = uiState.extractInitialPassword,
        onConfirm = onConfirmExtractZip,
        onDismiss = onDismissExtractDialog,
      )
    }

    val convertTargets = uiState.convertDialogTargets
    if (convertTargets != null && convertTargets.isNotEmpty()) {
      ConvertFilesDialog(
        targets = convertTargets,
        isConverting = uiState.isConverting,
        conversionProgress = uiState.conversionProgress,
        onStartConversion = { format, options ->
          onStartConversion(convertTargets, format, options, true)
        },
        onCancelConversion = onCancelConversion,
        onDismiss = onDismissConvertDialog,
      )
    }
  }
  }
}

@Composable
private fun LocusTopHeader(
  uiState: LocusUiState,
  onOpenDrawer: () -> Unit,
  onRefresh: () -> Unit,
  onOpenStorageSelector: () -> Unit,
  onNavigateUp: () -> Unit,
  onSelectSort: (SortBy, SortOrder) -> Unit,
  onToggleShowHiddenFolders: (Boolean) -> Unit,
  onOpenSettings: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var sortMenuExpanded by remember { mutableStateOf(false) }
  val showNavigateUp = uiState.selectedTab == MainTab.MAIN_STORAGE && uiState.canNavigateUp

  Row(
    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(
      onClick = onOpenDrawer,
      modifier = Modifier.minimumInteractiveComponentSize().testTag("open_drawer_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Menu,
        contentDescription = stringResource(R.string.cd_open_menu),
        tint = colors.onSurface,
      )
    }

    AnimatedVisibility(
      visible = showNavigateUp,
      enter = expandHorizontally(tween(180)) + fadeIn(tween(160)),
      exit = shrinkHorizontally(tween(150)) + fadeOut(tween(120)),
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

    Spacer(modifier = Modifier.width(4.dp))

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
      if (uiState.selectedTab == MainTab.MAIN_STORAGE && activeRoot != null) {
        Row(
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onOpenStorageSelector)
              .padding(vertical = 2.dp, horizontal = 2.dp)
              .testTag("root_switcher_button"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector =
              when (activeRoot.kind) {
                StorageKind.SAF_TREE, StorageKind.EXTERNAL_VOLUME -> Icons.Rounded.SdStorage
                StorageKind.INTERNAL -> Icons.Rounded.Storage
              },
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
          Icon(
            imageVector = Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }

    if (uiState.selectedTab == MainTab.MAIN_STORAGE && (uiState.hasPermission || uiState.storageRoots.isNotEmpty())) {
      RefreshIconButton(
        isRefreshing = uiState.isLoading,
        onClick = onRefresh,
        modifier = Modifier.testTag("refresh_button"),
      )
    }

    val showSortButton =
      (uiState.selectedTab == MainTab.MAIN_STORAGE &&
        (uiState.hasPermission || uiState.storageRoots.isNotEmpty())) ||
        (uiState.selectedTab == MainTab.FILE_MANAGEMENT && uiState.selectedCategory != null)

    if (showSortButton) {
      Box {
        IconButton(
          onClick = { sortMenuExpanded = true },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("sort_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = stringResource(R.string.cd_sort),
            tint = colors.onSurfaceVariant,
          )
        }

        SortMenuPopup(
          expanded = sortMenuExpanded,
          currentSortBy = uiState.appSettings.sortBy,
          currentSortOrder = uiState.appSettings.sortOrder,
          onSelectSort = onSelectSort,
          onDismiss = { sortMenuExpanded = false },
          showHiddenFolders = uiState.appSettings.showHiddenFolders,
          onToggleShowHiddenFolders = onToggleShowHiddenFolders,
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
  singleSelectedItem: StorageItem?,
  onExitSelection: () -> Unit,
  onToggleSelectAll: () -> Unit,
  onAddSelectedToCollection: (() -> Unit)? = null,
  onConvertSelected: (() -> Unit)? = null,
  onSingleRename: (StorageItem) -> Unit,
  onSingleOpenWith: (StorageItem) -> Unit,
  onSingleDetails: (StorageItem) -> Unit,
  onSingleShare: (StorageItem) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var moreExpanded by remember { mutableStateOf(false) }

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
      if (onConvertSelected != null) {
        IconButton(
          onClick = onConvertSelected,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("selection_convert_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Transform,
            contentDescription = stringResource(R.string.action_convert),
            tint = colors.primary,
          )
        }
      }
      if (onAddSelectedToCollection != null) {
        IconButton(
          onClick = onAddSelectedToCollection,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("selection_add_to_collection"),
        ) {
          Icon(
            imageVector = Icons.Outlined.BookmarkAdd,
            contentDescription = stringResource(R.string.action_add_to_collection),
            tint = colors.primary,
          )
        }
      }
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

      if (singleSelectedItem != null) {
        Box {
          IconButton(
            onClick = { moreExpanded = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("selection_single_more"),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreVert,
              contentDescription = stringResource(R.string.cd_more_actions),
              tint = colors.onSurface,
            )
          }
          DropdownMenu(
            expanded = moreExpanded,
            onDismissRequest = { moreExpanded = false },
          ) {
            DropdownMenuItem(
              text = { Text(stringResource(R.string.action_rename)) },
              leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
              onClick = {
                moreExpanded = false
                onSingleRename(singleSelectedItem)
              },
            )
            if (!singleSelectedItem.isDirectory) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_with)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                onClick = {
                  moreExpanded = false
                  onSingleOpenWith(singleSelectedItem)
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_view_details)) },
                leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                onClick = {
                  moreExpanded = false
                  onSingleDetails(singleSelectedItem)
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_share)) },
                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                onClick = {
                  moreExpanded = false
                  onSingleShare(singleSelectedItem)
                },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun SelectionBatchBar(
  onCompressSelected: () -> Unit = {},
  onCopySelected: () -> Unit,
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
          .padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedButton(
        onClick = onCompressSelected,
        modifier = Modifier.weight(1f).height(56.dp).testTag("batch_compress_button"),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Archive,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = stringResource(R.string.action_compress),
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
          )
        }
      }

      OutlinedButton(
        onClick = onCopySelected,
        modifier = Modifier.weight(1f).height(56.dp).testTag("batch_copy_button"),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = stringResource(R.string.action_copy_selected),
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
          )
        }
      }

      OutlinedButton(
        onClick = onMoveSelected,
        modifier = Modifier.weight(1f).height(56.dp).testTag("batch_move_button"),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = stringResource(R.string.action_move_selected),
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
          )
        }
      }

      Button(
        onClick = onTrashSelected,
        modifier = Modifier.weight(1f).height(56.dp).testTag("batch_trash_button"),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = stringResource(R.string.action_trash_selected),
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
          )
        }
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
private fun MiniAudioPlayerBar(
  state: AudioPlaybackState,
  onOpenPlayer: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onStop: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val activeItem = state.activeItem ?: return

  Surface(
    color = colors.surfaceContainerHigh,
    tonalElevation = 3.dp,
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onOpenPlayer)
        .testTag("mini_audio_player_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(40.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(colors.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(22.dp),
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = state.title ?: activeItem.displayName,
            style = typography.labelLarge,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val statusText =
            stringResource(
              if (state.isPlaying) {
                R.string.audio_mini_player_playing
              } else {
                R.string.audio_mini_player_paused
              },
            )
          val subtitle = listOfNotNull(state.artist, statusText).joinToString(" • ")
          Text(
            text = subtitle,
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        IconButton(
          onClick = onTogglePlayPause,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("mini_audio_play_pause"),
        ) {
          AnimatedContent(
            targetState = state.isPlaying,
            transitionSpec = {
              (fadeIn(tween(130)) + scaleIn(initialScale = 0.8f, animationSpec = tween(130))) togetherWith
                (fadeOut(tween(100)) + scaleOut(targetScale = 0.8f, animationSpec = tween(100)))
            },
            label = "mini_audio_play_pause_icon",
          ) { playing ->
            Icon(
              imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription =
                stringResource(if (playing) R.string.viewer_pause else R.string.viewer_play),
              tint = colors.onSurface,
            )
          }
        }

        IconButton(
          onClick = onStop,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("mini_audio_stop"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.audio_mini_player_stop),
            tint = colors.onSurfaceVariant,
          )
        }
      }
      val rawProgress = state.progressFraction()
      val prevProgressRef = remember(activeItem.path) { floatArrayOf(rawProgress) }
      val shouldSnap = rawProgress < prevProgressRef[0] - 0.25f
      androidx.compose.runtime.SideEffect { prevProgressRef[0] = rawProgress }
      val animatedProgress by
        animateFloatAsState(
          targetValue = rawProgress,
          animationSpec =
            if (shouldSnap) {
              snap()
            } else {
              tween(durationMillis = 240, easing = LinearEasing)
            },
          label = "mini_audio_progress",
        )
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(2.5.dp)
            .background(colors.outlineVariant.copy(alpha = 0.25f))
            .testTag("mini_audio_progress_bar"),
      ) {
        if (animatedProgress > 0f) {
          Box(
            modifier =
              Modifier.fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                .height(2.5.dp)
                .background(colors.primary.copy(alpha = 0.72f)),
          )
        }
      }
    }
  }
}

@Composable
private fun MainStorageContent(
  uiState: LocusUiState,
  onRequestAllFilesPermission: () -> Unit,
  onOpenStorageSelector: () -> Unit,
  onNavigateBreadcrumb: (Int) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onFolderClick: (StorageItem) -> Unit,
  onFileClick: (StorageItem) -> Unit,
  onFileDetailsClick: (StorageItem) -> Unit,
  onOpenWithExternal: (StorageItem) -> Unit,
  onShareItem: (StorageItem) -> Unit,
  onEnterSelectionMode: (StorageItem) -> Unit,
  onToggleItemSelection: (StorageItem) -> Unit,
  onShowContextMenu: (StorageItem) -> Unit,
  onDismissContextMenu: () -> Unit,
  onStartCopy: (StorageItem) -> Unit,
  onOpenRename: (StorageItem) -> Unit,
  onStartMove: (StorageItem) -> Unit,
  onMoveToTrash: (StorageItem) -> Unit,
  onAddToCollection: (StorageItem) -> Unit = {},
  onEditItem: (StorageItem) -> Unit = {},
  onExtractItem: (StorageItem) -> Unit = {},
  onConvertItem: (StorageItem) -> Unit = {},
  onOpenItemLocation: (StorageItem) -> Unit = {},
  onRetry: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  if (!uiState.hasPermission && uiState.storageRoots.isEmpty() && !uiState.isLoading) {
    PermissionOnboardingState(
      showDeniedHint = uiState.permissionDeniedNotice,
      onRequestPermission = onRequestAllFilesPermission,
      onOpenStorageSelector = onOpenStorageSelector,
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

    AnimatedVisibility(
      visible = uiState.isSearchingFolder,
      enter = expandVertically(tween(150)) + fadeIn(tween(130)),
      exit = shrinkVertically(tween(130)) + fadeOut(tween(110)),
    ) {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(2.dp),
      )
    }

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
        val contentState =
          when {
            uiState.isLoading -> "loading"
            uiState.errorMessage != null -> "error"
            uiState.filteredItems.isEmpty() && uiState.isSearchingFolder -> "loading"
            uiState.filteredItems.isEmpty() -> "empty"
            uiState.appSettings.viewMode == FileViewMode.GRID -> "grid"
            else -> "list"
          }
        AnimatedContent(
          targetState = contentState,
          transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
          label = "FolderContentModeTransition",
        ) { state ->
          when (state) {
            "loading" -> {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                  color = colors.primary,
                  strokeWidth = 2.5.dp,
                )
              }
            }
            "error" -> {
              FolderErrorState(
                message = uiState.errorMessage.orEmpty(),
                onRetry = onRetry,
              )
            }
            "empty" -> {
              EmptyListState(isSearchActive = uiState.searchQuery.isNotBlank())
            }
            "grid" -> {
              LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 88.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().testTag("file_grid"),
              ) {
                items(uiState.filteredItems, key = { it.path }) { item ->
                  val isSelected = item.path in uiState.selectedItemPaths
                  val currentBasePath = uiState.currentFolderNode?.path
                  val isCurrentFolderSelf = currentBasePath != null && item.path == currentBasePath
                  val currentFolderBadge = stringResource(R.string.search_current_folder_badge)
                  val locationHint =
                    if (uiState.searchQuery.isNotBlank()) {
                      if (isCurrentFolderSelf) {
                        currentFolderBadge
                      } else {
                        remember(item.parentPath, currentBasePath, uiState.storageRoots) {
                          FileFormatUtils.formatLocationHint(
                            parentPath = item.parentPath,
                            basePath = currentBasePath,
                            roots = uiState.storageRoots,
                          )
                        }
                      }
                    } else {
                      null
                    }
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
                    onActionCopy = { onStartCopy(item) },
                    onActionRename = { onOpenRename(item) },
                    onActionMove = { onStartMove(item) },
                    onActionMoveToTrash = { onMoveToTrash(item) },
                    onActionOpenWith = { onOpenWithExternal(item) },
                    onActionViewDetails = { onFileDetailsClick(item) },
                    onActionShare = { onShareItem(item) },
                    onActionAddToCollection = { onAddToCollection(item) },
                    onActionEdit = { onEditItem(item) },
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
                    onActionOpenLocation =
                      if (locationHint != null && !isCurrentFolderSelf) ({ onOpenItemLocation(item) }) else null,
                    locationHint = locationHint,
                    modifier = Modifier.animateItem(),
                  )
                }
              }
            }
            else -> {
              LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("file_list"),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
              ) {
                itemsIndexed(
                  items = uiState.filteredItems,
                  key = { _, item -> item.path },
                ) { index, item ->
                  val isSelected = item.path in uiState.selectedItemPaths
                  val currentBasePath = uiState.currentFolderNode?.path
                  val isCurrentFolderSelf = currentBasePath != null && item.path == currentBasePath
                  val currentFolderBadge = stringResource(R.string.search_current_folder_badge)
                  val locationHint =
                    if (uiState.searchQuery.isNotBlank()) {
                      if (isCurrentFolderSelf) {
                        currentFolderBadge
                      } else {
                        remember(item.parentPath, currentBasePath, uiState.storageRoots) {
                          FileFormatUtils.formatLocationHint(
                            parentPath = item.parentPath,
                            basePath = currentBasePath,
                            roots = uiState.storageRoots,
                          )
                        }
                      }
                    } else {
                      null
                    }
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
                    onActionCopy = { onStartCopy(item) },
                    onActionRename = { onOpenRename(item) },
                    onActionMove = { onStartMove(item) },
                    onActionMoveToTrash = { onMoveToTrash(item) },
                    onActionOpenWith = { onOpenWithExternal(item) },
                    onActionViewDetails = { onFileDetailsClick(item) },
                    onActionShare = { onShareItem(item) },
                    onActionAddToCollection = { onAddToCollection(item) },
                    onActionEdit = { onEditItem(item) },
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
                    onActionOpenLocation =
                      if (locationHint != null && !isCurrentFolderSelf) ({ onOpenItemLocation(item) }) else null,
                    locationHint = locationHint,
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
}

@Composable
fun SearchBarInput(
  query: String,
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  placeholderText: String? = null,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    modifier = modifier.fillMaxWidth().height(48.dp),
    color = colors.surfaceContainerLow,
    shape = RoundedCornerShape(14.dp),
  ) {
    Row(
      modifier =
        Modifier.fillMaxSize()
          .padding(start = 14.dp, end = if (query.isNotEmpty()) 2.dp else 14.dp),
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
            text = placeholderText ?: stringResource(R.string.search_placeholder),
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
          modifier = Modifier.testTag("clear_search_button"),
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
  onOpenStorageSelector: () -> Unit,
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

    Spacer(modifier = Modifier.height(24.dp))

    Button(
      onClick = onRequestPermission,
      modifier = Modifier.fillMaxWidth().height(52.dp).testTag("grant_permission_button"),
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

    Spacer(modifier = Modifier.height(12.dp))

    OutlinedButton(
      onClick = onOpenStorageSelector,
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("onboarding_saf_button"),
      shape = RoundedCornerShape(14.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.SdStorage,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(stringResource(R.string.storage_add_external_button))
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
