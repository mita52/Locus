package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ActivityActionType
import com.example.data.ActivityLogEntry
import com.example.data.ActivityRepository
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.ArchiveFormat
import com.example.data.BreadcrumbNode
import com.example.data.CategoryFolderGroup
import com.example.data.CollectionEntryItem
import com.example.data.CollectionRepository
import com.example.data.ConversionBatchResult
import com.example.data.ConversionOptions
import com.example.data.ConversionProgress
import com.example.data.ConversionTargetFormat
import com.example.data.CreateEntryResult
import com.example.data.FileCollectionSummary
import com.example.data.FileDetailsInfo
import com.example.data.FileFormatUtils
import com.example.data.FileRepository
import com.example.data.FileThumbnailLoader
import com.example.data.FileViewMode
import com.example.data.InMemoryActivityRepository
import com.example.data.InMemoryCollectionRepository
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.PinCollectionResult
import com.example.data.RenameResult
import com.example.data.SettingsRepository
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageAnalysisChartMode
import com.example.data.StorageAnalysisDestination
import com.example.data.StorageAnalysisReport
import com.example.data.StorageItem
import com.example.data.StorageRoot
import com.example.data.TextEncodingUtils
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.data.ViewerType
import com.example.data.ZipArchiveEntryItem
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab {
  MAIN_STORAGE,
  FILE_MANAGEMENT,
  CONVERT,
}

sealed interface ActiveViewerState {
  val primaryItem: StorageItem

  data class ImageViewer(
    val items: List<StorageItem>,
    val initialIndex: Int,
  ) : ActiveViewerState {
    override val primaryItem: StorageItem
      get() = items.getOrElse(initialIndex) { items.first() }
  }

  data class ImageEditor(
    override val primaryItem: StorageItem,
    val returnViewer: ImageViewer? = null,
  ) : ActiveViewerState

  data class VideoViewer(
    val items: List<StorageItem>,
    val initialIndex: Int = 0,
  ) : ActiveViewerState {
    override val primaryItem: StorageItem
      get() = items.getOrElse(initialIndex) { items.first() }
  }

  data class VideoEditor(
    override val primaryItem: StorageItem,
    val returnViewer: VideoViewer? = null,
  ) : ActiveViewerState

  data class AudioViewer(
    override val primaryItem: StorageItem,
  ) : ActiveViewerState

  data class TextViewer(
    override val primaryItem: StorageItem,
    val content: String = "",
    val rawBytes: ByteArray = ByteArray(0),
    val detectedCharsetName: String = "UTF-8",
    val hadBom: Boolean = false,
    val isLoading: Boolean = true,
    val isTruncated: Boolean = false,
    val errorMessage: String? = null,
    val isSaving: Boolean = false,
  ) : ActiveViewerState

  data class PdfViewer(
    override val primaryItem: StorageItem,
  ) : ActiveViewerState

  data class ZipViewer(
    override val primaryItem: StorageItem,
    val canEdit: Boolean = false,
  ) : ActiveViewerState
}

data class MoveConflictState(
  val existingFileName: String,
  val suggestedRename: String,
)

data class MovePickerUiState(
  val mode: TransferMode = TransferMode.MOVE,
  val sourceFiles: List<StorageItem>,
  val sourceFolderName: String,
  val pickerRoot: StorageRoot,
  val pickerBreadcrumbs: List<BreadcrumbNode>,
  val pickerFolders: List<StorageItem> = emptyList(),
  val isLoadingFolders: Boolean = false,
  val pickerError: String? = null,
  val showConfirmStep: Boolean = false,
  val conflictState: MoveConflictState? = null,
  val currentQueueIndex: Int = 0,
  val succeededCount: Int = 0,
  val failedReasons: List<String> = emptyList(),
  val isMoving: Boolean = false,
  val moveProgress: Float? = null,
) {
  val currentTargetNode: BreadcrumbNode
    get() = pickerBreadcrumbs.last()

  val isInvalidTarget: Boolean
    get() {
      val targetPath = currentTargetNode.path
      val allSameParent =
        mode == TransferMode.MOVE &&
          sourceFiles.isNotEmpty() &&
          sourceFiles.all { it.parentPath == targetPath }
      val intoSelfOrDescendant =
        sourceFiles.any { item ->
          if (!item.isDirectory) {
            false
          } else if (targetPath == item.path) {
            true
          } else if (!item.isSaf && !currentTargetNode.isSaf) {
            targetPath.startsWith("${item.path}${File.separator}")
          } else {
            pickerBreadcrumbs.any { it.path == item.path }
          }
        }
      return allSameParent || intoSelfOrDescendant
    }

  val targetPathDisplay: String
    get() = pickerBreadcrumbs.joinToString(" / ") { it.displayName }
}

data class LocusUiState(
  val selectedTab: MainTab = MainTab.MAIN_STORAGE,
  val isSettingsOpen: Boolean = false,
  val isStorageAnalysisOpen: Boolean = false,
  val isActivityOpen: Boolean = false,
  val isAboutAppOpen: Boolean = false,
  val isBootstrappingSettings: Boolean = false,
  val hasLoadedSettings: Boolean = false,
  val appSettings: AppSettings = AppSettings(),
  val hasPermission: Boolean = false,
  val permissionDeniedNotice: Boolean = false,
  val storageRoots: List<StorageRoot> = emptyList(),
  val unmountedExternalVolumes: List<UnmountedExternalVolume> = emptyList(),
  val isStorageSelectorOpen: Boolean = false,
  val activeRoot: StorageRoot? = null,
  val breadcrumbs: List<BreadcrumbNode> = emptyList(),
  val allItems: List<StorageItem> = emptyList(),
  val filteredItems: List<StorageItem> = emptyList(),
  val searchQuery: String = "",
  val isSearchingFolder: Boolean = false,
  val isLoading: Boolean = false,
  val errorMessage: String? = null,
  val navigationDirection: Int = 1,
  // Global storage search (from side menu)
  val isGlobalSearchOpen: Boolean = false,
  val globalSearchQuery: String = "",
  val globalSearchResults: List<StorageItem> = emptyList(),
  val isSearchingGlobal: Boolean = false,
  val globalSearchError: String? = null,
  // Multi-selection for file/folder lists (Main Storage or Category list)
  val selectedItemPaths: Set<String> = emptySet(),
  // File details & context menu
  val selectedFileDetails: FileDetailsInfo? = null,
  val isLoadingDetails: Boolean = false,
  val contextMenuFile: StorageItem? = null,
  // Rename & Create dialogs
  val renameTarget: StorageItem? = null,
  val isCreateDialogOpen: Boolean = false,
  // Transfer picker (Move / Copy)
  val movePickerState: MovePickerUiState? = null,
  // File Management tab state
  val categoryCounts: Map<ManagementCategory, Int> = emptyMap(),
  val isLoadingCategorySummary: Boolean = false,
  val selectedCategory: ManagementCategory? = null,
  val selectedCategoryFolderPath: String? = null,
  val categoryFolderGroups: List<CategoryFolderGroup> = emptyList(),
  val categoryItems: List<StorageItem> = emptyList(),
  val filteredCategoryItems: List<StorageItem> = emptyList(),
  val categorySearchQuery: String = "",
  val isLoadingCategoryItems: Boolean = false,
  val categoryErrorMessage: String? = null,
  // Trash state
  val trashItems: List<TrashedEntry> = emptyList(),
  val selectedTrashIds: Set<String> = emptySet(),
  val isLoadingTrash: Boolean = false,
  val pendingPermanentDelete: List<TrashedEntry>? = null,
  // Installed apps category state
  val installedApps: List<InstalledAppInfo> = emptyList(),
  val filteredInstalledApps: List<InstalledAppInfo> = emptyList(),
  val isLoadingInstalledApps: Boolean = false,
  val selectedAppDetails: InstalledAppInfo? = null,
  // Collections state
  val isCollectionsOpen: Boolean = false,
  val collections: List<FileCollectionSummary> = emptyList(),
  val allCollectionMemberships: Map<String, Set<String>> = emptyMap(),
  val activeCollectionId: String? = null,
  val activeCollectionEntries: List<CollectionEntryItem> = emptyList(),
  val filteredCollectionEntries: List<CollectionEntryItem> = emptyList(),
  val collectionSearchQuery: String = "",
  val isLoadingCollectionItems: Boolean = false,
  val selectedCollectionItemPaths: Set<String> = emptySet(),
  val addToCollectionTargets: List<StorageItem>? = null,
  val isCreateCollectionDialogOpen: Boolean = false,
  val renameCollectionTarget: FileCollectionSummary? = null,
  val deleteCollectionTarget: FileCollectionSummary? = null,
  // Activity log state
  val activityLogs: List<ActivityLogEntry> = emptyList(),
  // Storage analysis state
  val storageAnalysisReport: StorageAnalysisReport? = null,
  val isLoadingStorageAnalysis: Boolean = false,
  val storageAnalysisError: String? = null,
  val storageAnalysisDestination: StorageAnalysisDestination = StorageAnalysisDestination.Overview,
  val storageAnalysisChartMode: StorageAnalysisChartMode = StorageAnalysisChartMode.PIE,
  // Active in-app viewer
  val activeViewer: ActiveViewerState? = null,
  // Archive compress / extract / edit state
  val compressTargets: List<StorageItem>? = null,
  val isCompressing: Boolean = false,
  val extractTarget: Pair<StorageItem, ZipArchiveEntryItem?>? = null,
  val isExtracting: Boolean = false,
  val extractNeedsPassword: Boolean = false,
  val extractPasswordError: String? = null,
  val extractInitialPassword: String? = null,
  val isMutatingZip: Boolean = false,
  val zipReloadCounter: Int = 0,
  // File format conversion state
  val convertDialogTargets: List<StorageItem>? = null,
  val convertWorkspaceTargets: List<StorageItem> = emptyList(),
  val isConverting: Boolean = false,
  val conversionProgress: ConversionProgress? = null,
  val lastConversionResult: ConversionBatchResult? = null,
) {
  val currentFolderNode: BreadcrumbNode?
    get() = breadcrumbs.lastOrNull()

  val canNavigateUp: Boolean
    get() = breadcrumbs.size > 1

  val isSelectionMode: Boolean
    get() = selectedItemPaths.isNotEmpty()

  val isTrashSelectionMode: Boolean
    get() = selectedTrashIds.isNotEmpty()

  val isCollectionSelectionMode: Boolean
    get() = selectedCollectionItemPaths.isNotEmpty()

  val activeCollection: FileCollectionSummary?
    get() = activeCollectionId?.let { id -> collections.firstOrNull { it.id == id } }

  val pinnedCollections: List<FileCollectionSummary>
    get() =
      collections
        .filter { it.isPinned }
        .sortedByDescending { it.pinnedAtMillis }
        .take(CollectionRepository.MAX_PINNED_COLLECTIONS)

  val showOnboarding: Boolean
    get() = !isBootstrappingSettings && hasLoadedSettings && !appSettings.hasCompletedOnboarding

  val singleSelectedItem: StorageItem?
    get() {
      if (selectedItemPaths.size != 1) return null
      val targetPath = selectedItemPaths.first()
      val pool =
        when {
          isGlobalSearchOpen -> globalSearchResults
          selectedTab == MainTab.FILE_MANAGEMENT && selectedCategory != null -> categoryItems
          searchQuery.isNotBlank() -> (filteredItems + allItems).distinctBy { it.path }
          else -> allItems
        }
      return pool.firstOrNull { it.path == targetPath }
    }
}

sealed interface LocusEvent {
  data class ShowSnackbar(val message: String, val isError: Boolean = false) : LocusEvent

  data class OpenExternalApp(val item: StorageItem, val forceChooser: Boolean = true) : LocusEvent

  data class ShareFile(val item: StorageItem) : LocusEvent

  data class LaunchApp(val packageName: String) : LocusEvent

  data class OpenAppSystemSettings(val packageName: String) : LocusEvent

  data class SearchWithGoogleLens(val item: StorageItem) : LocusEvent
}

