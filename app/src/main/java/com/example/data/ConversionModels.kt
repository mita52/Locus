package com.example.data

import java.util.Locale

enum class ConversionSourceCategory {
  IMAGE,
  PDF,
  TEXT,
  AUDIO,
  VIDEO,
}

enum class ConversionTargetFormat(
  val extension: String,
  val mimeType: String,
  val shortLabel: String,
  val displaySubtitle: String,
) {
  JPG("jpg", "image/jpeg", "JPG", "汎用・軽量"),
  PNG("png", "image/png", "PNG", "可逆・透過"),
  WEBP("webp", "image/webp", "WebP", "高効率"),
  BMP("bmp", "image/bmp", "BMP", "無圧縮画像"),
  PDF("pdf", "application/pdf", "PDF", "ドキュメント"),
  TXT("txt", "text/plain", "TXT", "テキスト"),
  MD("md", "text/markdown", "Markdown", "文書整形"),
  HTML("html", "text/html", "HTML", "Web文書"),
  CSV("csv", "text/csv", "CSV", "表データ"),
  JSON("json", "application/json", "JSON", "構造データ"),
  XML("xml", "application/xml", "XML", "タグ文書"),
  MP4("mp4", "video/mp4", "MP4", "標準動画"),
  M4A("m4a", "audio/mp4", "M4A", "AAC音声"),
  OPUS("opus", "audio/opus", "Opus", "高圧縮・高音質"),
  OGG("ogg", "audio/ogg", "OGG", "Ogg (Opus)"),
  FLAC("flac", "audio/flac", "FLAC", "可逆圧縮音声"),
  WAV("wav", "audio/wav", "WAV", "無圧縮PCM"),
}

enum class PdfPageRenderQuality(val targetWidthPx: Int, val label: String) {
  STANDARD(1440, "標準 (1440px)"),
  HIGH(2160, "高精細 (2160px)"),
}

enum class TextTargetCharset(val charsetName: String, val writeBom: Boolean, val label: String) {
  UTF_8("UTF-8", false, "UTF-8"),
  UTF_8_BOM("UTF-8", true, "UTF-8 (BOM付)"),
  SHIFT_JIS("MS932", false, "Shift_JIS (MS932)"),
  EUC_JP("EUC-JP", false, "EUC-JP"),
  UTF_16LE("UTF-16LE", true, "UTF-16LE"),
}

enum class VideoFrameExtractMode(val frameCount: Int, val label: String) {
  SINGLE(1, "代表1枚"),
  FIVE_FRAMES(5, "均等5枚"),
}

data class ConversionOptions(
  val imageQuality: Int = 90,
  val imageWebpLossless: Boolean = false,
  val imageMaxDimensionPx: Int? = null,
  val imageTransparentBgWhite: Boolean = true,
  val mergeImagesIntoSinglePdf: Boolean = true,
  val pdfRenderQuality: PdfPageRenderQuality = PdfPageRenderQuality.STANDARD,
  val textTargetCharset: TextTargetCharset = TextTargetCharset.UTF_8,
  val videoMaxHeightPx: Int? = null,
  val videoUseHevc: Boolean = false,
  val videoFrameMode: VideoFrameExtractMode = VideoFrameExtractMode.SINGLE,
  val audioBitrateKbps: Int = 192,
  val outputBaseName: String = "",
)

data class ConversionProgress(
  val currentIndex: Int = 0,
  val totalCount: Int = 1,
  val currentItemName: String = "",
  val currentPercent: Int = 0,
)

data class ConversionBatchResult(
  val createdItems: List<StorageItem>,
  val destinationFolderLabel: String,
  val failedReasons: List<String> = emptyList(),
) {
  val succeededCount: Int
    get() = createdItems.size
}

object ConversionCapabilityAnalyzer {

  private val IMAGE_EXTENSIONS =
    setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif", "avif", "ico")

  private val TEXT_EXTENSIONS =
    setOf(
      "txt",
      "md",
      "markdown",
      "csv",
      "tsv",
      "json",
      "xml",
      "html",
      "htm",
      "log",
      "ini",
      "conf",
      "yaml",
      "yml",
      "sh",
      "kt",
      "java",
      "py",
      "js",
      "ts",
      "sql",
      "toml",
    )

