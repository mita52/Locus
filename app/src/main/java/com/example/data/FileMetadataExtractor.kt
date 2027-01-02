package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.location.Geocoder
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlin.math.roundToInt

data class ImageLocationInfo(
  val latitude: Double,
  val longitude: Double,
  val addressText: String? = null,
)

internal object FileMetadataExtractor {

  private const val MAX_TEXT_INSPECT_BYTES = 2 * 1024 * 1024

  fun extractForLocal(context: Context, item: StorageItem, file: File): FileExtraMetadata {
    val isReadable = runCatching { file.canRead() }.getOrNull()
    val isWritable = runCatching { file.canWrite() }.getOrNull()

    if (item.isDirectory) {
      val children = runCatching { file.listFiles() }.getOrNull()
      val dirs = children?.count { it.isDirectory }
      val files = children?.count { !it.isDirectory }
      return FileExtraMetadata(
        childFolderCount = dirs,
        childFileCount = files,
        isReadable = isReadable,
        isWritable = isWritable,
      )
    }

    val category = FileFormatUtils.categorizeFile(false, item.extension, item.mimeType)
    val base = FileExtraMetadata(isReadable = isReadable, isWritable = isWritable)
    return when (category) {
      FileCategory.IMAGE -> extractImageLocal(file, base)
      FileCategory.VIDEO -> extractVideoLocal(file, base)
      FileCategory.AUDIO -> extractAudioLocal(file, base)
      FileCategory.DOCUMENT, FileCategory.CODE -> {
        val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
        if (ext == "pdf" || item.mimeType.equals("application/pdf", ignoreCase = true)) {
          extractPdfLocal(file, base)
        } else {
          extractTextLocal(item, file, base)
        }
      }
      FileCategory.APK -> extractApkLocal(context, file, base)
      else -> base
    }
  }

  fun extractForSaf(context: Context, item: StorageItem, safHelper: SafStorageHelper): FileExtraMetadata {
    val uri = Uri.parse(item.path)
    val (isReadable, isWritable) = querySafPermissions(context, uri, item.isDirectory)

    if (item.isDirectory) {
      val treeUri = item.safTreeUri
      val docId = item.safDocumentId
      val children =
        if (!treeUri.isNullOrBlank() && !docId.isNullOrBlank()) {
          runCatching { safHelper.listChildren(item.path, treeUri, docId) }.getOrNull()
        } else {
          null
        }
      return FileExtraMetadata(
        childFolderCount = children?.count { it.isDirectory },
        childFileCount = children?.count { !it.isDirectory },
        isReadable = isReadable,
        isWritable = isWritable,
      )
    }

    val category = FileFormatUtils.categorizeFile(false, item.extension, item.mimeType)
    val base = FileExtraMetadata(isReadable = isReadable, isWritable = isWritable)
    return when (category) {
      FileCategory.IMAGE -> extractImageSaf(context, uri, base)
      FileCategory.VIDEO -> extractVideoSaf(context, uri, base)
      FileCategory.AUDIO -> extractAudioSaf(context, uri, base)
      FileCategory.DOCUMENT, FileCategory.CODE -> {
        val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
        if (ext == "pdf" || item.mimeType.equals("application/pdf", ignoreCase = true)) {
          extractPdfSaf(context, uri, base)
        } else {
          extractTextSaf(context, item, uri, base)
        }
      }
      else -> base
    }
  }