class LocusViewModel(
  private val repository: FileRepository,
  private val settingsRepository: SettingsRepository,
  private val collectionRepository: CollectionRepository = InMemoryCollectionRepository(),
  private val activityRepository: ActivityRepository = InMemoryActivityRepository(),
) : ViewModel() {

  private val _uiState =
    MutableStateFlow(LocusUiState(isLoading = true, isBootstrappingSettings = true))
  val uiState: StateFlow<LocusUiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<LocusEvent>()
  val events: SharedFlow<LocusEvent> = _events.asSharedFlow()

  private var collectionItemsJob: Job? = null
  private var folderLoadJob: Job? = null
  private var folderSearchJob: Job? = null
  private var globalSearchJob: Job? = null
  private var pickerLoadJob: Job? = null
  private var categorySummaryJob: Job? = null
  private var categoryItemsJob: Job? = null
  private var installedAppsJob: Job? = null
  private var trashLoadJob: Job? = null
  private var storageAnalysisJob: Job? = null
  private var fileDetailsJob: Job? = null
  private var textViewerJob: Job? = null
  private var conversionJob: Job? = null

  // In-memory cache validity flags (no TTL; invalidated by in-app ops, permission/root changes, or manual refresh).
  private var hasLoadedCategorySummary = false
  private var categorySummaryDirty = true
  private var categorySummaryShowSystemKey: Boolean? = null
  private var categorySummaryShowHiddenKey: Boolean? = null

  private val cachedCategoryItemsByKey = mutableMapOf<ManagementCategory, List<StorageItem>>()
  private var categoryItemsDirty = true

  private var hasLoadedTrashItems = false
  private var trashItemsDirty = true

  private val cachedInstalledAppsByKey = mutableMapOf<Boolean, List<InstalledAppInfo>>()
  private var installedAppsDirty = true

  private var hasLoadedStorageAnalysis = false
  private var storageAnalysisDirty = true

  private var lastAccessGranted: Boolean? = null
  private var lastRootPaths: List<String>? = null
  private var lastUnmountedSignature: List<String>? = null

  private fun markCachesDirty(
    filesChanged: Boolean = false,
    trashChanged: Boolean = false,
    appsChanged: Boolean = false,
    analysisChanged: Boolean = false,
    forceAll: Boolean = false,
  ) {
    repository.invalidateCaches(
      filesChanged = filesChanged,
      trashChanged = trashChanged,
      appsChanged = appsChanged,
      analysisChanged = analysisChanged,
      forceAll = forceAll,
    )
    if (forceAll || filesChanged || trashChanged || appsChanged) {
      categorySummaryDirty = true
    }
    if (forceAll || filesChanged) {
      categoryItemsDirty = true
      cachedCategoryItemsByKey.clear()
    }
    if (forceAll || trashChanged) {
      trashItemsDirty = true
    }
    if (forceAll || appsChanged) {
      installedAppsDirty = true
      cachedInstalledAppsByKey.clear()
    }
    if (forceAll || analysisChanged || filesChanged || trashChanged || appsChanged) {
      storageAnalysisDirty = true
    }
  }

  init {
    viewModelScope.launch {
      settingsRepository.settingsFlow.collect { settings ->
        val previous = _uiState.value.appSettings
        val previousShowSystem = previous.showSystemApps
        val sortChanged = previous.sortBy != settings.sortBy || previous.sortOrder != settings.sortOrder
        val hiddenChanged = previous.showHiddenFolders != settings.showHiddenFolders
        var pendingFolderSearch: Pair<String, String>? = null
        var pendingGlobalSearch: String? = null
        _uiState.update { state ->
          if (!sortChanged && !hiddenChanged) {
            state.copy(
              appSettings = settings,
              hasLoadedSettings = true,
              isBootstrappingSettings = false,
            )
          } else {
            val updatedFiltered =
              if (state.searchQuery.isNotBlank()) {
                if (hiddenChanged) {
                  val path = state.currentFolderNode?.path
                  if (path != null) {
                    pendingFolderSearch = path to state.searchQuery
                  }
                }
                FileFormatUtils.sortStorageItems(
                  FileFormatUtils.filterHiddenFolders(
                    state.filteredItems,
                    settings.showHiddenFolders,
                  ),
                  settings.sortBy,
                  settings.sortOrder,
                )
              } else {
                filterItems(
                  state.allItems,
                  state.searchQuery,
                  settings.sortBy,
                  settings.sortOrder,
                  settings.showHiddenFolders,
                )
              }
            if (hiddenChanged && state.globalSearchQuery.isNotBlank()) {
              pendingGlobalSearch = state.globalSearchQuery
            }
            val updatedGlobalSearch =
              FileFormatUtils.sortStorageItems(
                FileFormatUtils.filterHiddenFolders(
                  state.globalSearchResults,
                  settings.showHiddenFolders,
                ),
                settings.sortBy,
                settings.sortOrder,
              )
            val (resolvedFolder, groups, categoryFiltered) =
              applyCategoryState(
                category = state.selectedCategory,
                items = state.categoryItems,
                selectedFolderPath = state.selectedCategoryFolderPath,
                query = state.categorySearchQuery,
                sortBy = settings.sortBy,
                sortOrder = settings.sortOrder,
                showHiddenFolders = settings.showHiddenFolders,
              )
            val nextSelectedPaths =
              if (hiddenChanged && !settings.showHiddenFolders) {
                val visiblePaths =
                  (updatedFiltered + categoryFiltered).map { it.path }.toSet()
                state.selectedItemPaths.intersect(visiblePaths)
              } else {
                state.selectedItemPaths
              }
            state.copy(
              appSettings = settings,
              hasLoadedSettings = true,
              isBootstrappingSettings = false,
              filteredItems = updatedFiltered,
              globalSearchResults = updatedGlobalSearch,
              selectedCategoryFolderPath = resolvedFolder,
              categoryFolderGroups = groups,
              filteredCategoryItems = categoryFiltered,
              selectedItemPaths = nextSelectedPaths,
              filteredInstalledApps =
                filterInstalledApps(
                  state.installedApps,
                  state.categorySearchQuery,
                  settings.sortBy,
                  settings.sortOrder,
                ),
              trashItems =
                FileFormatUtils.sortTrashedEntries(
                  state.trashItems,
                  settings.sortBy,
                  settings.sortOrder,
                ),
            )
          }
        }
        pendingFolderSearch?.let { (path, q) ->
          startFolderSearch(directoryPath = path, query = q)
        }
        pendingGlobalSearch?.let { q ->
          startGlobalSearch(query = q)
        }
        if (previousShowSystem != settings.showSystemApps || hiddenChanged) {
          categorySummaryDirty = true
          if (_uiState.value.selectedTab == MainTab.FILE_MANAGEMENT) {
            loadCategorySummary(forceRefresh = false)
            if (previousShowSystem != settings.showSystemApps &&
              _uiState.value.selectedCategory == ManagementCategory.APPS
            ) {
              loadInstalledApps(settings.showSystemApps, forceRefresh = false)
            }
          }
        }
      }
    }
    viewModelScope.launch {
      collectionRepository.collectionsFlow.collect { collections ->
        _uiState.update { state ->
          val stillExists =
            state.activeCollectionId != null && collections.any { it.id == state.activeCollectionId }
          state.copy(
            collections = collections,
            activeCollectionId = if (stillExists) state.activeCollectionId else null,
          )
        }
      }
    }
    viewModelScope.launch {
      collectionRepository.membershipsFlow.collect { memberships ->
        _uiState.update { it.copy(allCollectionMemberships = memberships) }
      }
    }
    viewModelScope.launch {
      activityRepository.activitiesFlow.collect { logs ->
        _uiState.update { it.copy(activityLogs = logs) }
      }
    }
    refreshAccessStatus()
  }

  // --- Tab & Drawer / Sub-Screen Navigation ---

  fun selectTab(tab: MainTab) {
    if (_uiState.value.selectedTab == tab) return
    _uiState.update {
      it.copy(
        selectedTab = tab,
        selectedItemPaths = emptySet(),
        selectedTrashIds = emptySet(),
        contextMenuFile = null,
      )
    }
    if (tab == MainTab.FILE_MANAGEMENT) {
      val currentCat = _uiState.value.selectedCategory
      when (currentCat) {
        null -> loadCategorySummary(forceRefresh = false)
        ManagementCategory.TRASH -> loadTrashItems(forceRefresh = false)
        ManagementCategory.APPS -> loadInstalledApps(forceRefresh = false)
        else -> loadCategoryFiles(currentCat, forceRefresh = false)
      }
    }
  }

  fun openSettings() {
    _uiState.update {
      it.copy(
        isSettingsOpen = true,
        isStorageAnalysisOpen = false,
        isActivityOpen = false,
        isAboutAppOpen = false,
        isCollectionsOpen = false,
        isGlobalSearchOpen = false,
        contextMenuFile = null,
      )
    }
  }

  fun closeSettings() {
    _uiState.update { it.copy(isSettingsOpen = false) }
  }

  fun openStorageAnalysis() {
    _uiState.update {
      it.copy(
        isStorageAnalysisOpen = true,
        isSettingsOpen = false,
        isActivityOpen = false,
        isAboutAppOpen = false,
        isCollectionsOpen = false,
        isGlobalSearchOpen = false,
        contextMenuFile = null,
        storageAnalysisDestination = StorageAnalysisDestination.Overview,
        storageAnalysisError = null,
      )
    }
    refreshStorageAnalysis(forceRefresh = false)
  }

  fun closeStorageAnalysis() {
    _uiState.update {
      it.copy(
        isStorageAnalysisOpen = false,
        storageAnalysisDestination = StorageAnalysisDestination.Overview,
      )
    }
  }

  fun refreshStorageAnalysis(forceRefresh: Boolean = true) {
    if (!forceRefresh &&
      hasLoadedStorageAnalysis &&
      !storageAnalysisDirty &&
      _uiState.value.storageAnalysisReport != null
    ) {
      return
    }
    if (forceRefresh) {
      markCachesDirty(
        filesChanged = true,
        trashChanged = true,
        appsChanged = true,
        analysisChanged = true,
      )
    }
    storageAnalysisJob?.cancel()
    storageAnalysisJob =
      viewModelScope.launch {
        _uiState.update { it.copy(isLoadingStorageAnalysis = true, storageAnalysisError = null) }
        repository
          .analyzeStorage()
          .onSuccess { report ->
            hasLoadedStorageAnalysis = true
            storageAnalysisDirty = false
            _uiState.update {
              it.copy(
                storageAnalysisReport = report,
                isLoadingStorageAnalysis = false,
                storageAnalysisError = null,
              )
            }
          }
          .onFailure { err ->
            _uiState.update {
              it.copy(
                isLoadingStorageAnalysis = false,
                storageAnalysisError = err.localizedMessage ?: "ストレージ分析に失敗しました",
              )
            }
          }
      }
  }

  fun navigateStorageAnalysis(destination: StorageAnalysisDestination) {
    _uiState.update { it.copy(storageAnalysisDestination = destination) }
  }

  fun navigateStorageAnalysisBack(): Boolean {
    val state = _uiState.value
    if (!state.isStorageAnalysisOpen) return false
    when (state.storageAnalysisDestination) {
      is StorageAnalysisDestination.FormatExtensionChart -> {
        _uiState.update {
          it.copy(storageAnalysisDestination = StorageAnalysisDestination.FormatTypePicker)
        }
      }
      StorageAnalysisDestination.FormatTypePicker,
      StorageAnalysisDestination.LargeFiles,
      StorageAnalysisDestination.DuplicateFiles -> {
        _uiState.update {
          it.copy(storageAnalysisDestination = StorageAnalysisDestination.Overview)
        }
      }
      StorageAnalysisDestination.Overview -> {
        closeStorageAnalysis()
      }
    }
    return true
  }

  fun setStorageAnalysisChartMode(mode: StorageAnalysisChartMode) {
    _uiState.update { it.copy(storageAnalysisChartMode = mode) }
  }

  fun openActivity() {
    _uiState.update {
      it.copy(
        isActivityOpen = true,
        isSettingsOpen = false,
        isStorageAnalysisOpen = false,
        isAboutAppOpen = false,
        isCollectionsOpen = false,
        isGlobalSearchOpen = false,
        contextMenuFile = null,
      )
    }
  }

  fun closeActivity() {
    _uiState.update { it.copy(isActivityOpen = false) }
  }

  fun clearActivityLogs() {
    viewModelScope.launch {
      activityRepository.clearAll()
      _events.emit(LocusEvent.ShowSnackbar("アクティビティ履歴を削除しました"))
    }
  }

  fun openAboutApp() {
    _uiState.update {
      it.copy(
        isAboutAppOpen = true,
        isSettingsOpen = false,
        isStorageAnalysisOpen = false,
        isActivityOpen = false,
        isCollectionsOpen = false,
        isGlobalSearchOpen = false,
        contextMenuFile = null,
      )
    }
  }

  fun closeAboutApp() {
    _uiState.update { it.copy(isAboutAppOpen = false) }
  }

  fun openTrashFromDrawer() {
    _uiState.update {
      it.copy(
        selectedTab = MainTab.FILE_MANAGEMENT,
        isSettingsOpen = false,
        isStorageAnalysisOpen = false,
        isActivityOpen = false,
        isAboutAppOpen = false,
        isCollectionsOpen = false,
        isGlobalSearchOpen = false,
        contextMenuFile = null,
      )
    }
    openCategory(ManagementCategory.TRASH)
  }

  fun openGlobalSearch() {
    _uiState.update {
      it.copy(
        isGlobalSearchOpen = true,
        isSettingsOpen = false,
        isStorageAnalysisOpen = false,
        isActivityOpen = false,
        isAboutAppOpen = false,
        isCollectionsOpen = false,
        contextMenuFile = null,
        selectedItemPaths = emptySet(),
      )
    }
    val query = _uiState.value.globalSearchQuery
    if (query.isNotBlank() && _uiState.value.globalSearchResults.isEmpty() && !_uiState.value.isSearchingGlobal) {
      startGlobalSearch(query)
    }
  }

  fun closeGlobalSearch() {
    _uiState.update {
      it.copy(
        isGlobalSearchOpen = false,
        selectedItemPaths = emptySet(),
        contextMenuFile = null,
      )
    }
  }

  fun updateThemeMode(mode: AppThemeMode) {
    viewModelScope.launch { settingsRepository.setThemeMode(mode) }
  }

  fun updateUiScalePreset(preset: UiScalePreset) {
    viewModelScope.launch { settingsRepository.setUiScalePreset(preset) }
  }

  fun updateViewMode(mode: FileViewMode) {
    viewModelScope.launch { settingsRepository.setViewMode(mode) }
  }

  fun updateImageCategoryViewMode(mode: FileViewMode) {
    viewModelScope.launch { settingsRepository.setImageCategoryViewMode(mode) }
  }

  fun updateVideoCategoryViewMode(mode: FileViewMode) {
    viewModelScope.launch { settingsRepository.setVideoCategoryViewMode(mode) }
  }

  fun updateOtherCategoryViewMode(mode: FileViewMode) {
    viewModelScope.launch { settingsRepository.setOtherCategoryViewMode(mode) }
  }

  fun updateShowExtensions(show: Boolean) {
    viewModelScope.launch { settingsRepository.setShowExtensions(show) }
  }

  fun updateShowHiddenFolders(show: Boolean) {
    viewModelScope.launch { settingsRepository.setShowHiddenFolders(show) }
  }

  fun updateShowSystemApps(show: Boolean) {
    viewModelScope.launch { settingsRepository.setShowSystemApps(show) }
  }

  fun updateVideoLoopEnabled(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setVideoLoopEnabled(enabled) }
  }

  fun updateVideoSeekSeconds(seconds: Int) {
    viewModelScope.launch { settingsRepository.setVideoSeekSeconds(seconds) }
  }

  fun updateVideoQuality(quality: VideoQualityPreset) {
    viewModelScope.launch { settingsRepository.setVideoQuality(quality) }
  }

  fun updateVideoOrientationMode(mode: VideoOrientationMode) {
    viewModelScope.launch { settingsRepository.setVideoOrientationMode(mode) }
  }

  fun updateSortBy(sortBy: SortBy) {
    viewModelScope.launch { settingsRepository.setSortBy(sortBy) }
  }

  fun updateSortOrder(sortOrder: SortOrder) {
    viewModelScope.launch { settingsRepository.setSortOrder(sortOrder) }
  }

  fun updateSort(sortBy: SortBy, sortOrder: SortOrder) {
    viewModelScope.launch { settingsRepository.setSort(sortBy, sortOrder) }
  }

  fun updateMediaGridColumns(columns: Int) {
    viewModelScope.launch { settingsRepository.setMediaGridColumns(columns) }
  }

  fun completeOnboarding() {
    _uiState.update {
      it.copy(
        appSettings = it.appSettings.copy(hasCompletedOnboarding = true),
        hasLoadedSettings = true,
        isBootstrappingSettings = false,
      )
    }
    viewModelScope.launch {
      settingsRepository.setOnboardingCompleted(true)
    }
  }

  // --- Permissions & External Storage Roots ---

  fun refreshAccessStatus() {
    val granted = repository.hasAllFilesAccess()
    viewModelScope.launch {
      val roots = repository.getStorageRoots()
      val unmounted = repository.getUnmountedExternalVolumes()
      val hasAnyAccess = granted || roots.isNotEmpty()

      val rootPaths = roots.map { it.path }
      val unmountedSig = unmounted.map { "${it.id}:${it.displayName}:${it.isRemovable}:${it.isUsb}" }
      val accessChanged = lastAccessGranted != granted || lastRootPaths != rootPaths
      val unmountedChanged = lastUnmountedSignature != unmountedSig

      if (!hasAnyAccess) {
        lastAccessGranted = granted
        lastRootPaths = emptyList()
        lastUnmountedSignature = unmountedSig
        markCachesDirty(forceAll = true)
        _uiState.update {
          it.copy(
            hasPermission = false,
            storageRoots = emptyList(),
            unmountedExternalVolumes = unmounted,
            activeRoot = null,
            breadcrumbs = emptyList(),
            allItems = emptyList(),
            filteredItems = emptyList(),
            selectedItemPaths = emptySet(),
            isLoading = false,
            selectedFileDetails = null,
            contextMenuFile = null,
            movePickerState = null,
          )
        }
        return@launch
      }

      val isFirstCheck = lastAccessGranted == null && lastRootPaths == null
      if (!accessChanged) {
        if (unmountedChanged) {
          lastUnmountedSignature = unmountedSig
          _uiState.update { it.copy(unmountedExternalVolumes = unmounted) }
        }
        return@launch
      }

      lastAccessGranted = granted
      lastRootPaths = rootPaths
      lastUnmountedSignature = unmountedSig
      if (!isFirstCheck) {
        markCachesDirty(forceAll = true)
      }

      val wasAlreadyActive = _uiState.value.activeRoot != null
      _uiState.update {
        it.copy(
          hasPermission = granted,
          permissionDeniedNotice = false,
          storageRoots = roots,
          unmountedExternalVolumes = unmounted,
        )
      }

      val currentActive = _uiState.value.activeRoot
      if (wasAlreadyActive && currentActive != null && roots.any { it.path == currentActive.path }) {
        val refreshedRoot = roots.first { it.path == currentActive.path }
        _uiState.update { it.copy(activeRoot = refreshedRoot) }
        retryCurrentFolder()
      } else if (roots.isNotEmpty()) {
        selectRootInternal(roots.first())
      }

      if (_uiState.value.selectedTab == MainTab.FILE_MANAGEMENT) {
        when (val cat = _uiState.value.selectedCategory) {
          null -> loadCategorySummary(forceRefresh = false)
          ManagementCategory.TRASH -> loadTrashItems(forceRefresh = false)
          ManagementCategory.APPS -> loadInstalledApps(forceRefresh = false)
          else -> loadCategoryFiles(cat, forceRefresh = false)
        }
      }
      if (_uiState.value.isStorageAnalysisOpen) {
        refreshStorageAnalysis(forceRefresh = false)
      }
    }
  }

  fun onLegacyPermissionResult(granted: Boolean) {
    if (granted) {
      refreshAccessStatus()
    } else {
      _uiState.update {
        it.copy(hasPermission = false, permissionDeniedNotice = true, isLoading = false)
      }
    }
  }

  fun openStorageSelector() {
    viewModelScope.launch {
      val roots = repository.getStorageRoots()
      val unmounted = repository.getUnmountedExternalVolumes()
      _uiState.update {
        it.copy(
          storageRoots = roots,
          unmountedExternalVolumes = unmounted,
          isStorageSelectorOpen = true,
          contextMenuFile = null,
        )
      }
    }
  }

  fun closeStorageSelector() {
    _uiState.update { it.copy(isStorageSelectorOpen = false) }
  }

  fun onSafTreeSelected(treeUriString: String) {
    viewModelScope.launch {
      repository
        .persistSafTree(treeUriString)
        .onSuccess { addedRoot ->
          val roots = repository.getStorageRoots()
          val unmounted = repository.getUnmountedExternalVolumes()
          lastRootPaths = roots.map { it.path }
          lastUnmountedSignature =
            unmounted.map { "${it.id}:${it.displayName}:${it.isRemovable}:${it.isUsb}" }
          markCachesDirty(forceAll = true)
          _uiState.update {
            it.copy(
              storageRoots = roots,
              unmountedExternalVolumes = unmounted,
              isStorageSelectorOpen = false,
              selectedTab = MainTab.MAIN_STORAGE,
            )
          }
          selectRootInternal(addedRoot)
          activityRepository.logActivity(
            actionType = ActivityActionType.STORAGE_CONNECTED,
            title = addedRoot.displayName,
            detail = "外部ストレージを接続",
          )
          _events.emit(LocusEvent.ShowSnackbar("「${addedRoot.displayName}」を追加しました"))
        }
        .onFailure { err ->
          _events.emit(
            LocusEvent.ShowSnackbar(
              "外部ストレージの追加に失敗しました: ${err.localizedMessage ?: "権限を取得できませんでした"}",
              isError = true,
            ),
          )
        }
    }
  }

  fun releaseSafStorage(root: StorageRoot) {
    val treeUri = root.treeUriString ?: return
    viewModelScope.launch {
      repository.releaseSafTree(treeUri)
      val roots = repository.getStorageRoots()
      val unmounted = repository.getUnmountedExternalVolumes()
      lastRootPaths = roots.map { it.path }
      lastUnmountedSignature =
        unmounted.map { "${it.id}:${it.displayName}:${it.isRemovable}:${it.isUsb}" }
      markCachesDirty(forceAll = true)
      val switchingAway = _uiState.value.activeRoot?.path == root.path
      _uiState.update {
        it.copy(
          storageRoots = roots,
          unmountedExternalVolumes = unmounted,
        )
      }
      if (switchingAway) {
        if (roots.isNotEmpty()) {
          selectRootInternal(roots.first())
        } else {
          _uiState.update {
            it.copy(
              activeRoot = null,
              breadcrumbs = emptyList(),
              allItems = emptyList(),
              filteredItems = emptyList(),
            )
          }
        }
      }
      _events.emit(LocusEvent.ShowSnackbar("外部ストレージの接続を解除しました"))
    }
  }

  fun switchRoot(root: StorageRoot) {
    _uiState.update {
      it.copy(
        isStorageSelectorOpen = false,
        selectedTab = MainTab.MAIN_STORAGE,
      )
    }
    if (_uiState.value.activeRoot?.path == root.path && _uiState.value.breadcrumbs.size == 1) {
      return
    }
    viewModelScope.launch { selectRootInternal(root) }
  }

  private suspend fun selectRootInternal(root: StorageRoot) {
    folderSearchJob?.cancel()
    val rootNode =
      BreadcrumbNode(
        path = root.path,
        displayName = root.displayName,
        isSaf = root.isSaf,
        safTreeUri = root.treeUriString,
        safDocumentId = root.rootDocumentId,
      )
    _uiState.update {
      it.copy(
        activeRoot = root,
        breadcrumbs = listOf(rootNode),
        searchQuery = "",
        isSearchingFolder = false,
        selectedItemPaths = emptySet(),
        navigationDirection = -1,
        errorMessage = null,
      )
    }
    startLoadFolderContents(root.path)
  }

  // --- Main Storage Navigation & Search ---

  fun openFolder(folder: StorageItem) {
    if (!folder.isDirectory) return
    folderSearchJob?.cancel()
    _uiState.update { state ->
      if (state.currentFolderNode?.path == folder.path) {
        return@update state.copy(
          searchQuery = "",
          isSearchingFolder = false,
          selectedItemPaths = emptySet(),
          errorMessage = null,
        )
      }
      val extraNodes =
        buildIntermediateBreadcrumbNodes(
          currentNode = state.currentFolderNode,
          targetFolder = folder,
        )
      state.copy(
        breadcrumbs = state.breadcrumbs + extraNodes,
        searchQuery = "",
        isSearchingFolder = false,
        selectedItemPaths = emptySet(),
        navigationDirection = 1,
        errorMessage = null,
      )
    }
    startLoadFolderContents(folder.path)
  }

  private fun buildIntermediateBreadcrumbNodes(
    currentNode: BreadcrumbNode?,
    targetFolder: StorageItem,
  ): List<BreadcrumbNode> {
    if (targetFolder.isSaf || currentNode == null || currentNode.isSaf) {
      return listOf(
        BreadcrumbNode(
          path = targetFolder.path,
          displayName = targetFolder.displayName,
          isSaf = targetFolder.isSaf,
          safTreeUri = targetFolder.safTreeUri,
          safDocumentId = targetFolder.safDocumentId,
        ),
      )
    }
    val currentNorm = currentNode.path.replace('\\', '/').trimEnd('/')
    val targetNorm = targetFolder.path.replace('\\', '/').trimEnd('/')
    if (targetNorm.startsWith("$currentNorm/")) {
      val relativeSegments =
        targetNorm.removePrefix("$currentNorm/").split('/').filter { it.isNotEmpty() }
      if (relativeSegments.isNotEmpty()) {
        val nodes = mutableListOf<BreadcrumbNode>()
        var acc = currentNorm
        for (segment in relativeSegments) {
          acc = "$acc${File.separator}$segment"
          nodes.add(BreadcrumbNode(path = acc, displayName = segment))
        }
        return nodes
      }
    }
    return listOf(
      BreadcrumbNode(
        path = targetFolder.path,
        displayName = targetFolder.displayName,
      ),
    )
  }

  fun navigateToBreadcrumb(index: Int) {
    val state = _uiState.value
    if (index !in state.breadcrumbs.indices || index == state.breadcrumbs.lastIndex) return

    folderSearchJob?.cancel()
    val updatedTrail = state.breadcrumbs.subList(0, index + 1)
    _uiState.update {
      it.copy(
        breadcrumbs = updatedTrail,
        searchQuery = "",
        isSearchingFolder = false,
        selectedItemPaths = emptySet(),
        navigationDirection = -1,
        errorMessage = null,
      )
    }
    startLoadFolderContents(updatedTrail.last().path)
  }

  fun navigateUp(): Boolean {
    val state = _uiState.value
    if (state.activeViewer != null) {
      closeViewer()
      return true
    }
    if (state.isSelectionMode) {
      clearSelection()
      return true
    }
    if (state.breadcrumbs.size <= 1) return false
    navigateToBreadcrumb(state.breadcrumbs.lastIndex - 1)
    return true
  }

  fun retryCurrentFolder() {
    val currentPath = _uiState.value.currentFolderNode?.path
    if (currentPath == null) {
      refreshAccessStatus()
      return
    }
    startLoadFolderContents(currentPath)
  }

  fun onSearchQueryChange(query: String) {
    folderSearchJob?.cancel()
    val trimmed = query.trim()
    val currentNode = _uiState.value.currentFolderNode
    val currentPath = currentNode?.path
    _uiState.update { state ->
      val immediateItems =
        withCurrentFolderIfSearching(
          items = state.allItems,
          breadcrumbs = state.breadcrumbs,
          query = query,
        )
      val immediateFiltered =
        filterItems(
          immediateItems,
          query,
          state.appSettings.sortBy,
          state.appSettings.sortOrder,
          state.appSettings.showHiddenFolders,
        )
      state.copy(
        searchQuery = query,
        filteredItems = immediateFiltered,
        isSearchingFolder = trimmed.isNotEmpty() && currentPath != null,
      )
    }
    if (trimmed.isNotEmpty() && currentPath != null) {
      startFolderSearch(directoryPath = currentPath, query = query, debounceMs = 120L)
    }
  }

  private fun withCurrentFolderIfSearching(
    items: List<StorageItem>,
    breadcrumbs: List<BreadcrumbNode>,
    query: String,
  ): List<StorageItem> {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || breadcrumbs.size <= 1) return items
    val currentNode = breadcrumbs.lastOrNull() ?: return items
    val parentGuess = currentNode.path.trimEnd('/').substringBeforeLast('/', "")
    val selfItem =
      StorageItem(
        path = currentNode.path,
        parentPath = parentGuess,
        displayName = currentNode.displayName,
        extension = null,
        mimeType = "inode/directory",
        sizeBytes = null,
        lastModifiedMillis = null,
        isDirectory = true,
        isSaf = currentNode.isSaf,
        safTreeUri = currentNode.safTreeUri,
        safDocumentId = currentNode.safDocumentId,
      )
    return if (FileFormatUtils.matchesSearchQuery(selfItem, trimmed) && items.none { it.path == selfItem.path }) {
      listOf(selfItem) + items
    } else {
      items
    }
  }

  private fun startFolderSearch(
    directoryPath: String,
    query: String,
    debounceMs: Long = 0L,
  ) {
    folderSearchJob?.cancel()
    folderSearchJob =
      viewModelScope.launch {
        if (debounceMs > 0L) delay(debounceMs)
        _uiState.update { state ->
          if (state.currentFolderNode?.path == directoryPath && state.searchQuery == query) {
            state.copy(isSearchingFolder = true)
          } else {
            state
          }
        }
        repository
          .searchInDirectory(directoryPath, query)
          .onSuccess { matches ->
            _uiState.update { state ->
              if (state.currentFolderNode?.path != directoryPath || state.searchQuery != query) {
                return@update state
              }
              val sorted =
                FileFormatUtils.sortStorageItems(
                  FileFormatUtils.filterHiddenFolders(
                    matches,
                    state.appSettings.showHiddenFolders,
                  ),
                  state.appSettings.sortBy,
                  state.appSettings.sortOrder,
                )
              state.copy(
                filteredItems = sorted,
                isSearchingFolder = false,
              )
            }
          }
          .onFailure {
            _uiState.update { state ->
              if (state.currentFolderNode?.path != directoryPath || state.searchQuery != query) {
                return@update state
              }
              state.copy(isSearchingFolder = false)
            }
          }
      }
  }

  fun onGlobalSearchQueryChange(query: String) {
    globalSearchJob?.cancel()
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
      _uiState.update {
        it.copy(
          globalSearchQuery = query,
          globalSearchResults = emptyList(),
          isSearchingGlobal = false,
          globalSearchError = null,
        )
      }
      return
    }
    _uiState.update {
      it.copy(
        globalSearchQuery = query,
        isSearchingGlobal = true,
        globalSearchError = null,
      )
    }
    startGlobalSearch(query = query, debounceMs = 150L)
  }

  private fun startGlobalSearch(query: String, debounceMs: Long = 0L) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return
    globalSearchJob?.cancel()
    globalSearchJob =
      viewModelScope.launch {
        if (debounceMs > 0L) delay(debounceMs)
        repository
          .searchAllStorage(trimmed)
          .onSuccess { matches ->
            _uiState.update { state ->
              if (state.globalSearchQuery != query) return@update state
              val sorted =
                FileFormatUtils.sortStorageItems(
                  FileFormatUtils.filterHiddenFolders(
                    matches,
                    state.appSettings.showHiddenFolders,
                  ),
                  state.appSettings.sortBy,
                  state.appSettings.sortOrder,
                )
              state.copy(
                globalSearchResults = sorted,
                isSearchingGlobal = false,
                globalSearchError = null,
              )
            }
          }
          .onFailure { err ->
            _uiState.update { state ->
              if (state.globalSearchQuery != query) return@update state
              state.copy(
                isSearchingGlobal = false,
                globalSearchError = err.localizedMessage ?: "ストレージ全体の検索に失敗しました",
              )
            }
          }
      }
  }

  // --- Multi-Selection ---

  fun enterSelectionMode(item: StorageItem) {
    _uiState.update { state ->
      state.copy(
        selectedItemPaths = setOf(item.path),
        contextMenuFile = null,
      )
    }
  }

  fun toggleItemSelection(item: StorageItem) {
    _uiState.update { state ->
      val updated =
        if (item.path in state.selectedItemPaths) {
          state.selectedItemPaths - item.path
        } else {
          state.selectedItemPaths + item.path
        }
      state.copy(selectedItemPaths = updated)
    }
  }

  fun toggleSelectAllCurrentItems() {
    _uiState.update { state ->
      val visibleItems =
        when {
          state.isGlobalSearchOpen -> state.globalSearchResults
          state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null ->
            state.filteredCategoryItems
          else -> state.filteredItems
        }
      val visiblePaths = visibleItems.map { it.path }.toSet()
      val allSelected = visiblePaths.isNotEmpty() && visiblePaths.all { it in state.selectedItemPaths }
      state.copy(
        selectedItemPaths = if (allSelected) emptySet() else visiblePaths,
      )
    }
  }

  fun clearSelection() {
    _uiState.update { it.copy(selectedItemPaths = emptySet()) }
  }

  fun moveSelectedItems() {
    val selected = currentSelectedItems()
    if (selected.isEmpty()) return
    startTransferFlow(selected, TransferMode.MOVE)
  }

  fun copySelectedItems() {
    val selected = currentSelectedItems()
    if (selected.isEmpty()) return
    startTransferFlow(selected, TransferMode.COPY)
  }

  fun trashSelectedItems() {
    val selected = currentSelectedItems()
    if (selected.isEmpty()) return
    moveItemsToTrash(selected)
  }

  private fun currentSelectedItems(): List<StorageItem> {
    val state = _uiState.value
    val pool =
      when {
        state.isGlobalSearchOpen -> state.globalSearchResults
        state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null ->
          state.categoryItems
        state.searchQuery.isNotBlank() -> (state.filteredItems + state.allItems).distinctBy { it.path }
        else -> state.allItems
      }
    return pool.filter { it.path in state.selectedItemPaths }
  }

  // --- Opening Files (In-App Viewer vs External App), Sharing, Details, Rename, Create ---

  fun requestOpenFile(item: StorageItem) {
    if (item.isDirectory) {
      if (_uiState.value.isCollectionsOpen || _uiState.value.isGlobalSearchOpen) {
        openLocationInMainStorage(item)
      } else {
        openFolder(item)
      }
      return
    }
    _uiState.update { it.copy(contextMenuFile = null) }

    val viewerType = FileFormatUtils.detectViewerType(item)
    if (viewerType == null) {
      viewModelScope.launch {
        _events.emit(LocusEvent.OpenExternalApp(item, forceChooser = false))
      }
      return
    }

    if (viewerType == ViewerType.TEXT) {
      openTextViewer(item)
      return
    }

    applyOpenViewer(viewerType, item)
  }

  private fun applyOpenViewer(viewerType: ViewerType, resolved: StorageItem) {
    when (viewerType) {
      ViewerType.IMAGE -> {
        val (imageItems, index) = collectSiblingViewerItems(ViewerType.IMAGE, resolved)
        _uiState.update {
          it.copy(activeViewer = ActiveViewerState.ImageViewer(imageItems, index))
        }
      }
      ViewerType.VIDEO -> {
        val (videoItems, index) = collectSiblingViewerItems(ViewerType.VIDEO, resolved)
        _uiState.update {
          it.copy(activeViewer = ActiveViewerState.VideoViewer(videoItems, index))
        }
      }
      ViewerType.AUDIO -> {
        _uiState.update { it.copy(activeViewer = ActiveViewerState.AudioViewer(resolved)) }
      }
      ViewerType.PDF -> {
        _uiState.update { it.copy(activeViewer = ActiveViewerState.PdfViewer(resolved)) }
      }
      ViewerType.ZIP -> {
        _uiState.update {
          it.copy(activeViewer = ActiveViewerState.ZipViewer(resolved, canEdit = false))
        }
        viewModelScope.launch {
          val editable = repository.canEditZip(resolved)
          _uiState.update { state ->
            val current = state.activeViewer as? ActiveViewerState.ZipViewer
            if (current != null && current.primaryItem.path == resolved.path) {
              state.copy(activeViewer = current.copy(canEdit = editable))
            } else {
              state
            }
          }
        }
      }
      ViewerType.TEXT -> Unit
    }
  }

  private fun collectSiblingViewerItems(
    viewerType: ViewerType,
    resolved: StorageItem,
  ): Pair<List<StorageItem>, Int> {
    val state = _uiState.value
    val pool =
      when {
        state.isGlobalSearchOpen -> state.globalSearchResults
        state.isCollectionsOpen && state.activeCollectionId != null ->
          state.filteredCollectionEntries.filter { it.existsOnStorage }.map { it.item }
        state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null ->
          state.filteredCategoryItems
        else -> state.filteredItems
      }
    val siblings =
      pool
        .filter { FileFormatUtils.detectViewerType(it) == viewerType }
        .map { if (it.path == resolved.path) resolved else it }
        .ifEmpty { listOf(resolved) }
    val index = siblings.indexOfFirst { it.path == resolved.path }.coerceAtLeast(0)
    return siblings to index
  }

  private fun openTextViewer(item: StorageItem) {
    textViewerJob?.cancel()
    _uiState.update {
      it.copy(
        activeViewer = ActiveViewerState.TextViewer(primaryItem = item, isLoading = true),
      )
    }
    textViewerJob =
      viewModelScope.launch {
        val maxBytes = 1024 * 1024 // 1 MB safe threshold
        repository
          .readFileBytes(item, maxBytes)
          .onSuccess { (bytes, truncated) ->
            val (decoded, charsetName) = TextEncodingUtils.detectCharsetAndDecode(bytes)
            val detectedBom = TextEncodingUtils.hasBom(bytes)
            _uiState.update { state ->
              val current = state.activeViewer as? ActiveViewerState.TextViewer
              if (current?.primaryItem?.path == item.path) {
                state.copy(
                  activeViewer =
                    current.copy(
                      content = decoded,
                      rawBytes = bytes,
                      detectedCharsetName = charsetName,
                      hadBom = detectedBom,
                      isLoading = false,
                      isTruncated = truncated,
                      errorMessage = null,
                    ),
                )
              } else {
                state
              }
            }
          }
          .onFailure { err ->
            _uiState.update { state ->
              val current = state.activeViewer as? ActiveViewerState.TextViewer
              if (current?.primaryItem?.path == item.path) {
                state.copy(
                  activeViewer =
                    current.copy(
                      isLoading = false,
                      errorMessage = err.localizedMessage ?: "ファイルを読み込めませんでした",
                    ),
                )
              } else {
                state
              }
            }
          }
      }
  }

  fun changeTextViewerCharset(charsetName: String) {
    _uiState.update { state ->
      val current = state.activeViewer as? ActiveViewerState.TextViewer ?: return@update state
      val reDecoded = TextEncodingUtils.decodeWithCharset(current.rawBytes, charsetName)
      state.copy(
        activeViewer = current.copy(content = reDecoded, detectedCharsetName = charsetName),
      )
    }
  }

  fun saveTextViewerContent(newText: String) {
    val current = _uiState.value.activeViewer as? ActiveViewerState.TextViewer ?: return
    if (current.isTruncated || current.isSaving) return

    viewModelScope.launch {
      _uiState.update { state ->
        val tv = state.activeViewer as? ActiveViewerState.TextViewer ?: return@update state
        state.copy(activeViewer = tv.copy(isSaving = true))
      }
      val includeBom =
        current.hadBom || current.detectedCharsetName.startsWith("UTF-16", ignoreCase = true)
      val bytes =
        TextEncodingUtils.encodeWithCharset(
          text = newText,
          charsetName = current.detectedCharsetName,
          includeBom = includeBom,
        )
      repository
        .writeFileBytes(current.primaryItem, bytes)
        .onSuccess {
          FileThumbnailLoader.invalidate(current.primaryItem.path)
          _uiState.update { state ->
            val tv = state.activeViewer as? ActiveViewerState.TextViewer ?: return@update state
            state.copy(
              activeViewer =
                tv.copy(
                  content = newText,
                  rawBytes = bytes,
                  hadBom = includeBom,
                  isSaving = false,
                ),
            )
          }
          refreshCurrentListing()
          activityRepository.logActivity(
            actionType = ActivityActionType.EDIT_TEXT,
            title = current.primaryItem.displayName,
            detail = "テキストファイルを保存",
          )
          _events.emit(LocusEvent.ShowSnackbar("ファイルを保存しました"))
        }
        .onFailure { err ->
          _uiState.update { state ->
            val tv = state.activeViewer as? ActiveViewerState.TextViewer ?: return@update state
            state.copy(activeViewer = tv.copy(isSaving = false))
          }
          _events.emit(
            LocusEvent.ShowSnackbar(
              "保存に失敗しました: ${err.localizedMessage ?: "書き込みエラー"}",
              isError = true,
            ),
          )
        }
    }
  }

  fun closeViewer() {
    _uiState.update { it.copy(activeViewer = null) }
  }

  fun openImageEditor(item: StorageItem) {
    if (item.isDirectory) return
    val currentImageViewer = _uiState.value.activeViewer as? ActiveViewerState.ImageViewer
    _uiState.update {
      it.copy(
        contextMenuFile = null,
        activeViewer =
          ActiveViewerState.ImageEditor(
            primaryItem = item,
            returnViewer = currentImageViewer,
          ),
      )
    }
  }

  fun closeImageEditor() {
    val currentEditor = _uiState.value.activeViewer as? ActiveViewerState.ImageEditor ?: return
    _uiState.update { it.copy(activeViewer = currentEditor.returnViewer) }
  }

  suspend fun saveEditedImageAsCopy(
    sourceItem: StorageItem,
    desiredName: String,
    bytes: ByteArray,
  ): Boolean {
    val result = repository.saveNewImageCopy(sourceItem, desiredName, bytes)
    return result.fold(
      onSuccess = { created ->
        val editorState = _uiState.value.activeViewer as? ActiveViewerState.ImageEditor
        val returnViewer = editorState?.returnViewer
        val nextViewer =
          if (returnViewer != null) {
            val insertAt =
              (returnViewer.items.indexOfFirst { it.path == sourceItem.path } + 1)
                .coerceIn(0, returnViewer.items.size)
            val updatedList =
              returnViewer.items.toMutableList().apply { add(insertAt, created) }
            ActiveViewerState.ImageViewer(updatedList, insertAt)
          } else {
            ActiveViewerState.ImageViewer(listOf(created), 0)
          }
        _uiState.update { it.copy(activeViewer = nextViewer) }
        refreshCurrentListing()
        activityRepository.logActivity(
          actionType = ActivityActionType.EDIT_IMAGE,
          title = created.displayName,
          detail = "「${sourceItem.displayName}」から新しい画像として保存",
        )
        _events.emit(LocusEvent.ShowSnackbar("「${created.displayName}」として保存しました"))
        true
      },
      onFailure = { error ->
        _events.emit(
          LocusEvent.ShowSnackbar(
            "画像の保存に失敗しました: ${error.localizedMessage ?: "書き込みエラー"}",
            isError = true,
          ),
        )
        false
      },
    )
  }

  suspend fun saveEditedImageOverwrite(
    sourceItem: StorageItem,
    bytes: ByteArray,
  ): Boolean {
    val writeRes = repository.writeFileBytes(sourceItem, bytes)
    return writeRes.fold(
      onSuccess = {
        FileThumbnailLoader.invalidate(sourceItem.path)
        val refreshed =
          repository.refreshExistingItem(sourceItem)
            ?: sourceItem.copy(
              sizeBytes = bytes.size.toLong(),
              lastModifiedMillis = System.currentTimeMillis(),
            )
        val editorState = _uiState.value.activeViewer as? ActiveViewerState.ImageEditor
        val returnViewer = editorState?.returnViewer
        val nextViewer =
          if (returnViewer != null) {
            val idx = returnViewer.items.indexOfFirst { it.path == sourceItem.path }
            val updatedItems =
              returnViewer.items.map { item ->
                if (item.path == sourceItem.path) refreshed else item
              }
            ActiveViewerState.ImageViewer(
              items = updatedItems,
              initialIndex = if (idx >= 0) idx else returnViewer.initialIndex,
            )
          } else {
            ActiveViewerState.ImageViewer(listOf(refreshed), 0)
          }
        _uiState.update { it.copy(activeViewer = nextViewer) }
        collectionRepository.updateRenamedItem(sourceItem.path, refreshed)
        refreshCurrentListing()
        activityRepository.logActivity(
          actionType = ActivityActionType.EDIT_IMAGE,
          title = refreshed.displayName,
          detail = "画像を上書き保存",
        )
        _events.emit(LocusEvent.ShowSnackbar("「${refreshed.displayName}」を上書き保存しました"))
        true
      },
      onFailure = { error ->
        _events.emit(
          LocusEvent.ShowSnackbar(
            "画像の保存に失敗しました: ${error.localizedMessage ?: "書き込みエラー"}",
            isError = true,
          ),
        )
        false
      },
    )
  }

  fun openVideoEditor(item: StorageItem) {
    if (item.isDirectory) return
    val currentVideoViewer = _uiState.value.activeViewer as? ActiveViewerState.VideoViewer
    _uiState.update {
      it.copy(
        contextMenuFile = null,
        activeViewer =
          ActiveViewerState.VideoEditor(
            primaryItem = item,
            returnViewer = currentVideoViewer,
          ),
      )
    }
  }

  fun closeVideoEditor() {
    val currentEditor = _uiState.value.activeViewer as? ActiveViewerState.VideoEditor ?: return
    _uiState.update { it.copy(activeViewer = currentEditor.returnViewer) }
  }

  suspend fun saveEditedVideoAsCopy(
    sourceItem: StorageItem,
    desiredName: String,
    exportedFile: File,
  ): Boolean {
    val result = repository.saveNewVideoFromFile(sourceItem, desiredName, exportedFile)
    runCatching { if (exportedFile.exists()) exportedFile.delete() }
    return result.fold(
      onSuccess = { created ->
        val editorState = _uiState.value.activeViewer as? ActiveViewerState.VideoEditor
        val returnViewer = editorState?.returnViewer
        val nextViewer =
          if (returnViewer != null) {
            val insertAt =
              (returnViewer.items.indexOfFirst { it.path == sourceItem.path } + 1)
                .coerceIn(0, returnViewer.items.size)
            val updatedList =
              returnViewer.items.toMutableList().apply { add(insertAt, created) }
            ActiveViewerState.VideoViewer(updatedList, insertAt)
          } else {
            ActiveViewerState.VideoViewer(listOf(created), 0)
          }
        _uiState.update { it.copy(activeViewer = nextViewer) }
        refreshCurrentListing()
        activityRepository.logActivity(
          actionType = ActivityActionType.EDIT_VIDEO,
          title = created.displayName,
          detail = "「${sourceItem.displayName}」から新しい動画として保存",
        )
        _events.emit(LocusEvent.ShowSnackbar("「${created.displayName}」として保存しました"))
        true
      },
      onFailure = { error ->
        _events.emit(
          LocusEvent.ShowSnackbar(
            "動画の保存に失敗しました: ${error.localizedMessage ?: "書き込みエラー"}",
            isError = true,
          ),
        )
        false
      },
    )
  }

  suspend fun saveEditedVideoOverwrite(
    sourceItem: StorageItem,
    exportedFile: File,
  ): Boolean {
    val fileSize = exportedFile.length()
    val result = repository.overwriteItemFromFile(sourceItem, exportedFile)
    runCatching { if (exportedFile.exists()) exportedFile.delete() }
    return result.fold(
      onSuccess = {
        FileThumbnailLoader.invalidate(sourceItem.path)
        val refreshed =
          repository.refreshExistingItem(sourceItem)
            ?: sourceItem.copy(
              sizeBytes = fileSize.takeIf { it > 0L } ?: sourceItem.sizeBytes,
              lastModifiedMillis = System.currentTimeMillis(),
            )
        val editorState = _uiState.value.activeViewer as? ActiveViewerState.VideoEditor
        val returnViewer = editorState?.returnViewer
        val nextViewer =
          if (returnViewer != null) {
            val idx = returnViewer.items.indexOfFirst { it.path == sourceItem.path }
            val updatedItems =
              returnViewer.items.map { item ->
                if (item.path == sourceItem.path) refreshed else item
              }
            ActiveViewerState.VideoViewer(
              items = updatedItems,
              initialIndex = if (idx >= 0) idx else returnViewer.initialIndex,
            )
          } else {
            ActiveViewerState.VideoViewer(listOf(refreshed), 0)
          }
        _uiState.update { it.copy(activeViewer = nextViewer) }
        collectionRepository.updateRenamedItem(sourceItem.path, refreshed)
        refreshCurrentListing()
        activityRepository.logActivity(
          actionType = ActivityActionType.EDIT_VIDEO,
          title = refreshed.displayName,
          detail = "動画を上書き保存",
        )
        _events.emit(LocusEvent.ShowSnackbar("「${refreshed.displayName}」を上書き保存しました"))
        true
      },
      onFailure = { error ->
        _events.emit(
          LocusEvent.ShowSnackbar(
            "動画の保存に失敗しました: ${error.localizedMessage ?: "書き込みエラー"}",
            isError = true,
          ),
        )
        false
      },
    )
  }

  fun openWithExternalApp(item: StorageItem) {
    if (item.isDirectory) return
    _uiState.update { it.copy(contextMenuFile = null) }
    viewModelScope.launch {
      _events.emit(LocusEvent.OpenExternalApp(item, forceChooser = true))
    }
  }

  fun shareItem(item: StorageItem) {
    if (item.isDirectory) return
    _uiState.update { it.copy(contextMenuFile = null) }
    viewModelScope.launch {
      _events.emit(LocusEvent.ShareFile(item))
    }
  }

  fun searchWithGoogleLens(item: StorageItem) {
    if (item.isDirectory) return
    _uiState.update { it.copy(contextMenuFile = null) }
    viewModelScope.launch {
      _events.emit(LocusEvent.SearchWithGoogleLens(item))
    }
  }

  // --- Archive Compress, Extract & ZIP Edit ---

  fun openCompressDialogForSelected() {
    val selected = currentSelectedItems()
    if (selected.isEmpty()) return
    _uiState.update { it.copy(compressTargets = selected, contextMenuFile = null) }
  }

  fun dismissCompressDialog() {
    if (_uiState.value.isCompressing) return
    _uiState.update { it.copy(compressTargets = null) }
  }

  fun confirmCompressArchive(
    baseName: String,
    format: ArchiveFormat,
    password: String? = null,
    encryptionMode: com.example.data.ZipEncryptionMode = com.example.data.ZipEncryptionMode.AES_256,
  ) {
    val state = _uiState.value
    val targets = state.compressTargets.orEmpty()
    if (targets.isEmpty() || state.isCompressing) return
    val targetNode = resolveCompressTargetFolder(state, targets) ?: return
    val effectivePassword = if (format == ArchiveFormat.ZIP) password?.takeIf { it.isNotEmpty() } else null

    viewModelScope.launch {
      _uiState.update { it.copy(isCompressing = true) }
      repository
        .compressItemsToArchive(
          items = targets,
          targetParentNode = targetNode,
          archiveBaseName = baseName,
          format = format,
          password = effectivePassword,
          encryptionMode = encryptionMode,
        )
        .onSuccess { created ->
          _uiState.update {
            it.copy(
              isCompressing = false,
              compressTargets = null,
              selectedItemPaths = emptySet(),
            )
          }
          refreshCurrentListing()
          val detail =
            if (effectivePassword != null) {
              val modeLabel =
                if (encryptionMode == com.example.data.ZipEncryptionMode.AES_256) "AES-256" else "ZipCrypto"
              "${targets.size} 件を圧縮（$modeLabel 暗号化）"
            } else {
              "${targets.size} 件を圧縮"
            }
          activityRepository.logActivity(
            actionType = ActivityActionType.COMPRESS_ARCHIVE,
            title = created.displayName,
            detail = detail,
          )
          _events.emit(LocusEvent.ShowSnackbar("「${created.displayName}」を作成しました"))
        }
        .onFailure { err ->
          _uiState.update { it.copy(isCompressing = false) }
          _events.emit(
            LocusEvent.ShowSnackbar(
              "圧縮に失敗しました: ${err.localizedMessage ?: "書き込みエラー"}",
              isError = true,
            ),
          )
        }
    }
  }

  private fun resolveCompressTargetFolder(
    state: LocusUiState,
    targets: List<StorageItem>,
  ): BreadcrumbNode? {
    if (state.selectedTab == MainTab.MAIN_STORAGE &&
      !state.isGlobalSearchOpen &&
      !state.isCollectionsOpen &&
      !state.isStorageAnalysisOpen &&
      state.searchQuery.isBlank()
    ) {
      state.currentFolderNode?.let { return it }
    }
    val first = targets.firstOrNull() ?: return state.currentFolderNode
    val parentPath = first.parentPath
    if (parentPath.isNotBlank()) {
      return BreadcrumbNode(
        path = parentPath,
        displayName = parentPath.substringAfterLast('/').ifBlank { "保存先" },
        isSaf = first.isSaf,
        safTreeUri = first.safTreeUri,
        safDocumentId = null,
      )
    }
    return state.currentFolderNode
  }

  fun openExtractDialog(
    archiveItem: StorageItem,
    targetEntry: ZipArchiveEntryItem? = null,
    initialPassword: String? = null,
    knownEncrypted: Boolean = false,
  ) {
    if (archiveItem.isDirectory) return
    _uiState.update {
      it.copy(
        contextMenuFile = null,
        extractTarget = archiveItem to targetEntry,
        extractNeedsPassword = knownEncrypted || targetEntry?.isEncrypted == true,
        extractPasswordError = null,
        extractInitialPassword = initialPassword,
      )
    }
  }

  fun dismissExtractDialog() {
    if (_uiState.value.isExtracting) return
    _uiState.update {
      it.copy(
        extractTarget = null,
        extractNeedsPassword = false,
        extractPasswordError = null,
        extractInitialPassword = null,
      )
    }
  }

  fun confirmExtractZip(
    createSubfolder: Boolean,
    customFolderName: String,
    password: String? = null,
  ) {
    val state = _uiState.value
    val (archiveItem, targetEntry) = state.extractTarget ?: return
    if (state.isExtracting) return
    val effectivePassword =
      password?.takeIf { it.isNotEmpty() }
        ?: state.extractInitialPassword?.takeIf { it.isNotEmpty() }

    viewModelScope.launch {
      _uiState.update { it.copy(isExtracting = true, extractPasswordError = null) }
      repository
        .extractZipArchive(
          archiveItem = archiveItem,
          targetEntry = targetEntry,
          createSubfolder = createSubfolder,
          customFolderName = if (createSubfolder) customFolderName else null,
          password = effectivePassword,
        )
        .onSuccess { (count, destName) ->
          _uiState.update {
            it.copy(
              isExtracting = false,
              extractTarget = null,
              extractNeedsPassword = false,
              extractPasswordError = null,
              extractInitialPassword = null,
            )
          }
          refreshCurrentListing()
          activityRepository.logActivity(
            actionType = ActivityActionType.EXTRACT_ARCHIVE,
            title = archiveItem.displayName,
            detail = "$count 件を「$destName」へ解凍",
          )
          _events.emit(LocusEvent.ShowSnackbar("$count 件を「$destName」へ解凍しました"))
        }
        .onFailure { err ->
          when (err) {
            is com.example.data.ZipPasswordRequiredException -> {
              _uiState.update {
                it.copy(
                  isExtracting = false,
                  extractNeedsPassword = true,
                  extractPasswordError = null,
                )
              }
            }
            is com.example.data.WrongZipPasswordException -> {
              _uiState.update {
                it.copy(
                  isExtracting = false,
                  extractNeedsPassword = true,
                  extractPasswordError = err.localizedMessage ?: "パスワードが正しくありません",
                  extractInitialPassword = null,
                )
              }
            }
            else -> {
              _uiState.update { it.copy(isExtracting = false) }
              _events.emit(
                LocusEvent.ShowSnackbar(
                  "解凍に失敗しました: ${err.localizedMessage ?: "展開エラー"}",
                  isError = true,
                ),
              )
            }
          }
        }
    }
  }

  fun addFilesToActiveZip(uris: List<Uri>, targetZipDir: String, charsetName: String) {
    if (uris.isEmpty()) return
    mutateActiveZip(detailLabel = "${uris.size} 件を追加") { archiveItem ->
      repository.addUrisToZip(archiveItem, uris, targetZipDir, charsetName)
    }
  }

  fun createFolderInActiveZip(parentZipDir: String, folderName: String, charsetName: String) {
    mutateActiveZip(detailLabel = "フォルダ「$folderName」を作成") { archiveItem ->
      repository.createZipFolder(archiveItem, parentZipDir, folderName, charsetName)
    }
  }

  fun renameEntryInActiveZip(
    entry: ZipArchiveEntryItem,
    newName: String,
    charsetName: String,
  ) {
    mutateActiveZip(detailLabel = "「${entry.name}」を「$newName」へ変更") { archiveItem ->
      repository.renameZipEntry(archiveItem, entry, newName, charsetName)
    }
  }

  fun deleteEntryFromActiveZip(entry: ZipArchiveEntryItem, charsetName: String) {
    mutateActiveZip(detailLabel = "「${entry.name}」を削除") { archiveItem ->
      repository.deleteZipEntry(archiveItem, entry, charsetName)
    }
  }

  private fun mutateActiveZip(
    detailLabel: String,
    action: suspend (StorageItem) -> Result<StorageItem>,
  ) {
    val activeZip = _uiState.value.activeViewer as? ActiveViewerState.ZipViewer ?: return
    if (_uiState.value.isMutatingZip) return
    val archiveItem = activeZip.primaryItem

    viewModelScope.launch {
      _uiState.update { it.copy(isMutatingZip = true) }
      action(archiveItem)
        .onSuccess { updatedItem ->
          _uiState.update { state ->
            val current = state.activeViewer as? ActiveViewerState.ZipViewer
            val updatedViewer =
              if (current != null && current.primaryItem.path == archiveItem.path) {
                current.copy(primaryItem = updatedItem)
              } else {
                state.activeViewer
              }
            state.copy(
              activeViewer = updatedViewer,
              isMutatingZip = false,
              zipReloadCounter = state.zipReloadCounter + 1,
            )
          }
          refreshCurrentListing()
          activityRepository.logActivity(
            actionType = ActivityActionType.COMPRESS_ARCHIVE,
            title = updatedItem.displayName,
            detail = detailLabel,
          )
          _events.emit(LocusEvent.ShowSnackbar("アーカイブを更新しました"))
        }
        .onFailure { err ->
          _uiState.update { it.copy(isMutatingZip = false) }
          _events.emit(
            LocusEvent.ShowSnackbar(
              "アーカイブの更新に失敗しました: ${err.localizedMessage ?: "編集エラー"}",
              isError = true,
            ),
          )
        }
    }
  }

  // --- File Format Conversion (Stage 1 & 2) ---

  fun openConvertDialog(items: List<StorageItem>) {
    val fileTargets = items.filter { !it.isDirectory }
    if (fileTargets.isEmpty()) return
    _uiState.update {
      it.copy(
        contextMenuFile = null,
        convertDialogTargets = fileTargets,
      )
    }
  }

  fun dismissConvertDialog() {
    if (_uiState.value.isConverting) return
    _uiState.update { it.copy(convertDialogTargets = null) }
  }

  suspend fun loadPickerDirectory(directoryPath: String): Result<List<StorageItem>> =
    repository.listChildren(directoryPath).map { items ->
      val settings = _uiState.value.appSettings
      val visible = FileFormatUtils.filterHiddenFolders(items, settings.showHiddenFolders)
      FileFormatUtils.sortStorageItems(visible, settings.sortBy, settings.sortOrder)
    }

  suspend fun loadPickerCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
    repository.scanCategoryFiles(category).map { items ->
      val settings = _uiState.value.appSettings
      val visible = FileFormatUtils.filterHiddenFolders(items, settings.showHiddenFolders)
      FileFormatUtils.sortStorageItems(visible, settings.sortBy, settings.sortOrder)
    }

  suspend fun searchPickerAllStorage(query: String): Result<List<StorageItem>> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return Result.success(emptyList())
    val storageResult = repository.searchAllStorage(trimmed)
    val settings = _uiState.value.appSettings
    val baseList = storageResult.getOrNull().orEmpty()
    val combined =
      if (!repository.hasAllFilesAccess()) {
        val mediaMatches =
          listOf(
            ManagementCategory.IMAGES,
            ManagementCategory.DOCUMENTS,
            ManagementCategory.AUDIO,
            ManagementCategory.VIDEOS,
          ).flatMap { cat ->
            repository.scanCategoryFiles(cat).getOrNull().orEmpty()
          }.filter { item ->
            !item.isDirectory && FileFormatUtils.matchesSearchQuery(item, trimmed)
          }
        (baseList + mediaMatches).distinctBy { it.path }
      } else {
        baseList
      }
    if (storageResult.isFailure && combined.isEmpty()) {
      return storageResult
    }
    val visible = FileFormatUtils.filterHiddenFolders(combined, settings.showHiddenFolders)
    return Result.success(
      FileFormatUtils.sortStorageItems(visible, settings.sortBy, settings.sortOrder),
    )
  }

  fun selectConvertWorkspaceItems(items: List<StorageItem>, replaceExisting: Boolean = true) {
    val fileTargets = items.filter { !it.isDirectory }
    if (fileTargets.isEmpty()) return
    _uiState.update { state ->
      val updated =
        if (replaceExisting) {
          fileTargets.distinctBy { it.path }
        } else {
          (state.convertWorkspaceTargets + fileTargets).distinctBy { it.path }
        }
      state.copy(
        convertWorkspaceTargets = updated,
        lastConversionResult = if (replaceExisting) null else state.lastConversionResult,
      )
    }
  }

  fun addConvertWorkspaceUris(uris: List<Uri>, replaceExisting: Boolean = false) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val resolved = repository.resolveItemsFromUris(uris).filter { !it.isDirectory }
      if (resolved.isEmpty()) return@launch
      selectConvertWorkspaceItems(resolved, replaceExisting)
    }
  }

  fun clearConvertWorkspaceItems() {
    if (_uiState.value.isConverting) return
    _uiState.update { it.copy(convertWorkspaceTargets = emptyList()) }
  }

  fun removeConvertWorkspaceItem(item: StorageItem) {
    if (_uiState.value.isConverting) return
    _uiState.update { state ->
      state.copy(
        convertWorkspaceTargets = state.convertWorkspaceTargets.filterNot { it.path == item.path },
      )
    }
  }

  fun startConversion(
    items: List<StorageItem>,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    closeDialogOnSuccess: Boolean,
  ) {
    val fileTargets = items.filter { !it.isDirectory }
    if (fileTargets.isEmpty() || _uiState.value.isConverting) return
    conversionJob?.cancel()
    conversionJob =
      viewModelScope.launch {
        _uiState.update {
          it.copy(
            isConverting = true,
            conversionProgress =
              ConversionProgress(
                currentIndex = 1,
                totalCount = fileTargets.size,
                currentItemName = fileTargets.first().displayName,
                currentPercent = 0,
              ),
          )
        }
        try {
          val result =
            repository.convertFiles(
              items = fileTargets,
              targetFormat = targetFormat,
              options = options,
              onProgress = { progress ->
                _uiState.update { it.copy(conversionProgress = progress) }
              },
            )
          result
            .onSuccess { batchResult ->
              _uiState.update { state ->
                state.copy(
                  isConverting = false,
                  conversionProgress = null,
                  lastConversionResult = batchResult,
                  convertDialogTargets =
                    if (closeDialogOnSuccess) null else state.convertDialogTargets,
                  selectedItemPaths =
                    if (closeDialogOnSuccess) emptySet() else state.selectedItemPaths,
                )
              }
              refreshCurrentListing()
              val title =
                if (batchResult.succeededCount == 1) {
                  batchResult.createdItems.first().displayName
                } else {
                  "${batchResult.succeededCount} 件のファイルを変換"
                }
              activityRepository.logActivity(
                actionType = ActivityActionType.CONVERT_FILE,
                title = title,
                detail = "${targetFormat.shortLabel}形式へ変換（${batchResult.destinationFolderLabel}）",
              )
              val message =
                when {
                  batchResult.failedReasons.isNotEmpty() ->
                    "${batchResult.succeededCount} 件を${targetFormat.shortLabel}へ変換しました（${batchResult.failedReasons.size} 件失敗）"
                  batchResult.succeededCount == 1 ->
                    "「${batchResult.createdItems.first().displayName}」を${targetFormat.shortLabel}へ変換しました"
                  else ->
                    "${batchResult.succeededCount} 件を${targetFormat.shortLabel}へ変換しました"
                }
              _events.emit(LocusEvent.ShowSnackbar(message))
            }
            .onFailure { err ->
              _uiState.update { it.copy(isConverting = false, conversionProgress = null) }
              _events.emit(
                LocusEvent.ShowSnackbar(
                  "変換に失敗しました: ${err.localizedMessage ?: "変換エラー"}",
                  isError = true,
                ),
              )
            }
        } catch (_: CancellationException) {
          _uiState.update { it.copy(isConverting = false, conversionProgress = null) }
        }
      }
  }

  fun cancelConversion() {
    conversionJob?.cancel()
    conversionJob = null
    _uiState.update { it.copy(isConverting = false, conversionProgress = null) }
    viewModelScope.launch {
      _events.emit(LocusEvent.ShowSnackbar("変換をキャンセルしました"))
    }
  }

  fun openFileDetails(item: StorageItem) {
    if (item.isDirectory) return
    fileDetailsJob?.cancel()
    fileDetailsJob =
      viewModelScope.launch {
        _uiState.update { it.copy(isLoadingDetails = true, contextMenuFile = null) }
        repository
          .getFileDetails(item)
          .onSuccess { details ->
            _uiState.update { it.copy(selectedFileDetails = details, isLoadingDetails = false) }
          }
          .onFailure { error ->
            _uiState.update { it.copy(isLoadingDetails = false) }
            _events.emit(
              LocusEvent.ShowSnackbar(
                error.localizedMessage ?: "ファイル詳細の取得に失敗しました",
                isError = true,
              ),
            )
          }
      }
  }

  fun dismissFileDetails() {
    _uiState.update { it.copy(selectedFileDetails = null) }
  }

  fun showContextMenu(item: StorageItem) {
    _uiState.update { it.copy(contextMenuFile = item) }
  }

  fun dismissContextMenu() {
    _uiState.update { it.copy(contextMenuFile = null) }
  }

  // --- Rename ---

  fun openRenameDialog(item: StorageItem) {
    _uiState.update { it.copy(renameTarget = item, contextMenuFile = null) }
  }

  fun dismissRenameDialog() {
    _uiState.update { it.copy(renameTarget = null) }
  }

  fun confirmRename(newName: String) {
    val target = _uiState.value.renameTarget ?: return
    _uiState.update { it.copy(renameTarget = null, selectedItemPaths = emptySet()) }
    viewModelScope.launch {
      when (val result = repository.renameItem(target, newName)) {
        is RenameResult.Success -> {
          FileThumbnailLoader.invalidate(target.path)
          FileThumbnailLoader.invalidate(result.renamedItem.path)
          collectionRepository.updateRenamedItem(target.path, result.renamedItem)
          refreshCurrentListing()
          activityRepository.logActivity(
            actionType = ActivityActionType.RENAME,
            title = result.renamedItem.displayName,
            detail = "「${target.displayName}」から名前変更",
          )
          _events.emit(LocusEvent.ShowSnackbar("「${result.renamedItem.displayName}」に変更しました"))
        }
        is RenameResult.Failure -> {
          _events.emit(LocusEvent.ShowSnackbar(result.reason, isError = true))
        }
      }
    }
  }

  // --- Create New File / Folder ---

  fun openCreateDialog() {
    if (_uiState.value.currentFolderNode == null) return
    _uiState.update { it.copy(isCreateDialogOpen = true, contextMenuFile = null) }
  }

  fun dismissCreateDialog() {
    _uiState.update { it.copy(isCreateDialogOpen = false) }
  }

  fun createNewEntry(name: String, isDirectory: Boolean) {
    val currentFolder = _uiState.value.currentFolderNode ?: return
    _uiState.update { it.copy(isCreateDialogOpen = false) }
    viewModelScope.launch {
      when (val result = repository.createEntry(currentFolder, name, isDirectory)) {
        is CreateEntryResult.Success -> {
          refreshCurrentListing()
          activityRepository.logActivity(
            actionType =
              if (isDirectory) ActivityActionType.CREATE_FOLDER else ActivityActionType.CREATE_FILE,
            title = result.createdItem.displayName,
            detail = "${currentFolder.displayName} に新規作成",
          )
          _events.emit(LocusEvent.ShowSnackbar("「${result.createdItem.displayName}」を作成しました"))
        }
        is CreateEntryResult.Failure -> {
          _events.emit(LocusEvent.ShowSnackbar(result.reason, isError = true))
        }
      }
    }
  }

  // --- Trash Actions ---

  fun moveItemsToTrash(items: List<StorageItem>) {
    if (items.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(contextMenuFile = null, selectedItemPaths = emptySet()) }
      val result = repository.moveToTrash(items)
      if (result.succeededCount > 0) {
        markCachesDirty(filesChanged = true, trashChanged = true)
        items.forEach { FileThumbnailLoader.invalidate(it.path) }
        refreshCurrentListing()
        if (_uiState.value.isStorageAnalysisOpen) {
          refreshStorageAnalysis(forceRefresh = false)
        }
        if (_uiState.value.isCollectionsOpen) {
          _uiState.value.activeCollectionId?.let { openCollectionDetail(it) }
        }
        activityRepository.logActivity(
          actionType = ActivityActionType.MOVE_TO_TRASH,
          title =
            if (result.succeededCount == 1) items.first().displayName
            else "${result.succeededCount} 件の項目",
          detail = "ゴミ箱へ移動",
        )
      }

      val msg =
        when {
          result.failedReasons.isEmpty() ->
            if (result.succeededCount == 1) {
              "「${items.first().displayName}」をゴミ箱へ移動しました"
            } else {
              "${result.succeededCount} 件の項目をゴミ箱へ移動しました"
            }
          result.succeededCount > 0 ->
            "${result.succeededCount} 件をゴミ箱へ移動しました（${result.failedReasons.size} 件失敗）"
          else ->
            "ゴミ箱への移動に失敗しました: ${result.failedReasons.firstOrNull().orEmpty()}"
        }
      _events.emit(LocusEvent.ShowSnackbar(msg, isError = result.succeededCount == 0))
    }
  }

  fun deleteImageFromViewer(item: StorageItem) {
    viewModelScope.launch {
      val result = repository.moveToTrash(listOf(item))
      if (result.succeededCount > 0) {
        _uiState.update { state ->
          val currentViewer = state.activeViewer as? ActiveViewerState.ImageViewer
          val updatedViewer =
            if (currentViewer != null) {
              val oldIndex = currentViewer.items.indexOfFirst { it.path == item.path }
              val remaining = currentViewer.items.filterNot { it.path == item.path }
              if (remaining.isEmpty()) {
                null
              } else {
                val nextIndex =
                  if (oldIndex >= 0) {
                    oldIndex.coerceAtMost(remaining.lastIndex)
                  } else {
                    currentViewer.initialIndex.coerceAtMost(remaining.lastIndex)
                  }
                ActiveViewerState.ImageViewer(remaining, nextIndex)
              }
            } else {
              state.activeViewer
            }
          state.copy(
            activeViewer = updatedViewer,
            selectedFileDetails =
              if (state.selectedFileDetails?.item?.path == item.path) null else state.selectedFileDetails,
          )
        }
        markCachesDirty(filesChanged = true, trashChanged = true)
        FileThumbnailLoader.invalidate(item.path)
        refreshCurrentListing()
        if (_uiState.value.isStorageAnalysisOpen) {
          refreshStorageAnalysis(forceRefresh = false)
        }
        if (_uiState.value.isCollectionsOpen) {
          _uiState.value.activeCollectionId?.let { openCollectionDetail(it) }
        }
        activityRepository.logActivity(
          actionType = ActivityActionType.MOVE_TO_TRASH,
          title = item.displayName,
          detail = "ビューアーからゴミ箱へ移動",
        )
        _events.emit(LocusEvent.ShowSnackbar("「${item.displayName}」をゴミ箱へ移動しました"))
      } else {
        _events.emit(
          LocusEvent.ShowSnackbar(
            "ゴミ箱への移動に失敗しました: ${result.failedReasons.firstOrNull().orEmpty()}",
            isError = true,
          ),
        )
      }
    }
  }

  fun loadTrashItems(forceRefresh: Boolean = true) {
    if (!forceRefresh && hasLoadedTrashItems && !trashItemsDirty) {
      return
    }
    if (forceRefresh) {
      markCachesDirty(trashChanged = true)
    }
    trashLoadJob?.cancel()
    trashLoadJob =
      viewModelScope.launch {
        _uiState.update { it.copy(isLoadingTrash = true, categoryErrorMessage = null) }
        repository
          .listTrashItems()
          .onSuccess { entries ->
            hasLoadedTrashItems = true
            trashItemsDirty = false
            _uiState.update { state ->
              val sorted =
                FileFormatUtils.sortTrashedEntries(
                  entries,
                  state.appSettings.sortBy,
                  state.appSettings.sortOrder,
                )
              state.copy(
                trashItems = sorted,
                selectedTrashIds = state.selectedTrashIds.intersect(sorted.map { e -> e.id }.toSet()),
                isLoadingTrash = false,
              )
            }
          }
          .onFailure { err ->
            _uiState.update {
              it.copy(
                isLoadingTrash = false,
                categoryErrorMessage = err.localizedMessage ?: "ゴミ箱の読み込みに失敗しました",
              )
            }
          }
      }
  }

  fun toggleTrashSelection(entry: TrashedEntry) {
    _uiState.update { state ->
      val updated =
        if (entry.id in state.selectedTrashIds) {
          state.selectedTrashIds - entry.id
        } else {
          state.selectedTrashIds + entry.id
        }
      state.copy(selectedTrashIds = updated)
    }
  }

  fun enterTrashSelection(entry: TrashedEntry) {
    _uiState.update { it.copy(selectedTrashIds = setOf(entry.id)) }
  }

  fun toggleSelectAllTrash() {
    _uiState.update { state ->
      val allIds = state.trashItems.map { it.id }.toSet()
      val allSelected = allIds.isNotEmpty() && allIds == state.selectedTrashIds
      state.copy(selectedTrashIds = if (allSelected) emptySet() else allIds)
    }
  }

  fun clearTrashSelection() {
    _uiState.update { it.copy(selectedTrashIds = emptySet()) }
  }

  fun restoreTrashEntries(entries: List<TrashedEntry>) {
    if (entries.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(selectedTrashIds = emptySet()) }
      val result = repository.restoreTrashItems(entries)
      if (result.succeededCount > 0) {
        markCachesDirty(filesChanged = true, trashChanged = true)
        loadTrashItems(forceRefresh = false)
        if (_uiState.value.selectedTab == MainTab.MAIN_STORAGE && _uiState.value.activeRoot != null) {
          retryCurrentFolder()
        }
        entries.forEach { FileThumbnailLoader.invalidate(it.originalPath) }
        if (_uiState.value.isStorageAnalysisOpen) {
          refreshStorageAnalysis(forceRefresh = false)
        }
        activityRepository.logActivity(
          actionType = ActivityActionType.RESTORE_FROM_TRASH,
          title =
            if (result.succeededCount == 1) entries.first().originalName
            else "${result.succeededCount} 件の項目",
          detail = "ゴミ箱から元の場所へ復元",
        )
      }

      val msg =
        when {
          result.failedReasons.isEmpty() ->
            if (result.succeededCount == 1) {
              "「${entries.first().originalName}」を元の場所へ復元しました"
            } else {
              "${result.succeededCount} 件の項目を復元しました"
            }
          result.succeededCount > 0 ->
            "${result.succeededCount} 件を復元しました（${result.failedReasons.size} 件失敗）"
          else ->
            "復元に失敗しました: ${result.failedReasons.firstOrNull().orEmpty()}"
        }
      _events.emit(LocusEvent.ShowSnackbar(msg, isError = result.succeededCount == 0))
    }
  }

  fun requestPermanentDelete(entries: List<TrashedEntry>) {
    if (entries.isEmpty()) return
    _uiState.update { it.copy(pendingPermanentDelete = entries) }
  }

  fun dismissPermanentDeleteDialog() {
    _uiState.update { it.copy(pendingPermanentDelete = null) }
  }

  fun confirmPermanentDelete() {
    val entries = _uiState.value.pendingPermanentDelete ?: return
    _uiState.update { it.copy(pendingPermanentDelete = null, selectedTrashIds = emptySet()) }
    viewModelScope.launch {
      val result = repository.permanentlyDeleteTrashItems(entries)
      if (result.succeededCount > 0) {
        markCachesDirty(trashChanged = true)
        loadTrashItems(forceRefresh = false)
        if (_uiState.value.isStorageAnalysisOpen) {
          refreshStorageAnalysis(forceRefresh = false)
        }
        activityRepository.logActivity(
          actionType = ActivityActionType.DELETE_PERMANENTLY,
          title =
            if (result.succeededCount == 1) entries.first().originalName
            else "${result.succeededCount} 件の項目",
          detail = "ゴミ箱から完全に削除",
        )
      }

      val msg =
        when {
          result.failedReasons.isEmpty() ->
            if (result.succeededCount == 1) {
              "「${entries.first().originalName}」を完全に削除しました"
            } else {
              "${result.succeededCount} 件の項目を完全に削除しました"
            }
          result.succeededCount > 0 ->
            "${result.succeededCount} 件を完全削除しました（${result.failedReasons.size} 件失敗）"
          else ->
            "完全削除に失敗しました: ${result.failedReasons.firstOrNull().orEmpty()}"
        }
      _events.emit(LocusEvent.ShowSnackbar(msg, isError = result.succeededCount == 0))
    }
  }

  // --- File Management Categories & Installed Apps ---

  fun loadCategorySummary(forceRefresh: Boolean = true) {
    val includeSystem = _uiState.value.appSettings.showSystemApps
    val showHidden = _uiState.value.appSettings.showHiddenFolders
    if (!forceRefresh &&
      hasLoadedCategorySummary &&
      !categorySummaryDirty &&
      categorySummaryShowSystemKey == includeSystem &&
      categorySummaryShowHiddenKey == showHidden
    ) {
      return
    }
    if (forceRefresh) {
      markCachesDirty(filesChanged = true, trashChanged = true, appsChanged = true)
    }
    categorySummaryJob?.cancel()
    categorySummaryJob =
      viewModelScope.launch {
        _uiState.update { it.copy(isLoadingCategorySummary = true) }
        repository
          .scanCategorySummary(includeSystem, showHidden)
          .onSuccess { counts ->
            hasLoadedCategorySummary = true
            categorySummaryDirty = false
            categorySummaryShowSystemKey = includeSystem
            categorySummaryShowHiddenKey = showHidden
            _uiState.update { it.copy(categoryCounts = counts, isLoadingCategorySummary = false) }
          }
          .onFailure {
            _uiState.update { it.copy(isLoadingCategorySummary = false) }
          }
      }
  }

  fun refreshActiveCategory() {
    when (val category = _uiState.value.selectedCategory) {
      null -> loadCategorySummary(forceRefresh = true)
      ManagementCategory.TRASH -> loadTrashItems(forceRefresh = true)
      ManagementCategory.APPS -> loadInstalledApps(forceRefresh = true)
      else -> loadCategoryFiles(category, forceRefresh = true)
    }
  }

  fun openCategory(category: ManagementCategory) {
    _uiState.update {
      it.copy(
        selectedCategory = category,
        selectedCategoryFolderPath = null,
        categoryFolderGroups = emptyList(),
        categoryItems = emptyList(),
        filteredCategoryItems = emptyList(),
        categorySearchQuery = "",
        selectedItemPaths = emptySet(),
        selectedTrashIds = emptySet(),
        categoryErrorMessage = null,
        selectedAppDetails = null,
      )
    }
    when (category) {
      ManagementCategory.TRASH -> loadTrashItems(forceRefresh = false)
      ManagementCategory.APPS -> loadInstalledApps(forceRefresh = false)
      else -> loadCategoryFiles(category, forceRefresh = false)
    }
  }

  fun closeCategory() {
    _uiState.update {
      it.copy(
        selectedCategory = null,
        selectedCategoryFolderPath = null,
        categoryFolderGroups = emptyList(),
        categoryItems = emptyList(),
        filteredCategoryItems = emptyList(),
        installedApps = emptyList(),
        filteredInstalledApps = emptyList(),
        selectedAppDetails = null,
        categorySearchQuery = "",
        selectedItemPaths = emptySet(),
        selectedTrashIds = emptySet(),
        categoryErrorMessage = null,
      )
    }
    loadCategorySummary(forceRefresh = false)
  }

  fun openCategoryFolder(folderPath: String) {
    _uiState.update { state ->
      val (resolvedFolder, groups, filtered) =
        applyCategoryState(
          category = state.selectedCategory,
          items = state.categoryItems,
          selectedFolderPath = folderPath,
          query = state.categorySearchQuery,
          sortBy = state.appSettings.sortBy,
          sortOrder = state.appSettings.sortOrder,
          showHiddenFolders = state.appSettings.showHiddenFolders,
        )
      state.copy(
        selectedCategoryFolderPath = resolvedFolder,
        categoryFolderGroups = groups,
        filteredCategoryItems = filtered,
        selectedItemPaths = emptySet(),
        contextMenuFile = null,
      )
    }
  }

  fun closeCategoryFolder() {
    _uiState.update { state ->
      val (resolvedFolder, groups, filtered) =
        applyCategoryState(
          category = state.selectedCategory,
          items = state.categoryItems,
          selectedFolderPath = null,
          query = state.categorySearchQuery,
          sortBy = state.appSettings.sortBy,
          sortOrder = state.appSettings.sortOrder,
          showHiddenFolders = state.appSettings.showHiddenFolders,
        )
      state.copy(
        selectedCategoryFolderPath = resolvedFolder,
        categoryFolderGroups = groups,
        filteredCategoryItems = filtered,
        selectedItemPaths = emptySet(),
        contextMenuFile = null,
      )
    }
  }

  fun onCategorySearchQueryChange(query: String) {
    _uiState.update { state ->
      if (state.selectedCategory == ManagementCategory.APPS) {
        state.copy(
          categorySearchQuery = query,
          filteredInstalledApps =
            filterInstalledApps(
              state.installedApps,
              query,
              state.appSettings.sortBy,
              state.appSettings.sortOrder,
            ),
        )
      } else {
        val (resolvedFolder, groups, filtered) =
          applyCategoryState(
            category = state.selectedCategory,
            items = state.categoryItems,
            selectedFolderPath = state.selectedCategoryFolderPath,
            query = query,
            sortBy = state.appSettings.sortBy,
            sortOrder = state.appSettings.sortOrder,
            showHiddenFolders = state.appSettings.showHiddenFolders,
          )
        state.copy(
          categorySearchQuery = query,
          selectedCategoryFolderPath = resolvedFolder,
          categoryFolderGroups = groups,
          filteredCategoryItems = filtered,
        )
      }
    }
  }

  fun loadInstalledApps(
    includeSystemOverride: Boolean? = null,
    forceRefresh: Boolean = true,
  ) {
    val includeSystem = includeSystemOverride ?: _uiState.value.appSettings.showSystemApps
    if (!forceRefresh && !installedAppsDirty) {
      cachedInstalledAppsByKey[includeSystem]?.let { cached ->
        _uiState.update { state ->
          state.copy(
            installedApps = cached,
            filteredInstalledApps =
              filterInstalledApps(
                cached,
                state.categorySearchQuery,
                state.appSettings.sortBy,
                state.appSettings.sortOrder,
              ),
            isLoadingInstalledApps = false,
            categoryErrorMessage = null,
          )
        }
        return
      }
    }
    if (forceRefresh) {
      markCachesDirty(appsChanged = true)
    }
    installedAppsJob?.cancel()
    installedAppsJob =
      viewModelScope.launch {
        _uiState.update { it.copy(isLoadingInstalledApps = true, categoryErrorMessage = null) }
        repository
          .listInstalledApps(includeSystem)
          .onSuccess { apps ->
            installedAppsDirty = false
            cachedInstalledAppsByKey[includeSystem] = apps
            _uiState.update { state ->
              state.copy(
                installedApps = apps,
                filteredInstalledApps =
                  filterInstalledApps(
                    apps,
                    state.categorySearchQuery,
                    state.appSettings.sortBy,
                    state.appSettings.sortOrder,
                  ),
                isLoadingInstalledApps = false,
              )
            }
          }
          .onFailure { err ->
            _uiState.update {
              it.copy(
                isLoadingInstalledApps = false,
                categoryErrorMessage = err.localizedMessage ?: "アプリ一覧を取得できませんでした",
              )
            }
          }
      }
  }

  fun launchInstalledApp(app: InstalledAppInfo) {
    if (app.hasLaunchIntent) {
      viewModelScope.launch { _events.emit(LocusEvent.LaunchApp(app.packageName)) }
    } else {
      openInstalledAppDetails(app)
    }
  }

  fun openInstalledAppSystemSettings(app: InstalledAppInfo) {
    viewModelScope.launch { _events.emit(LocusEvent.OpenAppSystemSettings(app.packageName)) }
  }

  fun openInstalledAppDetails(app: InstalledAppInfo) {
    _uiState.update { it.copy(selectedAppDetails = app) }
  }

  fun dismissInstalledAppDetails() {
    _uiState.update { it.copy(selectedAppDetails = null) }
  }

  private fun loadCategoryFiles(
    category: ManagementCategory,
    forceRefresh: Boolean = true,
  ) {
    if (!forceRefresh && !categoryItemsDirty) {
      cachedCategoryItemsByKey[category]?.let { cached ->
        _uiState.update { state ->
          if (state.selectedCategory != category) return@update state
          val (resolvedFolder, groups, filtered) =
            applyCategoryState(
              category = category,
              items = cached,
              selectedFolderPath = state.selectedCategoryFolderPath,
              query = state.categorySearchQuery,
              sortBy = state.appSettings.sortBy,
              sortOrder = state.appSettings.sortOrder,
              showHiddenFolders = state.appSettings.showHiddenFolders,
            )
          state.copy(
            categoryItems = cached,
            selectedCategoryFolderPath = resolvedFolder,
            categoryFolderGroups = groups,
            filteredCategoryItems = filtered,
            isLoadingCategoryItems = false,
            categoryErrorMessage = null,
          )
        }
        return
      }
    }
    if (forceRefresh) {
      markCachesDirty(filesChanged = true)
    }
    categoryItemsJob?.cancel()
    categoryItemsJob =
      viewModelScope.launch {
        _uiState.update { it.copy(isLoadingCategoryItems = true, categoryErrorMessage = null) }
        repository
          .scanCategoryFiles(category)
          .onSuccess { items ->
            categoryItemsDirty = false
            cachedCategoryItemsByKey[category] = items
            _uiState.update { state ->
              if (state.selectedCategory != category) return@update state
              val (resolvedFolder, groups, filtered) =
                applyCategoryState(
                  category = category,
                  items = items,
                  selectedFolderPath = state.selectedCategoryFolderPath,
                  query = state.categorySearchQuery,
                  sortBy = state.appSettings.sortBy,
                  sortOrder = state.appSettings.sortOrder,
                  showHiddenFolders = state.appSettings.showHiddenFolders,
                )
              state.copy(
                categoryItems = items,
                selectedCategoryFolderPath = resolvedFolder,
                categoryFolderGroups = groups,
                filteredCategoryItems = filtered,
                isLoadingCategoryItems = false,
              )
            }
          }
          .onFailure { err ->
            _uiState.update { state ->
              if (state.selectedCategory != category) return@update state
              state.copy(
                isLoadingCategoryItems = false,
                categoryErrorMessage = err.localizedMessage ?: "カテゴリの読み込みに失敗しました",
              )
            }
          }
      }
  }

  private fun applyCategoryState(
    category: ManagementCategory?,
    items: List<StorageItem>,
    selectedFolderPath: String?,
    query: String,
    sortBy: SortBy,
    sortOrder: SortOrder,
    showHiddenFolders: Boolean,
  ): Triple<String?, List<CategoryFolderGroup>, List<StorageItem>> {
    if (category == null) {
      return Triple(null, emptyList(), emptyList())
    }
    val visibleItems = FileFormatUtils.filterHiddenFolders(items, showHiddenFolders)
    if (!category.isFolderGrouped) {
      return Triple(
        null,
        emptyList(),
        filterItems(visibleItems, query, sortBy, sortOrder, showHiddenFolders = true),
      )
    }
    val groups = FileFormatUtils.groupItemsByFolder(visibleItems, sortBy, sortOrder)
    val resolvedFolder =
      if (selectedFolderPath != null && groups.any { it.folderPath == selectedFolderPath }) {
        selectedFolderPath
      } else {
        null
      }
    val scopedItems =
      if (resolvedFolder != null) {
        visibleItems.filter { it.parentPath == resolvedFolder }
      } else {
        visibleItems
      }
    return Triple(
      resolvedFolder,
      groups,
      filterItems(scopedItems, query, sortBy, sortOrder, showHiddenFolders = true),
    )
  }

  // --- Transfer Picker & Execution (Move / Copy, Cross-Storage) ---

  fun startMoveFlow(item: StorageItem) {
    startTransferFlow(listOf(item), TransferMode.MOVE)
  }

  fun startCopyFlow(item: StorageItem) {
    startTransferFlow(listOf(item), TransferMode.COPY)
  }

  fun startTransferFlow(items: List<StorageItem>, mode: TransferMode) {
    if (items.isEmpty()) return
    val state = _uiState.value
    val root = state.activeRoot ?: state.storageRoots.firstOrNull() ?: return

    val initialBreadcrumbs: List<BreadcrumbNode>
    val initialFolderPath: String
    val sourceFolderName: String

    if (state.selectedTab == MainTab.MAIN_STORAGE && state.breadcrumbs.isNotEmpty()) {
      initialBreadcrumbs = state.breadcrumbs
      initialFolderPath = state.breadcrumbs.last().path
      sourceFolderName = state.breadcrumbs.last().displayName
    } else {
      initialBreadcrumbs =
        listOf(
          BreadcrumbNode(
            path = root.path,
            displayName = root.displayName,
            isSaf = root.isSaf,
            safTreeUri = root.treeUriString,
            safDocumentId = root.rootDocumentId,
          ),
        )
      initialFolderPath = root.path
      sourceFolderName =
        FileFormatUtils.formatLocationHint(items.first().parentPath, roots = state.storageRoots)
          ?: root.displayName
    }

    val initialPickerState =
      MovePickerUiState(
        mode = mode,
        sourceFiles = items,
        sourceFolderName = sourceFolderName,
        pickerRoot = root,
        pickerBreadcrumbs = initialBreadcrumbs,
        isLoadingFolders = true,
      )
    _uiState.update {
      it.copy(
        selectedFileDetails = null,
        contextMenuFile = null,
        movePickerState = initialPickerState,
      )
    }
    loadPickerFolders(initialFolderPath)
  }

  fun dismissMoveFlow() {
    val current = _uiState.value.movePickerState
    if (current?.isMoving == true) return
    _uiState.update { it.copy(movePickerState = null) }
  }

  fun openPickerFolder(folder: StorageItem) {
    if (!folder.isDirectory) return
    val picker = _uiState.value.movePickerState ?: return
    val nextNode =
      BreadcrumbNode(
        path = folder.path,
        displayName = folder.displayName,
        isSaf = folder.isSaf,
        safTreeUri = folder.safTreeUri,
        safDocumentId = folder.safDocumentId,
      )
    _uiState.update {
      it.copy(
        movePickerState =
          picker.copy(
            pickerBreadcrumbs = picker.pickerBreadcrumbs + nextNode,
            showConfirmStep = false,
            pickerError = null,
          ),
      )
    }
    loadPickerFolders(folder.path)
  }

  fun navigatePickerBreadcrumb(index: Int) {
    val picker = _uiState.value.movePickerState ?: return
    if (index !in picker.pickerBreadcrumbs.indices || index == picker.pickerBreadcrumbs.lastIndex) {
      return
    }
    val updated = picker.pickerBreadcrumbs.subList(0, index + 1)
    _uiState.update {
      it.copy(
        movePickerState =
          picker.copy(
            pickerBreadcrumbs = updated,
            showConfirmStep = false,
            pickerError = null,
          ),
      )
    }
    loadPickerFolders(updated.last().path)
  }

  fun switchPickerRoot(root: StorageRoot) {
    val picker = _uiState.value.movePickerState ?: return
    val rootNode =
      BreadcrumbNode(
        path = root.path,
        displayName = root.displayName,
        isSaf = root.isSaf,
        safTreeUri = root.treeUriString,
        safDocumentId = root.rootDocumentId,
      )
    _uiState.update {
      it.copy(
        movePickerState =
          picker.copy(
            pickerRoot = root,
            pickerBreadcrumbs = listOf(rootNode),
            showConfirmStep = false,
            pickerError = null,
          ),
      )
    }
    loadPickerFolders(root.path)
  }

  fun requestMoveConfirmation() {
    val picker = _uiState.value.movePickerState ?: return
    if (picker.isInvalidTarget) return
    _uiState.update { it.copy(movePickerState = picker.copy(showConfirmStep = true)) }
  }

  fun backFromMoveConfirmation() {
    val picker = _uiState.value.movePickerState ?: return
    _uiState.update { it.copy(movePickerState = picker.copy(showConfirmStep = false)) }
  }

  fun dismissConflictDialog() {
    val picker = _uiState.value.movePickerState ?: return
    _uiState.update { it.copy(movePickerState = picker.copy(conflictState = null)) }
  }

  fun executeMove(resolution: MoveConflictResolution = MoveConflictResolution.ASK) {
    val picker = _uiState.value.movePickerState ?: return
    if (picker.isMoving) return

    viewModelScope.launch {
      _uiState.update { state ->
        state.copy(
          movePickerState =
            state.movePickerState?.copy(
              isMoving = true,
              moveProgress = 0f,
              conflictState = null,
            ),
        )
      }

      val targetNode = picker.currentTargetNode
      val totalCount = picker.sourceFiles.size
      val actionWord = if (picker.mode == TransferMode.COPY) "コピー" else "移動"
      var index = picker.currentQueueIndex
      var succeeded = picker.succeededCount
      val failures = picker.failedReasons.toMutableList()
      var lastSuccessFileName = ""

      while (index < totalCount) {
        val currentItem = picker.sourceFiles[index]
        val currentResolution =
          if (index == picker.currentQueueIndex) resolution else MoveConflictResolution.ASK

        val result =
          repository.transferFile(
            item = currentItem,
            targetNode = targetNode,
            mode = picker.mode,
            resolution = currentResolution,
            onProgress = { itemProgress ->
              val overall =
                if (totalCount == 1) {
                  itemProgress
                } else {
                  val base = index.toFloat() / totalCount.toFloat()
                  val slice = (itemProgress ?: 0.5f) / totalCount.toFloat()
                  (base + slice).coerceIn(0f, 0.99f)
                }
              _uiState.update { state ->
                state.copy(
                  movePickerState = state.movePickerState?.copy(moveProgress = overall),
                )
              }
            },
          )

        when (result) {
          is MoveResult.Success -> {
            succeeded++
            lastSuccessFileName = result.movedFileName
            val destPath =
              if (!targetNode.isSaf) {
                File(targetNode.path, result.movedFileName).path
              } else {
                null
              }
            if (picker.mode == TransferMode.MOVE) {
              FileThumbnailLoader.invalidate(currentItem.path)
              if (destPath != null) {
                FileThumbnailLoader.invalidate(destPath)
                val movedCandidate =
                  currentItem.copy(
                    path = destPath,
                    parentPath = targetNode.path,
                    displayName = result.movedFileName,
                    extension =
                      FileFormatUtils.extractExtension(result.movedFileName, currentItem.isDirectory),
                    isSaf = false,
                    safTreeUri = null,
                    safDocumentId = null,
                  )
                val updatedMovedItem =
                  repository.refreshExistingItem(movedCandidate) ?: movedCandidate
                collectionRepository.updateRenamedItem(currentItem.path, updatedMovedItem)
              }
            } else if (destPath != null) {
              FileThumbnailLoader.invalidate(destPath)
            }
            index++
          }
          is MoveResult.Conflict -> {
            _uiState.update { state ->
              state.copy(
                movePickerState =
                  state.movePickerState?.copy(
                    isMoving = false,
                    moveProgress = null,
                    currentQueueIndex = index,
                    succeededCount = succeeded,
                    failedReasons = failures,
                    conflictState =
                      MoveConflictState(
                        existingFileName = result.existingFileName,
                        suggestedRename = result.suggestedRename,
                      ),
                  ),
              )
            }
            return@launch
          }
          is MoveResult.Failure -> {
            failures.add("${currentItem.displayName}: ${result.reason}")
            index++
          }
        }
      }

      _uiState.update {
        it.copy(
          movePickerState = null,
          selectedItemPaths = emptySet(),
        )
      }

      if (succeeded > 0) {
        markCachesDirty(filesChanged = true)
        refreshCurrentListing()
        if (picker.mode == TransferMode.MOVE && _uiState.value.isStorageAnalysisOpen) {
          refreshStorageAnalysis(forceRefresh = false)
        }
        if (_uiState.value.isCollectionsOpen) {
          _uiState.value.activeCollectionId?.let { openCollectionDetail(it) }
        }
        val actionType =
          if (picker.mode == TransferMode.COPY) ActivityActionType.COPY else ActivityActionType.MOVE
        val title =
          if (totalCount == 1 && lastSuccessFileName.isNotBlank()) lastSuccessFileName
          else "$succeeded 件の項目"
        activityRepository.logActivity(
          actionType = actionType,
          title = title,
          detail = "「${targetNode.displayName}」へ${actionWord}",
        )
      }

      val message =
        when {
          failures.isEmpty() && totalCount == 1 ->
            "「$lastSuccessFileName」を「${targetNode.displayName}」へ${actionWord}しました"
          failures.isEmpty() ->
            "$succeeded 件の項目を「${targetNode.displayName}」へ${actionWord}しました"
          succeeded > 0 ->
            "$succeeded 件を${actionWord}しました（${failures.size} 件失敗）"
          else ->
            "ファイルの${actionWord}に失敗しました: ${failures.firstOrNull().orEmpty()}"
        }
      _events.emit(LocusEvent.ShowSnackbar(message, isError = succeeded == 0))
    }
  }

  private fun refreshCurrentListing() {
    markCachesDirty(filesChanged = true)
    if (_uiState.value.selectedTab == MainTab.MAIN_STORAGE) {
      retryCurrentFolder()
    } else {
      val cat = _uiState.value.selectedCategory
      when (cat) {
        null -> loadCategorySummary(forceRefresh = false)
        ManagementCategory.TRASH -> loadTrashItems(forceRefresh = false)
        ManagementCategory.APPS -> loadInstalledApps(forceRefresh = false)
        else -> loadCategoryFiles(cat, forceRefresh = false)
      }
    }
    val activeGlobalQuery = _uiState.value.globalSearchQuery
    if (activeGlobalQuery.isNotBlank()) {
      startGlobalSearch(activeGlobalQuery)
    }
  }

  private fun startLoadFolderContents(directoryPath: String) {
    folderLoadJob?.cancel()
    folderLoadJob = viewModelScope.launch { loadFolderContents(directoryPath) }
  }

  private suspend fun loadFolderContents(directoryPath: String) {
    _uiState.update { it.copy(isLoading = true, errorMessage = null) }
    repository
      .listChildren(directoryPath)
      .onSuccess { items ->
        var pendingSearchQuery: String? = null
        _uiState.update { state ->
          if (state.currentFolderNode?.path != directoryPath) return@update state
          val sorted =
            FileFormatUtils.sortStorageItems(
              items,
              state.appSettings.sortBy,
              state.appSettings.sortOrder,
            )
          if (state.searchQuery.isNotBlank()) {
            pendingSearchQuery = state.searchQuery
          }
          state.copy(
            allItems = sorted,
            filteredItems =
              filterItems(
                withCurrentFolderIfSearching(sorted, state.breadcrumbs, state.searchQuery),
                state.searchQuery,
                state.appSettings.sortBy,
                state.appSettings.sortOrder,
                state.appSettings.showHiddenFolders,
              ),
            selectedItemPaths =
              if (state.searchQuery.isNotBlank()) {
                state.selectedItemPaths
              } else {
                state.selectedItemPaths.intersect(sorted.map { it.path }.toSet())
              },
            isLoading = false,
            errorMessage = null,
          )
        }
        pendingSearchQuery?.let { q ->
          startFolderSearch(directoryPath = directoryPath, query = q)
        }
      }
      .onFailure { error ->
        _uiState.update { state ->
          if (state.currentFolderNode?.path != directoryPath) return@update state
          state.copy(
            isLoading = false,
            errorMessage = error.localizedMessage ?: "フォルダを読み込めませんでした",
          )
        }
      }
  }

  private fun loadPickerFolders(directoryPath: String) {
    pickerLoadJob?.cancel()
    pickerLoadJob =
      viewModelScope.launch {
        _uiState.update { state ->
          state.copy(
            movePickerState =
              state.movePickerState?.copy(isLoadingFolders = true, pickerError = null),
          )
        }
        repository
          .listSubfolders(directoryPath)
          .onSuccess { folders ->
            _uiState.update { state ->
              val currentPicker = state.movePickerState ?: return@update state
              if (currentPicker.currentTargetNode.path != directoryPath) return@update state
              val visibleFolders =
                FileFormatUtils.filterHiddenFolders(
                  folders,
                  state.appSettings.showHiddenFolders,
                )
              state.copy(
                movePickerState =
                  currentPicker.copy(
                    pickerFolders = visibleFolders,
                    isLoadingFolders = false,
                    pickerError = null,
                  ),
              )
            }
          }
          .onFailure { error ->
            _uiState.update { state ->
              val currentPicker = state.movePickerState ?: return@update state
              if (currentPicker.currentTargetNode.path != directoryPath) return@update state
              state.copy(
                movePickerState =
                  currentPicker.copy(
                    isLoadingFolders = false,
                    pickerError = error.localizedMessage ?: "フォルダ一覧を取得できませんでした",
                  ),
              )
            }
          }
      }
  }

  // --- Collections (Virtual File Grouping Without Moving Files) ---

  fun openCollections(collectionId: String? = null) {
    _uiState.update {
      it.copy(
        isCollectionsOpen = true,
        isSettingsOpen = false,
        isStorageAnalysisOpen = false,
        isActivityOpen = false,
        isAboutAppOpen = false,
        isGlobalSearchOpen = false,
        contextMenuFile = null,
        selectedItemPaths = emptySet(),
        selectedTrashIds = emptySet(),
        selectedCollectionItemPaths = emptySet(),
        collectionSearchQuery = "",
      )
    }
    if (collectionId != null) {
      openCollectionDetail(collectionId)
    } else {
      closeCollectionDetail()
    }
  }

  fun closeCollections() {
    collectionItemsJob?.cancel()
    collectionItemsJob = null
    _uiState.update {
      it.copy(
        isCollectionsOpen = false,
        activeCollectionId = null,
        activeCollectionEntries = emptyList(),
        filteredCollectionEntries = emptyList(),
        collectionSearchQuery = "",
        selectedCollectionItemPaths = emptySet(),
        isLoadingCollectionItems = false,
        contextMenuFile = null,
      )
    }
  }

  fun openCollectionDetail(collectionId: String) {
    collectionItemsJob?.cancel()
    _uiState.update {
      it.copy(
        activeCollectionId = collectionId,
        activeCollectionEntries = emptyList(),
        filteredCollectionEntries = emptyList(),
        collectionSearchQuery = "",
        selectedCollectionItemPaths = emptySet(),
        isLoadingCollectionItems = true,
        contextMenuFile = null,
      )
    }
    collectionItemsJob =
      viewModelScope.launch {
        collectionRepository.observeCollectionItems(collectionId).collect { rawEntries ->
          val resolved =
            rawEntries.map { entry ->
              val live = repository.refreshExistingItem(entry.item)
              if (live != null) {
                entry.copy(item = live, existsOnStorage = true)
              } else {
                entry.copy(existsOnStorage = false)
              }
            }
          _uiState.update { state ->
            if (state.activeCollectionId != collectionId) return@update state
            val validPaths = resolved.map { it.item.path }.toSet()
            state.copy(
              activeCollectionEntries = resolved,
              filteredCollectionEntries = filterCollectionEntries(resolved, state.collectionSearchQuery),
              selectedCollectionItemPaths = state.selectedCollectionItemPaths.intersect(validPaths),
              isLoadingCollectionItems = false,
            )
          }
        }
      }
  }

  fun closeCollectionDetail() {
    collectionItemsJob?.cancel()
    collectionItemsJob = null
    _uiState.update {
      it.copy(
        activeCollectionId = null,
        activeCollectionEntries = emptyList(),
        filteredCollectionEntries = emptyList(),
        collectionSearchQuery = "",
        selectedCollectionItemPaths = emptySet(),
        isLoadingCollectionItems = false,
        contextMenuFile = null,
      )
    }
  }

  fun onCollectionSearchQueryChange(query: String) {
    _uiState.update { state ->
      state.copy(
        collectionSearchQuery = query,
        filteredCollectionEntries = filterCollectionEntries(state.activeCollectionEntries, query),
      )
    }
  }

  fun openCreateCollectionDialog() {
    _uiState.update { it.copy(isCreateCollectionDialogOpen = true) }
  }

  fun dismissCreateCollectionDialog() {
    _uiState.update { it.copy(isCreateCollectionDialogOpen = false) }
  }

  fun createCollection(name: String, colorIndex: Int) {
    val clean = name.trim()
    if (clean.isEmpty()) return
    val pendingTargets = _uiState.value.addToCollectionTargets
    _uiState.update { it.copy(isCreateCollectionDialogOpen = false) }
    viewModelScope.launch {
      val created = collectionRepository.createCollection(clean, colorIndex)
      activityRepository.logActivity(
        actionType = ActivityActionType.COLLECTION_CREATED,
        title = created.name,
        detail = "新しいコレクションを作成",
      )
      if (!pendingTargets.isNullOrEmpty()) {
        collectionRepository.addItemsToCollection(created.id, pendingTargets)
        activityRepository.logActivity(
          actionType = ActivityActionType.COLLECTION_ITEM_ADDED,
          title = created.name,
          detail = "${pendingTargets.size} 件の項目を追加",
        )
        _uiState.update { it.copy(addToCollectionTargets = null, selectedItemPaths = emptySet()) }
        _events.emit(
          LocusEvent.ShowSnackbar(
            "「${created.name}」を作成し、${pendingTargets.size} 件を追加しました",
          ),
        )
      } else {
        _events.emit(LocusEvent.ShowSnackbar("コレクション「${created.name}」を作成しました"))
      }
    }
  }

  fun toggleCollectionPinned(collection: FileCollectionSummary) {
    val targetPinned = !collection.isPinned
    viewModelScope.launch {
      when (collectionRepository.setCollectionPinned(collection.id, targetPinned)) {
        PinCollectionResult.PINNED -> {
          activityRepository.logActivity(
            actionType = ActivityActionType.COLLECTION_PINNED,
            title = collection.name,
            detail = "サイドメニューにピン留め",
          )
          _events.emit(LocusEvent.ShowSnackbar("「${collection.name}」をピン留めしました"))
        }
        PinCollectionResult.UNPINNED -> {
          activityRepository.logActivity(
            actionType = ActivityActionType.COLLECTION_UNPINNED,
            title = collection.name,
            detail = "ピン留めを解除",
          )
          _events.emit(LocusEvent.ShowSnackbar("「${collection.name}」のピン留めを解除しました"))
        }
        PinCollectionResult.LIMIT_REACHED -> {
          _events.emit(
            LocusEvent.ShowSnackbar(
              "ピン留めできるコレクションは最大${CollectionRepository.MAX_PINNED_COLLECTIONS}個までです",
              isError = true,
            ),
          )
        }
      }
    }
  }

  fun openRenameCollectionDialog(collection: FileCollectionSummary) {
    _uiState.update { it.copy(renameCollectionTarget = collection) }
  }

  fun dismissRenameCollectionDialog() {
    _uiState.update { it.copy(renameCollectionTarget = null) }
  }

  fun updateCollection(collectionId: String, name: String, colorIndex: Int) {
    val clean = name.trim()
    if (clean.isEmpty()) return
    _uiState.update { it.copy(renameCollectionTarget = null) }
    viewModelScope.launch {
      collectionRepository.updateCollection(collectionId, clean, colorIndex)
      _events.emit(LocusEvent.ShowSnackbar("コレクション名を「$clean」に変更しました"))
    }
  }

  fun requestDeleteCollection(collection: FileCollectionSummary) {
    _uiState.update { it.copy(deleteCollectionTarget = collection) }
  }

  fun dismissDeleteCollectionDialog() {
    _uiState.update { it.copy(deleteCollectionTarget = null) }
  }

  fun confirmDeleteCollection() {
    val target = _uiState.value.deleteCollectionTarget ?: return
    _uiState.update { it.copy(deleteCollectionTarget = null) }
    viewModelScope.launch {
      if (_uiState.value.activeCollectionId == target.id) {
        closeCollectionDetail()
      }
      collectionRepository.deleteCollection(target.id)
      activityRepository.logActivity(
        actionType = ActivityActionType.COLLECTION_DELETED,
        title = target.name,
        detail = "コレクションを削除",
      )
      _events.emit(LocusEvent.ShowSnackbar("コレクション「${target.name}」を削除しました"))
    }
  }

  fun openAddToCollectionSheet(items: List<StorageItem>) {
    if (items.isEmpty()) return
    _uiState.update {
      it.copy(
        addToCollectionTargets = items,
        contextMenuFile = null,
      )
    }
  }

  fun addSelectedToCollection() {
    val selected = currentSelectedItems()
    if (selected.isEmpty()) return
    openAddToCollectionSheet(selected)
  }

  fun dismissAddToCollectionSheet() {
    _uiState.update { it.copy(addToCollectionTargets = null) }
  }

  fun toggleTargetsInCollection(collection: FileCollectionSummary) {
    val targets = _uiState.value.addToCollectionTargets ?: return
    if (targets.isEmpty()) return
    val memberships = _uiState.value.allCollectionMemberships
    val allAlreadyMembers = targets.all { collection.id in (memberships[it.path] ?: emptySet()) }
    viewModelScope.launch {
      if (allAlreadyMembers) {
        collectionRepository.removeItemsFromCollection(
          collection.id,
          targets.map { it.path },
        )
        activityRepository.logActivity(
          actionType = ActivityActionType.COLLECTION_ITEM_REMOVED,
          title = collection.name,
          detail = "${targets.size} 件の項目を解除",
        )
        _events.emit(
          LocusEvent.ShowSnackbar("「${collection.name}」から解除しました"),
        )
      } else {
        collectionRepository.addItemsToCollection(collection.id, targets)
        activityRepository.logActivity(
          actionType = ActivityActionType.COLLECTION_ITEM_ADDED,
          title = collection.name,
          detail = "${targets.size} 件の項目を追加",
        )
        _events.emit(
          LocusEvent.ShowSnackbar("「${collection.name}」に追加しました"),
        )
      }
    }
  }

  fun removeItemsFromActiveCollection(itemPaths: List<String>) {
    val collectionId = _uiState.value.activeCollectionId ?: return
    val collectionName = _uiState.value.activeCollection?.name ?: "コレクション"
    if (itemPaths.isEmpty()) return
    _uiState.update { it.copy(selectedCollectionItemPaths = emptySet(), contextMenuFile = null) }
    viewModelScope.launch {
      collectionRepository.removeItemsFromCollection(collectionId, itemPaths)
      activityRepository.logActivity(
        actionType = ActivityActionType.COLLECTION_ITEM_REMOVED,
        title = collectionName,
        detail = "${itemPaths.size} 件の項目を解除",
      )
      _events.emit(LocusEvent.ShowSnackbar("コレクションから解除しました"))
    }
  }

  fun removeMissingFromActiveCollection() {
    val missingPaths =
      _uiState.value.activeCollectionEntries.filter { !it.existsOnStorage }.map { it.item.path }
    if (missingPaths.isEmpty()) return
    removeItemsFromActiveCollection(missingPaths)
  }

  fun enterCollectionItemSelection(itemPath: String) {
    _uiState.update { it.copy(selectedCollectionItemPaths = setOf(itemPath), contextMenuFile = null) }
  }

  fun toggleCollectionItemSelection(itemPath: String) {
    _uiState.update { state ->
      val updated =
        if (itemPath in state.selectedCollectionItemPaths) {
          state.selectedCollectionItemPaths - itemPath
        } else {
          state.selectedCollectionItemPaths + itemPath
        }
      state.copy(selectedCollectionItemPaths = updated)
    }
  }

  fun toggleSelectAllCollectionItems() {
    _uiState.update { state ->
      val visible = state.filteredCollectionEntries.map { it.item.path }.toSet()
      val allSelected = visible.isNotEmpty() && visible.all { it in state.selectedCollectionItemPaths }
      state.copy(selectedCollectionItemPaths = if (allSelected) emptySet() else visible)
    }
  }

  fun clearCollectionSelection() {
    _uiState.update { it.copy(selectedCollectionItemPaths = emptySet()) }
  }

  fun removeSelectedCollectionItems() {
    val paths = _uiState.value.selectedCollectionItemPaths.toList()
    if (paths.isEmpty()) return
    removeItemsFromActiveCollection(paths)
  }

  fun openLocationInMainStorage(item: StorageItem) {
    val state = _uiState.value
    val targetFolderPath = if (item.isDirectory) item.path else item.parentPath
    if (targetFolderPath.isBlank()) return

    val roots = state.storageRoots
    if (item.isSaf) {
      val matchingRoot =
        roots.firstOrNull { it.isSaf && it.treeUriString == item.safTreeUri }
          ?: state.activeRoot
      val rootNode =
        matchingRoot?.let {
          BreadcrumbNode(
            path = it.path,
            displayName = it.displayName,
            isSaf = it.isSaf,
            safTreeUri = it.treeUriString,
            safDocumentId = it.rootDocumentId,
          )
        }
      val targetName =
        if (item.isDirectory) item.displayName
        else targetFolderPath.substringAfterLast('/').ifBlank { matchingRoot?.displayName ?: "フォルダ" }
      val targetNode =
        BreadcrumbNode(
          path = targetFolderPath,
          displayName = targetName,
          isSaf = true,
          safTreeUri = item.safTreeUri,
          safDocumentId = if (item.isDirectory) item.safDocumentId else null,
        )
      val chain =
        when {
          rootNode == null -> listOf(targetNode)
          rootNode.path == targetNode.path -> listOf(rootNode)
          else -> listOf(rootNode, targetNode)
        }
      closeCollections()
      _uiState.update {
        it.copy(
          selectedTab = MainTab.MAIN_STORAGE,
          isGlobalSearchOpen = false,
          isStorageAnalysisOpen = false,
          isSettingsOpen = false,
          isActivityOpen = false,
          isAboutAppOpen = false,
          activeRoot = matchingRoot ?: it.activeRoot,
          breadcrumbs = chain,
          searchQuery = "",
          isSearchingFolder = false,
          selectedItemPaths = emptySet(),
          navigationDirection = 1,
        )
      }
      startLoadFolderContents(targetFolderPath)
      return
    }

    val normalizedTarget = File(targetFolderPath).absolutePath
    val matchingRoot =
      roots
        .filter { !it.isSaf }
        .filter { root ->
          val rootAbs = File(root.path).absolutePath.trimEnd(File.separatorChar)
          normalizedTarget == rootAbs || normalizedTarget.startsWith("$rootAbs${File.separator}")
        }
        .maxByOrNull { it.path.length }

    val chain = mutableListOf<BreadcrumbNode>()
    if (matchingRoot != null) {
      val rootAbs = File(matchingRoot.path).absolutePath.trimEnd(File.separatorChar)
      chain.add(
        BreadcrumbNode(
          path = matchingRoot.path,
          displayName = matchingRoot.displayName,
        ),
      )
      if (normalizedTarget != rootAbs) {
        val relative = normalizedTarget.removePrefix(rootAbs).trimStart(File.separatorChar)
        var acc = rootAbs
        for (segment in relative.split(File.separatorChar).filter { it.isNotEmpty() }) {
          acc = "$acc${File.separator}$segment"
          chain.add(BreadcrumbNode(path = acc, displayName = segment))
        }
      }
    } else {
      chain.add(
        BreadcrumbNode(
          path = normalizedTarget,
          displayName = File(normalizedTarget).name.ifBlank { normalizedTarget },
        ),
      )
    }

    closeCollections()
    _uiState.update {
      it.copy(
        selectedTab = MainTab.MAIN_STORAGE,
        isGlobalSearchOpen = false,
        isStorageAnalysisOpen = false,
        isSettingsOpen = false,
        isActivityOpen = false,
        isAboutAppOpen = false,
        activeRoot = matchingRoot ?: it.activeRoot,
        breadcrumbs = chain,
        searchQuery = "",
        isSearchingFolder = false,
        selectedItemPaths = emptySet(),
        navigationDirection = 1,
      )
    }
    startLoadFolderContents(normalizedTarget)
  }

  private fun filterCollectionEntries(
    entries: List<CollectionEntryItem>,
    query: String,
  ): List<CollectionEntryItem> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return entries
    return entries.filter { FileFormatUtils.matchesSearchQuery(it.item, trimmed) }
  }

  private fun filterItems(
    items: List<StorageItem>,
    query: String,
    sortBy: SortBy = SortBy.NAME,
    sortOrder: SortOrder = SortOrder.ASCENDING,
    showHiddenFolders: Boolean = true,
  ): List<StorageItem> {
    val visible = FileFormatUtils.filterHiddenFolders(items, showHiddenFolders)
    val trimmed = query.trim()
    val filtered =
      if (trimmed.isEmpty()) {
        visible
      } else {
        visible.filter { FileFormatUtils.matchesSearchQuery(it, trimmed) }
      }
    return FileFormatUtils.sortStorageItems(filtered, sortBy, sortOrder)
  }

  private fun filterInstalledApps(
    apps: List<InstalledAppInfo>,
    query: String,
    sortBy: SortBy = SortBy.NAME,
    sortOrder: SortOrder = SortOrder.ASCENDING,
  ): List<InstalledAppInfo> {
    val trimmed = query.trim()
    val filtered =
      if (trimmed.isEmpty()) {
        apps
      } else {
        apps.filter {
          it.appName.contains(trimmed, ignoreCase = true) ||
            it.packageName.contains(trimmed, ignoreCase = true)
        }
      }
    return FileFormatUtils.sortInstalledApps(filtered, sortBy, sortOrder)
  }
}

class LocusViewModelFactory(
  private val repository: FileRepository,
  private val settingsRepository: SettingsRepository,
  private val collectionRepository: CollectionRepository = InMemoryCollectionRepository(),
  private val activityRepository: ActivityRepository = InMemoryActivityRepository(),
) : ViewModelProvider.Factory {
  @Suppress("UNCHECKED_CAST")
  override fun <T : ViewModel> create(modelClass: Class<T>): T {
    if (modelClass.isAssignableFrom(LocusViewModel::class.java)) {
      return LocusViewModel(
        repository = repository,
        settingsRepository = settingsRepository,
        collectionRepository = collectionRepository,
        activityRepository = activityRepository,
      ) as T
    }
    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
  }
}