  private val AUDIO_EXTENSIONS =
    setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "3ga", "amr")

  private val VIDEO_EXTENSIONS =
    setOf("mp4", "mkv", "mov", "webm", "3gp", "m4v", "avi")

  fun detectSourceCategory(item: StorageItem): ConversionSourceCategory? {
    if (item.isDirectory) return null
    val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = item.mimeType.lowercase(Locale.ROOT)
    return when {
      ext in IMAGE_EXTENSIONS || mime.startsWith("image/") -> ConversionSourceCategory.IMAGE
      ext == "pdf" || mime == "application/pdf" -> ConversionSourceCategory.PDF
      ext in TEXT_EXTENSIONS ||
        mime.startsWith("text/") ||
        mime in setOf("application/json", "application/xml") -> ConversionSourceCategory.TEXT
      ext in AUDIO_EXTENSIONS || mime.startsWith("audio/") -> ConversionSourceCategory.AUDIO
      ext in VIDEO_EXTENSIONS || mime.startsWith("video/") -> ConversionSourceCategory.VIDEO
      else -> null
    }
  }

  fun isConvertible(item: StorageItem): Boolean = detectSourceCategory(item) != null

  fun availableTargetsFor(items: List<StorageItem>): List<ConversionTargetFormat> {
    if (items.isEmpty()) return emptyList()
    val categories = items.map { detectSourceCategory(it) }
    if (categories.any { it == null }) return emptyList()
    val distinctCategories = categories.filterNotNull().distinct()
    if (distinctCategories.size != 1) return emptyList()

    val supportsOggOpus = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
    val candidates =
      when (distinctCategories.first()) {
        ConversionSourceCategory.IMAGE ->
          listOf(
            ConversionTargetFormat.JPG,
            ConversionTargetFormat.PNG,
            ConversionTargetFormat.WEBP,
            ConversionTargetFormat.BMP,
            ConversionTargetFormat.PDF,
          )
        ConversionSourceCategory.PDF ->
          listOf(
            ConversionTargetFormat.PNG,
            ConversionTargetFormat.JPG,
          )
        ConversionSourceCategory.TEXT ->
          listOf(
            ConversionTargetFormat.PDF,
            ConversionTargetFormat.TXT,
            ConversionTargetFormat.HTML,
            ConversionTargetFormat.MD,
            ConversionTargetFormat.CSV,
            ConversionTargetFormat.JSON,
            ConversionTargetFormat.XML,
          )
        ConversionSourceCategory.AUDIO ->
          buildList {
            add(ConversionTargetFormat.M4A)
            if (supportsOggOpus) {
              add(ConversionTargetFormat.OPUS)
              add(ConversionTargetFormat.OGG)
            }
            add(ConversionTargetFormat.FLAC)
            add(ConversionTargetFormat.WAV)
          }
        ConversionSourceCategory.VIDEO ->
          buildList {
            add(ConversionTargetFormat.MP4)
            add(ConversionTargetFormat.M4A)
            if (supportsOggOpus) {
              add(ConversionTargetFormat.OPUS)
              add(ConversionTargetFormat.OGG)
            }
            add(ConversionTargetFormat.FLAC)
            add(ConversionTargetFormat.WAV)
            add(ConversionTargetFormat.JPG)
            add(ConversionTargetFormat.PNG)
          }
      }
    return candidates.filterNot { target -> items.all { isSameExtension(it, target) } }
  }

  fun defaultTargetFor(items: List<StorageItem>): ConversionTargetFormat? {
    val first = items.firstOrNull() ?: return null
    val category = detectSourceCategory(first) ?: return null
    val currentExt = first.extension?.lowercase(Locale.ROOT).orEmpty()
    val candidates = availableTargetsFor(items)
    return when (category) {
      ConversionSourceCategory.IMAGE ->
        if (currentExt == "jpg" || currentExt == "jpeg") ConversionTargetFormat.PNG
        else ConversionTargetFormat.JPG
      ConversionSourceCategory.PDF -> ConversionTargetFormat.PNG
      ConversionSourceCategory.TEXT -> ConversionTargetFormat.PDF
      ConversionSourceCategory.AUDIO ->
        if (currentExt == "m4a") ConversionTargetFormat.OPUS else ConversionTargetFormat.M4A
      ConversionSourceCategory.VIDEO ->
        if (currentExt == "mp4") ConversionTargetFormat.M4A else ConversionTargetFormat.MP4
    }.takeIf { it in candidates } ?: candidates.firstOrNull()
  }

  fun categoryLabel(category: ConversionSourceCategory): String =
    when (category) {
      ConversionSourceCategory.IMAGE -> "画像"
      ConversionSourceCategory.PDF -> "PDF"
      ConversionSourceCategory.TEXT -> "テキスト・文書"
      ConversionSourceCategory.AUDIO -> "音声"
      ConversionSourceCategory.VIDEO -> "動画"
    }

  fun isSameExtension(item: StorageItem, targetFormat: ConversionTargetFormat): Boolean {
    val normalized = normalizeExtension(item.extension) ?: return false
    return normalized == targetFormat.extension
  }

  fun anyItemHasSameExtension(items: List<StorageItem>, targetFormat: ConversionTargetFormat): Boolean =
    items.any { isSameExtension(it, targetFormat) }

  private fun normalizeExtension(rawExt: String?): String? {
    val lower = rawExt?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    return when (lower) {
      "jpeg" -> "jpg"
      "htm" -> "html"
      "markdown" -> "md"
      else -> lower
    }
  }

  fun supportedMimeFiltersForCategory(category: ConversionSourceCategory): Array<String> =
    when (category) {
      ConversionSourceCategory.IMAGE -> arrayOf("image/*")
      ConversionSourceCategory.PDF -> arrayOf("application/pdf")
      ConversionSourceCategory.TEXT ->
        arrayOf("text/*", "application/json", "application/xml")
      ConversionSourceCategory.AUDIO -> arrayOf("audio/*")
      ConversionSourceCategory.VIDEO -> arrayOf("video/*")
    }
}
