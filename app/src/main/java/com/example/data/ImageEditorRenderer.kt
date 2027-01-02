package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.core.graphics.ColorUtils
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object ImageEditorRenderer {

  private const val PREVIEW_MAX_DIMENSION = 1600
  private const val EXPORT_MAX_DIMENSION = 3600
  private const val MAX_FALLBACK_IMAGE_BYTES = 24 * 1024 * 1024

  fun loadPreviewBitmap(context: Context, item: StorageItem): Bitmap? {
    return decodeOrientedBitmap(context, item, PREVIEW_MAX_DIMENSION)
  }

  fun loadExportBitmap(context: Context, item: StorageItem): Bitmap? {
    return decodeOrientedBitmap(context, item, EXPORT_MAX_DIMENSION)
  }

  private fun isContentUri(item: StorageItem): Boolean {
    return item.isSaf || item.path.startsWith("content://", ignoreCase = true)
  }

  private fun resolveLocalReadableFile(item: StorageItem): File? {
    val targetPath = item.path
    val localPath =
      if (targetPath.startsWith("file://", ignoreCase = true)) {
        runCatching { Uri.parse(targetPath).path }.getOrNull()
      } else {
        targetPath
      } ?: return null
    val file = File(localPath)
    return if (file.exists() && file.canRead()) file else null
  }

  private fun openItemStream(context: Context, item: StorageItem): InputStream? {
    return if (isContentUri(item)) {
      runCatching { context.contentResolver.openInputStream(Uri.parse(item.path)) }.getOrNull()
    } else {
      val file = resolveLocalReadableFile(item) ?: return null
      runCatching { FileInputStream(file) }.getOrNull()
    }
  }

  private fun decodeOrientedBitmap(
    context: Context,
    item: StorageItem,
    maxDimension: Int,
  ): Bitmap? {
    // 1. Prefer ImageDecoder on Android 9+ (supports HEIC/HEIF/AVIF/WebP/PNG/JPEG + auto EXIF orientation)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val imageDecoderResult = decodeWithImageDecoder(context, item, maxDimension)
      if (imageDecoderResult != null) {
        return imageDecoderResult
      }
    }

    // 2. Fallback to BitmapFactory (API < 28, Robolectric, or streams rejected by ImageDecoder)
    return decodeWithBitmapFactory(context, item, maxDimension)
  }

  private fun decodeWithImageDecoder(
    context: Context,
    item: StorageItem,
    maxDimension: Int,
  ): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    val decoded =
      runCatching {
        val source =
          if (isContentUri(item)) {
            ImageDecoder.createSource(context.contentResolver, Uri.parse(item.path))
          } else {
            val file = resolveLocalReadableFile(item) ?: return null
            ImageDecoder.createSource(file)
          }
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          val srcW = info.size.width.coerceAtLeast(1)
          val srcH = info.size.height.coerceAtLeast(1)
          val longest = max(srcW, srcH)
          if (longest > maxDimension) {
            val ratio = maxDimension.toFloat() / longest.toFloat()
            decoder.setTargetSize(
              (srcW * ratio).roundToInt().coerceAtLeast(1),
              (srcH * ratio).roundToInt().coerceAtLeast(1),
            )
          }
        }
      }.getOrNull() ?: return null

    return ensureSoftwareArgbBitmap(decoded, maxDimension)
  }

  private fun decodeWithBitmapFactory(
    context: Context,
    item: StorageItem,
    maxDimension: Int,
  ): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (isContentUri(item)) {
      val uri = Uri.parse(item.path)
      val fdBoundsOk =
        runCatching {
          context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, bounds)
            true
          } ?: false
        }.getOrDefault(false)
      if (!fdBoundsOk || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        openItemStream(context, item)?.use { stream ->
          BitmapFactory.decodeStream(stream, null, bounds)
        }
      }
    } else {
      val file = resolveLocalReadableFile(item) ?: return null
      if (file.length() <= 0L) return null
      BitmapFactory.decodeFile(file.absolutePath, bounds)
    }

    val rawBitmap: Bitmap? =
      if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        var sampleSize = 1
        while (
          (bounds.outWidth / sampleSize) > maxDimension ||
          (bounds.outHeight / sampleSize) > maxDimension
        ) {
          sampleSize *= 2
        }

        val decodeOpts =
          BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
          }
        decodeBitmapWithOpts(context, item, decodeOpts)
      } else {
        // Last-resort full byte decode for non-seekable virtual streams
        val fallbackOpts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        openItemStream(context, item)?.use { stream ->
          readStreamUpTo(stream, MAX_FALLBACK_IMAGE_BYTES)?.takeIf { it.isNotEmpty() }?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, fallbackOpts)
          }
        }
      }

    if (rawBitmap == null) return null

    val exifOrientation = readExifOrientation(context, item)
    val exifMatrix = orientationToMatrix(exifOrientation)
    val oriented =
      if (exifMatrix.isIdentity) {
        rawBitmap
      } else {
        val rotated =
          Bitmap.createBitmap(
            rawBitmap,
            0,
            0,
            rawBitmap.width,
            rawBitmap.height,
            exifMatrix,
            true,
          )
        if (rotated !== rawBitmap) {
          rawBitmap.recycle()
        }
        rotated
      }

    return ensureSoftwareArgbBitmap(oriented, maxDimension)
  }

  private fun decodeBitmapWithOpts(
    context: Context,
    item: StorageItem,
    decodeOpts: BitmapFactory.Options,
  ): Bitmap? {
    if (isContentUri(item)) {
      val uri = Uri.parse(item.path)
      val viaFd =
        runCatching {
          context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, decodeOpts)
          }
        }.getOrNull()
      if (viaFd != null) return viaFd

      val viaStream =
        openItemStream(context, item)?.use { stream ->
          BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
      if (viaStream != null) return viaStream

      return openItemStream(context, item)?.use { stream ->
        readStreamUpTo(stream, MAX_FALLBACK_IMAGE_BYTES)?.let { bytes ->
          BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }
      }
    } else {
      val file = resolveLocalReadableFile(item) ?: return null
      val viaFile = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
      if (viaFile != null) return viaFile

      return openItemStream(context, item)?.use { stream ->
        readStreamUpTo(stream, MAX_FALLBACK_IMAGE_BYTES)?.let { bytes ->
          BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }
      }
    }
  }

  private fun readStreamUpTo(stream: InputStream, maxBytes: Int): ByteArray? {
    return runCatching {
      val out = ByteArrayOutputStream()
      val buffer = ByteArray(16 * 1024)
      var total = 0
      while (true) {
        val read = stream.read(buffer)
        if (read <= 0) break
        total += read
        if (total > maxBytes) return@runCatching null
        out.write(buffer, 0, read)
      }
      out.toByteArray()
    }.getOrNull()
  }

  private fun readExifOrientation(context: Context, item: StorageItem): Int {
    return runCatching {
      if (isContentUri(item)) {
        openItemStream(context, item)?.use { stream ->
          ExifInterface(stream).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
          )
        } ?: ExifInterface.ORIENTATION_NORMAL
      } else {
        val file = resolveLocalReadableFile(item) ?: return ExifInterface.ORIENTATION_NORMAL
        ExifInterface(file.absolutePath).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
      }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
  }

  private fun ensureSoftwareArgbBitmap(bitmap: Bitmap, maxDimension: Int): Bitmap {
    val longest = max(bitmap.width, bitmap.height)
    val sized =
      if (longest > maxDimension) {
        val ratio = maxDimension.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled !== bitmap) {
          bitmap.recycle()
        }
        scaled
      } else {
        bitmap
      }

    return if (sized.config != Bitmap.Config.ARGB_8888) {
      val argb = sized.copy(Bitmap.Config.ARGB_8888, false)
      if (argb != null) {
        sized.recycle()
        argb
      } else {
        sized
      }
    } else {
      sized
    }
  }

  private fun orientationToMatrix(orientation: Int): Matrix {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
        matrix.postRotate(180f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
    }
    return matrix
  }

  fun computeStageSize(
    sourceWidth: Int,
    sourceHeight: Int,
    rotationQuarterTurns: Int,
  ): Pair<Int, Int> {
    val swap = ((rotationQuarterTurns % 4) + 4) % 4 in setOf(1, 3)
    return if (swap) {
      sourceHeight.coerceAtLeast(1) to sourceWidth.coerceAtLeast(1)
    } else {
      sourceWidth.coerceAtLeast(1) to sourceHeight.coerceAtLeast(1)
    }
  }

  fun buildStageTransformMatrix(
    sourceWidth: Float,
    sourceHeight: Float,
    crop: CropTransformState,
    stageWidth: Float,
    stageHeight: Float,
  ): Matrix {
    val matrix = Matrix()
    matrix.postTranslate(-sourceWidth / 2f, -sourceHeight / 2f)

    if (crop.flipHorizontal) {
      matrix.postScale(-1f, 1f)
    }

    val quarterDeg = (crop.rotationQuarterTurns % 4) * 90f
    matrix.postRotate(quarterDeg + crop.straightenDegrees)

    val (baseW, baseH) =
      computeStageSize(
        sourceWidth.roundToInt(),
        sourceHeight.roundToInt(),
        crop.rotationQuarterTurns,
      )
    val fitScale = min(stageWidth / baseW.toFloat(), stageHeight / baseH.toFloat())
    if (abs(fitScale - 1f) > 0.0001f) {
      matrix.postScale(fitScale, fitScale)
    }

    if (abs(crop.horizontalPerspective) >= 0.1f || abs(crop.verticalPerspective) >= 0.1f) {
      val camera = Camera()
      // Scale Z camera distance proportionally to stage size so preview and full export match
      val distanceUnits = -max(stageWidth, stageHeight) * 2.4f / 72f
      camera.setLocation(0f, 0f, distanceUnits.coerceAtMost(-8f))
      camera.save()
      camera.rotateY(crop.horizontalPerspective * 0.32f)
      camera.rotateX(-crop.verticalPerspective * 0.32f)
      val camMatrix = Matrix()
      camera.getMatrix(camMatrix)
      camera.restore()
      matrix.postConcat(camMatrix)
    }

    matrix.postTranslate(stageWidth / 2f, stageHeight / 2f)

    // Apply Distortion slider & Free-Edit 4-corner perspective warp via setPolyToPoly
    if (abs(crop.distortion) >= 0.5f || !crop.freeCorners.isDefault) {
      val distFrac = (crop.distortion / 100f) * 0.22f
      val topInset = if (distFrac > 0f) distFrac * stageWidth else 0f
      val bottomInset = if (distFrac < 0f) (-distFrac) * stageWidth else 0f
      val verticalPinch = abs(distFrac) * 0.25f * stageHeight

      val corners = crop.freeCorners
      val srcPoly =
        floatArrayOf(
          0f, 0f,
          stageWidth, 0f,
          stageWidth, stageHeight,
          0f, stageHeight,
        )
      val dstPoly =
        floatArrayOf(
          corners.topLeft.x * stageWidth + topInset,
          corners.topLeft.y * stageHeight + (if (distFrac > 0f) verticalPinch else 0f),
          corners.topRight.x * stageWidth - topInset,
          corners.topRight.y * stageHeight + (if (distFrac > 0f) verticalPinch else 0f),
          corners.bottomRight.x * stageWidth - bottomInset,
          corners.bottomRight.y * stageHeight - (if (distFrac < 0f) verticalPinch else 0f),
          corners.bottomLeft.x * stageWidth + bottomInset,
          corners.bottomLeft.y * stageHeight - (if (distFrac < 0f) verticalPinch else 0f),
        )
      val polyMatrix = Matrix()
      if (polyMatrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)) {
        matrix.postConcat(polyMatrix)
      }
    }

    return matrix
  }

  fun renderTransformedStageBitmap(
    source: Bitmap,
    crop: CropTransformState,
    targetWidth: Int,
    targetHeight: Int,
  ): Bitmap {
    val safeW = targetWidth.coerceAtLeast(1)
    val safeH = targetHeight.coerceAtLeast(1)
    val output = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    val matrix =
      buildStageTransformMatrix(
        sourceWidth = source.width.toFloat(),
        sourceHeight = source.height.toFloat(),
        crop = crop,
        stageWidth = safeW.toFloat(),
        stageHeight = safeH.toFloat(),
      )
    canvas.drawBitmap(source, matrix, paint)
    return output
  }

  fun createMosaicBitmap(
    stageBitmap: Bitmap,
    blockCount: Int = 28,
  ): Bitmap {
    val blocks = blockCount.coerceIn(8, 80)
    val minDim = min(stageBitmap.width, stageBitmap.height).coerceAtLeast(1)
    val blockSize = (minDim / blocks).coerceAtLeast(4)
    val smallW = (stageBitmap.width / blockSize).coerceAtLeast(1)
    val smallH = (stageBitmap.height / blockSize).coerceAtLeast(1)
    val tiny = Bitmap.createScaledBitmap(stageBitmap, smallW, smallH, true)
    val pixelated = Bitmap.createScaledBitmap(tiny, stageBitmap.width, stageBitmap.height, false)
    if (tiny !== pixelated) {
      tiny.recycle()
    }
    return pixelated
  }

  fun drawMarkupStrokesOnCanvas(
    canvas: Canvas,
    strokes: List<EditorStroke>,
    stageToCanvasX: (Float) -> Float,
    stageToCanvasY: (Float) -> Float,
    strokeScalePx: Float,
    mosaicBitmap: Bitmap?,
    mosaicShaderMatrix: Matrix?,
    layerBounds: RectF,
  ) {
    if (strokes.isEmpty()) return

    val layerCount = canvas.saveLayer(layerBounds, null)
    try {
      val path = Path()
      val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          style = Paint.Style.STROKE
          strokeCap = Paint.Cap.ROUND
          strokeJoin = Paint.Join.ROUND
        }

      for (stroke in strokes) {
        if (stroke.points.isEmpty()) continue
        path.reset()
        val first = stroke.points.first()
        val firstX = stageToCanvasX(first.x)
        val firstY = stageToCanvasY(first.y)
        path.moveTo(firstX, firstY)
        if (stroke.points.size == 1) {
          path.lineTo(firstX + 0.1f, firstY + 0.1f)
        } else {
          for (i in 1 until stroke.points.size) {
            val prev = stroke.points[i - 1]
            val curr = stroke.points[i]
            val px = stageToCanvasX(prev.x)
            val py = stageToCanvasY(prev.y)
            val cx = stageToCanvasX(curr.x)
            val cy = stageToCanvasY(curr.y)
            if (i == stroke.points.lastIndex) {
              path.lineTo(cx, cy)
            } else {
              path.quadTo(px, py, (px + cx) / 2f, (py + cy) / 2f)
            }
          }
        }

        paint.strokeWidth = (stroke.strokeWidthRatio * strokeScalePx).coerceAtLeast(2f)
        paint.xfermode = null
        paint.shader = null

        when (stroke.kind) {
          StrokeKind.PEN -> {
            paint.color = stroke.colorArgb
          }
          StrokeKind.ERASER -> {
            paint.color = android.graphics.Color.TRANSPARENT
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
          }
          StrokeKind.MOSAIC -> {
            if (mosaicBitmap != null && mosaicShaderMatrix != null) {
              val shader =
                BitmapShader(
                  mosaicBitmap,
                  Shader.TileMode.CLAMP,
                  Shader.TileMode.CLAMP,
                ).apply { setLocalMatrix(mosaicShaderMatrix) }
              paint.color = android.graphics.Color.WHITE
              paint.shader = shader
            } else {
              paint.color = 0x88888888.toInt()
            }
          }
        }
        canvas.drawPath(path, paint)
      }
    } finally {
      canvas.restoreToCount(layerCount)
    }
  }

  fun drawTextAnnotationsOnCanvas(
    canvas: Canvas,
    texts: List<EditorTextAnnotation>,
    stageToCanvasX: (Float) -> Float,
    stageToCanvasY: (Float) -> Float,
    baseTextSizePx: Float,
    selectedTextId: Long?,
  ) {
    if (texts.isEmpty()) return

    val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
      }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val shadowPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0x99FFFFFF.toInt()
      }

    for (annotation in texts) {
      if (annotation.text.isBlank()) continue
      val cx = stageToCanvasX(annotation.center.x)
      val cy = stageToCanvasY(annotation.center.y)
      val textSize = (baseTextSizePx * annotation.fontScale).coerceIn(14f, baseTextSizePx * 3.5f)
      textPaint.textSize = textSize
      textPaint.color = annotation.colorArgb

      val lines = annotation.text.split("\n")
      val lineHeight = textSize * 1.24f
      val maxLineWidth = lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f
      val totalHeight = lineHeight * lines.size
      val padX = textSize * 0.55f
      val padY = textSize * 0.35f
      val boxRect =
        RectF(
          -maxLineWidth / 2f - padX,
          -totalHeight / 2f - padY,
          maxLineWidth / 2f + padX,
          totalHeight / 2f + padY,
        )

      canvas.save()
      canvas.translate(cx, cy)
      canvas.rotate(annotation.rotationDegrees)

      if (annotation.hasBackground) {
        val isDarkText =
          ColorUtils.calculateLuminance(annotation.colorArgb) < 0.45
        bgPaint.color = if (isDarkText) 0xE6FFFFFF.toInt() else 0xCC111318.toInt()
        val radius = textSize * 0.4f
        canvas.drawRoundRect(boxRect, radius, radius, bgPaint)
      }

      val fm = textPaint.fontMetrics
      val firstBaselineOffset =
        -totalHeight / 2f - fm.ascent + (lineHeight - (fm.descent - fm.ascent)) / 2f
      lines.forEachIndexed { index, line ->
        val baselineY = firstBaselineOffset + index * lineHeight
        if (!annotation.hasBackground) {
          textPaint.setShadowLayer(
            textSize * 0.14f,
            0f,
            textSize * 0.05f,
            if (ColorUtils.calculateLuminance(annotation.colorArgb) < 0.4) {
              0xAAFFFFFF.toInt()
            } else {
              0xAA000000.toInt()
            },
          )
        } else {
          textPaint.clearShadowLayer()
        }
        canvas.drawText(line, 0f, baselineY, textPaint)
      }

      if (selectedTextId == annotation.id) {
        shadowPaint.color = 0xFF1E88E5.toInt()
        shadowPaint.strokeWidth = 4f
        val selRect =
          RectF(
            boxRect.left - 6f,
            boxRect.top - 6f,
            boxRect.right + 6f,
            boxRect.bottom + 6f,
          )
        canvas.drawRoundRect(selRect, textSize * 0.45f, textSize * 0.45f, shadowPaint)
      }

      canvas.restore()
    }
  }

  fun createAdjustmentPreviewProxy(
    source: Bitmap,
    maxDimension: Int = 960,
  ): Bitmap {
    val longest = max(source.width, source.height)
    if (longest <= maxDimension) return source
    val ratio = maxDimension.toFloat() / longest.toFloat()
    val targetW = (source.width * ratio).roundToInt().coerceAtLeast(1)
    val targetH = (source.height * ratio).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, targetW, targetH, true)
  }

  fun applyAdjustments(
    source: Bitmap,
    adjustments: AdjustmentsState,
    mutateInPlace: Boolean = false,
  ): Bitmap {
    if (!adjustments.hasChanges) return source

    val target =
      if (mutateInPlace && source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
        source
      } else {
        source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
      }

    val w = target.width.coerceAtLeast(1)
    val h = target.height.coerceAtLeast(1)
    val total = w * h
    val pixels = IntArray(total)
    target.getPixels(pixels, 0, w, 0, 0, w, h)

    // 1. Optical chromatic dispersion (radial RGB channel separation)
    if (adjustments.dispersion >= 0.5f && w > 1 && h > 1) {
      val srcCopy = pixels.clone()
      val dispScale = (adjustments.dispersion / 100f) * max(w, h) * 0.022f
      val halfW = (w * 0.5f).coerceAtLeast(1f)
      val halfH = (h * 0.5f).coerceAtLeast(1f)
      var idx = 0
      for (y in 0 until h) {
        val dy = (y - halfH) / halfH
        val ry = (y - dy * dispScale).roundToInt().coerceIn(0, h - 1) * w
        val by = (y + dy * dispScale).roundToInt().coerceIn(0, h - 1) * w
        for (x in 0 until w) {
          val dx = (x - halfW) / halfW
          val rx = (x - dx * dispScale).roundToInt().coerceIn(0, w - 1)
          val bx = (x + dx * dispScale).roundToInt().coerceIn(0, w - 1)
          val centerPx = srcCopy[idx]
          val redPx = srcCopy[ry + rx]
          val bluePx = srcCopy[by + bx]
          pixels[idx] =
            (centerPx and 0xFF000000.toInt()) or
              (redPx and 0x00FF0000) or
              (centerPx and 0x0000FF00) or
              (bluePx and 0x000000FF)
          idx++
        }
      }
    }

    // 2. Tone, color, vignette, and film grain pass
    val hasExposure = abs(adjustments.exposure) >= 0.5f
    val expMult = if (hasExposure) 2f.pow((adjustments.exposure / 100f) * 1.45f) else 1f
    val brightAdd = (adjustments.brightness / 100f) * 0.35f
    val hasBright = abs(adjustments.brightness) >= 0.5f
    val contrastNorm = adjustments.contrast / 100f
    val hasContrast = abs(adjustments.contrast) >= 0.5f
    val contrastMult = if (contrastNorm >= 0f) 1f + contrastNorm * 1.2f else 1f + contrastNorm * 0.72f
    val warmAmt = (adjustments.warmth / 100f) * 0.16f
    val tintAmt = (adjustments.tint / 100f) * 0.12f
    val hasTempOrTint = abs(adjustments.warmth) >= 0.5f || abs(adjustments.tint) >= 0.5f
    val highAmt = (adjustments.highlights / 100f) * 0.42f
    val shadAmt = (adjustments.shadows / 100f) * 0.42f
    val hasHighlightsOrShadows =
      abs(adjustments.highlights) >= 0.5f || abs(adjustments.shadows) >= 0.5f
    val fadeNorm = (adjustments.fade / 100f).coerceIn(0f, 1f)
    val hasFade = fadeNorm >= 0.005f
    val fadeFloor = fadeNorm * 0.22f
    val fadeSpan = (1f - fadeNorm * 0.06f) - fadeFloor
    val satMult = 1f + (adjustments.saturation / 100f)
    val vibAmt = (adjustments.vibrance / 100f) * 0.9f
    val hasSatOrVib =
      abs(adjustments.saturation) >= 0.5f || abs(adjustments.vibrance) >= 0.5f || hasFade
    val vigNorm = (adjustments.vignette / 100f).coerceIn(0f, 1f)
    val hasVignette = vigNorm >= 0.005f
    val grainAmp = (adjustments.grain / 100f) * 0.14f
    val hasGrain = grainAmp >= 0.001f

    if (
      hasExposure ||
      hasBright ||
      hasContrast ||
      hasTempOrTint ||
      hasHighlightsOrShadows ||
      hasSatOrVib ||
      hasVignette ||
      hasGrain
    ) {
      val inv255 = 1f / 255f
      val halfW = (w * 0.5f).coerceAtLeast(1f)
      val halfH = (h * 0.5f).coerceAtLeast(1f)
      var idx = 0
      for (y in 0 until h) {
        val ny = (y - halfH) / halfH
        val ny2 = ny * ny
        for (x in 0 until w) {
          val px = pixels[idx]
          val a = px and 0xFF000000.toInt()
          var r = ((px ushr 16) and 0xFF) * inv255
          var g = ((px ushr 8) and 0xFF) * inv255
          var b = (px and 0xFF) * inv255

          if (hasExposure) {
            r *= expMult
            g *= expMult
            b *= expMult
          }

          if (hasBright) {
            r += brightAdd
            g += brightAdd
            b += brightAdd
          }

          if (hasHighlightsOrShadows) {
            val lum0 = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
            val tonalShift =
              shadAmt * (1f - lum0) * (1f - lum0) + highAmt * lum0 * lum0
            r += tonalShift
            g += tonalShift
            b += tonalShift
          }

          if (hasContrast) {
            r = (r - 0.5f) * contrastMult + 0.5f
            g = (g - 0.5f) * contrastMult + 0.5f
            b = (b - 0.5f) * contrastMult + 0.5f
          }

          if (hasTempOrTint) {
            r += warmAmt + tintAmt * 0.8f
            g += warmAmt * 0.22f - tintAmt
            b += -warmAmt + tintAmt * 0.8f
          }

          r = r.coerceIn(0f, 1f)
          g = g.coerceIn(0f, 1f)
          b = b.coerceIn(0f, 1f)

          if (hasSatOrVib) {
            val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val curSat = maxC - minC
            val effSat =
              ((satMult + vibAmt * (1f - curSat)) * (1f - fadeNorm * 0.16f)).coerceAtLeast(0f)
            r = lum + (r - lum) * effSat
            g = lum + (g - lum) * effSat
            b = lum + (b - lum) * effSat
          }

          if (hasFade) {
            r = fadeFloor + r * fadeSpan
            g = fadeFloor + g * fadeSpan
            b = fadeFloor + b * fadeSpan
          }

          if (hasVignette) {
            val nx = (x - halfW) / halfW
            val dist = sqrt(nx * nx + ny2)
            val t = ((dist - 0.45f) / 0.95f).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            val atten = 1f - vigNorm * 0.82f * smooth
            r *= atten
            g *= atten
            b *= atten
          }

          if (hasGrain) {
            var hash = (x * 374761393) + (y * 668265263)
            hash = (hash xor (hash ushr 13)) * 1274126177
            hash = hash xor (hash ushr 16)
            val noise = (((hash and 0xFF) / 127.5f) - 1f) * grainAmp
            r += noise
            g += noise
            b += noise
          }

          val ri = (r * 255f).roundToInt().coerceIn(0, 255)
          val gi = (g * 255f).roundToInt().coerceIn(0, 255)
          val bi = (b * 255f).roundToInt().coerceIn(0, 255)
          pixels[idx] = a or (ri shl 16) or (gi shl 8) or bi
          idx++
        }
      }
    }

    // 3. Spatial unsharp mask (Sharpness / Clarity)
    if (adjustments.sharpness >= 0.5f && w > 2 && h > 2) {
      val srcSharp = pixels.clone()
      val sharpAmt = (adjustments.sharpness / 100f) * 1.4f
      for (y in 0 until h) {
        val yUp = max(0, y - 1) * w
        val yMid = y * w
        val yDn = min(h - 1, y + 1) * w
        for (x in 0 until w) {
          val xL = max(0, x - 1)
          val xR = min(w - 1, x + 1)
          val c = srcSharp[yMid + x]
          val pL = srcSharp[yMid + xL]
          val pR = srcSharp[yMid + xR]
          val pU = srcSharp[yUp + x]
          val pD = srcSharp[yDn + x]

          val cR = (c ushr 16) and 0xFF
          val cG = (c ushr 8) and 0xFF
          val cB = c and 0xFF

          val avgR = (((pL ushr 16) and 0xFF) + ((pR ushr 16) and 0xFF) + ((pU ushr 16) and 0xFF) + ((pD ushr 16) and 0xFF)) * 0.25f
          val avgG = (((pL ushr 8) and 0xFF) + ((pR ushr 8) and 0xFF) + ((pU ushr 8) and 0xFF) + ((pD ushr 8) and 0xFF)) * 0.25f
          val avgB = ((pL and 0xFF) + (pR and 0xFF) + (pU and 0xFF) + (pD and 0xFF)) * 0.25f

          val outR = (cR + (cR - avgR) * sharpAmt).roundToInt().coerceIn(0, 255)
          val outG = (cG + (cG - avgG) * sharpAmt).roundToInt().coerceIn(0, 255)
          val outB = (cB + (cB - avgB) * sharpAmt).roundToInt().coerceIn(0, 255)
          pixels[yMid + x] = (c and 0xFF000000.toInt()) or (outR shl 16) or (outG shl 8) or outB
        }
      }
    }

    target.setPixels(pixels, 0, w, 0, 0, w, h)
    return target
  }

  fun exportEditedImageBytes(
    context: Context,
    item: StorageItem,
    document: ImageEditorDocumentState,
  ): ByteArray? {
    val source = loadExportBitmap(context, item) ?: return null
    var stageBitmap: Bitmap? = null
    var croppedBitmap: Bitmap? = null
    var adjustedBitmap: Bitmap? = null
    var mosaicBitmap: Bitmap? = null
    try {
      val (stageW, stageH) =
        computeStageSize(source.width, source.height, document.crop.rotationQuarterTurns)
      stageBitmap = renderTransformedStageBitmap(source, document.crop, stageW, stageH)

      val crop = document.crop.cropRect
      val cropX = if (crop.isFull) 0 else (crop.left * stageW).roundToInt().coerceIn(0, stageW - 1)
      val cropY = if (crop.isFull) 0 else (crop.top * stageH).roundToInt().coerceIn(0, stageH - 1)
      val cropW = if (crop.isFull) stageW else (crop.width * stageW).roundToInt().coerceIn(1, stageW - cropX)
      val cropH = if (crop.isFull) stageH else (crop.height * stageH).roundToInt().coerceIn(1, stageH - cropY)

      croppedBitmap =
        if (crop.isFull) {
          stageBitmap
        } else {
          Bitmap.createBitmap(stageBitmap, cropX, cropY, cropW, cropH)
        }

      adjustedBitmap = applyAdjustments(croppedBitmap, document.adjustments, mutateInPlace = true)

      val outputCanvas = Canvas(adjustedBitmap)
      val hasMosaic = document.strokes.any { it.kind == StrokeKind.MOSAIC }
      val mosaicMatrix =
        if (hasMosaic) {
          val blockCount =
            document.strokes.lastOrNull { it.kind == StrokeKind.MOSAIC }?.mosaicBlockCount ?: 28
          val mb = createMosaicBitmap(adjustedBitmap, blockCount)
          mosaicBitmap = mb
          Matrix().apply {
            setScale(cropW.toFloat() / mb.width.toFloat(), cropH.toFloat() / mb.height.toFloat())
          }
        } else {
          null
        }

      val bounds = RectF(0f, 0f, cropW.toFloat(), cropH.toFloat())
      val strokeScale = min(stageW, stageH).toFloat()
      drawMarkupStrokesOnCanvas(
        canvas = outputCanvas,
        strokes = document.strokes,
        stageToCanvasX = { nx -> (nx * stageW) - cropX },
        stageToCanvasY = { ny -> (ny * stageH) - cropY },
        strokeScalePx = strokeScale,
        mosaicBitmap = mosaicBitmap,
        mosaicShaderMatrix = mosaicMatrix,
        layerBounds = bounds,
      )

      drawTextAnnotationsOnCanvas(
        canvas = outputCanvas,
        texts = document.texts,
        stageToCanvasX = { nx -> (nx * stageW) - cropX },
        stageToCanvasY = { ny -> (ny * stageH) - cropY },
        baseTextSizePx = min(cropW, cropH) * 0.065f,
        selectedTextId = null,
      )

      val format = resolveCompressFormat(item.extension, item.mimeType)
      val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 95
      val out = ByteArrayOutputStream()
      adjustedBitmap.compress(format, quality, out)
      return out.toByteArray()
    } finally {
      if (adjustedBitmap != null && adjustedBitmap !== croppedBitmap && adjustedBitmap !== stageBitmap) {
        adjustedBitmap.recycle()
      }
      if (croppedBitmap != null && croppedBitmap !== stageBitmap) {
        croppedBitmap.recycle()
      }
      mosaicBitmap?.recycle()
      stageBitmap?.recycle()
      source.recycle()
    }
  }

  private fun resolveCompressFormat(extension: String?, mimeType: String): Bitmap.CompressFormat {
    val ext = extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = mimeType.lowercase(Locale.ROOT)
    return when {
      ext == "png" || mime == "image/png" -> Bitmap.CompressFormat.PNG
      ext == "webp" || mime == "image/webp" ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          Bitmap.CompressFormat.WEBP_LOSSY
        } else {
          @Suppress("DEPRECATION")
          Bitmap.CompressFormat.WEBP
        }
      else -> Bitmap.CompressFormat.JPEG
    }
  }
}