  private fun querySafPermissions(
    context: Context,
    uri: Uri,
    isDirectory: Boolean,
  ): Pair<Boolean?, Boolean?> {
    return runCatching {
      context.contentResolver
        .query(uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)
        ?.use { cursor ->
          if (!cursor.moveToFirst()) return@use null to null
          val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
          val flags = if (idx >= 0 && !cursor.isNull(idx)) cursor.getInt(idx) else 0
          val writable =
            if (isDirectory) {
              (flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) != 0 ||
                (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
            } else {
              (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
            }
          true to writable
        } ?: (null to null)
    }.getOrElse { null to null }
  }

  private fun extractImageLocal(file: File, base: FileExtraMetadata): FileExtraMetadata {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
    val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
    return applyImageBoundsAndExif(bounds, exif, base)
  }

  private fun extractImageSaf(context: Context, uri: Uri, base: FileExtraMetadata): FileExtraMetadata {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching {
      context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
      }
    }
    val exif =
      runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream -> ExifInterface(stream) }
      }.getOrNull()
    return applyImageBoundsAndExif(bounds, exif, base)
  }

  private fun applyImageBoundsAndExif(
    bounds: BitmapFactory.Options,
    exif: ExifInterface?,
    base: FileExtraMetadata,
  ): FileExtraMetadata {
    val orientation =
      exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ?: ExifInterface.ORIENTATION_NORMAL
    val swapped =
      orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
        orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
        orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
        orientation == ExifInterface.ORIENTATION_TRANSVERSE
    val rawW = bounds.outWidth.takeIf { it > 0 }
    val rawH = bounds.outHeight.takeIf { it > 0 }
    val width = if (swapped) rawH else rawW
    val height = if (swapped) rawW else rawH

    val make = exif?.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
    val model = exif?.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
    val cameraMakeModel =
      when {
        make.isEmpty() && model.isEmpty() -> null
        model.isEmpty() -> make
        make.isEmpty() -> model
        model.startsWith(make, ignoreCase = true) -> model
        else -> "$make $model"
      }

    val exposureParts =
      buildList {
        exif?.getAttribute(ExifInterface.TAG_F_NUMBER)?.toDoubleOrNull()?.let { f ->
          if (f > 0.0) add(String.format(Locale.US, "f/%.1f", f).replace(".0", ""))
        }
        exif?.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let { sec ->
          if (sec > 0.0) {
            if (sec < 1.0) {
              add("1/${(1.0 / sec).roundToInt().coerceAtLeast(1)}s")
            } else {
              add(String.format(Locale.US, "%.1fs", sec))
            }
          }
        }
        val isoRaw =
          exif?.getAttribute("ISOSpeedRatings")
            ?: exif?.getAttribute("PhotographicSensitivity")
        isoRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { add("ISO $it") }
      }

    val latLng = FloatArray(2)
    val hasLatLng = exif?.let { runCatching { it.getLatLong(latLng) }.getOrDefault(false) } ?: false

    return base.copy(
      widthPx = width,
      heightPx = height,
      cameraMakeModel = cameraMakeModel,
      exposureSummary = exposureParts.takeIf { it.isNotEmpty() }?.joinToString(" • "),
      gpsLatitude = if (hasLatLng) latLng[0].toDouble() else null,
      gpsLongitude = if (hasLatLng) latLng[1].toDouble() else null,
    )
  }

  @Suppress("DEPRECATION")
  fun extractImageLocation(context: Context, item: StorageItem): ImageLocationInfo? {
    val exif =
      if (item.isSaf) {
        runCatching {
          context.contentResolver.openInputStream(Uri.parse(item.path))?.use { stream ->
            ExifInterface(stream)
          }
        }.getOrNull()
      } else {
        runCatching { ExifInterface(File(item.path).absolutePath) }.getOrNull()
      } ?: return null

    val latLng = FloatArray(2)
    val hasLatLng = runCatching { exif.getLatLong(latLng) }.getOrDefault(false)
    if (!hasLatLng) return null

    val lat = latLng[0].toDouble()
    val lon = latLng[1].toDouble()
    val addressText =
      if (Geocoder.isPresent()) {
        runCatching {
          val geocoder = Geocoder(context, Locale.getDefault())
          val list = geocoder.getFromLocation(lat, lon, 1)
          list?.firstOrNull()?.let { addr ->
            buildList {
              addr.adminArea?.takeIf { it.isNotBlank() }?.let { add(it) }
              addr.locality?.takeIf { it.isNotBlank() && it != addr.adminArea }?.let { add(it) }
              addr.subLocality?.takeIf { it.isNotBlank() && it != addr.locality }?.let { add(it) }
              addr.thoroughfare?.takeIf { it.isNotBlank() }?.let { add(it) }
            }.takeIf { it.isNotEmpty() }?.joinToString(" ") ?: addr.getAddressLine(0)
          }
        }.getOrNull()
      } else {
        null
      }

    return ImageLocationInfo(
      latitude = lat,
      longitude = lon,
      addressText = addressText,
    )
  }

  private fun extractVideoLocal(file: File, base: FileExtraMetadata): FileExtraMetadata {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      readVideoMetadata(retriever, base)
    } catch (_: Exception) {
      base
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun extractVideoSaf(context: Context, uri: Uri, base: FileExtraMetadata): FileExtraMetadata {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(context, uri)
      readVideoMetadata(retriever, base)
    } catch (_: Exception) {
      base
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun readVideoMetadata(
    retriever: MediaMetadataRetriever,
    base: FileExtraMetadata,
  ): FileExtraMetadata {
    val duration =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    val rawW =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
    val rawH =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
    val rotation =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
        ?: 0
    val swapped = rotation == 90 || rotation == 270
    val width = if (swapped) rawH else rawW
    val height = if (swapped) rawW else rawH
    val bitrate =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
    return base.copy(
      durationMillis = duration?.takeIf { it > 0L },
      widthPx = width?.takeIf { it > 0 },
      heightPx = height?.takeIf { it > 0 },
      bitrateBps = bitrate?.takeIf { it > 0L },
    )
  }

  private fun extractAudioLocal(file: File, base: FileExtraMetadata): FileExtraMetadata {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      readAudioMetadata(retriever, base)
    } catch (_: Exception) {
      base
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun extractAudioSaf(context: Context, uri: Uri, base: FileExtraMetadata): FileExtraMetadata {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(context, uri)
      readAudioMetadata(retriever, base)
    } catch (_: Exception) {
      base
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun readAudioMetadata(
    retriever: MediaMetadataRetriever,
    base: FileExtraMetadata,
  ): FileExtraMetadata {
    val duration =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    val title =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf {
        it.isNotEmpty()
      }
    val artist =
      (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    val album =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf {
        it.isNotEmpty()
      }
    val bitrate =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
    val sampleRate =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
      } else {
        null
      }
    return base.copy(
      durationMillis = duration?.takeIf { it > 0L },
      mediaTitle = title,
      mediaArtist = artist,
      mediaAlbum = album,
      bitrateBps = bitrate?.takeIf { it > 0L },
      sampleRateHz = sampleRate?.takeIf { it > 0 },
    )
  }

  private fun extractPdfLocal(file: File, base: FileExtraMetadata): FileExtraMetadata {
    val pageCount =
      runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { it.pageCount }
        }
      }.getOrNull()
    return base.copy(pageCount = pageCount?.takeIf { it > 0 })
  }

  private fun extractPdfSaf(context: Context, uri: Uri, base: FileExtraMetadata): FileExtraMetadata {
    val pageCount =
      runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
          PdfRenderer(pfd).use { it.pageCount }
        }
      }.getOrNull()
    return base.copy(pageCount = pageCount?.takeIf { it > 0 })
  }

  private fun extractApkLocal(
    context: Context,
    file: File,
    base: FileExtraMetadata,
  ): FileExtraMetadata {
    val pm = context.packageManager
    val info =
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.PackageInfoFlags.of(0L),
          )
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageArchiveInfo(file.absolutePath, 0)
        }
      }.getOrNull() ?: return base
    return base.copy(
      apkPackageName = info.packageName,
      apkVersionName = info.versionName,
    )
  }

  private fun extractTextLocal(
    item: StorageItem,
    file: File,
    base: FileExtraMetadata,
  ): FileExtraMetadata {
    if (!isPlainTextInspectable(item)) return base
    if (file.length() > MAX_TEXT_INSPECT_BYTES) return base
    val bytes = runCatching { file.inputStream().use { readUpTo(it, MAX_TEXT_INSPECT_BYTES) } }.getOrNull()
      ?: return base
    return inspectTextBytes(bytes, base)
  }

  private fun extractTextSaf(
    context: Context,
    item: StorageItem,
    uri: Uri,
    base: FileExtraMetadata,
  ): FileExtraMetadata {
    if (!isPlainTextInspectable(item)) return base
    if ((item.sizeBytes ?: 0L) > MAX_TEXT_INSPECT_BYTES) return base
    val bytes =
      runCatching {
        context.contentResolver.openInputStream(uri)?.use { readUpTo(it, MAX_TEXT_INSPECT_BYTES) }
      }.getOrNull() ?: return base
    return inspectTextBytes(bytes, base)
  }

  private fun isPlainTextInspectable(item: StorageItem): Boolean {
    val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = item.mimeType.lowercase(Locale.ROOT)
    return mime.startsWith("text/") ||
      mime in setOf("application/json", "application/xml") ||
      ext in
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
  }

  private fun inspectTextBytes(bytes: ByteArray, base: FileExtraMetadata): FileExtraMetadata {
    if (bytes.isEmpty()) return base.copy(textEncoding = "UTF-8", lineCount = 0)
    val (decoded, charsetName) = TextEncodingUtils.detectCharsetAndDecode(bytes)
    val lines = countTextLines(decoded)
    return base.copy(textEncoding = charsetName, lineCount = lines)
  }

  private fun countTextLines(text: CharSequence): Int {
    if (text.isEmpty()) return 0
    var count = 1
    var i = 0
    val len = text.length
    while (i < len) {
      when (text[i]) {
        '\n' -> count++
        '\r' -> {
          count++
          if (i + 1 < len && text[i + 1] == '\n') i++
        }
      }
      i++
    }
    return count
  }

  private fun readUpTo(stream: InputStream, maxBytes: Int): ByteArray {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0
    while (total < maxBytes) {
      val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
      if (read <= 0) break
      out.write(buffer, 0, read)
      total += read
    }
    return out.toByteArray()
  }
}
