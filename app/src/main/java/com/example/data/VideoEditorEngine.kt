package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import androidx.annotation.OptIn
import androidx.core.graphics.ColorUtils
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class VideoMediaMetadata(
  val durationMs: Long,
  val widthPx: Int,
  val heightPx: Int,
  val rotationDegrees: Int = 0,
  val hasAudio: Boolean = true,
)

data class VideoTransitionWindow(
  val index: Int,
  val boundaryMs: Long,
  val durationMs: Long,
  val type: VideoTransitionType,
) {
  val startMs: Long
    get() =
      when (type) {
        VideoTransitionType.FADE_BLACK,
        VideoTransitionType.FADE_WHITE -> (boundaryMs - durationMs / 2L).coerceAtLeast(0L)
        else -> boundaryMs
      }

  val endMs: Long
    get() =
      when (type) {
        VideoTransitionType.FADE_BLACK,
        VideoTransitionType.FADE_WHITE -> boundaryMs + (durationMs - durationMs / 2L)
        else -> boundaryMs + durationMs
      }
}

@OptIn(UnstableApi::class)
object VideoEditorEngine {

  private val thumbnailCacheLock = Any()
  private val thumbnailStripCache = LinkedHashMap<String, List<Bitmap>>(16, 0.75f, true)
  private val transitionBitmapCache = LinkedHashMap<String, Bitmap>(16, 0.75f, true)
  private const val MAX_CACHED_STRIPS = 12
  private const val MAX_CACHED_TAIL_BITMAPS = 16

  suspend fun probeVideoMetadata(
    context: Context,
    uriString: String,
    fallbackDurationMs: Long = 10_000L,
  ): VideoMediaMetadata =
    withContext(Dispatchers.IO) {
      if (isRobolectricEnvironment()) {
        return@withContext VideoMediaMetadata(
          durationMs = fallbackDurationMs.coerceAtLeast(1_000L),
          widthPx = 1280,
          heightPx = 720,
          rotationDegrees = 0,
          hasAudio = true,
        )
      }
      val retriever = MediaMetadataRetriever()
      try {
        setRetrieverDataSource(context, retriever, uriString)
        val duration =
          retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.coerceAtLeast(250L) ?: fallbackDurationMs.coerceAtLeast(1_000L)
        val rawW =
          retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            ?.toIntOrNull()
            ?.coerceAtLeast(1) ?: 1280
        val rawH =
          retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            ?.toIntOrNull()
            ?.coerceAtLeast(1) ?: 720
        val rotation =
          retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            ?.toIntOrNull() ?: 0
        val hasAudioStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
        val hasAudio = hasAudioStr == null || hasAudioStr.equals("yes", ignoreCase = true)
        val swap = ((rotation % 180) + 180) % 180 == 90
        VideoMediaMetadata(
          durationMs = duration,
          widthPx = if (swap) rawH else rawW,
          heightPx = if (swap) rawW else rawH,
          rotationDegrees = rotation,
          hasAudio = hasAudio,
        )
      } catch (_: Throwable) {
        VideoMediaMetadata(
          durationMs = fallbackDurationMs.coerceAtLeast(1_000L),
          widthPx = 1280,
          heightPx = 720,
          rotationDegrees = 0,
          hasAudio = true,
        )
      } finally {
        runCatching { retriever.release() }
      }
    }

  suspend fun probeAudioDurationOrNull(
    context: Context,
    uriString: String,
  ): Long? =
    withContext(Dispatchers.IO) {
      if (isRobolectricEnvironment()) {
        return@withContext null
      }
      val retriever = MediaMetadataRetriever()
      val fromRetriever =
        try {
          setRetrieverDataSource(context, retriever, uriString)
          retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
            ?.coerceAtLeast(250L)
        } catch (_: Throwable) {
          null
        } finally {
          runCatching { retriever.release() }
        }
      if (fromRetriever != null) {
        return@withContext fromRetriever
      }

      // Fallback to MediaExtractor (often succeeds on VBR/stream/content URIs where MMR returns null)
      val extractor = MediaExtractor()
      try {
        setExtractorDataSource(context, extractor, uriString)
        for (i in 0 until extractor.trackCount) {
          val format = extractor.getTrackFormat(i)
          val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
          if (mime.startsWith("audio/") && format.containsKey(MediaFormat.KEY_DURATION)) {
            val durUs = format.getLong(MediaFormat.KEY_DURATION)
            if (durUs > 0L) {
              return@withContext (durUs / 1000L).coerceAtLeast(250L)
            }
          }
        }
      } catch (_: Throwable) {
        // Ignore broken extractor
      } finally {
        runCatching { extractor.release() }
      }
      null
    }

  suspend fun probeAudioDurationMs(
    context: Context,
    uriString: String,
    fallbackDurationMs: Long = 10_000L,
  ): Long =
    if (isRobolectricEnvironment()) {
      fallbackDurationMs.coerceAtLeast(1_000L)
    } else {
      probeAudioDurationOrNull(context, uriString) ?: fallbackDurationMs.coerceAtLeast(1_000L)
    }

  suspend fun extractClipThumbnailStrip(
    context: Context,
    uriString: String,
    trimStartMs: Long,
    trimEndMs: Long,
    frameCount: Int,
    thumbWidth: Int = 120,
    thumbHeight: Int = 84,
  ): List<Bitmap> =
    withContext(Dispatchers.IO) {
      val safeCount = frameCount.coerceIn(1, 24)
      val cacheKey = "$uriString|$trimStartMs|$trimEndMs|$safeCount|${thumbWidth}x$thumbHeight"
      synchronized(thumbnailCacheLock) {
        thumbnailStripCache[cacheKey]?.let { return@withContext it }
      }
      if (isRobolectricEnvironment()) {
        return@withContext emptyList()
      }
      val retriever = MediaMetadataRetriever()
      val frames = mutableListOf<Bitmap>()
      try {
        setRetrieverDataSource(context, retriever, uriString)
        val span = (trimEndMs - trimStartMs).coerceAtLeast(100L)
        for (idx in 0 until safeCount) {
          val fraction =
            if (safeCount == 1) 0.5f else (idx.toFloat() + 0.5f) / safeCount.toFloat()
          val timeUs = (trimStartMs + (span * fraction).toLong()) * 1000L
          val raw =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
              runCatching {
                retriever.getScaledFrameAtTime(
                  timeUs,
                  MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                  thumbWidth,
                  thumbHeight,
                )
              }.getOrNull()
            } else {
              null
            } ?: runCatching {
              retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let {
                val scaled = Bitmap.createScaledBitmap(it, thumbWidth, thumbHeight, true)
                if (scaled !== it) it.recycle()
                scaled
              }
            }.getOrNull()
          if (raw != null) {
            frames.add(raw)
          }
        }
      } catch (_: Throwable) {
        // Ignore broken video thumbnail extraction cleanly
      } finally {
        runCatching { retriever.release() }
      }

