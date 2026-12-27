package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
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
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
internal object MediaConverterEngine {

  private const val MIN_HEADROOM_FLOOR_BYTES = 16L * 1024L * 1024L
  private const val MAX_CODEC_IDLE_RETRIES = 300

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
    val meta = VideoEditorEngine.probeVideoMetadata(context, sourceItem.path)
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
    } catch (ce: CancellationException) {
      throw ce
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

  private data class DecodedPcmTrack(
    val sampleRate: Int,
    val channelCount: Int,
    val totalFrames: Long,
  )

  suspend fun convertToWav(
    context: Context,
    sourceItem: StorageItem,
    destFile: File,
    onProgress: (Int) -> Unit,
  ) = withContext(Dispatchers.IO) {
    if (destFile.exists()) destFile.delete()
    destFile.parentFile?.mkdirs()

    val tempPcm = File.createTempFile("locus_pcm_", ".raw", context.cacheDir)
    val tempDownmixed = File.createTempFile("locus_pcm_mix_", ".raw", context.cacheDir)
    val jobContext = currentCoroutineContext()
    try {
      val decoded =
        decodeAudioToRawPcm(
          context = context,
          sourceItem = sourceItem,
          destRawPcm = tempPcm,
          progressStart = 0,
          progressEnd = 85,
          checkActive = { jobContext.ensureActive() },
          onProgress = onProgress,
        )
      jobContext.ensureActive()
      onProgress(90)
      val outChannels = decoded.channelCount.coerceIn(1, 2)
      val pcmToWrite =
        if (decoded.channelCount != outChannels) {
          FileOutputStream(tempDownmixed).use { out ->
            resamplePcm16Streaming(
              rawPcmFile = tempPcm,
              srcRate = decoded.sampleRate,
              srcChannels = decoded.channelCount,
              dstRate = decoded.sampleRate,
              dstChannels = outChannels,
            ) { bytes, byteCount, _ ->
              jobContext.ensureActive()
              out.write(bytes, 0, byteCount)
            }
          }
          tempDownmixed
        } else {
          tempPcm
        }
      writeWavFromRawPcm(
        rawPcmFile = pcmToWrite,
        destWavFile = destFile,
        sampleRate = decoded.sampleRate,
        channelCount = outChannels,
        bitsPerSample = 16,
      )
      onProgress(100)
    } finally {
      runCatching { if (tempPcm.exists()) tempPcm.delete() }
      runCatching { if (tempDownmixed.exists()) tempDownmixed.delete() }
    }
  }

  suspend fun convertToOggOpus(
    context: Context,
    sourceItem: StorageItem,
    options: ConversionOptions,
    destFile: File,
    onProgress: (Int) -> Unit,
  ) = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      throw UnsupportedOperationException("Opus / OGG形式への変換はAndroid 10以降に対応しています")
    }
    if (destFile.exists()) destFile.delete()
    destFile.parentFile?.mkdirs()

    val tempPcm = File.createTempFile("locus_opus_pcm_", ".raw", context.cacheDir)
    val jobContext = currentCoroutineContext()
    var encoder: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    try {
      val decoded =
        decodeAudioToRawPcm(
          context = context,
          sourceItem = sourceItem,
          destRawPcm = tempPcm,
          progressStart = 0,
          progressEnd = 55,
          checkActive = { jobContext.ensureActive() },
          onProgress = onProgress,
        )

      val dstRate = 48_000
      val dstChannels = decoded.channelCount.coerceIn(1, 2)
      val bitrateBps = options.audioBitrateKbps.coerceIn(32, 320) * 1000
      val expectedDstFrames =
        ((decoded.totalFrames.toDouble() * dstRate.toDouble()) / decoded.sampleRate.toDouble())
          .roundToLong()
          .coerceAtLeast(1L)

      val format =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, dstRate, dstChannels).apply {
          setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
      encoder =
        try {
          MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        } catch (e: Exception) {
          throw IOException("この端末ではOpusエンコーダを利用できません: ${e.localizedMessage ?: "非対応"}")
        }
      encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()

      muxer = MediaMuxer(destFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
      var trackIndex = -1
      var lastWrittenPtsUs = 0L
      val bufferInfo = MediaCodec.BufferInfo()

      fun drainEncoder(endOfStream: Boolean): Boolean {
        val activeEncoder = encoder ?: return true
        val activeMuxer = muxer ?: return true
        var idleRetries = 0
        while (true) {
          jobContext.ensureActive()
          val outIdx = activeEncoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
          when {
            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
              if (!endOfStream) return false
              idleRetries++
              if (idleRetries >= MAX_CODEC_IDLE_RETRIES) return false
            }
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              if (muxerStarted) continue
              trackIndex = activeMuxer.addTrack(activeEncoder.outputFormat)
              activeMuxer.start()
              muxerStarted = true
            }
            outIdx >= 0 -> {
              val outBuf = activeEncoder.getOutputBuffer(outIdx)
              val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
              if (outBuf != null && bufferInfo.size > 0 && !isConfig && muxerStarted && trackIndex >= 0) {
                outBuf.position(bufferInfo.offset)
                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                val safePts = max(lastWrittenPtsUs, bufferInfo.presentationTimeUs)
                bufferInfo.presentationTimeUs = safePts
                lastWrittenPtsUs = safePts
                activeMuxer.writeSampleData(trackIndex, outBuf, bufferInfo)
              }
              activeEncoder.releaseOutputBuffer(outIdx, false)
              if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                return true
              }
            }
          }
        }
      }

      val activeEncoder = encoder
      var framesFedBefore = 0L
      val frameBytes = dstChannels * 2
      resamplePcm16Streaming(
        rawPcmFile = tempPcm,
        srcRate = decoded.sampleRate,
        srcChannels = decoded.channelCount,
        dstRate = dstRate,
        dstChannels = dstChannels,
        chunkFrames = 960,
      ) { chunkBytes, chunkByteCount, totalFramesSoFar ->
        var offset = 0
        while (offset < chunkByteCount) {
          jobContext.ensureActive()
          val inIdx = activeEncoder.dequeueInputBuffer(10_000L)
          if (inIdx >= 0) {
            val inBuf = activeEncoder.getInputBuffer(inIdx)
            if (inBuf != null) {
              inBuf.clear()
              val toWrite = min(inBuf.remaining(), chunkByteCount - offset)
              val alignedWrite = (toWrite / frameBytes) * frameBytes
              val actualWrite = if (alignedWrite > 0) alignedWrite else min(inBuf.remaining(), chunkByteCount - offset)
              inBuf.put(chunkBytes, offset, actualWrite)
              val ptsUs = (framesFedBefore * 1_000_000L) / dstRate.toLong()
              activeEncoder.queueInputBuffer(inIdx, 0, actualWrite, ptsUs, 0)
              framesFedBefore += (actualWrite / frameBytes).toLong()
              offset += actualWrite
            }
          }
          drainEncoder(endOfStream = false)
        }
        val pct = 55 + ((totalFramesSoFar.toDouble() / expectedDstFrames.toDouble()) * 42.0).roundToInt().coerceIn(0, 42)
        onProgress(pct)
      }

      var eosQueued = false
      var eosRetries = 0
      while (!eosQueued) {
        jobContext.ensureActive()
        val inIdx = encoder.dequeueInputBuffer(10_000L)
        if (inIdx >= 0) {
          val ptsUs = (framesFedBefore * 1_000_000L) / dstRate.toLong()
          encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
          eosQueued = true
        } else {
          drainEncoder(endOfStream = false)
          eosRetries++
          if (eosRetries >= MAX_CODEC_IDLE_RETRIES) {
            throw IOException("Opusエンコーダの終了処理がタイムアウトしました")
          }
        }
      }
      drainEncoder(endOfStream = true)
      if (!muxerStarted || !destFile.exists() || destFile.length() == 0L) {
        throw IOException("Opus / OGGファイルの出力に失敗しました")
      }
      onProgress(100)
    } catch (e: Exception) {
      runCatching { if (destFile.exists()) destFile.delete() }
      throw e
    } finally {
      runCatching { if (muxerStarted) muxer?.stop() }
      runCatching { muxer?.release() }
      runCatching { encoder?.stop() }
      runCatching { encoder?.release() }
      runCatching { if (tempPcm.exists()) tempPcm.delete() }
    }
  }

  suspend fun convertToFlac(
    context: Context,
    sourceItem: StorageItem,
    destFile: File,
    onProgress: (Int) -> Unit,
  ) = withContext(Dispatchers.IO) {
    if (destFile.exists()) destFile.delete()
    destFile.parentFile?.mkdirs()

    val tempPcm = File.createTempFile("locus_flac_pcm_", ".raw", context.cacheDir)
    val jobContext = currentCoroutineContext()
    var encoder: MediaCodec? = null
    try {
      val decoded =
        decodeAudioToRawPcm(
          context = context,
          sourceItem = sourceItem,
          destRawPcm = tempPcm,
          progressStart = 0,
          progressEnd = 55,
          checkActive = { jobContext.ensureActive() },
          onProgress = onProgress,
        )

      val dstRate = if (decoded.sampleRate in 8000..96000) decoded.sampleRate else 48_000
      val dstChannels = decoded.channelCount.coerceIn(1, 2)
      val expectedDstFrames =
        ((decoded.totalFrames.toDouble() * dstRate.toDouble()) / decoded.sampleRate.toDouble())
          .roundToLong()
          .coerceAtLeast(1L)

      val format =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_FLAC, dstRate, dstChannels).apply {
          setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
      encoder =
        try {
          MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_FLAC)
        } catch (e: Exception) {
          throw IOException("この端末ではFLACエンコーダを利用できません: ${e.localizedMessage ?: "非対応"}")
        }
      encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()

      val bufferInfo = MediaCodec.BufferInfo()
      var headerWritten = false
      var totalFramesFed = 0L

      FileOutputStream(destFile).use { flacOut ->
        fun writeHeaderIfNeeded(csdBytes: ByteArray) {
          if (headerWritten || csdBytes.isEmpty()) return
          val startsWithMagic =
            csdBytes.size >= 4 &&
              csdBytes[0] == 'f'.code.toByte() &&
              csdBytes[1] == 'L'.code.toByte() &&
              csdBytes[2] == 'a'.code.toByte() &&
              csdBytes[3] == 'C'.code.toByte()
          if (startsWithMagic) {
            flacOut.write(csdBytes)
          } else if (csdBytes.size == 34) {
            flacOut.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(), 0x80.toByte(), 0x00, 0x00, 0x22))
            flacOut.write(csdBytes)
          } else {
            flacOut.write(csdBytes)
          }
          headerWritten = true
        }

        fun drainEncoder(endOfStream: Boolean): Boolean {
          val activeEncoder = encoder ?: return true
          var idleRetries = 0
          while (true) {
            jobContext.ensureActive()
            val outIdx = activeEncoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
              outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                if (!endOfStream) return false
                idleRetries++
                if (idleRetries >= MAX_CODEC_IDLE_RETRIES) return false
              }
              outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                val outFmt = activeEncoder.outputFormat
                if (!headerWritten && outFmt.containsKey("csd-0")) {
                  outFmt.getByteBuffer("csd-0")?.let { csd ->
                    val arr = ByteArray(csd.remaining())
                    csd.get(arr)
                    csd.rewind()
                    writeHeaderIfNeeded(arr)
                  }
                }
              }
              outIdx >= 0 -> {
                val outBuf = activeEncoder.getOutputBuffer(outIdx)
                if (outBuf != null && bufferInfo.size > 0) {
                  val chunk = ByteArray(bufferInfo.size)
                  outBuf.position(bufferInfo.offset)
                  outBuf.limit(bufferInfo.offset + bufferInfo.size)
                  outBuf.get(chunk)
                  val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                  if (isConfig) {
                    writeHeaderIfNeeded(chunk)
                  } else {
                    flacOut.write(chunk)
                  }
                }
                activeEncoder.releaseOutputBuffer(outIdx, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                  return true
                }
              }
            }
          }
        }

        val activeEncoder = encoder
        val frameBytes = dstChannels * 2
        resamplePcm16Streaming(
          rawPcmFile = tempPcm,
          srcRate = decoded.sampleRate,
          srcChannels = decoded.channelCount,
          dstRate = dstRate,
          dstChannels = dstChannels,
          chunkFrames = 2048,
        ) { chunkBytes, chunkByteCount, totalFramesSoFar ->
          var offset = 0
          while (offset < chunkByteCount) {
            jobContext.ensureActive()
            val inIdx = activeEncoder.dequeueInputBuffer(10_000L)
            if (inIdx >= 0) {
              val inBuf = activeEncoder.getInputBuffer(inIdx)
              if (inBuf != null) {
                inBuf.clear()
                val toWrite = min(inBuf.remaining(), chunkByteCount - offset)
                val alignedWrite = (toWrite / frameBytes) * frameBytes
                val actualWrite = if (alignedWrite > 0) alignedWrite else min(inBuf.remaining(), chunkByteCount - offset)
                inBuf.put(chunkBytes, offset, actualWrite)
                val ptsUs = (totalFramesFed * 1_000_000L) / dstRate.toLong()
                activeEncoder.queueInputBuffer(inIdx, 0, actualWrite, ptsUs, 0)
                totalFramesFed += (actualWrite / frameBytes).toLong()
                offset += actualWrite
              }
            }
            drainEncoder(endOfStream = false)
          }
          val pct = 55 + ((totalFramesSoFar.toDouble() / expectedDstFrames.toDouble()) * 40.0).roundToInt().coerceIn(0, 40)
          onProgress(pct)
        }

        var eosQueued = false
        var eosRetries = 0
        while (!eosQueued) {
          jobContext.ensureActive()
          val inIdx = encoder.dequeueInputBuffer(10_000L)
          if (inIdx >= 0) {
            val ptsUs = (totalFramesFed * 1_000_000L) / dstRate.toLong()
            encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            eosQueued = true
          } else {
            drainEncoder(endOfStream = false)
            eosRetries++
            if (eosRetries >= MAX_CODEC_IDLE_RETRIES) {
              throw IOException("FLACエンコーダの終了処理がタイムアウトしました")
            }
          }
        }
        drainEncoder(endOfStream = true)
        flacOut.flush()
      }

      if (!destFile.exists() || destFile.length() == 0L) {
        throw IOException("FLACファイルの出力に失敗しました")
      }
      patchFlacStreamInfoTotalSamples(destFile, totalFramesFed)
      onProgress(100)
    } catch (e: Exception) {
      runCatching { if (destFile.exists()) destFile.delete() }
      throw e
    } finally {
      runCatching { encoder?.stop() }
      runCatching { encoder?.release() }
      runCatching { if (tempPcm.exists()) tempPcm.delete() }
    }
  }

  private fun decodeAudioToRawPcm(
    context: Context,
    sourceItem: StorageItem,
    destRawPcm: File,
    progressStart: Int,
    progressEnd: Int,
    checkActive: () -> Unit = {},
    onProgress: (Int) -> Unit,
  ): DecodedPcmTrack {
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
          trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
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
      val progressSpan = (progressEnd - progressStart).coerceAtLeast(1)

      FileOutputStream(destRawPcm).use { pcmOut ->
        while (!outputDone) {
          checkActive()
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
                    val pct =
                      progressStart +
                        ((sampleTime.toDouble() / durationUs.toDouble()) * progressSpan.toDouble())
                          .roundToInt()
                          .coerceIn(0, progressSpan)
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
                channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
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
      val totalFrames = totalPcmBytes / (channelCount * 2L)
      return DecodedPcmTrack(
        sampleRate = sampleRate,
        channelCount = channelCount,
        totalFrames = totalFrames,
      )
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
    }
  }

  internal fun resamplePcm16Streaming(
    rawPcmFile: File,
    srcRate: Int,
    srcChannels: Int,
    dstRate: Int,
    dstChannels: Int,
    chunkFrames: Int = 2048,
    onChunk: (bytes: ByteArray, byteCount: Int, totalDstFramesSoFar: Long) -> Unit,
  ): Long {
    val safeSrcChannels = srcChannels.coerceAtLeast(1)
    val safeDstChannels = dstChannels.coerceIn(1, 2)
    val safeSrcRate = srcRate.coerceAtLeast(1)
    val safeDstRate = dstRate.coerceAtLeast(1)
    val bytesPerSrcFrame = safeSrcChannels * 2
    val bytesPerDstFrame = safeDstChannels * 2
    val totalSrcFrames = rawPcmFile.length() / bytesPerSrcFrame.toLong()
    if (totalSrcFrames <= 0L) return 0L

    if (safeSrcRate == safeDstRate && safeSrcChannels == safeDstChannels) {
      val buf = ByteArray(chunkFrames * bytesPerSrcFrame)
      var totalFrames = 0L
      FileInputStream(rawPcmFile).use { input ->
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          val aligned = (read / bytesPerSrcFrame) * bytesPerSrcFrame
          if (aligned > 0) {
            totalFrames += (aligned / bytesPerSrcFrame).toLong()
            onChunk(buf, aligned, totalFrames)
          }
        }
      }
      return totalFrames
    }

    val totalDstFrames =
      ((totalSrcFrames.toDouble() * safeDstRate.toDouble()) / safeSrcRate.toDouble())
        .roundToLong()
        .coerceAtLeast(1L)
    val step = safeSrcRate.toDouble() / safeDstRate.toDouble()

    val windowCapacityFrames = 16_384
    val window = ShortArray(windowCapacityFrames * safeDstChannels)
    var windowStartFrame = 0L
    var windowFrameCount = 0
    val rawReadBuf = ByteArray(8192 * bytesPerSrcFrame)
    var rawLeftover = 0
    var eofReached = false

    val outBytes = ByteArray(chunkFrames * bytesPerDstFrame)
    var outBytePos = 0
    var totalDstProduced = 0L

    FileInputStream(rawPcmFile).use { input ->
      fun fillWindowFrom(requiredStartFrame: Long) {
        if (requiredStartFrame > windowStartFrame && windowFrameCount > 0) {
          val dropFrames = (requiredStartFrame - windowStartFrame).toInt().coerceAtMost(windowFrameCount)
          val remainingFrames = windowFrameCount - dropFrames
          if (remainingFrames > 0) {
            System.arraycopy(
              window,
              dropFrames * safeDstChannels,
              window,
              0,
              remainingFrames * safeDstChannels,
            )
          }
          windowStartFrame += dropFrames.toLong()
          windowFrameCount = remainingFrames
        } else if (windowFrameCount == 0) {
          windowStartFrame = requiredStartFrame
        }

        while (!eofReached && windowFrameCount < windowCapacityFrames) {
          val maxFramesWanted = windowCapacityFrames - windowFrameCount
          val maxBytesWanted = min(maxFramesWanted * bytesPerSrcFrame, rawReadBuf.size - rawLeftover)
          if (maxBytesWanted <= 0) break
          val read = input.read(rawReadBuf, rawLeftover, maxBytesWanted)
          if (read <= 0) {
            eofReached = true
            break
          }
          val totalAvail = rawLeftover + read
          val framesInBuf = totalAvail / bytesPerSrcFrame
          val usedBytes = framesInBuf * bytesPerSrcFrame
          val bb = ByteBuffer.wrap(rawReadBuf, 0, usedBytes).order(ByteOrder.LITTLE_ENDIAN)
          for (f in 0 until framesInBuf) {
            val dstBase = (windowFrameCount + f) * safeDstChannels
            when {
              safeSrcChannels == safeDstChannels -> {
                for (c in 0 until safeDstChannels) {
                  window[dstBase + c] = bb.short
                }
              }
              safeSrcChannels == 1 && safeDstChannels == 2 -> {
                val s = bb.short
                window[dstBase] = s
                window[dstBase + 1] = s
              }
              safeSrcChannels >= 2 && safeDstChannels == 1 -> {
                val s0 = bb.short.toInt()
                val s1 = bb.short.toInt()
                for (skip in 2 until safeSrcChannels) bb.short
                window[dstBase] = ((s0 + s1) / 2).toShort()
              }
              else -> {
                window[dstBase] = bb.short
                window[dstBase + 1] = bb.short
                for (skip in 2 until safeSrcChannels) bb.short
              }
            }
          }
          windowFrameCount += framesInBuf
          val rem = totalAvail - usedBytes
          if (rem > 0) {
            System.arraycopy(rawReadBuf, usedBytes, rawReadBuf, 0, rem)
          }
          rawLeftover = rem
        }
      }

      for (dstIdx in 0L until totalDstFrames) {
        val srcPos = dstIdx.toDouble() * step
        val srcIdx = srcPos.toLong().coerceIn(0L, totalSrcFrames - 1L)
        if (srcIdx + 1L >= windowStartFrame + windowFrameCount && !eofReached) {
          fillWindowFrom(srcIdx)
        }
        val localIdx0 = (srcIdx - windowStartFrame).toInt().coerceIn(0, (windowFrameCount - 1).coerceAtLeast(0))
        val localIdx1 = min(localIdx0 + 1, (windowFrameCount - 1).coerceAtLeast(0))
        val frac = (srcPos - srcIdx.toDouble()).coerceIn(0.0, 1.0)
        for (c in 0 until safeDstChannels) {
          val s0 = window[localIdx0 * safeDstChannels + c].toDouble()
          val s1 = window[localIdx1 * safeDstChannels + c].toDouble()
          val interpolated =
            (s0 + (s1 - s0) * frac)
              .roundToInt()
              .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
          outBytes[outBytePos++] = (interpolated and 0xFF).toByte()
          outBytes[outBytePos++] = ((interpolated ushr 8) and 0xFF).toByte()
        }
        totalDstProduced++
        if (outBytePos >= outBytes.size) {
          onChunk(outBytes, outBytePos, totalDstProduced)
          outBytePos = 0
        }
      }
      if (outBytePos > 0) {
        onChunk(outBytes, outBytePos, totalDstProduced)
      }
    }
    return totalDstProduced
  }

  internal fun patchFlacStreamInfoTotalSamples(flacFile: File, totalSamples: Long) {
    if (totalSamples <= 0L || !flacFile.exists() || flacFile.length() < 42L) return
    RandomAccessFile(flacFile, "rw").use { raf ->
      val header = ByteArray(26)
      raf.readFully(header)
      val isFlac =
        header[0] == 'f'.code.toByte() &&
          header[1] == 'L'.code.toByte() &&
          header[2] == 'a'.code.toByte() &&
          header[3] == 'C'.code.toByte()
      val isStreamInfo = (header[4].toInt() and 0x7F) == 0
      if (!isFlac || !isStreamInfo) return
      val existingTotal =
        ((header[21].toLong() and 0x0FL) shl 32) or
          ((header[22].toLong() and 0xFFL) shl 24) or
          ((header[23].toLong() and 0xFFL) shl 16) or
          ((header[24].toLong() and 0xFFL) shl 8) or
          (header[25].toLong() and 0xFFL)
      if (existingTotal > 0L) return

      val clamped = totalSamples.coerceAtMost(0xFFFFFFFFFL)
      val high4 = ((clamped ushr 32) and 0x0FL).toInt()
      val byte21 = (header[21].toInt() and 0xF0) or high4
      raf.seek(21L)
      raf.write(byte21)
      raf.write(((clamped ushr 24) and 0xFFL).toInt())
      raf.write(((clamped ushr 16) and 0xFFL).toInt())
      raf.write(((clamped ushr 8) and 0xFFL).toInt())
      raf.write((clamped and 0xFFL).toInt())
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
    val targetPath = item.path
    return if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true) || targetPath.startsWith("file://", ignoreCase = true)) {
      Uri.parse(targetPath)
    } else {
      Uri.fromFile(File(targetPath))
    }
  }

  private fun setExtractorSource(context: Context, extractor: MediaExtractor, item: StorageItem) {
    val targetPath = item.path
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
    val targetPath = item.path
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
