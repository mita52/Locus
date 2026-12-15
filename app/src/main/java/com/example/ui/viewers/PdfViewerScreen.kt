package com.example.ui.viewers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.ui.theme.LocusMonoFamily
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class PdfDocumentSession(
  val descriptor: ParcelFileDescriptor,
  val renderer: PdfRenderer,
) {
  val pageCount: Int = renderer.pageCount
  val mutex = Mutex()
  @Volatile
  var isClosed: Boolean = false
    private set
  val aspectRatioCache = ConcurrentHashMap<Int, Float>()
  val pageBitmapCache =
    object : LruCache<Int, ImageBitmap>(24 * 1024 * 1024) {
      override fun sizeOf(key: Int, value: ImageBitmap): Int {
        return (value.width * value.height * 4).coerceAtLeast(1)
      }
    }

  suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Pair<ImageBitmap?, Float> {
    if (isClosed) {
      return null to (aspectRatioCache[pageIndex] ?: 0.707f)
    }
    pageBitmapCache.get(pageIndex)?.let { cached ->
      val ratio = aspectRatioCache[pageIndex] ?: (cached.width.toFloat() / cached.height.coerceAtLeast(1))
      return cached to ratio
    }
    return withContext(Dispatchers.IO) {
      if (isClosed) {
        return@withContext null to (aspectRatioCache[pageIndex] ?: 0.707f)
      }
      pageBitmapCache.get(pageIndex)?.let { cached ->
        val ratio = aspectRatioCache[pageIndex] ?: (cached.width.toFloat() / cached.height.coerceAtLeast(1))
        return@withContext cached to ratio
      }
      mutex.withLock {
        if (isClosed) {
          return@withLock null to (aspectRatioCache[pageIndex] ?: 0.707f)
        }
        pageBitmapCache.get(pageIndex)?.let { cached ->
          val ratio = aspectRatioCache[pageIndex] ?: (cached.width.toFloat() / cached.height.coerceAtLeast(1))
          return@withLock cached to ratio
        }
        runCatching {
          renderer.openPage(pageIndex).use { page ->
            val pageW = page.width.coerceAtLeast(1)
            val pageH = page.height.coerceAtLeast(1)
            val ratio = (pageW.toFloat() / pageH.toFloat()).coerceIn(0.35f, 3.0f)
            aspectRatioCache[pageIndex] = ratio

            val safeTargetW = targetWidthPx.coerceIn(480, 1800)
            val safeTargetH = (safeTargetW / ratio).roundToInt().coerceIn(240, 2800)
            val bitmap = Bitmap.createBitmap(safeTargetW, safeTargetH, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val imageBitmap = bitmap.asImageBitmap()
            pageBitmapCache.put(pageIndex, imageBitmap)
            imageBitmap to ratio
          }
        }.getOrElse {
          null to (aspectRatioCache[pageIndex] ?: 0.707f)
        }
      }
    }
  }

  fun close() {
    if (isClosed) return
    isClosed = true
    pageBitmapCache.evictAll()
    if (mutex.tryLock()) {
      try {
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
      } finally {
        mutex.unlock()
      }
    } else {
      CoroutineScope(Dispatchers.IO).launch {
        mutex.withLock {
          runCatching { renderer.close() }
          runCatching { descriptor.close() }
        }
      }
    }
  }
}

@Composable
fun PdfViewerScreen(
  item: StorageItem,
  isActive: Boolean = true,
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val coroutineScope = rememberCoroutineScope()

  var session by remember(item.path) { mutableStateOf<PdfDocumentSession?>(null) }
  var isLoading by remember(item.path) { mutableStateOf(true) }
  var errorMessage by remember(item.path) { mutableStateOf<String?>(null) }

  var zoomScale by remember(item.path) { mutableFloatStateOf(1f) }
  var panOffsetX by remember(item.path) { mutableFloatStateOf(0f) }
  var containerWidthPx by remember { mutableIntStateOf(1080) }
  var showJumpDialog by remember { mutableStateOf(false) }

  val listState = rememberLazyListState()
  val currentPageIndex by remember { derivedStateOf { listState.firstVisibleItemIndex } }

  LaunchedEffect(item.path) {
    isLoading = true
    errorMessage = null
    val result =
      withContext(Dispatchers.IO) {
        runCatching {
          val pfd =
            if (item.isSaf) {
              context.contentResolver.openFileDescriptor(Uri.parse(item.path), "r")
                ?: throw IllegalStateException("ファイルを開けません")
            } else {
              val file = File(item.effectiveLocalPath)
              if (!file.exists() || !file.canRead()) {
                throw IllegalStateException("ファイルが見つからないか読み取れません")
              }
              ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
          val renderer =
            try {
              PdfRenderer(pfd)
            } catch (sec: SecurityException) {
              runCatching { pfd.close() }
              throw sec
            } catch (t: Throwable) {
              runCatching { pfd.close() }
              throw t
            }
          PdfDocumentSession(pfd, renderer)
        }
      }
    result
      .onSuccess { opened ->
        session = opened
        isLoading = false
      }
      .onFailure { err ->
        isLoading = false
        errorMessage =
          if (err is SecurityException) {
            context.getString(R.string.viewer_pdf_password_error)
          } else {
            context.getString(
              R.string.viewer_pdf_error,
              err.localizedMessage ?: "",
            )
          }
      }
  }

  DisposableEffect(session) {
    val activeSession = session
    onDispose {
      activeSession?.close()
    }
  }

  val totalPages = session?.pageCount ?: 0
  val subtitle =
    buildString {
      if (totalPages > 0) {
        append(stringResource(R.string.viewer_pdf_page_counter, currentPageIndex + 1, totalPages))
        append(" • ")
      }
      append(FileFormatUtils.formatFileSize(item.sizeBytes))
    }

  ViewerScaffold(
    title = item.displayName,
    subtitle = subtitle,
    backHandlerEnabled = isActive,
    onBack = onBack,
    onOpenExternal = { onOpenExternal(item) },
    onViewDetails = { onViewDetails(item) },
    onShare = { onShare(item) },
    extraActions = {
      if (zoomScale > 1.02f) {
        IconButton(
          onClick = {
            zoomScale = 1f
            panOffsetX = 0f
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_zoom_reset_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.ZoomOutMap,
            contentDescription = stringResource(R.string.viewer_zoom_reset),
          )
        }
      }
    },
  ) { modifier ->
    Box(
      modifier =
        modifier
          .background(colors.surfaceContainerLowest)
          .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(480) }
          .testTag("pdf_viewer_root"),
    ) {
      when {
        isLoading -> {
          CircularProgressIndicator(
            color = colors.primary,
            modifier = Modifier.align(Alignment.Center),
          )
        }
        errorMessage != null -> {
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(
              modifier =
                Modifier.size(64.dp)
                  .clip(RoundedCornerShape(18.dp))
                  .background(colors.surfaceContainerLow),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.PictureAsPdf,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(30.dp),
              )
            }
            Text(
              text = errorMessage.orEmpty(),
              style = typography.bodyMedium,
              color = colors.onSurface,
              textAlign = TextAlign.Center,
            )
            Button(
              onClick = { onOpenExternal(item) },
              shape = RoundedCornerShape(12.dp),
            ) {
              Text(stringResource(R.string.viewer_unsupported_open_external))
            }
          }
        }
        session == null || totalPages <= 0 -> {
          Text(
            text = stringResource(R.string.viewer_pdf_empty),
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Center),
          )
        }
        else -> {
          val activeSession = session!!
          Box(
            modifier =
              Modifier.fillMaxSize()
                .pointerInput(item.path) {
                  detectTapGestures(
                    onDoubleTap = {
                      if (zoomScale > 1.02f) {
                        zoomScale = 1f
                        panOffsetX = 0f
                      } else {
                        zoomScale = 2.0f
                      }
                    },
                  )
                }
                .pointerInput(item.path, containerWidthPx) {
                  awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                      val event = awaitPointerEvent()
                      val pressedCount = event.changes.count { it.pressed }
                      if (pressedCount >= 2) {
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                        zoomScale = nextScale
                        if (nextScale <= 1.02f) {
                          zoomScale = 1f
                          panOffsetX = 0f
                        } else {
                          val maxX = (containerWidthPx * (nextScale - 1f)) / 2f
                          panOffsetX = (panOffsetX + panChange.x).coerceIn(-maxX, maxX)
                        }
                        event.changes.forEach { it.consume() }
                      } else if (pressedCount == 1 && zoomScale > 1.02f) {
                        val change = event.changes.first()
                        val delta = change.positionChange()
                        if (abs(delta.x) > abs(delta.y) && abs(delta.x) > 1f) {
                          val maxX = (containerWidthPx * (zoomScale - 1f)) / 2f
                          panOffsetX = (panOffsetX + delta.x).coerceIn(-maxX, maxX)
                          change.consume()
                        }
                      }
                    } while (event.changes.any { it.pressed })
                  }
                },
          ) {
            val renderWidthPx = (containerWidthPx * 1.35f).roundToInt().coerceIn(720, 1600)
            LazyColumn(
              state = listState,
              contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 84.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              modifier =
                Modifier.fillMaxSize()
                  .graphicsLayer(
                    scaleX = zoomScale,
                    scaleY = zoomScale,
                    translationX = panOffsetX,
                  )
                  .testTag("pdf_page_list"),
            ) {
              items(count = totalPages, key = { page -> page }) { pageIndex ->
                PdfPageCard(
                  session = activeSession,
                  pageIndex = pageIndex,
                  renderWidthPx = renderWidthPx,
                )
              }
            }
          }

          // Floating bottom page navigation & jump pill
          if (totalPages > 1) {
            Surface(
              color = colors.surfaceContainerHigh.copy(alpha = 0.94f),
              shape = RoundedCornerShape(999.dp),
              tonalElevation = 4.dp,
              border = BorderStroke(0.5.dp, colors.outlineVariant),
              modifier =
                Modifier.align(Alignment.BottomCenter)
                  .padding(bottom = 16.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              ) {
                IconButton(
                  onClick = {
                    val target = (currentPageIndex - 1).coerceAtLeast(0)
                    coroutineScope.launch { listState.animateScrollToItem(target) }
                  },
                  enabled = currentPageIndex > 0,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_prev_page"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.viewer_pdf_prev_page),
                  )
                }

                Text(
                  text =
                    stringResource(
                      R.string.viewer_pdf_page_counter,
                      currentPageIndex + 1,
                      totalPages,
                    ),
                  style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
                  color = colors.onSurface,
                  modifier =
                    Modifier.clip(RoundedCornerShape(12.dp))
                      .clickable { showJumpDialog = true }
                      .padding(horizontal = 12.dp, vertical = 8.dp)
                      .testTag("pdf_page_counter"),
                )

                IconButton(
                  onClick = {
                    val target = (currentPageIndex + 1).coerceAtMost(totalPages - 1)
                    coroutineScope.launch { listState.animateScrollToItem(target) }
                  },
                  enabled = currentPageIndex < totalPages - 1,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_next_page"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.viewer_pdf_next_page),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showJumpDialog && totalPages > 0) {
    PdfJumpPageDialog(
      currentPage = currentPageIndex + 1,
      totalPages = totalPages,
      onJump = { targetOneBased ->
        showJumpDialog = false
        coroutineScope.launch {
          listState.scrollToItem((targetOneBased - 1).coerceIn(0, totalPages - 1))
        }
      },
      onDismiss = { showJumpDialog = false },
    )
  }
}

@Composable
private fun PdfPageCard(
  session: PdfDocumentSession,
  pageIndex: Int,
  renderWidthPx: Int,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var bitmap by remember(session, pageIndex) { mutableStateOf(session.pageBitmapCache.get(pageIndex)) }
  var aspectRatio by remember(session, pageIndex) {
    mutableFloatStateOf(session.aspectRatioCache[pageIndex] ?: 0.707f)
  }

  LaunchedEffect(session, pageIndex, renderWidthPx) {
    val (rendered, ratio) = session.renderPage(pageIndex, renderWidthPx)
    aspectRatio = ratio
    bitmap = rendered
  }

  Surface(
    color = androidx.compose.ui.graphics.Color.White,
    shape = RoundedCornerShape(10.dp),
    shadowElevation = 2.dp,
    border = BorderStroke(0.5.dp, colors.outlineVariant),
    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
  ) {
    Box(
      modifier = Modifier.fillMaxWidth().aspectRatio(aspectRatio),
      contentAlignment = Alignment.Center,
    ) {
      val readyBitmap = bitmap
      if (readyBitmap != null) {
        Image(
          bitmap = readyBitmap,
          contentDescription =
            stringResource(R.string.viewer_pdf_page_counter, pageIndex + 1, session.pageCount),
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          CircularProgressIndicator(
            color = colors.primary,
            strokeWidth = 2.dp,
            modifier = Modifier.size(28.dp),
          )
          Text(
            text = "${pageIndex + 1}",
            style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
            color = colors.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun PdfJumpPageDialog(
  currentPage: Int,
  totalPages: Int,
  onJump: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  var pageText by remember { mutableStateOf(currentPage.toString()) }
  val parsed = pageText.trim().toIntOrNull()
  val isValid = parsed != null && parsed in 1..totalPages

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.viewer_pdf_jump_title)) },
    text = {
      OutlinedTextField(
        value = pageText,
        onValueChange = { next ->
          if (next.length <= 6 && next.all { it.isDigit() }) {
            pageText = next
          }
        },
        label = { Text(stringResource(R.string.viewer_pdf_jump_hint, totalPages)) },
        singleLine = true,
        keyboardOptions =
          KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Go,
          ),
        keyboardActions =
          KeyboardActions(
            onGo = {
              if (isValid && parsed != null) onJump(parsed)
            },
          ),
        modifier = Modifier.fillMaxWidth().testTag("pdf_jump_input"),
      )
    },
    confirmButton = {
      TextButton(
        onClick = { if (parsed != null) onJump(parsed) },
        enabled = isValid,
        modifier = Modifier.testTag("pdf_jump_confirm"),
      ) {
        Text(stringResource(R.string.viewer_pdf_jump_action))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
