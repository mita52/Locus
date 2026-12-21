package com.example

import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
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
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.ui.LocusViewModel
import com.example.ui.MainTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HiddenFoldersTest {

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun detectsHiddenFoldersAndFilesInsideThem() {
    assertTrue(FileFormatUtils.isHiddenFolderName(".thumbnails"))
    assertTrue(FileFormatUtils.isHiddenFolderName(".cache"))
    assertFalse(FileFormatUtils.isHiddenFolderName("Camera"))
    assertFalse(FileFormatUtils.isHiddenFolderName("."))
    assertFalse(FileFormatUtils.isHiddenFolderName(".."))

    assertTrue(FileFormatUtils.isPathInHiddenFolder("/storage/emulated/0/DCIM/.thumbnails"))
    assertTrue(FileFormatUtils.isPathInHiddenFolder("/storage/emulated/0/.cache/images"))
    assertTrue(
      FileFormatUtils.isPathInHiddenFolder(
        "content://com.android.externalstorage.documents/tree/primary%3A/document/primary%3ADCIM%2F.thumbnails",
      ),
    )
    assertFalse(FileFormatUtils.isPathInHiddenFolder("/storage/emulated/0/DCIM/Camera"))

    val thumbDir =
      StorageItem(
        path = "/storage/emulated/0/DCIM/.thumbnails",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = ".thumbnails",
        extension = null,
        mimeType = "inode/directory",
        sizeBytes = null,
        lastModifiedMillis = 100L,
        isDirectory = true,
      )
    val thumbFile =
      StorageItem(
        path = "/storage/emulated/0/DCIM/.thumbnails/1234.jpg",
        parentPath = "/storage/emulated/0/DCIM/.thumbnails",
        displayName = "1234.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 500L,
        lastModifiedMillis = 100L,
        isDirectory = false,
      )
    val cameraFile =
      StorageItem(
        path = "/storage/emulated/0/DCIM/Camera/photo.jpg",
        parentPath = "/storage/emulated/0/DCIM/Camera",
        displayName = "photo.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 2000L,
        lastModifiedMillis = 200L,
        isDirectory = false,
      )
    val visibleDotFile =
      StorageItem(
        path = "/storage/emulated/0/DCIM/.nomedia",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = ".nomedia",
        extension = null,
        mimeType = "application/octet-stream",
        sizeBytes = 0L,
        lastModifiedMillis = 50L,
        isDirectory = false,
      )

    assertTrue(FileFormatUtils.isInsideHiddenFolder(thumbDir))
    assertTrue(FileFormatUtils.isInsideHiddenFolder(thumbFile))
    assertFalse(FileFormatUtils.isInsideHiddenFolder(cameraFile))
    assertFalse(FileFormatUtils.isInsideHiddenFolder(visibleDotFile))

    val hiddenFiltered =
      FileFormatUtils.filterHiddenFolders(
        listOf(thumbDir, thumbFile, cameraFile, visibleDotFile),
        showHiddenFolders = false,
      )
    assertEquals(listOf("photo.jpg", ".nomedia"), hiddenFiltered.map { it.displayName })

    val allShown =
      FileFormatUtils.filterHiddenFolders(
        listOf(thumbDir, thumbFile, cameraFile, visibleDotFile),
        showHiddenFolders = true,
      )
    assertEquals(4, allShown.size)
  }

  @Test
  fun viewModelHidesThumbnailsByDefaultAndTogglesInstantly() = runTest {
    val thumbDir =
      StorageItem(
        path = "/storage/emulated/0/DCIM/.thumbnails",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = ".thumbnails",
        extension = null,
        mimeType = "inode/directory",
        sizeBytes = null,
        lastModifiedMillis = 100L,
        isDirectory = true,
      )
    val thumbPhoto =
      StorageItem(
        path = "/storage/emulated/0/DCIM/.thumbnails/thumb.jpg",
        parentPath = "/storage/emulated/0/DCIM/.thumbnails",
        displayName = "thumb.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 512L,
        lastModifiedMillis = 100L,
        isDirectory = false,
      )
    val realPhoto =
      StorageItem(
        path = "/storage/emulated/0/DCIM/Camera/real.jpg",
        parentPath = "/storage/emulated/0/DCIM/Camera",
        displayName = "real.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 4096L,
        lastModifiedMillis = 200L,
        isDirectory = false,
      )
    val cameraDir =
      StorageItem(
        path = "/storage/emulated/0/DCIM/Camera",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = "Camera",
        extension = null,
        mimeType = "inode/directory",
        sizeBytes = null,
        lastModifiedMillis = 200L,
        isDirectory = true,
      )

    val settings = FakeSettings()
    val repo = FakeRepo(
      folderChildren = mapOf("/storage/emulated/0" to listOf(thumbDir, cameraDir)),
      images = listOf(thumbPhoto, realPhoto),
    )
    val vm = LocusViewModel(repo, settings)
    advanceUntilIdle()

    // Default: showHiddenFolders is false
    assertFalse(vm.uiState.value.appSettings.showHiddenFolders)
    assertEquals(listOf("Camera"), vm.uiState.value.filteredItems.map { it.displayName })

    // Open IMAGES category -> .thumbnails folder group and thumb.jpg are excluded
    vm.selectTab(MainTab.FILE_MANAGEMENT)
    advanceUntilIdle()
    assertEquals(1, vm.uiState.value.categoryCounts[ManagementCategory.IMAGES])

    vm.openCategory(ManagementCategory.IMAGES)
    advanceUntilIdle()
    assertEquals(listOf("Camera"), vm.uiState.value.categoryFolderGroups.map { it.folderName })
    assertEquals(listOf("real.jpg"), vm.uiState.value.filteredCategoryItems.map { it.displayName })

    // Toggle showHiddenFolders ON -> .thumbnails appears immediately in folder list, groups, and summary
    vm.updateShowHiddenFolders(true)
    advanceUntilIdle()
    assertTrue(vm.uiState.value.appSettings.showHiddenFolders)
    assertEquals(2, vm.uiState.value.categoryCounts[ManagementCategory.IMAGES])
    assertEquals(2, vm.uiState.value.filteredItems.size)
    assertEquals(
      setOf("Camera", ".thumbnails"),
      vm.uiState.value.categoryFolderGroups.map { it.folderName }.toSet(),
    )

    // Navigate into .thumbnails, then toggle OFF -> safely exits back to overview
    vm.openCategoryFolder(thumbDir.path)
    advanceUntilIdle()
    assertEquals(thumbDir.path, vm.uiState.value.selectedCategoryFolderPath)

    vm.updateShowHiddenFolders(false)
    advanceUntilIdle()
    assertNull(vm.uiState.value.selectedCategoryFolderPath)
    assertEquals(listOf("Camera"), vm.uiState.value.categoryFolderGroups.map { it.folderName })
    assertEquals(1, vm.uiState.value.categoryCounts[ManagementCategory.IMAGES])
  }

  @Test
  fun pickerAndMoveFoldersRespectShowHiddenFolders() = runTest {
    val thumbDir =
      StorageItem(
        path = "/storage/emulated/0/DCIM/.thumbnails",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = ".thumbnails",
        extension = null,
        mimeType = "inode/directory",
        sizeBytes = null,
        lastModifiedMillis = 100L,
        isDirectory = true,
      )
    val cameraDir =
      StorageItem(
        path = "/storage/emulated/0/DCIM/Camera",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = "Camera",
        extension = null,
        mimeType = "inode/directory",
        sizeBytes = null,
        lastModifiedMillis = 200L,
        isDirectory = true,
      )
    val thumbPhoto =
      StorageItem(
        path = "/storage/emulated/0/DCIM/.thumbnails/thumb.jpg",
        parentPath = "/storage/emulated/0/DCIM/.thumbnails",
        displayName = "thumb.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 512L,
        lastModifiedMillis = 100L,
        isDirectory = false,
      )
    val realPhoto =
      StorageItem(
        path = "/storage/emulated/0/DCIM/Camera/real.jpg",
        parentPath = "/storage/emulated/0/DCIM/Camera",
        displayName = "real.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 4096L,
        lastModifiedMillis = 200L,
        isDirectory = false,
      )

    val settings = FakeSettings()
    val repo =
      FakeRepo(
        folderChildren = mapOf("/storage/emulated/0/DCIM" to listOf(thumbDir, cameraDir)),
        images = listOf(thumbPhoto, realPhoto),
      )
    val vm = LocusViewModel(repo, settings)
    advanceUntilIdle()

    // Hidden folders OFF
    val hiddenDirs = vm.loadPickerDirectory("/storage/emulated/0/DCIM").getOrThrow()
    assertEquals(listOf("Camera"), hiddenDirs.map { it.displayName })

    val hiddenImages = vm.loadPickerCategoryFiles(ManagementCategory.IMAGES).getOrThrow()
    assertEquals(listOf("real.jpg"), hiddenImages.map { it.displayName })

    // Hidden folders ON
    vm.updateShowHiddenFolders(true)
    advanceUntilIdle()

    val shownDirs = vm.loadPickerDirectory("/storage/emulated/0/DCIM").getOrThrow()
    assertEquals(setOf("Camera", ".thumbnails"), shownDirs.map { it.displayName }.toSet())

    val shownImages = vm.loadPickerCategoryFiles(ManagementCategory.IMAGES).getOrThrow()
    assertEquals(setOf("real.jpg", "thumb.jpg"), shownImages.map { it.displayName }.toSet())
  }

  private class FakeSettings : SettingsRepository {
    private val state = MutableStateFlow(AppSettings())
    override val settingsFlow: Flow<AppSettings> = state
    override suspend fun setThemeMode(mode: AppThemeMode) {}
    override suspend fun setUiScalePreset(preset: UiScalePreset) {}
    override suspend fun setViewMode(mode: FileViewMode) {}
    override suspend fun setImageCategoryViewMode(mode: FileViewMode) {}
    override suspend fun setVideoCategoryViewMode(mode: FileViewMode) {}
    override suspend fun setOtherCategoryViewMode(mode: FileViewMode) {}
    override suspend fun setShowExtensions(show: Boolean) {}
    override suspend fun setShowHiddenFolders(show: Boolean) {
      state.value = state.value.copy(showHiddenFolders = show)
    }
    override suspend fun setShowSystemApps(show: Boolean) {}
    override suspend fun setVideoLoopEnabled(enabled: Boolean) {}
    override suspend fun setVideoSeekSeconds(seconds: Int) {}
    override suspend fun setVideoQuality(quality: VideoQualityPreset) {}
    override suspend fun setVideoOrientationMode(mode: VideoOrientationMode) {}
    override suspend fun setSortBy(sortBy: SortBy) {}
    override suspend fun setSortOrder(sortOrder: SortOrder) {}
    override suspend fun setSort(sortBy: SortBy, sortOrder: SortOrder) {}
    override suspend fun setMediaGridColumns(columns: Int) {}
  }

  private class FakeRepo(
    private val folderChildren: Map<String, List<StorageItem>>,
    private val images: List<StorageItem>,
  ) : FileRepository {
    private val root =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )

    override fun hasAllFilesAccess(): Boolean = true
    override suspend fun getStorageRoots(): List<StorageRoot> = listOf(root)
    override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> = emptyList()
    override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
      Result.failure(UnsupportedOperationException())
    override suspend fun releaseSafTree(treeUriString: String): Result<Unit> = Result.success(Unit)
    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderChildren[directoryPath].orEmpty())
    override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderChildren[directoryPath].orEmpty().filter { it.isDirectory })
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
    ): Result<Map<ManagementCategory, Int>> =
      scanCategorySummary(includeSystemApps, showHiddenFolders = false)
    override suspend fun scanCategorySummary(
      includeSystemApps: Boolean,
      showHiddenFolders: Boolean,
    ): Result<Map<ManagementCategory, Int>> {
      val visible = FileFormatUtils.filterHiddenFolders(images, showHiddenFolders)
      return Result.success(mapOf(ManagementCategory.IMAGES to visible.size))
    }
    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
      Result.success(if (category == ManagementCategory.IMAGES) images else emptyList())
    override suspend fun listInstalledApps(
      includeSystemApps: Boolean,
    ): Result<List<InstalledAppInfo>> = Result.success(emptyList())
  }
}