      if (frames.isNotEmpty()) {
        synchronized(thumbnailCacheLock) {
          thumbnailStripCache[cacheKey] = frames
          if (thumbnailStripCache.size > MAX_CACHED_STRIPS) {
            val oldestKey = thumbnailStripCache.keys.firstOrNull()
            if (oldestKey != null && oldestKey != cacheKey) {
              thumbnailStripCache.remove(oldestKey)
            }
          }
        }
      }
      frames
    }

  private fun setRetrieverDataSource(
    context: Context,
    retriever: MediaMetadataRetriever,
    uriString: String,
  ) {
    if (uriString.startsWith("content://", ignoreCase = true) || uriString.startsWith("file://", ignoreCase = true)) {
      val uri = Uri.parse(uriString)
      val directOk = runCatching { retriever.setDataSource(context, uri) }.isSuccess
      if (!directOk) {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
          if (afd.declaredLength >= 0L) {
            retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
          } else {
            retriever.setDataSource(afd.fileDescriptor)
          }
        } ?: throw IllegalStateException("Cannot open media asset descriptor")
      }
    } else {
      retriever.setDataSource(uriString)
    }
  }

  private fun setExtractorDataSource(
    context: Context,
    extractor: MediaExtractor,
    uriString: String,
  ) {
    if (uriString.startsWith("content://", ignoreCase = true) || uriString.startsWith("file://", ignoreCase = true)) {
      val uri = Uri.parse(uriString)
      val directOk = runCatching { extractor.setDataSource(context, uri, null) }.isSuccess
      if (!directOk) {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
          if (afd.declaredLength >= 0L) {
            extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
          } else {
            extractor.setDataSource(afd.fileDescriptor)
          }
        } ?: throw IllegalStateException("Cannot open audio asset descriptor")
      }
    } else {
      extractor.setDataSource(uriString)
    }
  }

  fun isRobolectricEnvironment(): Boolean {
    return Build.FINGERPRINT.contains("robolectric", ignoreCase = true)
  }

  fun requiresCompositionPlayer(doc: VideoEditorDocumentState): Boolean {
    if (doc.clips.size > 1) return true
    if (doc.hasActiveTransitions) return true
    if (doc.audioClips.isNotEmpty()) return true
    if (doc.aspectRatio != VideoAspectRatio.ORIGINAL) return true
    if (doc.adjustments.hasChanges) return true
    return doc.clips.any { clip ->
      !clip.cropRect.isFull ||
        (clip.rotationQuarterTurns % 4) != 0 ||
        clip.flipHorizontal ||
        clip.flipVertical
    }
  }

  fun computeTransitionWindows(doc: VideoEditorDocumentState): List<VideoTransitionWindow> {
    if (doc.clips.size <= 1) return emptyList()
    val ranges = VideoTimelineUtils.clipTimeRanges(doc.clips)
    val windows = mutableListOf<VideoTransitionWindow>()
    for (i in 0 until ranges.lastIndex) {
      val outRange = ranges[i]
      val inRange = ranges[i + 1]
      val effDur = VideoTimelineUtils.effectiveTransitionDurationMs(outRange.clip, inRange.clip)
      if (effDur > 0L && outRange.clip.transitionAfter.type != VideoTransitionType.NONE) {
        windows.add(
          VideoTransitionWindow(
            index = i,
            boundaryMs = outRange.endMs,
            durationMs = effDur,
            type = outRange.clip.transitionAfter.type,
          ),
        )
      }
    }
    return windows
  }

  private fun computeEffectiveClipAspectRatio(clip: VideoClipSegment): Float {
    val rawW = clip.sourceWidthPx.coerceAtLeast(1).toFloat()
    val rawH = clip.sourceHeightPx.coerceAtLeast(1).toFloat()
    val swapped = ((clip.rotationQuarterTurns % 2) + 2) % 2 != 0
    val rotatedRatio = if (swapped) rawH / rawW else rawW / rawH
    return if (!clip.cropRect.isFull) {
      val cropW = clip.cropRect.width.coerceAtLeast(0.04f)
      val cropH = clip.cropRect.height.coerceAtLeast(0.04f)
      (rotatedRatio * (cropW / cropH)).coerceIn(0.1f, 10f)
    } else {
      rotatedRatio.coerceIn(0.1f, 10f)
    }
  }

  fun computeNormalizedCompositionSize(
    doc: VideoEditorDocumentState,
    forPreview: Boolean,
  ): Pair<Int, Int> {
    val first = doc.clips.firstOrNull()
    val rawMax =
      if (first != null) max(first.sourceWidthPx, first.sourceHeightPx).coerceIn(480, 1920)
      else 1280
    val targetRatio =
      (doc.aspectRatio.ratio ?: first?.let { computeEffectiveClipAspectRatio(it) } ?: (16f / 9f))
        .coerceIn(0.25f, 4f)
    val maxEdge = if (forPreview) min(rawMax, 720) else rawMax.coerceAtLeast(720)
    val rawW: Int
    val rawH: Int
    if (targetRatio >= 1f) {
      rawW = maxEdge
      rawH = (maxEdge / targetRatio).roundToInt().coerceAtLeast(64)
    } else {
      rawH = maxEdge
      rawW = (maxEdge * targetRatio).roundToInt().coerceAtLeast(64)
    }
    val evenW = (rawW / 2) * 2
    val evenH = (rawH / 2) * 2
    return evenW.coerceAtLeast(64) to evenH.coerceAtLeast(64)
  }

  private fun extractTransformedFrameBitmap(
    context: Context,
    clip: VideoClipSegment,
    sourceTimeMs: Long,
    targetWidth: Int,
    targetHeight: Int,
    flipForGl: Boolean,
  ): Bitmap? {
    if (isRobolectricEnvironment()) return null
    val crop = clip.cropRect
    val cacheKey =
      "${clip.uriString}|$sourceTimeMs|${clip.rotationQuarterTurns % 4}|${clip.flipHorizontal}|${clip.flipVertical}|" +
        "${crop.left},${crop.top},${crop.right},${crop.bottom}|${targetWidth}x$targetHeight|gl=$flipForGl"
    synchronized(thumbnailCacheLock) {
      transitionBitmapCache[cacheKey]?.takeIf { !it.isRecycled }?.let { return it }
    }

    val retriever = MediaMetadataRetriever()
    var rawFrame: Bitmap? = null
    try {
      setRetrieverDataSource(context, retriever, clip.uriString)
      val timeUs = sourceTimeMs.coerceAtLeast(0L) * 1000L
      val scaleTarget = max(targetWidth, targetHeight).coerceIn(256, 1280)
      rawFrame =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
          runCatching {
            retriever.getScaledFrameAtTime(
              timeUs,
              MediaMetadataRetriever.OPTION_CLOSEST,
              scaleTarget,
              scaleTarget,
            )
          }.getOrNull() ?: runCatching {
            retriever.getScaledFrameAtTime(
              timeUs,
              MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
              scaleTarget,
              scaleTarget,
            )
          }.getOrNull()
        } else {
          null
        } ?: runCatching {
          retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
        }.getOrNull() ?: runCatching {
          retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
    } catch (_: Throwable) {
      rawFrame = null
    } finally {
      runCatching { retriever.release() }
    }

    val src = rawFrame ?: return null
    val outBmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(outBmp)
    canvas.drawColor(Color.BLACK)

    val srcW = src.width.coerceAtLeast(1)
    val srcH = src.height.coerceAtLeast(1)
    val cL = (crop.left * srcW).roundToInt().coerceIn(0, srcW - 1)
    val cT = (crop.top * srcH).roundToInt().coerceIn(0, srcH - 1)
    val cR = (crop.right * srcW).roundToInt().coerceIn(cL + 1, srcW)
    val cB = (crop.bottom * srcH).roundToInt().coerceIn(cT + 1, srcH)

    val croppedW = (cR - cL).toFloat()
    val croppedH = (cB - cT).toFloat()
    val rotDeg = ((clip.rotationQuarterTurns % 4) + 4) % 4 * 90f
    val swapped = ((clip.rotationQuarterTurns % 2) + 2) % 2 != 0
    val orientedW = if (swapped) croppedH else croppedW
    val orientedH = if (swapped) croppedW else croppedH
    val fitScale = min(targetWidth / orientedW, targetHeight / orientedH)

    val drawMatrix = Matrix()
    drawMatrix.postTranslate(-(cL + croppedW / 2f), -(cT + croppedH / 2f))
    drawMatrix.postScale(
      if (clip.flipHorizontal) -1f else 1f,
      if (clip.flipVertical) -1f else 1f,
    )
    if (rotDeg != 0f) {
      drawMatrix.postRotate(rotDeg)
    }
    drawMatrix.postScale(fitScale, fitScale)
    drawMatrix.postTranslate(targetWidth / 2f, targetHeight / 2f)
    if (flipForGl) {
      drawMatrix.postScale(1f, -1f, targetWidth / 2f, targetHeight / 2f)
    }

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.save()
    canvas.concat(drawMatrix)
    val fullSrcRect = Rect(cL, cT, cR, cB)
    val dstRect = RectF(cL.toFloat(), cT.toFloat(), cR.toFloat(), cB.toFloat())
    canvas.drawBitmap(src, fullSrcRect, dstRect, paint)
    canvas.restore()
    if (src !== outBmp) {
      src.recycle()
    }

    synchronized(thumbnailCacheLock) {
      transitionBitmapCache[cacheKey] = outBmp
      if (transitionBitmapCache.size > MAX_CACHED_TAIL_BITMAPS) {
        val oldestKey = transitionBitmapCache.keys.firstOrNull()
        if (oldestKey != null && oldestKey != cacheKey) {
          transitionBitmapCache.remove(oldestKey)
        }
      }
    }
    return outBmp
  }

  suspend fun prepareTransitionBitmaps(
    context: Context,
    doc: VideoEditorDocumentState,
    forPreview: Boolean,
  ): Map<Int, Bitmap> =
    withContext(Dispatchers.IO) {
      val windows = computeTransitionWindows(doc)
      if (windows.isEmpty() || isRobolectricEnvironment()) return@withContext emptyMap()
      val (normW, normH) = computeNormalizedCompositionSize(doc, forPreview)
      val map = LinkedHashMap<Int, Bitmap>(windows.size)
      for (win in windows) {
        if (win.type == VideoTransitionType.FADE_BLACK || win.type == VideoTransitionType.FADE_WHITE) {
          continue
        }
        val outClip = doc.clips.getOrNull(win.index) ?: continue
        val sampleSourceMs =
          (outClip.trimEndMs - 40L).coerceIn(outClip.trimStartMs, outClip.sourceDurationMs)
        extractTransformedFrameBitmap(
          context = context,
          clip = outClip,
          sourceTimeMs = sampleSourceMs,
          targetWidth = normW,
          targetHeight = normH,
          flipForGl = true,
        )?.let { bmp ->
          map[win.index] = bmp
        }
      }
      map
    }

  suspend fun extractClipFrameForPreview(
    context: Context,
    doc: VideoEditorDocumentState,
    playheadMs: Long,
  ): Bitmap? =
    withContext(Dispatchers.IO) {
      if (isRobolectricEnvironment() || doc.clips.isEmpty()) return@withContext null
      val range = VideoTimelineUtils.findRangeAtTime(doc.clips, playheadMs) ?: return@withContext null
      val clip = range.clip
      val localTimelineMs = (playheadMs - range.startMs).coerceAtLeast(0L)
      val sourceMs =
        (clip.trimStartMs + (localTimelineMs * clip.speed).toLong())
          .coerceIn(clip.trimStartMs, clip.trimEndMs)
      val (normW, normH) = computeNormalizedCompositionSize(doc, forPreview = true)
      extractTransformedFrameBitmap(
        context = context,
        clip = clip,
        sourceTimeMs = sourceMs,
        targetWidth = normW,
        targetHeight = normH,
        flipForGl = false,
      )
    }

  fun buildComposition(
    doc: VideoEditorDocumentState,
    includeOverlays: Boolean = true,
    forPreview: Boolean = false,
    context: Context? = null,
    transitionBitmaps: Map<Int, Bitmap> = emptyMap(),
    previewTimelineClockMs: AtomicLong? = null,
  ): Composition {
    val transitionWindows = computeTransitionWindows(doc)
    val videoItems =
      doc.clips.mapIndexed { index, clip ->
        val safeSourceDuration = clip.sourceDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
        val clampedStart =
          clip.trimStartMs.coerceIn(0L, (safeSourceDuration - 50L).coerceAtLeast(0L))
        val clampedEnd =
          clip.trimEndMs.coerceIn(
            (clampedStart + 50L).coerceAtMost(safeSourceDuration),
            safeSourceDuration,
          )
        val mediaItem =
          MediaItem.Builder()
            .setUri(parseMediaUri(clip.uriString))
            .setClippingConfiguration(
              MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clampedStart)
                .setEndPositionMs(clampedEnd)
                .build(),
            )
            .build()

        val videoEffects = mutableListOf<Effect>()
        val audioProcessors = mutableListOf<AudioProcessor>()

        if (clip.flipHorizontal || clip.flipVertical) {
          videoEffects.add(
            ScaleAndRotateTransformation.Builder()
              .setScale(
                if (clip.flipHorizontal) -1f else 1f,
                if (clip.flipVertical) -1f else 1f,
              )
              .build(),
          )
        }
        val turns = ((clip.rotationQuarterTurns % 4) + 4) % 4
        if (turns != 0) {
          val glDegrees = ((4 - turns) % 4) * 90f
          videoEffects.add(
            ScaleAndRotateTransformation.Builder()
              .setRotationDegrees(glDegrees)
              .build(),
          )
        }
        if (!clip.cropRect.isFull) {
          val ndcLeft = (clip.cropRect.left * 2f - 1f).coerceIn(-1f, 0.96f)
          val ndcRight = (clip.cropRect.right * 2f - 1f).coerceIn(ndcLeft + 0.04f, 1f)
          val ndcTop = (1f - clip.cropRect.top * 2f).coerceIn(-0.96f, 1f)
          val ndcBottom = (1f - clip.cropRect.bottom * 2f).coerceIn(-1f, ndcTop - 0.04f)
          videoEffects.add(Crop(ndcLeft, ndcRight, ndcBottom, ndcTop))
        }
        if (doc.adjustments.hasChanges) {
          videoEffects.add(AdjustmentsGlEffect(doc.adjustments))
        }

        val effectiveVolume = if (doc.isMasterMuted || clip.isMuted) 0f else clip.volume
        val prevTransition =
          if (index > 0) {
            val prevClip = doc.clips[index - 1]
            VideoTimelineUtils.effectiveTransitionDurationMs(prevClip, clip)
          } else {
            0L
          }
        val nextTransition =
          if (index < doc.clips.lastIndex) {
            VideoTimelineUtils.effectiveTransitionDurationMs(clip, doc.clips[index + 1])
          } else {
            0L
          }
        val fadeInMs =
          if (prevTransition > 0L) {
            min(300L, prevTransition / 2L)
              .let { (it * clip.speed).toLong().coerceIn(0L, clip.trimmedSourceDurationMs / 2L) }
          } else {
            0L
          }
        val fadeOutMs =
          if (nextTransition > 0L) {
            min(300L, nextTransition / 2L)
              .let { (it * clip.speed).toLong().coerceIn(0L, clip.trimmedSourceDurationMs / 2L) }
          } else {
            0L
          }

        if (fadeInMs > 0L || fadeOutMs > 0L) {
          audioProcessors.add(
            GainEnvelopeAudioProcessor(
              baseGain = effectiveVolume,
              durationMs = clip.trimmedSourceDurationMs,
              fadeInMs = fadeInMs,
              fadeOutMs = fadeOutMs,
            ),
          )
        } else if (abs(effectiveVolume - 1.0f) >= 0.005f) {
          audioProcessors.add(GainAudioProcessor(effectiveVolume))
        }

        if (abs(clip.speed - 1.0f) >= 0.02f) {
          val speedPair =
            Effects.createExperimentalSpeedChangingEffect(ConstantSpeedProvider(clip.speed))
          audioProcessors.add(speedPair.first)
          videoEffects.add(speedPair.second)
        }

        EditedMediaItem.Builder(mediaItem)
          .setDurationUs(safeSourceDuration * 1000L)
          .setEffects(Effects(audioProcessors, videoEffects))
          .build()
      }

    val sequences = mutableListOf<EditedMediaItemSequence>()
    sequences.add(EditedMediaItemSequence.Builder(videoItems).build())

    if (doc.audioClips.isNotEmpty()) {
      val silenceFile = if (forPreview && context != null) ensurePreviewSilenceWav(context) else null
      val audioSeqs =
        buildAudioSequences(
          doc = doc,
          allowGaps = !forPreview,
          previewSilenceFile = silenceFile,
        )
      sequences.addAll(audioSeqs)
    }

    val compositionVideoEffects = mutableListOf<Effect>()
    val shouldNormalizePresentation =
      doc.aspectRatio != VideoAspectRatio.ORIGINAL ||
        doc.clips.size > 1 ||
        transitionWindows.isNotEmpty()
    if (shouldNormalizePresentation && doc.clips.isNotEmpty()) {
      val (normW, normH) = computeNormalizedCompositionSize(doc, forPreview = forPreview)
      compositionVideoEffects.add(
        Presentation.createForWidthAndHeight(normW, normH, Presentation.LAYOUT_SCALE_TO_FIT),
      )
    }
    if (transitionWindows.isNotEmpty()) {
      compositionVideoEffects.add(
        VideoTransitionGlEffect(transitionWindows, transitionBitmaps, previewTimelineClockMs),
      )
    }
    if (includeOverlays && doc.captions.isNotEmpty()) {
      compositionVideoEffects.add(
        OverlayEffect(listOf(TimedCaptionsBitmapOverlay(doc.captions))),
      )
    }

    val builder =
      Composition.Builder(sequences)
        .setEffects(Effects(emptyList(), compositionVideoEffects))
    if (doc.audioClips.isNotEmpty() || doc.clips.size > 1) {
      builder.experimentalSetForceAudioTrack(true)
    }
    return builder.build()
  }

  private data class PlannedAudioSegment(
    val clip: AudioTrackClip,
    val timelineStartMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
  ) {
    val timelineEndMs: Long
      get() = timelineStartMs + (trimEndMs - trimStartMs)
  }

  private fun buildAudioSequences(
    doc: VideoEditorDocumentState,
    allowGaps: Boolean = true,
    previewSilenceFile: File? = null,
  ): List<EditedMediaItemSequence> {
    val maxTimelineMs = doc.totalDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
    val sorted = doc.audioClips.sortedBy { it.timelineStartMs }

    // Greedy interval packing into parallel lanes so overlapping tracks mix instead of truncating each other
    val lanes = mutableListOf<Pair<Long, MutableList<PlannedAudioSegment>>>()
    for (audio in sorted) {
      val safeDurMs = audio.sourceDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
      val desiredStartMs = audio.timelineStartMs.coerceAtLeast(0L)
      if (desiredStartMs >= maxTimelineMs) continue

      val trimStartMs = audio.trimStartMs.coerceIn(0L, safeDurMs)
      val maxEndByVideoTimeline = trimStartMs + (maxTimelineMs - desiredStartMs).coerceAtLeast(0L)
      val trimEndMs = min(audio.trimEndMs, min(safeDurMs, maxEndByVideoTimeline))
      if (trimEndMs - trimStartMs < 100L) continue

      val segment =
        PlannedAudioSegment(
          clip = audio,
          timelineStartMs = desiredStartMs,
          trimStartMs = trimStartMs,
          trimEndMs = trimEndMs,
        )

      val laneIdx = lanes.indexOfFirst { (cursorMs, _) -> cursorMs <= desiredStartMs }
      if (laneIdx >= 0) {
        val list = lanes[laneIdx].second
        list.add(segment)
        lanes[laneIdx] = segment.timelineEndMs to list
      } else {
        lanes.add(segment.timelineEndMs to mutableListOf(segment))
      }
    }

    val built = mutableListOf<EditedMediaItemSequence>()
    for ((_, laneSegments) in lanes) {
      val seqBuilder = EditedMediaItemSequence.Builder()
      var cursorMs = 0L
      var addedAny = false

      for (seg in laneSegments) {
        if (seg.timelineStartMs > cursorMs) {
          val gapMs = seg.timelineStartMs - cursorMs
          if (allowGaps) {
            seqBuilder.addGap(gapMs * 1000L)
          } else if (previewSilenceFile != null) {
            appendSilentAudioChunks(seqBuilder, previewSilenceFile, gapMs)
          }
          cursorMs = seg.timelineStartMs
        }

        val audio = seg.clip
        val safeDurMs = audio.sourceDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
        val mediaItem =
          MediaItem.Builder()
            .setUri(parseMediaUri(audio.uriString))
            .setClippingConfiguration(
              MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(seg.trimStartMs)
                .setEndPositionMs(seg.trimEndMs)
                .build(),
            )
            .build()

        val gain = if (doc.isMasterMuted || audio.isMuted) 0f else audio.volume
        val segDurMs = (seg.trimEndMs - seg.trimStartMs).coerceAtLeast(100L)
        val fadeInMs =
          if (audio.fadeInEnabled) min(1_000L, (segDurMs * 0.4f).toLong().coerceAtLeast(100L)) else 0L
        val fadeOutMs =
          if (audio.fadeOutEnabled) min(1_000L, (segDurMs * 0.4f).toLong().coerceAtLeast(100L)) else 0L
        val processors =
          if (fadeInMs > 0L || fadeOutMs > 0L) {
            listOf<AudioProcessor>(
              GainEnvelopeAudioProcessor(
                baseGain = gain,
                durationMs = segDurMs,
                fadeInMs = fadeInMs,
                fadeOutMs = fadeOutMs,
              ),
            )
          } else if (abs(gain - 1.0f) >= 0.005f) {
            listOf<AudioProcessor>(GainAudioProcessor(gain))
          } else {
            emptyList()
          }

        val editedAudio =
          EditedMediaItem.Builder(mediaItem)
            .setDurationUs(safeDurMs * 1000L)
            .setRemoveVideo(true)
            .setEffects(Effects(processors, emptyList()))
            .build()

        seqBuilder.addItem(editedAudio)
        cursorMs += (seg.trimEndMs - seg.trimStartMs)
        addedAny = true
      }

      if (addedAny) {
        built.add(seqBuilder.build())
      }
    }
    return built
  }

  private fun appendSilentAudioChunks(
    seqBuilder: EditedMediaItemSequence.Builder,
    silenceFile: File,
    totalGapMs: Long,
  ) {
    var remainingMs = totalGapMs.coerceAtLeast(0L)
    val maxChunkMs = PREVIEW_SILENCE_CHUNK_MS
    while (remainingMs > 0L) {
      val chunkMs = min(remainingMs, maxChunkMs).coerceAtLeast(1L)
      val silenceUri = Uri.fromFile(silenceFile)
      val silenceMediaItem =
        MediaItem.Builder()
          .setUri(silenceUri)
          .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
              .setStartPositionMs(0L)
              .setEndPositionMs(chunkMs)
              .build(),
          )
          .build()
      val item =
        EditedMediaItem.Builder(silenceMediaItem)
          .setDurationUs(maxChunkMs * 1000L)
          .setRemoveVideo(true)
          .setEffects(Effects(listOf(GainAudioProcessor(0f)), emptyList()))
          .build()
      seqBuilder.addItem(item)
      remainingMs -= chunkMs
    }
  }

  private const val PREVIEW_SILENCE_CHUNK_MS = 5_000L
  private const val PREVIEW_SILENCE_SAMPLE_RATE = 22_050

  private fun ensurePreviewSilenceWav(context: Context): File? {
    return runCatching {
      val file = File(context.cacheDir, "locus_preview_silence_5s.wav")
      val sampleCount = PREVIEW_SILENCE_SAMPLE_RATE * (PREVIEW_SILENCE_CHUNK_MS / 1000L).toInt()
      val dataBytes = sampleCount * 2 // 16-bit mono PCM
      val expectedTotalBytes = 44L + dataBytes
      if (file.exists() && file.length() == expectedTotalBytes) {
        return@runCatching file
      }
      val tmp = File(context.cacheDir, "locus_preview_silence_5s.wav.tmp")
      val header =
        ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
          put("RIFF".toByteArray(Charsets.US_ASCII))
          putInt(36 + dataBytes)
          put("WAVE".toByteArray(Charsets.US_ASCII))
          put("fmt ".toByteArray(Charsets.US_ASCII))
          putInt(16) // PCM chunk size
          putShort(1) // PCM format
          putShort(1) // Mono
          putInt(PREVIEW_SILENCE_SAMPLE_RATE)
          putInt(PREVIEW_SILENCE_SAMPLE_RATE * 2) // byte rate
          putShort(2) // block align
          putShort(16) // bits per sample
          put("data".toByteArray(Charsets.US_ASCII))
          putInt(dataBytes)
        }.array()
      FileOutputStream(tmp).use { fos ->
        fos.write(header)
        val zeroBuf = ByteArray(8192)
        var left = dataBytes
        while (left > 0) {
          val toWrite = min(left, zeroBuf.size)
          fos.write(zeroBuf, 0, toWrite)
          left -= toWrite
        }
      }
      if (!tmp.renameTo(file)) {
        tmp.copyTo(file, overwrite = true)
        tmp.delete()
      }
      file
    }.getOrNull()
  }

  suspend fun exportEditedVideo(
    context: Context,
    doc: VideoEditorDocumentState,
    outputFile: File,
    onProgress: (Int) -> Unit,
  ): Result<File> =
    withContext(Dispatchers.Main.immediate) {
      runCatching {
        if (outputFile.exists()) {
          outputFile.delete()
        }
        outputFile.parentFile?.mkdirs()

        val tailBitmaps = prepareTransitionBitmaps(context, doc, forPreview = false)
        val composition =
          buildComposition(
            doc = doc,
            includeOverlays = true,
            forPreview = false,
            context = context,
            transitionBitmaps = tailBitmaps,
          )
        suspendCancellableCoroutine { continuation ->
          var progressJob: Job? = null
          val progressHolder = ProgressHolder()
          val transformer =
            Transformer.Builder(context)
              .setLooper(Looper.getMainLooper())
              .build()

          val listener =
            object : Transformer.Listener {
              override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                progressJob?.cancel()
                onProgress(100)
                if (continuation.isActive) {
                  continuation.resume(outputFile)
                }
              }

              override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException,
              ) {
                progressJob?.cancel()
                if (continuation.isActive) {
                  continuation.resumeWithException(exportException)
                }
              }
            }

          transformer.addListener(listener)
          transformer.start(composition, outputFile.absolutePath)

          progressJob =
            CoroutineScope(Dispatchers.Main.immediate).launch {
              while (isActive && continuation.isActive) {
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                  onProgress(progressHolder.progress.coerceIn(0, 99))
                }
                delay(150L)
              }
            }

          continuation.invokeOnCancellation {
            progressJob.cancel()
            runCatching { transformer.cancel() }
            runCatching { if (outputFile.exists()) outputFile.delete() }
          }
        }
      }
    }

  private fun parseMediaUri(uriString: String): Uri {
    return if (uriString.startsWith("/")) {
      Uri.fromFile(File(uriString))
    } else {
      Uri.parse(uriString)
    }
  }
}

