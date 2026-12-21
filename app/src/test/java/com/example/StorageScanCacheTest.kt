package com.example

import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.CreateEntryResult
import com.example.data.FileDetailsInfo
import com.example.data.FileRepository
import com.example.data.FileViewMode
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.RenameResult
import com.example.data.SettingsRepository
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageAnalysisReport
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.StorageScanCache
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.ui.LocusViewModel
import com.example.ui.MainTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StorageScanCacheTest {

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun sampleFile(name: String): StorageItem =
    StorageItem(
      path = "/storage/$name",
      parentPath = "/storage",
      displayName = name,
      extension = name.substringAfterLast('.', "").ifBlank { null },
      mimeType = "image/jpeg",
      sizeBytes = 1024L,
      lastModifiedMillis = 1000L,
      isDirectory = false,
    )

  private fun sampleTrash(id: String): TrashedEntry =
    TrashedEntry(
      id = id,
      originalPath = "/storage/$id",
      originalParentPath = "/storage",
      originalName = id,
      trashedPath = "/trash/$id",
      isDirectory = false,
      mimeType = "text/plain",
      extension = "txt",
      sizeBytes = 128L,
      trashedAtMillis = 1000L,
    )

  private fun sampleApp(pkg: String, isSystem: Boolean): InstalledAppInfo =
    InstalledAppInfo(
      packageName = pkg,
      appName = pkg,
      versionName = "1.0",
      versionCode = 1L,
      isSystemApp = isSystem,
      apkSizeBytes = 100L,
      installedTimeMillis = 1000L,
      lastUpdateTimeMillis = 1000L,
      sourceApkPath = null,
      hasLaunchIntent = true,
    )

  @Test
  fun cacheReusesSnapshotAndInvalidatesSelectively() = runTest {
    val cache = StorageScanCache()
    var fileScans = 0
    var trashLoads = 0
    var appLoads = 0
    var analysisLoads = 0

    // Initial fills
    cache.getOrScanAllFiles { fileScans++; listOf(sampleFile("a.jpg")) }
    cache.getOrLoadTrash { trashLoads++; listOf(sampleTrash("t1")) }
    cache.getOrLoadInstalledApps(includeSystemApps = false) {
      appLoads++
      listOf(sampleApp("com.user", false))
    }
    cache.getOrAnalyzeStorage { analysisLoads++; StorageAnalysisReport.EMPTY }

    // Repeated reads hit cache
    cache.getOrScanAllFiles { fileScans++; listOf(sampleFile("b.jpg")) }
    cache.getOrLoadTrash { trashLoads++; listOf(sampleTrash("t2")) }
    cache.getOrLoadInstalledApps(includeSystemApps = false) {
      appLoads++
      emptyList()
    }
    cache.getOrAnalyzeStorage { analysisLoads++; StorageAnalysisReport.EMPTY }

    assertEquals(1, fileScans)
    assertEquals(1, trashLoads)
    assertEquals(1, appLoads)
    assertEquals(1, analysisLoads)
    assertEquals(1, cache.peekTrashCount())
    assertEquals(1, cache.peekInstalledAppCount(false))
    assertNull(cache.peekInstalledAppCount(true))

    // trashChanged invalidates trash & analysis only
    cache.invalidate(trashChanged = true)
    assertNull(cache.peekTrashCount())
    assertEquals(1, cache.peekInstalledAppCount(false))

    cache.getOrScanAllFiles { fileScans++; emptyList() }
    cache.getOrLoadInstalledApps(includeSystemApps = false) { appLoads++; emptyList() }
    cache.getOrLoadTrash { trashLoads++; emptyList() }
    cache.getOrAnalyzeStorage { analysisLoads++; StorageAnalysisReport.EMPTY }

    assertEquals(1, fileScans)
    assertEquals(1, appLoads)
    assertEquals(2, trashLoads)
    assertEquals(2, analysisLoads)

    // filesChanged invalidates files & analysis only
    cache.invalidate(filesChanged = true)
    cache.getOrScanAllFiles { fileScans++; listOf(sampleFile("c.jpg")) }
    cache.getOrLoadTrash { trashLoads++; listOf(sampleTrash("t3")) }
    cache.getOrLoadInstalledApps(includeSystemApps = false) { appLoads++; emptyList() }
    cache.getOrAnalyzeStorage { analysisLoads++; StorageAnalysisReport.EMPTY }

    assertEquals(2, fileScans)
    assertEquals(2, trashLoads)
    assertEquals(1, appLoads)
    assertEquals(3, analysisLoads)
  }

  @Test
  fun cacheDeduplicatesConcurrentScansAndIgnoresStaleInFlightResult() = runTest {
    val cache = StorageScanCache()
    var scanCount = 0
    val gate = CompletableDeferred<Unit>()

    val first = async {
      cache.getOrScanAllFiles {
        scanCount++
        gate.await()
        listOf(sampleFile("first.jpg"))
      }
    }
    val second = async {
      cache.getOrScanAllFiles {
        scanCount++
        listOf(sampleFile("second.jpg"))
      }
    }

    testScheduler.runCurrent()
    gate.complete(Unit)
    val r1 = first.await()
    val r2 = second.await()
    assertEquals(1, scanCount)
    assertEquals(r1, r2)

    // Invalidate while a scan is in flight -> result must not overwrite dirty cache
    cache.invalidate(filesChanged = true)
    val staleGate = CompletableDeferred<Unit>()
    val staleJob = async {
      cache.getOrScanAllFiles {
        scanCount++
        staleGate.await()
        listOf(sampleFile("stale.jpg"))
      }
    }
    testScheduler.runCurrent()
    cache.invalidate(filesChanged = true)
    staleGate.complete(Unit)
    staleJob.await()

    val fresh = cache.getOrScanAllFiles {
      scanCount++
      listOf(sampleFile("fresh.jpg"))
    }
    assertEquals(listOf("fresh.jpg"), fresh.map { it.displayName })
    assertEquals(3, scanCount)
  }

  @Test
  fun cacheRetriesAfterFailure() = runTest {
    val cache = StorageScanCache()
    var attempts = 0
    val failed =
      runCatching {
        cache.getOrScanAllFiles {
          attempts++
          throw IllegalStateException("boom")
        }
      }
    assertTrue(failed.isFailure)
    val recovered =
      cache.getOrScanAllFiles {
        attempts++
        listOf(sampleFile("ok.jpg"))
      }
    assertEquals(2, attempts)
    assertEquals(listOf("ok.jpg"), recovered.map { it.displayName })
  }

  @Test
  fun viewModelSkipsRedundantRescansOnTabCategorySwitchAndUnchangedResume() = runTest {
    val repo = CountingFakeRepository()
    val vm = LocusViewModel(repo, FakeSettingsRepo())
    advanceUntilIdle()

    assertEquals(1, repo.folderListCalls)
    assertEquals(0, repo.summaryCalls)

    // ON_RESUME with unchanged permission/roots must NOT reload folder or summary
    vm.refreshAccessStatus()
    advanceUntilIdle()
    assertEquals(1, repo.folderListCalls)
    assertEquals(0, repo.summaryCalls)

    // First visit to FILE_MANAGEMENT loads summary once
    vm.selectTab(MainTab.FILE_MANAGEMENT)
    advanceUntilIdle()
    assertEquals(1, repo.summaryCalls)

    // Tab round-trip does NOT rescan summary
    vm.selectTab(MainTab.MAIN_STORAGE)
    advanceUntilIdle()
    vm.selectTab(MainTab.FILE_MANAGEMENT)
    advanceUntilIdle()
    assertEquals(1, repo.summaryCalls)

    // Opening & closing IMAGES loads IMAGES once and does NOT rescan summary
    vm.openCategory(ManagementCategory.IMAGES)
    advanceUntilIdle()
    assertEquals(1, repo.categoryCalls[ManagementCategory.IMAGES])
    vm.closeCategory()
    advanceUntilIdle()
    assertEquals(1, repo.summaryCalls)

    // Reopening IMAGES hits cache
    vm.openCategory(ManagementCategory.IMAGES)
    advanceUntilIdle()
    assertEquals(1, repo.categoryCalls[ManagementCategory.IMAGES])

    // Manual refresh forces reload
    vm.refreshActiveCategory()
    advanceUntilIdle()
    assertEquals(2, repo.categoryCalls[ManagementCategory.IMAGES])

    // Storage analysis loads once across open/close/open
    vm.openStorageAnalysis()
    advanceUntilIdle()
    assertEquals(1, repo.analysisCalls)
    vm.closeStorageAnalysis()
    vm.openStorageAnalysis()
    advanceUntilIdle()
    assertEquals(1, repo.analysisCalls)

    // Changing permission invalidates and reloads
    repo.permissionGranted = false
    vm.refreshAccessStatus()
    advanceUntilIdle()
    assertEquals(1, repo.analysisCalls) // no access -> cleared without rescan

    repo.permissionGranted = true
    vm.refreshAccessStatus()
    advanceUntilIdle()
    assertEquals(2, repo.analysisCalls)
  }

  private class FakeSettingsRepo : SettingsRepository {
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

  private class CountingFakeRepository : FileRepository {
    var permissionGranted = true
    var folderListCalls = 0
    var summaryCalls = 0
    var analysisCalls = 0
    val categoryCalls = mutableMapOf<ManagementCategory, Int>()

    private val root =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )

    override fun hasAllFilesAccess(): Boolean = permissionGranted

    override suspend fun getStorageRoots(): List<StorageRoot> =
      if (permissionGranted) listOf(root) else emptyList()

    override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> = emptyList()

    override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
      Result.failure(UnsupportedOperationException())

    override suspend fun releaseSafTree(treeUriString: String): Result<Unit> =
      Result.success(Unit)

    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> {
      folderListCalls++
      return Result.success(emptyList())
    }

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
    ): MoveResult = MoveResult.Failure("unsupported")

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult =
      RenameResult.Failure("unsupported")

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult = CreateEntryResult.Failure("unsupported")

    override suspend fun readFileBytes(
      item: StorageItem,
      maxBytes: Int,
    ): Result<Pair<ByteArray, Boolean>> = Result.failure(UnsupportedOperationException())

    override suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit> =
      Result.failure(UnsupportedOperationException())

    override suspend fun saveNewImageCopy(
      sourceItem: StorageItem,
      desiredName: String,
      bytes: ByteArray,
    ): Result<StorageItem> = Result.failure(UnsupportedOperationException())

    override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun listTrashItems(): Result<List<TrashedEntry>> = Result.success(emptyList())

    override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun permanentlyDeleteTrashItems(
      entries: List<TrashedEntry>,
    ): BatchOperationResult = BatchOperationResult(0, emptyList())

    override suspend fun scanCategorySummary(
      includeSystemApps: Boolean,
    ): Result<Map<ManagementCategory, Int>> {
      summaryCalls++
      return Result.success(mapOf(ManagementCategory.IMAGES to 1))
    }

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> {
      categoryCalls[category] = (categoryCalls[category] ?: 0) + 1
      return Result.success(emptyList())
    }

    override suspend fun listInstalledApps(
      includeSystemApps: Boolean,
    ): Result<List<InstalledAppInfo>> = Result.success(emptyList())

    override suspend fun analyzeStorage(): Result<StorageAnalysisReport> {
      analysisCalls++
      return Result.success(StorageAnalysisReport.EMPTY)
    }
  }
}
