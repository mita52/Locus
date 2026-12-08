package com.example.ui.editor

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdjustSubTool
import com.example.data.AdjustmentsState
import com.example.data.CropAspectRatio
import com.example.data.CropDragHandle
import com.example.data.CropGeometryUtils
import com.example.data.CropSubTool
import com.example.data.CropTransformState
import com.example.data.EditorHistoryState
import com.example.data.EditorPrimaryMode
import com.example.data.EditorStroke
import com.example.data.EditorTextAnnotation
import com.example.data.FreeCornerHandle
import com.example.data.ImageEditorDocumentState
import com.example.data.ImageEditorPalette
import com.example.data.ImageEditorRenderer
import com.example.data.MarkupSubTool
import com.example.data.NormalizedPoint
import com.example.data.NormalizedRect
import com.example.data.QuadCorners
import com.example.data.StorageItem
import com.example.data.StrokeKind
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ImageEditorScreen(
  item: StorageItem,
  backHandlerEnabled: Boolean = true,
  onClose: () -> Unit,
  onSaveAsCopy: suspend (StorageItem, String, ByteArray) -> Boolean,
  onSaveOverwrite: suspend (StorageItem, ByteArray) -> Boolean,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val coroutineScope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val itemKey = Triple(item.path, item.lastModifiedMillis ?: 0L, item.sizeBytes ?: 0L)
  var previewBitmap by remember(itemKey) { mutableStateOf<Bitmap?>(null) }
  var adjustProxyBitmap by remember(itemKey) { mutableStateOf<Bitmap?>(null) }
  var adjustedPreviewBitmap by remember(itemKey) { mutableStateOf<Bitmap?>(null) }
  var isLoadingBitmap by remember(itemKey) { mutableStateOf(true) }
  var loadError by remember(itemKey) { mutableStateOf(false) }
  var reloadTrigger by remember(itemKey) { mutableIntStateOf(0) }

  var history by remember(itemKey) { mutableStateOf(EditorHistoryState()) }
  var liveDoc by remember(itemKey) { mutableStateOf(ImageEditorDocumentState()) }
  var primaryMode by remember { mutableStateOf(EditorPrimaryMode.CROP) }
  var cropSubTool by remember { mutableStateOf(CropSubTool.ASPECT_RATIO) }
  var adjustSubTool by remember { mutableStateOf(AdjustSubTool.EXPOSURE) }
  var markupSubTool by remember { mutableStateOf(MarkupSubTool.PEN) }

  // Ruler & slider drag tracking
  var rulerDragSnapshot by remember { mutableStateOf<ImageEditorDocumentState?>(null) }
  var textSizeDragSnapshot by remember { mutableStateOf<ImageEditorDocumentState?>(null) }

  // Markup tool preferences
  var penColorArgb by remember { mutableIntStateOf(ImageEditorPalette.INK_COLORS.first()) }
  var brushSizeIndex by remember { mutableIntStateOf(2) }
  var mosaicBlockCount by remember { mutableIntStateOf(28) }
  var activeStroke by remember { mutableStateOf<EditorStroke?>(null) }
  var nextAnnotationId by remember { mutableLongStateOf(1L) }
  var selectedTextId by remember { mutableStateOf<Long?>(null) }

  // Dialogs & saving
  var textDialogTarget by remember { mutableStateOf<TextDialogState?>(null) }
  var showSaveSheet by remember { mutableStateOf(false) }
  var showDiscardDialog by remember { mutableStateOf(false) }
  var isSaving by remember { mutableStateOf(false) }

  // Mosaic texture computed from transformed stage
  var mosaicBitmap by remember { mutableStateOf<Bitmap?>(null) }

  LaunchedEffect(itemKey, reloadTrigger) {
    isLoadingBitmap = true
    loadError = false
    val decoded =
      withContext(Dispatchers.IO) {
        ImageEditorRenderer.loadPreviewBitmap(context, item)
      }
    val proxy =
      if (decoded != null) {
        withContext(Dispatchers.Default) {
          ImageEditorRenderer.createAdjustmentPreviewProxy(decoded)
        }
      } else {
        null
      }
    previewBitmap = decoded
    adjustProxyBitmap = proxy
    adjustedPreviewBitmap = null
    isLoadingBitmap = false
    loadError = decoded == null
  }

  LaunchedEffect(adjustProxyBitmap, liveDoc.adjustments) {
    val proxy = adjustProxyBitmap
    if (proxy == null || !liveDoc.adjustments.hasChanges) {
      adjustedPreviewBitmap = null
      return@LaunchedEffect
    }
    val adjustSnapshot = liveDoc.adjustments
    val updated =
      withContext(Dispatchers.Default) {
        ImageEditorRenderer.applyAdjustments(proxy, adjustSnapshot, mutateInPlace = false)
      }
    adjustedPreviewBitmap = updated
  }

  val displayBitmap =
    if (liveDoc.adjustments.hasChanges) {
      adjustedPreviewBitmap ?: previewBitmap
    } else {
      previewBitmap
    }

  val needMosaicBitmap =
    liveDoc.strokes.any { it.kind == StrokeKind.MOSAIC } ||
      (primaryMode == EditorPrimaryMode.MARKUP && markupSubTool == MarkupSubTool.MOSAIC)

  LaunchedEffect(displayBitmap, liveDoc.crop, needMosaicBitmap, mosaicBlockCount) {
    val src = displayBitmap
    if (src == null || !needMosaicBitmap) {
      return@LaunchedEffect
    }
    val generated =
      withContext(Dispatchers.Default) {
        val (rawW, rawH) =
          ImageEditorRenderer.computeStageSize(src.width, src.height, liveDoc.crop.rotationQuarterTurns)
        val maxDim = 900f
        val scale = min(1f, maxDim / maxOf(rawW, rawH).toFloat())
        val targetW = (rawW * scale).toInt().coerceAtLeast(1)
        val targetH = (rawH * scale).toInt().coerceAtLeast(1)
        val stageBmp = ImageEditorRenderer.renderTransformedStageBitmap(src, liveDoc.crop, targetW, targetH)
        val mosaic = ImageEditorRenderer.createMosaicBitmap(stageBmp, mosaicBlockCount)
        stageBmp.recycle()
        mosaic
      }
    mosaicBitmap = generated
  }

  fun commitDocumentChange(nextDoc: ImageEditorDocumentState) {
    history = history.commit(nextDoc)
    liveDoc = history.current
  }

  fun performUndo() {
    history = history.undo()
    liveDoc = history.current
    if (selectedTextId != null && liveDoc.texts.none { it.id == selectedTextId }) {
      selectedTextId = null
    }
  }

  fun performRedo() {
    history = history.redo()
    liveDoc = history.current
    if (selectedTextId != null && liveDoc.texts.none { it.id == selectedTextId }) {
      selectedTextId = null
    }
  }

  fun handleAttemptClose() {
    if (isSaving) return
    if (liveDoc.hasChanges) {
      showDiscardDialog = true
    } else {
      onClose()
    }
  }

  fun executeSave(overwrite: Boolean) {
    if (isSaving) return
    showSaveSheet = false
    coroutineScope.launch {
      isSaving = true
      val encodedBytes =
        withContext(Dispatchers.Default) {
          ImageEditorRenderer.exportEditedImageBytes(context, item, liveDoc)
        }
      if (encodedBytes == null) {
        isSaving = false
        snackbarHostState.showSnackbar(
          context.getString(R.string.editor_save_failed, "エンコードに失敗しました"),
        )
        return@launch
      }

      val succeeded =
        if (overwrite) {
          onSaveOverwrite(item, encodedBytes)
        } else {
          val copyName = CropGeometryUtils.buildEditedCopyFileName(item.displayName)
          onSaveAsCopy(item, copyName, encodedBytes)
        }
      isSaving = false
      if (!succeeded) {
        snackbarHostState.showSnackbar(
          context.getString(R.string.editor_save_failed, "ファイルへの書き込みエラー"),
        )
      }
    }
  }

  BackHandler(enabled = backHandlerEnabled && !isSaving) {
    handleAttemptClose()
  }

  Scaffold(
    containerColor = colors.surfaceContainerLowest,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      EditorTopBar(
        canUndo = history.canUndo,
        canRedo = history.canRedo,
        canSave = previewBitmap != null && !isLoadingBitmap && !loadError,
        isSaving = isSaving,
        hasChanges = liveDoc.hasChanges,
        onClose = { handleAttemptClose() },
        onUndo = { performUndo() },
        onRedo = { performRedo() },
        onOpenSaveOptions = { showSaveSheet = true },
        onSaveAsCopyDirect = { executeSave(overwrite = false) },
        onSaveOverwriteDirect = { executeSave(overwrite = true) },
        onResetAll = {
          selectedTextId = null
          commitDocumentChange(ImageEditorDocumentState())
        },
      )
    },
    bottomBar = {
      Surface(
        color = colors.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          AnimatedContent(
            targetState = primaryMode,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
            label = "EditorModeControls",
          ) { mode ->
            when (mode) {
              EditorPrimaryMode.CROP -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                  CropMiddleActionBar(
                    flipHorizontal = liveDoc.crop.flipHorizontal,
                    hasCropChanges = liveDoc.crop.hasChanges,
                    onFlipHorizontal = {
                      commitDocumentChange(
                        liveDoc.copy(
                          crop = liveDoc.crop.copy(flipHorizontal = !liveDoc.crop.flipHorizontal),
                        ),
                      )
                    },
                    onResetCrop = {
                      commitDocumentChange(liveDoc.copy(crop = CropTransformState()))
                    },
                    onRotate90 = {
                      val nextTurns = (liveDoc.crop.rotationQuarterTurns + 1) % 4
                      val nextCrop =
                        if (liveDoc.crop.aspectRatio == CropAspectRatio.FREE) {
                          liveDoc.crop.copy(rotationQuarterTurns = nextTurns)
                        } else {
                          val bmp = previewBitmap
                          val (sW, sH) =
                            if (bmp != null) {
                              ImageEditorRenderer.computeStageSize(bmp.width, bmp.height, nextTurns)
                            } else {
                              1 to 1
                            }
                          val stageAspect = sW.toFloat() / sH.toFloat()
                          val targetAspect =
                            CropGeometryUtils.resolveTargetOutputAspect(
                              liveDoc.crop.aspectRatio,
                              stageAspect,
                            )
                          liveDoc.crop.copy(
                            rotationQuarterTurns = nextTurns,
                            cropRect =
                              CropGeometryUtils.computeCenteredCropRect(targetAspect, stageAspect),
                          )
                        }
                      commitDocumentChange(liveDoc.copy(crop = nextCrop))
                    },
                  )

                  when (cropSubTool) {
                    CropSubTool.ASPECT_RATIO -> {
                      AspectRatioBar(
                        selectedAspect = liveDoc.crop.aspectRatio,
                        onSelectAspect = { aspect ->
                          val bmp = previewBitmap
                          val (sW, sH) =
                            if (bmp != null) {
                              ImageEditorRenderer.computeStageSize(
                                bmp.width,
                                bmp.height,
                                liveDoc.crop.rotationQuarterTurns,
                              )
                            } else {
                              1 to 1
                            }
                          val stageAspect = sW.toFloat() / sH.toFloat()
                          val targetAspect =
                            CropGeometryUtils.resolveTargetOutputAspect(aspect, stageAspect)
                          val newRect =
                            if (aspect == CropAspectRatio.FREE) {
                              liveDoc.crop.cropRect
                            } else {
                              CropGeometryUtils.computeCenteredCropRect(targetAspect, stageAspect)
                            }
                          commitDocumentChange(
                            liveDoc.copy(
                              crop =
                                liveDoc.crop.copy(
                                  aspectRatio = aspect,
                                  cropRect = newRect,
                                ),
                            ),
                          )
                        },
                      )
                    }
                    CropSubTool.ROTATE -> {
                      key(cropSubTool) {
                        RulerSlider(
                          value = liveDoc.crop.straightenDegrees,
                          minValue = -45f,
                          maxValue = 45f,
                          stepPerTick = 1f,
                          majorEveryTicks = 5,
                          onDragStart = { rulerDragSnapshot = liveDoc },
                          onValueChange = { deg ->
                            liveDoc =
                              liveDoc.copy(crop = liveDoc.crop.copy(straightenDegrees = deg))
                          },
                          onDragEnd = {
                            val snap = rulerDragSnapshot
                            rulerDragSnapshot = null
                            if (snap != null) {
                              history = history.pushPreviousSnapshot(snap, liveDoc)
                            }
                          },
                          onResetToZero = {
                            commitDocumentChange(
                              liveDoc.copy(crop = liveDoc.crop.copy(straightenDegrees = 0f)),
                            )
                          },
                        )
                      }
                    }
                    CropSubTool.HORIZONTAL -> {
                      key(cropSubTool) {
                        RulerSlider(
                          value = liveDoc.crop.horizontalPerspective,
                          minValue = -100f,
                          maxValue = 100f,
                          stepPerTick = 2f,
                          majorEveryTicks = 5,
                          onDragStart = { rulerDragSnapshot = liveDoc },
                          onValueChange = { v ->
                            liveDoc =
                              liveDoc.copy(crop = liveDoc.crop.copy(horizontalPerspective = v))
                          },
                          onDragEnd = {
                            val snap = rulerDragSnapshot
                            rulerDragSnapshot = null
                            if (snap != null) {
                              history = history.pushPreviousSnapshot(snap, liveDoc)
                            }
                          },
                          onResetToZero = {
                            commitDocumentChange(
                              liveDoc.copy(crop = liveDoc.crop.copy(horizontalPerspective = 0f)),
                            )
                          },
                        )
                      }
                    }
                    CropSubTool.VERTICAL -> {
                      key(cropSubTool) {
                        RulerSlider(
                          value = liveDoc.crop.verticalPerspective,
                          minValue = -100f,
                          maxValue = 100f,
                          stepPerTick = 2f,
                          majorEveryTicks = 5,
                          onDragStart = { rulerDragSnapshot = liveDoc },
                          onValueChange = { v ->
                            liveDoc =
                              liveDoc.copy(crop = liveDoc.crop.copy(verticalPerspective = v))
                          },
                          onDragEnd = {
                            val snap = rulerDragSnapshot
                            rulerDragSnapshot = null
                            if (snap != null) {
                              history = history.pushPreviousSnapshot(snap, liveDoc)
                            }
                          },
                          onResetToZero = {
                            commitDocumentChange(
                              liveDoc.copy(crop = liveDoc.crop.copy(verticalPerspective = 0f)),
                            )
                          },
                        )
                      }
                    }
                    CropSubTool.DISTORTION -> {
                      key(cropSubTool) {
                        RulerSlider(
                          value = liveDoc.crop.distortion,
                          minValue = -100f,
                          maxValue = 100f,
                          stepPerTick = 2f,
                          majorEveryTicks = 5,
                          onDragStart = { rulerDragSnapshot = liveDoc },
                          onValueChange = { v ->
                            liveDoc = liveDoc.copy(crop = liveDoc.crop.copy(distortion = v))
                          },
                          onDragEnd = {
                            val snap = rulerDragSnapshot
                            rulerDragSnapshot = null
                            if (snap != null) {
                              history = history.pushPreviousSnapshot(snap, liveDoc)
                            }
                          },
                          onResetToZero = {
                            commitDocumentChange(
                              liveDoc.copy(crop = liveDoc.crop.copy(distortion = 0f)),
                            )
                          },
                        )
                      }
                    }
                    CropSubTool.FREE_EDIT -> {
                      FreeEditControlBar(
                        canResetCorners = !liveDoc.crop.freeCorners.isDefault,
                        onResetCorners = {
                          commitDocumentChange(
                            liveDoc.copy(crop = liveDoc.crop.copy(freeCorners = QuadCorners.DEFAULT)),
                          )
                        },
                      )
                    }
                  }

                  CropSubToolCardsRow(
                    selectedSubTool = cropSubTool,
                    crop = liveDoc.crop,
                    onSelectSubTool = { tool ->
                      cropSubTool = tool
                      if (tool == CropSubTool.FREE_EDIT && liveDoc.crop.aspectRatio != CropAspectRatio.FREE) {
                        commitDocumentChange(
                          liveDoc.copy(crop = liveDoc.crop.copy(aspectRatio = CropAspectRatio.FREE)),
                        )
                      }
                    },
                  )
                }
              }
              EditorPrimaryMode.ADJUST -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                  AdjustMiddleActionBar(
                    selectedSubTool = adjustSubTool,
                    currentValue = liveDoc.adjustments.valueFor(adjustSubTool),
                    hasAdjustChanges = liveDoc.adjustments.hasChanges,
                    onResetAllAdjustments = {
                      commitDocumentChange(liveDoc.copy(adjustments = AdjustmentsState()))
                    },
                  )

                  key(adjustSubTool) {
                    RulerSlider(
                      value = liveDoc.adjustments.valueFor(adjustSubTool),
                      minValue = adjustSubTool.minValue,
                      maxValue = adjustSubTool.maxValue,
                      stepPerTick = adjustSubTool.stepPerTick,
                      majorEveryTicks = 5,
                      onDragStart = { rulerDragSnapshot = liveDoc },
                      onValueChange = { value ->
                        liveDoc =
                          liveDoc.copy(
                            adjustments = liveDoc.adjustments.withValue(adjustSubTool, value),
                          )
                      },
                      onDragEnd = {
                        val snap = rulerDragSnapshot
                        rulerDragSnapshot = null
                        if (snap != null) {
                          history = history.pushPreviousSnapshot(snap, liveDoc)
                        }
                      },
                      onResetToZero = {
                        commitDocumentChange(
                          liveDoc.copy(
                            adjustments = liveDoc.adjustments.withValue(adjustSubTool, 0f),
                          ),
                        )
                      },
                    )
                  }

                  AdjustSubToolCardsRow(
                    selectedSubTool = adjustSubTool,
                    adjustments = liveDoc.adjustments,
                    onSelectSubTool = { adjustSubTool = it },
                  )
                }
              }
              EditorPrimaryMode.MARKUP -> {
                val selectedText = liveDoc.texts.firstOrNull { it.id == selectedTextId }
                Column(
                  modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                  MarkupToolSettingsBar(
                    subTool = markupSubTool,
                    penColorArgb = penColorArgb,
                    brushSizeIndex = brushSizeIndex,
                    mosaicBlockCount = mosaicBlockCount,
                    hasAnyMarks = liveDoc.strokes.isNotEmpty() || liveDoc.texts.isNotEmpty(),
                    selectedText = selectedText,
                    onSelectPenColor = { color ->
                      penColorArgb = color
                      if (selectedText != null) {
                        val updatedTexts =
                          liveDoc.texts.map {
                            if (it.id == selectedText.id) it.copy(colorArgb = color) else it
                          }
                        commitDocumentChange(liveDoc.copy(texts = updatedTexts))
                      }
                    },
                    onSelectBrushSizeIndex = { brushSizeIndex = it },
                    onSelectMosaicBlockCount = { mosaicBlockCount = it },
                    onClearAllMarks = {
                      selectedTextId = null
                      commitDocumentChange(
                        liveDoc.copy(strokes = emptyList(), texts = emptyList()),
                      )
                    },
                    onAddNewText = {
                      textDialogTarget =
                        TextDialogState(
                          editingId = null,
                          initialText = "",
                          colorArgb = penColorArgb,
                          hasBackground = true,
                          anchorPoint =
                            NormalizedPoint(
                              x = liveDoc.crop.cropRect.left + liveDoc.crop.cropRect.width * 0.5f,
                              y = liveDoc.crop.cropRect.top + liveDoc.crop.cropRect.height * 0.5f,
                            ),
                        )
                    },
                    onEditSelectedText = { t ->
                      textDialogTarget =
                        TextDialogState(
                          editingId = t.id,
                          initialText = t.text,
                          colorArgb = t.colorArgb,
                          hasBackground = t.hasBackground,
                          anchorPoint = t.center,
                        )
                    },
                    onDeleteSelectedText = { targetId ->
                      selectedTextId = null
                      commitDocumentChange(
                        liveDoc.copy(texts = liveDoc.texts.filterNot { it.id == targetId }),
                      )
                    },
                    onUpdateSelectedTextSize = { scale ->
                      if (selectedText != null) {
                        if (textSizeDragSnapshot == null) {
                          textSizeDragSnapshot = liveDoc
                        }
                        liveDoc =
                          liveDoc.copy(
                            texts =
                              liveDoc.texts.map {
                                if (it.id == selectedText.id) it.copy(fontScale = scale) else it
                              },
                          )
                      }
                    },
                    onTextSizeChangeFinished = {
                      val snap = textSizeDragSnapshot
                      textSizeDragSnapshot = null
                      if (snap != null) {
                        history = history.pushPreviousSnapshot(snap, liveDoc)
                        liveDoc = history.current
                      }
                    },
                    onToggleSelectedTextBackground = {
                      if (selectedText != null) {
                        commitDocumentChange(
                          liveDoc.copy(
                            texts =
                              liveDoc.texts.map {
                                if (it.id == selectedText.id) {
                                  it.copy(hasBackground = !it.hasBackground)
                                } else {
                                  it
                                }
                              },
                          ),
                        )
                      }
                    },
                  )

                  MarkupSubToolCardsRow(
                    selectedSubTool = markupSubTool,
                    onSelectSubTool = { tool ->
                      markupSubTool = tool
                      if (tool != MarkupSubTool.TEXT) {
                        selectedTextId = null
                      }
                    },
                  )
                }
              }
            }
          }

          HorizontalDivider(
            thickness = 0.5.dp,
            color = colors.outlineVariant.copy(alpha = 0.5f),
          )
          EditorPrimaryModeBar(
            selectedMode = primaryMode,
            onSelectMode = { mode ->
              primaryMode = mode
              if (mode != EditorPrimaryMode.MARKUP) {
                selectedTextId = null
              }
            },
          )
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .background(colors.surfaceContainerLowest)
          .testTag("image_editor_canvas_container"),
      contentAlignment = Alignment.Center,
    ) {
      val bmp = previewBitmap
      when {
        isLoadingBitmap -> CircularProgressIndicator()
        loadError || bmp == null -> {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            Text(
              text = stringResource(R.string.editor_load_failed),
              style = MaterialTheme.typography.bodyLarge,
              color = colors.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = { reloadTrigger++ },
              modifier = Modifier.testTag("editor_retry_load_button"),
            ) {
              Text(stringResource(R.string.retry_action))
            }
          }
        }
        else -> {
          val brushRatios = remember { listOf(0.008f, 0.015f, 0.025f, 0.040f, 0.060f) }
          val activeBrushRatio = brushRatios.getOrElse(brushSizeIndex) { 0.025f }

          EditorInteractiveCanvas(
            previewBitmap = displayBitmap ?: bmp,
            mosaicBitmap = mosaicBitmap,
            document = liveDoc,
            activeStroke = activeStroke,
            primaryMode = primaryMode,
            cropSubTool = cropSubTool,
            markupSubTool = markupSubTool,
            penColorArgb = penColorArgb,
            brushRatio = activeBrushRatio,
            mosaicBlockCount = mosaicBlockCount,
            selectedTextId = selectedTextId,
            onUpdateLiveCrop = { nextCrop ->
              liveDoc = liveDoc.copy(crop = nextCrop)
            },
            onCommitCrop = { previousDoc, latestDoc ->
              history = history.pushPreviousSnapshot(previousDoc, latestDoc)
              liveDoc = history.current
            },
            onActiveStrokeChange = { activeStroke = it },
            onCommitStroke = { stroke ->
              activeStroke = null
              nextAnnotationId++
              commitDocumentChange(liveDoc.copy(strokes = liveDoc.strokes + stroke))
            },
            onNextStrokeId = {
              val id = nextAnnotationId
              nextAnnotationId++
              id
            },
            onSelectText = { selectedTextId = it },
            onUpdateLiveTexts = { texts ->
              liveDoc = liveDoc.copy(texts = texts)
            },
            onCommitTexts = { previousDoc, latestDoc ->
              history = history.pushPreviousSnapshot(previousDoc, latestDoc)
              liveDoc = history.current
            },
            onRequestAddOrEditText = { existing, anchor ->
              textDialogTarget =
                if (existing != null) {
                  TextDialogState(
                    editingId = existing.id,
                    initialText = existing.text,
                    colorArgb = existing.colorArgb,
                    hasBackground = existing.hasBackground,
                    anchorPoint = existing.center,
                  )
                } else {
                  TextDialogState(
                    editingId = null,
                    initialText = "",
                    colorArgb = penColorArgb,
                    hasBackground = true,
                    anchorPoint = anchor,
                  )
                }
            },
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }
  }

  val dialogState = textDialogTarget
  if (dialogState != null) {
    TextAnnotationDialog(
      initialText = dialogState.initialText,
      initialColorArgb = dialogState.colorArgb,
      initialHasBackground = dialogState.hasBackground,
      isEditing = dialogState.editingId != null,
      onConfirm = { text, colorArgb, hasBg ->
        textDialogTarget = null
        penColorArgb = colorArgb
        if (dialogState.editingId != null) {
          val updated =
            liveDoc.texts.map { t ->
              if (t.id == dialogState.editingId) {
                t.copy(text = text, colorArgb = colorArgb, hasBackground = hasBg)
              } else {
                t
              }
            }
          commitDocumentChange(liveDoc.copy(texts = updated))
          selectedTextId = dialogState.editingId
        } else {
          val newId = nextAnnotationId
          nextAnnotationId++
          val created =
            EditorTextAnnotation(
              id = newId,
              text = text,
              center = dialogState.anchorPoint,
              colorArgb = colorArgb,
              hasBackground = hasBg,
            )
          commitDocumentChange(liveDoc.copy(texts = liveDoc.texts + created))
          selectedTextId = newId
        }
      },
      onDismiss = { textDialogTarget = null },
    )
  }

  if (showSaveSheet) {
    EditorSaveOptionsSheet(
      onDismiss = { showSaveSheet = false },
      onSaveAsCopy = { executeSave(overwrite = false) },
      onSaveOverwrite = { executeSave(overwrite = true) },
    )
  }

  if (showDiscardDialog) {
    DiscardEditorChangesDialog(
      onConfirmDiscard = {
        showDiscardDialog = false
        onClose()
      },
      onContinueEditing = { showDiscardDialog = false },
    )
  }
}