@OptIn(UnstableApi::class)
private class ConstantSpeedProvider(private val speed: Float) : SpeedProvider {
  override fun getSpeed(timeUs: Long): Float = speed

  override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}

@OptIn(UnstableApi::class)
private class GainAudioProcessor(private val gain: Float) : BaseAudioProcessor() {

  override fun onConfigure(
    inputAudioFormat: AudioProcessor.AudioFormat,
  ): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
    }
    return inputAudioFormat
  }

  override fun isActive(): Boolean {
    return super.isActive() && abs(gain - 1.0f) >= 0.005f
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining <= 0) return

    val outBuffer = replaceOutputBuffer(remaining)
    if (gain <= 0.0005f) {
      inputBuffer.position(inputBuffer.limit())
      while (outBuffer.hasRemaining()) {
        outBuffer.put(0)
      }
      outBuffer.flip()
      return
    }

    while (inputBuffer.remaining() >= 2) {
      val sample = inputBuffer.short.toFloat() * gain
      val clamped = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
      outBuffer.putShort(clamped.toShort())
    }
    while (inputBuffer.hasRemaining()) {
      outBuffer.put(inputBuffer.get())
    }
    outBuffer.flip()
  }
}

@OptIn(UnstableApi::class)
private class GainEnvelopeAudioProcessor(
  private val baseGain: Float,
  private val durationMs: Long,
  private val fadeInMs: Long,
  private val fadeOutMs: Long,
) : BaseAudioProcessor() {

  private var sampleRateHz = 44_100
  private var channelCount = 2
  private var totalFrames = 1L
  private var fadeInFrames = 0L
  private var fadeOutFrames = 0L
  private var processedFrames = 0L

  override fun onConfigure(
    inputAudioFormat: AudioProcessor.AudioFormat,
  ): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
    }
    sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(1)
    channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
    totalFrames = ((durationMs.coerceAtLeast(1L) * sampleRateHz) / 1000L).coerceAtLeast(1L)
    fadeInFrames = ((fadeInMs.coerceAtLeast(0L) * sampleRateHz) / 1000L)
    fadeOutFrames = ((fadeOutMs.coerceAtLeast(0L) * sampleRateHz) / 1000L)
    return inputAudioFormat
  }

  override fun isActive(): Boolean {
    return super.isActive() && (fadeInMs > 0L || fadeOutMs > 0L || abs(baseGain - 1.0f) >= 0.005f)
  }

  override fun onFlush() {
    processedFrames = 0L
  }

  override fun onReset() {
    processedFrames = 0L
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining <= 0) return

    val outBuffer = replaceOutputBuffer(remaining)
    if (baseGain <= 0.0005f) {
      inputBuffer.position(inputBuffer.limit())
      while (outBuffer.hasRemaining()) {
        outBuffer.put(0)
      }
      outBuffer.flip()
      return
    }

    val bytesPerFrame = channelCount * 2
    while (inputBuffer.remaining() >= bytesPerFrame) {
      val frameIdx = processedFrames
      val inMult =
        if (fadeInFrames > 0L && frameIdx < fadeInFrames) {
          (frameIdx.toFloat() / fadeInFrames.toFloat()).coerceIn(0f, 1f)
        } else {
          1f
        }
      val framesLeft = (totalFrames - frameIdx).coerceAtLeast(0L)
      val outMult =
        if (fadeOutFrames > 0L && framesLeft < fadeOutFrames) {
          (framesLeft.toFloat() / fadeOutFrames.toFloat()).coerceIn(0f, 1f)
        } else {
          1f
        }
      val effGain = baseGain * inMult * outMult
      for (ch in 0 until channelCount) {
        val sample = inputBuffer.short.toFloat() * effGain
        val clamped = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        outBuffer.putShort(clamped.toShort())
      }
      processedFrames += 1L
    }
    while (inputBuffer.hasRemaining()) {
      outBuffer.put(inputBuffer.get())
    }
    outBuffer.flip()
  }
}

