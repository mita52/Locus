package com.example.data

import androidx.annotation.StringRes
import com.example.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class EditorPrimaryMode {
  CROP,
  ADJUST,
  MARKUP,
}

enum class AdjustSubTool(
  @StringRes val labelRes: Int,
  val minValue: Float,
  val maxValue: Float,
  val stepPerTick: Float,
) {
  EXPOSURE(R.string.editor_adjust_exposure, -100f, 100f, 2f),
  BRIGHTNESS(R.string.editor_adjust_brightness, -100f, 100f, 2f),
  CONTRAST(R.string.editor_adjust_contrast, -100f, 100f, 2f),
  SATURATION(R.string.editor_adjust_saturation, -100f, 100f, 2f),
  VIBRANCE(R.string.editor_adjust_vibrance, -100f, 100f, 2f),
  WARMTH(R.string.editor_adjust_warmth, -100f, 100f, 2f),
  TINT(R.string.editor_adjust_tint, -100f, 100f, 2f),
  HIGHLIGHTS(R.string.editor_adjust_highlights, -100f, 100f, 2f),
  SHADOWS(R.string.editor_adjust_shadows, -100f, 100f, 2f),
  FADE(R.string.editor_adjust_fade, 0f, 100f, 2f),
  SHARPNESS(R.string.editor_adjust_sharpness, 0f, 100f, 2f),
  VIGNETTE(R.string.editor_adjust_vignette, 0f, 100f, 2f),
  DISPERSION(R.string.editor_adjust_dispersion, 0f, 100f, 2f),
  GRAIN(R.string.editor_adjust_grain, 0f, 100f, 2f),
}

enum class CropSubTool(@StringRes val labelRes: Int) {
  ASPECT_RATIO(R.string.editor_crop_aspect),
  ROTATE(R.string.editor_crop_rotate),
  HORIZONTAL(R.string.editor_crop_horizontal),
  VERTICAL(R.string.editor_crop_vertical),
  DISTORTION(R.string.editor_crop_distortion),
  FREE_EDIT(R.string.editor_crop_free),
}

enum class MarkupSubTool(@StringRes val labelRes: Int) {
  PEN(R.string.editor_markup_pen),
  ERASER(R.string.editor_markup_eraser),
  MOSAIC(R.string.editor_markup_mosaic),
  TEXT(R.string.editor_markup_text),
}

enum class CropAspectRatio(
  val ratio: Float?,
  @StringRes val labelRes: Int,
) {
  FREE(null, R.string.editor_aspect_free),
  ORIGINAL(-1f, R.string.editor_aspect_original),
  SQUARE_1_1(1f, R.string.editor_aspect_square),
  RATIO_3_4(3f / 4f, R.string.editor_aspect_3_4),
  RATIO_4_3(4f / 3f, R.string.editor_aspect_4_3),
  RATIO_9_16(9f / 16f, R.string.editor_aspect_9_16),
  RATIO_16_9(16f / 9f, R.string.editor_aspect_16_9),
}

enum class CropDragHandle {
  NONE,
  TOP_LEFT,
  TOP_RIGHT,
  BOTTOM_RIGHT,
  BOTTOM_LEFT,
  LEFT,
  TOP,
  RIGHT,
  BOTTOM,
  MOVE,
}

enum class FreeCornerHandle {
  TOP_LEFT,
  TOP_RIGHT,
  BOTTOM_RIGHT,
  BOTTOM_LEFT,
}

data class NormalizedPoint(
  val x: Float,
  val y: Float,
)

data class NormalizedRect(
  val left: Float = 0f,
  val top: Float = 0f,
  val right: Float = 1f,
  val bottom: Float = 1f,
) {
  val width: Float
    get() = (right - left).coerceAtLeast(0.01f)

  val height: Float
    get() = (bottom - top).coerceAtLeast(0.01f)

  val isFull: Boolean
    get() =
      abs(left) < 0.002f &&
        abs(top) < 0.002f &&
        abs(right - 1f) < 0.002f &&
        abs(bottom - 1f) < 0.002f

  companion object {
    val FULL = NormalizedRect(0f, 0f, 1f, 1f)
  }
}

