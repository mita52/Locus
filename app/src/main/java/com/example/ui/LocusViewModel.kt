package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BreadcrumbNode
import com.example.data.CreateEntryResult
import com.example.data.FileDetailsInfo
import com.example.data.FileFormatUtils
import com.example.data.FileRepository
import com.example.data.FileViewMode
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.RenameResult
import com.example.data.SettingsRepository
import com.example.data.StorageItem
import com.example.data.StorageRoot
import com.example.data.TextEncodingUtils
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.data.ViewerType
import java.io.File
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

  data class VideoViewer(
    override val primaryItem: StorageItem,
  ) : ActiveViewerState

  data class AudioViewer(
    override val primaryItem: StorageItem,
  ) : ActiveViewerState

  data class TextViewer(
    override val primaryItem: StorageItem,
    val content: String = "",
    val rawBytes: ByteArray = ByteArray(0),
    val detectedCharsetName: String = "UTF-8",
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
  val isLoading: Boolean = false,
  val errorMessage: String? = null,
  val navigationDirection: Int = 1,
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
  // Active in-app viewer
  val activeViewer: ActiveViewerState? = null,
) {
  val currentFolderNode: BreadcrumbNode?
    get() = breadcrumbs.lastOrNull()

  val canNavigateUp: Boolean
    get() = breadcrumbs.size > 1

  val isSelectionMode: Boolean
    get() = selectedItemPaths.isNotEmpty()

  val isTrashSelectionMode: Boolean
    get() = selectedTrashIds.isNotEmpty()

  val singleSelectedItem: StorageItem?
    get() {
      if (selectedItemPaths.size != 1) return null
      val targetPath = selectedItemPaths.first()
      val pool =
        if (selectedTab == MainTab.FILE_MANAGEMENT && selectedCategory != null) {
          categoryItems
        } else {
          allItems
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
}

class LocusViewModel(
  private val repository: FileRepository,
  private val settingsRepository: SettingsRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(LocusUiState(isLoading = true))
  val uiState: StateFlow<LocusUiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<LocusEvent>()
  val events: SharedFlow<LocusEvent> = _events.asSharedFlow()

  init {
    viewModelScope.launch {
      settingsRepository.settingsFlow.collect { settings ->
        val previousShowSystem = _uiState.value.appSettings.showSystemApps
        _uiState.update { it.copy(appSettings = settings) }
        if (previousShowSystem != settings.showSystemApps &&
          _uiState.value.selectedTab == MainTab.FILE_MANAGEMENT
        ) {
          loadCategorySummary()
          if (_uiState.value.selectedCategory == ManagementCategory.APPS) {
            loadInstalledApps(settings.showSystemApps)
          }
        }
      }
    }
    refreshAccessStatus()
  }

  // --- Tab & Settings Navigation ---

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
        null -> loadCategorySummary()
        ManagementCategory.TRASH -> loadTrashItems()
        ManagementCategory.APPS -> loadInstalledApps()
        else -> loadCategoryFiles(currentCat)
      }
    }
  }

  fun openSettings() {
    _uiState.update { it.copy(isSettingsOpen = true, contextMenuFile = null) }
  }

  fun closeSettings() {
    _uiState.update { it.copy(isSettingsOpen = false) }
  }

  fun updateThemeMode(mode: AppThemeMode) {
    viewModelScope.launch { settingsRepository.setThemeMode(mode) }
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

  // --- Permissions & External Storage Roots ---

  fun refreshAccessStatus() {
    val granted = repository.hasAllFilesAccess()
    viewModelScope.launch {
      val roots = repository.getStorageRoots()
      val unmounted = repository.getUnmountedExternalVolumes()
      val hasAnyAccess = granted || roots.isNotEmpty()

      if (!hasAnyAccess) {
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
        loadCategorySummary()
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
          _uiState.update {
            it.copy(
              storageRoots = roots,
              unmountedExternalVolumes = unmounted,
              isStorageSelectorOpen = false,
              selectedTab = MainTab.MAIN_STORAGE,
            )
          }
          selectRootInternal(addedRoot)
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
    _uiState.update { it.copy(isStorageSelectorOpen = false, selectedTab = MainTab.MAIN_STORAGE) }
    if (_uiState.value.activeRoot?.path == root.path && _uiState.value.breadcrumbs.size == 1) {
      return
    }
    viewModelScope.launch { selectRootInternal(root) }
  }

  private suspend fun selectRootInternal(root: StorageRoot) {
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
        selectedItemPaths = emptySet(),
        navigationDirection = -1,
        errorMessage = null,
      )
    }
    loadFolderContents(root.path)
  }

  // --- Main Storage Navigation & Search ---

  fun openFolder(folder: StorageItem) {
    if (!folder.isDirectory) return
    val newNode =
      BreadcrumbNode(
        path = folder.path,
        displayName = folder.displayName,
        isSaf = folder.isSaf,
        safTreeUri = folder.safTreeUri,
        safDocumentId = folder.safDocumentId,
      )
    _uiState.update { state ->
      state.copy(
        breadcrumbs = state.breadcrumbs + newNode,
        searchQuery = "",
        selectedItemPaths = emptySet(),
        navigationDirection = 1,
        errorMessage = null,
      )
    }
    viewModelScope.launch { loadFolderContents(folder.path) }
  }

  fun navigateToBreadcrumb(index: Int) {
    val state = _uiState.value
    if (index !in state.breadcrumbs.indices || index == state.breadcrumbs.lastIndex) return

    val updatedTrail = state.breadcrumbs.subList(0, index + 1)
    _uiState.update {
      it.copy(
        breadcrumbs = updatedTrail,
        searchQuery = "",
        selectedItemPaths = emptySet(),
        navigationDirection = -1,
        errorMessage = null,
      )
    }
    viewModelScope.launch { loadFolderContents(updatedTrail.last().path) }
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
    viewModelScope.launch { loadFolderContents(currentPath) }
  }

  fun onSearchQueryChange(query: String) {
    _uiState.update { state ->
      state.copy(
        searchQuery = query,
        filteredItems = filterItems(state.allItems, query),
      )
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
        if (state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null) {
          state.filteredCategoryItems
        } else {
          state.filteredItems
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
      if (state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null) {
        state.categoryItems
      } else {
        state.allItems
      }
    return pool.filter { it.path in state.selectedItemPaths }
  }

  // --- Opening Files (In-App Viewer vs External App), Sharing, Details, Rename, Create ---

  fun requestOpenFile(item: StorageItem) {
    if (item.isDirectory) {
      openFolder(item)
      return
    }
    _uiState.update { it.copy(contextMenuFile = null) }

    val viewerType = FileFormatUtils.detectViewerType(item)
    if (viewerType == null) {
      viewModelScope.launch { _events.emit(LocusEvent.OpenExternalApp(item, forceChooser = false)) }
      return
    }

    when (viewerType) {
      ViewerType.IMAGE -> {
        val state = _uiState.value
        val pool =
          if (state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null) {
            state.filteredCategoryItems
          } else {
            state.filteredItems
          }
        val imageItems =
          pool
            .filter { FileFormatUtils.detectViewerType(it) == ViewerType.IMAGE }
            .ifEmpty { listOf(item) }
        val index = imageItems.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        _uiState.update {
          it.copy(activeViewer = ActiveViewerState.ImageViewer(imageItems, index))
        }
      }
      ViewerType.VIDEO -> {
        _uiState.update { it.copy(activeViewer = ActiveViewerState.VideoViewer(item)) }
      }
      ViewerType.AUDIO -> {
        _uiState.update { it.copy(activeViewer = ActiveViewerState.AudioViewer(item)) }
      }
      ViewerType.TEXT -> {
        openTextViewer(item)
      }
      ViewerType.PDF -> {
        _uiState.update { it.copy(activeViewer = ActiveViewerState.PdfViewer(item)) }
      }
      ViewerType.ZIP -> {
        _uiState.update { it.copy(activeViewer = ActiveViewerState.ZipViewer(item)) }
      }
    }
  }

  private fun openTextViewer(item: StorageItem) {
    _uiState.update {
      it.copy(
        activeViewer = ActiveViewerState.TextViewer(primaryItem = item, isLoading = true),
      )
    }
    viewModelScope.launch {
      val maxBytes = 1024 * 1024 // 1 MB safe threshold
      repository
        .readFileBytes(item, maxBytes)
        .onSuccess { (bytes, truncated) ->
          val (decoded, charsetName) = TextEncodingUtils.detectCharsetAndDecode(bytes)
          _uiState.update { state ->
            val current = state.activeViewer as? ActiveViewerState.TextViewer
            if (current?.primaryItem?.path == item.path) {
              state.copy(
                activeViewer =
                  current.copy(
                    content = decoded,
                    rawBytes = bytes,
                    detectedCharsetName = charsetName,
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
      val bytes = TextEncodingUtils.encodeWithCharset(newText, current.detectedCharsetName)
      repository
        .writeFileBytes(current.primaryItem, bytes)
        .onSuccess {
          _uiState.update { state ->
            val tv = state.activeViewer as? ActiveViewerState.TextViewer ?: return@update state
            state.copy(
              activeViewer =
                tv.copy(
                  content = newText,
                  rawBytes = bytes,
                  isSaving = false,
                ),
            )
          }
          refreshCurrentListing()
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

  fun openWithExternalApp(item: StorageItem) {
    if (item.isDirectory) return
    _uiState.update { it.copy(contextMenuFile = null) }
    viewModelScope.launch { _events.emit(LocusEvent.OpenExternalApp(item, forceChooser = true)) }
  }

  fun shareItem(item: StorageItem) {
    if (item.isDirectory) return
    _uiState.update { it.copy(contextMenuFile = null) }
    viewModelScope.launch { _events.emit(LocusEvent.ShareFile(item)) }
  }

  fun openFileDetails(item: StorageItem) {
    if (item.isDirectory) return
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
          refreshCurrentListing()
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
      refreshCurrentListing()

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

  fun loadTrashItems() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingTrash = true, categoryErrorMessage = null) }
      repository
        .listTrashItems()
        .onSuccess { entries ->
          _uiState.update {
            it.copy(
              trashItems = entries,
              selectedTrashIds = it.selectedTrashIds.intersect(entries.map { e -> e.id }.toSet()),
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
      loadTrashItems()
      loadCategorySummary()
      if (_uiState.value.activeRoot != null) {
        retryCurrentFolder()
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
      loadTrashItems()
      loadCategorySummary()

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

  fun loadCategorySummary() {
    val includeSystem = _uiState.value.appSettings.showSystemApps
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingCategorySummary = true) }
      repository
        .scanCategorySummary(includeSystem)
        .onSuccess { counts ->
          _uiState.update { it.copy(categoryCounts = counts, isLoadingCategorySummary = false) }
        }
        .onFailure {
          _uiState.update { it.copy(isLoadingCategorySummary = false) }
        }
    }
  }

  fun openCategory(category: ManagementCategory) {
    _uiState.update {
      it.copy(
        selectedCategory = category,
        categorySearchQuery = "",
        selectedItemPaths = emptySet(),
        selectedTrashIds = emptySet(),
        categoryErrorMessage = null,
        selectedAppDetails = null,
      )
    }
    when (category) {
      ManagementCategory.TRASH -> loadTrashItems()
      ManagementCategory.APPS -> loadInstalledApps()
      else -> loadCategoryFiles(category)
    }
  }

  fun closeCategory() {
    _uiState.update {
      it.copy(
        selectedCategory = null,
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
    loadCategorySummary()
  }

  fun onCategorySearchQueryChange(query: String) {
    _uiState.update { state ->
      if (state.selectedCategory == ManagementCategory.APPS) {
        state.copy(
          categorySearchQuery = query,
          filteredInstalledApps = filterInstalledApps(state.installedApps, query),
        )
      } else {
        state.copy(
          categorySearchQuery = query,
          filteredCategoryItems = filterItems(state.categoryItems, query),
        )
      }
    }
  }

  fun loadInstalledApps(includeSystemOverride: Boolean? = null) {
    val includeSystem = includeSystemOverride ?: _uiState.value.appSettings.showSystemApps
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingInstalledApps = true, categoryErrorMessage = null) }
      repository
        .listInstalledApps(includeSystem)
        .onSuccess { apps ->
          _uiState.update { state ->
            state.copy(
              installedApps = apps,
              filteredInstalledApps = filterInstalledApps(apps, state.categorySearchQuery),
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

  private fun loadCategoryFiles(category: ManagementCategory) {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingCategoryItems = true, categoryErrorMessage = null) }
      repository
        .scanCategoryFiles(category)
        .onSuccess { items ->
          _uiState.update { state ->
            state.copy(
              categoryItems = items,
              filteredCategoryItems = filterItems(items, state.categorySearchQuery),
              isLoadingCategoryItems = false,
            )
          }
        }
        .onFailure { err ->
          _uiState.update {
            it.copy(
              isLoadingCategoryItems = false,
              categoryErrorMessage = err.localizedMessage ?: "カテゴリの読み込みに失敗しました",
            )
          }
        }
    }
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
      sourceFolderName = File(items.first().parentPath).name.ifBlank { root.displayName }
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

      refreshCurrentListing()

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
    if (_uiState.value.selectedTab == MainTab.MAIN_STORAGE) {
      retryCurrentFolder()
    } else {
      _uiState.value.selectedCategory?.let { cat ->
        when (cat) {
          ManagementCategory.TRASH -> loadTrashItems()
          ManagementCategory.APPS -> loadInstalledApps()
          else -> loadCategoryFiles(cat)
        }
      }
      loadCategorySummary()
    }
  }

  private suspend fun loadFolderContents(directoryPath: String) {
    _uiState.update { it.copy(isLoading = true, errorMessage = null) }
    repository
      .listChildren(directoryPath)
      .onSuccess { items ->
        _uiState.update { state ->
          state.copy(
            allItems = items,
            filteredItems = filterItems(items, state.searchQuery),
            selectedItemPaths = state.selectedItemPaths.intersect(items.map { it.path }.toSet()),
            isLoading = false,
            errorMessage = null,
          )
        }
      }
      .onFailure { error ->
        _uiState.update {
          it.copy(
            isLoading = false,
            errorMessage = error.localizedMessage ?: "フォルダを読み込めませんでした",
          )
        }
      }
  }

  private fun loadPickerFolders(directoryPath: String) {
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
            state.copy(
              movePickerState =
                state.movePickerState?.copy(
                  pickerFolders = folders,
                  isLoadingFolders = false,
                  pickerError = null,
                ),
            )
          }
        }
        .onFailure { error ->
          _uiState.update { state ->
            state.copy(
              movePickerState =
                state.movePickerState?.copy(
                  isLoadingFolders = false,
                  pickerError = error.localizedMessage ?: "フォルダ一覧を取得できませんでした",
                ),
            )
          }
        }
    }
  }

  private fun filterItems(items: List<StorageItem>, query: String): List<StorageItem> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return items
    return items.filter { it.displayName.contains(trimmed, ignoreCase = true) }
  }

  private fun filterInstalledApps(apps: List<InstalledAppInfo>, query: String): List<InstalledAppInfo> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return apps
    return apps.filter {
      it.appName.contains(trimmed, ignoreCase = true) ||
        it.packageName.contains(trimmed, ignoreCase = true)
    }
  }
}

class LocusViewModelFactory(
  private val repository: FileRepository,
  private val settingsRepository: SettingsRepository,
) : ViewModelProvider.Factory {
  @Suppress("UNCHECKED_CAST")
  override fun <T : ViewModel> create(modelClass: Class<T>): T {
    if (modelClass.isAssignableFrom(LocusViewModel::class.java)) {
      return LocusViewModel(repository, settingsRepository) as T
    }
    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
  }
}
