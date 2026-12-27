package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BreadcrumbNode
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.ConversionSourceCategory
import com.example.data.FileFormatUtils
import com.example.data.ManagementCategory
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

enum class ConvertPickerFilter {
  ALL,
  IMAGE,
  DOCUMENT,
  AUDIO,
  VIDEO;

  fun matches(item: StorageItem): Boolean {
    val category = ConversionCapabilityAnalyzer.detectSourceCategory(item) ?: return false
    return when (this) {
      ALL -> true
      IMAGE -> category == ConversionSourceCategory.IMAGE
      DOCUMENT -> category == ConversionSourceCategory.PDF || category == ConversionSourceCategory.TEXT
      AUDIO -> category == ConversionSourceCategory.AUDIO
      VIDEO -> category == ConversionSourceCategory.VIDEO
    }
  }
}

private enum class ConvertPickerBrowseMode {
  FOLDERS,
  CATEGORY,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppConvertFilePickerSheet(
  storageRoots: List<StorageRoot>,
  initialRoot: StorageRoot?,
  initialBreadcrumbs: List<BreadcrumbNode>,
  initialFilter: ConvertPickerFilter,
  existingSelectedItems: List<StorageItem>,
  replaceExisting: Boolean,
  hasAllFilesAccess: Boolean,
  onLoadDirectory: suspend (String) -> Result<List<StorageItem>>,
  onLoadCategoryFiles: suspend (ManagementCategory) -> Result<List<StorageItem>>,
  onConfirmSelection: (List<StorageItem>) -> Unit,
  onDismiss: () -> Unit,
  onSearchAllStorage: (suspend (String) -> Result<List<StorageItem>>)? = null,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val localStorageRoots = storageRoots
  val resolvedInitialRoot =
    remember(localStorageRoots, initialRoot) {
      initialRoot?.takeIf { candidate ->
        localStorageRoots.any { it.path == candidate.path }
      } ?: localStorageRoots.firstOrNull()
    }

  var browseMode by remember { mutableStateOf(ConvertPickerBrowseMode.FOLDERS) }
  var activeFilter by remember(initialFilter) { mutableStateOf(initialFilter) }
  var searchQuery by remember { mutableStateOf("") }

  var selectedRoot by remember(resolvedInitialRoot?.path) { mutableStateOf(resolvedInitialRoot) }
  var breadcrumbs by remember(resolvedInitialRoot?.path) {
    mutableStateOf(
      when {
        resolvedInitialRoot == null -> emptyList()
        initialBreadcrumbs.isNotEmpty() && initialBreadcrumbs.first().path == resolvedInitialRoot.path ->
          initialBreadcrumbs
        else -> listOf(rootToBreadcrumb(resolvedInitialRoot))
      },
    )
  }

  LaunchedEffect(localStorageRoots) {
    if (selectedRoot == null && localStorageRoots.isNotEmpty()) {
      val first = localStorageRoots.first()
      selectedRoot = first
      breadcrumbs = listOf(rootToBreadcrumb(first))
    }
  }

  var folderItems by remember { mutableStateOf<List<StorageItem>>(emptyList()) }
  var isLoadingFolder by remember { mutableStateOf(false) }
  var folderError by remember { mutableStateOf<String?>(null) }

  var categoryCache by remember { mutableStateOf<Map<ManagementCategory, List<StorageItem>>>(emptyMap()) }
  var isLoadingCategory by remember { mutableStateOf(false) }
  var categoryError by remember { mutableStateOf<String?>(null) }

  var globalSearchResults by remember { mutableStateOf<List<StorageItem>>(emptyList()) }
  var isSearchingGlobal by remember { mutableStateOf(false) }
  var globalSearchError by remember { mutableStateOf<String?>(null) }

  val checkedItems = remember { mutableStateMapOf<String, StorageItem>() }
  val existingPaths =
    remember(existingSelectedItems, replaceExisting) {
      if (replaceExisting) emptySet() else existingSelectedItems.map { it.path }.toSet()
    }
  val existingLockedCategory =
    remember(existingSelectedItems, replaceExisting) {
      if (replaceExisting) {
        null
      } else {
        existingSelectedItems.firstOrNull()?.let { ConversionCapabilityAnalyzer.detectSourceCategory(it) }
      }
    }
  val activeLockedCategory =
    existingLockedCategory
      ?: checkedItems.values.firstOrNull()?.let { ConversionCapabilityAnalyzer.detectSourceCategory(it) }

  val currentDirectoryPath = breadcrumbs.lastOrNull()?.path
  LaunchedEffect(browseMode, currentDirectoryPath) {
    if (browseMode != ConvertPickerBrowseMode.FOLDERS) return@LaunchedEffect
    val dirPath = currentDirectoryPath
    if (dirPath.isNullOrBlank()) {
      folderItems = emptyList()
      folderError = null
      isLoadingFolder = false
      return@LaunchedEffect
    }
    isLoadingFolder = true
    folderError = null
    onLoadDirectory(dirPath)
      .onSuccess { items ->
        folderItems = items
        isLoadingFolder = false
      }
      .onFailure { err ->
        folderItems = emptyList()
        folderError = err.localizedMessage ?: "フォルダを読み込めませんでした"
        isLoadingFolder = false
      }
  }

  LaunchedEffect(browseMode, activeFilter) {
    if (browseMode != ConvertPickerBrowseMode.CATEGORY) return@LaunchedEffect
    val neededCategories =
      when (activeFilter) {
        ConvertPickerFilter.ALL ->
          listOf(
            ManagementCategory.IMAGES,
            ManagementCategory.DOCUMENTS,
            ManagementCategory.AUDIO,
            ManagementCategory.VIDEOS,
          )
        ConvertPickerFilter.IMAGE -> listOf(ManagementCategory.IMAGES)
        ConvertPickerFilter.DOCUMENT -> listOf(ManagementCategory.DOCUMENTS)
        ConvertPickerFilter.AUDIO -> listOf(ManagementCategory.AUDIO)
        ConvertPickerFilter.VIDEO -> listOf(ManagementCategory.VIDEOS)
      }
    val missing = neededCategories.filter { it !in categoryCache }
    if (missing.isNotEmpty()) {
      isLoadingCategory = true
      categoryError = null
      try {
        val loadedPairs = coroutineScope {
          missing.map { cat ->
            async { cat to onLoadCategoryFiles(cat) }
          }.map { it.await() }
        }
        val nextCache = categoryCache.toMutableMap()
        var firstError: String? = null
        loadedPairs.forEach { (cat, result) ->
          result
            .onSuccess { list -> nextCache[cat] = list }
            .onFailure { err -> if (firstError == null) firstError = err.localizedMessage }
        }
        categoryCache = nextCache
        if (firstError != null && nextCache.isEmpty()) {
          categoryError = firstError
        }
      } finally {
        isLoadingCategory = false
      }
    }
  }

  val trimmedQuery = searchQuery.trim()
  val isGlobalSearchActive = trimmedQuery.isNotEmpty() && onSearchAllStorage != null

  LaunchedEffect(trimmedQuery, onSearchAllStorage) {
    val searchFn = onSearchAllStorage
    if (trimmedQuery.isEmpty() || searchFn == null) {
      globalSearchResults = emptyList()
      globalSearchError = null
      isSearchingGlobal = false
      return@LaunchedEffect
    }
    isSearchingGlobal = true
    globalSearchError = null
    delay(220L)
    searchFn(trimmedQuery)
      .onSuccess { items ->
        globalSearchResults = items
        isSearchingGlobal = false
      }
      .onFailure { err ->
        globalSearchResults = emptyList()
        globalSearchError = err.localizedMessage ?: "検索に失敗しました"
        isSearchingGlobal = false
      }
  }

  val displayedItems =
    remember(
      browseMode,
      folderItems,
      categoryCache,
      globalSearchResults,
      isGlobalSearchActive,
      activeFilter,
      trimmedQuery,
    ) {
      if (isGlobalSearchActive) {
        globalSearchResults
          .distinctBy { it.path }
          .filter { item ->
            !item.isDirectory && activeFilter.matches(item)
          }
      } else {
        when (browseMode) {
          ConvertPickerBrowseMode.FOLDERS -> {
            val folders =
              folderItems.filter { item ->
                item.isDirectory &&
                  (trimmedQuery.isEmpty() || FileFormatUtils.matchesSearchQuery(item, trimmedQuery))
              }
            val files =
              folderItems.filter { item ->
                !item.isDirectory &&
                  activeFilter.matches(item) &&
                  (trimmedQuery.isEmpty() || FileFormatUtils.matchesSearchQuery(item, trimmedQuery))
              }
            folders + files
          }
          ConvertPickerBrowseMode.CATEGORY -> {
            val sourceList =
              when (activeFilter) {
                ConvertPickerFilter.ALL ->
                  listOf(
                    ManagementCategory.IMAGES,
                    ManagementCategory.DOCUMENTS,
                    ManagementCategory.AUDIO,
                    ManagementCategory.VIDEOS,
                  ).flatMap { categoryCache[it].orEmpty() }
                ConvertPickerFilter.IMAGE -> categoryCache[ManagementCategory.IMAGES].orEmpty()
                ConvertPickerFilter.DOCUMENT -> categoryCache[ManagementCategory.DOCUMENTS].orEmpty()
                ConvertPickerFilter.AUDIO -> categoryCache[ManagementCategory.AUDIO].orEmpty()
                ConvertPickerFilter.VIDEO -> categoryCache[ManagementCategory.VIDEOS].orEmpty()
              }
            sourceList
              .distinctBy { it.path }
              .filter { item ->
                !item.isDirectory &&
                  activeFilter.matches(item) &&
                  (trimmedQuery.isEmpty() || FileFormatUtils.matchesSearchQuery(item, trimmedQuery))
              }
              .sortedByDescending { it.lastModifiedMillis ?: 0L }
          }
        }
      }
    }

  val blockSheetDismissScroll = remember {
    object : NestedScrollConnection {
      override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
      ): Offset = available

      override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity,
      ): Velocity = available
    }
  }

  val absorbVerticalDragState = rememberDraggableState { }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    dragHandle = null,
    containerColor = colors.surface,
    contentColor = colors.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .fillMaxHeight(0.96f)
          .nestedScroll(blockSheetDismissScroll)
          .draggable(state = absorbVerticalDragState, orientation = Orientation.Vertical)
          .navigationBarsPadding()
          .testTag("in_app_convert_picker_sheet"),
    ) {
      Spacer(modifier = Modifier.height(6.dp))

      // Header
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.convert_picker_title),
          style = typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = colors.onSurface,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("convert_picker_close_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.action_cancel),
            tint = colors.onSurfaceVariant,
          )
        }
      }

      // Compact Search input
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, colors.outlineVariant),
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .heightIn(min = 48.dp),
      ) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .padding(start = 12.dp, end = if (searchQuery.isNotEmpty()) 4.dp else 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (searchQuery.isEmpty()) {
              Text(
                text =
                  stringResource(
                    if (onSearchAllStorage != null) {
                      R.string.convert_picker_search_hint
                    } else {
                      R.string.search_placeholder
                    },
                  ),
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            BasicTextField(
              value = searchQuery,
              onValueChange = { searchQuery = it },
              singleLine = true,
              textStyle = typography.bodyMedium.copy(color = colors.onSurface),
              cursorBrush = SolidColor(colors.primary),
              modifier = Modifier.fillMaxWidth().testTag("convert_picker_search_input"),
            )
          }
          if (searchQuery.isNotEmpty()) {
            IconButton(
              onClick = { searchQuery = "" },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_clear_search),
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }

      // Browse mode toggle (Folder / Category)
      if (!isGlobalSearchActive) {
        SingleChoiceSegmentedButtonRow(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
          SegmentedButton(
            selected = browseMode == ConvertPickerBrowseMode.FOLDERS,
            onClick = { browseMode = ConvertPickerBrowseMode.FOLDERS },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            modifier = Modifier.testTag("convert_picker_mode_folders"),
          ) {
            Text(
              text = stringResource(R.string.convert_picker_mode_folders),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          SegmentedButton(
            selected = browseMode == ConvertPickerBrowseMode.CATEGORY,
            onClick = { browseMode = ConvertPickerBrowseMode.CATEGORY },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            modifier = Modifier.testTag("convert_picker_mode_category"),
          ) {
            Text(
              text = stringResource(R.string.convert_picker_mode_category),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      // Storage root chips in Folder mode (device/external storage only)
      if (!isGlobalSearchActive && browseMode == ConvertPickerBrowseMode.FOLDERS && localStorageRoots.isNotEmpty()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 0.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          localStorageRoots.forEach { root ->
            val rootIcon =
              when (root.kind) {
                StorageKind.INTERNAL -> Icons.Rounded.PhoneAndroid
                StorageKind.EXTERNAL_VOLUME -> Icons.Rounded.SdStorage
                StorageKind.SAF_TREE ->
                  if (root.displayName.contains("USB", ignoreCase = true)) Icons.Rounded.Usb
                  else Icons.Rounded.SdStorage
              }
            FilterChip(
              selected = selectedRoot?.path == root.path,
              onClick = {
                selectedRoot = root
                breadcrumbs = listOf(rootToBreadcrumb(root))
              },
              leadingIcon = {
                Icon(
                  imageVector = rootIcon,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              },
              label = {
                Text(
                  text = root.displayName,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier.testTag("convert_picker_root_${root.displayName}"),
            )
          }
        }
      }

      // Category filter chips
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PickerFilterChip(
          selected = activeFilter == ConvertPickerFilter.ALL,
          label = stringResource(R.string.convert_picker_filter_all),
          icon = null,
          onClick = { activeFilter = ConvertPickerFilter.ALL },
          testTag = "convert_picker_filter_all",
        )
        PickerFilterChip(
          selected = activeFilter == ConvertPickerFilter.IMAGE,
          label = stringResource(R.string.category_images),
          icon = Icons.Rounded.Image,
          onClick = { activeFilter = ConvertPickerFilter.IMAGE },
          testTag = "convert_picker_filter_image",
        )
        PickerFilterChip(
          selected = activeFilter == ConvertPickerFilter.DOCUMENT,
          label = stringResource(R.string.category_documents),
          icon = Icons.Rounded.Description,
          onClick = { activeFilter = ConvertPickerFilter.DOCUMENT },
          testTag = "convert_picker_filter_document",
        )
        PickerFilterChip(
          selected = activeFilter == ConvertPickerFilter.AUDIO,
          label = stringResource(R.string.category_audio),
          icon = Icons.Rounded.AudioFile,
          onClick = { activeFilter = ConvertPickerFilter.AUDIO },
          testTag = "convert_picker_filter_audio",
        )
        PickerFilterChip(
          selected = activeFilter == ConvertPickerFilter.VIDEO,
          label = stringResource(R.string.category_videos),
          icon = Icons.Rounded.VideoFile,
          onClick = { activeFilter = ConvertPickerFilter.VIDEO },
          testTag = "convert_picker_filter_video",
        )
      }

      // Breadcrumbs in Folder mode
      if (!isGlobalSearchActive && browseMode == ConvertPickerBrowseMode.FOLDERS && breadcrumbs.isNotEmpty()) {
        Surface(
          color = colors.surfaceContainerLow,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            breadcrumbs.forEachIndexed { index, node ->
              val isCurrent = index == breadcrumbs.lastIndex
              Text(
                text = node.displayName,
                style = typography.labelLarge,
                color = if (isCurrent) colors.primary else colors.onSurfaceVariant,
                modifier =
                  Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isCurrent) {
                      breadcrumbs = breadcrumbs.subList(0, index + 1)
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("convert_picker_breadcrumb_$index"),
              )
              if (!isCurrent) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                  contentDescription = null,
                  tint = colors.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }

      // Category lock hint banner
      AnimatedVisibility(visible = activeLockedCategory != null) {
        val catLabel = activeLockedCategory?.let { ConversionCapabilityAnalyzer.categoryLabel(it) }.orEmpty()
        Surface(
          color = colors.secondaryContainer.copy(alpha = 0.65f),
          shape = RoundedCornerShape(10.dp),
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 2.dp)
              .testTag("convert_picker_lock_banner"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = colors.onSecondaryContainer,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = stringResource(R.string.convert_picker_category_lock_hint, catLabel),
              style = typography.labelMedium,
              color = colors.onSecondaryContainer,
            )
          }
        }
      }

      // Global search status row
      if (isGlobalSearchActive) {
        Text(
          text =
            if (isSearchingGlobal) {
              stringResource(R.string.drawer_global_search_searching)
            } else {
              stringResource(R.string.drawer_global_search_count_format, displayedItems.size)
            },
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
        )
      }

      // File / folder list body
      val isLoading =
        when {
          isGlobalSearchActive -> isSearchingGlobal
          browseMode == ConvertPickerBrowseMode.FOLDERS -> isLoadingFolder
          else -> isLoadingCategory
        }
      val activeError =
        when {
          isGlobalSearchActive -> globalSearchError
          browseMode == ConvertPickerBrowseMode.FOLDERS -> folderError
          else -> categoryError
        }

      Box(
        modifier = Modifier.weight(1f).fillMaxWidth(),
      ) {
        when {
          !isGlobalSearchActive && browseMode == ConvertPickerBrowseMode.FOLDERS && selectedRoot == null && !hasAllFilesAccess -> {
            PickerEmptyState(
              title = stringResource(R.string.convert_picker_empty_title),
              subtitle = stringResource(R.string.convert_picker_permission_hint),
            )
          }
          isLoading -> {
            CircularProgressIndicator(
              modifier = Modifier.align(Alignment.Center),
            )
          }
          activeError != null -> {
            PickerEmptyState(
              title = stringResource(R.string.convert_picker_empty_title),
              subtitle = activeError,
            )
          }
          displayedItems.isEmpty() -> {
            PickerEmptyState(
              title = stringResource(R.string.convert_picker_empty_title),
              subtitle = stringResource(R.string.convert_picker_empty_subtitle),
            )
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("convert_picker_list"),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
              items(displayedItems, key = { it.path }) { item ->
                if (item.isDirectory) {
                  PickerFolderRow(
                    folder = item,
                    onClick = {
                      breadcrumbs = breadcrumbs + folderToBreadcrumb(item)
                    },
                  )
                } else {
                  val itemCategory = ConversionCapabilityAnalyzer.detectSourceCategory(item)
                  val alreadySelected = item.path in existingPaths
                  val isChecked = alreadySelected || item.path in checkedItems
                  val isCompatibleWithLock =
                    activeLockedCategory == null || itemCategory == activeLockedCategory
                  val canToggle = !alreadySelected && isCompatibleWithLock

                  PickerFileRow(
                    item = item,
                    isChecked = isChecked,
                    alreadySelected = alreadySelected,
                    enabled = canToggle,
                    storageRoots = localStorageRoots,
                    showLocationHint = isGlobalSearchActive || browseMode == ConvertPickerBrowseMode.CATEGORY,
                    onToggle = {
                      if (!canToggle) return@PickerFileRow
                      if (item.path in checkedItems) {
                        checkedItems.remove(item.path)
                      } else {
                        checkedItems[item.path] = item
                      }
                    },
                  )
                }
                HorizontalDivider(
                  modifier = Modifier.padding(start = 66.dp, end = 12.dp),
                  thickness = 0.5.dp,
                  color = colors.outlineVariant.copy(alpha = 0.6f),
                )
              }
            }
          }
        }
      }

      // Sticky bottom action bar
      HorizontalDivider(thickness = 0.75.dp, color = colors.outlineVariant)
      Surface(
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          val selectedCount = checkedItems.size
          Text(
            text = stringResource(R.string.convert_picker_selected_count_format, selectedCount),
            style = typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
          )
          Button(
            onClick = { onConfirmSelection(checkedItems.values.toList()) },
            enabled = selectedCount > 0,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.height(48.dp).testTag("convert_picker_confirm_button"),
          ) {
            Text(
              text = stringResource(R.string.convert_picker_confirm_action, selectedCount),
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PickerFilterChip(
  selected: Boolean,
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector?,
  onClick: () -> Unit,
  testTag: String,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    leadingIcon =
      icon?.let {
        {
          Icon(
            imageVector = it,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
        }
      },
    label = { Text(text = label, maxLines = 1) },
    modifier = Modifier.testTag(testTag),
  )
}

@Composable
private fun PickerFolderRow(
  folder: StorageItem,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .minimumInteractiveComponentSize()
        .clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 10.dp)
        .testTag("convert_picker_folder_${folder.displayName}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier.size(42.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(colors.primaryContainer),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.Folder,
        contentDescription = stringResource(R.string.cd_folder_icon),
        tint = colors.primary,
        modifier = Modifier.size(22.dp),
      )
    }
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = folder.displayName,
      style = typography.bodyLarge,
      fontWeight = FontWeight.Medium,
      color = colors.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Icon(
      imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
      contentDescription = null,
      tint = colors.onSurfaceVariant,
    )
  }
}

@Composable
private fun PickerFileRow(
  item: StorageItem,
  isChecked: Boolean,
  alreadySelected: Boolean,
  enabled: Boolean,
  storageRoots: List<StorageRoot>,
  showLocationHint: Boolean,
  onToggle: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val sizeLabel = FileFormatUtils.formatFileSize(item.sizeBytes)
  val locationHint =
    if (showLocationHint) {
      FileFormatUtils.formatLocationHint(item.parentPath, roots = storageRoots)
    } else {
      null
    }
  val subtitleParts =
    buildList {
      if (sizeLabel != "—") add(sizeLabel)
      item.extension?.uppercase()?.takeIf { it.isNotBlank() }?.let { add(it) }
      if (!locationHint.isNullOrBlank()) add(locationHint)
    }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .minimumInteractiveComponentSize()
        .clickable(enabled = enabled, onClick = onToggle)
        .alpha(if (enabled || isChecked) 1f else 0.42f)
        .padding(horizontal = 10.dp, vertical = 8.dp)
        .testTag("convert_picker_item_${item.displayName}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    StorageItemBadge(
      item = item,
      containerSize = 42.dp,
      iconSize = 20.dp,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = item.displayName,
          style = typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (alreadySelected) {
          Surface(
            color = colors.primaryContainer,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = "選択済",
              style = typography.labelSmall,
              color = colors.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }
      if (subtitleParts.isNotEmpty()) {
        Text(
          text = subtitleParts.joinToString(" · "),
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Checkbox(
      checked = isChecked,
      onCheckedChange = if (enabled) ({ onToggle() }) else null,
      enabled = enabled,
      modifier = Modifier.minimumInteractiveComponentSize(),
    )
  }
}

@Composable
private fun PickerEmptyState(
  title: String,
  subtitle: String,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  Box(
    modifier = Modifier.fillMaxSize().padding(28.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.FolderOff,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(36.dp),
      )
      Text(
        text = title,
        style = typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = colors.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text = subtitle,
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
  }
}

private fun rootToBreadcrumb(root: StorageRoot): BreadcrumbNode =
  BreadcrumbNode(
    path = root.path,
    displayName = root.displayName,
    isSaf = root.isSaf,
    safTreeUri = root.treeUriString,
    safDocumentId = root.rootDocumentId,
  )

private fun folderToBreadcrumb(folder: StorageItem): BreadcrumbNode =
  BreadcrumbNode(
    path = folder.path,
    displayName = folder.displayName,
    isSaf = folder.isSaf,
    safTreeUri = folder.safTreeUri,
    safDocumentId = folder.safDocumentId,
  )