data class QuadCorners(
  val topLeft: NormalizedPoint = NormalizedPoint(0f, 0f),
  val topRight: NormalizedPoint = NormalizedPoint(1f, 0f),
  val bottomRight: NormalizedPoint = NormalizedPoint(1f, 1f),
  val bottomLeft: NormalizedPoint = NormalizedPoint(0f, 1f),
) {
  val isDefault: Boolean
    get() =
      abs(topLeft.x) < 0.002f &&
        abs(topLeft.y) < 0.002f &&
        abs(topRight.x - 1f) < 0.002f &&
        abs(topRight.y) < 0.002f &&
        abs(bottomRight.x - 1f) < 0.002f &&
        abs(bottomRight.y - 1f) < 0.002f &&
        abs(bottomLeft.x) < 0.002f &&
        abs(bottomLeft.y - 1f) < 0.002f

  fun updateCorner(handle: FreeCornerHandle, dx: Float, dy: Float): QuadCorners {
    val minGap = 0.22f
    return when (handle) {
      FreeCornerHandle.TOP_LEFT -> {
        val maxX = min(topRight.x, bottomRight.x) - minGap
        val maxY = min(bottomLeft.y, bottomRight.y) - minGap
        copy(
          topLeft =
            NormalizedPoint(
              x = (topLeft.x + dx).coerceIn(-0.15f, maxX.coerceAtLeast(-0.1f)),
              y = (topLeft.y + dy).coerceIn(-0.15f, maxY.coerceAtLeast(-0.1f)),
            ),
        )
      }
      FreeCornerHandle.TOP_RIGHT -> {
        val minX = max(topLeft.x, bottomLeft.x) + minGap
        val maxY = min(bottomRight.y, bottomLeft.y) - minGap
        copy(
          topRight =
            NormalizedPoint(
              x = (topRight.x + dx).coerceIn(minX.coerceAtMost(1.1f), 1.15f),
              y = (topRight.y + dy).coerceIn(-0.15f, maxY.coerceAtLeast(-0.1f)),
            ),
        )
      }
      FreeCornerHandle.BOTTOM_RIGHT -> {
        val minX = max(bottomLeft.x, topLeft.x) + minGap
        val minY = max(topRight.y, topLeft.y) + minGap
        copy(
          bottomRight =
            NormalizedPoint(
              x = (bottomRight.x + dx).coerceIn(minX.coerceAtMost(1.1f), 1.15f),
              y = (bottomRight.y + dy).coerceIn(minY.coerceAtMost(1.1f), 1.15f),
            ),
        )
      }
      FreeCornerHandle.BOTTOM_LEFT -> {
        val maxX = min(bottomRight.x, topRight.x) - minGap
        val minY = max(topLeft.y, topRight.y) + minGap
        copy(
          bottomLeft =
            NormalizedPoint(
              x = (bottomLeft.x + dx).coerceIn(-0.15f, maxX.coerceAtLeast(-0.1f)),
              y = (bottomLeft.y + dy).coerceIn(minY.coerceAtMost(1.1f), 1.15f),
            ),
        )
      }
    }
  }

  companion object {
    val DEFAULT = QuadCorners()
  }
}

data class CropTransformState(
  val rotationQuarterTurns: Int = 0,
  val flipHorizontal: Boolean = false,
  val straightenDegrees: Float = 0f,
  val horizontalPerspective: Float = 0f,
  val verticalPerspective: Float = 0f,
  val distortion: Float = 0f,
  val aspectRatio: CropAspectRatio = CropAspectRatio.FREE,
  val cropRect: NormalizedRect = NormalizedRect.FULL,
  val freeCorners: QuadCorners = QuadCorners.DEFAULT,
) {
  val hasChanges: Boolean
    get() =
      (rotationQuarterTurns % 4) != 0 ||
        flipHorizontal ||
        abs(straightenDegrees) >= 0.1f ||
        abs(horizontalPerspective) >= 0.5f ||
        abs(verticalPerspective) >= 0.5f ||
        abs(distortion) >= 0.5f ||
        !cropRect.isFull ||
        !freeCorners.isDefault
}

