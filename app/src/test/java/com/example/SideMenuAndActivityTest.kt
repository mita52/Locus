package com.example

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ActivityActionType
import com.example.data.ActivityLogEntry
import com.example.data.AnalysisFileType
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.CategoryFolderGroup
import com.example.data.CollectionRepository
import com.example.data.CreateEntryResult
import com.example.data.DuplicateFileGroup
import com.example.data.ExtensionUsageStat
import com.example.data.FileCollectionSummary
import com.example.data.FileDetailsInfo
import com.example.data.FileRepository
import com.example.data.FileTypeSummary
import com.example.data.FileViewMode
import com.example.data.InMemoryActivityRepository
import com.example.data.InMemoryCollectionRepository
import com.example.data.InstalledAppInfo
import com.example.data.LocusCollectionsDatabase
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.PinCollectionResult
import com.example.data.RenameResult
import com.example.data.RoomActivityRepository
import com.example.data.RoomCollectionRepository
import com.example.data.SettingsRepository
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageAnalysisChartMode
import com.example.data.StorageAnalysisDestination
import com.example.data.StorageAnalysisReport
import com.example.data.StorageAnalyzer
import com.example.data.StorageCategorySlice
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.StorageSliceCategory
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.ui.LocusUiState
import com.example.ui.LocusViewModel
import com.example.ui.MainTab
import com.example.ui.components.LocusNavigationDrawerSheet
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.FileManagementScreen
import com.example.ui.screens.GlobalSearchScreen
import com.example.ui.screens.LocusBrowserScreen
import com.example.ui.screens.StorageAnalysisScreen
import com.example.ui.theme.LocusTheme
import java.io.File
import java.nio.file.Files
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SideMenuAndActivityTest {

  @get:Rule val composeRule = createComposeRule()

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private class FakeSettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(AppSettings())
    override val settingsFlow: Flow<AppSettings> = state

    override suspend fun setThemeMode(mode: AppThemeMode) {}

    override suspend fun setUiScalePreset(preset: UiScalePreset) {}

    override suspend fun setViewMode(mode: FileViewMode) {}

    override suspend fun setImageCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setVideoCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setOtherCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setMediaGridColumns(columns: Int) {}

    override suspend fun setShowExtensions(show: Boolean) {}

    override suspend fun setShowSystemApps(show: Boolean) {}

    override suspend fun setVideoLoopEnabled(enabled: Boolean) {}

    override suspend fun setVideoSeekSeconds(seconds: Int) {}

    override suspend fun setVideoQuality(quality: VideoQualityPreset) {}

    override suspend fun setVideoOrientationMode(mode: VideoOrientationMode) {}

    override suspend fun setSortBy(sortBy: SortBy) {}

    override suspend fun setSortOrder(sortOrder: SortOrder) {}

    override suspend fun setSort(sortBy: SortBy, sortOrder: SortOrder) {}
  }

  private inner class StubFileRepository : FileRepository {
    private val root =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )
    private val children = mutableListOf<StorageItem>()

    override fun hasAllFilesAccess(): Boolean = true

    override suspend fun getStorageRoots(): List<StorageRoot> = listOf(root)

    override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> = emptyList()

    override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
      Result.failure(UnsupportedOperationException())

    override suspend fun releaseSafTree(treeUriString: String): Result<Unit> = Result.success(Unit)

    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
      Result.success(children.toList())

    override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
      Result.success(emptyList())

    override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
      Result.failure(UnsupportedOperationException())

    override suspend fun transferFile(
      item: StorageItem,
      targetNode: BreadcrumbNode,
      mode: TransferMode,
      resolution: MoveConflictResolution,
      onProgress: (Float?) -> Unit,
    ): MoveResult = MoveResult.Failure("stub")

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult {
      val renamed = item.copy(path = "${item.parentPath}/$newName", displayName = newName)
      return RenameResult.Success(renamed)
    }

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult {
      val item =
        StorageItem(
          path = "${parentNode.path}/$name",
          parentPath = parentNode.path,
          displayName = name,
          extension = if (isDirectory) null else name.substringAfterLast('.', "").ifBlank { null },
          mimeType = if (isDirectory) "" else "text/plain",
          sizeBytes = if (isDirectory) null else 0L,
          lastModifiedMillis = 1_700_000_000_000L,
          isDirectory = isDirectory,
        )
      children.add(item)
      return CreateEntryResult.Success(item)
    }

    override suspend fun scanCategorySummary(includeSystemApps: Boolean): Result<Map<ManagementCategory, Int>> =
      Result.success(emptyMap())

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
      Result.success(emptyList())

    override suspend fun listInstalledApps(includeSystemApps: Boolean): Result<List<InstalledAppInfo>> =
      Result.success(emptyList())

    override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult =
      BatchOperationResult(items.size, emptyList())

    override suspend fun listTrashItems(): Result<List<TrashedEntry>> = Result.success(emptyList())

    override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(entries.size, emptyList())

    override suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(entries.size, emptyList())

    override suspend fun readFileBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>> =
      Result.success(ByteArray(0) to false)

    override suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit> =
      Result.success(Unit)

    override suspend fun saveNewImageCopy(
      sourceItem: StorageItem,
      desiredName: String,
      bytes: ByteArray,
    ): Result<StorageItem> = Result.failure(UnsupportedOperationException())

    override suspend fun saveNewVideoFromFile(
      sourceItem: StorageItem,
      desiredName: String,
      sourceFile: File,
    ): Result<StorageItem> = Result.failure(UnsupportedOperationException())

    override suspend fun overwriteItemFromFile(targetItem: StorageItem, sourceFile: File): Result<Unit> =
      Result.success(Unit)

    override suspend fun refreshExistingItem(item: StorageItem): StorageItem? = item

    var stubReport: StorageAnalysisReport = sampleStorageReport()

    override suspend fun analyzeStorage(): Result<StorageAnalysisReport> = Result.success(stubReport)
  }

  private fun sampleStorageReport(): StorageAnalysisReport {
    val bigVideo =
      StorageItem(
        path = "/storage/emulated/0/Movies/travel.mp4",
        parentPath = "/storage/emulated/0/Movies",
        displayName = "travel.mp4",
        extension = "mp4",
        mimeType = "video/mp4",
        sizeBytes = 120_000_000L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )
    val dupA =
      StorageItem(
        path = "/storage/emulated/0/DCIM/photo_a.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = "photo_a.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 4_000_000L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )
    val dupB =
      StorageItem(
        path = "/storage/emulated/0/Download/photo_copy.jpg",
        parentPath = "/storage/emulated/0/Download",
        displayName = "photo_copy.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 4_000_000L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )
    return StorageAnalysisReport(
      totalBytes = 1_000_000_000L,
      usedBytes = 400_000_000L,
      availableBytes = 600_000_000L,
      scannedFileCount = 3,
      scannedFilesTotalBytes = 128_000_000L,
      slices =
        listOf(
          StorageCategorySlice(StorageSliceCategory.SYSTEM, 232_000_000L, 0, 23.2f),
          StorageCategorySlice(StorageSliceCategory.APPS, 40_000_000L, 12, 4.0f),
          StorageCategorySlice(StorageSliceCategory.VIDEO, 120_000_000L, 1, 12.0f),
          StorageCategorySlice(StorageSliceCategory.IMAGE, 8_000_000L, 2, 0.8f),
          StorageCategorySlice(StorageSliceCategory.FREE, 600_000_000L, 0, 60.0f),
        ),
      largeFiles = listOf(bigVideo, dupA, dupB),
      duplicateGroups =
        listOf(
          DuplicateFileGroup(
            contentHash = "deadbeef1234",
            sizeBytes = 4_000_000L,
            files = listOf(dupA, dupB),
          ),
        ),
      fileTypeSummaries =
        mapOf(
          AnalysisFileType.VIDEO to
            FileTypeSummary(
              fileType = AnalysisFileType.VIDEO,
              fileCount = 2,
              totalBytes = 150_000_000L,
              extensions =
                listOf(
                  ExtensionUsageStat(".mp4", 1, 120_000_000L, 80f, 50f),
                  ExtensionUsageStat(".mkv", 1, 30_000_000L, 20f, 50f),
                ),
            ),
          AnalysisFileType.IMAGE to
            FileTypeSummary(
              fileType = AnalysisFileType.IMAGE,
              fileCount = 2,
              totalBytes = 8_000_000L,
              extensions = listOf(ExtensionUsageStat(".jpg", 2, 8_000_000L, 100f, 100f)),
            ),
        ),
    )
  }

  @Test
  fun `drawer displays items in exact requested order with pinned collections underneath collections`() {
    val pinned =
      listOf(
        FileCollectionSummary(
          id = "p1",
          name = "仕事",
          colorIndex = 0,
          itemCount = 3,
          isPinned = true,
          pinnedAtMillis = 200L,
          createdAtMillis = 100L,
          updatedAtMillis = 200L,
        ),
        FileCollectionSummary(
          id = "p2",
          name = "写真",
          colorIndex = 2,
          itemCount = 7,
          isPinned = true,
          pinnedAtMillis = 150L,
          createdAtMillis = 100L,
          updatedAtMillis = 150L,
        ),
      )

    var openedCollectionId: String? = "unset"
    var storageAnalysisClicks = 0
    var trashClicks = 0
    var activityClicks = 0
    var settingsClicks = 0
    var aboutClicks = 0

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        LocusNavigationDrawerSheet(
          pinnedCollections = pinned,
          isTrashSelected = false,
          onOpenCollections = { openedCollectionId = null },
          onOpenPinnedCollection = { openedCollectionId = it },
          onOpenStorageAnalysis = { storageAnalysisClicks++ },
          onOpenTrash = { trashClicks++ },
          onOpenActivity = { activityClicks++ },
          onOpenSettings = { settingsClicks++ },
          onOpenAboutApp = { aboutClicks++ },
        )
      }
    }
    composeRule.waitForIdle()

    val collectionsBounds = composeRule.onNodeWithTag("drawer_item_collections").getUnclippedBoundsInRoot()
    val pinnedListBounds = composeRule.onNodeWithTag("drawer_pinned_collections_list").getUnclippedBoundsInRoot()
    val globalSearchBounds = composeRule.onNodeWithTag("drawer_global_search_box").getUnclippedBoundsInRoot()
    val storageBounds = composeRule.onNodeWithTag("drawer_item_storage_analysis").getUnclippedBoundsInRoot()
    val trashBounds = composeRule.onNodeWithTag("drawer_item_trash").getUnclippedBoundsInRoot()
    val activityBounds = composeRule.onNodeWithTag("drawer_item_activity").getUnclippedBoundsInRoot()
    val settingsBounds = composeRule.onNodeWithTag("drawer_item_settings").getUnclippedBoundsInRoot()
    val aboutBounds = composeRule.onNodeWithTag("drawer_item_about_locus").getUnclippedBoundsInRoot()

    assertTrue(collectionsBounds.top < pinnedListBounds.top)
    assertTrue(pinnedListBounds.bottom <= globalSearchBounds.top)
    assertTrue(globalSearchBounds.bottom <= storageBounds.top)
    assertTrue(storageBounds.top < trashBounds.top)
    assertTrue(trashBounds.top < activityBounds.top)
    assertTrue(activityBounds.top < settingsBounds.top)
    assertTrue(settingsBounds.top < aboutBounds.top)

    composeRule.onNodeWithTag("drawer_pinned_collection_仕事").performScrollTo().performClick()
    assertEquals("p1", openedCollectionId)

    composeRule.onNodeWithTag("drawer_item_collections").performScrollTo().performClick()
    assertEquals(null, openedCollectionId)

    composeRule.onNodeWithTag("drawer_item_storage_analysis").performScrollTo().performClick()
    assertEquals(1, storageAnalysisClicks)

    composeRule.onNodeWithTag("drawer_item_trash").performScrollTo().performClick()
    assertEquals(1, trashClicks)

    composeRule.onNodeWithTag("drawer_item_activity").performScrollTo().performClick()
    assertEquals(1, activityClicks)

    composeRule.onNodeWithTag("drawer_item_settings").performScrollTo().performClick()
    assertEquals(1, settingsClicks)

    composeRule.onNodeWithTag("drawer_item_about_locus").performScrollTo().performClick()
    assertEquals(1, aboutClicks)
  }

  @Test
  fun `room collection repository enforces max 50 pinned collections`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db =
      Room.inMemoryDatabaseBuilder(context, LocusCollectionsDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    try {
      val repo = RoomCollectionRepository(db.collectionDao())
      val activityRepo = RoomActivityRepository(db.activityDao())

      runBlocking {
        val createdIds =
          (1..52).map { idx -> repo.createCollection("Col $idx", idx % 6).id }

        for (i in 0 until CollectionRepository.MAX_PINNED_COLLECTIONS) {
          assertEquals(
            PinCollectionResult.PINNED,
            repo.setCollectionPinned(createdIds[i], pinned = true),
          )
        }

        // 51st must be rejected
        assertEquals(
          PinCollectionResult.LIMIT_REACHED,
          repo.setCollectionPinned(createdIds[50], pinned = true),
        )

        val summariesAfterLimit = repo.collectionsFlow.first()
        assertEquals(50, summariesAfterLimit.count { it.isPinned })

        // Unpinning one frees a slot
        assertEquals(
          PinCollectionResult.UNPINNED,
          repo.setCollectionPinned(createdIds[0], pinned = false),
        )
        assertEquals(
          PinCollectionResult.PINNED,
          repo.setCollectionPinned(createdIds[50], pinned = true),
        )

        val summariesAfterSwap = repo.collectionsFlow.first()
        assertEquals(50, summariesAfterSwap.count { it.isPinned })

        // Verify RoomActivityRepository persists and clears logs
        activityRepo.logActivity(ActivityActionType.CREATE_FILE, "memo.txt", "内部ストレージ")
        assertEquals(1, activityRepo.activitiesFlow.first().size)
        activityRepo.clearAll()
        assertEquals(0, activityRepo.activitiesFlow.first().size)
      }
    } finally {
      db.close()
    }
  }

  @Test
  fun `viewModel records activity logs and navigates drawer destinations`() = runTest {
    val collectionRepo = InMemoryCollectionRepository()
    val activityRepo = InMemoryActivityRepository()
    val viewModel =
      LocusViewModel(
        repository = StubFileRepository(),
        settingsRepository = FakeSettingsRepository(),
        collectionRepository = collectionRepo,
        activityRepository = activityRepo,
      )
    advanceUntilIdle()

    // Create folder & collection & pin
    viewModel.createNewEntry("ProjectDocs", isDirectory = true)
    viewModel.createCollection("仕事", colorIndex = 0)
    advanceUntilIdle()

    val createdCol = viewModel.uiState.value.collections.first()
    viewModel.toggleCollectionPinned(createdCol)
    advanceUntilIdle()

    assertEquals(1, viewModel.uiState.value.pinnedCollections.size)
    assertTrue(viewModel.uiState.value.activityLogs.any { it.actionType == ActivityActionType.CREATE_FOLDER })
    assertTrue(viewModel.uiState.value.activityLogs.any { it.actionType == ActivityActionType.COLLECTION_CREATED })
    assertTrue(viewModel.uiState.value.activityLogs.any { it.actionType == ActivityActionType.COLLECTION_PINNED })

    // Drawer destinations & Storage Analysis multi-step navigation
    viewModel.openStorageAnalysis()
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.isStorageAnalysisOpen)
    assertFalse(viewModel.uiState.value.isActivityOpen)
    assertEquals(StorageAnalysisDestination.Overview, viewModel.uiState.value.storageAnalysisDestination)
    assertTrue(viewModel.uiState.value.storageAnalysisReport != null)

    viewModel.navigateStorageAnalysis(StorageAnalysisDestination.FormatTypePicker)
    assertEquals(
      StorageAnalysisDestination.FormatTypePicker,
      viewModel.uiState.value.storageAnalysisDestination,
    )
    viewModel.navigateStorageAnalysis(
      StorageAnalysisDestination.FormatExtensionChart(AnalysisFileType.VIDEO),
    )
    assertEquals(
      StorageAnalysisDestination.FormatExtensionChart(AnalysisFileType.VIDEO),
      viewModel.uiState.value.storageAnalysisDestination,
    )
    viewModel.setStorageAnalysisChartMode(StorageAnalysisChartMode.BAR)
    assertEquals(StorageAnalysisChartMode.BAR, viewModel.uiState.value.storageAnalysisChartMode)

    // Back step by step: FormatExtensionChart -> FormatTypePicker -> Overview -> closed
    assertTrue(viewModel.navigateStorageAnalysisBack())
    assertEquals(
      StorageAnalysisDestination.FormatTypePicker,
      viewModel.uiState.value.storageAnalysisDestination,
    )
    assertTrue(viewModel.navigateStorageAnalysisBack())
    assertEquals(StorageAnalysisDestination.Overview, viewModel.uiState.value.storageAnalysisDestination)
    assertTrue(viewModel.navigateStorageAnalysisBack())
    assertFalse(viewModel.uiState.value.isStorageAnalysisOpen)

    viewModel.openActivity()
    assertTrue(viewModel.uiState.value.isActivityOpen)
    assertFalse(viewModel.uiState.value.isStorageAnalysisOpen)

    viewModel.openAboutApp()
    assertTrue(viewModel.uiState.value.isAboutAppOpen)
    assertFalse(viewModel.uiState.value.isActivityOpen)

    viewModel.openTrashFromDrawer()
    advanceUntilIdle()
    assertEquals(MainTab.FILE_MANAGEMENT, viewModel.uiState.value.selectedTab)
    assertEquals(ManagementCategory.TRASH, viewModel.uiState.value.selectedCategory)
    assertFalse(viewModel.uiState.value.isAboutAppOpen)

    viewModel.clearActivityLogs()
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.activityLogs.isEmpty())
  }

  @Test
  fun `drawer hides pinned hint text when no collections are pinned`() {
    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        LocusNavigationDrawerSheet(
          pinnedCollections = emptyList(),
          isTrashSelected = false,
          onOpenCollections = {},
          onOpenPinnedCollection = {},
          onOpenStorageAnalysis = {},
          onOpenTrash = {},
          onOpenActivity = {},
          onOpenSettings = {},
          onOpenAboutApp = {},
        )
      }
    }
    composeRule.waitForIdle()
    assertEquals(0, composeRule.onAllNodesWithText("ピン留めしたコレクションが表示されます", substring = true).fetchSemanticsNodes().size)
    composeRule.onNodeWithTag("drawer_item_collections").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_storage_analysis").assertIsDisplayed()
  }

  @Test
  fun `storage analyzer builds accurate slices large files exact duplicates and extension stats`() {
    val tempDir = Files.createTempDirectory("locus_analyzer_test").toFile()
    try {
      val videoFile = File(tempDir, "clip.mp4").apply { writeBytes(ByteArray(500) { 1 }) }
      val dup1 = File(tempDir, "dup1.jpg").apply { writeBytes("identical-image-payload".repeat(10).toByteArray()) }
      val dup2 = File(tempDir, "dup2.jpg").apply { writeBytes("identical-image-payload".repeat(10).toByteArray()) }
      val sameSizeDiff = File(tempDir, "diff.jpg").apply { writeBytes("different-image-payload".repeat(10).toByteArray()) }
      val noExt = File(tempDir, "README").apply { writeBytes("notes".toByteArray()) }

      val items =
        listOf(videoFile, dup1, dup2, sameSizeDiff, noExt).map { f ->
          StorageItem(
            path = f.absolutePath,
            parentPath = tempDir.absolutePath,
            displayName = f.name,
            extension = f.name.substringAfterLast('.', "").ifBlank { null },
            mimeType =
              when {
                f.name.endsWith(".mp4") -> "video/mp4"
                f.name.endsWith(".jpg") -> "image/jpeg"
                else -> "application/octet-stream"
              },
            sizeBytes = f.length(),
            lastModifiedMillis = f.lastModified(),
            isDirectory = false,
          )
        }

      val report =
        StorageAnalyzer.buildReport(
          totalBytes = 10_000L,
          availableBytes = 4_000L,
          files = items,
        )

      val scannedTotal = items.sumOf { it.sizeBytes ?: 0L }
      assertEquals(10_000L, report.totalBytes)
      assertEquals(6_000L, report.usedBytes)
      assertEquals(scannedTotal, report.scannedFilesTotalBytes)

      val systemSlice = report.slices.first { it.category == StorageSliceCategory.SYSTEM }
      assertEquals(6_000L - scannedTotal, systemSlice.bytes)
      val freeSlice = report.slices.first { it.category == StorageSliceCategory.FREE }
      assertEquals(4_000L, freeSlice.bytes)
      assertEquals(40f, freeSlice.percentage, 0.01f)

      // Largest file is clip.mp4 (500 bytes)
      assertEquals("clip.mp4", report.largeFiles.first().displayName)

      // Exact SHA-256 duplicates: dup1.jpg and dup2.jpg grouped; diff.jpg excluded
      assertEquals(1, report.duplicateGroups.size)
      assertEquals(listOf("dup1.jpg", "dup2.jpg"), report.duplicateGroups.first().files.map { it.displayName })

      // Extension stats under VIDEO and OTHER
      val videoSummary = report.fileTypeSummaries[AnalysisFileType.VIDEO]!!
      assertEquals(1, videoSummary.fileCount)
      assertEquals(".mp4", videoSummary.extensions.first().extensionLabel)
      assertEquals(100f, videoSummary.extensions.first().sizePercentage, 0.01f)

      val otherSummary = report.fileTypeSummaries[AnalysisFileType.OTHER]!!
      assertEquals("拡張子なし", otherSummary.extensions.first().extensionLabel)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `storage analyzer separates user installed apps from system slice and excludes rom apks`() {
    val fileItem =
      StorageItem(
        path = "/storage/emulated/0/Download/archive.zip",
        parentPath = "/storage/emulated/0/Download",
        displayName = "archive.zip",
        extension = "zip",
        mimeType = "application/zip",
        sizeBytes = 1_000L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )
    val installedApps =
      listOf(
        InstalledAppInfo(
          packageName = "com.example.userapp",
          appName = "User App",
          versionName = "1.0",
          versionCode = 1L,
          isSystemApp = false,
          apkSizeBytes = 2_500L,
          installedTimeMillis = 1_700_000_000_000L,
          lastUpdateTimeMillis = 1_700_000_000_000L,
          sourceApkPath = "/data/app/~~abc/com.example.userapp/base.apk",
          hasLaunchIntent = true,
        ),
        InstalledAppInfo(
          packageName = "com.google.updatedsys",
          appName = "Updated System App",
          versionName = "2.0",
          versionCode = 2L,
          isSystemApp = true,
          apkSizeBytes = 500L,
          installedTimeMillis = 1_700_000_000_000L,
          lastUpdateTimeMillis = 1_700_000_000_000L,
          sourceApkPath = "/data/app/~~def/com.google.updatedsys/base.apk",
          hasLaunchIntent = true,
        ),
        InstalledAppInfo(
          packageName = "com.android.romonly",
          appName = "ROM System App",
          versionName = "16",
          versionCode = 16L,
          isSystemApp = true,
          apkSizeBytes = 1_200L,
          installedTimeMillis = 1_700_000_000_000L,
          lastUpdateTimeMillis = 1_700_000_000_000L,
          sourceApkPath = "/system/priv-app/RomOnly/RomOnly.apk",
          hasLaunchIntent = false,
        ),
      )

    val report =
      StorageAnalyzer.buildReport(
        totalBytes = 10_000L,
        availableBytes = 4_000L,
        files = listOf(fileItem),
        installedApps = installedApps,
      )

    assertEquals(2, report.installedAppCount)
    assertEquals(3_000L, report.installedAppsTotalBytes)

    val appsSlice = report.slices.first { it.category == StorageSliceCategory.APPS }
    assertEquals(3_000L, appsSlice.bytes)
    assertEquals(2, appsSlice.fileCount)
    assertEquals(30f, appsSlice.percentage, 0.01f)

    // System = used (6000) - scanned files (1000) - user/data apps (3000) = 2000
    val systemSlice = report.slices.first { it.category == StorageSliceCategory.SYSTEM }
    assertEquals(2_000L, systemSlice.bytes)
    assertEquals(20f, systemSlice.percentage, 0.01f)
  }

  @Test
  fun `storage analysis screen navigates overview to format type picker to pie and bar chart`() {
    val report = sampleStorageReport()
    var destination by mutableStateOf<StorageAnalysisDestination>(StorageAnalysisDestination.Overview)
    var chartMode by mutableStateOf(StorageAnalysisChartMode.PIE)
    var backToBrowserCalled = false

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        StorageAnalysisScreen(
          hasPermission = true,
          report = report,
          isLoading = false,
          errorMessage = null,
          destination = destination,
          chartMode = chartMode,
          onBack = {
            when (destination) {
              is StorageAnalysisDestination.FormatExtensionChart ->
                destination = StorageAnalysisDestination.FormatTypePicker
              StorageAnalysisDestination.FormatTypePicker,
              StorageAnalysisDestination.LargeFiles,
              StorageAnalysisDestination.DuplicateFiles ->
                destination = StorageAnalysisDestination.Overview
              StorageAnalysisDestination.Overview -> backToBrowserCalled = true
            }
          },
          onRefresh = {},
          onRequestPermission = {},
          onNavigate = { destination = it },
          onSelectChartMode = { chartMode = it },
          onOpenFile = {},
          onFileDetails = {},
          onMoveToTrash = {},
        )
      }
    }
    composeRule.waitForIdle()

    // Step 1: Overview pie chart & tool buttons & Apps slice legend
    composeRule.onNodeWithTag("storage_overview_pie_chart").assertIsDisplayed()
    composeRule.onNodeWithTag("storage_analysis_overview")
      .performScrollToNode(hasTestTag("storage_analysis_large_files_button"))
    composeRule.onNodeWithText("アプリ").assertExists()
    composeRule.onNodeWithTag("storage_analysis_large_files_button").assertIsDisplayed()
    composeRule.onNodeWithTag("storage_analysis_overview")
      .performScrollToNode(hasTestTag("storage_analysis_duplicates_button"))
    composeRule.onNodeWithTag("storage_analysis_duplicates_button").assertIsDisplayed()
    composeRule.onNodeWithTag("storage_analysis_overview")
      .performScrollToNode(hasTestTag("storage_analysis_format_ratio_button"))
    composeRule.onNodeWithTag("storage_analysis_format_ratio_button").performClick()
    composeRule.waitForIdle()

    // Step 2: File Type selection screen
    composeRule.onNodeWithTag("storage_format_picker_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("analysis_type_card_video").performClick()
    composeRule.waitForIdle()

    // Step 3: Chart display (Pie -> Bar toggle)
    composeRule.onNodeWithTag("storage_format_chart_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("storage_extension_pie_chart").assertIsDisplayed()
    composeRule.onNodeWithText(".mp4").assertIsDisplayed()

    composeRule.onNodeWithTag("format_chart_mode_bar").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("storage_extension_bar_chart").assertIsDisplayed()

    // Navigate back step-by-step
    composeRule.onNodeWithTag("storage_analysis_back_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("storage_format_picker_screen").assertIsDisplayed()

    composeRule.onNodeWithTag("storage_analysis_back_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("storage_analysis_overview").assertIsDisplayed()

    // Test Large Files & Duplicate Files sub-screens
    composeRule.onNodeWithTag("storage_analysis_overview")
      .performScrollToNode(hasTestTag("storage_analysis_large_files_button"))
    composeRule.onNodeWithTag("storage_analysis_large_files_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("storage_large_files_screen").assertIsDisplayed()
    composeRule.onNodeWithText("travel.mp4").assertIsDisplayed()
    composeRule.onNodeWithTag("storage_analysis_back_button").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("storage_analysis_overview")
      .performScrollToNode(hasTestTag("storage_analysis_duplicates_button"))
    composeRule.onNodeWithTag("storage_analysis_duplicates_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("storage_duplicates_screen").assertIsDisplayed()
    composeRule.onNodeWithText("photo_a.jpg").assertIsDisplayed()
    composeRule.onNodeWithText("photo_copy.jpg").assertIsDisplayed()
    composeRule.onNodeWithTag("trash_duplicate_group_deadbeef1234").assertIsDisplayed()

    composeRule.onNodeWithTag("storage_analysis_back_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("storage_analysis_back_button").performClick()
    assertTrue(backToBrowserCalled)
  }

  @Test
  fun `activity screen filters logs and handles clear confirmation`() {
    var activityCleared = false
    var activityBackClicked = false
    val sampleLogs =
      listOf(
        ActivityLogEntry(
          id = "1",
          actionType = ActivityActionType.CREATE_FILE,
          title = "notes.txt",
          detail = "内部ストレージ に新規作成",
          timestampMillis = 1_700_000_000_000L,
        ),
        ActivityLogEntry(
          id = "2",
          actionType = ActivityActionType.EDIT_IMAGE,
          title = "photo.jpg",
          detail = "画像を上書き保存",
          timestampMillis = 1_700_000_100_000L,
        ),
      )

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        ActivityScreen(
          logs = sampleLogs,
          onClearLogs = { activityCleared = true },
          onBack = { activityBackClicked = true },
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("notes.txt").assertIsDisplayed()
    composeRule.onNodeWithText("photo.jpg").assertIsDisplayed()

    // Filter to edits only
    composeRule.onNodeWithTag("activity_filter_edits").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("photo.jpg").assertIsDisplayed()
    assertEquals(0, composeRule.onAllNodesWithText("notes.txt").fetchSemanticsNodes().size)

    // Clear logs confirmation
    composeRule.onNodeWithTag("activity_clear_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("activity_clear_confirm_button").performClick()
    assertTrue(activityCleared)

    composeRule.onNodeWithTag("activity_back_button").performClick()
    assertTrue(activityBackClicked)
  }

  @Test
  fun `browser screen restores top menu button and opens drawer`() {
    val snackbarHostState = SnackbarHostState()
    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        LocusBrowserScreen(
          uiState = LocusUiState(hasPermission = true),
          snackbarHostState = snackbarHostState,
          onSelectTab = {},
          onOpenSettings = {},
          onCloseSettings = {},
          onSelectThemeMode = {},
          onSelectViewMode = {},
          onToggleShowExtensions = {},
          onToggleShowSystemApps = {},
          onRequestAllFilesPermission = {},
          onOpenStorageSelector = {},
          onCloseStorageSelector = {},
          onSwitchRoot = {},
          onLaunchSafTreePicker = {},
          onReleaseSafRoot = {},
          onNavigateUp = {},
          onNavigateBreadcrumb = {},
          onSearchQueryChange = {},
          onFolderClick = {},
          onFileClick = {},
          onFileDetailsClick = {},
          onOpenWithExternal = {},
          onShareItem = {},
          onEnterSelectionMode = {},
          onToggleItemSelection = {},
          onToggleSelectAllItems = {},
          onClearSelection = {},
          onMoveSelectedItems = {},
          onCopySelectedItems = {},
          onTrashSelectedItems = {},
          onMoveToTrash = {},
          onShowContextMenu = {},
          onDismissContextMenu = {},
          onStartCopy = {},
          onOpenRename = {},
          onConfirmRename = {},
          onDismissRename = {},
          onOpenCreateDialog = {},
          onConfirmCreateEntry = { _, _ -> },
          onDismissCreateDialog = {},
          onRetry = {},
          onDismissDetails = {},
          onStartMove = {},
          onDismissMoveFlow = {},
          onSwitchPickerRoot = {},
          onOpenPickerFolder = {},
          onNavigatePickerBreadcrumb = {},
          onSelectMoveDestination = {},
          onBackFromMoveConfirm = {},
          onExecuteMove = {},
          onDismissConflictDialog = {},
          onOpenCategory = {},
          onCloseCategory = {},
          onRefreshCategorySummary = {},
          onRefreshInstalledApps = {},
          onCategorySearchChange = {},
          onLaunchApp = {},
          onOpenAppSystemSettings = {},
          onOpenAppDetails = {},
          onDismissAppDetails = {},
          onEnterTrashSelection = {},
          onToggleTrashSelection = {},
          onToggleSelectAllTrash = {},
          onClearTrashSelection = {},
          onRestoreTrash = {},
          onRequestPermanentDelete = {},
          onConfirmPermanentDelete = {},
          onDismissPermanentDelete = {},
          onCloseViewer = {},
          onChangeTextViewerCharset = {},
          onSaveTextViewerContent = {},
          onShowCopiedNotice = {},
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("open_drawer_button").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("navigation_drawer_sheet").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_collections").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_global_search_box").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_storage_analysis").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_trash").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_activity").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_settings").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_about_locus").assertIsDisplayed()
  }

  @Test
  fun `drawer global search shows live results and opens full search screen`() {
    val sampleHit =
      StorageItem(
        path = "/storage/emulated/0/Documents/spec.pdf",
        parentPath = "/storage/emulated/0/Documents",
        displayName = "spec.pdf",
        extension = "pdf",
        mimeType = "application/pdf",
        sizeBytes = 2048L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )
    val roots = listOf(StorageRoot("/storage/emulated/0", "内部ストレージ", StorageKind.INTERNAL))
    var queryState by mutableStateOf("")
    var expandClicked = false
    var openedResult: StorageItem? = null

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        LocusNavigationDrawerSheet(
          pinnedCollections = emptyList(),
          isTrashSelected = false,
          onOpenCollections = {},
          onOpenPinnedCollection = {},
          onOpenStorageAnalysis = {},
          onOpenTrash = {},
          onOpenActivity = {},
          onOpenSettings = {},
          onOpenAboutApp = {},
          globalSearchQuery = queryState,
          globalSearchResults = if (queryState.isNotBlank()) listOf(sampleHit) else emptyList(),
          storageRoots = roots,
          onGlobalSearchQueryChange = { queryState = it },
          onOpenGlobalSearchScreen = { expandClicked = true },
          onOpenGlobalSearchResult = { openedResult = it },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("ファイル名で検索").assertIsDisplayed()
    assertEquals(
      0,
      composeRule.onAllNodesWithText("ストレージ全体を検索", substring = false).fetchSemanticsNodes().size,
    )

    composeRule.onNodeWithTag("drawer_global_search_input").performTextInput(".pdf")
    composeRule.waitForIdle()
    assertEquals(".pdf", queryState)
    composeRule.onNodeWithTag("drawer_global_search_results").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_global_search_result_spec.pdf").assertIsDisplayed()

    composeRule.onNodeWithTag("drawer_global_search_expand_button").performScrollTo().performClick()
    assertTrue(expandClicked)

    composeRule.onNodeWithTag("drawer_global_search_result_spec.pdf").performScrollTo().performClick()
    assertEquals(sampleHit, openedResult)
  }

  @Test
  fun `global search screen displays results with location hint and handles back`() {
    val hit =
      StorageItem(
        path = "/storage/emulated/0/Download/invoice.pdf",
        parentPath = "/storage/emulated/0/Download",
        displayName = "invoice.pdf",
        extension = "pdf",
        mimeType = "application/pdf",
        sizeBytes = 4096L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )
    var backClicked = false
    var openedFile: StorageItem? = null

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        GlobalSearchScreen(
          uiState =
            LocusUiState(
              hasPermission = true,
              storageRoots =
                listOf(StorageRoot("/storage/emulated/0", "内部ストレージ", StorageKind.INTERNAL)),
              isGlobalSearchOpen = true,
              globalSearchQuery = ".pdf",
              globalSearchResults = listOf(hit),
            ),
          onBack = { backClicked = true },
          onQueryChange = {},
          onSelectSort = { _, _ -> },
          onRequestAllFilesPermission = {},
          onFileClick = { openedFile = it },
          onOpenLocation = {},
          onFileDetailsClick = {},
          onOpenWithExternal = {},
          onShareItem = {},
          onShowContextMenu = {},
          onDismissContextMenu = {},
          onStartCopy = {},
          onOpenRename = {},
          onStartMove = {},
          onMoveToTrash = {},
          onAddToCollection = {},
          onEditItem = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("global_search_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("global_search_results_list").assertIsDisplayed()
    composeRule.onNodeWithText("invoice.pdf").assertIsDisplayed()
    composeRule.onNodeWithText("内部ストレージ / Download").assertIsDisplayed()

    composeRule.onNodeWithText("invoice.pdf").performClick()
    assertEquals(hit, openedFile)

    composeRule.onNodeWithTag("global_search_back_button").performClick()
    assertTrue(backClicked)
  }

  @Test
  fun `media category folder grid syncs column count with mediaGridColumns setting`() {
    val folderNames = listOf("Camera", "Download", "Pictures", "Screenshots", "Travel")
    val folderGroups =
      folderNames.map { name ->
        CategoryFolderGroup(
          folderPath = "/storage/emulated/0/$name",
          folderName = name,
          parentLocationHint = "内部ストレージ",
          itemCount = 3,
          latestModifiedMillis = 1_700_000_000_000L,
          previewItem = null,
          totalSizeBytes = 1024L,
        )
      }
    var mediaCols by mutableStateOf(3)

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        FileManagementScreen(
          uiState =
            LocusUiState(
              hasPermission = true,
              selectedTab = MainTab.FILE_MANAGEMENT,
              selectedCategory = ManagementCategory.IMAGES,
              categoryFolderGroups = folderGroups,
              filteredCategoryItems =
                listOf(
                  StorageItem(
                    path = "/storage/emulated/0/Camera/pic.jpg",
                    parentPath = "/storage/emulated/0/Camera",
                    displayName = "pic.jpg",
                    extension = "jpg",
                    mimeType = "image/jpeg",
                    sizeBytes = 100L,
                    lastModifiedMillis = 1_700_000_000_000L,
                    isDirectory = false,
                  ),
                ),
              appSettings = AppSettings(mediaGridColumns = mediaCols),
            ),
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
          onConfirmPermanentDelete = {},
          onDismissPermanentDelete = {},
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("category_folder_grid").assertIsDisplayed()

    // At 3 columns: first 3 cards share row 1, 4th card wraps to row 2
    val cameraBounds3 = composeRule.onNodeWithTag("category_folder_grid_Camera").getUnclippedBoundsInRoot()
    val picturesBounds3 = composeRule.onNodeWithTag("category_folder_grid_Pictures").getUnclippedBoundsInRoot()
    val screenshotsBounds3 = composeRule.onNodeWithTag("category_folder_grid_Screenshots").getUnclippedBoundsInRoot()
    assertEquals(cameraBounds3.top.value, picturesBounds3.top.value, 1f)
    assertTrue(screenshotsBounds3.top > cameraBounds3.bottom)

    // Switch to 5 columns: all 5 cards fit on row 1
    mediaCols = 5
    composeRule.waitForIdle()
    val cameraBounds5 = composeRule.onNodeWithTag("category_folder_grid_Camera").getUnclippedBoundsInRoot()
    val travelBounds5 = composeRule.onNodeWithTag("category_folder_grid_Travel").getUnclippedBoundsInRoot()
    assertEquals(cameraBounds5.top.value, travelBounds5.top.value, 1f)
  }
}