@OptIn(UnstableApi::class)
private class TimedCaptionsBitmapOverlay(
  private val captions: List<VideoCaptionOverlay>,
) : BitmapOverlay() {

  private var videoWidth = 1080
  private var videoHeight = 1920
  private val emptyBitmap: Bitmap by lazy {
    Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
  }
  private var cachedCaptions: List<VideoCaptionOverlay> = emptyList()
  private var cachedBitmap: Bitmap? = null

  override fun configure(videoSize: Size) {
    super.configure(videoSize)
    val maxDim = 1080f
    val rawW = videoSize.width.coerceAtLeast(1)
    val rawH = videoSize.height.coerceAtLeast(1)
    val scale = min(1f, maxDim / max(rawW, rawH).toFloat())
    val nextW = (rawW * scale).roundToInt().coerceAtLeast(16)
    val nextH = (rawH * scale).roundToInt().coerceAtLeast(16)
    if (nextW != videoWidth || nextH != videoHeight) {
      videoWidth = nextW
      videoHeight = nextH
      cachedCaptions = emptyList()
      cachedBitmap = null
    }
  }

  override fun getBitmap(presentationTimeUs: Long): Bitmap {
    val timeMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
    val active = captions.filter { it.isVisibleAt(timeMs) }
    if (active.isEmpty()) {
      return emptyBitmap
    }
    val existing = cachedBitmap
    if (existing != null && active == cachedCaptions && !existing.isRecycled) {
      return existing
    }

    val bmp = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    for (caption in active) {
      if (caption.text.isBlank()) continue
      val cx = caption.center.x * videoWidth
      val cy = caption.center.y * videoHeight
      val textSize =
        VideoCaptionLayoutSpec.resolveTextSizePx(
          stageWidthPx = videoWidth.toFloat(),
          stageHeightPx = videoHeight.toFloat(),
          fontScale = caption.fontScale,
        )
      textPaint.textSize = textSize
      textPaint.color = caption.colorArgb

      val maxTextW =
        VideoCaptionLayoutSpec.resolveMaxTextWidthPx(
          stageWidthPx = videoWidth.toFloat(),
          textSizePx = textSize,
        )
      val lines =
        VideoCaptionLayoutSpec.wrapLines(
          text = caption.text,
          maxTextWidthPx = maxTextW,
          measureWidth = { line -> textPaint.measureText(line) },
        )
      val lineHeight = textSize * VideoCaptionLayoutSpec.LINE_HEIGHT_MULTIPLIER
      val maxLineWidth = lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f
      val totalHeight = lineHeight * lines.size
      val padX = textSize * VideoCaptionLayoutSpec.PAD_X_RATIO
      val padY = textSize * VideoCaptionLayoutSpec.PAD_Y_RATIO
      val cornerRadius = textSize * VideoCaptionLayoutSpec.CORNER_RADIUS_RATIO
      val boxRect =
        RectF(
          -maxLineWidth / 2f - padX,
          -totalHeight / 2f - padY,
          maxLineWidth / 2f + padX,
          totalHeight / 2f + padY,
        )

      val textDrawX: Float
      when (caption.alignment) {
        VideoCaptionAlignment.START -> {
          textPaint.textAlign = Paint.Align.LEFT
          textDrawX = -maxLineWidth / 2f
        }
        VideoCaptionAlignment.CENTER -> {
          textPaint.textAlign = Paint.Align.CENTER
          textDrawX = 0f
        }
        VideoCaptionAlignment.END -> {
          textPaint.textAlign = Paint.Align.RIGHT
          textDrawX = maxLineWidth / 2f
        }
      }

      canvas.save()
      canvas.translate(cx, cy)
      if (abs(caption.rotationDegrees) > 0.01f) {
        canvas.rotate(caption.rotationDegrees)
      }

      if (caption.hasBackground) {
        val isDark = ColorUtils.calculateLuminance(caption.colorArgb) < 0.45
        bgPaint.color = if (isDark) 0xE6FFFFFF.toInt() else 0xCC111318.toInt()
        canvas.drawRoundRect(boxRect, cornerRadius, cornerRadius, bgPaint)
      }

      val fm = textPaint.fontMetrics
      val firstBaseline =
        -totalHeight / 2f - fm.ascent + (lineHeight - (fm.descent - fm.ascent)) / 2f
      lines.forEachIndexed { idx, line ->
        val baseline = firstBaseline + idx * lineHeight
        if (!caption.hasBackground) {
          val isDark = ColorUtils.calculateLuminance(caption.colorArgb) < 0.4
          textPaint.setShadowLayer(
            textSize * 0.14f,
            0f,
            textSize * 0.05f,
            if (isDark) 0xAAFFFFFF.toInt() else 0xAA000000.toInt(),
          )
        } else {
          textPaint.clearShadowLayer()
        }
        canvas.drawText(line, textDrawX, baseline, textPaint)
      }
      canvas.restore()
    }

    cachedCaptions = active
    cachedBitmap = bmp
    return bmp
  }
}

