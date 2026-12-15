package com.example.ui.viewers

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.FileMetadataExtractor
import com.example.data.FileOpener
import com.example.data.ImageLocationInfo
import com.example.data.StorageItem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
  items: List<StorageItem>,
  initialIndex: Int,
  isActive: Boolean = true,
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
  onEdit: (StorageItem) -> Unit = {},
  onDelete: (StorageItem) -> Unit = {},
  onAddToCollection: (StorageItem) -> Unit = {},
  onGoogleLens: (StorageItem) -> Unit = {},
  onStageCloudItem: (suspend (StorageItem) -> StorageItem?)? = null,
) {
  val currentOnBack by rememberUpdatedState(onBack)
  if (items.isEmpty()) {
    LaunchedEffect(Unit) { currentOnBack() }
    return
  }

  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val coroutineScope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val pagerState =
    rememberPagerState(
      initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
    ) {
      items.size
    }

  val imageLoader =
    remember(context) {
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

  val stagedItems = remember { mutableStateMapOf<String, StorageItem>() }
  val rawCurrentItem = items.getOrElse(pagerState.currentPage) { items.first() }
  val currentItem = stagedItems[rawCurrentItem.path] ?: rawCurrentItem
  var currentZoomScale by remember(pagerState.currentPage) { mutableFloatStateOf(1f) }
  var resetTrigger by remember(pagerState.currentPage) { mutableIntStateOf(0) }
  val rotationCounts = remember { mutableStateMapOf<String, Int>() }
  var moreMenuExpanded by remember { mutableStateOf(false) }
  var deleteConfirmItem by remember { mutableStateOf<StorageItem?>(null) }
  var locationSheetInfo by remember { mutableStateOf<ImageLocationInfo?>(null) }

  LaunchedEffect(pagerState.currentPage) {
    moreMenuExpanded = false
  }

  LaunchedEffect(initialIndex, items.size) {
    val target = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    if (pagerState.currentPage != target) {
      pagerState.scrollToPage(target)
    }
  }

  val subtitle =
    buildString {
      if (items.size > 1) {
        append(
          stringResource(
            R.string.viewer_image_counter_format,
            pagerState.currentPage + 1,
            items.size,
          ),
        )
        append(" • ")
      }
      append(FileFormatUtils.formatFileSize(currentItem.sizeBytes))
    }

  ViewerScaffold(
    title = currentItem.displayName,
    subtitle = subtitle,
    backHandlerEnabled = isActive,
    onBack = onBack,
    onOpenExternal = { onOpenExternal(currentItem) },
    onViewDetails = { onViewDetails(currentItem) },
    onShare = { onShare(currentItem) },
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
    bottomBar = {
      ImagePreviewBottomBar(
        moreMenuExpanded = moreMenuExpanded,
        onShare = { onShare(currentItem) },
        onEdit = { onEdit(currentItem) },
        onDelete = { deleteConfirmItem = currentItem },
        onRotate = {
          rotationCounts[currentItem.path] = (rotationCounts[currentItem.path] ?: 0) + 1
        },
        onToggleMoreMenu = { moreMenuExpanded = !moreMenuExpanded },
        onDismissMoreMenu = { moreMenuExpanded = false },
        onAddToCollection = {
          moreMenuExpanded = false
          onAddToCollection(currentItem)
        },
        onViewInfo = {
          moreMenuExpanded = false
          onViewDetails(currentItem)
        },
        onGoogleLens = {
          moreMenuExpanded = false
          onGoogleLens(currentItem)
        },
        onLocation = {
          moreMenuExpanded = false
          coroutineScope.launch {
            val info =
              withContext(Dispatchers.IO) {
                FileMetadataExtractor.extractImageLocation(context, currentItem)
              }
            if (info != null) {
              locationSheetInfo = info
            } else {
              snackbarHostState.showSnackbar(
                context.getString(R.string.image_location_not_found),
              )
            }
          }
        },
      )
    },
  ) { modifier ->
    HorizontalPager(
      state = pagerState,
      userScrollEnabled = currentZoomScale <= 1.02f,
      modifier = modifier.background(colors.background).testTag("image_viewer_pager"),
    ) { page ->
      val rawPageItem = items[page]
      val pageItem = stagedItems[rawPageItem.path] ?: rawPageItem
      if (rawPageItem.isCloud && pageItem.localCachePath == null && onStageCloudItem != null) {
        LaunchedEffect(rawPageItem.path) {
          val staged = onStageCloudItem(rawPageItem)
          if (staged != null) {
            stagedItems[rawPageItem.path] = staged
          }
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator()
        }
      } else {
        ZoomableImagePage(
          item = pageItem,
          imageLoader = imageLoader,
          rotationQuarterTurns = rotationCounts[pageItem.path] ?: 0,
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

  val pendingDelete = deleteConfirmItem
  if (pendingDelete != null) {
    AlertDialog(
      onDismissRequest = { deleteConfirmItem = null },
      icon = {
        Icon(
          imageVector = Icons.Outlined.DeleteOutline,
          contentDescription = null,
          tint = colors.error,
        )
      },
      title = { Text(stringResource(R.string.image_delete_confirm_title)) },
      text = {
        Text(stringResource(R.string.image_delete_confirm_message, pendingDelete.displayName))
      },
      confirmButton = {
        Button(
          onClick = {
            deleteConfirmItem = null
            onDelete(pendingDelete)
          },
          colors =
            ButtonDefaults.buttonColors(
              containerColor = colors.error,
              contentColor = colors.onError,
            ),
          modifier = Modifier.testTag("confirm_image_delete_button"),
        ) {
          Text(stringResource(R.string.image_action_delete))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { deleteConfirmItem = null },
          modifier = Modifier.testTag("cancel_image_delete_button"),
        ) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  val activeLocation = locationSheetInfo
  if (activeLocation != null) {
    ImageLocationBottomSheet(
      info = activeLocation,
      onDismiss = { locationSheetInfo = null },
      onCopyCoordinates = {
        val formatted =
          String.format(Locale.US, "%.6f, %.6f", activeLocation.latitude, activeLocation.longitude)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("coordinates", formatted))
        locationSheetInfo = null
        coroutineScope.launch {
          snackbarHostState.showSnackbar(
            context.getString(R.string.image_location_coords_copied),
          )
        }
      },
      onOpenInMap = {
        val lat = activeLocation.latitude
        val lon = activeLocation.longitude
        val label = Uri.encode(activeLocation.addressText ?: currentItem.displayName)
        val geoUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon($label)")
        val intent = Intent(Intent.ACTION_VIEW, geoUri)
        val launched = runCatching { context.startActivity(intent) }.isSuccess
        if (!launched) {
          locationSheetInfo = null
          coroutineScope.launch {
            snackbarHostState.showSnackbar(
              context.getString(R.string.image_location_no_map_app),
            )
          }
        }
      },
    )
  }
}

@Composable
private fun ImagePreviewBottomBar(
  moreMenuExpanded: Boolean,
  onShare: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  onRotate: () -> Unit,
  onToggleMoreMenu: () -> Unit,
  onDismissMoreMenu: () -> Unit,
  onAddToCollection: () -> Unit,
  onViewInfo: () -> Unit,
  onGoogleLens: () -> Unit,
  onLocation: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Box(modifier = Modifier.fillMaxWidth()) {
    Surface(
      color = colors.surface,
      tonalElevation = 3.dp,
      shadowElevation = 6.dp,
      modifier = Modifier.fillMaxWidth().testTag("image_viewer_bottom_bar"),
    ) {
      Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
        HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant.copy(alpha = 0.7f))
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onShare,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("image_bottom_share"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = stringResource(R.string.action_share),
              tint = colors.onSurface,
            )
          }

          IconButton(
            onClick = onEdit,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("image_bottom_edit"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Edit,
              contentDescription = stringResource(R.string.image_action_edit),
              tint = colors.onSurface,
            )
          }

          IconButton(
            onClick = onDelete,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("image_bottom_delete"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.image_action_delete),
              tint = colors.onSurface,
            )
          }

          IconButton(
            onClick = onRotate,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("image_bottom_rotate"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.RotateRight,
              contentDescription = stringResource(R.string.image_action_rotate),
              tint = colors.onSurface,
            )
          }

          IconButton(
            onClick = onToggleMoreMenu,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("image_bottom_more"),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreHoriz,
              contentDescription = stringResource(R.string.action_others),
              tint = if (moreMenuExpanded) colors.primary else colors.onSurface,
            )
          }
        }
      }
    }

    Box(modifier = Modifier.align(Alignment.TopEnd)) {
      ImageMoreActionsPopup(
        expanded = moreMenuExpanded,
        onDismiss = onDismissMoreMenu,
        onAddToCollection = onAddToCollection,
        onViewInfo = onViewInfo,
        onGoogleLens = onGoogleLens,
        onLocation = onLocation,
      )
    }
  }
}

private data class ImageMoreMenuItemMeta(
  @StringRes val labelRes: Int,
  val icon: ImageVector,
  val testTag: String,
  val isInDevelopment: Boolean = false,
  val onClick: () -> Unit,
)

@Composable
private fun ImageMoreActionsPopup(
  expanded: Boolean,
  onDismiss: () -> Unit,
  onAddToCollection: () -> Unit,
  onViewInfo: () -> Unit,
  onGoogleLens: () -> Unit,
  onLocation: () -> Unit,
) {
  val menuVisibleState = remember { MutableTransitionState(false) }
  LaunchedEffect(expanded) {
    menuVisibleState.targetState = expanded
  }

  if (!menuVisibleState.currentState && !menuVisibleState.targetState) {
    return
  }

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val cardShape = RoundedCornerShape(22.dp)

  val items =
    listOf(
      ImageMoreMenuItemMeta(
        labelRes = R.string.action_add_to_collection,
        icon = Icons.Outlined.BookmarkAdd,
        testTag = "image_more_collection",
        onClick = onAddToCollection,
      ),
      ImageMoreMenuItemMeta(
        labelRes = R.string.image_action_info,
        icon = Icons.Outlined.Info,
        testTag = "image_more_info",
        onClick = onViewInfo,
      ),
      ImageMoreMenuItemMeta(
        labelRes = R.string.image_action_lens,
        icon = Icons.Outlined.ImageSearch,
        testTag = "image_more_lens",
        onClick = onGoogleLens,
      ),
      ImageMoreMenuItemMeta(
        labelRes = R.string.image_action_location,
        icon = Icons.Outlined.LocationOn,
        testTag = "image_more_location",
        onClick = onLocation,
      ),
    )

  Popup(
    alignment = Alignment.BottomEnd,
    offset = IntOffset.Zero,
    onDismissRequest = onDismiss,
    properties = PopupProperties(focusable = true),
  ) {
    AnimatedVisibility(
      visibleState = menuVisibleState,
      enter =
        fadeIn(tween(180)) +
          expandVertically(
            expandFrom = Alignment.Bottom,
            animationSpec = tween(220, easing = FastOutSlowInEasing),
          ) +
          scaleIn(
            initialScale = 0.92f,
            transformOrigin = TransformOrigin(0.95f, 1f),
            animationSpec =
              spring(
                dampingRatio = 0.86f,
                stiffness = Spring.StiffnessMedium,
              ),
          ),
      exit =
        fadeOut(tween(140)) +
          shrinkVertically(
            shrinkTowards = Alignment.Bottom,
            animationSpec = tween(160, easing = FastOutSlowInEasing),
          ) +
          scaleOut(
            targetScale = 0.94f,
            transformOrigin = TransformOrigin(0.95f, 1f),
            animationSpec = tween(140),
          ),
    ) {
      Box(
        modifier =
          Modifier.padding(start = 16.dp, end = 4.dp, top = 16.dp, bottom = 8.dp),
      ) {
        Surface(
          shape = cardShape,
          color = colors.surface,
          tonalElevation = 2.dp,
          shadowElevation = 10.dp,
          border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.55f)),
          modifier = Modifier.width(244.dp).testTag("image_more_popup_menu"),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, item ->
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = item.onClick)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .testTag(item.testTag),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = item.icon,
                  contentDescription = null,
                  tint = colors.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                  text = stringResource(item.labelRes),
                  style = typography.bodyLarge,
                  color = colors.onSurface,
                  modifier = Modifier.weight(1f),
                )
                if (item.isInDevelopment) {
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = stringResource(R.string.badge_in_development),
                    style = typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier =
                      Modifier.clip(RoundedCornerShape(6.dp))
                        .background(colors.surfaceContainerHigh)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                  )
                }
              }
              if (index < items.lastIndex) {
                HorizontalDivider(
                  modifier = Modifier.padding(horizontal = 16.dp),
                  thickness = 0.5.dp,
                  color = colors.outlineVariant.copy(alpha = 0.45f),
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageLocationBottomSheet(
  info: ImageLocationInfo,
  onDismiss: () -> Unit,
  onCopyCoordinates: () -> Unit,
  onOpenInMap: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val coordText = String.format(Locale.US, "%.6f, %.6f", info.latitude, info.longitude)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.surface,
    contentColor = colors.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 24.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding()
          .testTag("image_location_sheet"),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier =
            Modifier.size(44.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(colors.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.LocationOn,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(22.dp),
          )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
          text = stringResource(R.string.image_location_sheet_title),
          style = typography.titleMedium,
          color = colors.onSurface,
        )
      }

      Spacer(modifier = Modifier.height(16.dp))

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          if (!info.addressText.isNullOrBlank()) {
            Text(
              text = stringResource(R.string.image_location_address_label),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = info.addressText,
              style = typography.titleSmall.copy(fontWeight = FontWeight.Medium),
              color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
            Spacer(modifier = Modifier.height(12.dp))
          }

          Text(
            text = stringResource(R.string.image_location_coordinates_label),
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = coordText,
            style = typography.bodyMedium,
            color = colors.onSurface,
          )
        }
      }

      Spacer(modifier = Modifier.height(18.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onCopyCoordinates,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).height(48.dp).testTag("copy_location_coords_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.image_location_copy_coords))
        }

        Button(
          onClick = onOpenInMap,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).height(48.dp).testTag("open_location_map_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Map,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.image_location_open_map))
        }
      }
    }
  }
}