enum class StrokeKind {
  PEN,
  ERASER,
  MOSAIC,
}

data class EditorStroke(
  val id: Long,
  val kind: StrokeKind,
  val points: List<NormalizedPoint>,
  val colorArgb: Int,
  val strokeWidthRatio: Float,
  val mosaicBlockCount: Int = 28,
)

data class EditorTextAnnotation(
  val id: Long,
  val text: String,
  val center: NormalizedPoint,
  val colorArgb: Int,
  val hasBackground: Boolean = true,
  val fontScale: Float = 1f,
  val rotationDegrees: Float = 0f,
)

data class AdjustmentsState(
  val exposure: Float = 0f,
  val brightness: Float = 0f,
  val contrast: Float = 0f,
  val saturation: Float = 0f,
  val vibrance: Float = 0f,
  val warmth: Float = 0f,
  val tint: Float = 0f,
  val highlights: Float = 0f,
  val shadows: Float = 0f,
  val fade: Float = 0f,
  val sharpness: Float = 0f,
  val vignette: Float = 0f,
  val dispersion: Float = 0f,
  val grain: Float = 0f,
) {
  val hasChanges: Boolean
    get() = AdjustSubTool.entries.any { abs(valueFor(it)) >= 0.5f }

  fun valueFor(tool: AdjustSubTool): Float =
    when (tool) {
      AdjustSubTool.EXPOSURE -> exposure
      AdjustSubTool.BRIGHTNESS -> brightness
      AdjustSubTool.CONTRAST -> contrast
      AdjustSubTool.SATURATION -> saturation
      AdjustSubTool.VIBRANCE -> vibrance
      AdjustSubTool.WARMTH -> warmth
      AdjustSubTool.TINT -> tint
      AdjustSubTool.HIGHLIGHTS -> highlights
      AdjustSubTool.SHADOWS -> shadows
      AdjustSubTool.FADE -> fade
      AdjustSubTool.SHARPNESS -> sharpness
      AdjustSubTool.VIGNETTE -> vignette
      AdjustSubTool.DISPERSION -> dispersion
      AdjustSubTool.GRAIN -> grain
    }

  fun withValue(tool: AdjustSubTool, rawValue: Float): AdjustmentsState {
    val clamped = rawValue.coerceIn(tool.minValue, tool.maxValue)
    return when (tool) {
      AdjustSubTool.EXPOSURE -> copy(exposure = clamped)
      AdjustSubTool.BRIGHTNESS -> copy(brightness = clamped)
      AdjustSubTool.CONTRAST -> copy(contrast = clamped)
      AdjustSubTool.SATURATION -> copy(saturation = clamped)
      AdjustSubTool.VIBRANCE -> copy(vibrance = clamped)
      AdjustSubTool.WARMTH -> copy(warmth = clamped)
      AdjustSubTool.TINT -> copy(tint = clamped)
      AdjustSubTool.HIGHLIGHTS -> copy(highlights = clamped)
      AdjustSubTool.SHADOWS -> copy(shadows = clamped)
      AdjustSubTool.FADE -> copy(fade = clamped)
      AdjustSubTool.SHARPNESS -> copy(sharpness = clamped)
      AdjustSubTool.VIGNETTE -> copy(vignette = clamped)
      AdjustSubTool.DISPERSION -> copy(dispersion = clamped)
      AdjustSubTool.GRAIN -> copy(grain = clamped)
    }
  }
}

