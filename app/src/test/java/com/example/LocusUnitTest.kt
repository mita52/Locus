package com.example

import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.FileCategory
import com.example.data.FileDetailsInfo
import com.example.data.FileFormatUtils
import com.example.data.FileRepository
import com.example.data.FileViewMode
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.SettingsRepository
import com.example.data.StorageItem
import com.example.data.StorageRoot
import com.example.data.TrashedEntry
import com.example.ui.LocusViewModel
import com.example.ui.MainTab
import java.util.UUID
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocusUnitTest {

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

    override suspend fun setThemeMode(mode: AppThemeMode) {
      state.value = state.value.copy(themeMode = mode)
    }

    override suspend fun setViewMode(mode: FileViewMode) {
      state.value = state.value.copy(viewMode = mode)
    }

    override suspend fun setShowExtensions(show: Boolean) {
      state.value = state.value.copy(showExtensions = show)
    }
  }

  private class FakeFileRepository(
    var permissionGranted: Boolean = true,
    private val roots: MutableList<StorageRoot> = mutableListOf(),
    val folderItems: MutableMap<String, MutableList<StorageItem>> = mutableMapOf(),
  ) : FileRepository {

    val trashStore = mutableListOf<TrashedEntry>()

    override fun hasAllFilesAccess(): Boolean = permissionGranted

    override suspend fun getStorageRoots(): List<StorageRoot> =
      if (permissionGranted) roots.toList() else emptyList()

    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderItems[directoryPath]?.toList().orEmpty())

    override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderItems[directoryPath]?.filter { it.isDirectory }.orEmpty())

    override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
      Result.success(
        FileDetailsInfo(
          item = item,
          locationPath = item.parentPath,
          createdMillis = null,
          lastModifiedMillis = item.lastModifiedMillis,
        ),
      )

    override suspend fun moveFile(
      item: StorageItem,
      targetDirectoryPath: String,
      targetFolderName: String,
      resolution: MoveConflictResolution,
      onProgress: (Float?) -> Unit,
    ): MoveResult {
      val destList = folderItems.getOrPut(targetDirectoryPath) { mutableListOf() }
      val conflict = destList.firstOrNull { it.displayName == item.displayName }
      if (conflict != null && resolution == MoveConflictResolution.ASK) {
        val suggested =
          FileFormatUtils.generateUniqueFileName(
            item.displayName,
            destList.map { it.displayName }.toSet(),
          )
        return MoveResult.Conflict(conflict.displayName, suggested)
      }
      val finalName =
        if (conflict != null && resolution == MoveConflictResolution.AUTO_RENAME) {
          FileFormatUtils.generateUniqueFileName(
            item.displayName,
            destList.map { it.displayName }.toSet(),
          )
        } else {
          if (conflict != null && resolution == MoveConflictResolution.OVERWRITE) {
            destList.remove(conflict)
          }
          item.displayName
        }

      onProgress(1f)
      folderItems[item.parentPath]?.removeAll { it.path == item.path }
      destList.add(
        item.copy(
          path = "$targetDirectoryPath/$finalName",
          parentPath = targetDirectoryPath,
          displayName = finalName,
        ),
      )
      return MoveResult.Success(finalName, targetFolderName)
    }

    override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult {
      items.forEach { item ->
        folderItems[item.parentPath]?.removeAll { it.path == item.path }
        trashStore.add(
          TrashedEntry(
            id = UUID.randomUUID().toString(),
            originalPath = item.path,
            originalParentPath = item.parentPath,
            originalName = item.displayName,
            trashedPath = "/trash/${item.displayName}",
            isDirectory = item.isDirectory,
            mimeType = item.mimeType,
            extension = item.extension,
            sizeBytes = item.sizeBytes,
            trashedAtMillis = 1700000000000L,
          ),
        )
      }
      return BatchOperationResult(items.size, emptyList())
    }

    override suspend fun listTrashItems(): Result<List<TrashedEntry>> =
      Result.success(trashStore.toList())

    override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult {
      entries.forEach { entry ->
        trashStore.removeAll { it.id == entry.id }
        val targetList = folderItems.getOrPut(entry.originalParentPath) { mutableListOf() }
        targetList.add(
          StorageItem(
            path = entry.originalPath,
            parentPath = entry.originalParentPath,
            displayName = entry.originalName,
            extension = entry.extension,
            mimeType = entry.mimeType,
            sizeBytes = entry.sizeBytes,
            lastModifiedMillis = entry.trashedAtMillis,
            isDirectory = entry.isDirectory,
          ),
        )
      }
      return BatchOperationResult(entries.size, emptyList())
    }

    override suspend fun permanentlyDeleteTrashItems(
      entries: List<TrashedEntry>,
    ): BatchOperationResult {
      entries.forEach { entry -> trashStore.removeAll { it.id == entry.id } }
      return BatchOperationResult(entries.size, emptyList())
    }

    override suspend fun scanCategorySummary(): Result<Map<ManagementCategory, Int>> {
      val allFiles = folderItems.values.flatten().filter { !it.isDirectory }
      val map = ManagementCategory.entries.associateWith { 0 }.toMutableMap()
      allFiles.forEach { file ->
        val cat = FileFormatUtils.mapToManagementCategory(file)
        map[cat] = (map[cat] ?: 0) + 1
      }
      map[ManagementCategory.RECENT] = allFiles.size
      map[ManagementCategory.TRASH] = trashStore.size
      return Result.success(map)
    }

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> {
      val allFiles = folderItems.values.flatten().filter { !it.isDirectory }
      val filtered =
        if (category == ManagementCategory.RECENT) {
          allFiles
        } else {
          allFiles.filter { FileFormatUtils.mapToManagementCategory(it) == category }
        }
      return Result.success(filtered)
    }
  }

  @Test
  fun `file format utilities handle apk categorization and extension hiding`() {
    assertEquals("apk", FileFormatUtils.extractExtension("App.APK", isDirectory = false))
    assertEquals("Report", FileFormatUtils.formatDisplayName("Report.pdf", false, showExtension = false))
    assertEquals("Report.pdf", FileFormatUtils.formatDisplayName("Report.pdf", false, showExtension = true))
    assertEquals("Folder.v1", FileFormatUtils.formatDisplayName("Folder.v1", true, showExtension = false))

    val apkItem =
      StorageItem(
        path = "/storage/App.apk",
        parentPath = "/storage",
        displayName = "App.apk",
        extension = "apk",
        mimeType = "application/vnd.android.package-archive",
        sizeBytes = 1024L,
        lastModifiedMillis = 100L,
        isDirectory = false,
      )
    assertEquals(FileCategory.APK, FileFormatUtils.categorizeFile(false, "apk", apkItem.mimeType))
    assertEquals(ManagementCategory.APK, FileFormatUtils.mapToManagementCategory(apkItem))
  }

  @Test
  fun `viewModel supports multi-select batch trash restore permanent delete categories and settings`() =
    runTest {
      val rootPath = "/storage/emulated/0"
      val projectsPath = "$rootPath/Projects"
      val folderProjects =
        StorageItem(
          path = projectsPath,
          parentPath = rootPath,
          displayName = "Projects",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000000000L,
          isDirectory = true,
        )
      val fileReport =
        StorageItem(
          path = "$rootPath/Report.pdf",
          parentPath = rootPath,
          displayName = "Report.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 2048L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val filePhoto =
        StorageItem(
          path = "$rootPath/Photo.jpg",
          parentPath = rootPath,
          displayName = "Photo.jpg",
          extension = "jpg",
          mimeType = "image/jpeg",
          sizeBytes = 4096L,
          lastModifiedMillis = 1700000001000L,
          isDirectory = false,
        )

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(rootPath, "内部ストレージ")),
          folderItems =
            mutableMapOf(
              rootPath to mutableListOf(folderProjects, fileReport, filePhoto),
              projectsPath to mutableListOf(),
            ),
        )
      val settingsRepo = FakeSettingsRepository()
      val viewModel = LocusViewModel(repo, settingsRepo)
      advanceUntilIdle()

      // Settings updates propagate cleanly
      viewModel.updateThemeMode(AppThemeMode.DARK)
      viewModel.updateViewMode(FileViewMode.GRID)
      viewModel.updateShowExtensions(false)
      advanceUntilIdle()
      assertEquals(AppThemeMode.DARK, viewModel.uiState.value.appSettings.themeMode)
      assertEquals(FileViewMode.GRID, viewModel.uiState.value.appSettings.viewMode)
      assertFalse(viewModel.uiState.value.appSettings.showExtensions)

      // Multi-select & batch trash
      viewModel.enterSelectionMode(fileReport)
      viewModel.toggleItemSelection(filePhoto)
      assertTrue(viewModel.uiState.value.isSelectionMode)
      assertEquals(2, viewModel.uiState.value.selectedItemPaths.size)

      viewModel.trashSelectedItems()
      advanceUntilIdle()
      assertFalse(viewModel.uiState.value.isSelectionMode)
      assertEquals(1, viewModel.uiState.value.allItems.size)
      assertEquals(2, repo.trashStore.size)

      // File Management tab -> Trash restore + permanent delete confirmation
      viewModel.selectTab(MainTab.FILE_MANAGEMENT)
      advanceUntilIdle()
      assertEquals(2, viewModel.uiState.value.categoryCounts[ManagementCategory.TRASH])

      viewModel.openCategory(ManagementCategory.TRASH)
      advanceUntilIdle()
      assertEquals(2, viewModel.uiState.value.trashItems.size)

      val reportTrash = viewModel.uiState.value.trashItems.first { it.originalName == "Report.pdf" }
      val photoTrash = viewModel.uiState.value.trashItems.first { it.originalName == "Photo.jpg" }

      viewModel.restoreTrashEntries(listOf(reportTrash))
      advanceUntilIdle()
      assertEquals(1, viewModel.uiState.value.trashItems.size)
      assertTrue(repo.folderItems[rootPath]?.any { it.displayName == "Report.pdf" } == true)

      viewModel.requestPermanentDelete(listOf(photoTrash))
      assertNotNull(viewModel.uiState.value.pendingPermanentDelete)
      viewModel.confirmPermanentDelete()
      advanceUntilIdle()
      assertNull(viewModel.uiState.value.pendingPermanentDelete)
      assertEquals(0, viewModel.uiState.value.trashItems.size)
    }
}
