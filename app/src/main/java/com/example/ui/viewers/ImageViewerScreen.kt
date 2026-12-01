package com.example.ui.viewers

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.FileOpener
import com.example.data.StorageItem

@Composable
fun ImageViewerScreen(
  items: List<StorageItem>,
  initialIndex: Int,
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))) {
    items.size
  }

  val imageLoader = remember(context) {
    ImageLoader.Builder(context)
      .components {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          add(ImageDecoderDecoder.Factory())
        } else {
          add(GifDecoder.Factory())
        }
      }
      .build()
  }

  DisposableEffect(imageLoader) {
    onDispose { imageLoader.shutdown() }
  }

  val currentItem = items.getOrElse(pagerState.currentPage) { items.first() }
  var currentZoomScale by remember(pagerState.currentPage) { mutableFloatStateOf(1f) }
  var resetTrigger by remember(pagerState.currentPage) { mutableStateOf(0) }

  val subtitle =
    buildString {
      if (items.size > 1) {
        append(stringResource(R.string.viewer_image_counter_format, pagerState.currentPage + 1, items.size))
        append(" • ")
      }
      append(FileFormatUtils.formatFileSize(currentItem.sizeBytes))
    }

  ViewerScaffold(
    title = currentItem.displayName,
    subtitle = subtitle,
    onBack = onBack,
    onOpenExternal = { onOpenExternal(currentItem) },
    onViewDetails = { onViewDetails(currentItem) },
    onShare = { onShare(currentItem) },
    extraActions = {
      if (currentZoomScale > 1.02f) {
        IconButton(
          onClick = { resetTrigger++ },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("image_zoom_reset_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.ZoomOutMap,
            contentDescription = stringResource(R.string.viewer_zoom_reset),
          )
        }
      }
    },
  ) { modifier ->
    HorizontalPager(
      state = pagerState,
      userScrollEnabled = currentZoomScale <= 1.02f,
      modifier = modifier.background(colors.background).testTag("image_viewer_pager"),
    ) { page ->
      val pageItem = items[page]
      ZoomableImagePage(
        item = pageItem,
        imageLoader = imageLoader,
        resetSignal = if (page == pagerState.currentPage) resetTrigger else 0,
        onScaleChanged = { newScale ->
          if (page == pagerState.currentPage) {
            currentZoomScale = newScale
          }
        },
        onOpenExternal = { onOpenExternal(pageItem) },
      )
    }
  }
}

@Composable
private fun ZoomableImagePage(
  item: StorageItem,
  imageLoader: ImageLoader,
  resetSignal: Int,
  onScaleChanged: (Float) -> Unit,
  onOpenExternal: () -> Unit,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var scale by remember(item.path, resetSignal) { mutableFloatStateOf(1f) }
  var offset by remember(item.path, resetSignal) { mutableStateOf(Offset.Zero) }
  var containerSize by remember { mutableStateOf(IntSize.Zero) }

  val uri = remember(item.path) { FileOpener.resolveInternalPlaybackUri(item) }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .onSizeChanged { containerSize = it }
        .pointerInput(item.path) {
          detectTapGestures(
            onDoubleTap = {
              if (scale > 1.02f) {
                scale = 1f
                offset = Offset.Zero
              } else {
                scale = 2.5f
              }
              onScaleChanged(scale)
            },
          )
        }
        .pointerInput(item.path) {
          detectTransformGestures { _, pan, zoom, _ ->
            val nextScale = (scale * zoom).coerceIn(1f, 5f)
            if (nextScale <= 1.02f) {
              scale = 1f
              offset = Offset.Zero
            } else {
              val maxX = (containerSize.width * (nextScale - 1f)) / 2f
              val maxY = (containerSize.height * (nextScale - 1f)) / 2f
              val nextOffset = offset + pan
              offset =
                Offset(
                  x = nextOffset.x.coerceIn(-maxX, maxX),
                  y = nextOffset.y.coerceIn(-maxY, maxY),
                )
              scale = nextScale
            }
            onScaleChanged(scale)
          }
        },
    contentAlignment = Alignment.Center,
  ) {
    SubcomposeAsyncImage(
      model =
        ImageRequest.Builder(context)
          .data(uri)
          .crossfade(true)
          .build(),
      imageLoader = imageLoader,
      contentDescription = item.displayName,
      contentScale = ContentScale.Fit,
      modifier =
        Modifier.fillMaxSize()
          .graphicsLayer(
            scaleX = scale,
            scaleY = scale,
            translationX = offset.x,
            translationY = offset.y,
          ),
      loading = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = colors.primary, strokeWidth = 2.5.dp)
        }
      },
      error = {
        Column(
          modifier = Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Box(
            modifier =
              Modifier.size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceContainerLow),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.BrokenImage,
              contentDescription = null,
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(30.dp),
            )
          }
          Spacer(modifier = Modifier.height(14.dp))
          Text(
            text = stringResource(R.string.open_file_error, item.displayName),
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(12.dp))
          Button(onClick = onOpenExternal, shape = RoundedCornerShape(12.dp)) {
            Text(stringResource(R.string.viewer_unsupported_open_external))
          }
        }
      },
    )
  }
}