private data class TextDialogState(
  val editingId: Long?,
  val initialText: String,
  val colorArgb: Int,
  val hasBackground: Boolean,
  val anchorPoint: NormalizedPoint,
)

@Composable
private fun EditorInteractiveCanvas(
  previewBitmap: Bitmap,
  mosaicBitmap: Bitmap?,
  document: ImageEditorDocumentState,
  activeStroke: EditorStroke?,
  primaryMode: EditorPrimaryMode,
  cropSubTool: CropSubTool,
  markupSubTool: MarkupSubTool,
  penColorArgb: Int,
  brushRatio: Float,
  mosaicBlockCount: Int,
  selectedTextId: Long?,
  onUpdateLiveCrop: (CropTransformState) -> Unit,
  onCommitCrop: (ImageEditorDocumentState, ImageEditorDocumentState) -> Unit,
  onActiveStrokeChange: (EditorStroke?) -> Unit,
  onCommitStroke: (EditorStroke) -> Unit,
  onNextStrokeId: () -> Long,
  onSelectText: (Long?) -> Unit,
  onUpdateLiveTexts: (List<EditorTextAnnotation>) -> Unit,
  onCommitTexts: (ImageEditorDocumentState, ImageEditorDocumentState) -> Unit,
  onRequestAddOrEditText: (EditorTextAnnotation?, NormalizedPoint) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  var canvasSize by remember { mutableStateOf(IntSize.Zero) }
  var isDraggingCropOrCorner by remember { mutableStateOf(false) }

  val latestDoc by rememberUpdatedState(document)
  val latestPrimaryMode by rememberUpdatedState(primaryMode)
  val latestCropSubTool by rememberUpdatedState(cropSubTool)
  val latestMarkupSubTool by rememberUpdatedState(markupSubTool)
  val latestPenColor by rememberUpdatedState(penColorArgb)
  val latestBrushRatio by rememberUpdatedState(brushRatio)
  val latestMosaicBlockCount by rememberUpdatedState(mosaicBlockCount)
  val latestSelectedTextId by rememberUpdatedState(selectedTextId)

  val (stageW, stageH) =
    ImageEditorRenderer.computeStageSize(
      previewBitmap.width,
      previewBitmap.height,
      document.crop.rotationQuarterTurns,
    )
  val stageAspect = stageW.toFloat() / stageH.toFloat()

  // Compute display rectangles cleanly from canvasSize
  val padPx =
    with(density) {
      if (primaryMode == EditorPrimaryMode.CROP) 22.dp.toPx() else 12.dp.toPx()
    }
  val availW = (canvasSize.width.toFloat() - padPx * 2f).coerceAtLeast(1f)
  val availH = (canvasSize.height.toFloat() - padPx * 2f).coerceAtLeast(1f)

  val cropModeRect =
    remember(availW, availH, padPx, stageAspect) {
      val fitScale = min(availW / stageAspect, availH)
      val boxW = fitScale * stageAspect
      val boxH = fitScale
      val left = padPx + (availW - boxW) / 2f
      val top = padPx + (availH - boxH) / 2f
      RectF(left, top, left + boxW, top + boxH)
    }

  val markupViewportRect =
    remember(availW, availH, padPx, stageW, stageH, document.crop.cropRect) {
      val c = document.crop.cropRect
      val croppedAspect = ((c.width * stageW) / (c.height * stageH)).coerceAtLeast(0.05f)
      val fitScale = min(availW / croppedAspect, availH)
      val boxW = fitScale * croppedAspect
      val boxH = fitScale
      val left = padPx + (availW - boxW) / 2f
      val top = padPx + (availH - boxH) / 2f
      RectF(left, top, left + boxW, top + boxH)
    }

  val latestCropModeRect by rememberUpdatedState(cropModeRect)
  val latestMarkupViewportRect by rememberUpdatedState(markupViewportRect)
  val latestStageAspect by rememberUpdatedState(stageAspect)

  val hitRadiusPx = with(density) { 28.dp.toPx() }
  val bitmapPaint =
    remember {
      Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    }

  // Drag states
  var dragSnapshotDoc by remember { mutableStateOf<ImageEditorDocumentState?>(null) }
  var activeCropHandle by remember { mutableStateOf(CropDragHandle.NONE) }
  var activeFreeHandle by remember { mutableStateOf<FreeCornerHandle?>(null) }
  var currentDrawingStroke by remember { mutableStateOf<EditorStroke?>(null) }
  var draggingTextId by remember { mutableStateOf<Long?>(null) }

  Box(
    modifier =
      modifier
        .onSizeChanged { canvasSize = it }
        .pointerInput(Unit) {
          detectTapGestures(
            onTap = { tapOffset ->
              if (latestPrimaryMode != EditorPrimaryMode.MARKUP) return@detectTapGestures
              val vp = latestMarkupViewportRect
              val c = latestDoc.crop.cropRect
              val stageViewW = vp.width() / c.width
              val stageViewH = vp.height() / c.height

              if (latestMarkupSubTool == MarkupSubTool.TEXT) {
                val hitText =
                  latestDoc.texts.lastOrNull { t ->
                    val sx = vp.left + ((t.center.x - c.left) / c.width) * vp.width()
                    val sy = vp.top + ((t.center.y - c.top) / c.height) * vp.height()
                    abs(tapOffset.x - sx) <= hitRadiusPx * 3.0f * t.fontScale &&
                      abs(tapOffset.y - sy) <= hitRadiusPx * 1.5f * t.fontScale
                  }
                if (hitText != null) {
                  if (latestSelectedTextId == hitText.id) {
                    onRequestAddOrEditText(hitText, hitText.center)
                  } else {
                    onSelectText(hitText.id)
                  }
                } else {
                  onSelectText(null)
                  val nx =
                    (c.left + ((tapOffset.x - vp.left) / vp.width()) * c.width).coerceIn(0.05f, 0.95f)
                  val ny =
                    (c.top + ((tapOffset.y - vp.top) / vp.height()) * c.height).coerceIn(0.05f, 0.95f)
                  onRequestAddOrEditText(null, NormalizedPoint(nx, ny))
                }
              } else if (
                latestMarkupSubTool == MarkupSubTool.PEN ||
                latestMarkupSubTool == MarkupSubTool.ERASER ||
                latestMarkupSubTool == MarkupSubTool.MOSAIC
              ) {
                if (vp.contains(tapOffset.x, tapOffset.y)) {
                  val nx = (c.left + ((tapOffset.x - vp.left) / stageViewW)).coerceIn(0f, 1f)
                  val ny = (c.top + ((tapOffset.y - vp.top) / stageViewH)).coerceIn(0f, 1f)
                  val kind =
                    when (latestMarkupSubTool) {
                      MarkupSubTool.PEN -> StrokeKind.PEN
                      MarkupSubTool.ERASER -> StrokeKind.ERASER
                      else -> StrokeKind.MOSAIC
                    }
                  onCommitStroke(
                    EditorStroke(
                      id = onNextStrokeId(),
                      kind = kind,
                      points = listOf(NormalizedPoint(nx, ny)),
                      colorArgb = latestPenColor,
                      strokeWidthRatio = latestBrushRatio,
                      mosaicBlockCount = latestMosaicBlockCount,
                    ),
                  )
                }
              }
            },
          )
        }
        .pointerInput(Unit) {
          val touchSlop = viewConfiguration.touchSlop
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (latestPrimaryMode == EditorPrimaryMode.ADJUST) return@awaitEachGesture

            var dragStarted = false
            var accumDrag = Offset.Zero

            fun startDragAt(startOffset: Offset) {
              dragSnapshotDoc = latestDoc
              if (latestPrimaryMode == EditorPrimaryMode.CROP) {
                isDraggingCropOrCorner = true
                val box = latestCropModeRect
                if (latestCropSubTool == CropSubTool.FREE_EDIT) {
                  activeFreeHandle =
                    hitTestFreeCorner(startOffset, box, latestDoc.crop.freeCorners, hitRadiusPx * 1.4f)
                  activeCropHandle = CropDragHandle.NONE
                } else {
                  activeFreeHandle = null
                  activeCropHandle =
                    hitTestCropHandle(startOffset, box, latestDoc.crop.cropRect, hitRadiusPx)
                }
              } else {
                val vp = latestMarkupViewportRect
                val c = latestDoc.crop.cropRect
                val stageViewW = vp.width() / c.width
                val stageViewH = vp.height() / c.height
                when (latestMarkupSubTool) {
                  MarkupSubTool.TEXT -> {
                    val hitText =
                      latestDoc.texts.lastOrNull { t ->
                        val sx = vp.left + ((t.center.x - c.left) / c.width) * vp.width()
                        val sy = vp.top + ((t.center.y - c.top) / c.height) * vp.height()
                        abs(startOffset.x - sx) <= hitRadiusPx * 3.0f * t.fontScale &&
                          abs(startOffset.y - sy) <= hitRadiusPx * 1.5f * t.fontScale
                      }
                    draggingTextId = hitText?.id
                    if (hitText != null) {
                      onSelectText(hitText.id)
                    }
                  }
                  MarkupSubTool.PEN, MarkupSubTool.ERASER, MarkupSubTool.MOSAIC -> {
                    val nx = (c.left + ((startOffset.x - vp.left) / stageViewW)).coerceIn(0f, 1f)
                    val ny = (c.top + ((startOffset.y - vp.top) / stageViewH)).coerceIn(0f, 1f)
                    val kind =
                      when (latestMarkupSubTool) {
                        MarkupSubTool.PEN -> StrokeKind.PEN
                        MarkupSubTool.ERASER -> StrokeKind.ERASER
                        else -> StrokeKind.MOSAIC
                      }
                    val stroke =
                      EditorStroke(
                        id = onNextStrokeId(),
                        kind = kind,
                        points = listOf(NormalizedPoint(nx, ny)),
                        colorArgb = latestPenColor,
                        strokeWidthRatio = latestBrushRatio,
                        mosaicBlockCount = latestMosaicBlockCount,
                      )
                    currentDrawingStroke = stroke
                    onActiveStrokeChange(stroke)
                  }
                }
              }
            }

            fun applyDragDelta(currentPosition: Offset, dragAmount: Offset) {
              if (latestPrimaryMode == EditorPrimaryMode.CROP) {
                val box = latestCropModeRect
                val dx = dragAmount.x / box.width().coerceAtLeast(1f)
                val dy = dragAmount.y / box.height().coerceAtLeast(1f)
                val freeHandle = activeFreeHandle
                if (freeHandle != null) {
                  val nextCorners = latestDoc.crop.freeCorners.updateCorner(freeHandle, dx, dy)
                  onUpdateLiveCrop(latestDoc.crop.copy(freeCorners = nextCorners))
                } else if (activeCropHandle != CropDragHandle.NONE) {
                  val targetAspect =
                    CropGeometryUtils.resolveTargetOutputAspect(
                      latestDoc.crop.aspectRatio,
                      latestStageAspect,
                    )
                  val nextRect =
                    CropGeometryUtils.resizeCropRect(
                      current = latestDoc.crop.cropRect,
                      handle = activeCropHandle,
                      dx = dx,
                      dy = dy,
                      targetVisualAspect = targetAspect,
                      stageAspect = latestStageAspect,
                    )
                  onUpdateLiveCrop(latestDoc.crop.copy(cropRect = nextRect))
                }
              } else {
                val vp = latestMarkupViewportRect
                val c = latestDoc.crop.cropRect
                val stageViewW = vp.width() / c.width
                val stageViewH = vp.height() / c.height
                val textId = draggingTextId
                if (textId != null) {
                  val dx = dragAmount.x / stageViewW
                  val dy = dragAmount.y / stageViewH
                  val updated =
                    latestDoc.texts.map { t ->
                      if (t.id == textId) {
                        t.copy(
                          center =
                            NormalizedPoint(
                              x = (t.center.x + dx).coerceIn(c.left, c.right),
                              y = (t.center.y + dy).coerceIn(c.top, c.bottom),
                            ),
                        )
                      } else {
                        t
                      }
                    }
                  onUpdateLiveTexts(updated)
                } else {
                  val stroke = currentDrawingStroke
                  if (stroke != null) {
                    val nx = (c.left + ((currentPosition.x - vp.left) / stageViewW)).coerceIn(0f, 1f)
                    val ny = (c.top + ((currentPosition.y - vp.top) / stageViewH)).coerceIn(0f, 1f)
                    val lastPt = stroke.points.last()
                    val distPx = hypot((nx - lastPt.x) * stageViewW, (ny - lastPt.y) * stageViewH)
                    if (distPx >= 2.5f) {
                      val updated = stroke.copy(points = stroke.points + NormalizedPoint(nx, ny))
                      currentDrawingStroke = updated
                      onActiveStrokeChange(updated)
                    }
                  }
                }
              }
            }

            try {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUpIgnoreConsumed()) {
                  if (dragStarted) {
                    change.consume()
                  }
                  break
                }
                if (latestPrimaryMode == EditorPrimaryMode.ADJUST) {
                  break
                }
                val delta = change.positionChange()
                accumDrag += delta
                if (!dragStarted && accumDrag.getDistance() > touchSlop) {
                  dragStarted = true
                  startDragAt(down.position)
                  change.consume()
                  applyDragDelta(change.position, accumDrag)
                } else if (dragStarted && delta != Offset.Zero) {
                  change.consume()
                  applyDragDelta(change.position, delta)
                }
              }
            } finally {
              isDraggingCropOrCorner = false
              val snapshot = dragSnapshotDoc
              dragSnapshotDoc = null
              if (dragStarted && latestPrimaryMode != EditorPrimaryMode.ADJUST) {
                if (latestPrimaryMode == EditorPrimaryMode.CROP) {
                  activeCropHandle = CropDragHandle.NONE
                  activeFreeHandle = null
                  if (snapshot != null) {
                    onCommitCrop(snapshot, latestDoc)
                  }
                } else {
                  val finishedStroke = currentDrawingStroke
                  currentDrawingStroke = null
                  val movedTextId = draggingTextId
                  draggingTextId = null
                  if (finishedStroke != null) {
                    onCommitStroke(finishedStroke)
                  } else if (movedTextId != null && snapshot != null) {
                    onCommitTexts(snapshot, latestDoc)
                  }
                }
              } else {
                activeCropHandle = CropDragHandle.NONE
                activeFreeHandle = null
                if (currentDrawingStroke != null) {
                  currentDrawingStroke = null
                  onActiveStrokeChange(null)
                }
                draggingTextId = null
              }
            }
          }
        }
        .testTag("image_editor_canvas"),
  ) {
    if (canvasSize.width > 0 && canvasSize.height > 0) {
      val allStrokes =
        if (activeStroke != null) document.strokes + activeStroke else document.strokes
      val scrimColor = colors.surfaceContainerLowest.copy(alpha = 0.68f)
      val cropFrameColor = colors.onSurface
      val accentColor = colors.primary

      Canvas(modifier = Modifier.fillMaxSize()) {
        if (primaryMode == EditorPrimaryMode.CROP) {
          val box = cropModeRect
          val stageMatrix =
            ImageEditorRenderer.buildStageTransformMatrix(
              sourceWidth = previewBitmap.width.toFloat(),
              sourceHeight = previewBitmap.height.toFloat(),
              crop = document.crop,
              stageWidth = box.width(),
              stageHeight = box.height(),
            )
          val mosaicMatrix =
            mosaicBitmap?.let { mb ->
              Matrix().apply {
                setScale(box.width() / mb.width.toFloat(), box.height() / mb.height.toFloat())
              }
            }

          drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.translate(box.left, box.top)
            nc.drawBitmap(previewBitmap, stageMatrix, bitmapPaint)

            if (allStrokes.isNotEmpty()) {
              ImageEditorRenderer.drawMarkupStrokesOnCanvas(
                canvas = nc,
                strokes = allStrokes,
                stageToCanvasX = { nx -> nx * box.width() },
                stageToCanvasY = { ny -> ny * box.height() },
                strokeScalePx = min(box.width(), box.height()),
                mosaicBitmap = mosaicBitmap,
                mosaicShaderMatrix = mosaicMatrix,
                layerBounds = RectF(0f, 0f, box.width(), box.height()),
              )
            }
            if (document.texts.isNotEmpty()) {
              val c = document.crop.cropRect
              val cropMinPx = min(c.width * box.width(), c.height * box.height())
              ImageEditorRenderer.drawTextAnnotationsOnCanvas(
                canvas = nc,
                texts = document.texts,
                stageToCanvasX = { nx -> nx * box.width() },
                stageToCanvasY = { ny -> ny * box.height() },
                baseTextSizePx = cropMinPx * 0.065f,
                selectedTextId = null,
              )
            }
            nc.restore()
          }

          val c = document.crop.cropRect
          val cropLeft = box.left + c.left * box.width()
          val cropTop = box.top + c.top * box.height()
          val cropRight = box.left + c.right * box.width()
          val cropBottom = box.top + c.bottom * box.height()
          val cropW = (cropRight - cropLeft).coerceAtLeast(1f)
          val cropH = (cropBottom - cropTop).coerceAtLeast(1f)

          // Dim exterior around crop window (just like the reference screenshot!)
          if (cropTop > 0f) {
            drawRect(scrimColor, Offset.Zero, Size(size.width, cropTop))
          }
          if (cropBottom < size.height) {
            drawRect(scrimColor, Offset(0f, cropBottom), Size(size.width, size.height - cropBottom))
          }
          if (cropLeft > 0f) {
            drawRect(scrimColor, Offset(0f, cropTop), Size(cropLeft, cropH))
          }
          if (cropRight < size.width) {
            drawRect(
              scrimColor,
              Offset(cropRight, cropTop),
              Size(size.width - cropRight, cropH),
            )
          }

          if (cropSubTool == CropSubTool.FREE_EDIT) {
            val corners = document.crop.freeCorners
            val tl = Offset(box.left + corners.topLeft.x * box.width(), box.top + corners.topLeft.y * box.height())
            val tr = Offset(box.left + corners.topRight.x * box.width(), box.top + corners.topRight.y * box.height())
            val br = Offset(box.left + corners.bottomRight.x * box.width(), box.top + corners.bottomRight.y * box.height())
            val bl = Offset(box.left + corners.bottomLeft.x * box.width(), box.top + corners.bottomLeft.y * box.height())

            val quadStroke = 2.dp.toPx()
            drawLine(accentColor, tl, tr, strokeWidth = quadStroke)
            drawLine(accentColor, tr, br, strokeWidth = quadStroke)
            drawLine(accentColor, br, bl, strokeWidth = quadStroke)
            drawLine(accentColor, bl, tl, strokeWidth = quadStroke)

            listOf(tl, tr, br, bl).forEach { pt ->
              drawCircle(color = Color.White, radius = 9.dp.toPx(), center = pt)
              drawCircle(color = accentColor, radius = 6.dp.toPx(), center = pt)
            }
          } else {
            // Crop frame border
            drawRect(
              color = cropFrameColor.copy(alpha = 0.85f),
              topLeft = Offset(cropLeft, cropTop),
              size = Size(cropW, cropH),
              style = Stroke(width = 1.5.dp.toPx()),
            )

            // 3x3 Rule-of-thirds grid lines
            val gridAlpha = if (isDraggingCropOrCorner) 0.55f else 0.22f
            val gridColor = cropFrameColor.copy(alpha = gridAlpha)
            for (i in 1..2) {
              val gx = cropLeft + (cropW * i / 3f)
              val gy = cropTop + (cropH * i / 3f)
              drawLine(gridColor, Offset(gx, cropTop), Offset(gx, cropBottom), strokeWidth = 0.8.dp.toPx())
              drawLine(gridColor, Offset(cropLeft, gy), Offset(cropRight, gy), strokeWidth = 0.8.dp.toPx())
            }

            // Corner L-brackets & edge bars
            val arm = min(22.dp.toPx(), min(cropW, cropH) * 0.28f)
            val edgeLen = min(22.dp.toPx(), min(cropW, cropH) * 0.25f)
            val handleThickness = 3.2.dp.toPx()
            val handleColor = cropFrameColor

            // Top-Left
            drawLine(handleColor, Offset(cropLeft, cropTop), Offset(cropLeft + arm, cropTop), handleThickness, StrokeCap.Round)
            drawLine(handleColor, Offset(cropLeft, cropTop), Offset(cropLeft, cropTop + arm), handleThickness, StrokeCap.Round)
            // Top-Right
            drawLine(handleColor, Offset(cropRight, cropTop), Offset(cropRight - arm, cropTop), handleThickness, StrokeCap.Round)
            drawLine(handleColor, Offset(cropRight, cropTop), Offset(cropRight, cropTop + arm), handleThickness, StrokeCap.Round)
            // Bottom-Right
            drawLine(handleColor, Offset(cropRight, cropBottom), Offset(cropRight - arm, cropBottom), handleThickness, StrokeCap.Round)
            drawLine(handleColor, Offset(cropRight, cropBottom), Offset(cropRight, cropBottom - arm), handleThickness, StrokeCap.Round)
            // Bottom-Left
            drawLine(handleColor, Offset(cropLeft, cropBottom), Offset(cropLeft + arm, cropBottom), handleThickness, StrokeCap.Round)
            drawLine(handleColor, Offset(cropLeft, cropBottom), Offset(cropLeft, cropBottom - arm), handleThickness, StrokeCap.Round)

            // Mid-edge grab bars
            val midX = (cropLeft + cropRight) / 2f
            val midY = (cropTop + cropBottom) / 2f
            drawLine(handleColor, Offset(midX - edgeLen / 2f, cropTop), Offset(midX + edgeLen / 2f, cropTop), handleThickness, StrokeCap.Round)
            drawLine(handleColor, Offset(midX - edgeLen / 2f, cropBottom), Offset(midX + edgeLen / 2f, cropBottom), handleThickness, StrokeCap.Round)
            drawLine(handleColor, Offset(cropLeft, midY - edgeLen / 2f), Offset(cropLeft, midY + edgeLen / 2f), handleThickness, StrokeCap.Round)
            drawLine(handleColor, Offset(cropRight, midY - edgeLen / 2f), Offset(cropRight, midY + edgeLen / 2f), handleThickness, StrokeCap.Round)
          }
        } else {
          // MARKUP mode: show cropped & transformed image filling markupViewportRect
          val vp = markupViewportRect
          val c = document.crop.cropRect
          val stageViewW = vp.width() / c.width
          val stageViewH = vp.height() / c.height
          val stageMatrix =
            ImageEditorRenderer.buildStageTransformMatrix(
              sourceWidth = previewBitmap.width.toFloat(),
              sourceHeight = previewBitmap.height.toFloat(),
              crop = document.crop,
              stageWidth = stageViewW,
              stageHeight = stageViewH,
            )
          val mosaicMatrix =
            mosaicBitmap?.let { mb ->
              Matrix().apply {
                setScale(stageViewW / mb.width.toFloat(), stageViewH / mb.height.toFloat())
              }
            }

          drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.clipRect(vp)
            nc.translate(vp.left - c.left * stageViewW, vp.top - c.top * stageViewH)
            nc.drawBitmap(previewBitmap, stageMatrix, bitmapPaint)

            if (allStrokes.isNotEmpty()) {
              ImageEditorRenderer.drawMarkupStrokesOnCanvas(
                canvas = nc,
                strokes = allStrokes,
                stageToCanvasX = { nx -> nx * stageViewW },
                stageToCanvasY = { ny -> ny * stageViewH },
                strokeScalePx = min(stageViewW, stageViewH),
                mosaicBitmap = mosaicBitmap,
                mosaicShaderMatrix = mosaicMatrix,
                layerBounds =
                  RectF(
                    c.left * stageViewW,
                    c.top * stageViewH,
                    c.right * stageViewW,
                    c.bottom * stageViewH,
                  ),
              )
            }

            if (document.texts.isNotEmpty()) {
              ImageEditorRenderer.drawTextAnnotationsOnCanvas(
                canvas = nc,
                texts = document.texts,
                stageToCanvasX = { nx -> nx * stageViewW },
                stageToCanvasY = { ny -> ny * stageViewH },
                baseTextSizePx = min(vp.width(), vp.height()) * 0.065f,
                selectedTextId = if (primaryMode == EditorPrimaryMode.MARKUP) selectedTextId else null,
              )
            }
            nc.restore()
          }
        }
      }
    }
  }
}

