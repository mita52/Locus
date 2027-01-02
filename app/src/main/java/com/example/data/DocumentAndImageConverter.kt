package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

internal object DocumentAndImageConverter {

  private const val DEFAULT_PDF_IMAGE_MAX_DIM = 2400
  private const val MAX_TEXT_CONVERT_BYTES = 20 * 1024 * 1024
  private const val A4_WIDTH_PT = 595
  private const val A4_HEIGHT_PT = 842
  private val HTML_SCRIPT_STYLE_REGEX = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
  private val HTML_BR_REGEX = Regex("(?i)<br\\s*/?>")
  private val HTML_BLOCK_END_REGEX = Regex("(?i)</(p|div|h[1-6]|li|tr)>")
  private val HTML_TAG_REGEX = Regex("<[^>]+>")

  fun convertImageToImageFile(
    context: Context,
    sourceItem: StorageItem,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    destFile: File,
  ) {
    val decoded =
      decodeBitmapForConversion(
        context = context,
        item = sourceItem,
        maxDimensionPx = options.imageMaxDimensionPx,
      ) ?: throw IOException("画像を読み込めませんでした: ${sourceItem.displayName}")

    var prepared: Bitmap? = null
    try {
      prepared = prepareBitmapForTarget(decoded, targetFormat, options)
      destFile.parentFile?.mkdirs()
      FileOutputStream(destFile).use { fos ->
        encodeBitmapToStream(prepared, targetFormat, options, fos)
        fos.flush()
      }
      if (targetFormat == ConversionTargetFormat.JPG || targetFormat == ConversionTargetFormat.WEBP) {
        copyBasicExifTagsIfAvailable(context, sourceItem, destFile)
      }
    } finally {
      if (prepared != null && prepared !== decoded) {
        prepared.recycle()
      }
      decoded.recycle()
    }
  }

  fun convertImagesToPdfFile(
    context: Context,
    sourceItems: List<StorageItem>,
    options: ConversionOptions,
    destFile: File,
    onProgress: (Int) -> Unit = {},
  ) {
    if (sourceItems.isEmpty()) throw IllegalArgumentException("画像が選択されていません")
    val maxDim = options.imageMaxDimensionPx ?: DEFAULT_PDF_IMAGE_MAX_DIM
    val pdfDoc = PdfDocument()
    try {
      sourceItems.forEachIndexed { index, item ->
        val raw =
          decodeBitmapForConversion(context, item, maxDim)
            ?: throw IOException("画像を読み込めませんでした: ${item.displayName}")
        val upright = ensureSoftwareArgbBitmap(raw)
        try {
          val maxPageSide = 1600f
          val rawW = upright.width.coerceAtLeast(1).toFloat()
          val rawH = upright.height.coerceAtLeast(1).toFloat()
          val scale = min(1f, maxPageSide / max(rawW, rawH))
          val pageW = (rawW * scale).roundToInt().coerceAtLeast(1)
          val pageH = (rawH * scale).roundToInt().coerceAtLeast(1)

          val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
          val page = pdfDoc.startPage(pageInfo)
          page.canvas.drawColor(Color.WHITE)
          val dstRect = android.graphics.Rect(0, 0, pageW, pageH)
          page.canvas.drawBitmap(upright, null, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
          pdfDoc.finishPage(page)
          onProgress((((index + 1).toFloat() / sourceItems.size.toFloat()) * 90f).roundToInt())
        } finally {
          if (upright !== raw) upright.recycle()
          raw.recycle()
        }
      }

      destFile.parentFile?.mkdirs()
      FileOutputStream(destFile).use { fos ->
        pdfDoc.writeTo(fos)
        fos.flush()
      }
      onProgress(100)
    } finally {
      pdfDoc.close()
    }
  }

  fun convertPdfToImageFiles(
    context: Context,
    pdfItem: StorageItem,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    outputDir: File,
    singleFileDest: File?,
    onProgress: (Int) -> Unit = {},
  ): List<File> {
    if (targetFormat != ConversionTargetFormat.PNG && targetFormat != ConversionTargetFormat.JPG) {
      throw IllegalArgumentException("PDFから変換できる形式はPNGまたはJPGのみです")
    }
    var stagedTempPdf: File? = null
    val pfd =
      if (!pdfItem.isSaf) {
        val f = File(pdfItem.path)
        if (!f.exists() || !f.canRead()) throw IOException("PDFファイルが見つかりません")
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
      } else {
        val uri = Uri.parse(pdfItem.path)
        val directPfd =
          runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (directPfd != null) {
          directPfd
        } else {
          val tempPdf = File.createTempFile("locus_pdf_conv_", ".pdf", context.cacheDir)
          stagedTempPdf = tempPdf
          context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempPdf).use { out -> input.copyTo(out) }
          } ?: throw IOException("PDFファイルを開けませんでした")
          ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
        }
      }