data class ImageEditorDocumentState(
  val crop: CropTransformState = CropTransformState(),
  val adjustments: AdjustmentsState = AdjustmentsState(),
  val strokes: List<EditorStroke> = emptyList(),
  val texts: List<EditorTextAnnotation> = emptyList(),
) {
  val hasChanges: Boolean
    get() = crop.hasChanges || adjustments.hasChanges || strokes.isNotEmpty() || texts.isNotEmpty()
}

data class EditorHistoryState(
  val current: ImageEditorDocumentState = ImageEditorDocumentState(),
  val undoStack: List<ImageEditorDocumentState> = emptyList(),
  val redoStack: List<ImageEditorDocumentState> = emptyList(),
) {
  val canUndo: Boolean
    get() = undoStack.isNotEmpty()

  val canRedo: Boolean
    get() = redoStack.isNotEmpty()

  fun commit(next: ImageEditorDocumentState): EditorHistoryState {
    if (next == current) return this
    return EditorHistoryState(
      current = next,
      undoStack = (undoStack + current).takeLast(MAX_HISTORY_STEPS),
      redoStack = emptyList(),
    )
  }

  fun pushPreviousSnapshot(
    previous: ImageEditorDocumentState,
    latest: ImageEditorDocumentState,
  ): EditorHistoryState {
    if (previous == latest) return this
    return EditorHistoryState(
      current = latest,
      undoStack = (undoStack + previous).takeLast(MAX_HISTORY_STEPS),
      redoStack = emptyList(),
    )
  }

  fun undo(): EditorHistoryState {
    if (undoStack.isEmpty()) return this
    val previous = undoStack.last()
    return EditorHistoryState(
      current = previous,
      undoStack = undoStack.dropLast(1),
      redoStack = (redoStack + current).takeLast(MAX_HISTORY_STEPS),
    )
  }

  fun redo(): EditorHistoryState {
    if (redoStack.isEmpty()) return this
    val next = redoStack.last()
    return EditorHistoryState(
      current = next,
      undoStack = (undoStack + current).takeLast(MAX_HISTORY_STEPS),
      redoStack = redoStack.dropLast(1),
    )
  }

  companion object {
    const val MAX_HISTORY_STEPS = 40
  }
}

object ImageEditorPalette {
  val INK_COLORS =
    listOf(
      0xFFE53935.toInt(), // Red
      0xFFFB8C00.toInt(), // Orange
      0xFFFDD835.toInt(), // Yellow
      0xFF43A047.toInt(), // Green
      0xFF00ACC1.toInt(), // Cyan
      0xFF1E88E5.toInt(), // Blue
      0xFF8E24AA.toInt(), // Purple
      0xFFD81B60.toInt(), // Pink
      0xFFFFFFFF.toInt(), // White
      0xFF1C1B1F.toInt(), // Ink Black
    )

  val MOSAIC_DENSITY_OPTIONS =
    listOf(
      R.string.editor_mosaic_density_fine to 42,
      R.string.editor_mosaic_density_medium to 28,
      R.string.editor_mosaic_density_coarse to 16,
    )
}

object CropGeometryUtils {

  private const val MIN_CROP_SPAN = 0.12f

  fun resolveTargetOutputAspect(
    aspectRatio: CropAspectRatio,
    stageAspect: Float,
  ): Float? {
    return when (aspectRatio) {
      CropAspectRatio.FREE -> null
      CropAspectRatio.ORIGINAL -> stageAspect.coerceAtLeast(0.1f)
      else -> aspectRatio.ratio
    }
  }