@OptIn(UnstableApi::class)
private class AdjustmentsGlEffect(
  private val adjustments: AdjustmentsState,
) : GlEffect {

  override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
    return !adjustments.hasChanges
  }

  override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
    return try {
      AdjustmentsShaderProgram(adjustments, useHdr)
    } catch (e: GlUtil.GlException) {
      throw VideoFrameProcessingException(e)
    }
  }
}

@OptIn(UnstableApi::class)
private class AdjustmentsShaderProgram(
  private val adjustments: AdjustmentsState,
  useHdr: Boolean,
) : BaseGlShaderProgram(useHdr, 1) {

  private val glProgram: GlProgram =
    GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
      setBufferAttribute(
        "aFramePosition",
        GlUtil.getNormalizedCoordinateBounds(),
        GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
      )
    }

  private var texelW = 1f / 1280f
  private var texelH = 1f / 720f

  override fun configure(inputWidth: Int, inputHeight: Int): Size {
    texelW = 1f / inputWidth.coerceAtLeast(1).toFloat()
    texelH = 1f / inputHeight.coerceAtLeast(1).toFloat()
    return Size(inputWidth, inputHeight)
  }

  override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
    try {
      glProgram.use()
      glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
      glProgram.setFloatsUniform("uTexelSize", floatArrayOf(texelW, texelH))
      glProgram.setFloatUniform("uExposure", adjustments.exposure / 100f)
      glProgram.setFloatUniform("uBrightness", adjustments.brightness / 100f)
      glProgram.setFloatUniform("uContrast", adjustments.contrast / 100f)
      glProgram.setFloatUniform("uSaturation", adjustments.saturation / 100f)
      glProgram.setFloatUniform("uVibrance", adjustments.vibrance / 100f)
      glProgram.setFloatUniform("uWarmth", adjustments.warmth / 100f)
      glProgram.setFloatUniform("uTint", adjustments.tint / 100f)
      glProgram.setFloatUniform("uHighlights", adjustments.highlights / 100f)
      glProgram.setFloatUniform("uShadows", adjustments.shadows / 100f)
      glProgram.setFloatUniform("uFade", (adjustments.fade / 100f).coerceIn(0f, 1f))
      glProgram.setFloatUniform("uSharpness", (adjustments.sharpness / 100f).coerceIn(0f, 1f))
      glProgram.setFloatUniform("uVignette", (adjustments.vignette / 100f).coerceIn(0f, 1f))
      glProgram.setFloatUniform("uDispersion", (adjustments.dispersion / 100f).coerceIn(0f, 1f))
      glProgram.setFloatUniform("uGrain", (adjustments.grain / 100f).coerceIn(0f, 1f))
      glProgram.setFloatUniform("uTimeSeed", ((presentationTimeUs / 1000L) % 997L) / 997f)
      glProgram.bindAttributesAndUniforms()
      GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
      GlUtil.checkGlError()
    } catch (e: GlUtil.GlException) {
      throw VideoFrameProcessingException(e)
    }
  }

  override fun release() {
    super.release()
    try {
      glProgram.delete()
    } catch (e: GlUtil.GlException) {
      throw VideoFrameProcessingException(e)
    }
  }

  companion object {
    private const val VERTEX_SHADER =
      """
      attribute vec4 aFramePosition;
      varying vec2 vTexSamplingCoord;
      void main() {
        gl_Position = aFramePosition;
        vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
      }
      """

    private const val FRAGMENT_SHADER =
      """
      precision mediump float;
      uniform sampler2D uTexSampler;
      uniform vec2 uTexelSize;
      uniform float uExposure;
      uniform float uBrightness;
      uniform float uContrast;
      uniform float uSaturation;
      uniform float uVibrance;
      uniform float uWarmth;
      uniform float uTint;
      uniform float uHighlights;
      uniform float uShadows;
      uniform float uFade;
      uniform float uSharpness;
      uniform float uVignette;
      uniform float uDispersion;
      uniform float uGrain;
      uniform float uTimeSeed;
      varying vec2 vTexSamplingCoord;

      float rand(vec2 co) {
        return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453);
      }

      void main() {
        vec2 uv = vTexSamplingCoord;
        vec4 centerSample = texture2D(uTexSampler, uv);
        vec3 rgb = centerSample.rgb;

        if (uDispersion > 0.005) {
          vec2 offset = (uv - 0.5) * uDispersion * 0.022;
          float rShift = texture2D(uTexSampler, clamp(uv - offset, 0.0, 1.0)).r;
          float bShift = texture2D(uTexSampler, clamp(uv + offset, 0.0, 1.0)).b;
          rgb = vec3(rShift, rgb.g, bShift);
        }

        if (uSharpness > 0.005) {
          vec3 nL = texture2D(uTexSampler, clamp(uv - vec2(uTexelSize.x, 0.0), 0.0, 1.0)).rgb;
          vec3 nR = texture2D(uTexSampler, clamp(uv + vec2(uTexelSize.x, 0.0), 0.0, 1.0)).rgb;
          vec3 nU = texture2D(uTexSampler, clamp(uv - vec2(0.0, uTexelSize.y), 0.0, 1.0)).rgb;
          vec3 nD = texture2D(uTexSampler, clamp(uv + vec2(0.0, uTexelSize.y), 0.0, 1.0)).rgb;
          vec3 avg = (nL + nR + nU + nD) * 0.25;
          rgb = rgb + (rgb - avg) * (uSharpness * 1.4);
        }

        if (abs(uExposure) > 0.005) {
          rgb *= pow(2.0, uExposure * 1.45);
        }

        rgb += uBrightness * 0.35;

        if (abs(uHighlights) > 0.005 || abs(uShadows) > 0.005) {
          float lum0 = clamp(dot(rgb, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
          float tonal = (uShadows * 0.42) * (1.0 - lum0) * (1.0 - lum0) + (uHighlights * 0.42) * lum0 * lum0;
          rgb += tonal;
        }

        if (abs(uContrast) > 0.005) {
          float cMult = uContrast >= 0.0 ? (1.0 + uContrast * 1.2) : (1.0 + uContrast * 0.72);
          rgb = (rgb - 0.5) * cMult + 0.5;
        }

        if (abs(uWarmth) > 0.005 || abs(uTint) > 0.005) {
          float w = uWarmth * 0.16;
          float t = uTint * 0.12;
          rgb += vec3(w + t * 0.8, w * 0.22 - t, -w + t * 0.8);
        }

        rgb = clamp(rgb, 0.0, 1.0);

        if (abs(uSaturation) > 0.005 || abs(uVibrance) > 0.005 || uFade > 0.005) {
          float lum = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
          float maxC = max(rgb.r, max(rgb.g, rgb.b));
          float minC = min(rgb.r, min(rgb.g, rgb.b));
          float curSat = maxC - minC;
          float effSat = max(0.0, (1.0 + uSaturation + uVibrance * 0.9 * (1.0 - curSat)) * (1.0 - uFade * 0.16));
          rgb = mix(vec3(lum), rgb, effSat);
        }

        if (uFade > 0.005) {
          float fadeFloor = uFade * 0.22;
          float fadeSpan = (1.0 - uFade * 0.06) - fadeFloor;
          rgb = fadeFloor + rgb * fadeSpan;
        }

        if (uVignette > 0.005) {
          float dist = length((uv - 0.5) * 2.0);
          float t = clamp((dist - 0.45) / 0.95, 0.0, 1.0);
          float smoothT = t * t * (3.0 - 2.0 * t);
          rgb *= 1.0 - uVignette * 0.82 * smoothT;
        }

        if (uGrain > 0.005) {
          float noise = (rand(uv + vec2(uTimeSeed, uTimeSeed * 0.37)) * 2.0 - 1.0) * (uGrain * 0.14);
          rgb += noise;
        }

        gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), centerSample.a);
      }
      """
  }
}

