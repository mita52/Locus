package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BreadcrumbNode
import com.example.data.FileDetailsInfo
import com.example.data.FileRepository
import com.example.data.FileViewMode
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.SettingsRepository
import com.example.data.StorageItem
import com.example.data.StorageRoot
import com.example.data.TrashedEntry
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

data class MoveConflictState(
  val existingFileName: String,
  val suggestedRename: String,
)

data class MovePickerUiState(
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
      val allSameParent = sourceFiles.isNotEmpty() && sourceFiles.all { it.parentPath == targetPath }
      val intoSelfOrDescendant =
        sourceFiles.any { item ->
          item.isDirectory &&
            (targetPath == item.path || targetPath.startsWith("${item.path}${File.separator}"))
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
  // Move picker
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
) {
  val currentFolderNode: BreadcrumbNode?
    get() = breadcrumbs.lastOrNull()

  val canNavigateUp: Boolean
    get() = breadcrumbs.size > 1

  val isSelectionMode: Boolean
    get() = selectedItemPaths.isNotEmpty()

  val isTrashSelectionMode: Boolean
    get() = selectedTrashIds.isNotEmpty()
}

sealed interface LocusEvent {
  data class ShowSnackbar(val message: String, val isError: Boolean = false) : LocusEvent

  data class OpenFile(val item: StorageItem) : LocusEvent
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
        _uiState.update { it.copy(appSettings = settings) }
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
      if (currentCat == null) {
        loadCategorySummary()
      } else if (currentCat == ManagementCategory.TRASH) {
        loadTrashItems()
      } else {
        loadCategoryFiles(currentCat)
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

  fun updateShowExtensions(show: Boolean) {
    viewModelScope.launch { settingsRepository.setShowExtensions(show) }
  }

  // --- Permissions & Storage Roots ---

  fun refreshAccessStatus() {
    val granted = repository.hasAllFilesAccess()
    if (!granted) {
      _uiState.update {
        it.copy(
          hasPermission = false,
          storageRoots = emptyList(),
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
      return
    }

    val wasAlreadyGranted = _uiState.value.hasPermission && _uiState.value.activeRoot != null
    _uiState.update { it.copy(hasPermission = true, permissionDeniedNotice = false) }
    if (wasAlreadyGranted) {
      retryCurrentFolder()
    } else {
      loadStorageRoots()
    }
    if (_uiState.value.selectedTab == MainTab.FILE_MANAGEMENT) {
      loadCategorySummary()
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

  private fun loadStorageRoots() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, errorMessage = null) }
      val roots = repository.getStorageRoots()
      if (roots.isEmpty()) {
        _uiState.update {
          it.copy(
            storageRoots = emptyList(),
            activeRoot = null,
            breadcrumbs = emptyList(),
            allItems = emptyList(),
            filteredItems = emptyList(),
            isLoading = false,
            errorMessage = "利用可能なストレージが見つかりませんでした",
          )
        }
      } else {
        val currentActive = _uiState.value.activeRoot
        val targetRoot = roots.firstOrNull { it.path == currentActive?.path } ?: roots.first()
        _uiState.update { it.copy(storageRoots = roots) }
        selectRootInternal(targetRoot)
      }
    }
  }

  fun switchRoot(root: StorageRoot) {
    if (_uiState.value.activeRoot?.path == root.path && _uiState.value.breadcrumbs.size == 1) {
      return
    }
    viewModelScope.launch { selectRootInternal(root) }
  }

  private suspend fun selectRootInternal(root: StorageRoot) {
    val rootNode = BreadcrumbNode(path = root.path, displayName = root.displayName)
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
    val newNode = BreadcrumbNode(path = folder.path, displayName = folder.displayName)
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
      loadStorageRoots()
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
    val state = _uiState.value
    val pool =
      if (state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null) {
        state.categoryItems
      } else {
        state.allItems
      }
    val selected = pool.filter { it.path in state.selectedItemPaths }
    if (selected.isEmpty()) return
    startMoveFlow(selected)
  }

  fun trashSelectedItems() {
    val state = _uiState.value
    val pool =
      if (state.selectedTab == MainTab.FILE_MANAGEMENT && state.selectedCategory != null) {
        state.categoryItems
      } else {
        state.allItems
      }
    val selected = pool.filter { it.path in state.selectedItemPaths }
    if (selected.isEmpty()) return
    moveItemsToTrash(selected)
  }

  // --- Opening Files & File Details & Context Menu ---

  fun requestOpenFile(item: StorageItem) {
    if (item.isDirectory) {
      openFolder(item)
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(contextMenuFile = null) }
      _events.emit(LocusEvent.OpenFile(item))
    }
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
    if (item.isDirectory) return
    _uiState.update { it.copy(contextMenuFile = item) }
  }

  fun dismissContextMenu() {
    _uiState.update { it.copy(contextMenuFile = null) }
  }

  // --- Trash Actions ---

  fun moveItemsToTrash(items: List<StorageItem>) {
    if (items.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(contextMenuFile = null, selectedItemPaths = emptySet()) }
      val result = repository.moveToTrash(items)

      // Refresh visible lists
      if (_uiState.value.selectedTab == MainTab.MAIN_STORAGE) {
        retryCurrentFolder()
      } else {
        _uiState.value.selectedCategory?.let { cat ->
          if (cat == ManagementCategory.TRASH) loadTrashItems() else loadCategoryFiles(cat)
        }
        loadCategorySummary()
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

  // --- File Management Categories ---

  fun loadCategorySummary() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingCategorySummary = true) }
      repository
        .scanCategorySummary()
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
      )
    }
    if (category == ManagementCategory.TRASH) {
      loadTrashItems()
    } else {
      loadCategoryFiles(category)
    }
  }

  fun closeCategory() {
    _uiState.update {
      it.copy(
        selectedCategory = null,
        categoryItems = emptyList(),
        filteredCategoryItems = emptyList(),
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
      state.copy(
        categorySearchQuery = query,
        filteredCategoryItems = filterItems(state.categoryItems, query),
      )
    }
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

  // --- Move Picker & Batch Move Execution ---

  fun startMoveFlow(item: StorageItem) {
    startMoveFlow(listOf(item))
  }

  fun startMoveFlow(items: List<StorageItem>) {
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
      initialBreadcrumbs = listOf(BreadcrumbNode(root.path, root.displayName))
      initialFolderPath = root.path
      sourceFolderName = File(items.first().parentPath).name.ifBlank { root.displayName }
    }

    val initialPickerState =
      MovePickerUiState(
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
    val nextNode = BreadcrumbNode(path = folder.path, displayName = folder.displayName)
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
    val rootNode = BreadcrumbNode(path = root.path, displayName = root.displayName)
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
      var index = picker.currentQueueIndex
      var succeeded = picker.succeededCount
      val failures = picker.failedReasons.toMutableList()
      var lastSuccessFileName = ""

      while (index < totalCount) {
        val currentItem = picker.sourceFiles[index]
        val currentResolution =
          if (index == picker.currentQueueIndex) resolution else MoveConflictResolution.ASK

        val result =
          repository.moveFile(
            item = currentItem,
            targetDirectoryPath = targetNode.path,
            targetFolderName = targetNode.displayName,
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

      // Queue finished
      _uiState.update {
        it.copy(
          movePickerState = null,
          selectedItemPaths = emptySet(),
        )
      }

      if (_uiState.value.selectedTab == MainTab.MAIN_STORAGE) {
        retryCurrentFolder()
      } else {
        _uiState.value.selectedCategory?.let { cat ->
          if (cat != ManagementCategory.TRASH) loadCategoryFiles(cat)
        }
        loadCategorySummary()
      }

      val message =
        when {
          failures.isEmpty() && totalCount == 1 ->
            "「$lastSuccessFileName」を「${targetNode.displayName}」へ移動しました"
          failures.isEmpty() ->
            "$succeeded 件の項目を「${targetNode.displayName}」へ移動しました"
          succeeded > 0 ->
            "$succeeded 件を移動しました（${failures.size} 件失敗）"
          else ->
            "ファイルの移動に失敗しました: ${failures.firstOrNull().orEmpty()}"
        }
      _events.emit(LocusEvent.ShowSnackbar(message, isError = succeeded == 0))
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
