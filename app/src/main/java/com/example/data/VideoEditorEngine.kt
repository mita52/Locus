package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import android.os.Build
import android.os.Looper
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
import java.nio.ByteBuffer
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

@OptIn(UnstableApi::class)
object VideoEditorEngine {

  private val thumbnailCacheLock = Any()
  private val thumbnailStripCache = LinkedHashMap<String, List<Bitmap>>(16, 0.75f, true)
  private const val MAX_CACHED_STRIPS = 12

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

  suspend fun probeAudioDurationMs(
    context: Context,
    uriString: String,
    fallbackDurationMs: Long = 10_000L,
  ): Long =
    withContext(Dispatchers.IO) {
      if (isRobolectricEnvironment()) {
        return@withContext fallbackDurationMs.coerceAtLeast(1_000L)
      }
      val retriever = MediaMetadataRetriever()
      try {
        setRetrieverDataSource(context, retriever, uriString)
        retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
          ?.toLongOrNull()
          ?.coerceAtLeast(250L) ?: fallbackDurationMs.coerceAtLeast(1_000L)
      } catch (_: Throwable) {
        fallbackDurationMs.coerceAtLeast(1_000L)
      } finally {
        runCatching { retriever.release() }
      }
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
      retriever.setDataSource(context, Uri.parse(uriString))
    } else {
      retriever.setDataSource(uriString)
    }
  }

  fun isRobolectricEnvironment(): Boolean {
    return Build.FINGERPRINT.contains("robolectric", ignoreCase = true)
  }

  fun requiresCompositionPlayer(doc: VideoEditorDocumentState): Boolean {
    if (doc.clips.size > 1) return true
    if (doc.audioClips.isNotEmpty()) return true
    if (doc.aspectRatio != VideoAspectRatio.ORIGINAL) return true
    if (doc.adjustments.hasChanges) return true
    return doc.clips.any { clip ->
      !clip.cropRect.isFull ||
        (clip.rotationQuarterTurns % 4) != 0 ||
        clip.flipHorizontal
    }
  }

  fun buildComposition(
    doc: VideoEditorDocumentState,
    includeOverlays: Boolean = true,
    forPreview: Boolean = false,
  ): Composition {
    val videoItems =
      doc.clips.map { clip ->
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

        if (clip.flipHorizontal) {
          videoEffects.add(
            ScaleAndRotateTransformation.Builder()
              .setScale(-1f, 1f)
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
        if (abs(effectiveVolume - 1.0f) >= 0.005f) {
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
      val audioSeqBuilder = buildAudioSequenceBuilder(doc, allowGaps = !forPreview)
      if (audioSeqBuilder != null) {
        sequences.add(audioSeqBuilder.build())
      }
    }

    val compositionVideoEffects = mutableListOf<Effect>()
    doc.aspectRatio.ratio?.let { targetRatio ->
      compositionVideoEffects.add(
        Presentation.createForAspectRatio(targetRatio, Presentation.LAYOUT_SCALE_TO_FIT),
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
    if (doc.audioClips.isNotEmpty()) {
      builder.experimentalSetForceAudioTrack(true)
    }
    return builder.build()
  }

  private fun buildAudioSequenceBuilder(
    doc: VideoEditorDocumentState,
    allowGaps: Boolean = true,
  ): EditedMediaItemSequence.Builder? {
    val maxTimelineMs = doc.totalDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
    val sorted = doc.audioClips.sortedBy { it.timelineStartMs }
    val seqBuilder = EditedMediaItemSequence.Builder()
    var cursorUs = 0L
    var addedAny = false

    for (audio in sorted) {
      val safeDurMs = audio.sourceDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
      val desiredStartUs = (audio.timelineStartMs.coerceAtLeast(0L) * 1000L)
      if (desiredStartUs >= maxTimelineMs * 1000L) continue

      if (desiredStartUs > cursorUs) {
        if (allowGaps) {
          seqBuilder.addGap(desiredStartUs - cursorUs)
        }
        cursorUs = desiredStartUs
      }

      val overlapSkipMs = ((cursorUs - desiredStartUs) / 1000L).coerceAtLeast(0L)
      val trimStartMs = (audio.trimStartMs + overlapSkipMs).coerceIn(0L, safeDurMs)
      val maxEndByVideoTimeline =
        trimStartMs + ((maxTimelineMs * 1000L - cursorUs) / 1000L).coerceAtLeast(0L)
      val trimEndMs = min(audio.trimEndMs, min(safeDurMs, maxEndByVideoTimeline))
      if (trimEndMs - trimStartMs < 100L) continue

      val mediaItem =
        MediaItem.Builder()
          .setUri(parseMediaUri(audio.uriString))
          .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
              .setStartPositionMs(trimStartMs)
              .setEndPositionMs(trimEndMs)
              .build(),
          )
          .build()

      val gain = if (doc.isMasterMuted || audio.isMuted) 0f else audio.volume
      val processors =
        if (abs(gain - 1.0f) >= 0.005f) {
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
      cursorUs += (trimEndMs - trimStartMs) * 1000L
      addedAny = true
    }

    return if (addedAny) seqBuilder else null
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

        val composition = buildComposition(doc, includeOverlays = true)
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
private class TimedCaptionsBitmapOverlay(
  private val captions: List<VideoCaptionOverlay>,
) : BitmapOverlay() {

  private var videoWidth = 1080
  private var videoHeight = 1920
  private val emptyBitmap: Bitmap by lazy {
    Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
  }
  private var cachedIds: List<Long> = emptyList()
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
      cachedIds = emptyList()
      cachedBitmap = null
    }
  }

  override fun getBitmap(presentationTimeUs: Long): Bitmap {
    val timeMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
    val active = captions.filter { it.isVisibleAt(timeMs) }
    if (active.isEmpty()) {
      return emptyBitmap
    }
    val activeIds = active.map { it.id }
    val existing = cachedBitmap
    if (existing != null && activeIds == cachedIds && !existing.isRecycled) {
      return existing
    }

    val bmp = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val baseSize = min(videoWidth, videoHeight) * 0.06f
    val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
      }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    for (caption in active) {
      if (caption.text.isBlank()) continue
      val cx = caption.center.x * videoWidth
      val cy = caption.center.y * videoHeight
      val textSize = (baseSize * caption.fontScale).coerceIn(14f, baseSize * 3f)
      textPaint.textSize = textSize
      textPaint.color = caption.colorArgb

      val lines = caption.text.split("\n")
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

      if (caption.hasBackground) {
        val isDark = ColorUtils.calculateLuminance(caption.colorArgb) < 0.45
        bgPaint.color = if (isDark) 0xE6FFFFFF.toInt() else 0xCC111318.toInt()
        canvas.drawRoundRect(boxRect, textSize * 0.4f, textSize * 0.4f, bgPaint)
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
        canvas.drawText(line, 0f, baseline, textPaint)
      }
      canvas.restore()
    }

    cachedIds = activeIds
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
