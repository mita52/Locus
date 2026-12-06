package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.ExifInterface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdjustSubTool
import com.example.data.AdjustmentsState
import com.example.data.AllFilesRepository
import com.example.data.CropAspectRatio
import com.example.data.CropTransformState
import com.example.data.EditorStroke
import com.example.data.EditorTextAnnotation
import com.example.data.FreeCornerHandle
import com.example.data.ImageEditorDocumentState
import com.example.data.ImageEditorRenderer
import com.example.data.NormalizedPoint
import com.example.data.NormalizedRect
import com.example.data.QuadCorners
import com.example.data.StorageItem
import com.example.data.StrokeKind
import com.example.ui.editor.ImageEditorScreen
import java.io.File
import java.io.FileOutputStream
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImageEditorComprehensiveTest {

  @get:Rule val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var tempDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    tempDir = createTempDirectory("locus_editor_test").toFile()
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  private fun createSolidImageFile(
    name: String,
    width: Int,
    height: Int,
    format: Bitmap.CompressFormat,
    color: Int = Color.rgb(37, 99, 235),
  ): File {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    Canvas(bmp).drawColor(color)
    val file = File(tempDir, name)
    FileOutputStream(file).use { out ->
      bmp.compress(format, 95, out)
    }
    bmp.recycle()
    return file
  }

  private fun toStorageItem(file: File, mime: String): StorageItem {
    return StorageItem(
      path = file.absolutePath,
      parentPath = file.parentFile!!.absolutePath,
      displayName = file.name,
      extension = file.extension.ifBlank { null },
      mimeType = mime,
      sizeBytes = file.length(),
      lastModifiedMillis = file.lastModified(),
      isDirectory = false,
    )
  }

  @Test
  fun `renderer loads preview and export bitmaps for jpg png webp and file uri`() {
    val jpg = toStorageItem(createSolidImageFile("photo.jpg", 800, 600, Bitmap.CompressFormat.JPEG), "image/jpeg")
    val png = toStorageItem(createSolidImageFile("graphic.png", 400, 300, Bitmap.CompressFormat.PNG), "image/png")
    @Suppress("DEPRECATION")
    val webp = toStorageItem(createSolidImageFile("pic.webp", 320, 240, Bitmap.CompressFormat.WEBP), "image/webp")
    val fileUriItem = jpg.copy(path = "file://${jpg.path}")

    listOf(jpg to (800 to 600), png to (400 to 300), webp to (320 to 240), fileUriItem to (800 to 600))
      .forEach { (item, expectedDims) ->
        val preview = ImageEditorRenderer.loadPreviewBitmap(context, item)
        assertNotNull("Preview failed to load for ${item.path}", preview)
        assertEquals(expectedDims.first, preview!!.width)
        assertEquals(expectedDims.second, preview.height)

        val export = ImageEditorRenderer.loadExportBitmap(context, item)
        assertNotNull("Export failed to load for ${item.path}", export)
        assertEquals(expectedDims.first, export!!.width)
      }
  }

  @Test
  fun `renderer respects exif rotation and downscales large images safely`() {
    val file = createSolidImageFile("portrait_exif.jpg", 2000, 1000, Bitmap.CompressFormat.JPEG)
    val exif = ExifInterface(file.absolutePath)
    exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
    exif.saveAttributes()

    val item = toStorageItem(file, "image/jpeg")
    val preview = ImageEditorRenderer.loadPreviewBitmap(context, item)
    assertNotNull(preview)
    assertTrue(preview!!.width <= 1600 && preview.height <= 1600)
    // After 90-degree EXIF rotation, height should exceed width
    assertTrue("Expected portrait dimensions after EXIF 90deg, got ${preview.width}x${preview.height}", preview.height > preview.width)
  }

  @Test
  fun `renderer returns null cleanly on missing or corrupt image`() {
    val missing = StorageItem(
      path = File(tempDir, "does_not_exist.jpg").absolutePath,
      parentPath = tempDir.absolutePath,
      displayName = "does_not_exist.jpg",
      extension = "jpg",
      mimeType = "image/jpeg",
      sizeBytes = 0L,
      lastModifiedMillis = 1L,
      isDirectory = false,
    )
    assertNull(ImageEditorRenderer.loadPreviewBitmap(context, missing))

    val emptyFile = File(tempDir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
    val empty = toStorageItem(emptyFile, "image/jpeg")
    assertNull(ImageEditorRenderer.loadPreviewBitmap(context, empty))
  }

  @Test
  fun `renderer exports transformed cropped mosaic pen eraser and text annotations`() {
    val file = createSolidImageFile("source.png", 600, 400, Bitmap.CompressFormat.PNG)
    val item = toStorageItem(file, "image/png")

    val doc =
      ImageEditorDocumentState(
        crop =
          CropTransformState(
            rotationQuarterTurns = 1,
            flipHorizontal = true,
            straightenDegrees = 10f,
            horizontalPerspective = 30f,
            verticalPerspective = -20f,
            distortion = 15f,
            aspectRatio = CropAspectRatio.SQUARE_1_1,
            cropRect = NormalizedRect(0.1f, 0.2f, 0.9f, 0.7f),
            freeCorners = QuadCorners.DEFAULT.updateCorner(FreeCornerHandle.TOP_LEFT, 0.05f, 0.05f),
          ),
        strokes =
          listOf(
            EditorStroke(
              id = 1L,
              kind = StrokeKind.PEN,
              points = listOf(NormalizedPoint(0.2f, 0.3f), NormalizedPoint(0.8f, 0.6f)),
              colorArgb = Color.RED,
              strokeWidthRatio = 0.03f,
            ),
            EditorStroke(
              id = 2L,
              kind = StrokeKind.ERASER,
              points = listOf(NormalizedPoint(0.4f, 0.4f), NormalizedPoint(0.5f, 0.5f)),
              colorArgb = Color.TRANSPARENT,
              strokeWidthRatio = 0.02f,
            ),
            EditorStroke(
              id = 3L,
              kind = StrokeKind.MOSAIC,
              points = listOf(NormalizedPoint(0.3f, 0.5f), NormalizedPoint(0.7f, 0.5f)),
              colorArgb = Color.WHITE,
              strokeWidthRatio = 0.04f,
              mosaicBlockCount = 24,
            ),
          ),
        texts =
          listOf(
            EditorTextAnnotation(
              id = 4L,
              text = "テストラベル",
              center = NormalizedPoint(0.5f, 0.5f),
              colorArgb = Color.WHITE,
              hasBackground = true,
              fontScale = 1.2f,
            ),
          ),
      )

    val bytes = ImageEditorRenderer.exportEditedImageBytes(context, item, doc)
    assertNotNull(bytes)
    assertTrue(bytes!!.isNotEmpty())

    val exported = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    assertNotNull(exported)
    // Stage after 90deg turn is 400x600; cropRect width=0.8*400=320, height=0.5*600=300
    assertEquals(320, exported!!.width)
    assertEquals(300, exported.height)
  }

  @Test
  fun `repository saves new edited image copy with unique name and supports overwrite`() = runBlocking {
    val file = createSolidImageFile("holiday.jpg", 200, 150, Bitmap.CompressFormat.JPEG)
    val item = toStorageItem(file, "image/jpeg")
    val repo = AllFilesRepository(context)

    val editedBytes1 = byteArrayOf(1, 2, 3, 4, 5)
    val copy1 = repo.saveNewImageCopy(item, "holiday_edited.jpg", editedBytes1).getOrThrow()
    assertEquals("holiday_edited.jpg", copy1.displayName)
    assertTrue(File(copy1.path).exists())
    assertEquals(5L, File(copy1.path).length())

    val copy2 = repo.saveNewImageCopy(item, "holiday_edited.jpg", byteArrayOf(9, 8)).getOrThrow()
    assertEquals("holiday_edited (1).jpg", copy2.displayName)
    assertEquals(2L, File(copy2.path).length())

    repo.writeFileBytes(item, byteArrayOf(7, 7, 7)).getOrThrow()
    assertEquals(3L, File(item.path).length())
  }

  @Test
  fun `image editor screen loads image performs crop markup undo redo text and save`() {
    val file = createSolidImageFile("compose_test.jpg", 640, 480, Bitmap.CompressFormat.JPEG)
    val item = toStorageItem(file, "image/jpeg")
    var savedCopyName: String? = null
    var savedCopyByteCount = 0
    var closedCount = 0

    composeRule.setContent {
      MaterialTheme {
        ImageEditorScreen(
          item = item,
          onClose = { closedCount++ },
          onSaveAsCopy = { _, name, bytes ->
            savedCopyName = name
            savedCopyByteCount = bytes.size
            true
          },
          onSaveOverwrite = { _, _ -> true },
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("image_editor_canvas").fetchSemanticsNodes().isNotEmpty()
    }

    assertTrue(
      composeRule
        .onAllNodesWithText(context.getString(R.string.editor_load_failed))
        .fetchSemanticsNodes()
        .isEmpty(),
    )

    composeRule.onNodeWithTag("editor_save_button").assertIsEnabled()
    composeRule.onNodeWithTag("editor_undo_button").assertIsNotEnabled()
    composeRule.onNodeWithTag("editor_redo_button").assertIsNotEnabled()

    // Rotate 90 & Flip Horizontal -> Undo/Redo
    composeRule.onNodeWithTag("editor_rotate_90_button").performClick()
    composeRule.onNodeWithTag("editor_undo_button").assertIsEnabled()

    composeRule.onNodeWithTag("editor_flip_horizontal_button").performClick()
    composeRule.onNodeWithTag("editor_undo_button").performClick()
    composeRule.onNodeWithTag("editor_redo_button").assertIsEnabled()
    composeRule.onNodeWithTag("editor_redo_button").performClick()

    // Switch across all crop sub-tools & select aspect ratio chip
    composeRule.onNodeWithTag("aspect_chip_square_1_1").performClick()
    composeRule.onNodeWithTag("crop_tool_rotate").performClick()
    composeRule.onNodeWithTag("editor_ruler_slider").assertIsDisplayed()
    composeRule.onNodeWithTag("crop_tool_horizontal").performClick()
    composeRule.onNodeWithTag("crop_tool_vertical").performClick()
    composeRule.onNodeWithTag("crop_tool_distortion").performClick()
    composeRule.onNodeWithTag("crop_tool_free_edit").performClick()

    // Switch to Markup mode & switch across Pen / Eraser / Mosaic / Text
    composeRule.onNodeWithTag("editor_mode_markup").performClick()
    composeRule.onNodeWithTag("markup_tool_eraser").performClick()
    composeRule.onNodeWithTag("markup_tool_mosaic").performClick()
    composeRule.onNodeWithTag("markup_tool_text").performClick()

    // Add text annotation via dialog
    composeRule.onNodeWithTag("editor_add_text_button").performClick()
    composeRule.onNodeWithTag("editor_text_input_field").performTextInput("思い出")
    composeRule.onNodeWithTag("editor_text_confirm_button").performClick()

    // Close button prompts discard confirmation when unsaved changes exist
    composeRule.onNodeWithTag("editor_close_button").performClick()
    composeRule.onNodeWithTag("editor_confirm_discard_button").assertIsDisplayed()
    composeRule.onNodeWithText(context.getString(R.string.editor_continue_editing)).performClick()

    // Save as copy exports real bytes and invokes callback
    composeRule.onNodeWithTag("editor_save_button").performClick()
    composeRule.onNodeWithTag("editor_save_copy_option").performClick()

    composeRule.waitUntil(timeoutMillis = 5_000) {
      savedCopyName != null
    }
    assertEquals("compose_test_edited.jpg", savedCopyName)
    assertTrue(savedCopyByteCount > 0)
    assertEquals(0, closedCount)
  }

  @Test
  fun `image editor screen shows error and retry when image cannot be decoded`() {
    val missingItem =
      StorageItem(
        path = File(tempDir, "missing.jpg").absolutePath,
        parentPath = tempDir.absolutePath,
        displayName = "missing.jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        sizeBytes = 0L,
        lastModifiedMillis = 1L,
        isDirectory = false,
      )
    var closed = false

    composeRule.setContent {
      MaterialTheme {
        ImageEditorScreen(
          item = missingItem,
          onClose = { closed = true },
          onSaveAsCopy = { _, _, _ -> false },
          onSaveOverwrite = { _, _ -> false },
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("editor_retry_load_button").fetchSemanticsNodes().isNotEmpty()
    }

    composeRule.onNodeWithText(context.getString(R.string.editor_load_failed)).assertIsDisplayed()
    composeRule.onNodeWithTag("editor_save_button").assertIsNotEnabled()

    // Closing with no changes exits immediately without discard dialog
    composeRule.onNodeWithTag("editor_close_button").performClick()
    assertTrue(closed)
    assertFalse(
      composeRule
        .onAllNodesWithTag("editor_confirm_discard_button")
        .fetchSemanticsNodes()
        .isNotEmpty(),
    )
  }

  @Test
  fun `renderer applies all photo adjustments accurately and exports adjusted image`() {
    val defaultAdj = AdjustmentsState()
    assertFalse(defaultAdj.hasChanges)

    val updated = defaultAdj.withValue(AdjustSubTool.EXPOSURE, 40f).withValue(AdjustSubTool.GRAIN, 25f)
    assertTrue(updated.hasChanges)
    assertEquals(40f, updated.valueFor(AdjustSubTool.EXPOSURE), 0.01f)
    assertEquals(25f, updated.valueFor(AdjustSubTool.GRAIN), 0.01f)

    // Mid-tone colored source bitmap
    val src = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.rgb(80, 120, 180))
    }

    // Positive exposure brightens pixels without mutating source
    val exposed = ImageEditorRenderer.applyAdjustments(src, AdjustmentsState(exposure = 80f))
    val origCenter = src.getPixel(60, 60)
    val expCenter = exposed.getPixel(60, 60)
    assertEquals(Color.rgb(80, 120, 180), origCenter)
    assertTrue(Color.red(expCenter) > Color.red(origCenter))
    assertTrue(Color.green(expCenter) > Color.green(origCenter))
    exposed.recycle()

    // Desaturation (-100) makes R == G == B
    val gray = ImageEditorRenderer.applyAdjustments(src, AdjustmentsState(saturation = -100f))
    val gp = gray.getPixel(60, 60)
    assertEquals(Color.red(gp), Color.green(gp))
    assertEquals(Color.green(gp), Color.blue(gp))
    gray.recycle()

    // Warmth (+) boosts red over blue
    val warm = ImageEditorRenderer.applyAdjustments(src, AdjustmentsState(warmth = 90f))
    val wp = warm.getPixel(60, 60)
    assertTrue(Color.red(wp) - Color.blue(wp) > Color.red(origCenter) - Color.blue(origCenter))
    warm.recycle()

    // Vignette darkens corners compared to center
    val vig = ImageEditorRenderer.applyAdjustments(src, AdjustmentsState(vignette = 100f))
    assertTrue(Color.blue(vig.getPixel(2, 2)) < Color.blue(vig.getPixel(60, 60)))
    vig.recycle()

    // Fade lifts pure black pixels above zero
    val black = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.BLACK)
    }
    val faded = ImageEditorRenderer.applyAdjustments(black, AdjustmentsState(fade = 80f))
    assertTrue(Color.red(faded.getPixel(20, 20)) > 15)
    faded.recycle()
    black.recycle()

    // Dispersion + sharpness + grain + full adjustment export pipeline
    val striped = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
    val stripePixels = IntArray(120 * 120) { idx ->
      val x = idx % 120
      if (x in 30 until 90) Color.WHITE else Color.BLACK
    }
    striped.setPixels(stripePixels, 0, 120, 0, 0, 120, 120)
    val edgeFile = File(tempDir, "edge_adjust.png")
    FileOutputStream(edgeFile).use { out -> striped.compress(Bitmap.CompressFormat.PNG, 100, out) }
    striped.recycle()
    src.recycle()

    val item = toStorageItem(edgeFile, "image/png")
    val doc =
      ImageEditorDocumentState(
        adjustments =
          AdjustmentsState(
            exposure = 15f,
            brightness = 10f,
            contrast = 20f,
            saturation = 10f,
            vibrance = 30f,
            warmth = 15f,
            tint = -10f,
            highlights = -25f,
            shadows = 25f,
            fade = 12f,
            sharpness = 60f,
            vignette = 35f,
            dispersion = 70f,
            grain = 40f,
          ),
      )
    val exportedBytes = ImageEditorRenderer.exportEditedImageBytes(context, item, doc)
    assertNotNull(exportedBytes)
    assertTrue(exportedBytes!!.isNotEmpty())
    val decodedExport = BitmapFactory.decodeByteArray(exportedBytes, 0, exportedBytes.size)
    assertNotNull(decodedExport)
    assertEquals(120, decodedExport!!.width)
    assertEquals(120, decodedExport.height)
    decodedExport.recycle()
  }

  @Test
  fun `image editor screen adjust tab switches tools drags ruler supports undo and reset`() {
    val file = createSolidImageFile("adjust_ui.jpg", 400, 300, Bitmap.CompressFormat.JPEG)
    val item = toStorageItem(file, "image/jpeg")

    composeRule.setContent {
      MaterialTheme {
        ImageEditorScreen(
          item = item,
          onClose = {},
          onSaveAsCopy = { _, _, _ -> true },
          onSaveOverwrite = { _, _ -> true },
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("image_editor_canvas").fetchSemanticsNodes().isNotEmpty()
    }

    // Open "調整" tab
    composeRule.onNodeWithTag("editor_mode_adjust").performClick()
    composeRule.onNodeWithTag("editor_ruler_slider").assertIsDisplayed()
    composeRule.onNodeWithTag("editor_adjust_active_value").assertIsDisplayed()

    // Scroll & select every adjustment sub-tool card
    AdjustSubTool.entries.forEach { tool ->
      composeRule.onNodeWithTag("adjust_tool_${tool.name.lowercase()}").performScrollTo().performClick()
    }

    // Select Exposure and drag ruler left to increase value
    composeRule.onNodeWithTag("adjust_tool_exposure").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_ruler_slider").performTouchInput {
      swipeLeft()
    }
    composeRule.waitForIdle()

    // Undo and Reset buttons should now be enabled/displayed
    composeRule.onNodeWithTag("editor_undo_button").assertIsEnabled()
    composeRule.onNodeWithTag("editor_reset_adjust_button").assertIsDisplayed()

    // Undo restores exposure back to 0 and disables undo
    composeRule.onNodeWithTag("editor_undo_button").performClick()
    composeRule.onNodeWithTag("editor_undo_button").assertIsNotEnabled()
    composeRule.onNodeWithTag("editor_redo_button").assertIsEnabled()

    // Redo restores the adjustment, then Reset clears it
    composeRule.onNodeWithTag("editor_redo_button").performClick()
    composeRule.onNodeWithTag("editor_reset_adjust_button").performClick()
    composeRule.waitForIdle()
    assertTrue(
      composeRule
        .onAllNodesWithTag("editor_reset_adjust_button")
        .fetchSemanticsNodes()
        .isEmpty(),
    )
  }
}