    val writtenFiles = mutableListOf<File>()
    try {
      PdfRenderer(pfd).use { renderer ->
        val pageCount = renderer.pageCount
        if (pageCount <= 0) throw IOException("PDFにページが含まれていません")
        val targetW = options.pdfRenderQuality.targetWidthPx.coerceIn(720, 2400)
        if (pageCount > 1) {
          outputDir.mkdirs()
        }

        for (pageIndex in 0 until pageCount) {
          val outFile =
            if (pageCount == 1 && singleFileDest != null) {
              singleFileDest.also { it.parentFile?.mkdirs() }
            } else {
              val name =
                String.format(
                  Locale.US,
                  "page_%03d.%s",
                  pageIndex + 1,
                  targetFormat.extension,
                )
              File(outputDir, name)
            }

          renderer.openPage(pageIndex).use { page ->
            val srcW = page.width.coerceAtLeast(1)
            val srcH = page.height.coerceAtLeast(1)
            val ratio = srcH.toFloat() / srcW.toFloat()
            val bmpW = targetW
            val bmpH = (bmpW * ratio).roundToInt().coerceIn(240, 3600)
            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            try {
              Canvas(bitmap).drawColor(Color.WHITE)
              page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              FileOutputStream(outFile).use { fos ->
                encodeBitmapToStream(bitmap, targetFormat, options, fos)
                fos.flush()
              }
              writtenFiles.add(outFile)
            } finally {
              bitmap.recycle()
            }
          }
          onProgress((((pageIndex + 1).toFloat() / pageCount.toFloat()) * 100f).roundToInt())
        }
      }
    } finally {
      runCatching { pfd.close() }
      runCatching { stagedTempPdf?.delete() }
    }
    return writtenFiles
  }

  fun convertTextDocumentFile(
    context: Context,
    sourceItem: StorageItem,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    destFile: File,
    onProgress: (Int) -> Unit = {},
  ) {
    val rawBytes = readBoundedTextBytes(context, sourceItem)
    onProgress(20)
    val (decodedText, _) = TextEncodingUtils.detectCharsetAndDecode(rawBytes)
    val sourceExt = sourceItem.extension?.lowercase(Locale.ROOT).orEmpty()

    destFile.parentFile?.mkdirs()
    if (targetFormat == ConversionTargetFormat.PDF) {
      val textForPdf =
        if (sourceExt == "html" || sourceExt == "htm") stripHtmlTags(decodedText) else decodedText
      renderTextToPdf(
        title = sourceItem.displayName,
        content = textForPdf,
        destFile = destFile,
        onProgress = onProgress,
      )
      return
    }

    val transformed = transformTextContent(decodedText, sourceExt, targetFormat, options.textTargetCharset)
    onProgress(70)
    val charset =
      runCatching { Charset.forName(options.textTargetCharset.charsetName) }
        .getOrDefault(StandardCharsets.UTF_8)
    FileOutputStream(destFile).use { fos ->
      if (options.textTargetCharset.writeBom) {
        when (options.textTargetCharset) {
          TextTargetCharset.UTF_8_BOM -> fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
          TextTargetCharset.UTF_16LE -> fos.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
          else -> Unit
        }
      }
      fos.write(transformed.toByteArray(charset))
      fos.flush()
    }
    onProgress(100)
  }

  internal fun transformTextContent(
    text: String,
    sourceExt: String,
    targetFormat: ConversionTargetFormat,
    targetCharset: TextTargetCharset,
  ): String {
    val normalizedNewlines = text.replace("\r\n", "\n").replace("\r", "\n")
    return when (targetFormat) {
      ConversionTargetFormat.HTML -> {
        if (sourceExt == "html" || sourceExt == "htm") {
          normalizedNewlines
        } else {
          buildHtmlFromText(normalizedNewlines, isMarkdown = (sourceExt == "md" || sourceExt == "markdown"), charset = targetCharset)
        }
      }
      ConversionTargetFormat.TXT -> {
        if (sourceExt == "html" || sourceExt == "htm") stripHtmlTags(normalizedNewlines)
        else normalizedNewlines
      }
      ConversionTargetFormat.MD -> {
        if (sourceExt == "html" || sourceExt == "htm") stripHtmlTags(normalizedNewlines)
        else normalizedNewlines
      }
      ConversionTargetFormat.CSV -> {
        when {
          sourceExt == "tsv" -> normalizedNewlines.lines().joinToString("\n") { line ->
            line.split('\t').joinToString(",") { cell -> escapeCsvCell(cell) }
          }
          sourceExt == "json" -> jsonToCsvOrFallback(normalizedNewlines)
          else -> normalizedNewlines
        }
      }
      ConversionTargetFormat.JSON -> {
        when {
          sourceExt == "json" -> prettyPrintJsonOrFallback(normalizedNewlines)
          sourceExt == "csv" -> csvToJson(normalizedNewlines)
          else -> {
            val root = JSONObject()
            root.put("lines", JSONArray(normalizedNewlines.lines()))
            root.toString(2)
          }
        }
      }
      ConversionTargetFormat.XML -> {
        if (sourceExt == "xml") {
          normalizedNewlines
        } else {
          val escaped = escapeXml(normalizedNewlines)
          "<?xml version=\"1.0\" encoding=\"${targetCharset.charsetName}\"?>\n<document>\n  <content>$escaped</content>\n</document>\n"
        }
      }
      else -> normalizedNewlines
    }
  }

  internal fun renderTextToPdf(
    title: String,
    content: String,
    destFile: File,
    onProgress: (Int) -> Unit = {},
  ) {
    val pdfDoc = PdfDocument()
    try {
      val marginX = 44f
      val marginTop = 52f
      val marginBottom = 48f
      val usableW = (A4_WIDTH_PT - marginX * 2f).roundToInt().coerceAtLeast(100)
      val usableH = (A4_HEIGHT_PT - marginTop - marginBottom)

      val bodyPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.BLACK
          textSize = 10.5f
        }
      val footerPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.DKGRAY
          textSize = 8.5f
          textAlign = Paint.Align.CENTER
        }

      val normalizedText =
        if (content.isEmpty()) " " else content.replace("\r\n", "\n").replace("\r", "\n")

      val fullLayout =
        StaticLayout.Builder
          .obtain(normalizedText, 0, normalizedText.length, bodyPaint, usableW)
          .setAlignment(Layout.Alignment.ALIGN_NORMAL)
          .setLineSpacing(2.5f, 1.15f)
          .setIncludePad(true)
          .build()

      val totalLines = fullLayout.lineCount.coerceAtLeast(1)
      var lineIndex = 0
      var pageNumber = 1

      while (lineIndex < totalLines) {
        val pageStartTop = fullLayout.getLineTop(lineIndex)
        var endLine = lineIndex
        while (endLine < totalLines) {
          val lineBottom = fullLayout.getLineBottom(endLine) - pageStartTop
          if (lineBottom > usableH && endLine > lineIndex) {
            break
          }
          endLine++
        }

        val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, pageNumber).create()
        val page = pdfDoc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        val clipBottom = (marginTop + (fullLayout.getLineBottom(endLine - 1) - pageStartTop)).coerceAtMost(A4_HEIGHT_PT - marginBottom)
        canvas.save()
        canvas.clipRect(marginX, marginTop, marginX + usableW, clipBottom)
        canvas.translate(marginX, marginTop - pageStartTop)
        fullLayout.draw(canvas)
        canvas.restore()

        canvas.drawText(
          "$title  -  $pageNumber",
          A4_WIDTH_PT / 2f,
          A4_HEIGHT_PT - 22f,
          footerPaint,
        )
        pdfDoc.finishPage(page)

        onProgress(((endLine.toFloat() / totalLines.toFloat()) * 85f).roundToInt())
        lineIndex = endLine
        pageNumber++
      }

      destFile.parentFile?.mkdirs()
      FileOutputStream(destFile).use { fos ->
        pdfDoc.writeTo(fos)
        fos.flush()
      }
      onProgress(100)
    } finally {
      pdfDoc.close()
    }
  }

  internal fun writeBmp24(bitmap: Bitmap, out: OutputStream) {
    val w = bitmap.width
    val h = bitmap.height
    val rowBytesUnpadded = w * 3
    val padding = (4 - (rowBytesUnpadded % 4)) % 4
    val rowStride = rowBytesUnpadded + padding
    val pixelDataSize = rowStride * h
    val fileSize = 54 + pixelDataSize

    val header =
      ByteBuffer.allocate(54).order(ByteOrder.LITTLE_ENDIAN).apply {
        put('B'.code.toByte())
        put('M'.code.toByte())
        putInt(fileSize)
        putShort(0)
        putShort(0)
        putInt(54)
        putInt(40) // BITMAPINFOHEADER
        putInt(w)
        putInt(h) // positive height -> bottom-up BMP
        putShort(1) // planes
        putShort(24) // bits per pixel
        putInt(0) // BI_RGB
        putInt(pixelDataSize)
        putInt(2835) // 72 DPI
        putInt(2835)
        putInt(0)
        putInt(0)
      }.array()
    out.write(header)

    val rowPixels = IntArray(w)
    val rowBytes = ByteArray(rowStride)
    for (y in (h - 1) downTo 0) {
      bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
      var dstIdx = 0
      for (x in 0 until w) {
        val px = rowPixels[x]
        rowBytes[dstIdx++] = (px and 0xFF).toByte() // B
        rowBytes[dstIdx++] = ((px ushr 8) and 0xFF).toByte() // G
        rowBytes[dstIdx++] = ((px ushr 16) and 0xFF).toByte() // R
      }
      for (p in 0 until padding) {
        rowBytes[dstIdx++] = 0
      }
      out.write(rowBytes)
    }
  }

  private fun encodeBitmapToStream(
    bitmap: Bitmap,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    out: OutputStream,
  ) {
    val quality = options.imageQuality.coerceIn(10, 100)
    when (targetFormat) {
      ConversionTargetFormat.JPG -> {
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
          throw IOException("JPGエンコードに失敗しました")
        }
      }
      ConversionTargetFormat.PNG -> {
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
          throw IOException("PNGエンコードに失敗しました")
        }
      }
      ConversionTargetFormat.WEBP -> {
        val format =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (options.imageWebpLossless) Bitmap.CompressFormat.WEBP_LOSSLESS
            else Bitmap.CompressFormat.WEBP_LOSSY
          } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
          }
        val effectiveQuality = if (options.imageWebpLossless) 100 else quality
        if (!bitmap.compress(format, effectiveQuality, out)) {
          throw IOException("WebPエンコードに失敗しました")
        }
      }
      ConversionTargetFormat.BMP -> writeBmp24(bitmap, out)
      else -> throw IllegalArgumentException("未対応の画像出力形式です: ${targetFormat.extension}")
    }
  }

  private fun prepareBitmapForTarget(
    source: Bitmap,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
  ): Bitmap {
    var working = ensureSoftwareArgbBitmap(source)
    val maxDim = options.imageMaxDimensionPx
    if (maxDim != null && maxDim > 0) {
      val longest = max(working.width, working.height)
      if (longest > maxDim) {
        val scale = maxDim.toFloat() / longest.toFloat()
        val dstW = (working.width * scale).roundToInt().coerceAtLeast(1)
        val dstH = (working.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(working, dstW, dstH, true)
        if (scaled !== working && working !== source) {
          working.recycle()
        }
        working = scaled
      }
    }

    val needsOpaqueFill =
      (targetFormat == ConversionTargetFormat.JPG || targetFormat == ConversionTargetFormat.BMP) &&
        working.hasAlpha()
    if (needsOpaqueFill) {
      val bgColor = if (options.imageTransparentBgWhite) Color.WHITE else Color.BLACK
      val flattened = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(flattened)
      canvas.drawColor(bgColor)
      canvas.drawBitmap(working, 0f, 0f, null)
      if (working !== source) {
        working.recycle()
      }
      working = flattened
    }
    return working
  }

  private fun decodeBitmapForConversion(
    context: Context,
    item: StorageItem,
    maxDimensionPx: Int?,
  ): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val decoded =
        runCatching {
          val source =
            if (item.isSaf || item.path.startsWith("content://", ignoreCase = true)) {
              ImageDecoder.createSource(context.contentResolver, Uri.parse(item.path))
            } else {
              ImageDecoder.createSource(File(item.path))
            }
          ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            if (maxDimensionPx != null && maxDimensionPx > 0) {
              val w = info.size.width.coerceAtLeast(1)
              val h = info.size.height.coerceAtLeast(1)
              val longest = max(w, h)
              if (longest > maxDimensionPx) {
                val ratio = maxDimensionPx.toFloat() / longest.toFloat()
                decoder.setTargetSize(
                  (w * ratio).roundToInt().coerceAtLeast(1),
                  (h * ratio).roundToInt().coerceAtLeast(1),
                )
              }
            }
          }
        }.getOrNull()
      if (decoded != null) return decoded
    }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openInputStream(context, item)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val rawW = bounds.outWidth
    val rawH = bounds.outHeight
    if (rawW <= 0 || rawH <= 0) return null

    val cap = maxDimensionPx ?: 4096
    var sampleSize = 1
    while (max(rawW / sampleSize, rawH / sampleSize) > cap * 2) {
      sampleSize *= 2
    }
    val opts =
      BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
    val bitmap = openInputStream(context, item)?.use { BitmapFactory.decodeStream(it, null, opts) }
      ?: return null

    val exifRotation = readExifOrientation(context, item)
    if (exifRotation == ExifInterface.ORIENTATION_NORMAL || exifRotation == ExifInterface.ORIENTATION_UNDEFINED) {
      return bitmap
    }
    val matrix = Matrix()
    when (exifRotation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
      else -> return bitmap
    }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
  }

  private fun ensureSoftwareArgbBitmap(bitmap: Bitmap): Bitmap {
    if (bitmap.config == Bitmap.Config.ARGB_8888) return bitmap
    return bitmap.copy(Bitmap.Config.ARGB_8888, false)
  }

  private fun readExifOrientation(context: Context, item: StorageItem): Int {
    return runCatching {
      openInputStream(context, item)?.use { input ->
        ExifInterface(input).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
      } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
  }

  private fun copyBasicExifTagsIfAvailable(
    context: Context,
    sourceItem: StorageItem,
    destFile: File,
  ) {
    runCatching {
      val srcExif = openInputStream(context, sourceItem)?.use { ExifInterface(it) } ?: return
      val dstExif = ExifInterface(destFile.absolutePath)
      val tags =
        listOf(
          ExifInterface.TAG_DATETIME_ORIGINAL,
          ExifInterface.TAG_DATETIME_DIGITIZED,
          ExifInterface.TAG_MAKE,
          ExifInterface.TAG_MODEL,
          ExifInterface.TAG_EXPOSURE_TIME,
          ExifInterface.TAG_F_NUMBER,
          ExifInterface.TAG_ISO_SPEED_RATINGS,
          ExifInterface.TAG_FOCAL_LENGTH,
          ExifInterface.TAG_GPS_LATITUDE,
          ExifInterface.TAG_GPS_LATITUDE_REF,
          ExifInterface.TAG_GPS_LONGITUDE,
          ExifInterface.TAG_GPS_LONGITUDE_REF,
        )
      var modified = false
      for (tag in tags) {
        val value = srcExif.getAttribute(tag)
        if (!value.isNullOrBlank()) {
          dstExif.setAttribute(tag, value)
          modified = true
        }
      }
      if (modified) {
        dstExif.setAttribute(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL.toString(),
        )
        dstExif.saveAttributes()
      }
    }
  }

  private fun readBoundedTextBytes(context: Context, item: StorageItem): ByteArray {
    val input =
      openInputStream(context, item) ?: throw IOException("ファイルを開けませんでした: ${item.displayName}")
    return input.use { stream ->
      val out = ByteArrayOutputStream()
      val buf = ByteArray(8192)
      var total = 0
      while (true) {
        val read = stream.read(buf)
        if (read <= 0) break
        if (total + read > MAX_TEXT_CONVERT_BYTES) {
          throw IOException("テキスト変換は20MB以下のファイルに対応しています")
        }
        out.write(buf, 0, read)
        total += read
      }
      out.toByteArray()
    }
  }

  private fun openInputStream(context: Context, item: StorageItem): InputStream? {
    return if (item.isSaf || item.path.startsWith("content://", ignoreCase = true)) {
      runCatching { context.contentResolver.openInputStream(Uri.parse(item.path)) }.getOrNull()
    } else {
      val f = File(item.path)
      if (f.exists() && f.canRead()) runCatching { FileInputStream(f) }.getOrNull() else null
    }
  }

  private fun buildHtmlFromText(
    text: String,
    isMarkdown: Boolean,
    charset: TextTargetCharset,
  ): String {
    val body =
      text.lines().joinToString("\n") { line ->
        val trimmed = line.trim()
        when {
          isMarkdown && trimmed.startsWith("### ") -> "<h3>${escapeHtml(trimmed.removePrefix("### "))}</h3>"
          isMarkdown && trimmed.startsWith("## ") -> "<h2>${escapeHtml(trimmed.removePrefix("## "))}</h2>"
          isMarkdown && trimmed.startsWith("# ") -> "<h1>${escapeHtml(trimmed.removePrefix("# "))}</h1>"
          isMarkdown && (trimmed.startsWith("- ") || trimmed.startsWith("* ")) ->
            "<li>${escapeHtml(trimmed.substring(2))}</li>"
          trimmed.isEmpty() -> "<br/>"
          else -> "<p>${escapeHtml(line)}</p>"
        }
      }
    return """
      <!DOCTYPE html>
      <html>
      <head>
        <meta charset="${charset.charsetName}"/>
        <style>body{font-family:sans-serif;line-height:1.6;padding:24px;max-width:780px;margin:auto;}</style>
      </head>
      <body>
      $body
      </body>
      </html>
    """.trimIndent() + "\n"
  }

  private fun stripHtmlTags(html: String): String {
    return html
      .replace(HTML_SCRIPT_STYLE_REGEX, "")
      .replace(HTML_BR_REGEX, "\n")
      .replace(HTML_BLOCK_END_REGEX, "\n")
      .replace(HTML_TAG_REGEX, "")
      .replace("&nbsp;", " ")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .trim()
  }

  private fun escapeHtml(text: String): String =
    text
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")

  private fun escapeXml(text: String): String =
    escapeHtml(text).replace("'", "&apos;")

  private fun escapeCsvCell(cell: String): String {
    val needsQuotes = cell.contains(',') || cell.contains('"') || cell.contains('\n')
    return if (needsQuotes) "\"${cell.replace("\"", "\"\"")}\"" else cell
  }

  private fun jsonToCsvOrFallback(jsonText: String): String {
    return runCatching {
      val arr = JSONArray(jsonText.trim())
      if (arr.length() == 0) return ""
      val headers = linkedSetOf<String>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        obj.keys().forEach { headers.add(it) }
      }
      if (headers.isEmpty()) return jsonText
      val sb = StringBuilder()
      sb.append(headers.joinToString(",") { escapeCsvCell(it) }).append('\n')
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: JSONObject()
        sb.append(headers.joinToString(",") { key -> escapeCsvCell(obj.opt(key)?.toString().orEmpty()) })
          .append('\n')
      }
      sb.toString()
    }.getOrDefault(jsonText)
  }

  private fun prettyPrintJsonOrFallback(jsonText: String): String {
    val trimmed = jsonText.trim()
    return runCatching {
      when {
        trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
        trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
        else -> jsonText
      }
    }.getOrDefault(jsonText)
  }

  private fun csvToJson(csvText: String): String {
    val rows = parseCsvRows(csvText).filter { row -> row.any { it.isNotBlank() } }
    if (rows.isEmpty()) return "[]"
    val headers = rows.first().mapIndexed { idx, h -> h.trim().ifBlank { "col_${idx + 1}" } }
    val arr = JSONArray()
    for (r in 1 until rows.size) {
      val cols = rows[r]
      val obj = JSONObject()
      headers.forEachIndexed { colIdx, key ->
        obj.put(key, cols.getOrElse(colIdx) { "" })
      }
      arr.put(obj)
    }
    return arr.toString(2)
  }

  private fun parseCsvRows(csvText: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var currentRow = mutableListOf<String>()
    val currentCell = StringBuilder()
    var inQuotes = false
    var i = 0
    val normalized = csvText.replace("\r\n", "\n").replace('\r', '\n')
    while (i < normalized.length) {
      val ch = normalized[i]
      if (inQuotes) {
        if (ch == '"') {
          if (i + 1 < normalized.length && normalized[i + 1] == '"') {
            currentCell.append('"')
            i += 2
            continue
          } else {
            inQuotes = false
          }
        } else {
          currentCell.append(ch)
        }
      } else {
        when (ch) {
          '"' -> inQuotes = true
          ',' -> {
            currentRow.add(currentCell.toString())
            currentCell.setLength(0)
          }
          '\n' -> {
            currentRow.add(currentCell.toString())
            currentCell.setLength(0)
            rows.add(currentRow)
            currentRow = mutableListOf()
          }
          else -> currentCell.append(ch)
        }
      }
      i++
    }
    if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
      currentRow.add(currentCell.toString())
      rows.add(currentRow)
    }
    return rows
  }
}
