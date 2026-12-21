package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.ActivityActionType
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.ConversionBatchResult
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.ConversionOptions
import com.example.data.ConversionProgress
import com.example.data.ConversionSourceCategory
import com.example.data.ConversionTargetFormat
import com.example.data.CreateEntryResult
import com.example.data.DocumentAndImageConverter
import com.example.data.FileConversionCoordinator
import com.example.data.FileDetailsInfo
import com.example.data.FileRepository
import com.example.data.FileViewMode
import com.example.data.InMemoryActivityRepository
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MediaConverterEngine
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.RenameResult
import com.example.data.SafStorageHelper
import com.example.data.SettingsRepository
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.TextTargetCharset
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.ui.LocusEvent
import com.example.ui.LocusUiState
import com.example.ui.LocusViewModel
import com.example.ui.components.ConvertFilesDialog
import com.example.ui.components.FileListRow
import com.example.ui.screens.ConvertScreen
import com.example.ui.theme.LocusTheme
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.file.Files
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
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FileConversionTest {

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

  private class StubConversionRepository : FileRepository {
    var lastConvertedItems: List<StorageItem> = emptyList()
    var lastTargetFormat: ConversionTargetFormat? = null
    var lastOptions: ConversionOptions? = null
    var resolvedFromUris: List<StorageItem> = emptyList()

    private val root =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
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
    ): MoveResult = MoveResult.Failure("not implemented")

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult =
      RenameResult.Failure("not implemented")

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult = CreateEntryResult.Failure("not implemented")

    override suspend fun readFileBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>> =
      Result.failure(UnsupportedOperationException())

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

    override suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun scanCategorySummary(includeSystemApps: Boolean): Result<Map<ManagementCategory, Int>> =
      Result.success(emptyMap())

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
      Result.success(emptyList())

    override suspend fun listInstalledApps(includeSystemApps: Boolean): Result<List<InstalledAppInfo>> =
      Result.success(emptyList())

    override suspend fun resolveItemsFromUris(uris: List<Uri>): List<StorageItem> = resolvedFromUris

    override suspend fun convertFiles(
      items: List<StorageItem>,
      targetFormat: ConversionTargetFormat,
      options: ConversionOptions,
      onProgress: (ConversionProgress) -> Unit,
    ): Result<ConversionBatchResult> {
      lastConvertedItems = items
      lastTargetFormat = targetFormat
      lastOptions = options
      onProgress(ConversionProgress(1, items.size, items.first().displayName, 100))
      val created =
        items.map { src ->
          val stem = src.displayName.substringBeforeLast('.')
          val outName = "${options.outputBaseName.ifBlank { stem }}.${targetFormat.extension}"
          StorageItem(
            path = "${src.parentPath}/$outName",
            parentPath = src.parentPath,
            displayName = outName,
            extension = targetFormat.extension,
            mimeType = targetFormat.mimeType,
            sizeBytes = 4096L,
            lastModifiedMillis = 1700000000000L,
            isDirectory = false,
          )
        }
      return Result.success(
        ConversionBatchResult(
          createdItems = created,
          destinationFolderLabel = "Pictures",
        ),
      )
    }
  }

  private fun item(name: String, mime: String, isDir: Boolean = false): StorageItem {
    val ext = if (isDir) null else name.substringAfterLast('.', "").ifBlank { null }
    return StorageItem(
      path = "/storage/emulated/0/Download/$name",
      parentPath = "/storage/emulated/0/Download",
      displayName = name,
      extension = ext,
      mimeType = mime,
      sizeBytes = if (isDir) null else 2048L,
      lastModifiedMillis = 1700000000000L,
      isDirectory = isDir,
    )
  }

  @Test
  fun capabilityAnalyzer_resolvesCategoriesTargetsAndDefaults() {
    val jpg = item("photo.jpg", "image/jpeg")
    val png = item("icon.png", "image/png")
    val pdf = item("doc.pdf", "application/pdf")
    val txt = item("notes.txt", "text/plain")
    val mp3 = item("song.mp3", "audio/mpeg")
    val mov = item("clip.mov", "video/quicktime")
    val zip = item("arch.zip", "application/zip")
    val dir = item("folder", "inode/directory", isDir = true)

    assertEquals(ConversionSourceCategory.IMAGE, ConversionCapabilityAnalyzer.detectSourceCategory(jpg))
    assertEquals(ConversionSourceCategory.PDF, ConversionCapabilityAnalyzer.detectSourceCategory(pdf))
    assertEquals(ConversionSourceCategory.TEXT, ConversionCapabilityAnalyzer.detectSourceCategory(txt))
    assertEquals(ConversionSourceCategory.AUDIO, ConversionCapabilityAnalyzer.detectSourceCategory(mp3))
    assertEquals(ConversionSourceCategory.VIDEO, ConversionCapabilityAnalyzer.detectSourceCategory(mov))
    assertNull(ConversionCapabilityAnalyzer.detectSourceCategory(zip))
    assertNull(ConversionCapabilityAnalyzer.detectSourceCategory(dir))

    assertTrue(ConversionCapabilityAnalyzer.isConvertible(jpg))
    assertFalse(ConversionCapabilityAnalyzer.isConvertible(zip))
    assertFalse(ConversionCapabilityAnalyzer.isConvertible(dir))

    // Same category multiple items allowed; mixed categories rejected
    assertTrue(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(jpg, png)).contains(ConversionTargetFormat.PDF))
    assertTrue(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(jpg, txt)).isEmpty())

    assertEquals(ConversionTargetFormat.PNG, ConversionCapabilityAnalyzer.defaultTargetFor(listOf(jpg)))
    assertEquals(ConversionTargetFormat.JPG, ConversionCapabilityAnalyzer.defaultTargetFor(listOf(png)))
    assertEquals(ConversionTargetFormat.PNG, ConversionCapabilityAnalyzer.defaultTargetFor(listOf(pdf)))
    assertEquals(ConversionTargetFormat.PDF, ConversionCapabilityAnalyzer.defaultTargetFor(listOf(txt)))
    assertEquals(ConversionTargetFormat.M4A, ConversionCapabilityAnalyzer.defaultTargetFor(listOf(mp3)))
    assertEquals(ConversionTargetFormat.MP4, ConversionCapabilityAnalyzer.defaultTargetFor(listOf(mov)))

    val jpeg = item("photo.jpeg", "image/jpeg")
    val m4a = item("audio.m4a", "audio/mp4")
    val mp4 = item("video.mp4", "video/mp4")
    assertFalse(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(jpg)).contains(ConversionTargetFormat.JPG))
    assertFalse(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(jpeg)).contains(ConversionTargetFormat.JPG))
    assertFalse(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(png)).contains(ConversionTargetFormat.PNG))
    assertFalse(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(txt)).contains(ConversionTargetFormat.TXT))
    assertEquals(
      listOf(
        ConversionTargetFormat.OPUS,
        ConversionTargetFormat.OGG,
        ConversionTargetFormat.FLAC,
        ConversionTargetFormat.WAV,
      ),
      ConversionCapabilityAnalyzer.availableTargetsFor(listOf(m4a)),
    )
    assertFalse(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(mp4)).contains(ConversionTargetFormat.MP4))
    assertTrue(
      ConversionCapabilityAnalyzer.availableTargetsFor(listOf(mp4)).containsAll(
        listOf(
          ConversionTargetFormat.M4A,
          ConversionTargetFormat.OPUS,
          ConversionTargetFormat.OGG,
          ConversionTargetFormat.FLAC,
          ConversionTargetFormat.WAV,
        ),
      ),
    )
    assertTrue(ConversionCapabilityAnalyzer.availableTargetsFor(listOf(jpg, png)).contains(ConversionTargetFormat.JPG))

    assertTrue(ConversionCapabilityAnalyzer.isSameExtension(jpg, ConversionTargetFormat.JPG))
    assertTrue(ConversionCapabilityAnalyzer.isSameExtension(jpeg, ConversionTargetFormat.JPG))
    assertFalse(ConversionCapabilityAnalyzer.isSameExtension(jpg, ConversionTargetFormat.PNG))
    assertTrue(ConversionCapabilityAnalyzer.anyItemHasSameExtension(listOf(png, jpg), ConversionTargetFormat.JPG))
  }

  @Test
  fun imageConverter_convertsFormatsResizesAndWritesBmpHeader() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val workDir = Files.createTempDirectory("locus_img_conv").toFile()
    try {
      val srcFile = File(workDir, "transparent.png")
      val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
      bmp.eraseColor(Color.argb(0, 0, 0, 0)) // transparent pixels
      bmp.setPixel(10, 10, Color.RED)
      FileOutputStream(srcFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
      bmp.recycle()

      val srcItem =
        StorageItem(
          path = srcFile.absolutePath,
          parentPath = workDir.absolutePath,
          displayName = srcFile.name,
          extension = "png",
          mimeType = "image/png",
          sizeBytes = srcFile.length(),
          lastModifiedMillis = srcFile.lastModified(),
          isDirectory = false,
        )

      // PNG -> JPG with white background + resize max 100px
      val jpgOut = File(workDir, "out_white.jpg")
      DocumentAndImageConverter.convertImageToImageFile(
        context = context,
        sourceItem = srcItem,
        targetFormat = ConversionTargetFormat.JPG,
        options = ConversionOptions(imageQuality = 90, imageMaxDimensionPx = 100, imageTransparentBgWhite = true),
        destFile = jpgOut,
      )
      assertTrue(jpgOut.exists() && jpgOut.length() > 0L)
      val decodedJpg = BitmapFactory.decodeFile(jpgOut.absolutePath)
      assertNotNull(decodedJpg)
      assertEquals(100, decodedJpg.width)
      assertEquals(50, decodedJpg.height)
      decodedJpg.recycle()

      // PNG -> BMP (24-bit BI_RGB header)
      val bmpOut = File(workDir, "out.bmp")
      DocumentAndImageConverter.convertImageToImageFile(
        context = context,
        sourceItem = srcItem,
        targetFormat = ConversionTargetFormat.BMP,
        options = ConversionOptions(imageTransparentBgWhite = false),
        destFile = bmpOut,
      )
      assertTrue(bmpOut.exists())
      val headerBytes = bmpOut.inputStream().use { it.readNBytes(54) }
      assertEquals('B'.code.toByte(), headerBytes[0])
      assertEquals('M'.code.toByte(), headerBytes[1])
      val headerBuf = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals(200, headerBuf.getInt(18))
      assertEquals(100, headerBuf.getInt(22))
      assertEquals(24.toShort(), headerBuf.getShort(28))

      // Verify pixel (x=10, y=10) from top-down image -> bottom-up BMP row (100 - 1 - 10 = 89)
      val rowStride = 200 * 3 // 600 is already 4-byte aligned
      val pixelOffset = 54 + 89 * rowStride + 10 * 3
      val allBmpBytes = bmpOut.readBytes()
      assertEquals(0.toByte(), allBmpBytes[pixelOffset]) // B
      assertEquals(0.toByte(), allBmpBytes[pixelOffset + 1]) // G
      assertEquals(0xFF.toByte(), allBmpBytes[pixelOffset + 2]) // R

      // PNG -> WEBP
      val webpOut = File(workDir, "out.webp")
      DocumentAndImageConverter.convertImageToImageFile(
        context = context,
        sourceItem = srcItem,
        targetFormat = ConversionTargetFormat.WEBP,
        options = ConversionOptions(imageQuality = 85),
        destFile = webpOut,
      )
      assertTrue(webpOut.exists() && webpOut.length() > 0L)

      // Merge 2 images -> PDF (Robolectric lacks native libpdfium so PdfDocument.startPage throws "document is closed!")
      val pdfOut = File(workDir, "merged.pdf")
      val pdfProgress = mutableListOf<Int>()
      val pdfResult =
        runCatching {
          DocumentAndImageConverter.convertImagesToPdfFile(
            context = context,
            sourceItems = listOf(srcItem, srcItem),
            options = ConversionOptions(),
            destFile = pdfOut,
            onProgress = { pdfProgress.add(it) },
          )
        }
      if (pdfResult.isSuccess) {
        assertTrue(pdfOut.exists())
        assertEquals(100, pdfProgress.lastOrNull())
      } else {
        val ex = pdfResult.exceptionOrNull()
        assertTrue(
          "Unexpected PDF failure: $ex",
          ex is IllegalStateException && ex.message?.contains("document is closed") == true,
        )
      }
    } finally {
      workDir.deleteRecursively()
    }
  }

  @Test
  fun textConverter_convertsEncodingFormatsAndPdf() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val workDir = Files.createTempDirectory("locus_txt_conv").toFile()
    try {
      val srcTxt = File(workDir, "sample.txt")
      val sampleContent = "こんにちは Locus\n2行目テスト"
      srcTxt.writeText(sampleContent, Charsets.UTF_8)
      val txtItem =
        StorageItem(
          path = srcTxt.absolutePath,
          parentPath = workDir.absolutePath,
          displayName = srcTxt.name,
          extension = "txt",
          mimeType = "text/plain",
          sizeBytes = srcTxt.length(),
          lastModifiedMillis = srcTxt.lastModified(),
          isDirectory = false,
        )

      // UTF-8 -> Shift_JIS (MS932)
      val sjisOut = File(workDir, "sample_sjis.txt")
      DocumentAndImageConverter.convertTextDocumentFile(
        context = context,
        sourceItem = txtItem,
        targetFormat = ConversionTargetFormat.TXT,
        options = ConversionOptions(textTargetCharset = TextTargetCharset.SHIFT_JIS),
        destFile = sjisOut,
      )
      val readBack = String(sjisOut.readBytes(), Charset.forName("MS932"))
      assertEquals(sampleContent, readBack)

      // TXT -> UTF-8 with BOM HTML
      val htmlOut = File(workDir, "sample.html")
      DocumentAndImageConverter.convertTextDocumentFile(
        context = context,
        sourceItem = txtItem,
        targetFormat = ConversionTargetFormat.HTML,
        options = ConversionOptions(textTargetCharset = TextTargetCharset.UTF_8_BOM),
        destFile = htmlOut,
      )
      val htmlBytes = htmlOut.readBytes()
      assertEquals(0xEF.toByte(), htmlBytes[0])
      assertEquals(0xBB.toByte(), htmlBytes[1])
      assertEquals(0xBF.toByte(), htmlBytes[2])
      assertTrue(String(htmlBytes, Charsets.UTF_8).contains("<html>"))

      // TSV -> CSV -> JSON
      val csvFromTsv =
        DocumentAndImageConverter.transformTextContent(
          text = "name\tnote\nalice\thello, world",
          sourceExt = "tsv",
          targetFormat = ConversionTargetFormat.CSV,
          targetCharset = TextTargetCharset.UTF_8,
        )
      assertEquals("name,note\nalice,\"hello, world\"", csvFromTsv)

      val jsonFromCsv =
        DocumentAndImageConverter.transformTextContent(
          text = csvFromTsv,
          sourceExt = "csv",
          targetFormat = ConversionTargetFormat.JSON,
          targetCharset = TextTargetCharset.UTF_8,
        )
      assertTrue(jsonFromCsv.contains("\"alice\""))
      assertTrue(jsonFromCsv.contains("hello, world"))

      val xmlFromTxt =
        DocumentAndImageConverter.transformTextContent(
          text = "alpha\nbeta",
          sourceExt = "txt",
          targetFormat = ConversionTargetFormat.XML,
          targetCharset = TextTargetCharset.UTF_8,
        )
      assertTrue(xmlFromTxt.contains("<document>") && xmlFromTxt.contains("<content>alpha"))

      // Text -> PDF (Robolectric lacks native libpdfium so PdfDocument.startPage throws "document is closed!")
      val pdfOut = File(workDir, "text.pdf")
      val textPdfProgress = mutableListOf<Int>()
      val textPdfResult =
        runCatching {
          DocumentAndImageConverter.convertTextDocumentFile(
            context = context,
            sourceItem = txtItem,
            targetFormat = ConversionTargetFormat.PDF,
            options = ConversionOptions(),
            destFile = pdfOut,
            onProgress = { textPdfProgress.add(it) },
          )
        }
      if (textPdfResult.isSuccess) {
        assertTrue(pdfOut.exists())
        assertEquals(100, textPdfProgress.lastOrNull())
      } else {
        val ex = textPdfResult.exceptionOrNull()
        assertTrue(
          "Unexpected text PDF failure: $ex",
          ex is IllegalStateException && ex.message?.contains("document is closed") == true,
        )
      }
    } finally {
      workDir.deleteRecursively()
    }
  }

  @Test
  fun mediaConverterEngine_writesValidWavHeaderAndHeadroomGuard() {
    val workDir = Files.createTempDirectory("locus_wav_test").toFile()
    try {
      val rawPcm = File(workDir, "pcm.raw")
      val pcmBytes = ByteArray(1024) { (it % 127).toByte() }
      rawPcm.writeBytes(pcmBytes)

      val wavOut = File(workDir, "out.wav")
      MediaConverterEngine.writeWavFromRawPcm(
        rawPcmFile = rawPcm,
        destWavFile = wavOut,
        sampleRate = 48000,
        channelCount = 2,
        bitsPerSample = 16,
      )
      val written = wavOut.readBytes()
      assertEquals(44 + pcmBytes.size, written.size)
      assertEquals("RIFF", String(written, 0, 4, Charsets.US_ASCII))
      assertEquals("WAVE", String(written, 8, 4, Charsets.US_ASCII))
      assertEquals("fmt ", String(written, 12, 4, Charsets.US_ASCII))
      assertEquals("data", String(written, 36, 4, Charsets.US_ASCII))
      val buf = ByteBuffer.wrap(written).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals(36 + 1024, buf.getInt(4))
      assertEquals(1.toShort(), buf.getShort(20)) // PCM
      assertEquals(2.toShort(), buf.getShort(22)) // channels
      assertEquals(48000, buf.getInt(24)) // sampleRate
      assertEquals(192000, buf.getInt(28)) // byteRate
      assertEquals(1024, buf.getInt(40)) // data size

      var threw = false
      try {
        MediaConverterEngine.checkStorageHeadroom(workDir, Long.MAX_VALUE / 4L)
      } catch (_: IOException) {
        threw = true
      }
      assertTrue(threw)
    } finally {
      workDir.deleteRecursively()
    }
  }

  @Test
  fun viewModel_executesConversionLogsActivityAndEmitsSnackbar() = runTest(testDispatcher) {
    val repo = StubConversionRepository()
    val activityRepo = InMemoryActivityRepository()
    val vm = LocusViewModel(repo, FakeSettingsRepository(), activityRepository = activityRepo)
    advanceUntilIdle()

    val photo = item("trip.jpg", "image/jpeg")
    val folder = item("DCIM", "inode/directory", isDir = true)
    vm.openConvertDialog(listOf(folder, photo))
    assertEquals(listOf(photo), vm.uiState.value.convertDialogTargets)

    val events = mutableListOf<LocusEvent>()
    val collectJob = launch { vm.events.collect { events.add(it) } }

    vm.startConversion(
      items = listOf(photo),
      targetFormat = ConversionTargetFormat.WEBP,
      options = ConversionOptions(imageQuality = 85, outputBaseName = "trip_small"),
      closeDialogOnSuccess = true,
    )
    advanceUntilIdle()

    assertFalse(vm.uiState.value.isConverting)
    assertNull(vm.uiState.value.convertDialogTargets)
    val result = vm.uiState.value.lastConversionResult
    assertNotNull(result)
    assertEquals(1, result!!.succeededCount)
    assertEquals("trip_small.webp", result.createdItems.first().displayName)
    assertEquals(ConversionTargetFormat.WEBP, repo.lastTargetFormat)

    val logs = activityRepo.activitiesFlow.first()
    assertTrue(logs.any { it.actionType == ActivityActionType.CONVERT_FILE && it.title == "trip_small.webp" })
    assertTrue(events.any { it is LocusEvent.ShowSnackbar && !it.isError })
    collectJob.cancel()
  }

  @Test
  fun convertDialog_rendersAudioTargetsAndWavNotice() {
    val mp3 = item("track.mp3", "audio/mpeg")
    var startedFormat: ConversionTargetFormat? = null
    composeRule.setContent {
      LocusTheme {
        ConvertFilesDialog(
          targets = listOf(mp3),
          isConverting = false,
          conversionProgress = null,
          onStartConversion = { fmt, _ -> startedFormat = fmt },
          onCancelConversion = {},
          onDismiss = {},
        )
      }
    }
    composeRule.onNodeWithTag("convert_dialog_root").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_target_opus").performScrollTo().performClick()
    composeRule.onNodeWithTag("convert_opus_notice").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_target_flac").performScrollTo().performClick()
    composeRule.onNodeWithTag("convert_flac_notice").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_target_wav").performScrollTo().performClick()
    composeRule.onNodeWithTag("convert_wav_notice").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_output_name_input").performScrollTo().performTextReplacement("track_pcm")
    composeRule.onNodeWithTag("convert_confirm_button").performScrollTo().performClick()
    assertEquals(ConversionTargetFormat.WAV, startedFormat)
  }

  @Test
  fun convertScreen_rendersWorkspaceAndLastResult() {
    val jpg = item("photo.jpg", "image/jpeg")
    val convertedResult =
      ConversionBatchResult(
        createdItems = listOf(item("photo.png", "image/png")),
        destinationFolderLabel = "Download / Locus Converted",
      )
    composeRule.setContent {
      LocusTheme {
        ConvertScreen(
          uiState =
            LocusUiState(
              convertWorkspaceTargets = listOf(jpg),
              lastConversionResult = convertedResult,
            ),
          onRemoveWorkspaceItem = {},
          onClearWorkspaceItems = {},
          onStartConversion = { _, _, _ -> },
          onCancelConversion = {},
          onOpenOutputFile = {},
          onOpenOutputLocation = {},
        )
      }
    }
    composeRule.onNodeWithTag("convert_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_selected_card").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_workspace_start_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_last_result_card").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun fileListRow_showsConvertActionForConvertibleImage() {
    val jpg = item("photo.jpg", "image/jpeg")
    composeRule.setContent {
      LocusTheme {
        FileListRow(
          item = jpg,
          showExtension = true,
          isSelectionMode = false,
          isSelected = false,
          isContextMenuExpanded = true,
          onClick = {},
          onLongClick = {},
          onMoreClick = {},
          onDismissContextMenu = {},
          onActionCopy = {},
          onActionRename = {},
          onActionMove = {},
          onActionMoveToTrash = {},
          onActionOpenWith = {},
          onActionViewDetails = {},
          onActionShare = {},
          onActionConvert = {},
          showDivider = false,
        )
      }
    }
    composeRule.onNodeWithTag("context_convert_photo.jpg").assertIsDisplayed()
  }

  @Test
  fun fileListRow_hidesConvertActionForZipArchive() {
    val zip = item("archive.zip", "application/zip")
    composeRule.setContent {
      LocusTheme {
        FileListRow(
          item = zip,
          showExtension = true,
          isSelectionMode = false,
          isSelected = false,
          isContextMenuExpanded = true,
          onClick = {},
          onLongClick = {},
          onMoreClick = {},
          onDismissContextMenu = {},
          onActionCopy = {},
          onActionRename = {},
          onActionMove = {},
          onActionMoveToTrash = {},
          onActionOpenWith = {},
          onActionViewDetails = {},
          onActionShare = {},
          onActionConvert = {},
          showDivider = false,
        )
      }
    }
    composeRule.onNodeWithTag("context_convert_archive.zip").assertDoesNotExist()
  }

  @Test
  fun convertDialog_rendersAudioPreviewWithPlayAndSeekbar() {
    val mp3 = item("track.mp3", "audio/mpeg")
    composeRule.setContent {
      LocusTheme {
        ConvertFilesDialog(
          targets = listOf(mp3),
          isConverting = false,
          conversionProgress = null,
          onStartConversion = { _, _ -> },
          onCancelConversion = {},
          onDismiss = {},
        )
      }
    }
    composeRule.onNodeWithTag("convert_preview_card").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_audio_preview").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_audio_play_button").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_audio_seekbar").assertIsDisplayed()
  }

  @Test
  fun convertDialog_rendersVideoPreviewWithSeekbar() {
    val mp4 = item("movie.mp4", "video/mp4")
    composeRule.setContent {
      LocusTheme {
        ConvertFilesDialog(
          targets = listOf(mp4),
          isConverting = false,
          conversionProgress = null,
          onStartConversion = { _, _ -> },
          onCancelConversion = {},
          onDismiss = {},
        )
      }
    }
    composeRule.onNodeWithTag("convert_preview_card").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_video_preview").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_video_play_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_video_seekbar").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_video_mute_button").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun convertScreen_rendersMultiImagePreviewAndSwitcher() {
    val jpg1 = item("photo1.jpg", "image/jpeg")
    val jpg2 = item("photo2.jpg", "image/jpeg")
    composeRule.setContent {
      LocusTheme {
        ConvertScreen(
          uiState = LocusUiState(convertWorkspaceTargets = listOf(jpg1, jpg2)),
          onRemoveWorkspaceItem = {},
          onClearWorkspaceItems = {},
          onStartConversion = { _, _, _ -> },
          onCancelConversion = {},
          onOpenOutputFile = {},
          onOpenOutputLocation = {},
        )
      }
    }
    composeRule.onNodeWithTag("convert_preview_card").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_image_preview").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_preview_next").performScrollTo().assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("convert_preview_prev").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun coordinator_rejectsUniformSameExtensionAndProtectsMixedBatchOriginal() = runTest(testDispatcher) {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val workDir = Files.createTempDirectory("locus_same_ext_conv").toFile()
    try {
      val srcTxt = File(workDir, "sample.txt")
      val originalText = "元ファイルの内容"
      srcTxt.writeText(originalText, Charsets.UTF_8)
      val txtItem =
        StorageItem(
          path = srcTxt.absolutePath,
          parentPath = workDir.absolutePath,
          displayName = srcTxt.name,
          extension = "txt",
          mimeType = "text/plain",
          sizeBytes = srcTxt.length(),
          lastModifiedMillis = srcTxt.lastModified(),
          isDirectory = false,
        )

      val srcMd = File(workDir, "notes.md")
      srcMd.writeText("# Hello", Charsets.UTF_8)
      val mdItem =
        StorageItem(
          path = srcMd.absolutePath,
          parentPath = workDir.absolutePath,
          displayName = srcMd.name,
          extension = "md",
          mimeType = "text/markdown",
          sizeBytes = srcMd.length(),
          lastModifiedMillis = srcMd.lastModified(),
          isDirectory = false,
        )

      // Single txt -> TXT is excluded from valid targets
      var rejected = false
      try {
        FileConversionCoordinator.convertFiles(
          context = context,
          safHelper = SafStorageHelper(context),
          hasAllFilesAccess = true,
          listSafDirectoryNames = { emptySet() },
          items = listOf(txtItem),
          targetFormat = ConversionTargetFormat.TXT,
          options = ConversionOptions(),
          onProgress = {},
        )
      } catch (_: IllegalArgumentException) {
        rejected = true
      }
      assertTrue(rejected)

      // Mixed batch (txt + md -> TXT) still converts md -> notes.txt and preserves sample.txt via sample_converted.txt
      val result =
        FileConversionCoordinator.convertFiles(
          context = context,
          safHelper = SafStorageHelper(context),
          hasAllFilesAccess = true,
          listSafDirectoryNames = { emptySet() },
          items = listOf(txtItem, mdItem),
          targetFormat = ConversionTargetFormat.TXT,
          options = ConversionOptions(textTargetCharset = TextTargetCharset.UTF_8_BOM),
          onProgress = {},
        )

      assertEquals(2, result.succeededCount)
      assertTrue(File(workDir, "sample_converted.txt").exists())
      assertTrue(File(workDir, "notes.txt").exists())
      assertEquals(originalText, srcTxt.readText(Charsets.UTF_8))
    } finally {
      workDir.deleteRecursively()
    }
  }

  @Test
  fun convertDialog_hidesSameExtensionButtonAndButtonSubtitles() {
    val jpg = item("photo.jpg", "image/jpeg")
    composeRule.setContent {
      LocusTheme {
        ConvertFilesDialog(
          targets = listOf(jpg),
          isConverting = false,
          conversionProgress = null,
          onStartConversion = { _, _ -> },
          onCancelConversion = {},
          onDismiss = {},
        )
      }
    }

    // Extension buttons should NOT show short subtitles like "汎用・軽量" or "可逆・透過"
    composeRule.onNodeWithText("汎用・軽量").assertDoesNotExist()
    composeRule.onNodeWithText("可逆・透過").assertDoesNotExist()

    // Same-extension button (JPG) should not be shown for photo.jpg, while PNG/WebP/BMP/PDF remain
    composeRule.onNodeWithTag("convert_target_jpg").assertDoesNotExist()
    composeRule.onNodeWithTag("convert_target_png").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("convert_target_webp").performScrollTo().assertIsDisplayed()
  }
}
