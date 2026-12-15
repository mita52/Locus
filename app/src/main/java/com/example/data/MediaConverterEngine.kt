package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.os.StatFs
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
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

@OptIn(UnstableApi::class)
internal object MediaConverterEngine {

  private const val MIN_HEADROOM_FLOOR_BYTES = 16L * 1024L * 1024L

  fun checkStorageHeadroom(targetDir: File, estimatedRequiredBytes: Long) {
    if (estimatedRequiredBytes <= 0L) return
    val existingDir = generateSequence(targetDir) { it.parentFile }.firstOrNull { it.exists() } ?: return
    val statAvail = runCatching { StatFs(existingDir.absolutePath).availableBytes }.getOrNull() ?: 0L
    val usable = runCatching { existingDir.usableSpace }.getOrNull() ?: 0L
    val avail = if (statAvail > 0L) statAvail else usable
    val required = max(estimatedRequiredBytes, MIN_HEADROOM_FLOOR_BYTES)
    if (avail < required) {
      throw IOException(
        "空き容量が不足しています（必要目安: ${FileFormatUtils.formatFileSize(required)} / 空き: ${FileFormatUtils.formatFileSize(avail)}）",
      )
    }
  }

  suspend fun convertVideoToMp4(
    context: Context,
    sourceItem: StorageItem,
    options: ConversionOptions,
    destFile: File,
    onProgress: (Int) -> Unit,
  ) {
    val meta = VideoEditorEngine.probeVideoMetadata(context, sourceItem.effectiveLocalPath)
    val videoEffects = mutableListOf<androidx.media3.common.Effect>()
    val heightCap = options.videoMaxHeightPx
    if (heightCap != null && heightCap > 0) {
      val currentH = min(meta.heightPx, meta.widthPx) // protect portrait & landscape
      val effectiveOutH =
        if (meta.heightPx > heightCap && currentH > heightCap) {
          // keep even alignment for MediaCodec
          (heightCap / 2) * 2
        } else {
          null
        }
      if (effectiveOutH != null && effectiveOutH >= 144) {
        videoEffects.add(Presentation.createForHeight(effectiveOutH))
      }
    }

    val mediaItem = MediaItem.fromUri(parseUri(sourceItem))
    val editedItem =
      EditedMediaItem.Builder(mediaItem)
        .setDurationUs(meta.durationMs.coerceAtLeast(250L) * 1000L)
        .setEffects(Effects(emptyList(), videoEffects))
        .build()

    val preferredVideoMime =
      if (options.videoUseHevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264

    val encoderFactory =
      DefaultEncoderFactory.Builder(context)
        .setEnableFallback(true)
        .setRequestedVideoEncoderSettings(
          VideoEncoderSettings.Builder()
            .setBitrate(resolveVideoBitrate(heightCap ?: meta.heightPx))
            .build(),
        )
        .setRequestedAudioEncoderSettings(
          AudioEncoderSettings.Builder()
            .setBitrate((options.audioBitrateKbps.coerceIn(64, 320)) * 1000)
            .build(),
        )
        .build()

    try {
      runTransformerSingleItem(
        context = context,
        editedItem = editedItem,
        outputFile = destFile,
        videoMimeType = preferredVideoMime,
        audioMimeType = MimeTypes.AUDIO_AAC,
        encoderFactory = encoderFactory,
        onProgress = onProgress,
      )
    } catch (e: Exception) {
      if (options.videoUseHevc) {
        // Fallback to universally supported H.264 if device lacks stable HEVC encoder
        runTransformerSingleItem(
          context = context,
          editedItem = editedItem,
          outputFile = destFile,
          videoMimeType = MimeTypes.VIDEO_H264,
          audioMimeType = MimeTypes.AUDIO_AAC,
          encoderFactory = encoderFactory,
          onProgress = onProgress,
        )
      } else {
        throw e
      }
    }
  }

  suspend fun convertToM4a(
    context: Context,
    sourceItem: StorageItem,
    isVideoSource: Boolean,
    options: ConversionOptions,
    destFile: File,
    onProgress: (Int) -> Unit,
  ) {
    val mediaItem = MediaItem.fromUri(parseUri(sourceItem))
    val builder = EditedMediaItem.Builder(mediaItem)
    if (isVideoSource) {
      builder.setRemoveVideo(true)
    }
    val editedItem = builder.build()

    val encoderFactory =
      DefaultEncoderFactory.Builder(context)
        .setEnableFallback(true)
        .setRequestedAudioEncoderSettings(
          AudioEncoderSettings.Builder()
            .setBitrate((options.audioBitrateKbps.coerceIn(64, 320)) * 1000)
            .build(),
        )
        .build()

    runTransformerSingleItem(
      context = context,
      editedItem = editedItem,
      outputFile = destFile,
      videoMimeType = null,
      audioMimeType = MimeTypes.AUDIO_AAC,
      encoderFactory = encoderFactory,
      onProgress = onProgress,
    )
  }

  suspend fun convertToWav(
    context: Context,
    sourceItem: StorageItem,
    destFile: File,
    onProgress: (Int) -> Unit,
  ) = withContext(Dispatchers.IO) {
    if (destFile.exists()) destFile.delete()
    destFile.parentFile?.mkdirs()

    val tempPcm = File.createTempFile("locus_pcm_", ".raw", context.cacheDir)
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
      setExtractorSource(context, extractor, sourceItem)
      var audioTrackIndex = -1
      var trackFormat: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val fmt = extractor.getTrackFormat(i)
        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime.startsWith("audio/")) {
          audioTrackIndex = i
          trackFormat = fmt
          break
        }
      }
      if (audioTrackIndex < 0 || trackFormat == null) {
        throw IOException("音声トラックが見つかりませんでした: ${sourceItem.displayName}")
      }
      extractor.selectTrack(audioTrackIndex)
      val mime = trackFormat.getString(MediaFormat.KEY_MIME)
        ?: throw IOException("音声コーデック情報を取得できませんでした")
      val durationUs =
        if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
          trackFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
        } else {
          0L
        }
      var sampleRate =
        if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
          trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
        } else {
          44100
        }
      var channelCount =
        if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
          trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
        } else {
          2
        }

      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(trackFormat, null, null, 0)
      codec.start()

      val bufferInfo = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false
      var totalPcmBytes = 0L

      FileOutputStream(tempPcm).use { pcmOut ->
        while (!outputDone) {
          if (!inputDone) {
            val inIdx = codec.dequeueInputBuffer(10_000L)
            if (inIdx >= 0) {
              val inBuf = codec.getInputBuffer(inIdx)
              if (inBuf != null) {
                val sampleSize = extractor.readSampleData(inBuf, 0)
                if (sampleSize < 0) {
                  codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                  inputDone = true
                } else {
                  val sampleTime = extractor.sampleTime.coerceAtLeast(0L)
                  codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                  if (durationUs > 0L) {
                    val pct = ((sampleTime.toDouble() / durationUs.toDouble()) * 85.0).roundToInt().coerceIn(0, 85)
                    onProgress(pct)
                  }
                  extractor.advance()
                }
              }
            }
          }

          val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
          when {
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              val outFmt = codec.outputFormat
              if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
              }
              if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
              }
            }
            outIdx >= 0 -> {
              val outBuf = codec.getOutputBuffer(outIdx)
              if (outBuf != null && bufferInfo.size > 0) {
                val chunk = ByteArray(bufferInfo.size)
                outBuf.position(bufferInfo.offset)
                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                outBuf.get(chunk)
                pcmOut.write(chunk)
                totalPcmBytes += chunk.size
              }
              codec.releaseOutputBuffer(outIdx, false)
              if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                outputDone = true
              }
            }
          }
        }
        pcmOut.flush()
      }

      if (totalPcmBytes <= 0L) {
        throw IOException("音声PCMデータをデコードできませんでした")
      }

      onProgress(90)
      writeWavFromRawPcm(
        rawPcmFile = tempPcm,
        destWavFile = destFile,
        sampleRate = sampleRate,
        channelCount = channelCount,
        bitsPerSample = 16,
      )
      onProgress(100)
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
      runCatching { if (tempPcm.exists()) tempPcm.delete() }
    }
  }

  internal fun writeWavFromRawPcm(
    rawPcmFile: File,
    destWavFile: File,
    sampleRate: Int,
    channelCount: Int,
    bitsPerSample: Int = 16,
  ) {
    val pcmLen = rawPcmFile.length().coerceAtMost(0xFFFFFFFFL - 36L)
    val header = buildWavHeader(pcmLen.toInt(), sampleRate, channelCount, bitsPerSample)
    destWavFile.parentFile?.mkdirs()
    FileInputStream(rawPcmFile).use { input ->
      FileOutputStream(destWavFile).use { out ->
        out.write(header)
        val buf = ByteArray(64 * 1024)
        var remaining = pcmLen
        while (remaining > 0L) {
          val toRead = min(remaining, buf.size.toLong()).toInt()
          val read = input.read(buf, 0, toRead)
          if (read <= 0) break
          out.write(buf, 0, read)
          remaining -= read
        }
        out.flush()
      }
    }
  }

  internal fun buildWavHeader(
    pcmByteCount: Int,
    sampleRate: Int,
    channelCount: Int,
    bitsPerSample: Int = 16,
  ): ByteArray {
    val byteRate = sampleRate * channelCount * (bitsPerSample / 8)
    val blockAlign = (channelCount * (bitsPerSample / 8)).toShort()
    return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
      put("RIFF".toByteArray(Charsets.US_ASCII))
      putInt(36 + pcmByteCount)
      put("WAVE".toByteArray(Charsets.US_ASCII))
      put("fmt ".toByteArray(Charsets.US_ASCII))
      putInt(16)
      putShort(1) // PCM
      putShort(channelCount.toShort())
      putInt(sampleRate)
      putInt(byteRate)
      putShort(blockAlign)
      putShort(bitsPerSample.toShort())
      put("data".toByteArray(Charsets.US_ASCII))
      putInt(pcmByteCount)
    }.array()
  }

  suspend fun extractVideoFrames(
    context: Context,
    videoItem: StorageItem,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    outputDir: File,
    singleFileDest: File?,
    onProgress: (Int) -> Unit,
  ): List<File> = withContext(Dispatchers.IO) {
    if (targetFormat != ConversionTargetFormat.JPG && targetFormat != ConversionTargetFormat.PNG) {
      throw IllegalArgumentException("動画フレーム抽出はJPGまたはPNGに対応しています")
    }
    val retriever = MediaMetadataRetriever()
    val written = mutableListOf<File>()
    try {
      setRetrieverSource(context, retriever, videoItem)
      val durationMs =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
          ?.toLongOrNull()
          ?.coerceAtLeast(500L) ?: 5_000L

      val frameCount = options.videoFrameMode.frameCount.coerceAtLeast(1)
      val timestampsUs =
        if (frameCount == 1) {
          listOf((durationMs * 0.2f).toLong().coerceIn(0L, durationMs) * 1000L)
        } else {
          outputDir.mkdirs()
          (0 until frameCount).map { idx ->
            val ratio = (idx + 0.5f) / frameCount.toFloat()
            (durationMs * ratio).toLong().coerceIn(0L, durationMs) * 1000L
          }
        }

      timestampsUs.forEachIndexed { idx, timeUs ->
        val rawFrame =
          retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: retriever.getFrameAtTime(0L)
            ?: throw IOException("動画フレームを取得できませんでした")

        var scaled: Bitmap? = null
        try {
          val maxDim = options.imageMaxDimensionPx
          val outBitmap =
            if (maxDim != null && maxDim > 0 && max(rawFrame.width, rawFrame.height) > maxDim) {
              val s = maxDim.toFloat() / max(rawFrame.width, rawFrame.height).toFloat()
              Bitmap.createScaledBitmap(
                rawFrame,
                (rawFrame.width * s).roundToInt().coerceAtLeast(1),
                (rawFrame.height * s).roundToInt().coerceAtLeast(1),
                true,
              ).also { scaled = it }
            } else {
              rawFrame
            }

          val outFile =
            if (frameCount == 1 && singleFileDest != null) {
              singleFileDest.also { it.parentFile?.mkdirs() }
            } else {
              val name = String.format(Locale.US, "frame_%02d.%s", idx + 1, targetFormat.extension)
              File(outputDir, name)
            }

          FileOutputStream(outFile).use { fos ->
            val fmt =
              if (targetFormat == ConversionTargetFormat.PNG) Bitmap.CompressFormat.PNG
              else Bitmap.CompressFormat.JPEG
            val quality = if (targetFormat == ConversionTargetFormat.PNG) 100 else options.imageQuality.coerceIn(10, 100)
            val opaque =
              if (targetFormat == ConversionTargetFormat.JPG && outBitmap.hasAlpha()) {
                val bg = Bitmap.createBitmap(outBitmap.width, outBitmap.height, Bitmap.Config.ARGB_8888)
                Canvas(bg).apply {
                  drawColor(Color.BLACK)
                  drawBitmap(outBitmap, 0f, 0f, null)
                }
                bg
              } else {
                outBitmap
              }
            try {
              if (!opaque.compress(fmt, quality, fos)) {
                throw IOException("フレーム画像の保存に失敗しました")
              }
            } finally {
              if (opaque !== outBitmap) opaque.recycle()
            }
            fos.flush()
          }
          written.add(outFile)
        } finally {
          if (scaled != null && scaled !== rawFrame) scaled?.recycle()
          rawFrame.recycle()
        }
        onProgress((((idx + 1).toFloat() / timestampsUs.size.toFloat()) * 100f).roundToInt())
      }
    } finally {
      runCatching { retriever.release() }
    }
    written
  }

  private suspend fun runTransformerSingleItem(
    context: Context,
    editedItem: EditedMediaItem,
    outputFile: File,
    videoMimeType: String?,
    audioMimeType: String?,
    encoderFactory: DefaultEncoderFactory,
    onProgress: (Int) -> Unit,
  ): File = withContext(Dispatchers.Main.immediate) {
    if (outputFile.exists()) outputFile.delete()
    outputFile.parentFile?.mkdirs()

    suspendCancellableCoroutine { continuation ->
      var progressJob: Job? = null
      val progressHolder = ProgressHolder()
      val builder =
        Transformer.Builder(context)
          .setLooper(Looper.getMainLooper())
          .setEncoderFactory(encoderFactory)
      if (!videoMimeType.isNullOrBlank()) {
        builder.setVideoMimeType(videoMimeType)
      }
      if (!audioMimeType.isNullOrBlank()) {
        builder.setAudioMimeType(audioMimeType)
      }
      val transformer = builder.build()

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
            runCatching { if (outputFile.exists()) outputFile.delete() }
            if (continuation.isActive) {
              continuation.resumeWithException(exportException)
            }
          }
        }

      transformer.addListener(listener)
      transformer.start(editedItem, outputFile.absolutePath)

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

  private fun resolveVideoBitrate(heightPx: Int): Int =
    when {
      heightPx >= 2000 -> 14_000_000
      heightPx >= 1000 -> 6_500_000
      heightPx >= 700 -> 3_500_000
      else -> 1_800_000
    }

  private fun parseUri(item: StorageItem): Uri {
    val targetPath = item.effectiveLocalPath
    return if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true) || targetPath.startsWith("file://", ignoreCase = true)) {
      Uri.parse(targetPath)
    } else {
      Uri.fromFile(File(targetPath))
    }
  }

  private fun setExtractorSource(context: Context, extractor: MediaExtractor, item: StorageItem) {
    val targetPath = item.effectiveLocalPath
    if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true) || targetPath.startsWith("file://", ignoreCase = true)) {
      val uri = Uri.parse(targetPath)
      val directOk = runCatching { extractor.setDataSource(context, uri, null) }.isSuccess
      if (!directOk) {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
          if (afd.declaredLength >= 0L) {
            extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
          } else {
            extractor.setDataSource(afd.fileDescriptor)
          }
        } ?: throw IOException("音声ファイルを開けませんでした")
      }
    } else {
      extractor.setDataSource(targetPath)
    }
  }

  private fun setRetrieverSource(context: Context, retriever: MediaMetadataRetriever, item: StorageItem) {
    val targetPath = item.effectiveLocalPath
    if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true) || targetPath.startsWith("file://", ignoreCase = true)) {
      val uri = Uri.parse(targetPath)
      val directOk = runCatching { retriever.setDataSource(context, uri) }.isSuccess
      if (!directOk) {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
          if (afd.declaredLength >= 0L) {
            retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
          } else {
            retriever.setDataSource(afd.fileDescriptor)
          }
        } ?: throw IOException("動画ファイルを開けませんでした")
      }
    } else {
      retriever.setDataSource(targetPath)
    }
  }
}