@Composable
private fun ZoomableImagePage(
  item: StorageItem,
  imageLoader: ImageLoader,
  rotationQuarterTurns: Int,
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
  var intrinsicSize by remember(item.path) { mutableStateOf(Size.Unspecified) }

  val animatedRotation by
    animateFloatAsState(
      targetValue = rotationQuarterTurns * 90f,
      animationSpec =
        spring(
          dampingRatio = 0.85f,
          stiffness = Spring.StiffnessMediumLow,
        ),
      label = "ImagePreviewRotation",
    )

  val rotationFitScale =
    remember(intrinsicSize, containerSize, animatedRotation) {
      if (intrinsicSize == Size.Unspecified ||
        intrinsicSize.width <= 0f ||
        intrinsicSize.height <= 0f ||
        containerSize.width <= 0 ||
        containerSize.height <= 0
      ) {
        1f
      } else {
        val boxW = containerSize.width.toFloat()
        val boxH = containerSize.height.toFloat()
        val imgW = intrinsicSize.width
        val imgH = intrinsicSize.height
        val s0 = minOf(boxW / imgW, boxH / imgH)
        val s90 = minOf(boxW / imgH, boxH / imgW)
        val ratioAt90 = if (s0 > 0f) (s90 / s0) else 1f
        val factor = abs(sin(Math.toRadians(animatedRotation.toDouble()))).toFloat()
        1f + (ratioAt90 - 1f) * factor
      }
    }

  val uri = remember(item.path, item.localCachePath) { FileOpener.resolveInternalPlaybackUri(item) }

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
          awaitEachGesture {
            val firstDown = awaitFirstDown(requireUnconsumed = false)
            var panStarted = false
            var accumulatedPan = Offset.Zero
            do {
              val event = awaitPointerEvent()
              val pressedCount = event.changes.count { it.pressed }
              if (pressedCount >= 2) {
                panStarted = true
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                if (nextScale <= 1.02f) {
                  scale = 1f
                  offset = Offset.Zero
                } else {
                  val maxX = (containerSize.width * (nextScale - 1f)) / 2f
                  val maxY = (containerSize.height * (nextScale - 1f)) / 2f
                  val nextOffset = offset + panChange
                  offset =
                    Offset(
                      x = nextOffset.x.coerceIn(-maxX, maxX),
                      y = nextOffset.y.coerceIn(-maxY, maxY),
                    )
                  scale = nextScale
                }
                onScaleChanged(scale)
                event.changes.forEach { it.consume() }
              } else if (pressedCount == 1 && scale > 1.02f) {
                val change =
                  event.changes.firstOrNull { it.id == firstDown.id }
                    ?: event.changes.firstOrNull()
                if (change != null) {
                  val delta = change.positionChange()
                  if (!panStarted) {
                    accumulatedPan += delta
                    if (accumulatedPan.getDistance() > viewConfiguration.touchSlop) {
                      panStarted = true
                    }
                  }
                  if (panStarted && delta != Offset.Zero) {
                    val maxX = (containerSize.width * (scale - 1f)) / 2f
                    val maxY = (containerSize.height * (scale - 1f)) / 2f
                    val nextOffset = offset + delta
                    offset =
                      Offset(
                        x = nextOffset.x.coerceIn(-maxX, maxX),
                        y = nextOffset.y.coerceIn(-maxY, maxY),
                      )
                    change.consume()
                  }
                }
              }
            } while (event.changes.any { it.pressed })
          }
        },
    contentAlignment = Alignment.Center,
  ) {
    val effectiveScale = scale * rotationFitScale
    val cacheKey = "${item.path}_${item.lastModifiedMillis ?: 0L}_${item.sizeBytes ?: 0L}"
    SubcomposeAsyncImage(
      model =
        ImageRequest.Builder(context)
          .data(uri)
          .memoryCacheKey(cacheKey)
          .diskCacheKey(cacheKey)
          .crossfade(true)
          .build(),
      imageLoader = imageLoader,
      contentDescription = item.displayName,
      contentScale = ContentScale.Fit,
      onSuccess = { state ->
        intrinsicSize = state.painter.intrinsicSize
      },
      modifier =
        Modifier.fillMaxSize()
          .graphicsLayer(
            scaleX = effectiveScale,
            scaleY = effectiveScale,
            rotationZ = animatedRotation,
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