  fun computeCenteredCropRect(
    targetVisualAspect: Float?,
    stageAspect: Float,
  ): NormalizedRect {
    if (targetVisualAspect == null || stageAspect <= 0f) {
      return NormalizedRect.FULL
    }
    val normalizedRatio = targetVisualAspect / stageAspect
    return if (normalizedRatio >= 1f) {
      val width = 1f
      val height = (1f / normalizedRatio).coerceIn(MIN_CROP_SPAN, 1f)
      val top = (1f - height) / 2f
      NormalizedRect(0f, top, width, top + height)
    } else {
      val height = 1f
      val width = normalizedRatio.coerceIn(MIN_CROP_SPAN, 1f)
      val left = (1f - width) / 2f
      NormalizedRect(left, 0f, left + width, height)
    }
  }

  fun panCropRect(current: NormalizedRect, dx: Float, dy: Float): NormalizedRect {
    val w = current.width
    val h = current.height
    val nextLeft = (current.left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
    val nextTop = (current.top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
    return NormalizedRect(
      left = nextLeft,
      top = nextTop,
      right = (nextLeft + w).coerceAtMost(1f),
      bottom = (nextTop + h).coerceAtMost(1f),
    )
  }

  fun resizeCropRect(
    current: NormalizedRect,
    handle: CropDragHandle,
    dx: Float,
    dy: Float,
    targetVisualAspect: Float?,
    stageAspect: Float,
  ): NormalizedRect {
    if (handle == CropDragHandle.NONE) return current
    if (handle == CropDragHandle.MOVE) return panCropRect(current, dx, dy)

    val normRatio =
      if (targetVisualAspect != null && stageAspect > 0f) {
        (targetVisualAspect / stageAspect).coerceIn(0.1f, 10f)
      } else {
        null
      }

    if (normRatio == null) {
      var l = current.left
      var t = current.top
      var r = current.right
      var b = current.bottom
      when (handle) {
        CropDragHandle.LEFT -> l = (l + dx).coerceIn(0f, r - MIN_CROP_SPAN)
        CropDragHandle.RIGHT -> r = (r + dx).coerceIn(l + MIN_CROP_SPAN, 1f)
        CropDragHandle.TOP -> t = (t + dy).coerceIn(0f, b - MIN_CROP_SPAN)
        CropDragHandle.BOTTOM -> b = (b + dy).coerceIn(t + MIN_CROP_SPAN, 1f)
        CropDragHandle.TOP_LEFT -> {
          l = (l + dx).coerceIn(0f, r - MIN_CROP_SPAN)
          t = (t + dy).coerceIn(0f, b - MIN_CROP_SPAN)
        }
        CropDragHandle.TOP_RIGHT -> {
          r = (r + dx).coerceIn(l + MIN_CROP_SPAN, 1f)
          t = (t + dy).coerceIn(0f, b - MIN_CROP_SPAN)
        }
        CropDragHandle.BOTTOM_RIGHT -> {
          r = (r + dx).coerceIn(l + MIN_CROP_SPAN, 1f)
          b = (b + dy).coerceIn(t + MIN_CROP_SPAN, 1f)
        }
        CropDragHandle.BOTTOM_LEFT -> {
          l = (l + dx).coerceIn(0f, r - MIN_CROP_SPAN)
          b = (b + dy).coerceIn(t + MIN_CROP_SPAN, 1f)
        }
        else -> Unit
      }
      return NormalizedRect(l, t, r, b)
    }

    val minW = max(MIN_CROP_SPAN, MIN_CROP_SPAN * normRatio).coerceAtMost(1f)
    val minH = (minW / normRatio).coerceAtLeast(0.05f)

    return when (handle) {
      CropDragHandle.TOP_LEFT -> {
        val ax = current.right
        val ay = current.bottom
        val maxW = min(ax, ay * normRatio)
        val rawW = (ax - (current.left + dx)).coerceIn(minW, maxW)
        val rawH = (ay - (current.top + dy)).coerceIn(minH, ax / normRatio)
        val w = max(rawW, rawH * normRatio).coerceIn(minW, maxW)
        val h = w / normRatio
        NormalizedRect(ax - w, ay - h, ax, ay)
      }
      CropDragHandle.TOP_RIGHT -> {
        val ax = current.left
        val ay = current.bottom
        val maxW = min(1f - ax, ay * normRatio)
        val rawW = ((current.right + dx) - ax).coerceIn(minW, maxW)
        val rawH = (ay - (current.top + dy)).coerceIn(minH, (1f - ax) / normRatio)
        val w = max(rawW, rawH * normRatio).coerceIn(minW, maxW)
        val h = w / normRatio
        NormalizedRect(ax, ay - h, ax + w, ay)
      }
      CropDragHandle.BOTTOM_RIGHT -> {
        val ax = current.left
        val ay = current.top
        val maxW = min(1f - ax, (1f - ay) * normRatio)
        val rawW = ((current.right + dx) - ax).coerceIn(minW, maxW)
        val rawH = ((current.bottom + dy) - ay).coerceIn(minH, (1f - ax) / normRatio)
        val w = max(rawW, rawH * normRatio).coerceIn(minW, maxW)
        val h = w / normRatio
        NormalizedRect(ax, ay, ax + w, ay + h)
      }
      CropDragHandle.BOTTOM_LEFT -> {
        val ax = current.right
        val ay = current.top
        val maxW = min(ax, (1f - ay) * normRatio)
        val rawW = (ax - (current.left + dx)).coerceIn(minW, maxW)
        val rawH = ((current.bottom + dy) - ay).coerceIn(minH, ax / normRatio)
        val w = max(rawW, rawH * normRatio).coerceIn(minW, maxW)
        val h = w / normRatio
        NormalizedRect(ax - w, ay, ax, ay + h)
      }
      CropDragHandle.LEFT -> {
        val ax = current.right
        val centerY = (current.top + current.bottom) / 2f
        val maxHByCenter = 2f * min(centerY, 1f - centerY)
        val maxW = min(ax, maxHByCenter * normRatio)
        val w = (ax - (current.left + dx)).coerceIn(minW, maxW)
        val h = w / normRatio
        NormalizedRect(ax - w, centerY - h / 2f, ax, centerY + h / 2f)
      }
      CropDragHandle.RIGHT -> {
        val ax = current.left
        val centerY = (current.top + current.bottom) / 2f
        val maxHByCenter = 2f * min(centerY, 1f - centerY)
        val maxW = min(1f - ax, maxHByCenter * normRatio)
        val w = ((current.right + dx) - ax).coerceIn(minW, maxW)
        val h = w / normRatio
        NormalizedRect(ax, centerY - h / 2f, ax + w, centerY + h / 2f)
      }
      CropDragHandle.TOP -> {
        val ay = current.bottom
        val centerX = (current.left + current.right) / 2f
        val maxWByCenter = 2f * min(centerX, 1f - centerX)
        val maxH = min(ay, maxWByCenter / normRatio)
        val h = (ay - (current.top + dy)).coerceIn(minH, maxH)
        val w = h * normRatio
        NormalizedRect(centerX - w / 2f, ay - h, centerX + w / 2f, ay)
      }
      CropDragHandle.BOTTOM -> {
        val ay = current.top
        val centerX = (current.left + current.right) / 2f
        val maxWByCenter = 2f * min(centerX, 1f - centerX)
        val maxH = min(1f - ay, maxWByCenter / normRatio)
        val h = ((current.bottom + dy) - ay).coerceIn(minH, maxH)
        val w = h * normRatio
        NormalizedRect(centerX - w / 2f, ay, centerX + w / 2f, ay + h)
      }
      else -> current
    }
  }

  fun buildEditedCopyFileName(originalName: String): String {
    val (stem, ext) = FileFormatUtils.splitStemAndExtension(originalName, isDirectory = false)
    val cleanExt =
      when (ext.lowercase(Locale.ROOT)) {
        "png", "webp", "jpg", "jpeg" -> ext.lowercase(Locale.ROOT)
        else -> "jpg"
      }
    return "${stem}_edited.$cleanExt"
  }
}
