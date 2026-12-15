package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

object FileThumbnailLoader {

  private val IMAGE_EXTENSIONS =
    setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "ico", "avif")
  private val VIDEO_EXTENSIONS =
    setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts", "flv", "wmv")
  private val AUDIO_EXTENSIONS =
    setOf("mp3", "m4a", "flac", "aac", "ogg", "opus", "wav", "wma")
  private val OFFICE_THUMB_EXTENSIONS = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")
  private val TEXT_PREVIEW_EXTENSIONS =
    setOf(
      "txt",
      "md",
      "json",
      "xml",
      "csv",
      "kt",
      "java",
      "py",
      "js",
      "ts",
      "html",
      "css",
      "yaml",
      "yml",
      "log",
      "ini",
      "conf",
      "sh",
      "gradle",
      "kts",
      "properties",
      "sql",
      "toml",
    )

  private val decodeSemaphore = Semaphore(3)

  private val maxCacheBytes =
    (Runtime.getRuntime().maxMemory() / 8L).toInt().coerceIn(8 * 1024 * 1024, 28 * 1024 * 1024)

  private val bitmapCache =
    object : LruCache<String, ImageBitmap>(maxCacheBytes) {
      override fun sizeOf(key: String, value: ImageBitmap): Int {
        return (value.width * value.height * 4).coerceAtLeast(1)
      }
    }

  private val negativeCache = LruCache<String, Boolean>(512)

  @Volatile
  var cloudThumbnailFetcher: (suspend (StorageItem) -> ByteArray?)? = null

  fun isThumbnailSupported(item: StorageItem): Boolean {
    if (item.isDirectory) return false
    if (item.isCloud) {
      return !item.cloudThumbnailUrl.isNullOrBlank() || !item.localCachePath.isNullOrBlank()
    }
    val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = item.mimeType.lowercase(Locale.ROOT)
    return isImage(ext, mime) ||
      isVideo(ext, mime) ||
      isPdf(ext, mime) ||
      isAudio(ext, mime) ||
      isApk(ext, mime) ||
      ext in OFFICE_THUMB_EXTENSIONS ||
      isTextPreview(ext, mime)
  }

  fun getCached(item: StorageItem, targetPx: Int): ImageBitmap? {
    if (item.isDirectory) return null
    return bitmapCache.get(cacheKey(item, targetPx))
  }

  fun isKnownUnavailable(item: StorageItem, targetPx: Int): Boolean {
    return negativeCache.get(cacheKey(item, targetPx)) == true
  }

  fun invalidate(path: String) {
    val prefix = "$path|"
    runCatching {
      bitmapCache.snapshot().keys.forEach { key ->
        if (key.startsWith(prefix)) {
          bitmapCache.remove(key)
        }
      }
    }
    runCatching {
      negativeCache.snapshot().keys.forEach { key ->
        if (key.startsWith(prefix)) {
          negativeCache.remove(key)
        }
      }
    }
  }

  suspend fun loadThumbnail(
    context: Context,
    item: StorageItem,
    targetPx: Int = 192,
  ): ImageBitmap? {
    if (item.isDirectory) return null
    val key = cacheKey(item, targetPx)
    bitmapCache.get(key)?.let { return it }
    if (negativeCache.get(key) == true) return null

    return withContext(Dispatchers.IO) {
      bitmapCache.get(key)?.let { return@withContext it }
      if (negativeCache.get(key) == true) return@withContext null

      decodeSemaphore.withPermit {
        bitmapCache.get(key)?.let { return@withPermit it }
        val appContext = context.applicationContext
        val decoded =
          runCatching { decodeItemThumbnail(appContext, item, targetPx) }.getOrNull()
        if (decoded != null) {
          val imageBitmap = decoded.asImageBitmap()
          bitmapCache.put(key, imageBitmap)
          imageBitmap
        } else {
          negativeCache.put(key, true)
          null
        }
      }
    }
  }

  fun getCachedAppIcon(packageName: String, targetPx: Int): ImageBitmap? {
    return bitmapCache.get("app:$packageName:$targetPx")
  }

  suspend fun loadAppIcon(
    context: Context,
    packageName: String,
    targetPx: Int = 144,
  ): ImageBitmap? {
    val key = "app:$packageName:$targetPx"
    bitmapCache.get(key)?.let { return it }
    if (negativeCache.get(key) == true) return null

    return withContext(Dispatchers.IO) {
      bitmapCache.get(key)?.let { return@withContext it }
      decodeSemaphore.withPermit {
        bitmapCache.get(key)?.let { return@withPermit it }
        val drawable =
          runCatching { context.applicationContext.packageManager.getApplicationIcon(packageName) }
            .getOrNull()
        val bitmap = drawable?.let { drawableToBitmap(it, targetPx) }
        if (bitmap != null) {
          val imageBitmap = bitmap.asImageBitmap()
          bitmapCache.put(key, imageBitmap)
          imageBitmap
        } else {
          negativeCache.put(key, true)
          null
        }
      }
    }
  }

  private fun cacheKey(item: StorageItem, targetPx: Int): String {
    val storageState =
      when {
        !item.isCloud -> "local"
        !item.localCachePath.isNullOrBlank() -> "staged"
        else -> "remote"
      }
    return "${item.path}|${item.lastModifiedMillis ?: 0L}|${item.sizeBytes ?: 0L}|$targetPx|$storageState"
  }

  private suspend fun decodeItemThumbnail(
    context: Context,
    item: StorageItem,
    targetPx: Int,
  ): Bitmap? {
    if (item.isCloud && item.localCachePath.isNullOrBlank()) {
      val bytes = cloudThumbnailFetcher?.invoke(item) ?: return null
      return decodeByteArrayScaled(bytes, targetPx)
    }
    val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = item.mimeType.lowercase(Locale.ROOT)
    return when {
      isImage(ext, mime) -> decodeImageThumbnail(context, item, targetPx)
      isVideo(ext, mime) -> decodeVideoThumbnail(context, item, targetPx)
      isPdf(ext, mime) -> decodePdfThumbnail(context, item, targetPx)
      isAudio(ext, mime) -> decodeAudioAlbumArt(context, item, targetPx)
      isApk(ext, mime) -> decodeApkIcon(context, item, targetPx)
      ext in OFFICE_THUMB_EXTENSIONS -> decodeOfficeThumbnail(item, targetPx)
      isTextPreview(ext, mime) -> decodeTextPreview(context, item, targetPx)
      else -> null
    }
  }

  private fun isImage(ext: String, mime: String): Boolean {
    if (ext == "svg" || mime == "image/svg+xml") return false
    return ext in IMAGE_EXTENSIONS || mime.startsWith("image/")
  }

  private fun isVideo(ext: String, mime: String): Boolean {
    return ext in VIDEO_EXTENSIONS || mime.startsWith("video/")
  }

  private fun isPdf(ext: String, mime: String): Boolean {
    return ext == "pdf" || mime == "application/pdf"
  }

  private fun isAudio(ext: String, mime: String): Boolean {
    return ext in AUDIO_EXTENSIONS || mime.startsWith("audio/")
  }

  private fun isApk(ext: String, mime: String): Boolean {
    return ext == "apk" || mime == "application/vnd.android.package-archive"
  }

  private fun isTextPreview(ext: String, mime: String): Boolean {
    return ext in TEXT_PREVIEW_EXTENSIONS ||
      mime.startsWith("text/") ||
      mime == "application/json" ||
      mime == "application/xml"
  }

  private fun decodeImageThumbnail(context: Context, item: StorageItem, targetPx: Int): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val decoded =
        runCatching {
          val source =
            if (item.isSaf) {
              ImageDecoder.createSource(context.contentResolver, Uri.parse(item.path))
            } else {
              val file = File(item.effectiveLocalPath)
              if (!file.exists() || !file.canRead() || file.length() <= 0L) return null
              ImageDecoder.createSource(file)
            }
          ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val srcW = info.size.width.coerceAtLeast(1)
            val srcH = info.size.height.coerceAtLeast(1)
            val scale = targetPx.toFloat() / max(srcW, srcH).toFloat()
            if (scale < 1f) {
              decoder.setTargetSize(
                (srcW * scale).roundToInt().coerceAtLeast(1),
                (srcH * scale).roundToInt().coerceAtLeast(1),
              )
            }
          }
        }.getOrNull()
      if (decoded != null) return decoded
    }

    return if (item.isSaf) {
      val uri = Uri.parse(item.path)
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
        BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, boundsOpts)
      }
      if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
      val decodeOpts =
        BitmapFactory.Options().apply {
          inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, targetPx)
        }
      context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
        BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, decodeOpts)
      }
    } else {
      val file = File(item.effectiveLocalPath)
      if (!file.exists() || !file.canRead() || file.length() <= 0L) return null
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
      if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
      val decodeOpts =
        BitmapFactory.Options().apply {
          inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, targetPx)
        }
      val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
      applyExifRotation(raw, file.absolutePath)
    }
  }

  private fun applyExifRotation(bitmap: Bitmap, path: String): Bitmap {
    val orientation =
      runCatching {
        ExifInterface(path)
          .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
      }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    return applyExifTransformation(bitmap, orientation)
  }

  internal fun applyExifTransformation(bitmap: Bitmap, orientation: Int): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return bitmap
    val swapDimensions =
      when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE -> true
        ExifInterface.ORIENTATION_ROTATE_180,
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL,
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> false
        else -> return bitmap
      }
    val dstW = if (swapDimensions) h else w
    val dstH = if (swapDimensions) w else h
    val srcPixels = IntArray(w * h)
    bitmap.getPixels(srcPixels, 0, w, 0, 0, w, h)
    val dstPixels = IntArray(dstW * dstH)
    for (sy in 0 until h) {
      for (sx in 0 until w) {
        val dx: Int
        val dy: Int
        when (orientation) {
          ExifInterface.ORIENTATION_ROTATE_90 -> {
            dx = h - 1 - sy
            dy = sx
          }
          ExifInterface.ORIENTATION_ROTATE_180 -> {
            dx = w - 1 - sx
            dy = h - 1 - sy
          }
          ExifInterface.ORIENTATION_ROTATE_270 -> {
            dx = sy
            dy = w - 1 - sx
          }
          ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
            dx = w - 1 - sx
            dy = sy
          }
          ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
            dx = sx
            dy = h - 1 - sy
          }
          ExifInterface.ORIENTATION_TRANSPOSE -> {
            dx = sy
            dy = sx
          }
          ExifInterface.ORIENTATION_TRANSVERSE -> {
            dx = h - 1 - sy
            dy = w - 1 - sx
          }
          else -> {
            dx = sx
            dy = sy
          }
        }
        dstPixels[dy * dstW + dx] = srcPixels[sy * w + sx]
      }
    }
    val config = bitmap.config ?: Bitmap.Config.ARGB_8888
    val out = Bitmap.createBitmap(dstW, dstH, config)
    out.setPixels(dstPixels, 0, dstW, 0, 0, dstW, dstH)
    if (out != bitmap) bitmap.recycle()
    return out
  }

  private fun decodeVideoThumbnail(context: Context, item: StorageItem, targetPx: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
      if (item.isSaf) {
        retriever.setDataSource(context, Uri.parse(item.path))
      } else {
        val file = File(item.effectiveLocalPath)
        if (!file.exists() || !file.canRead()) return null
        retriever.setDataSource(file.absolutePath)
      }
      val frame =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
          retriever.getScaledFrameAtTime(
            -1L,
            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
            targetPx,
            targetPx,
          ) ?: retriever.getFrameAtTime(-1L)
        } else {
          retriever.getFrameAtTime(-1L)
        }
      frame?.let { scaleDownIfNeeded(it, targetPx) }
    } catch (_: Exception) {
      null
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun decodePdfThumbnail(context: Context, item: StorageItem, targetPx: Int): Bitmap? {
    val pfd: ParcelFileDescriptor =
      if (item.isSaf) {
        context.contentResolver.openFileDescriptor(Uri.parse(item.path), "r") ?: return null
      } else {
        val file = File(item.effectiveLocalPath)
        if (!file.exists() || !file.canRead()) return null
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
      }

    return pfd.use { descriptor ->
      PdfRenderer(descriptor).use { renderer ->
        if (renderer.pageCount <= 0) return null
        renderer.openPage(0).use { page ->
          val pageW = page.width.coerceAtLeast(1)
          val pageH = page.height.coerceAtLeast(1)
          val scale = targetPx.toFloat() / max(pageW, pageH).toFloat()
          val bmpW = (pageW * scale).roundToInt().coerceIn(32, targetPx)
          val bmpH = (pageH * scale).roundToInt().coerceIn(32, targetPx)
          val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
          Canvas(bitmap).drawColor(Color.WHITE)
          page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
          bitmap
        }
      }
    }
  }

  private fun decodeAudioAlbumArt(context: Context, item: StorageItem, targetPx: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
      if (item.isSaf) {
        retriever.setDataSource(context, Uri.parse(item.path))
      } else {
        val file = File(item.effectiveLocalPath)
        if (!file.exists() || !file.canRead()) return null
        retriever.setDataSource(file.absolutePath)
      }
      val art = retriever.embeddedPicture ?: return null
      decodeByteArrayScaled(art, targetPx)
    } catch (_: Exception) {
      null
    } finally {
      runCatching { retriever.release() }
    }
  }

  @Suppress("DEPRECATION")
  private fun decodeApkIcon(context: Context, item: StorageItem, targetPx: Int): Bitmap? {
    if (item.isSaf) return null
    val file = File(item.effectiveLocalPath)
    if (!file.exists() || !file.canRead()) return null
    val pm = context.packageManager
    val pkgInfo =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0L))
      } else {
        pm.getPackageArchiveInfo(file.absolutePath, 0)
      } ?: return null
    val appInfo = pkgInfo.applicationInfo ?: return null
    appInfo.sourceDir = file.absolutePath
    appInfo.publicSourceDir = file.absolutePath
    val drawable = runCatching { appInfo.loadIcon(pm) }.getOrNull() ?: return null
    return drawableToBitmap(drawable, targetPx)
  }

  private fun decodeOfficeThumbnail(item: StorageItem, targetPx: Int): Bitmap? {
    if (item.isSaf) return null
    val file = File(item.effectiveLocalPath)
    if (!file.exists() || !file.canRead() || file.length() > 30L * 1024L * 1024L) return null
    return runCatching {
      ZipFile(file).use { zip ->
        val entry =
          zip.getEntry("docProps/thumbnail.jpeg")
            ?: zip.getEntry("docProps/thumbnail.png")
            ?: zip.getEntry("Thumbnails/thumbnail.png")
            ?: return@use null
        val bytes = zip.getInputStream(entry).use { it.readBytes() }
        decodeByteArrayScaled(bytes, targetPx)
      }
    }.getOrNull()
  }

  private fun decodeTextPreview(context: Context, item: StorageItem, targetPx: Int): Bitmap? {
    val bytes = readPreviewBytes(context, item, maxBytes = 640) ?: return null
    if (bytes.isEmpty()) return null
    // Skip files with NUL bytes (likely binary mislabeled with a text extension)
    if (bytes.any { it == 0.toByte() }) return null

    val (text, _) = TextEncodingUtils.detectCharsetAndDecode(bytes)
    val lines =
      text
        .replace('\r', '\n')
        .split('\n')
        .map { it.trimEnd() }
        .filter { it.isNotEmpty() }
        .take(7)
    if (lines.isEmpty()) return null

    val size = targetPx.coerceIn(96, 224)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    // Crisp miniature paper background
    canvas.drawColor(Color.rgb(250, 250, 248))

    val accentPaint = Paint().apply { color = Color.rgb(37, 99, 235) }
    canvas.drawRect(0f, 0f, size.toFloat(), size * 0.08f, accentPaint)

    val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(55, 65, 81)
        textSize = (size * 0.10f).coerceAtLeast(10f)
        typeface = Typeface.MONOSPACE
      }

    val padding = size * 0.10f
    var y = size * 0.22f
    val lineHeight = size * 0.115f
    for (line in lines) {
      val clipped = if (line.length > 26) line.substring(0, 26) else line
      canvas.drawText(clipped, padding, y, textPaint)
      y += lineHeight
      if (y > size - padding) break
    }
    return bitmap
  }

  private fun readPreviewBytes(context: Context, item: StorageItem, maxBytes: Int): ByteArray? {
    return runCatching {
      val stream =
        if (item.isSaf) {
          context.contentResolver.openInputStream(Uri.parse(item.path))
        } else {
          val file = File(item.effectiveLocalPath)
          if (!file.exists() || !file.canRead()) null else FileInputStream(file)
        } ?: return@runCatching null

      BufferedInputStream(stream).use { input ->
        val buffer = ByteArray(maxBytes)
        var total = 0
        while (total < maxBytes) {
          val read = input.read(buffer, total, maxBytes - total)
          if (read <= 0) break
          total += read
        }
        buffer.copyOf(total)
      }
    }.getOrNull()
  }

  private fun decodeByteArrayScaled(bytes: ByteArray, targetPx: Int): Bitmap? {
    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
    if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
    val decodeOpts =
      BitmapFactory.Options().apply {
        inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, targetPx)
      }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
  }

  private fun drawableToBitmap(drawable: Drawable, targetPx: Int): Bitmap? {
    val size = targetPx.coerceIn(64, 192)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, size, size)
    drawable.draw(canvas)
    return bitmap
  }

  private fun scaleDownIfNeeded(bitmap: Bitmap, targetPx: Int): Bitmap {
    val maxDim = max(bitmap.width, bitmap.height)
    if (maxDim <= targetPx) return bitmap
    val ratio = targetPx.toFloat() / maxDim.toFloat()
    val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
    val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
    if (scaled != bitmap) bitmap.recycle()
    return scaled
  }

  private fun calculateInSampleSize(width: Int, height: Int, reqSize: Int): Int {
    var inSampleSize = 1
    while (width / inSampleSize > reqSize * 2 || height / inSampleSize > reqSize * 2) {
      inSampleSize *= 2
    }
    return inSampleSize
  }
}
