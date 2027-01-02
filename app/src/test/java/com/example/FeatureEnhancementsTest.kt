package com.example

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.ArchiveFormat
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.CreateEntryResult
import com.example.data.FileDetailsInfo
import com.example.data.FileOpener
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
import com.example.data.StorageAnalysisChartMode
import com.example.data.StorageAnalysisDestination
import com.example.data.StorageAnalysisReport
import com.example.data.StorageAnalyzer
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
import com.example.data.ZipArchiveHelper
import com.example.data.ZipEntryStreamSource
import com.example.ui.LocusEvent
import com.example.ui.LocusViewModel
import com.example.ui.components.CompressArchiveDialog
import com.example.ui.screens.SelectionBatchBar
import com.example.ui.screens.StorageAnalysisScreen
import com.example.ui.theme.LocusTheme
import com.example.ui.viewers.ZipViewerScreen
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeatureEnhancementsTest {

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
    private val state = MutableStateFlow(AppSettings(hasCompletedOnboarding = true))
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

  private class StubFileRepository : FileRepository {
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
      Result.success(emptyList())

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

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult =
      RenameResult.Success(item.copy(displayName = newName))

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult = CreateEntryResult.Failure("stub")

    override suspend fun readFileBytes(
      item: StorageItem,
      maxBytes: Int,
    ): Result<Pair<ByteArray, Boolean>> = Result.success(ByteArray(0) to false)

    override suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit> =
      Result.success(Unit)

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
    ): Result<Map<ManagementCategory, Int>> = Result.success(emptyMap())

    override suspend fun scanCategoryFiles(
      category: ManagementCategory,
    ): Result<List<StorageItem>> = Result.success(emptyList())

    override suspend fun listInstalledApps(
      includeSystemApps: Boolean,
    ): Result<List<InstalledAppInfo>> = Result.success(emptyList())
  }

  private fun localFileItem(file: File, mimeType: String = "application/octet-stream"): StorageItem {
    val isDir = file.isDirectory
    return StorageItem(
      path = file.absolutePath,
      parentPath = file.parentFile?.absolutePath ?: "",
      displayName = file.name,
      extension = if (isDir) null else file.name.substringAfterLast('.', "").ifBlank { null },
      mimeType = if (isDir) "" else mimeType,
      sizeBytes = if (isDir) null else file.length(),
      lastModifiedMillis = file.lastModified(),
      isDirectory = isDir,
    )
  }

  // --- 1. Google Lens ---

  @Test
  fun googleLensIntent_prefersStandaloneLensOrGoogleAppLensActivity_andReturnsNullWhenAbsent() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val uri = Uri.parse("content://${context.packageName}.fileprovider/external/photo.jpg")

    // Initially no Lens/Google app registered
    assertNull(FileOpener.buildGoogleLensIntent(context, uri, "image/jpeg"))

    // Register Google App with two handlers, one explicitly containing "lens"
    val shadowPm = Shadows.shadowOf(context.packageManager)
    val googleSearchComp =
      ComponentName("com.google.android.googlequicksearchbox", "com.google.android.apps.search.MainActivity")
    val googleLensComp =
      ComponentName("com.google.android.googlequicksearchbox", "com.google.android.apps.search.lens.LensActivity")

    val filter =
      IntentFilter(Intent.ACTION_SEND).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType("image/*")
      }
    shadowPm.addActivityIfNotPresent(googleSearchComp)
    shadowPm.addIntentFilterForActivity(googleSearchComp, filter)
    shadowPm.addActivityIfNotPresent(googleLensComp)
    shadowPm.addIntentFilterForActivity(googleLensComp, filter)

    val googleAppIntent = FileOpener.buildGoogleLensIntent(context, uri, "image/jpeg")
    assertNotNull(googleAppIntent)
    assertEquals("com.google.android.googlequicksearchbox", googleAppIntent!!.component?.packageName)
    assertEquals(
      "com.google.android.apps.search.lens.LensActivity",
      googleAppIntent.component?.className,
    )
    assertEquals(Intent.ACTION_SEND, googleAppIntent.action)
    assertEquals(uri, googleAppIntent.getParcelableExtra(Intent.EXTRA_STREAM))
    assertTrue((googleAppIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

    // Register standalone Google Lens app -> preferred over googlequicksearchbox
    val standaloneLensComp = ComponentName("com.google.ar.lens", "com.google.vr.apps.ornament.app.MainActivity")
    shadowPm.addActivityIfNotPresent(standaloneLensComp)
    shadowPm.addIntentFilterForActivity(standaloneLensComp, filter)

    val standaloneIntent = FileOpener.buildGoogleLensIntent(context, uri, "image/png")
    assertNotNull(standaloneIntent)
    assertEquals("com.google.ar.lens", standaloneIntent!!.component?.packageName)
  }

  @Test
  fun viewModel_searchWithGoogleLens_emitsEvent() = runTest {
    val vm = LocusViewModel(StubFileRepository(), FakeSettingsRepository())
    advanceUntilIdle()

    val imageItem =
      StorageItem(
        path = "/storage/emulated/0/DCIM/sample.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        displayName = "sample.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 2048L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )

    var received: LocusEvent? = null
    val collector = launch { received = vm.events.first() }
    vm.searchWithGoogleLens(imageItem)
    advanceUntilIdle()
    collector.cancel()

    assertEquals(LocusEvent.SearchWithGoogleLens(imageItem), received)
  }

  // --- 2. SelectionBatchBar & Compress Dialog ---

  @Test
  fun selectionBatchBar_placesCompressButtonToTheLeftOfCopyButton() {
    var compressClicked = false
    composeRule.setContent {
      LocusTheme {
        SelectionBatchBar(
          onCompressSelected = { compressClicked = true },
          onCopySelected = {},
          onMoveSelected = {},
          onTrashSelected = {},
        )
      }
    }
    composeRule.waitForIdle()

    val compressNode = composeRule.onNodeWithTag("batch_compress_button")
    val copyNode = composeRule.onNodeWithTag("batch_copy_button")
    compressNode.assertIsDisplayed()
    copyNode.assertIsDisplayed()
    composeRule.onNodeWithText("圧縮").assertIsDisplayed()
    composeRule.onNodeWithText("コピー").assertIsDisplayed()

    val compressBounds = compressNode.getUnclippedBoundsInRoot()
    val copyBounds = copyNode.getUnclippedBoundsInRoot()
    assertTrue(
      "Expected 圧縮 (${compressBounds.left}) to be to the left of コピー (${copyBounds.left})",
      compressBounds.right <= copyBounds.left,
    )

    compressNode.performClick()
    composeRule.waitForIdle()
    assertTrue(compressClicked)
  }

  @Test
  fun compressArchiveDialog_confirmsBaseNameAndZipFormat() {
    var confirmedBaseName: String? = null
    var confirmedFormat: ArchiveFormat? = null
    composeRule.setContent {
      LocusTheme {
        CompressArchiveDialog(
          selectedCount = 2,
          defaultBaseName = "archive",
          existingNamesInFolder = emptySet(),
          isCompressing = false,
          onConfirm = { name, format, _, _ ->
            confirmedBaseName = name
            confirmedFormat = format
          },
          onDismiss = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("compress_format_zip_chip").assertIsDisplayed()
    composeRule.onNodeWithTag("compress_name_input").performTextReplacement("my_bundle.zip")
    composeRule.onNodeWithTag("compress_confirm_button").performClick()
    composeRule.waitForIdle()

    assertEquals("my_bundle", confirmedBaseName)
    assertEquals(ArchiveFormat.ZIP, confirmedFormat)
  }

  // --- 3. ZipArchiveHelper Create / Extract / Zip Slip / Edit ---

  @Test
  fun zipArchiveHelper_createAndExtractAndConflictSafeNaming() {
    val rootDir = Files.createTempDirectory("locus_zip_test").toFile()
    try {
      val srcFolder = File(rootDir, "docs").apply { mkdirs() }
      val nestedFile = File(srcFolder, "notes.txt").apply { writeText("hello nested", StandardCharsets.UTF_8) }
      val topFile = File(rootDir, "readme.txt").apply { writeText("hello root", StandardCharsets.UTF_8) }
      val destZip = File(rootDir, "bundle.zip")

      val items = listOf(localFileItem(srcFolder), localFileItem(topFile, "text/plain"))
      ZipArchiveHelper.createLocalZipArchive(
        items = items,
        destFile = destZip,
        listChildren = { dirItem ->
          File(dirItem.path).listFiles()?.map { localFileItem(it) }.orEmpty()
        },
        openInputStream = { fileItem -> FileInputStream(File(fileItem.path)) },
      )

      assertTrue(destZip.exists())
      val index = ZipArchiveHelper.loadLocalIndex(destZip)
      assertTrue(index.allEntries.any { it.fullPath == "readme.txt" && !it.isDirectory })
      assertTrue(index.allEntries.any { it.fullPath == "docs/notes.txt" && !it.isDirectory })

      // Extract whole archive into a folder containing an existing conflicting readme.txt
      val extractDir = File(rootDir, "extracted").apply { mkdirs() }
      File(extractDir, "readme.txt").writeText("existing", StandardCharsets.UTF_8)

      val count = ZipArchiveHelper.extractLocalZipFile(zipFile = destZip, destDir = extractDir)
      assertEquals(2, count)
      assertEquals("existing", File(extractDir, "readme.txt").readText())
      assertEquals("hello root", File(extractDir, "readme (1).txt").readText())
      assertEquals("hello nested", File(extractDir, "docs/notes.txt").readText())

      // Single-entry extraction
      val singleOutDir = File(rootDir, "single").apply { mkdirs() }
      val nestedEntry = index.allEntries.first { it.fullPath == "docs/notes.txt" }
      val singleCount =
        ZipArchiveHelper.extractLocalZipFile(
          zipFile = destZip,
          destDir = singleOutDir,
          targetEntry = nestedEntry,
        )
      assertEquals(1, singleCount)
      assertEquals("hello nested", File(singleOutDir, "notes.txt").readText())
      assertFalse(nestedFile.path.isEmpty())
    } finally {
      rootDir.deleteRecursively()
    }
  }

  @Test
  fun zipArchiveHelper_rejectsZipSlipTraversalAndAbsolutePaths() {
    val rootDir = Files.createTempDirectory("locus_zipslip_test").toFile()
    try {
      val evilTraversalZip = File(rootDir, "evil_rel.zip")
      ZipOutputStream(FileOutputStream(evilTraversalZip)).use { zos ->
        zos.putNextEntry(ZipEntry("../../outside.txt"))
        zos.write("pwn".toByteArray())
        zos.closeEntry()
      }
      val outDir = File(rootDir, "out").apply { mkdirs() }
      var threwTraversal = false
      try {
        ZipArchiveHelper.extractLocalZipFile(evilTraversalZip, outDir)
      } catch (_: SecurityException) {
        threwTraversal = true
      }
      assertTrue("Expected SecurityException for .. path traversal", threwTraversal)
      assertFalse(File(rootDir.parentFile, "outside.txt").exists())

      val evilAbsZip = File(rootDir, "evil_abs.zip")
      ZipOutputStream(FileOutputStream(evilAbsZip)).use { zos ->
        zos.putNextEntry(ZipEntry("/etc/passwd"))
        zos.write("pwn".toByteArray())
        zos.closeEntry()
      }
      var threwAbs = false
      try {
        ZipArchiveHelper.extractLocalZipFile(evilAbsZip, outDir)
      } catch (_: SecurityException) {
        threwAbs = true
      }
      assertTrue("Expected SecurityException for absolute entry path", threwAbs)
    } finally {
      rootDir.deleteRecursively()
    }
  }

  @Test
  fun zipArchiveHelper_addFolderRenameAndDeleteEntries() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val rootDir = Files.createTempDirectory("locus_zip_edit_test").toFile()
    try {
      val zipFile = File(rootDir, "editable.zip")
      ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
        zos.putNextEntry(ZipEntry("alpha.txt"))
        zos.write("alpha".toByteArray())
        zos.closeEntry()
      }
      val archiveItem = localFileItem(zipFile, "application/zip")
      assertTrue(ZipArchiveHelper.canEditZip(context, archiveItem))

      // 1. Create folder
      ZipArchiveHelper.createFolderInZip(
        context = context,
        archiveItem = archiveItem,
        parentZipDir = "",
        folderName = "assets",
        charsetName = "UTF-8",
      )
      var idx = ZipArchiveHelper.loadLocalIndex(zipFile)
      assertTrue(idx.allEntries.any { it.fullPath == "assets" && it.isDirectory })

      // 2. Add stream into assets
      ZipArchiveHelper.addStreamsToZip(
        context = context,
        archiveItem = archiveItem,
        targetZipDir = "assets",
        additions =
          listOf(
            ZipEntryStreamSource(
              name = "hello.txt",
              lastModifiedMillis = 1_700_000_000_000L,
              openStream = { ByteArrayInputStream("world".toByteArray()) },
            ),
          ),
        charsetName = "UTF-8",
      )
      idx = ZipArchiveHelper.loadLocalIndex(zipFile)
      assertTrue(idx.allEntries.any { it.fullPath == "assets/hello.txt" && !it.isDirectory })

      // 3. Rename folder assets -> media (children must follow)
      val assetsDir = idx.allEntries.first { it.fullPath == "assets" && it.isDirectory }
      ZipArchiveHelper.renameZipEntry(
        context = context,
        archiveItem = archiveItem,
        entry = assetsDir,
        newName = "media",
        charsetName = "UTF-8",
      )
      idx = ZipArchiveHelper.loadLocalIndex(zipFile)
      assertFalse(idx.allEntries.any { it.fullPath.startsWith("assets") })
      assertTrue(idx.allEntries.any { it.fullPath == "media" && it.isDirectory })
      assertTrue(idx.allEntries.any { it.fullPath == "media/hello.txt" && !it.isDirectory })

      // 4. Delete media folder recursively
      val mediaDir = idx.allEntries.first { it.fullPath == "media" && it.isDirectory }
      ZipArchiveHelper.deleteZipEntry(
        context = context,
        archiveItem = archiveItem,
        entry = mediaDir,
        charsetName = "UTF-8",
      )
      idx = ZipArchiveHelper.loadLocalIndex(zipFile)
      assertFalse(idx.allEntries.any { it.fullPath.startsWith("media") })
      assertTrue(idx.allEntries.any { it.fullPath == "alpha.txt" })
    } finally {
      rootDir.deleteRecursively()
    }
  }

  // --- 4. ZipViewerScreen Editable vs Read-Only UI ---

  @Test
  fun zipViewerScreen_showsEditControlsOnlyWhenCanEditIsTrue() {
    val rootDir = Files.createTempDirectory("locus_zip_ui_test").toFile()
    try {
      val zipFile = File(rootDir, "sample.zip")
      ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
        zos.putNextEntry(ZipEntry("doc.txt"))
        zos.write("content".toByteArray())
        zos.closeEntry()
      }
      val item = localFileItem(zipFile, "application/zip")

      val canEditState = androidx.compose.runtime.mutableStateOf(true)
      composeRule.setContent {
        LocusTheme {
          ZipViewerScreen(
            item = item,
            canEdit = canEditState.value,
            onBack = {},
            onOpenExternal = {},
            onViewDetails = {},
            onShare = {},
            onExtractArchive = { _, _, _ -> },
            onExtractEntry = { _, _, _ -> },
            onAddFiles = { _, _, _ -> },
            onCreateFolder = { _, _, _ -> },
            onRenameEntry = { _, _, _ -> },
            onDeleteEntry = { _, _ -> },
          )
        }
      }
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("zip_extract_all_button").assertIsDisplayed()
      composeRule.onNodeWithTag("zip_edit_add_menu_button").assertIsDisplayed()

      // Switch to read-only
      canEditState.value = false
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("zip_extract_all_button").assertIsDisplayed()
      composeRule.onNodeWithTag("zip_edit_add_menu_button").assertDoesNotExist()
    } finally {
      rootDir.deleteRecursively()
    }
  }

  // --- 5. Storage Analysis Accuracy & UI ---

  @Test
  fun storageAnalyzer_deduplicatesUid_excludesSystemRomApk_andAccountsTrash() {
    val userVideo =
      StorageItem(
        path = "/storage/emulated/0/Movies/clip.mp4",
        parentPath = "/storage/emulated/0/Movies",
        displayName = "clip.mp4",
        extension = "mp4",
        mimeType = "video/mp4",
        sizeBytes = 100L,
        lastModifiedMillis = 1_700_000_000_000L,
        isDirectory = false,
      )
    val apps =
      listOf(
        // Shared UID pair (should not double count 200+50+10)
        InstalledAppInfo(
          packageName = "com.shared.a",
          appName = "SharedA",
          versionName = "1.0",
          versionCode = 1L,
          isSystemApp = false,
          apkSizeBytes = 200L,
          installedTimeMillis = 0L,
          lastUpdateTimeMillis = 0L,
          sourceApkPath = "/data/app/com.shared.a/base.apk",
          hasLaunchIntent = true,
          uid = 10100,
          appCodeBytes = 200L,
          appDataBytes = 50L,
          appCacheBytes = 10L,
        ),
        InstalledAppInfo(
          packageName = "com.shared.b",
          appName = "SharedB",
          versionName = "1.0",
          versionCode = 1L,
          isSystemApp = false,
          apkSizeBytes = 200L,
          installedTimeMillis = 0L,
          lastUpdateTimeMillis = 0L,
          sourceApkPath = "/data/app/com.shared.b/base.apk",
          hasLaunchIntent = true,
          uid = 10100,
          appCodeBytes = 200L,
          appDataBytes = 50L,
          appCacheBytes = 10L,
        ),
        // ROM system app: /system APK (300) excluded, but user data+cache (40+5) included
        InstalledAppInfo(
          packageName = "com.android.romapp",
          appName = "RomApp",
          versionName = "1.0",
          versionCode = 1L,
          isSystemApp = true,
          apkSizeBytes = 300L,
          installedTimeMillis = 0L,
          lastUpdateTimeMillis = 0L,
          sourceApkPath = "/system/priv-app/RomApp/RomApp.apk",
          hasLaunchIntent = true,
          uid = 10101,
          appCodeBytes = 300L,
          appDataBytes = 40L,
          appCacheBytes = 5L,
        ),
      )

    val report =
      StorageAnalyzer.buildReport(
        totalBytes = 1000L,
        availableBytes = 400L,
        files = listOf(userVideo),
        installedApps = apps,
        trashBytes = 30L,
        trashCount = 2,
        hasUsageStatsPermission = true,
      )

    val appsSlice = report.slices.first { it.category == StorageSliceCategory.APPS }
    val otherSlice = report.slices.first { it.category == StorageSliceCategory.OTHER }
    val systemSlice = report.slices.first { it.category == StorageSliceCategory.SYSTEM }

    // APPS = (200+50+10) + (40+5) = 305
    assertEquals(305L, appsSlice.bytes)
    assertEquals(305L, report.installedAppsTotalBytes)
    // OTHER = trash (30)
    assertEquals(30L, otherSlice.bytes)
    assertEquals(2, otherSlice.fileCount)
    // Used = 600; accountedUsed = 100 (video) + 30 (trash) + 305 (apps) = 435; SYSTEM = 165
    assertEquals(165L, systemSlice.bytes)
    assertTrue(report.hasUsageStatsPermission)
  }

  @Test
  fun storageAnalysisScreen_togglesUsageAccessPromptAndShowsTrashBadge() {
    val baseReport =
      StorageAnalysisReport(
        totalBytes = 1000L,
        usedBytes = 600L,
        availableBytes = 400L,
        scannedFileCount = 1,
        scannedFilesTotalBytes = 100L,
        slices = emptyList(),
        largeFiles = emptyList(),
        duplicateGroups = emptyList(),
        fileTypeSummaries = emptyMap(),
        hasUsageStatsPermission = false,
        trashBytes = 2048L,
        trashCount = 3,
      )

    val reportState = androidx.compose.runtime.mutableStateOf(baseReport)
    var usageAccessClicked = false

    composeRule.setContent {
      LocusTheme {
        StorageAnalysisScreen(
          hasPermission = true,
          report = reportState.value,
          isLoading = false,
          errorMessage = null,
          destination = StorageAnalysisDestination.Overview,
          chartMode = StorageAnalysisChartMode.PIE,
          onBack = {},
          onRefresh = {},
          onRequestPermission = {},
          onRequestUsageAccess = { usageAccessClicked = true },
          onNavigate = {},
          onSelectChartMode = {},
          onOpenFile = {},
          onFileDetails = {},
          onMoveToTrash = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("storage_usage_access_card").assertIsDisplayed()
    composeRule.onNodeWithTag("storage_usage_access_button").performClick()
    composeRule.waitForIdle()
    assertTrue(usageAccessClicked)

    composeRule.onNodeWithTag("storage_analysis_trash_summary").performScrollTo().assertIsDisplayed()

    reportState.value = baseReport.copy(hasUsageStatsPermission = true)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("storage_usage_access_card").assertDoesNotExist()
  }
}
