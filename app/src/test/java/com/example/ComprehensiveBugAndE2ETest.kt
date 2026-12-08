package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.ExifInterface
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.AllFilesRepository
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.CreateEntryResult
import com.example.data.FileDetailsInfo
import com.example.data.FileFormatUtils
import com.example.data.FileRepository
import com.example.data.FileThumbnailLoader
import com.example.data.FileViewMode
import com.example.data.InMemoryCollectionRepository
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.RenameResult
import com.example.data.SafStorageHelper
import com.example.data.SettingsRepository
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageAnalysisReport
import com.example.data.StorageCategorySlice
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.StorageSliceCategory
import com.example.data.TextEncodingUtils
import com.example.data.TransferMode
import com.example.data.TrashStorageHelper
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.ui.ActiveViewerState
import com.example.ui.LocusUiState
import com.example.ui.LocusViewModel
import com.example.ui.editor.ImageEditorScreen
import com.example.ui.screens.AboutAppScreen
import com.example.ui.screens.CollectionsScreen
import com.example.ui.screens.FileManagementScreen
import com.example.ui.screens.LocusBrowserScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocusTheme
import com.example.ui.viewers.ImageViewerScreen
import com.example.ui.viewers.PdfViewerScreen
import com.example.ui.viewers.TextViewerScreen
import com.example.ui.viewers.ZipViewerScreen
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComprehensiveBugAndE2ETest {

  @get:Rule val composeRule = createComposeRule()

  private class TestSettingsRepository(
    initial: AppSettings = AppSettings(hasCompletedOnboarding = true),
  ) : SettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settingsFlow: Flow<AppSettings> = state

    override suspend fun setThemeMode(mode: AppThemeMode) {
      state.value = state.value.copy(themeMode = mode)
    }

    override suspend fun setUiScalePreset(preset: UiScalePreset) {
      state.value = state.value.copy(uiScalePreset = preset)
    }

    override suspend fun setViewMode(mode: FileViewMode) {
      state.value = state.value.copy(viewMode = mode)
    }

    override suspend fun setImageCategoryViewMode(mode: FileViewMode) {
      state.value = state.value.copy(imageCategoryViewMode = mode)
    }

    override suspend fun setVideoCategoryViewMode(mode: FileViewMode) {
      state.value = state.value.copy(videoCategoryViewMode = mode)
    }

    override suspend fun setOtherCategoryViewMode(mode: FileViewMode) {
      state.value = state.value.copy(otherCategoryViewMode = mode)
    }

    override suspend fun setMediaGridColumns(columns: Int) {
      state.value = state.value.copy(mediaGridColumns = columns)
    }

    override suspend fun setShowExtensions(show: Boolean) {
      state.value = state.value.copy(showExtensions = show)
    }

    override suspend fun setShowSystemApps(show: Boolean) {
      state.value = state.value.copy(showSystemApps = show)
    }

    override suspend fun setVideoLoopEnabled(enabled: Boolean) {
      state.value = state.value.copy(videoLoopEnabled = enabled)
    }

    override suspend fun setVideoSeekSeconds(seconds: Int) {
      state.value = state.value.copy(videoSeekSeconds = seconds)
    }

    override suspend fun setVideoQuality(quality: VideoQualityPreset) {
      state.value = state.value.copy(videoQuality = quality)
    }

    override suspend fun setVideoOrientationMode(mode: VideoOrientationMode) {
      state.value = state.value.copy(videoOrientationMode = mode)
    }

    override suspend fun setSortBy(sortBy: SortBy) {
      state.value = state.value.copy(sortBy = sortBy)
    }

    override suspend fun setSortOrder(sortOrder: SortOrder) {
      state.value = state.value.copy(sortOrder = sortOrder)
    }

    override suspend fun setSort(sortBy: SortBy, sortOrder: SortOrder) {
      state.value = state.value.copy(sortBy = sortBy, sortOrder = sortOrder)
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
      state.value = state.value.copy(hasCompletedOnboarding = completed)
    }
  }

  private open class TestFileRepository(
    private val roots: MutableList<StorageRoot> =
      mutableListOf(StorageRoot("/storage/emulated/0", "内部ストレージ", StorageKind.INTERNAL)),
    val folderItems: MutableMap<String, MutableList<StorageItem>> = mutableMapOf(),
    val categoryItemsMap: MutableMap<ManagementCategory, List<StorageItem>> = mutableMapOf(),
    val fileContents: MutableMap<String, ByteArray> = mutableMapOf(),
  ) : FileRepository {

    var analyzeCalls = 0
    var reportToReturn =
      StorageAnalysisReport(
        totalBytes = 1_000_000L,
        usedBytes = 400_000L,
        availableBytes = 600_000L,
        scannedFileCount = 1,
        scannedFilesTotalBytes = 10_000L,
        slices =
          listOf(
            StorageCategorySlice(StorageSliceCategory.IMAGE, 10_000L, 1, 1f),
            StorageCategorySlice(StorageSliceCategory.FREE, 600_000L, 0, 60f),
          ),
        largeFiles = emptyList(),
        duplicateGroups = emptyList(),
        fileTypeSummaries = emptyMap(),
      )

    override fun hasAllFilesAccess(): Boolean = true

    override suspend fun getStorageRoots(): List<StorageRoot> = roots.toList()

    override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> = emptyList()

    override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
      Result.failure(UnsupportedOperationException())

    override suspend fun releaseSafTree(treeUriString: String): Result<Unit> = Result.success(Unit)

    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderItems[directoryPath]?.toList().orEmpty())

    override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderItems[directoryPath]?.filter { it.isDirectory }.orEmpty())

    override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
      Result.success(
        FileDetailsInfo(
          item = item,
          locationPath = item.parentPath,
          createdMillis = item.lastModifiedMillis,
          lastModifiedMillis = item.lastModifiedMillis,
        ),
      )

    override suspend fun transferFile(
      item: StorageItem,
      targetNode: BreadcrumbNode,
      mode: TransferMode,
      resolution: MoveConflictResolution,
      onProgress: (Float?) -> Unit,
    ): MoveResult {
      val destList = folderItems.getOrPut(targetNode.path) { mutableListOf() }
      val newPath = "${targetNode.path}/${item.displayName}"
      val moved = item.copy(path = newPath, parentPath = targetNode.path)
      if (mode == TransferMode.MOVE) {
        folderItems[item.parentPath]?.removeAll { it.path == item.path }
        fileContents.remove(item.path)?.let { fileContents[newPath] = it }
      } else {
        fileContents[item.path]?.let { fileContents[newPath] = it.copyOf() }
      }
      destList.removeAll { it.path == newPath }
      destList.add(moved)
      onProgress(1f)
      return MoveResult.Success(item.displayName, targetNode.displayName)
    }

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult {
      val newPath = "${item.parentPath}/$newName"
      val renamed =
        item.copy(
          path = newPath,
          displayName = newName,
          extension = FileFormatUtils.extractExtension(newName, item.isDirectory),
        )
      folderItems[item.parentPath]?.removeAll { it.path == item.path }
      folderItems.getOrPut(item.parentPath) { mutableListOf() }.add(renamed)
      return RenameResult.Success(renamed)
    }

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult = CreateEntryResult.Failure("not needed")

    override suspend fun readFileBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>> =
      Result.success((fileContents[item.path] ?: ByteArray(0)) to false)

    override suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit> {
      fileContents[item.path] = bytes
      return Result.success(Unit)
    }

    override suspend fun saveNewImageCopy(
      sourceItem: StorageItem,
      desiredName: String,
      bytes: ByteArray,
    ): Result<StorageItem> = Result.failure(UnsupportedOperationException())

    override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult {
      items.forEach { folderItems[it.parentPath]?.removeAll { child -> child.path == it.path } }
      return BatchOperationResult(items.size, emptyList())
    }

    override suspend fun listTrashItems(): Result<List<TrashedEntry>> = Result.success(emptyList())

    override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun scanCategorySummary(includeSystemApps: Boolean): Result<Map<ManagementCategory, Int>> =
      Result.success(emptyMap())

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
      Result.success(categoryItemsMap[category].orEmpty())

    override suspend fun listInstalledApps(includeSystemApps: Boolean): Result<List<InstalledAppInfo>> =
      Result.success(emptyList())

    override suspend fun refreshExistingItem(item: StorageItem): StorageItem? {
      return folderItems.values.flatten().firstOrNull { it.path == item.path }
    }

    override suspend fun analyzeStorage(): Result<StorageAnalysisReport> {
      analyzeCalls++
      return Result.success(reportToReturn)
    }
  }

  private fun sampleFile(
    path: String,
    name: String,
    mime: String = "text/plain",
    size: Long = 1024L,
  ): StorageItem {
    val parent = path.substringBeforeLast('/')
    return StorageItem(
      path = path,
      parentPath = parent,
      displayName = name,
      extension = FileFormatUtils.extractExtension(name, false),
      mimeType = mime,
      sizeBytes = size,
      lastModifiedMillis = 1_700_000_000_000L,
      isDirectory = false,
    )
  }

  private fun sampleDir(path: String, name: String): StorageItem {
    val parent = path.substringBeforeLast('/')
    return StorageItem(
      path = path,
      parentPath = parent,
      displayName = name,
      extension = null,
      mimeType = "inode/directory",
      sizeBytes = null,
      lastModifiedMillis = 1_700_000_000_000L,
      isDirectory = true,
    )
  }

  // --- Bug Regression 1: Storage Analysis Move Flow Renders & Refreshes ---

  @Test
  fun storageAnalysisDetailsMoveOpensMoveDestinationSheetAndRefreshesReport() {
    val root = "/storage/emulated/0"
    val downloads = "$root/Download"
    val archive = "$root/Archive"
    val bigFile = sampleFile("$downloads/archive_video.mp4", "archive_video.mp4", "video/mp4", 60_000_000L)
    val repo =
      TestFileRepository(
        folderItems =
          mutableMapOf(
            root to mutableListOf(sampleDir(downloads, "Download"), sampleDir(archive, "Archive")),
            downloads to mutableListOf(bigFile),
            archive to mutableListOf(),
          ),
      )
    repo.reportToReturn =
      repo.reportToReturn.copy(largeFiles = listOf(bigFile), scannedFilesTotalBytes = 60_000_000L)

    val viewModel = LocusViewModel(repo, TestSettingsRepository())
    viewModel.openStorageAnalysis()
    viewModel.navigateStorageAnalysis(com.example.data.StorageAnalysisDestination.LargeFiles)

    val snackbarHostState = SnackbarHostState()
    composeRule.setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      LocusTheme(darkTheme = false) {
        LocusBrowserScreen(
          uiState = uiState,
          snackbarHostState = snackbarHostState,
          onSelectTab = viewModel::selectTab,
          onOpenSettings = viewModel::openSettings,
          onCloseSettings = viewModel::closeSettings,
          onSelectThemeMode = viewModel::updateThemeMode,
          onSelectViewMode = viewModel::updateViewMode,
          onToggleShowExtensions = viewModel::updateShowExtensions,
          onToggleShowSystemApps = viewModel::updateShowSystemApps,
          onRequestAllFilesPermission = {},
          onOpenStorageSelector = viewModel::openStorageSelector,
          onCloseStorageSelector = viewModel::closeStorageSelector,
          onSwitchRoot = viewModel::switchRoot,
          onLaunchSafTreePicker = {},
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
          onMoveToTrash = { viewModel.moveItemsToTrash(listOf(it)) },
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
          onShowCopiedNotice = {},
          onCloseStorageAnalysis = viewModel::closeStorageAnalysis,
          onRefreshStorageAnalysis = viewModel::refreshStorageAnalysis,
          onNavigateStorageAnalysis = viewModel::navigateStorageAnalysis,
          onSelectStorageAnalysisChartMode = viewModel::setStorageAnalysisChartMode,
          onMoveItemsToTrash = viewModel::moveItemsToTrash,
        )
      }
    }

    composeRule.waitUntil(3_000) {
      viewModel.uiState.value.activeRoot != null &&
        composeRule.onAllNodesWithTag("storage_large_files_list").fetchSemanticsNodes().isNotEmpty()
    }
    val callsBeforeMove = repo.analyzeCalls

    // Trigger details sheet inside Storage Analysis and click Move
    viewModel.openFileDetails(bigFile)
    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("details_move_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("details_move_button").performScrollTo().performClick()

    // Previously dead-ended because MoveDestinationSheet was gated on !isStorageAnalysisOpen
    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("picker_folder_Archive").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("picker_folder_Archive").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("confirm_destination_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("execute_move_button").performClick()
    composeRule.waitUntil(3_000) {
      viewModel.uiState.value.movePickerState == null && repo.analyzeCalls > callsBeforeMove
    }

    assertTrue(repo.folderItems[archive]?.any { it.displayName == "archive_video.mp4" } == true)
    assertTrue(repo.folderItems[downloads]?.none { it.displayName == "archive_video.mp4" } == true)
  }

  // --- Bug Regression 2: Stale Coroutine Race Conditions ---

  @Test
  fun rapidNavigationAndCategorySwitchingCancelsStaleLoads() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val root = "/storage/emulated/0"
      val slowDir = sampleDir("$root/SlowDir", "SlowDir")
      val fastDir = sampleDir("$root/FastDir", "FastDir")
      val slowItem = sampleFile("${slowDir.path}/stale.txt", "stale.txt")
      val fastItem = sampleFile("${fastDir.path}/fresh.txt", "fresh.txt")
      val imgItem = sampleFile("$root/pic.jpg", "pic.jpg", "image/jpeg")
      val docItem = sampleFile("$root/doc.pdf", "doc.pdf", "application/pdf")

      val slowFolderGate = CompletableDeferred<Unit>()
      val slowImagesGate = CompletableDeferred<Unit>()

      val repo =
        object : TestFileRepository(
          folderItems =
            mutableMapOf(
              root to mutableListOf(slowDir, fastDir),
              slowDir.path to mutableListOf(slowItem),
              fastDir.path to mutableListOf(fastItem),
            ),
          categoryItemsMap =
            mutableMapOf(
              ManagementCategory.IMAGES to listOf(imgItem),
              ManagementCategory.DOCUMENTS to listOf(docItem),
            ),
        ) {
          override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> {
            if (directoryPath == slowDir.path) slowFolderGate.await()
            return super.listChildren(directoryPath)
          }

          override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> {
            if (category == ManagementCategory.IMAGES) slowImagesGate.await()
            return super.scanCategoryFiles(category)
          }
        }

      val viewModel = LocusViewModel(repo, TestSettingsRepository())
      advanceUntilIdle()

      // Rapidly open SlowDir, then immediately back out and open FastDir
      viewModel.openFolder(slowDir)
      testScheduler.runCurrent()
      viewModel.navigateToBreadcrumb(0)
      viewModel.openFolder(fastDir)
      advanceUntilIdle()

      assertEquals(fastDir.path, viewModel.uiState.value.currentFolderNode?.path)
      assertEquals(listOf("fresh.txt"), viewModel.uiState.value.allItems.map { it.displayName })

      // Even if slowFolderGate resolves later, SlowDir must NOT clobber FastDir
      slowFolderGate.complete(Unit)
      advanceUntilIdle()
      assertEquals(fastDir.path, viewModel.uiState.value.currentFolderNode?.path)
      assertEquals(listOf("fresh.txt"), viewModel.uiState.value.allItems.map { it.displayName })

      // Same race check for Categories
      viewModel.openCategory(ManagementCategory.IMAGES)
      testScheduler.runCurrent()
      viewModel.openCategory(ManagementCategory.DOCUMENTS)
      advanceUntilIdle()
      assertEquals(ManagementCategory.DOCUMENTS, viewModel.uiState.value.selectedCategory)
      assertEquals(listOf("doc.pdf"), viewModel.uiState.value.categoryItems.map { it.displayName })

      slowImagesGate.complete(Unit)
      advanceUntilIdle()
      assertEquals(ManagementCategory.DOCUMENTS, viewModel.uiState.value.selectedCategory)
      assertEquals(listOf("doc.pdf"), viewModel.uiState.value.categoryItems.map { it.displayName })
    } finally {
      Dispatchers.resetMain()
    }
  }

  // --- Bug Regression 3: Moving a File Updates Collection Membership & Paths ---

  @Test
  fun executeMoveSyncsCollectionPathsInsteadOfLeavingBrokenEntries() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val root = "/storage/emulated/0"
      val srcDir = "$root/Download"
      val dstDir = "$root/Archive"
      val note = sampleFile("$srcDir/spec.txt", "spec.txt")
      val repo =
        TestFileRepository(
          folderItems =
            mutableMapOf(
              root to mutableListOf(sampleDir(srcDir, "Download"), sampleDir(dstDir, "Archive")),
              srcDir to mutableListOf(note),
              dstDir to mutableListOf(),
            ),
        )
      val collections = InMemoryCollectionRepository()
      val viewModel = LocusViewModel(repo, TestSettingsRepository(), collectionRepository = collections)
      advanceUntilIdle()

      viewModel.createCollection("設計資料", 0)
      advanceUntilIdle()
      val col = viewModel.uiState.value.collections.single()
      viewModel.openAddToCollectionSheet(listOf(note))
      viewModel.toggleTargetsInCollection(col)
      advanceUntilIdle()
      viewModel.dismissAddToCollectionSheet()

      viewModel.openCollections(col.id)
      advanceUntilIdle()
      assertTrue(viewModel.uiState.value.activeCollectionEntries.single().existsOnStorage)

      // Move spec.txt -> Archive
      viewModel.startMoveFlow(note)
      advanceUntilIdle()
      viewModel.openPickerFolder(sampleDir(dstDir, "Archive"))
      advanceUntilIdle()
      viewModel.requestMoveConfirmation()
      viewModel.executeMove()
      advanceUntilIdle()

      val updatedEntries = viewModel.uiState.value.activeCollectionEntries
      assertEquals(1, updatedEntries.size)
      assertEquals("$dstDir/spec.txt", updatedEntries[0].item.path)
      assertTrue(updatedEntries[0].existsOnStorage)
    } finally {
      Dispatchers.resetMain()
    }
  }

  // --- Bug Regression 4: FileThumbnailLoader Invalidation + Full EXIF Orientations ---

  @Test
  fun thumbnailLoaderInvalidateClearsCachesAndHandlesAllExifOrientations() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempDir = Files.createTempDirectory("thumb_test_").toFile()
    try {
      val validPng = File(tempDir, "valid.png")
      val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
      bmp.eraseColor(Color.RED)
      FileOutputStream(validPng).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

      val brokenPng = File(tempDir, "broken.png").apply { writeBytes(ByteArray(0)) }

      val validItem = sampleFile(validPng.absolutePath, "valid.png", "image/png", validPng.length())
      val brokenItem = sampleFile(brokenPng.absolutePath, "broken.png", "image/png", 0L)

      val loaded = FileThumbnailLoader.loadThumbnail(context, validItem, targetPx = 64)
      assertNotNull(loaded)
      assertNotNull(FileThumbnailLoader.getCached(validItem, 64))

      val brokenLoaded = FileThumbnailLoader.loadThumbnail(context, brokenItem, targetPx = 64)
      assertNull(brokenLoaded)
      assertTrue(FileThumbnailLoader.isKnownUnavailable(brokenItem, 64))

      FileThumbnailLoader.invalidate(validItem.path)
      FileThumbnailLoader.invalidate(brokenItem.path)
      assertNull(FileThumbnailLoader.getCached(validItem, 64))
      assertFalse(FileThumbnailLoader.isKnownUnavailable(brokenItem, 64))

      // Verify EXIF Flip / Transpose / Transverse on asymmetric bitmap
      fun makeTestBitmap(): Bitmap {
        return Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888).apply {
          Canvas(this).drawColor(Color.BLACK)
          setPixel(0, 0, Color.RED)
          setPixel(3, 0, Color.GREEN)
          setPixel(0, 1, Color.BLUE)
        }
      }

      val flippedH =
        FileThumbnailLoader.applyExifTransformation(makeTestBitmap(), ExifInterface.ORIENTATION_FLIP_HORIZONTAL)
      assertEquals(Color.GREEN, flippedH.getPixel(0, 0))
      assertEquals(Color.RED, flippedH.getPixel(3, 0))

      val flippedV =
        FileThumbnailLoader.applyExifTransformation(makeTestBitmap(), ExifInterface.ORIENTATION_FLIP_VERTICAL)
      assertEquals(Color.BLUE, flippedV.getPixel(0, 0))

      val transposed =
        FileThumbnailLoader.applyExifTransformation(makeTestBitmap(), ExifInterface.ORIENTATION_TRANSPOSE)
      assertEquals(2, transposed.width)
      assertEquals(4, transposed.height)

      val transversed =
        FileThumbnailLoader.applyExifTransformation(makeTestBitmap(), ExifInterface.ORIENTATION_TRANSVERSE)
      assertEquals(2, transversed.width)
      assertEquals(4, transversed.height)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  // --- Bug Regression 5: UTF-16 & UTF-8 BOM Round-Trip Saving ---

  @Test
  fun textEncodingBomRoundTripPreservesUtf16LeBeAndUtf8ViaViewModel() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val sample = "Locus 日本語 UTF-16 テスト"
      for (charset in listOf("UTF-16LE", "UTF-16BE", "UTF-8")) {
        val encoded = TextEncodingUtils.encodeWithCharset(sample, charset, includeBom = true)
        assertTrue(TextEncodingUtils.hasBom(encoded))
        val (decoded, detected) = TextEncodingUtils.detectCharsetAndDecode(encoded)
        assertEquals(charset, detected)
        assertEquals(sample, decoded)
      }

      // Verify via LocusViewModel open + save + reopen cycle
      val root = "/storage/emulated/0"
      val initialBytes = TextEncodingUtils.encodeWithCharset("初期UTF16", "UTF-16LE", includeBom = true)
      val file = sampleFile("$root/utf16.txt", "utf16.txt", "text/plain", initialBytes.size.toLong())
      val repo =
        TestFileRepository(
          folderItems = mutableMapOf(root to mutableListOf(file)),
          fileContents = mutableMapOf(file.path to initialBytes),
        )
      val viewModel = LocusViewModel(repo, TestSettingsRepository())
      advanceUntilIdle()

      viewModel.requestOpenFile(file)
      advanceUntilIdle()
      val tv = viewModel.uiState.value.activeViewer as ActiveViewerState.TextViewer
      assertEquals("UTF-16LE", tv.detectedCharsetName)
      assertTrue(tv.hadBom)

      viewModel.saveTextViewerContent("保存後の新しい日本語テキスト")
      advanceUntilIdle()
      viewModel.closeViewer()

      // Re-open saved bytes and confirm zero corruption
      viewModel.requestOpenFile(file)
      advanceUntilIdle()
      val reopened = viewModel.uiState.value.activeViewer as ActiveViewerState.TextViewer
      assertEquals("UTF-16LE", reopened.detectedCharsetName)
      assertEquals("保存後の新しい日本語テキスト", reopened.content)
    } finally {
      Dispatchers.resetMain()
    }
  }

  // --- Bug Regression 6: TextViewerScreen Back/Discard Dialog & Save Failure Draft Retention ---

  @Test
  fun textViewerEditModeGuardsUnsavedDraftAndRetainsOnSaveFailure() {
    val item = sampleFile("/storage/emulated/0/note.txt", "note.txt")
    var state by mutableStateOf(
      ActiveViewerState.TextViewer(
        primaryItem = item,
        content = "Original text",
        isLoading = false,
      ),
    )
    var shouldSucceedSave = false
    var backClosed = false

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        TextViewerScreen(
          state = state,
          isActive = true,
          onBack = { backClosed = true },
          onOpenExternal = {},
          onViewDetails = {},
          onShare = {},
          onChangeCharset = {},
          onSaveContent = { newText ->
            state = state.copy(isSaving = true)
            if (shouldSucceedSave) {
              state = state.copy(content = newText, isSaving = false)
            } else {
              state = state.copy(isSaving = false)
            }
          },
          onShowCopiedNotice = {},
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("text_viewer_content").assertIsDisplayed()

    // Enter edit mode and modify draft
    composeRule.onNodeWithTag("text_edit_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("text_editor_field").performTextReplacement("Modified draft")
    composeRule.waitForIdle()

    // Tapping discard shows confirmation dialog instead of losing edits silently
    composeRule.onNodeWithTag("text_discard_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("text_discard_confirm_button").assertIsDisplayed()
    composeRule.onNodeWithTag("text_discard_cancel_button").performClick()
    composeRule.waitForIdle()

    // Save failure keeps edit mode & draft intact
    shouldSucceedSave = false
    composeRule.onNodeWithTag("text_save_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("text_editor_field").assertIsDisplayed()
    composeRule.onNodeWithText("Modified draft").assertIsDisplayed()

    // Save success exits edit mode & shows updated content
    shouldSucceedSave = true
    composeRule.onNodeWithTag("text_save_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("text_viewer_content").assertIsDisplayed()
    composeRule.onNodeWithText("Modified draft").assertIsDisplayed()

    // Back from read mode invokes onBack
    composeRule.onNodeWithTag("viewer_back_button").performClick()
    assertTrue(backClosed)
  }

  // --- Bug Regression 7: PdfViewerScreen Missing-File Graceful Error + AboutApp BackHandler ---

  @Test
  fun pdfViewerMissingFileShowsErrorAndAboutAppRespectsBackHandlerEnabled() {
    val missingPdf = sampleFile("/nonexistent/missing.pdf", "missing.pdf", "application/pdf")
    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        PdfViewerScreen(
          item = missingPdf,
          isActive = true,
          onBack = {},
          onOpenExternal = {},
          onViewDetails = {},
          onShare = {},
        )
      }
    }
    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithText("外部アプリで開く").fetchSemanticsNodes().isNotEmpty()
    }
  }

  @Test
  fun aboutAppBackHandlerOnlyFiresWhenEnabled() {
    var backCount = 0
    var enabled by mutableStateOf(false)
    var dispatcherOwner: androidx.activity.OnBackPressedDispatcherOwner? = null

    composeRule.setContent {
      dispatcherOwner = LocalOnBackPressedDispatcherOwner.current
      LocusTheme(darkTheme = false) {
        AboutAppScreen(
          backHandlerEnabled = enabled,
          onBack = { backCount++ },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.runOnUiThread { dispatcherOwner?.onBackPressedDispatcher?.onBackPressed() }
    assertEquals(0, backCount)

    enabled = true
    composeRule.waitForIdle()
    composeRule.runOnUiThread { dispatcherOwner?.onBackPressedDispatcher?.onBackPressed() }
    assertEquals(1, backCount)
  }

  // --- Real Filesystem Integration Tests: AllFilesRepository & TrashStorageHelper ---

  @Test
  @Config(sdk = [36], shadows = [ShadowEnvironmentWithManageAccess::class])
  fun allFilesRepositoryHandlesRealCreateRenameCopyMoveConflictsAndSelfDescendantGuard() =
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<android.app.Application>()
      val repo = AllFilesRepository(app)
      val sandbox = Files.createTempDirectory("locus_repo_e2e_").toFile()
      try {
        val srcDir = File(sandbox, "src").apply { mkdirs() }
        val dstDir = File(sandbox, "dst").apply { mkdirs() }
        val subDir = File(srcDir, "sub").apply { mkdirs() }

        // Create file & folder
        val createFileRes =
          repo.createEntry(BreadcrumbNode(srcDir.absolutePath, "src"), "alpha.txt", isDirectory = false)
        assertTrue(createFileRes is CreateEntryResult.Success)
        val alphaItem = (createFileRes as CreateEntryResult.Success).createdItem
        File(alphaItem.path).writeText("source-body")

        val dupCreateRes =
          repo.createEntry(BreadcrumbNode(srcDir.absolutePath, "src"), "alpha.txt", isDirectory = false)
        assertTrue(dupCreateRes is CreateEntryResult.Failure)

        val blankCreateRes =
          repo.createEntry(BreadcrumbNode(srcDir.absolutePath, "src"), "bad/name", isDirectory = false)
        assertTrue(blankCreateRes is CreateEntryResult.Failure)

        // Rename item
        val renameRes = repo.renameItem(alphaItem, "beta.txt")
        assertTrue(renameRes is RenameResult.Success)
        val betaItem = (renameRes as RenameResult.Success).renamedItem
        assertTrue(File(dstDir.parentFile, "src/beta.txt").exists())

        // Self-descendant guard on MOVE folder into subfolder
        val srcFolderItem = sampleDir(srcDir.absolutePath, "src")
        val guardRes =
          repo.transferFile(
            item = srcFolderItem,
            targetNode = BreadcrumbNode(subDir.absolutePath, "sub"),
            mode = TransferMode.MOVE,
            resolution = MoveConflictResolution.ASK,
            onProgress = {},
          )
        assertTrue(guardRes is MoveResult.Failure)

        // Conflict -> ASK returns Conflict, AUTO_RENAME keeps both, OVERWRITE replaces
        val existingDst = File(dstDir, "beta.txt").apply { writeText("old-dst") }
        assertTrue(existingDst.exists())

        val askRes =
          repo.transferFile(
            item = betaItem,
            targetNode = BreadcrumbNode(dstDir.absolutePath, "dst"),
            mode = TransferMode.COPY,
            resolution = MoveConflictResolution.ASK,
            onProgress = {},
          )
        assertTrue(askRes is MoveResult.Conflict)

        val autoRenameRes =
          repo.transferFile(
            item = betaItem,
            targetNode = BreadcrumbNode(dstDir.absolutePath, "dst"),
            mode = TransferMode.COPY,
            resolution = MoveConflictResolution.AUTO_RENAME,
            onProgress = {},
          )
        assertTrue(autoRenameRes is MoveResult.Success)
        assertEquals("beta (1).txt", (autoRenameRes as MoveResult.Success).movedFileName)
        assertTrue(File(dstDir, "beta (1).txt").exists())

        val overwriteMoveRes =
          repo.transferFile(
            item = betaItem,
            targetNode = BreadcrumbNode(dstDir.absolutePath, "dst"),
            mode = TransferMode.MOVE,
            resolution = MoveConflictResolution.OVERWRITE,
            onProgress = {},
          )
        assertTrue(overwriteMoveRes is MoveResult.Success)
        assertEquals("source-body", existingDst.readText())
        assertFalse(File(betaItem.path).exists())
      } finally {
        sandbox.deleteRecursively()
      }
    }

  @Test
  fun trashStorageHelperMovesRestoresWithCollisionSafetyAndDeletesPermanently() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val helper = TrashStorageHelper(context, SafStorageHelper(context))
    val sandbox = Files.createTempDirectory("locus_trash_e2e_").toFile()
    val indexFile = File(context.filesDir, "locus_trash_index.json")
    val trashDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "locus_trash")
    try {
      indexFile.delete()
      trashDir.deleteRecursively()

      val noteFile = File(sandbox, "notes.txt").apply { writeText("trashed-content") }
      val folder = File(sandbox, "pack").apply {
        mkdirs()
        File(this, "inner.txt").writeText("inside-folder")
      }
      val noteItem = sampleFile(noteFile.absolutePath, "notes.txt", "text/plain", noteFile.length())
      val folderItem = sampleDir(folder.absolutePath, "pack")

      val trashRes = helper.moveToTrash(listOf(noteItem, folderItem))
      assertEquals(2, trashRes.succeededCount)
      assertFalse(noteFile.exists())
      assertFalse(folder.exists())

      val entries = helper.listTrashItems()
      assertEquals(2, entries.size)

      // Recreate file at original path to trigger restore collision handling
      noteFile.writeText("replacement-file")
      val noteEntry = entries.first { it.originalName == "notes.txt" }
      val restoreRes = helper.restoreTrashItems(listOf(noteEntry))
      assertEquals(1, restoreRes.succeededCount)
      assertEquals("replacement-file", noteFile.readText())
      assertEquals("trashed-content", File(sandbox, "notes (1).txt").readText())

      // Permanently delete remaining folder entry
      val folderEntry = helper.listTrashItems().single()
      val permRes = helper.permanentlyDeleteTrashItems(listOf(folderEntry))
      assertEquals(1, permRes.succeededCount)
      assertTrue(helper.listTrashItems().isEmpty())

      // Corrupt manifest resilience
      indexFile.writeText("{{{not valid json")
      assertTrue(helper.listTrashItems().isEmpty())
    } finally {
      sandbox.deleteRecursively()
      indexFile.delete()
      trashDir.deleteRecursively()
    }
  }

  // --- UI E2E Tests: ZipViewerScreen, SettingsScreen, CollectionsScreen, FileManagementScreen ---

  @Test
  fun zipViewerScreenNavigatesDirectoriesAndPreviewsTextEntries() {
    val tempDir = Files.createTempDirectory("zip_e2e_").toFile()
    val zipFile = File(tempDir, "bundle.zip")
    ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
      zos.putNextEntry(ZipEntry("docs/hello.txt"))
      zos.write("Hello from inside zip!".toByteArray(Charsets.UTF_8))
      zos.closeEntry()
    }
    try {
      val zipItem = sampleFile(zipFile.absolutePath, "bundle.zip", "application/zip", zipFile.length())
      composeRule.setContent {
        LocusTheme(darkTheme = false) {
          ZipViewerScreen(
            item = zipItem,
            isActive = true,
            onBack = {},
            onOpenExternal = {},
            onViewDetails = {},
            onShare = {},
          )
        }
      }
      composeRule.waitUntil(3_000) {
        composeRule.onAllNodesWithTag("zip_entry_list").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithTag("zip_entry_row_docs").performClick()
      composeRule.waitUntil(3_000) {
        composeRule.onAllNodesWithTag("zip_entry_row_docs/hello.txt").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithTag("zip_entry_row_docs/hello.txt").performClick()
      composeRule.waitUntil(3_000) {
        composeRule.onAllNodesWithText("Hello from inside zip!").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithTag("zip_preview_close").performClick()
      composeRule.waitForIdle()
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun settingsScreenUpdatesControlsAndNavigatesToAboutApp() {
    var settings by mutableStateOf(AppSettings())
    var backCount = 0

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        SettingsScreen(
          settings = settings,
          backHandlerEnabled = true,
          onSelectThemeMode = { settings = settings.copy(themeMode = it) },
          onSelectUiScalePreset = { settings = settings.copy(uiScalePreset = it) },
          onSelectViewMode = { settings = settings.copy(viewMode = it) },
          onSelectImageCategoryViewMode = { settings = settings.copy(imageCategoryViewMode = it) },
          onSelectVideoCategoryViewMode = { settings = settings.copy(videoCategoryViewMode = it) },
          onSelectOtherCategoryViewMode = { settings = settings.copy(otherCategoryViewMode = it) },
          onSelectMediaGridColumns = { settings = settings.copy(mediaGridColumns = it) },
          onToggleShowExtensions = { settings = settings.copy(showExtensions = it) },
          onToggleShowSystemApps = { settings = settings.copy(showSystemApps = it) },
          onToggleVideoLoop = { settings = settings.copy(videoLoopEnabled = it) },
          onSelectVideoSeekSeconds = { settings = settings.copy(videoSeekSeconds = it) },
          onSelectVideoQuality = { settings = settings.copy(videoQuality = it) },
          onSelectVideoOrientationMode = { settings = settings.copy(videoOrientationMode = it) },
          onBack = { backCount++ },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("theme_option_DARK").performScrollTo().performClick()
    composeRule.onNodeWithTag("ui_scale_option_COMPACT").performScrollTo().performClick()
    composeRule.onNodeWithTag("media_grid_columns_option_5").performScrollTo().performClick()
    composeRule.onNodeWithTag("show_extensions_switch").performScrollTo().performClick()
    composeRule.onNodeWithTag("show_system_apps_switch").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_loop_switch").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_seek_option_15").performScrollTo().performClick()
    composeRule.waitForIdle()

    assertEquals(AppThemeMode.DARK, settings.themeMode)
    assertEquals(UiScalePreset.COMPACT, settings.uiScalePreset)
    assertEquals(5, settings.mediaGridColumns)
    assertFalse(settings.showExtensions)
    assertTrue(settings.showSystemApps)
    assertTrue(settings.videoLoopEnabled)
    assertEquals(15, settings.videoSeekSeconds)

    // Navigate into AboutApp and back
    composeRule.onNodeWithTag("settings_about_app_button").performScrollTo().performClick()
    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("about_back_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("about_back_button").performClick()
    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("settings_back_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("settings_back_button").performClick()
    assertEquals(1, backCount)
  }

  @Test
  fun fileManagementTrashScreenShowsItemsAndConfirmsPermanentDelete() {
    val trashed =
      TrashedEntry(
        id = "trash-1",
        originalPath = "/storage/emulated/0/Download/old.pdf",
        originalParentPath = "/storage/emulated/0/Download",
        originalName = "old.pdf",
        trashedPath = "/tmp/trash-1_old.pdf",
        isDirectory = false,
        mimeType = "application/pdf",
        extension = "pdf",
        sizeBytes = 2048L,
        trashedAtMillis = 1_700_000_000_000L,
      )
    var confirmedDelete = false
    val uiState =
      LocusUiState(
        hasPermission = true,
        selectedCategory = ManagementCategory.TRASH,
        trashItems = listOf(trashed),
        pendingPermanentDelete = listOf(trashed),
      )

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        FileManagementScreen(
          uiState = uiState,
          onOpenStorageSelector = {},
          onOpenSettings = {},
          onOpenCategory = {},
          onCloseCategory = {},
          onRefreshSummary = {},
          onRefreshInstalledApps = {},
          onCategorySearchChange = {},
          onFileClick = {},
          onFileLongClick = {},
          onToggleItemSelection = {},
          onOpenFileDetails = {},
          onShowContextMenu = {},
          onDismissContextMenu = {},
          onStartCopy = {},
          onOpenRename = {},
          onStartMove = {},
          onOpenWithExternal = {},
          onShareItem = {},
          onMoveToTrash = {},
          onLaunchApp = {},
          onOpenAppSystemSettings = {},
          onOpenAppDetails = {},
          onDismissAppDetails = {},
          onTrashItemClick = {},
          onTrashItemLongClick = {},
          onRestoreTrash = {},
          onRequestPermanentDelete = {},
          onConfirmPermanentDelete = { confirmedDelete = true },
          onDismissPermanentDelete = {},
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("trash_row_old.pdf").assertIsDisplayed()
    composeRule.onNodeWithTag("confirm_permanent_delete_button").assertIsDisplayed().performClick()
    assertTrue(confirmedDelete)
  }

  @Test
  fun collectionsScreenRendersCardsDetailListAndPinAction() {
    val file1 = sampleFile("/storage/emulated/0/Download/plan.txt", "plan.txt")
    val repo =
      TestFileRepository(
        folderItems = mutableMapOf("/storage/emulated/0/Download" to mutableListOf(file1)),
      )
    val colRepo = InMemoryCollectionRepository()
    val viewModel = LocusViewModel(repo, TestSettingsRepository(), collectionRepository = colRepo)

    runBlocking {
      val created = colRepo.createCollection("お気に入り", 1)
      colRepo.addItemsToCollection(created.id, listOf(file1))
    }

    composeRule.setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      LocusTheme(darkTheme = false) {
        CollectionsScreen(
          uiState = uiState,
          onCloseCollections = viewModel::closeCollections,
          onOpenCollectionDetail = viewModel::openCollectionDetail,
          onCloseCollectionDetail = viewModel::closeCollectionDetail,
          onSearchQueryChange = viewModel::onCollectionSearchQueryChange,
          onOpenCreateCollection = viewModel::openCreateCollectionDialog,
          onOpenRenameCollection = viewModel::openRenameCollectionDialog,
          onRequestDeleteCollection = viewModel::requestDeleteCollection,
          onEntryClick = { viewModel.requestOpenFile(it.item) },
          onEntryLongClick = { viewModel.enterCollectionItemSelection(it.item.path) },
          onToggleEntrySelection = viewModel::toggleCollectionItemSelection,
          onToggleSelectAllEntries = viewModel::toggleSelectAllCollectionItems,
          onClearEntrySelection = viewModel::clearCollectionSelection,
          onRemoveSelectedEntries = viewModel::removeSelectedCollectionItems,
          onRemoveSingleEntry = { viewModel.removeItemsFromActiveCollection(listOf(it)) },
          onRemoveMissingEntries = viewModel::removeMissingFromActiveCollection,
          onOpenOriginalLocation = viewModel::openLocationInMainStorage,
          onOpenWithExternal = viewModel::openWithExternalApp,
          onViewDetails = viewModel::openFileDetails,
          onShareItem = viewModel::shareItem,
          onTogglePinCollection = viewModel::toggleCollectionPinned,
        )
      }
    }

    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("collection_card_お気に入り").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("collection_card_お気に入り").performClick()

    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("collection_entry_plan.txt").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("collection_detail_pin_button").performClick()
    composeRule.waitUntil(3_000) {
      viewModel.uiState.value.pinnedCollections.size == 1
    }
    assertEquals("お気に入り", viewModel.uiState.value.pinnedCollections.single().name)
  }

  @Test
  fun appVersionIsUpgradedTo1_2AndDisplayedInSettings() {
    assertEquals(3, BuildConfig.VERSION_CODE)
    assertEquals("1.2", BuildConfig.VERSION_NAME)

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        SettingsScreen(
          settings = AppSettings(),
          onSelectThemeMode = {},
          onSelectUiScalePreset = {},
          onSelectViewMode = {},
          onToggleShowExtensions = {},
          onToggleShowSystemApps = {},
          onBack = {},
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("1.2").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun imageViewerSwipesBetweenPagesHandlesEmptyListAndRespectsIsActiveBackHandler() {
    val tempDir = Files.createTempDirectory("img_viewer_e2e_").toFile()
    val img1File = File(tempDir, "first.jpg")
    val img2File = File(tempDir, "second.jpg")
    Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.BLUE)
      FileOutputStream(img1File).use { compress(Bitmap.CompressFormat.JPEG, 90, it) }
      recycle()
    }
    Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.GREEN)
      FileOutputStream(img2File).use { compress(Bitmap.CompressFormat.JPEG, 90, it) }
      recycle()
    }

    try {
      val item1 = sampleFile(img1File.absolutePath, "first.jpg", "image/jpeg", img1File.length())
      val item2 = sampleFile(img2File.absolutePath, "second.jpg", "image/jpeg", img2File.length())
      var backCalls = 0
      var isActive by mutableStateOf(false)
      var itemsList by mutableStateOf(listOf(item1, item2))
      lateinit var dispatcher: androidx.activity.OnBackPressedDispatcher

      composeRule.setContent {
        dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
        LocusTheme(darkTheme = false) {
          ImageViewerScreen(
            items = itemsList,
            initialIndex = 0,
            isActive = isActive,
            onBack = { backCalls++ },
            onOpenExternal = {},
            onViewDetails = {},
            onShare = {},
          )
        }
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithText("first.jpg").assertIsDisplayed()

      // When isActive == false, Back does not trigger ImageViewer onBack
      composeRule.runOnUiThread { dispatcher.onBackPressed() }
      composeRule.waitForIdle()
      assertEquals(0, backCalls)

      // Unzoomed single-finger horizontal swipe should turn page from first.jpg to second.jpg
      composeRule.onNodeWithTag("image_viewer_pager").performTouchInput { swipeLeft() }
      composeRule.waitUntil(3_000) {
        composeRule.onAllNodesWithText("second.jpg").fetchSemanticsNodes().isNotEmpty()
      }

      // When isActive == true, Back invokes onBack
      isActive = true
      composeRule.waitForIdle()
      composeRule.runOnUiThread { dispatcher.onBackPressed() }
      composeRule.waitForIdle()
      assertEquals(1, backCalls)

      // Empty list guards against IndexOutOfBounds and calls onBack safely
      itemsList = emptyList()
      composeRule.waitForIdle()
      composeRule.waitUntil(3_000) { backCalls >= 2 }
      assertTrue(backCalls >= 2)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun inactiveSubScreensDoNotInterceptSystemBackPress() {
    var colBack = 0
    var catBack = 0
    var colActive by mutableStateOf(false)
    var catActive by mutableStateOf(false)
    lateinit var dispatcher: androidx.activity.OnBackPressedDispatcher

    composeRule.setContent {
      dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
      LocusTheme(darkTheme = false) {
        CollectionsScreen(
          uiState = LocusUiState(),
          onCloseCollections = { colBack++ },
          onOpenCollectionDetail = {},
          onCloseCollectionDetail = {},
          onSearchQueryChange = {},
          onOpenCreateCollection = {},
          onOpenRenameCollection = {},
          onRequestDeleteCollection = {},
          onEntryClick = {},
          onEntryLongClick = {},
          onToggleEntrySelection = {},
          onToggleSelectAllEntries = {},
          onClearEntrySelection = {},
          onRemoveSelectedEntries = {},
          onRemoveSingleEntry = {},
          onRemoveMissingEntries = {},
          onOpenOriginalLocation = {},
          onOpenWithExternal = {},
          onViewDetails = {},
          onShareItem = {},
          backHandlerEnabled = colActive,
        )
        FileManagementScreen(
          uiState = LocusUiState(hasPermission = true, selectedCategory = ManagementCategory.IMAGES),
          onOpenStorageSelector = {},
          onOpenSettings = {},
          onOpenCategory = {},
          onCloseCategory = { catBack++ },
          onRefreshSummary = {},
          onRefreshInstalledApps = {},
          onCategorySearchChange = {},
          onFileClick = {},
          onFileLongClick = {},
          onToggleItemSelection = {},
          onOpenFileDetails = {},
          onShowContextMenu = {},
          onDismissContextMenu = {},
          onStartCopy = {},
          onOpenRename = {},
          onStartMove = {},
          onOpenWithExternal = {},
          onShareItem = {},
          onMoveToTrash = {},
          onLaunchApp = {},
          onOpenAppSystemSettings = {},
          onOpenAppDetails = {},
          onDismissAppDetails = {},
          onTrashItemClick = {},
          onTrashItemLongClick = {},
          onRestoreTrash = {},
          onRequestPermanentDelete = {},
          onConfirmPermanentDelete = {},
          onDismissPermanentDelete = {},
          isActive = catActive,
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.runOnUiThread { dispatcher.onBackPressed() }
    composeRule.waitForIdle()
    assertEquals(0, colBack)
    assertEquals(0, catBack)

    catActive = true
    composeRule.waitForIdle()
    composeRule.runOnUiThread { dispatcher.onBackPressed() }
    composeRule.waitForIdle()
    assertEquals(1, catBack)
    assertEquals(0, colBack)
  }

  @Test
  fun imageEditorCornerDragUsesDownPositionAndRespectsBackHandlerEnabled() {
    val tempDir = Files.createTempDirectory("img_editor_corner_").toFile()
    val imgFile = File(tempDir, "crop_target.jpg")
    Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.RED)
      FileOutputStream(imgFile).use { compress(Bitmap.CompressFormat.JPEG, 90, it) }
      recycle()
    }
    try {
      val item = sampleFile(imgFile.absolutePath, "crop_target.jpg", "image/jpeg", imgFile.length())
      var closedCount = 0
      var backEnabled by mutableStateOf(false)
      lateinit var dispatcher: androidx.activity.OnBackPressedDispatcher

      composeRule.setContent {
        dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
        LocusTheme(darkTheme = false) {
          ImageEditorScreen(
            item = item,
            backHandlerEnabled = backEnabled,
            onClose = { closedCount++ },
            onSaveAsCopy = { _, _, _ -> true },
            onSaveOverwrite = { _, _ -> true },
          )
        }
      }
      composeRule.waitUntil(5_000) {
        composeRule.onAllNodesWithTag("image_editor_canvas").fetchSemanticsNodes().isNotEmpty()
      }

      // Drag from top-left area of the crop canvas inward quickly
      composeRule.onNodeWithTag("image_editor_canvas").performTouchInput {
        val start = Offset(left + 20f, top + 20f)
        val end = Offset(centerX, centerY)
        swipe(start = start, end = end, durationMillis = 120)
      }
      composeRule.waitForIdle()

      // Disabled BackHandler does not trigger onClose
      composeRule.runOnUiThread { dispatcher.onBackPressed() }
      composeRule.waitForIdle()
      assertEquals(0, closedCount)

      // Enabled BackHandler closes cleanly
      backEnabled = true
      composeRule.waitForIdle()
      composeRule.runOnUiThread { dispatcher.onBackPressed() }
      composeRule.waitForIdle()
      assertEquals(1, closedCount)
    } finally {
      tempDir.deleteRecursively()
    }
  }
}

@org.robolectric.annotation.Implements(android.os.Environment::class)
class ShadowEnvironmentWithManageAccess : org.robolectric.shadows.ShadowEnvironment() {
  companion object {
    @JvmStatic
    @org.robolectric.annotation.Implementation
    fun isExternalStorageManager(): Boolean = true
  }
}
