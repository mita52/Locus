package com.example

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AllFilesRepository
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.CloudAccountStore
import com.example.data.CloudDriveAccount
import com.example.data.CloudDriveClient
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.ConversionSourceCategory
import com.example.data.CreateEntryResult
import com.example.data.FileDetailsInfo
import com.example.data.FileRepository
import com.example.data.FileViewMode
import com.example.data.GoogleDriveAuthResolutionException
import com.example.data.GoogleDriveHttpClient
import com.example.data.GoogleDrivePathUtils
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
import com.example.ui.LocusEvent
import com.example.ui.LocusUiState
import com.example.ui.LocusViewModel
import com.example.ui.MainTab
import com.example.ui.components.ConvertPickerFilter
import com.example.ui.components.InAppConvertFilePickerSheet
import com.example.ui.components.LocusNavigationDrawerSheet
import com.example.ui.components.StorageSelectorSheet
import com.example.ui.screens.CloudLocationScreen
import com.example.ui.screens.ConvertScreen
import com.example.ui.theme.LocusTheme
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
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
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloudDriveAndPickerTest {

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

  // --- Helpers ---

  private class InMemoryCloudAccountStore(initial: CloudDriveAccount? = null) : CloudAccountStore {
    var stored: CloudDriveAccount? = initial

    override fun currentAccount(): CloudDriveAccount? = stored

    override suspend fun saveAccount(account: CloudDriveAccount) {
      stored = account
    }

    override suspend fun clearAccount() {
      stored = null
    }
  }

  private fun jsonResponse(request: Request, code: Int, json: String): Response =
    Response.Builder()
      .request(request)
      .protocol(Protocol.HTTP_1_1)
      .code(code)
      .message(if (code in 200..299) "OK" else "ERR")
      .body(json.toResponseBody("application/json".toMediaType()))
      .build()

  private fun bytesResponse(request: Request, code: Int, mime: String, data: ByteArray): Response =
    Response.Builder()
      .request(request)
      .protocol(Protocol.HTTP_1_1)
      .code(code)
      .message("OK")
      .body(data.toResponseBody(mime.toMediaType()))
      .build()

  private fun sampleCloudItem(
    id: String,
    name: String,
    mime: String,
    isDir: Boolean = false,
    parentPath: String = GoogleDrivePathUtils.DRIVE_ROOT_PATH,
    workspaceMime: String? = null,
    localCachePath: String? = null,
  ): StorageItem =
    StorageItem(
      path = GoogleDrivePathUtils.filePathForId(id),
      parentPath = parentPath,
      displayName = name,
      extension = if (isDir) null else name.substringAfterLast('.', "").lowercase().ifBlank { null },
      mimeType = if (isDir) "inode/directory" else mime,
      sizeBytes = if (isDir) null else 1024L,
      lastModifiedMillis = 1_700_000_000_000L,
      isDirectory = isDir,
      isCloud = true,
      cloudFileId = id,
      cloudWorkspaceMimeType = workspaceMime,
      localCachePath = localCachePath,
    )

  private fun sampleLocalItem(
    name: String,
    mime: String,
    dir: String = "/storage/emulated/0/Pictures",
  ): StorageItem =
    StorageItem(
      path = "$dir/$name",
      parentPath = dir,
      displayName = name,
      extension = name.substringAfterLast('.', "").lowercase(),
      mimeType = mime,
      sizeBytes = 2048L,
      lastModifiedMillis = 1_700_000_000_000L,
      isDirectory = false,
    )

  private class FakeSettingsRepository : SettingsRepository {
    private val flow = MutableStateFlow(AppSettings(hasCompletedOnboarding = true))
    override val settingsFlow: Flow<AppSettings> = flow

    override suspend fun setThemeMode(mode: AppThemeMode) {}

    override suspend fun setUiScalePreset(preset: UiScalePreset) {}

    override suspend fun setMediaGridColumns(columns: Int) {}

    override suspend fun setViewMode(mode: FileViewMode) {}

    override suspend fun setImageCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setVideoCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setOtherCategoryViewMode(mode: FileViewMode) {}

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

  private class FakeCloudFileRepository(
    private val accountStore: InMemoryCloudAccountStore,
    private val rootsList: MutableList<StorageRoot>,
    private val dirContents: Map<String, List<StorageItem>> = emptyMap(),
    private val categoryContents: Map<ManagementCategory, List<StorageItem>> = emptyMap(),
    var stageTransform: (StorageItem) -> StorageItem = { it },
  ) : FileRepository {
    override fun hasAllFilesAccess(): Boolean = true

    override suspend fun getStorageRoots(): List<StorageRoot> = rootsList.toList()

    override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> = emptyList()

    override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
      Result.failure(UnsupportedOperationException())

    override suspend fun releaseSafTree(treeUriString: String): Result<Unit> = Result.success(Unit)

    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
      Result.success(dirContents[directoryPath].orEmpty())

    override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
      Result.success(dirContents[directoryPath].orEmpty().filter { it.isDirectory })

    override suspend fun transferFile(
      item: StorageItem,
      targetNode: BreadcrumbNode,
      mode: TransferMode,
      resolution: MoveConflictResolution,
      onProgress: (Float?) -> Unit,
    ): MoveResult = MoveResult.Failure("not used")

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult =
      RenameResult.Failure("not used")

    override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
      Result.failure(UnsupportedOperationException())

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult = CreateEntryResult.Failure("not used")

    override suspend fun readFileBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>> =
      Result.failure(UnsupportedOperationException())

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

    override suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun scanCategorySummary(includeSystemApps: Boolean): Result<Map<ManagementCategory, Int>> =
      Result.success(emptyMap())

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
      Result.success(categoryContents[category].orEmpty())

    override suspend fun listInstalledApps(includeSystemApps: Boolean): Result<List<InstalledAppInfo>> =
      Result.success(emptyList())

    override suspend fun stageCloudItems(items: List<StorageItem>): Result<List<StorageItem>> =
      Result.success(items.map(stageTransform))

    override suspend fun refreshCloudDriveAccount(): Result<CloudDriveAccount?> =
      Result.success(accountStore.currentAccount())

    override suspend fun disconnectCloudDriveAccount(): Result<Unit> {
      accountStore.clearAccount()
      rootsList.removeAll { it.isCloud }
      return Result.success(Unit)
    }
  }

  // --- 1. GoogleDriveHttpClient REST v3 & Auth Retry Tests ---

  @Test
  fun googleDriveHttpClient_parsesAboutAndFilesAndRetriesOn401() = runTest(testDispatcher) {
    val accountStore = InMemoryCloudAccountStore(CloudDriveAccount(isConnected = true))
    val tokenFetchCount = AtomicInteger(0)
    val invalidateCount = AtomicInteger(0)
    val seenUrls = mutableListOf<String>()

    val mockClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            seenUrls.add(url)
            val auth = req.header("Authorization").orEmpty()
            if (url.contains("/about") && auth == "Bearer token-1") {
              jsonResponse(req, 401, """{"error":{"message":"Invalid Credentials"}}""")
            } else if (url.contains("/about")) {
              jsonResponse(
                req,
                200,
                """
                {
                  "user": {"displayName": "Test User", "emailAddress": "test@example.com"},
                  "storageQuota": {"limit": "16106127360", "usage": "2147483648"}
                }
                """.trimIndent(),
              )
            } else if (url.contains("/files") && req.method == "GET") {
              jsonResponse(
                req,
                200,
                """
                {
                  "files": [
                    {
                      "id": "fld1",
                      "name": "Projects",
                      "mimeType": "application/vnd.google-apps.folder",
                      "modifiedTime": "2026-01-02T03:04:05Z",
                      "parents": ["root"]
                    },
                    {
                      "id": "doc1",
                      "name": "Spec",
                      "mimeType": "application/vnd.google-apps.document",
                      "modifiedTime": "2026-01-03T04:05:06Z",
                      "parents": ["root"]
                    },
                    {
                      "id": "img1",
                      "name": "banner.png",
                      "mimeType": "image/png",
                      "size": "4096",
                      "thumbnailLink": "https://lh3.example/thumb1",
                      "parents": ["root"]
                    }
                  ]
                }
                """.trimIndent(),
              )
            } else {
              jsonResponse(req, 404, "{}")
            }
          },
        )
        .build()

    val client =
      GoogleDriveHttpClient(
        accountStore = accountStore,
        tokenProvider = { force ->
          val n = tokenFetchCount.incrementAndGet()
          if (force || n > 1) "token-2" else "token-1"
        },
        onInvalidateToken = { invalidateCount.incrementAndGet() },
        onClearAccountOnSignOut = { accountStore.clearAccount() },
        httpClient = mockClient,
      )

    val account = client.refreshAccountInfo().getOrThrow()
    assertEquals("test@example.com", account.email)
    assertEquals(16106127360L, account.quotaTotalBytes)
    assertEquals(2147483648L, account.quotaUsedBytes)
    assertEquals(1, invalidateCount.get())
    assertEquals("test@example.com", accountStore.currentAccount()?.email)

    val children = client.listChildren("root").getOrThrow()
    assertEquals(3, children.size)
    val folder = children.first { it.displayName == "Projects" }
    assertTrue(folder.isDirectory)
    assertTrue(folder.isCloud)
    assertEquals("gdrive://fld1", folder.path)

    val doc = children.first { it.cloudFileId == "doc1" }
    assertEquals("Spec.pdf", doc.displayName)
    assertEquals("pdf", doc.extension)
    assertEquals("application/pdf", doc.mimeType)
    assertEquals("application/vnd.google-apps.document", doc.cloudWorkspaceMimeType)

    val img = children.first { it.cloudFileId == "img1" }
    assertEquals("banner.png", img.displayName)
    assertEquals(4096L, img.sizeBytes)
    assertEquals("https://lh3.example/thumb1", img.cloudThumbnailUrl)
  }

  @Test
  fun googleDriveHttpClient_mutationsAndExportDownload() = runTest(testDispatcher) {
    val accountStore = InMemoryCloudAccountStore(CloudDriveAccount(isConnected = true))
    val recordedCalls = mutableListOf<Pair<String, String>>()

    val mockClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            recordedCalls.add(req.method to url)
            when {
              req.method == "PATCH" && url.contains("/files/f1") ->
                jsonResponse(
                  req,
                  200,
                  """{"id":"f1","name":"renamed.txt","mimeType":"text/plain","size":"12","parents":["fld2"]}""",
                )
              req.method == "POST" && url.contains("/files/f1/copy") ->
                jsonResponse(
                  req,
                  200,
                  """{"id":"f2","name":"copy.txt","mimeType":"text/plain","size":"12","parents":["fld2"]}""",
                )
              req.method == "POST" && url.contains("/upload/drive/v3/files") ->
                jsonResponse(
                  req,
                  200,
                  """{"id":"up1","name":"hello.txt","mimeType":"text/plain","size":"5","parents":["root"]}""",
                )
              req.method == "GET" && url.contains("/files/doc1/export") ->
                bytesResponse(req, 200, "application/pdf", "%PDF-1.4\n".toByteArray())
              else -> jsonResponse(req, 404, "{}")
            }
          },
        )
        .build()

    val client =
      GoogleDriveHttpClient(
        accountStore = accountStore,
        tokenProvider = { "valid-token" },
        onInvalidateToken = {},
        onClearAccountOnSignOut = {},
        httpClient = mockClient,
      )

    val renamed = client.renameFile("f1", "renamed.txt").getOrThrow()
    assertEquals("renamed.txt", renamed.displayName)

    val moved = client.moveFile("f1", "root", "fld2", "renamed.txt").getOrThrow()
    assertEquals("gdrive://fld2", moved.parentPath)
    assertTrue(recordedCalls.any { it.first == "PATCH" && it.second.contains("addParents=fld2") && it.second.contains("removeParents=root") })

    val copied = client.copyFile("f1", "fld2", "copy.txt").getOrThrow()
    assertEquals("gdrive://f2", copied.path)

    client.trashFile("f1").getOrThrow()
    assertTrue(recordedCalls.any { it.first == "PATCH" && it.second.contains("/files/f1") })

    val workDir = Files.createTempDirectory("gdrive_upload_test").toFile()
    try {
      val src = File(workDir, "hello.txt").apply { writeText("hello") }
      val uploaded = client.uploadFile("root", "hello.txt", "text/plain", src).getOrThrow()
      assertEquals("gdrive://up1", uploaded.path)

      val docItem =
        sampleCloudItem(
          id = "doc1",
          name = "Spec.pdf",
          mime = "application/pdf",
          workspaceMime = "application/vnd.google-apps.document",
        )
      val downloaded = File(workDir, "Spec.pdf")
      client.downloadToFile(docItem, downloaded).getOrThrow()
      assertTrue(downloaded.exists())
      assertTrue(downloaded.readText().startsWith("%PDF"))
    } finally {
      workDir.deleteRecursively()
    }
  }

  // --- 2. AllFilesRepository Cloud Integration Tests ---

  @Test
  fun allFilesRepository_stagesCloudItemsAndTransfersLocalToDrive() = runTest(testDispatcher) {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fakeDrive =
      object : CloudDriveClient {
        var uploadedName: String? = null
        var downloadedToLocal: File? = null

        override fun isConnected(): Boolean = true

        override fun currentAccount(): CloudDriveAccount =
          CloudDriveAccount(email = "user@locus.app", isConnected = true, quotaTotalBytes = 10_000L, quotaUsedBytes = 2_000L)

        override suspend fun listChildren(folderId: String): Result<List<StorageItem>> =
          Result.success(listOf(sampleCloudItem("c1", "cloud_note.txt", "text/plain")))

        override suspend fun listSubfolders(folderId: String): Result<List<StorageItem>> =
          Result.success(emptyList())

        override suspend fun searchFiles(query: String, parentFolderId: String?): Result<List<StorageItem>> =
          Result.success(emptyList())

        override suspend fun getFileMetadata(fileId: String): Result<StorageItem> =
          Result.failure(UnsupportedOperationException())

        override suspend fun createEntry(parentFolderId: String, name: String, isDirectory: Boolean): CreateEntryResult =
          CreateEntryResult.Failure("not used")

        override suspend fun renameFile(fileId: String, newName: String): Result<StorageItem> =
          Result.failure(UnsupportedOperationException())

        override suspend fun trashFile(fileId: String): Result<Unit> = Result.success(Unit)

        override suspend fun moveFile(fileId: String, fromParentId: String?, toParentId: String, newName: String?): Result<StorageItem> =
          Result.failure(UnsupportedOperationException())

        override suspend fun copyFile(fileId: String, toParentId: String, newName: String): Result<StorageItem> =
          Result.failure(UnsupportedOperationException())

        override suspend fun uploadFile(
          parentFolderId: String,
          fileName: String,
          mimeType: String,
          sourceFile: File,
          onProgress: (Float?) -> Unit,
        ): Result<StorageItem> {
          uploadedName = fileName
          return Result.success(sampleCloudItem("up99", fileName, mimeType))
        }

        override suspend fun updateFileContent(fileId: String, mimeType: String, bytes: ByteArray): Result<Unit> =
          Result.success(Unit)

        override suspend fun downloadToFile(
          item: StorageItem,
          destFile: File,
          onProgress: (Float?) -> Unit,
        ): Result<File> {
          destFile.writeText("downloaded cloud content")
          downloadedToLocal = destFile
          return Result.success(destFile)
        }

        override suspend fun readBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>> =
          Result.success("downloaded cloud content".toByteArray() to false)

        override suspend fun fetchThumbnailBytes(thumbnailUrl: String): ByteArray? = null

        override suspend fun refreshAccountInfo(): Result<CloudDriveAccount> = Result.success(currentAccount())

        override suspend fun disconnect(): Result<Unit> = Result.success(Unit)
      }

    val repo = AllFilesRepository(context, cloudDriveClient = fakeDrive)
    val roots = repo.getStorageRoots()
    val driveRoot = roots.firstOrNull { it.isCloud }
    assertNotNull(driveRoot)
    assertEquals("user@locus.app", driveRoot?.accountEmail)

    val cloudChildren = repo.listChildren(GoogleDrivePathUtils.DRIVE_ROOT_PATH).getOrThrow()
    assertEquals(1, cloudChildren.size)

    val staged = repo.stageCloudItems(cloudChildren).getOrThrow()
    assertEquals(1, staged.size)
    val cachedPath = staged.first().localCachePath
    assertNotNull(cachedPath)
    assertTrue(File(cachedPath!!).exists())

    // Local -> Drive copy transfer
    val tempDir = Files.createTempDirectory("repo_cloud_transfer").toFile()
    try {
      val localFile = File(tempDir, "local_photo.jpg").apply { writeText("imgbytes") }
      val localItem =
        StorageItem(
          path = localFile.absolutePath,
          parentPath = tempDir.absolutePath,
          displayName = localFile.name,
          extension = "jpg",
          mimeType = "image/jpeg",
          sizeBytes = localFile.length(),
          lastModifiedMillis = localFile.lastModified(),
          isDirectory = false,
        )
      val cloudDest =
        BreadcrumbNode(
          path = GoogleDrivePathUtils.DRIVE_ROOT_PATH,
          displayName = "Google ドライブ",
          isCloud = true,
          cloudFileId = "root",
        )
      val copyRes =
        repo.transferFile(
          item = localItem,
          targetNode = cloudDest,
          mode = TransferMode.COPY,
          resolution = MoveConflictResolution.OVERWRITE,
          onProgress = {},
        )
      assertTrue(copyRes is MoveResult.Success)
      assertEquals("local_photo.jpg", fakeDrive.uploadedName)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  // --- 3. In-App Conversion File Picker & ConvertScreen UI Tests ---

  @Test
  fun inAppConvertPickerSheet_enforcesCategoryLockAndExcludesCloudRoots() {
    val localRoot =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )
    val driveRoot =
      StorageRoot(
        path = GoogleDrivePathUtils.DRIVE_ROOT_PATH,
        displayName = "Google ドライブ (test@locus.app)",
        kind = StorageKind.GOOGLE_DRIVE,
        totalBytes = 15_000_000_000L,
        availableBytes = 10_000_000_000L,
        accountEmail = "test@locus.app",
      )
    val localImg = sampleLocalItem("vacation.jpg", "image/jpeg", "/storage/emulated/0")
    val localAudio = sampleLocalItem("song.mp3", "audio/mpeg", "/storage/emulated/0")
    val driveImg = sampleCloudItem("d_img", "cloud_art.png", "image/png")

    var confirmedItems: List<StorageItem> = emptyList()

    composeRule.setContent {
      LocusTheme {
        InAppConvertFilePickerSheet(
          storageRoots = listOf(localRoot, driveRoot),
          initialRoot = driveRoot,
          initialBreadcrumbs = listOf(BreadcrumbNode(path = driveRoot.path, displayName = driveRoot.displayName, isCloud = true)),
          initialFilter = ConvertPickerFilter.ALL,
          existingSelectedItems = emptyList(),
          replaceExisting = true,
          hasAllFilesAccess = true,
          onLoadDirectory = { path ->
            when (path) {
              localRoot.path -> Result.success(listOf(localImg, localAudio))
              driveRoot.path -> Result.success(listOf(driveImg))
              else -> Result.success(emptyList())
            }
          },
          onLoadCategoryFiles = { Result.success(emptyList()) },
          onConfirmSelection = { confirmedItems = it },
          onDismiss = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("in_app_convert_picker_sheet").assertIsDisplayed()
    // Cloud root and Drive connect chip are excluded from the conversion picker
    assertTrue(composeRule.onAllNodesWithTag("convert_picker_root_${driveRoot.displayName}").fetchSemanticsNodes().isEmpty())
    assertTrue(composeRule.onAllNodesWithTag("convert_picker_connect_drive_chip").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("convert_picker_root_${localRoot.displayName}").assertIsDisplayed()

    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("convert_picker_item_vacation.jpg").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("convert_picker_item_vacation.jpg").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    // Selecting an image locks batch selection to IMAGE category & prevents audio addition
    composeRule.onNodeWithTag("convert_picker_lock_banner").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_picker_list").performScrollToNode(hasTestTag("convert_picker_item_song.mp3"))
    composeRule.onNodeWithTag("convert_picker_item_song.mp3").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("convert_picker_confirm_button").performClick()
    composeRule.waitForIdle()

    assertEquals(1, confirmedItems.size)
    assertEquals(listOf("vacation.jpg"), confirmedItems.map { it.displayName })
  }

  @Test
  fun convertScreen_opensInAppPickerFromHeroButtonAndQuickCategoryCards() {
    val localRoot =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )
    val state =
      LocusUiState(
        selectedTab = MainTab.CONVERT,
        storageRoots = listOf(localRoot),
        activeRoot = localRoot,
        hasPermission = true,
      )

    composeRule.setContent {
      LocusTheme {
        ConvertScreen(
          uiState = state,
          onRemoveWorkspaceItem = {},
          onClearWorkspaceItems = {},
          onStartConversion = { _, _, _ -> },
          onCancelConversion = {},
          onOpenOutputFile = {},
          onOpenOutputLocation = {},
          onSelectWorkspaceItems = { _, _ -> },
          onLoadPickerDirectory = { Result.success(emptyList()) },
          onLoadPickerCategoryFiles = { Result.success(emptyList()) },
        )
      }
    }
    composeRule.waitForIdle()

    // Tapping primary button opens In-App Picker instead of external SAF documents
    composeRule.onNodeWithTag("convert_pick_files_button").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("in_app_convert_picker_sheet").assertIsDisplayed()

    composeRule.onNodeWithTag("convert_picker_close_button").performClick()
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithTag("in_app_convert_picker_sheet").fetchSemanticsNodes().isEmpty())

    // Tapping quick category card also opens the In-App Picker
    composeRule.onNodeWithTag("convert_quick_card_image").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("in_app_convert_picker_sheet").assertIsDisplayed()
  }

  // --- 4. StorageSelectorSheet Cloud Section Tests ---

  @Test
  fun storageSelectorSheet_showsConnectButtonAndConnectedQuotaCard() {
    val localRoot =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )
    val driveRoot =
      StorageRoot(
        path = GoogleDrivePathUtils.DRIVE_ROOT_PATH,
        displayName = "Google ドライブ (alex@locus.app)",
        kind = StorageKind.GOOGLE_DRIVE,
        totalBytes = 15_000_000_000L,
        availableBytes = 12_000_000_000L,
        accountEmail = "alex@locus.app",
      )

    var connectClicks = 0
    var disconnectedRoot: StorageRoot? = null
    val isDriveConnected = androidx.compose.runtime.mutableStateOf(false)

    composeRule.setContent {
      LocusTheme {
        val roots = if (isDriveConnected.value) listOf(localRoot, driveRoot) else listOf(localRoot)
        StorageSelectorSheet(
          storageRoots = roots,
          activeRoot = localRoot,
          unmountedVolumes = emptyList(),
          onSelectRoot = {},
          onAddExternalSaf = {},
          onReleaseSafRoot = {},
          onDismiss = {},
          isConnectingGoogleDrive = false,
          onConnectGoogleDrive = { connectClicks++ },
          onDisconnectCloudDrive = { disconnectedRoot = it },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("cloud_google_drive_connect_button").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(1, connectClicks)

    isDriveConnected.value = true
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("storage_root_card_${driveRoot.displayName}").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("cloud_disconnect_button").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(driveRoot.path, disconnectedRoot?.path)
  }

  // --- 5. Side Menu Cloud Button & CloudLocationScreen Tests ---

  @Test
  fun navigationDrawer_displaysCloudButtonAndConnectedBadge() {
    var cloudClicks = 0
    val connected = androidx.compose.runtime.mutableStateOf(false)

    composeRule.setContent {
      LocusTheme {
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
          isCloudSelected = false,
          cloudDriveAccount =
            if (connected.value) CloudDriveAccount(email = "u@locus.app", isConnected = true) else null,
          onOpenCloudLocation = { cloudClicks++ },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("drawer_item_cloud").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(1, cloudClicks)

    connected.value = true
    composeRule.waitForIdle()
    composeRule.onNodeWithText("接続中").assertIsDisplayed()
  }

  @Test
  fun cloudLocationScreen_rendersDisconnectedAndConnectedStates() {
    var connectCalls = 0
    var openBrowserCalls = 0
    var disconnectCalls = 0
    val isConnected = androidx.compose.runtime.mutableStateOf(false)

    val account =
      CloudDriveAccount(
        email = "udon@example.com",
        displayName = "Udon",
        quotaTotalBytes = 15_000_000_000L,
        quotaUsedBytes = 3_000_000_000L,
        isConnected = true,
      )
    val driveRoot = GoogleDrivePathUtils.buildStorageRoot(account)

    composeRule.setContent {
      LocusTheme {
        CloudLocationScreen(
          cloudDriveAccount = if (isConnected.value) account else null,
          driveRoot = if (isConnected.value) driveRoot else null,
          isConnecting = false,
          onBack = {},
          onConnectGoogleDrive = { connectCalls++ },
          onOpenDriveBrowser = { openBrowserCalls++ },
          onRefreshAccount = {},
          onDisconnectGoogleDrive = { disconnectCalls++ },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("cloud_location_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("cloud_screen_connect_google_drive_button").assertIsDisplayed().performClick()
    assertEquals(1, connectCalls)

    isConnected.value = true
    composeRule.waitForIdle()

    composeRule.onNodeWithText("udon@example.com").assertIsDisplayed()
    composeRule.onNodeWithTag("cloud_screen_quota_bar").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithTag("cloud_screen_open_convert_button").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("cloud_screen_open_drive_button").performClick()
    assertEquals(1, openBrowserCalls)

    composeRule.onNodeWithTag("cloud_screen_disconnect_button").performClick()
    assertEquals(1, disconnectCalls)
  }

  @Test
  fun viewModel_cloudScreenNavigationAndExcludesCloudItemsFromConversion() = runTest(testDispatcher) {
    val accountStore =
      InMemoryCloudAccountStore(
        CloudDriveAccount(email = "vm@locus.app", isConnected = true, quotaTotalBytes = 10_000L, quotaUsedBytes = 1_000L),
      )
    val driveRoot = GoogleDrivePathUtils.buildStorageRoot(accountStore.currentAccount())
    val localRoot =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )
    val cloudImage = sampleCloudItem("vm_img1", "remote.png", "image/png")
    val repo =
      FakeCloudFileRepository(
        accountStore = accountStore,
        rootsList = mutableListOf(localRoot, driveRoot),
        dirContents = mapOf(driveRoot.path to listOf(cloudImage)),
        stageTransform = { item -> item.copy(localCachePath = "/tmp/cached_${item.displayName}") },
      )

    val viewModel =
      LocusViewModel(
        repository = repo,
        settingsRepository = FakeSettingsRepository(),
      )
    advanceUntilIdle()

    assertFalse(ConversionCapabilityAnalyzer.isConvertible(cloudImage))
    assertTrue(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(cloudImage)).isEmpty())

    viewModel.openCloudScreen()
    assertTrue(viewModel.uiState.value.isCloudScreenOpen)

    viewModel.openCloudDriveInBrowser()
    advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isCloudScreenOpen)
    assertEquals(MainTab.MAIN_STORAGE, viewModel.uiState.value.selectedTab)
    assertEquals(driveRoot.path, viewModel.uiState.value.activeRoot?.path)

    viewModel.openCloudScreen()
    assertTrue(viewModel.uiState.value.isCloudScreenOpen)
    viewModel.closeCloudScreen()
    assertFalse(viewModel.uiState.value.isCloudScreenOpen)

    // Cloud items are ignored by both conversion dialog and conversion workspace selection
    viewModel.openConvertDialog(listOf(cloudImage))
    assertEquals(null, viewModel.uiState.value.convertDialogTargets)

    viewModel.selectConvertWorkspaceItems(listOf(cloudImage), replaceExisting = true)
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.convertWorkspaceTargets.isEmpty())
  }

  // --- 6. Bug-Fix Regression Tests (v1.3) ---

  @Test
  fun allFilesRepository_blocksCloudFolderTransferIntoDescendantAndRefreshesStaleCache() =
    runTest(testDispatcher) {
      val context = ApplicationProvider.getApplicationContext<Context>()
      var downloadCount = 0
      val parentFolder =
        sampleCloudItem(
          id = "fld_parent",
          name = "Parent",
          mime = GoogleDrivePathUtils.FOLDER_MIME_TYPE,
          isDir = true,
          parentPath = GoogleDrivePathUtils.DRIVE_ROOT_PATH,
        )
      val childFolder =
        sampleCloudItem(
          id = "fld_child",
          name = "Child",
          mime = GoogleDrivePathUtils.FOLDER_MIME_TYPE,
          isDir = true,
          parentPath = GoogleDrivePathUtils.filePathForId("fld_parent"),
        )
      val grandchildFolder =
        sampleCloudItem(
          id = "fld_grand",
          name = "Grandchild",
          mime = GoogleDrivePathUtils.FOLDER_MIME_TYPE,
          isDir = true,
          parentPath = GoogleDrivePathUtils.filePathForId("fld_child"),
        )
      var currentPayload = "v1"
      var remoteModified = 1_700_000_000_000L

      val fakeDrive =
        object : CloudDriveClient {
          override fun isConnected(): Boolean = true

          override fun currentAccount(): CloudDriveAccount =
            CloudDriveAccount(email = "v13@locus.app", isConnected = true)

          override suspend fun listChildren(folderId: String): Result<List<StorageItem>> =
            Result.success(emptyList())

          override suspend fun listSubfolders(folderId: String): Result<List<StorageItem>> =
            Result.success(emptyList())

          override suspend fun searchFiles(
            query: String,
            parentFolderId: String?,
          ): Result<List<StorageItem>> = Result.success(emptyList())

          override suspend fun getFileMetadata(fileId: String): Result<StorageItem> =
            when (fileId) {
              "fld_parent" -> Result.success(parentFolder)
              "fld_child" -> Result.success(childFolder)
              "fld_grand" -> Result.success(grandchildFolder)
              else -> Result.failure(IllegalArgumentException("Unknown id: $fileId"))
            }

          override suspend fun createEntry(
            parentFolderId: String,
            name: String,
            isDirectory: Boolean,
          ): CreateEntryResult = CreateEntryResult.Failure("not expected")

          override suspend fun renameFile(fileId: String, newName: String): Result<StorageItem> =
            Result.failure(UnsupportedOperationException())

          override suspend fun trashFile(fileId: String): Result<Unit> = Result.success(Unit)

          override suspend fun moveFile(
            fileId: String,
            fromParentId: String?,
            toParentId: String,
            newName: String?,
          ): Result<StorageItem> = Result.failure(AssertionError("moveFile should not be invoked"))

          override suspend fun copyFile(
            fileId: String,
            toParentId: String,
            newName: String,
          ): Result<StorageItem> = Result.failure(AssertionError("copyFile should not be invoked"))

          override suspend fun uploadFile(
            parentFolderId: String,
            fileName: String,
            mimeType: String,
            sourceFile: File,
            onProgress: (Float?) -> Unit,
          ): Result<StorageItem> = Result.failure(UnsupportedOperationException())

          override suspend fun updateFileContent(
            fileId: String,
            mimeType: String,
            bytes: ByteArray,
          ): Result<Unit> = Result.success(Unit)

          override suspend fun downloadToFile(
            item: StorageItem,
            destFile: File,
            onProgress: (Float?) -> Unit,
          ): Result<File> {
            downloadCount++
            destFile.writeText(currentPayload)
            item.lastModifiedMillis?.let { destFile.setLastModified(it) }
            return Result.success(destFile)
          }

          override suspend fun readBytes(
            item: StorageItem,
            maxBytes: Int,
          ): Result<Pair<ByteArray, Boolean>> = Result.success(ByteArray(0) to false)

          override suspend fun fetchThumbnailBytes(thumbnailUrl: String): ByteArray? = null

          override suspend fun refreshAccountInfo(): Result<CloudDriveAccount> =
            Result.success(currentAccount())

          override suspend fun disconnect(): Result<Unit> = Result.success(Unit)
        }

      val repo = AllFilesRepository(context, cloudDriveClient = fakeDrive)
      val grandchildNode =
        BreadcrumbNode(
          path = grandchildFolder.path,
          displayName = grandchildFolder.displayName,
          isCloud = true,
          cloudFileId = "fld_grand",
        )

      val copyIntoDescendant =
        repo.transferFile(
          item = parentFolder,
          targetNode = grandchildNode,
          mode = TransferMode.COPY,
          resolution = MoveConflictResolution.ASK,
          onProgress = {},
        )
      assertTrue(copyIntoDescendant is MoveResult.Failure)

      val moveIntoDescendant =
        repo.transferFile(
          item = parentFolder,
          targetNode = grandchildNode,
          mode = TransferMode.MOVE,
          resolution = MoveConflictResolution.ASK,
          onProgress = {},
        )
      assertTrue(moveIntoDescendant is MoveResult.Failure)

      // Cloud staged cache invalidation when remote modified timestamp advances (even if size matches)
      val cloudFileV1 =
        sampleCloudItem("doc_ts", "note.txt", "text/plain").copy(
          sizeBytes = 2L,
          lastModifiedMillis = remoteModified,
        )
      val stagedV1 = repo.stageCloudItems(listOf(cloudFileV1)).getOrThrow().single()
      assertEquals(1, downloadCount)
      assertEquals("v1", File(stagedV1.localCachePath!!).readText())

      // Same timestamp -> cache hit
      repo.stageCloudItems(listOf(cloudFileV1)).getOrThrow()
      assertEquals(1, downloadCount)

      // Newer remote timestamp with identical byte length -> re-download
      currentPayload = "v2"
      remoteModified += 60_000L
      val cloudFileV2 = cloudFileV1.copy(lastModifiedMillis = remoteModified)
      val stagedV2 = repo.stageCloudItems(listOf(cloudFileV2)).getOrThrow().single()
      assertEquals(2, downloadCount)
      assertEquals("v2", File(stagedV2.localCachePath!!).readText())
    }

  @Test
  fun viewModel_openLocationInMainStorageCloudSubfolderAndSurfacesAuthResolution() =
    runTest(testDispatcher) {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val pendingIntent =
        PendingIntent.getActivity(
          context,
          0,
          Intent("com.example.TEST_CONSENT"),
          PendingIntent.FLAG_IMMUTABLE,
        )
      val accountStore =
        InMemoryCloudAccountStore(CloudDriveAccount(email = "v13@locus.app", isConnected = true))
      val driveRoot = GoogleDrivePathUtils.buildStorageRoot(accountStore.currentAccount())
      val localRoot =
        StorageRoot(
          path = "/storage/emulated/0",
          displayName = "内部ストレージ",
          kind = StorageKind.INTERNAL,
          totalBytes = 64_000_000_000L,
          availableBytes = 32_000_000_000L,
        )
      val subfolderFile =
        sampleCloudItem(
          id = "sub_f1",
          name = "budget.txt",
          mime = "text/plain",
          parentPath = GoogleDrivePathUtils.filePathForId("sub_dir_9"),
        )

      val repo =
        object : FileRepository {
          override fun hasAllFilesAccess(): Boolean = true

          override suspend fun getStorageRoots(): List<StorageRoot> = listOf(localRoot, driveRoot)

          override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> = emptyList()

          override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
            Result.failure(UnsupportedOperationException())

          override suspend fun releaseSafTree(treeUriString: String): Result<Unit> = Result.success(Unit)

          override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
            Result.success(if (directoryPath == subfolderFile.parentPath) listOf(subfolderFile) else emptyList())

          override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
            Result.success(emptyList())

          override suspend fun transferFile(
            item: StorageItem,
            targetNode: BreadcrumbNode,
            mode: TransferMode,
            resolution: MoveConflictResolution,
            onProgress: (Float?) -> Unit,
          ): MoveResult =
            MoveResult.Failure(
              reason = "consent required",
              errorCause = GoogleDriveAuthResolutionException(pendingIntent),
            )

          override suspend fun renameItem(item: StorageItem, newName: String): RenameResult =
            RenameResult.Failure("not used")

          override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
            Result.failure(UnsupportedOperationException())

          override suspend fun createEntry(
            parentNode: BreadcrumbNode,
            name: String,
            isDirectory: Boolean,
          ): CreateEntryResult =
            CreateEntryResult.Failure(
              reason = "consent required",
              errorCause = GoogleDriveAuthResolutionException(pendingIntent),
            )

          override suspend fun readFileBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>> =
            Result.failure(UnsupportedOperationException())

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

          override suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
            BatchOperationResult(0, emptyList())

          override suspend fun scanCategorySummary(includeSystemApps: Boolean): Result<Map<ManagementCategory, Int>> =
            Result.success(emptyMap())

          override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
            Result.success(emptyList())

          override suspend fun listInstalledApps(includeSystemApps: Boolean): Result<List<InstalledAppInfo>> =
            Result.success(emptyList())

          override suspend fun refreshCloudDriveAccount(): Result<CloudDriveAccount?> =
            Result.success(accountStore.currentAccount())
        }

      val viewModel =
        LocusViewModel(
          repository = repo,
          settingsRepository = FakeSettingsRepository(),
        )
      advanceUntilIdle()

      // Bug 2 verification: openLocationInMainStorage for a file inside a cloud subfolder
      viewModel.openLocationInMainStorage(subfolderFile)
      advanceUntilIdle()
      val crumbs = viewModel.uiState.value.breadcrumbs
      assertEquals(2, crumbs.size)
      assertEquals(driveRoot.displayName, crumbs[0].displayName)
      assertEquals("フォルダ", crumbs[1].displayName)
      assertEquals(subfolderFile.parentPath, crumbs[1].path)
      assertTrue(crumbs[1].isCloud)

      // Bug 3 verification: createEntry surfacing GoogleDriveAuthResolutionException launches consent event
      val events = mutableListOf<LocusEvent>()
      val collectJob = launch { viewModel.events.collect { events.add(it) } }
      viewModel.createNewEntry("NewCloudFolder", isDirectory = true)
      advanceUntilIdle()
      assertTrue(events.any { it is LocusEvent.LaunchGoogleDriveConsent })
      collectJob.cancel()
    }
}