private fun hitTestFreeCorner(
  touch: Offset,
  box: RectF,
  corners: QuadCorners,
  radiusPx: Float,
): FreeCornerHandle? {
  val candidates =
    listOf(
      FreeCornerHandle.TOP_LEFT to Offset(box.left + corners.topLeft.x * box.width(), box.top + corners.topLeft.y * box.height()),
      FreeCornerHandle.TOP_RIGHT to Offset(box.left + corners.topRight.x * box.width(), box.top + corners.topRight.y * box.height()),
      FreeCornerHandle.BOTTOM_RIGHT to Offset(box.left + corners.bottomRight.x * box.width(), box.top + corners.bottomRight.y * box.height()),
      FreeCornerHandle.BOTTOM_LEFT to Offset(box.left + corners.bottomLeft.x * box.width(), box.top + corners.bottomLeft.y * box.height()),
    )
  return candidates
    .minByOrNull { (_, pos) -> hypot(touch.x - pos.x, touch.y - pos.y) }
    ?.takeIf { (_, pos) -> hypot(touch.x - pos.x, touch.y - pos.y) <= radiusPx }
    ?.first
}

private fun hitTestCropHandle(
  touch: Offset,
  box: RectF,
  crop: NormalizedRect,
  radiusPx: Float,
): CropDragHandle {
  val l = box.left + crop.left * box.width()
  val t = box.top + crop.top * box.height()
  val r = box.left + crop.right * box.width()
  val b = box.top + crop.bottom * box.height()

  val corners =
    listOf(
      CropDragHandle.TOP_LEFT to Offset(l, t),
      CropDragHandle.TOP_RIGHT to Offset(r, t),
      CropDragHandle.BOTTOM_RIGHT to Offset(r, b),
      CropDragHandle.BOTTOM_LEFT to Offset(l, b),
    )
  val hitCorner =
    corners
      .minByOrNull { (_, pos) -> hypot(touch.x - pos.x, touch.y - pos.y) }
      ?.takeIf { (_, pos) -> hypot(touch.x - pos.x, touch.y - pos.y) <= radiusPx * 1.25f }
  if (hitCorner != null) return hitCorner.first

  val nearLeft = abs(touch.x - l) <= radiusPx && touch.y in (t - radiusPx)..(b + radiusPx)
  val nearRight = abs(touch.x - r) <= radiusPx && touch.y in (t - radiusPx)..(b + radiusPx)
  val nearTop = abs(touch.y - t) <= radiusPx && touch.x in (l - radiusPx)..(r + radiusPx)
  val nearBottom = abs(touch.y - b) <= radiusPx && touch.x in (l - radiusPx)..(r + radiusPx)

  return when {
    nearLeft -> CropDragHandle.LEFT
    nearRight -> CropDragHandle.RIGHT
    nearTop -> CropDragHandle.TOP
    nearBottom -> CropDragHandle.BOTTOM
    touch.x in l..r && touch.y in t..b -> CropDragHandle.MOVE
    else -> CropDragHandle.NONE
  }
}