@OptIn(UnstableApi::class)
private class VideoTransitionGlEffect(
  private val windows: List<VideoTransitionWindow>,
  initialTailBitmaps: Map<Int, Bitmap> = emptyMap(),
  private val previewTimelineClockMs: AtomicLong? = null,
) : GlEffect {

  private val sharedTailBitmaps = ConcurrentHashMap<Int, Bitmap>().apply {
    putAll(initialTailBitmaps)
  }

  override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
    return windows.isEmpty()
  }

  override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
    return try {
      VideoTransitionShaderProgram(windows, sharedTailBitmaps, previewTimelineClockMs, useHdr)
    } catch (e: GlUtil.GlException) {
      throw VideoFrameProcessingException(e)
    }
  }
}

@OptIn(UnstableApi::class)
private class VideoTransitionShaderProgram(
  private val windows: List<VideoTransitionWindow>,
  private val sharedTailBitmaps: ConcurrentHashMap<Int, Bitmap>,
  private val previewTimelineClockMs: AtomicLong?,
  private val useHdr: Boolean,
) : BaseGlShaderProgram(useHdr, 1) {

  private val glProgram: GlProgram =
    GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
      setBufferAttribute(
        "aFramePosition",
        GlUtil.getNormalizedCoordinateBounds(),
        GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
      )
    }

  private var curWidth = 1280
  private var curHeight = 720
  private var tailTexId = 0
  private var tailFboId = 0
  private var tailTexWidth = 0
  private var tailTexHeight = 0
  private var capturedWindowIndex = -1

  override fun configure(inputWidth: Int, inputHeight: Int): Size {
    curWidth = inputWidth.coerceAtLeast(1)
    curHeight = inputHeight.coerceAtLeast(1)
    return Size(curWidth, curHeight)
  }

  private fun ensureTailFramebuffer() {
    if (tailTexId != 0 && tailFboId != 0 && tailTexWidth == curWidth && tailTexHeight == curHeight) {
      return
    }
    releaseTailFramebuffer()
    tailTexId = GlUtil.createTexture(curWidth, curHeight, useHdr)
    tailFboId = GlUtil.createFboForTexture(tailTexId)
    tailTexWidth = curWidth
    tailTexHeight = curHeight
    capturedWindowIndex = -1
  }

  private fun uploadTailBitmap(bmp: Bitmap) {
    releaseTailFramebuffer()
    val texIds = IntArray(1)
    GLES20.glGenTextures(1, texIds, 0)
    tailTexId = texIds[0]
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tailTexId)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    tailTexWidth = bmp.width
    tailTexHeight = bmp.height
    GlUtil.checkGlError()
  }

  private fun releaseTailFramebuffer() {
    if (tailFboId != 0) {
      runCatching { GlUtil.deleteFbo(tailFboId) }
      tailFboId = 0
    }
    if (tailTexId != 0) {
      runCatching { GlUtil.deleteTexture(tailTexId) }
      tailTexId = 0
    }
    tailTexWidth = 0
    tailTexHeight = 0
  }

  override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
    val clockMs = previewTimelineClockMs?.get()
    val timeMs =
      if (clockMs != null && clockMs >= 0L) {
        clockMs
      } else {
        presentationTimeUs / 1000L
      }

    try {
      // Capture outgoing frame into offscreen FBO when playing continuously right before a seam
      val captureWin =
        windows.firstOrNull { win ->
          win.type != VideoTransitionType.FADE_BLACK &&
            win.type != VideoTransitionType.FADE_WHITE &&
            timeMs >= (win.boundaryMs - 450L).coerceAtLeast(0L) &&
            timeMs < win.boundaryMs
        }

      if (captureWin != null) {
        val prevFbo = IntArray(1)
        val prevVp = IntArray(4)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, prevVp, 0)
        ensureTailFramebuffer()

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, tailFboId)
        GLES20.glViewport(0, 0, curWidth, curHeight)
        glProgram.use()
        glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        glProgram.setSamplerTexIdUniform("uTailSampler", inputTexId, 1)
        glProgram.setFloatUniform("uMode", 0f)
        glProgram.setFloatUniform("uProgress", 0f)
        glProgram.setFloatUniform("uHasTail", 0f)
        glProgram.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, prevFbo[0])
        GLES20.glViewport(prevVp[0], prevVp[1], prevVp[2], prevVp[3])
        capturedWindowIndex = captureWin.index
      }

      val activeWin = windows.firstOrNull { win -> timeMs in win.startMs..win.endMs }
      if (capturedWindowIndex >= 0 && activeWin == null && captureWin == null) {
        val capWinObj = windows.getOrNull(capturedWindowIndex)
        if (capWinObj == null || timeMs < capWinObj.boundaryMs - 500L || timeMs > capWinObj.endMs) {
          capturedWindowIndex = -1
        }
      }

      // If shader program was recreated at clip boundary or playback started inside transition,
      // upload pre-extracted outgoing frame bitmap into tailTexId so we never flash black.
      if (activeWin != null &&
        activeWin.type != VideoTransitionType.FADE_BLACK &&
        activeWin.type != VideoTransitionType.FADE_WHITE &&
        (capturedWindowIndex != activeWin.index || tailTexId == 0)
      ) {
        val fallbackBmp = sharedTailBitmaps[activeWin.index]
        if (fallbackBmp != null && !fallbackBmp.isRecycled) {
          uploadTailBitmap(fallbackBmp)
          capturedWindowIndex = activeWin.index
        }
      }

      val modeFloat: Float
      val rawProgress: Float
      if (activeWin != null) {
        val dur = activeWin.durationMs.coerceAtLeast(1L).toFloat()
        when (activeWin.type) {
          VideoTransitionType.NONE -> {
            modeFloat = 0f
            rawProgress = 0f
          }
          VideoTransitionType.CROSSFADE -> {
            modeFloat = 1f
            rawProgress = ((timeMs - activeWin.boundaryMs).toFloat() / dur).coerceIn(0f, 1f)
          }
          VideoTransitionType.SLIDE_LEFT -> {
            modeFloat = 2f
            rawProgress = ((timeMs - activeWin.boundaryMs).toFloat() / dur).coerceIn(0f, 1f)
          }
          VideoTransitionType.SLIDE_RIGHT -> {
            modeFloat = 3f
            rawProgress = ((timeMs - activeWin.boundaryMs).toFloat() / dur).coerceIn(0f, 1f)
          }
          VideoTransitionType.WIPE_LEFT -> {
            modeFloat = 4f
            rawProgress = ((timeMs - activeWin.boundaryMs).toFloat() / dur).coerceIn(0f, 1f)
          }
          VideoTransitionType.ZOOM_IN -> {
            modeFloat = 5f
            rawProgress = ((timeMs - activeWin.boundaryMs).toFloat() / dur).coerceIn(0f, 1f)
          }
          VideoTransitionType.FADE_BLACK -> {
            modeFloat = 6f
            val half = (dur * 0.5f).coerceAtLeast(1f)
            rawProgress =
              if (timeMs < activeWin.boundaryMs) {
                ((timeMs - activeWin.startMs).toFloat() / half).coerceIn(0f, 1f)
              } else {
                (1f - (timeMs - activeWin.boundaryMs).toFloat() / half).coerceIn(0f, 1f)
              }
          }
          VideoTransitionType.FADE_WHITE -> {
            modeFloat = 7f
            val half = (dur * 0.5f).coerceAtLeast(1f)
            rawProgress =
              if (timeMs < activeWin.boundaryMs) {
                ((timeMs - activeWin.startMs).toFloat() / half).coerceIn(0f, 1f)
              } else {
                (1f - (timeMs - activeWin.boundaryMs).toFloat() / half).coerceIn(0f, 1f)
              }
          }
        }
      } else {
        modeFloat = 0f
        rawProgress = 0f
      }

      val hasTail =
        if (activeWin != null && capturedWindowIndex == activeWin.index && tailTexId != 0) {
          1f
        } else {
          0f
        }
      val tailBindTex = if (hasTail > 0.5f) tailTexId else inputTexId

      glProgram.use()
      glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
      glProgram.setSamplerTexIdUniform("uTailSampler", tailBindTex, 1)
      glProgram.setFloatUniform("uMode", modeFloat)
      glProgram.setFloatUniform("uProgress", rawProgress)
      glProgram.setFloatUniform("uHasTail", hasTail)
      glProgram.bindAttributesAndUniforms()
      GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
      GlUtil.checkGlError()
    } catch (e: GlUtil.GlException) {
      throw VideoFrameProcessingException(e)
    }
  }

  override fun release() {
    super.release()
    releaseTailFramebuffer()
    try {
      glProgram.delete()
    } catch (e: GlUtil.GlException) {
      throw VideoFrameProcessingException(e)
    }
  }

  companion object {
    private const val VERTEX_SHADER =
      """
      attribute vec4 aFramePosition;
      varying vec2 vTexSamplingCoord;
      void main() {
        gl_Position = aFramePosition;
        vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
      }
      """

    private const val FRAGMENT_SHADER =
      """
      precision mediump float;
      uniform sampler2D uTexSampler;
      uniform sampler2D uTailSampler;
      uniform float uMode;
      uniform float uProgress;
      uniform float uHasTail;
      varying vec2 vTexSamplingCoord;

      float easeInOut(float t) {
        return t * t * (3.0 - 2.0 * t);
      }

      vec4 sampleTailOrDark(vec2 uv) {
        if (uHasTail > 0.5) {
          return texture2D(uTailSampler, clamp(uv, 0.0, 1.0));
        }
        return vec4(0.04, 0.05, 0.07, 1.0);
      }

      void main() {
        vec2 uv = vTexSamplingCoord;
        vec4 cur = texture2D(uTexSampler, uv);
        float e = easeInOut(clamp(uProgress, 0.0, 1.0));

        if (uMode < 0.5) {
          gl_FragColor = cur;
          return;
        }
        if (uMode < 1.5) {
          vec4 tail = sampleTailOrDark(uv);
          gl_FragColor = mix(tail, cur, e);
          return;
        }
        if (uMode < 2.5) {
          if (uv.x < 1.0 - e) {
            gl_FragColor = sampleTailOrDark(vec2(uv.x + e, uv.y));
          } else {
            gl_FragColor = texture2D(uTexSampler, clamp(vec2(uv.x - (1.0 - e), uv.y), 0.0, 1.0));
          }
          return;
        }
        if (uMode < 3.5) {
          if (uv.x > e) {
            gl_FragColor = sampleTailOrDark(vec2(uv.x - e, uv.y));
          } else {
            gl_FragColor = texture2D(uTexSampler, clamp(vec2(uv.x + (1.0 - e), uv.y), 0.0, 1.0));
          }
          return;
        }
        if (uMode < 4.5) {
          vec4 tail = sampleTailOrDark(uv);
          float mask = smoothstep(e - 0.04, e + 0.04, uv.x);
          gl_FragColor = mix(cur, tail, mask);
          return;
        }
        if (uMode < 5.5) {
          vec2 tailUv = (uv - 0.5) / (1.0 + 0.22 * e) + 0.5;
          vec2 curUv = (uv - 0.5) / (0.90 + 0.10 * e) + 0.5;
          vec4 tail = sampleTailOrDark(tailUv);
          vec4 zCur = texture2D(uTexSampler, clamp(curUv, 0.0, 1.0));
          gl_FragColor = mix(tail, zCur, e);
          return;
        }
        if (uMode < 6.5) {
          gl_FragColor = vec4(mix(cur.rgb, vec3(0.0), e), cur.a);
          return;
        }
        if (uMode < 7.5) {
          gl_FragColor = vec4(mix(cur.rgb, vec3(1.0), e), cur.a);
          return;
        }
        gl_FragColor = cur;
      }
      """
  }
}
